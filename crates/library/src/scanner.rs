//! Incremental scanner for the user's audiobook folder.
//!
//! One scan walks the selected folder, fingerprints new or modified files,
//! parses their metadata, and reports additions, duplicates, removals, and
//! per-file failures. Unchanged files (same size and modification time as the
//! previous scan) are skipped without re-hashing or re-parsing, which keeps
//! rescans cheap and matches the "no continuous rescans" architecture rule.

use std::collections::{HashMap, HashSet};
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicBool, Ordering};
use std::time::{SystemTime, UNIX_EPOCH};

use shrovia_fingerprinting as fingerprinting;
use shrovia_metadata::format;
#[cfg(test)]
use shrovia_metadata::format::AudioFormat;
use shrovia_metadata::parse_file;
use thiserror::Error;
use walkdir::WalkDir;

use crate::model::{
    DiscoveredBook, DuplicateFile, PriorFile, ScanFailure, ScanProgress, ScanResult,
};

/// Errors that abort the whole scan (not per-file problems).
#[derive(Debug, Error)]
pub enum ScanError {
    #[error("library folder does not exist: {0}")]
    FolderNotFound(String),

    #[error("library path is not a directory: {0}")]
    NotADirectory(String),

    #[error("scan cancelled")]
    Cancelled,
}

/// Scans `folder` incrementally against `prior` state.
///
/// # Arguments
///
/// - `folder`: the user-selected library folder.
/// - `cache_dir`: directory where extracted cover art is written.
/// - `prior`: the files known from the previous scan (empty for a first scan).
/// - `on_progress`: called once per candidate file with scan progress; may be
///   `None` for silent scans. Used by the UI to show a progress indicator.
///
/// # Behavior
///
/// - Unsupported file types are skipped silently; only supported extensions
///   are considered.
/// - A file matching a previous entry by path, size, and mtime is carried
///   over as `unchanged` without re-hashing.
/// - Files whose content fingerprint matches an already-known file (from the
///   prior state or earlier in the same scan) are reported as `duplicates`
///   and not parsed.
/// - Any single file that fails to hash or parse is recorded as a `failure`
///   and the scan continues with the remaining files.
///
/// # Errors
///
/// Returns [`ScanError`] only when the folder itself is unusable.
///
/// Signature and behavior are unchanged: this is a thin wrapper over
/// [`scan_folder_cancellable`] with a never-cancelled token.
pub fn scan_folder(
    folder: &Path,
    cache_dir: &Path,
    prior: &[PriorFile],
    on_progress: Option<&mut dyn FnMut(ScanProgress)>,
) -> Result<ScanResult, ScanError> {
    let cancelled = AtomicBool::new(false);
    scan_folder_cancellable(folder, cache_dir, prior, on_progress, &cancelled)
}

/// Scans `folder` incrementally against `prior` state, with cancellation.
///
/// Same arguments as [`scan_folder`], plus:
/// - `cancelled`: polled with `Relaxed` ordering; once set to `true`, the
///   scan returns [`ScanError::Cancelled`] immediately and partial results
///   are discarded.
///
/// # Cancellation points
///
/// - Before each entry in the directory walk ([`collect_candidates`]).
/// - Before processing each candidate in the parallel phase ([`run_parallel`]).
/// - At the start of the result merge.
///
/// # Errors
///
/// Returns [`ScanError::Cancelled`] when `cancelled` is set, or
/// [`ScanError`] when the folder itself is unusable. This function only
/// computes and returns a [`ScanResult`]; it performs no database writes, so
/// no caller-side transaction has begun when cancellation is reported.
pub fn scan_folder_cancellable(
    folder: &Path,
    cache_dir: &Path,
    prior: &[PriorFile],
    mut on_progress: Option<&mut dyn FnMut(ScanProgress)>,
    cancelled: &AtomicBool,
) -> Result<ScanResult, ScanError> {
    let folder_str = folder.to_string_lossy().into_owned();
    if !folder.exists() {
        return Err(ScanError::FolderNotFound(folder_str));
    }
    if !folder.is_dir() {
        return Err(ScanError::NotADirectory(folder_str));
    }

    let (candidates, walk_failures) = collect_candidates(folder, cancelled)?;

    let mut prior_by_path: HashMap<String, &PriorFile> = HashMap::with_capacity(prior.len());
    for file in prior {
        prior_by_path.insert(path_key(&file.path), file);
    }
    // fingerprint -> first known path (for duplicate detection against prior).
    let mut fingerprint_owner: HashMap<String, String> = HashMap::with_capacity(prior.len());
    for file in prior {
        fingerprint_owner
            .entry(file.fingerprint.clone())
            .or_insert_with(|| path_key(&file.path));
    }
    // fingerprint -> path for duplicates found within this scan.
    let mut added_this_scan: HashMap<String, String> = HashMap::new();

    let total = candidates.len();
    let mut result = ScanResult::default();
    result.failures.extend(walk_failures);
    let mut found_paths: HashSet<String> = HashSet::with_capacity(total);

    let now_ms = unix_ms(SystemTime::now());

    // Cheap fast path first: files unchanged since the last scan (same size
    // and modification time) never touch the disk again. Every candidate is
    // reported to the progress callback exactly once, so `processed` reaches
    // `total` on the final tick.
    let mut dirty: Vec<Candidate> = Vec::new();
    for candidate in candidates {
        let file_key = path_key(&candidate.path);
        found_paths.insert(file_key.clone());
        if let Some(known) = prior_by_path.get(&file_key) {
            if known.size == candidate.size && known.modified_at == candidate.modified_at {
                if let Some(progress) = on_progress.as_deref_mut() {
                    progress(tick(&result, total, Some(file_key.clone())));
                }
                result.unchanged += 1;
                continue;
            }
        }
        dirty.push(candidate);
    }

    // Slow path: fingerprint and parse each new or modified file. The work is
    // CPU- and I/O-bound per file and fully independent, so it runs across
    // worker threads; results are merged back in original order so duplicate
    // detection and progress reporting behave exactly as a sequential scan.
    let mut processed: Vec<Option<ProcessedFile>> = (0..dirty.len()).map(|_| None).collect();
    if !dirty.is_empty() {
        if cancelled.load(Ordering::Relaxed) {
            return Err(ScanError::Cancelled);
        }
        if dirty.len() > 1 {
            run_parallel(&dirty, cache_dir, &mut processed, cancelled)?;
        } else if cancelled.load(Ordering::Relaxed) {
            return Err(ScanError::Cancelled);
        } else {
            processed[0] = Some(process_one(&dirty[0], cache_dir));
        }
    }

    // Merge start: abort before touching any partial results.
    if cancelled.load(Ordering::Relaxed) {
        return Err(ScanError::Cancelled);
    }
    for (candidate, slot) in dirty.iter().zip(processed.iter()) {
        let file_key = path_key(&candidate.path);

        let Some(item) = slot.as_ref() else {
            continue; // Slot always filled; kept defensive for future paths.
        };
        let Some(fingerprint) = item.fingerprint.clone() else {
            if let Some(progress) = on_progress.as_deref_mut() {
                progress(tick(&result, total, Some(file_key.clone())));
            }
            result.failures.push(ScanFailure {
                path: file_key.clone(),
                error: item.failure.clone().unwrap_or_default(),
            });
            continue;
        };

        // Duplicate of a previously known file?
        if let Some(of_path) = fingerprint_owner.get(&fingerprint) {
            if of_path != &file_key {
                if let Some(progress) = on_progress.as_deref_mut() {
                    progress(tick(&result, total, Some(file_key.clone())));
                }
                result.duplicates.push(DuplicateFile {
                    path: file_key.clone(),
                    of_path: of_path.clone(),
                });
                continue;
            }
        }
        // Duplicate found earlier in this same scan?
        if let Some(of_path) = added_this_scan.get(&fingerprint) {
            if let Some(progress) = on_progress.as_deref_mut() {
                progress(tick(&result, total, Some(file_key.clone())));
            }
            result.duplicates.push(DuplicateFile {
                path: file_key.clone(),
                of_path: of_path.clone(),
            });
            continue;
        }

        // New content: publish the book from the parsed metadata.
        let Some(metadata) = item.metadata.clone() else {
            if let Some(progress) = on_progress.as_deref_mut() {
                progress(tick(&result, total, Some(file_key.clone())));
            }
            result.failures.push(ScanFailure {
                path: file_key.clone(),
                error: item.failure.clone().unwrap_or_default(),
            });
            continue;
        };
        let book = DiscoveredBook {
            book_id: fingerprint.clone(),
            file_path: file_key.clone(),
            fingerprint: fingerprint.clone(),
            title: metadata.title,
            author: metadata.author,
            album: metadata.album,
            narrator: metadata.narrator,
            series: metadata.series,
            publisher: metadata.publisher,
            genre: metadata.genre,
            year: metadata.year,
            description: metadata.description,
            duration_ms: metadata.duration_ms,
            bitrate_kbps: metadata.bitrate_kbps,
            sample_rate_hz: metadata.sample_rate_hz,
            format: metadata.format.as_str().to_string(),
            cover_art_path: metadata
                .cover_art_path
                .map(|p| p.to_string_lossy().into_owned()),
            file_size: candidate.size as i64,
            modified_at: candidate.modified_at,
            added_at: now_ms,
            last_played_at: None,
            chapters: metadata.chapters,
        };
        added_this_scan.insert(fingerprint.clone(), file_key.clone());
        result.added.push(book);
        if let Some(progress) = on_progress.as_deref_mut() {
            progress(tick(&result, total, Some(file_key.clone())));
        }
    }

    // Anything in the prior state that no longer exists on disk is removed —
    // unless part of the tree could not be walked or read this scan. In that
    // case "missing" may mean unreadable (SD unmount, permission-denied
    // subdir), not deleted, so skip removals entirely; stale rows self-heal
    // on the next clean scan instead of the library visibly emptying.
    let removed: Vec<String> = if result.failures.is_empty() {
        prior
            .iter()
            .map(|file| path_key(&file.path))
            .filter(|path| !found_paths.contains(path))
            .collect()
    } else {
        Vec::new()
    };

    result.removed = removed;
    if let Some(progress) = on_progress {
        progress(tick(&result, total, None));
    }
    sort_for_determinism(&mut result);
    Ok(result)
}

struct Candidate {
    path: PathBuf,
    size: u64,
    modified_at: i64,
}

/// Result of the expensive per-file work (fingerprint + metadata parse),
/// produced on a worker thread and merged back by the scanning thread.
struct ProcessedFile {
    /// Content fingerprint; `None` when fingerprinting failed.
    fingerprint: Option<String>,
    /// Error text from fingerprinting or parsing, whichever failed.
    failure: Option<String>,
    /// Parsed metadata; `Some` only when both fingerprint and parse succeeded.
    metadata: Option<shrovia_metadata::ParsedMetadata>,
}

/// Fingerprints and parses a single candidate. Never panics; every failure is
/// captured in [`ProcessedFile`].
fn process_one(candidate: &Candidate, cache_dir: &Path) -> ProcessedFile {
    let fingerprint = match fingerprinting::fingerprint_file(&candidate.path) {
        Ok(fp) => fp,
        Err(error) => {
            return ProcessedFile {
                fingerprint: None,
                failure: Some(error.to_string()),
                metadata: None,
            };
        }
    };
    match parse_file(&candidate.path, cache_dir, fingerprint.as_str()) {
        Ok(metadata) => ProcessedFile {
            fingerprint: Some(fingerprint.into()),
            failure: None,
            metadata: Some(metadata),
        },
        Err(error) => ProcessedFile {
            fingerprint: Some(fingerprint.into()),
            failure: Some(error.to_string()),
            metadata: None,
        },
    }
}

/// Processes `dirty` entries across `min(cpus, len)` worker threads, filling
/// `out` (indexed by position in `dirty`). Order of the output vector is
/// preserved, so callers merge in the original candidate order.
///
/// Stops spawning new chunks and stops processing within each chunk as soon
/// as `cancelled` is set; returns [`ScanError::Cancelled`] so the caller can
/// discard partial results.
fn run_parallel(
    dirty: &[Candidate],
    cache_dir: &Path,
    out: &mut [Option<ProcessedFile>],
    cancelled: &AtomicBool,
) -> Result<(), ScanError> {
    use std::sync::mpsc;

    let workers = std::thread::available_parallelism()
        .map(|n| n.get())
        .unwrap_or(4)
        .clamp(1, dirty.len());
    let chunk_size = dirty.len().div_ceil(workers);

    let (sender, receiver) = mpsc::channel::<(usize, ProcessedFile)>();
    let cache = cache_dir.to_path_buf();

    std::thread::scope(|scope| {
        for (chunk_offset, chunk) in dirty.chunks(chunk_size).enumerate() {
            if cancelled.load(Ordering::Relaxed) {
                break;
            }
            let base = chunk_offset * chunk_size;
            let sender = sender.clone();
            let cache = cache.clone();
            scope.spawn(move || {
                for (i, candidate) in chunk.iter().enumerate() {
                    if cancelled.load(Ordering::Relaxed) {
                        break;
                    }
                    // A full channel back-pressure loop is overkill here: the
                    // receiver drains concurrently, so sends never block.
                    let _ = sender.send((base + i, process_one(candidate, &cache)));
                }
            });
        }
        drop(sender);
        for (index, item) in receiver {
            out[index] = Some(item);
        }
    });

    if cancelled.load(Ordering::Relaxed) {
        return Err(ScanError::Cancelled);
    }
    Ok(())
}

/// Builds one progress tick from the running scan result.
fn tick(result: &ScanResult, total: usize, current: Option<String>) -> ScanProgress {
    let processed =
        result.added.len() + result.duplicates.len() + result.failures.len() + result.unchanged;
    ScanProgress {
        total,
        processed,
        current,
        added: result.added.len(),
        duplicates: result.duplicates.len(),
        failures: result.failures.len(),
        removed: result.removed.len(),
    }
}

/// Walks the folder collecting supported audio files with their size and
/// modification time. Hidden directories (names starting with a dot, e.g.
/// `.git`, `.Trash`) are skipped, as are unsupported and non-file entries.
/// Symlinks are not followed.
///
/// Unreadable entries (permission errors and the like) do not abort the scan:
/// they are reported as [`ScanFailure`]s alongside the returned candidates so
/// the caller can surface them instead of silently losing files.
fn collect_candidates(
    folder: &Path,
    cancelled: &AtomicBool,
) -> Result<(Vec<Candidate>, Vec<ScanFailure>), ScanError> {
    let mut candidates = Vec::new();
    let mut failures = Vec::new();
    let walker = WalkDir::new(folder)
        .follow_links(false)
        .into_iter()
        // Depth 0 (the selected root itself) is exempt: picking a hidden
        // folder as the library root must scan it, not prune the whole tree.
        .filter_entry(|entry| {
            !(entry.depth() > 0 && entry.file_type().is_dir() && is_hidden_dir(entry.file_name()))
        });
    for entry in walker {
        if cancelled.load(Ordering::Relaxed) {
            return Err(ScanError::Cancelled);
        }
        let entry = match entry {
            Ok(entry) => entry,
            Err(source) => {
                // A subdirectory we cannot traverse (e.g. PermissionDenied):
                // record it and keep scanning the rest of the tree.
                failures.push(ScanFailure {
                    path: source
                        .path()
                        .map(path_key)
                        .unwrap_or_else(|| folder.to_string_lossy().into_owned()),
                    error: source.to_string(),
                });
                continue;
            }
        };
        if !entry.file_type().is_file() {
            continue;
        }
        let path = entry.path();
        if format::from_path(path).is_none() {
            continue;
        }
        let metadata = match entry.metadata() {
            Ok(metadata) => metadata,
            Err(error) => {
                failures.push(ScanFailure {
                    path: path_key(path),
                    error: error.to_string(),
                });
                continue;
            }
        };
        let modified = match metadata.modified() {
            Ok(modified) => modified,
            Err(error) => {
                failures.push(ScanFailure {
                    path: path_key(path),
                    error: error.to_string(),
                });
                continue;
            }
        };
        candidates.push(Candidate {
            path: path.to_path_buf(),
            size: metadata.len(),
            modified_at: unix_ms(modified),
        });
    }
    Ok((candidates, failures))
}

/// A directory entry whose name starts with a dot is a hidden directory.
fn is_hidden_dir(name: &std::ffi::OsStr) -> bool {
    name.to_string_lossy().starts_with('.')
}

/// Lossy string form used as the path key everywhere (walk and prior state),
/// so the two always compare equal.
fn path_key(path: &Path) -> String {
    path.to_string_lossy().into_owned()
}

fn unix_ms(time: SystemTime) -> i64 {
    time.duration_since(UNIX_EPOCH)
        .map(|d| d.as_millis() as i64)
        .unwrap_or(0)
}

/// Deterministic output ordering for tests and diffs.
fn sort_for_determinism(result: &mut ScanResult) {
    result.added.sort_by(|a, b| a.file_path.cmp(&b.file_path));
    result.duplicates.sort_by(|a, b| a.path.cmp(&b.path));
    result.removed.sort();
    result.failures.sort_by(|a, b| a.path.cmp(&b.path));
}

/// Supported formats, useful for scanner tests.
#[cfg(test)]
fn supported_formats() -> Vec<AudioFormat> {
    vec![
        AudioFormat::Mp3,
        AudioFormat::M4b,
        AudioFormat::M4a,
        AudioFormat::Mp4,
        AudioFormat::Opus,
    ]
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::path::PathBuf;

    /// Repo-relative fixture directory (generated by crates/fixtures/generate.sh).
    fn fixtures_dir() -> PathBuf {
        Path::new(env!("CARGO_MANIFEST_DIR"))
            .join("..")
            .join("fixtures")
    }

    fn fixtures_exist() -> bool {
        fixtures_dir().is_dir()
    }

    fn fixture(name: &str) -> PathBuf {
        fixtures_dir().join(name)
    }

    /// Copies a fixture into `dir` as `dest_name` and returns the copy path.
    fn copy_fixture(dir: &Path, fixture_name: &str, dest_name: &str) -> PathBuf {
        let dest = dir.join(dest_name);
        std::fs::copy(fixture(fixture_name), &dest).unwrap();
        dest
    }

    fn prior_from_books(books: &[DiscoveredBook]) -> Vec<PriorFile> {
        books
            .iter()
            .map(|b| PriorFile {
                path: PathBuf::from(&b.file_path),
                size: b.file_size as u64,
                modified_at: b.modified_at,
                fingerprint: b.fingerprint.clone(),
            })
            .collect()
    }

    pub(super) struct TempDir {
        path: PathBuf,
    }

    impl TempDir {
        pub(super) fn path(&self) -> &Path {
            &self.path
        }
    }

    impl Drop for TempDir {
        fn drop(&mut self) {
            let _ = std::fs::remove_dir_all(&self.path);
        }
    }

    pub(super) fn temp_dir(tag: &str) -> TempDir {
        static COUNTER: std::sync::atomic::AtomicU64 = std::sync::atomic::AtomicU64::new(0);
        let unique = format!(
            "shrovia-scan-{tag}-{}-{}",
            std::process::id(),
            COUNTER.fetch_add(1, std::sync::atomic::Ordering::Relaxed)
        );
        let path = std::env::temp_dir().join(unique);
        std::fs::create_dir_all(&path).unwrap();
        TempDir { path }
    }

    #[test]
    fn new_files_are_added_with_full_metadata() {
        if !fixtures_exist() {
            return;
        }
        let dir = temp_dir("new");
        copy_fixture(dir.path(), "tagged_book.mp3", "a.mp3");
        copy_fixture(dir.path(), "tagged_book.m4b", "b.m4b");
        copy_fixture(dir.path(), "tagged_book.opus", "c.opus");

        let result = scan_folder(dir.path(), dir.path(), &[], None).unwrap();
        assert_eq!(result.added.len(), 3);
        assert!(result.duplicates.is_empty());
        assert!(result.removed.is_empty());
        assert_eq!(result.unchanged, 0);
        assert!(result.failures.is_empty());

        let mp3 = result
            .added
            .iter()
            .find(|b| b.format == "mp3")
            .expect("mp3 book");
        assert_eq!(mp3.title, "The Test Book");
        assert_eq!(mp3.author.as_deref(), Some("Ada Author"));
        assert_eq!(mp3.narrator.as_deref(), Some("Nancy Voice"));
        assert_eq!(mp3.series.as_deref(), Some("Test Series"));
        assert!(mp3.duration_ms > 2500, "duration {}", mp3.duration_ms);
        assert_eq!(mp3.fingerprint.len(), 64);
        assert_eq!(mp3.book_id, mp3.fingerprint);
        assert!(mp3.cover_art_path.is_some());
        assert!(mp3.file_size > 0);
        assert!(mp3.modified_at > 0);
        assert_eq!(mp3.last_played_at, None);
        assert!(mp3.file_path.ends_with("a.mp3"));

        let m4b = result
            .added
            .iter()
            .find(|b| b.format == "m4b")
            .expect("m4b book");
        assert_eq!(m4b.narrator.as_deref(), Some("Nancy Voice"));
        assert_eq!(m4b.series.as_deref(), Some("Test Series"));
        assert!(m4b.duration_ms > 2500, "duration {}", m4b.duration_ms);

        let opus = result
            .added
            .iter()
            .find(|b| b.format == "opus")
            .expect("opus book");
        assert_eq!(opus.narrator.as_deref(), Some("Nancy Voice"));
        assert!(opus.duration_ms > 2500, "duration {}", opus.duration_ms);
    }

    #[test]
    fn identical_content_is_a_duplicate() {
        if !fixtures_exist() {
            return;
        }
        let dir = temp_dir("dup");
        copy_fixture(dir.path(), "tagged_book.mp3", "first.mp3");
        copy_fixture(dir.path(), "tagged_book.mp3", "second.mp3");

        let result = scan_folder(dir.path(), dir.path(), &[], None).unwrap();
        assert_eq!(result.added.len(), 1);
        assert_eq!(result.duplicates.len(), 1);
        // Walk order is filesystem-dependent; the pair must be the two copies.
        let duplicate = &result.duplicates[0];
        assert_ne!(duplicate.path, duplicate.of_path);
        let mut names: Vec<String> = vec![duplicate.path.clone(), duplicate.of_path.clone()];
        names.sort();
        let mut expected = vec![
            dir.path().join("first.mp3").to_string_lossy().into_owned(),
            dir.path().join("second.mp3").to_string_lossy().into_owned(),
        ];
        expected.sort();
        assert_eq!(names, expected);
    }

    #[test]
    fn duplicate_against_prior_state_is_detected() {
        if !fixtures_exist() {
            return;
        }
        let dir = temp_dir("dupprior");
        let keep = copy_fixture(dir.path(), "tagged_book.mp3", "keep.mp3");

        let first = scan_folder(dir.path(), dir.path(), &[], None).unwrap();
        assert_eq!(first.added.len(), 1);

        let prior = prior_from_books(&first.added);
        std::fs::remove_file(&keep).unwrap();
        copy_fixture(dir.path(), "tagged_book.mp3", "new_place.mp3");

        let second = scan_folder(dir.path(), dir.path(), &prior, None).unwrap();
        assert!(second.added.is_empty());
        assert_eq!(second.duplicates.len(), 1);
        assert!(second.duplicates[0].path.ends_with("new_place.mp3"));
        assert_eq!(second.removed.len(), 1);
        assert!(second.removed[0].ends_with("keep.mp3"));
    }

    #[test]
    fn unsupported_files_are_skipped_silently() {
        if !fixtures_exist() {
            return;
        }
        let dir = temp_dir("unsupported");
        copy_fixture(dir.path(), "tagged_book.mp3", "book.mp3");
        copy_fixture(dir.path(), "unsupported.txt", "notes.txt");
        copy_fixture(dir.path(), "notes.pdf", "notes.pdf");
        copy_fixture(dir.path(), "image.jpg", "image.jpg");
        copy_fixture(dir.path(), "music.flac", "music.flac");

        let result = scan_folder(dir.path(), dir.path(), &[], None).unwrap();
        assert_eq!(result.added.len(), 1);
        assert!(result.failures.is_empty());
    }

    #[test]
    fn broken_files_are_recorded_as_failures() {
        if !fixtures_exist() {
            return;
        }
        let dir = temp_dir("broken");
        copy_fixture(dir.path(), "garbage.mp3", "garbage.mp3");
        copy_fixture(dir.path(), "tagged_book.mp3", "good.mp3");

        let result = scan_folder(dir.path(), dir.path(), &[], None).unwrap();
        assert_eq!(result.added.len(), 1);
        assert_eq!(result.failures.len(), 1);
        assert!(result.failures[0].path.ends_with("garbage.mp3"));
        assert!(result.failures[0].error.contains("not a readable audio"));
    }

    #[test]
    fn incremental_scan_reports_unchanged_and_removed() {
        if !fixtures_exist() {
            return;
        }
        let dir = temp_dir("incremental");
        copy_fixture(dir.path(), "tagged_book.mp3", "a.mp3");
        copy_fixture(dir.path(), "tagged_book.opus", "b.opus");

        let first = scan_folder(dir.path(), dir.path(), &[], None).unwrap();
        assert_eq!(first.added.len(), 2);

        let prior = prior_from_books(&first.added);
        let second = scan_folder(dir.path(), dir.path(), &prior, None).unwrap();
        assert!(second.added.is_empty());
        assert_eq!(second.unchanged, 2);
        assert!(second.removed.is_empty());
        assert!(second.duplicates.is_empty());

        std::fs::remove_file(dir.path().join("b.opus")).unwrap();
        let third = scan_folder(dir.path(), dir.path(), &prior, None).unwrap();
        assert_eq!(third.unchanged, 1);
        assert_eq!(third.removed.len(), 1);
        assert!(third.removed[0].ends_with("b.opus"));
    }

    #[test]
    fn modified_file_is_reparsed_as_new_content() {
        if !fixtures_exist() {
            return;
        }
        let dir = temp_dir("modified");
        let path = copy_fixture(dir.path(), "tagged_book.mp3", "a.mp3");

        let first = scan_folder(dir.path(), dir.path(), &[], None).unwrap();
        assert_eq!(first.added.len(), 1);
        let prior = prior_from_books(&first.added);

        // Change the content and force a newer mtime so the fast path misses.
        let mut bytes = std::fs::read(&path).unwrap();
        bytes.push(0);
        std::fs::write(&path, &bytes).unwrap();
        let file = std::fs::File::options().write(true).open(&path).unwrap();
        file.set_modified(std::time::SystemTime::now()).unwrap();

        let second = scan_folder(dir.path(), dir.path(), &prior, None).unwrap();
        assert_eq!(second.added.len(), 1);
        assert_eq!(second.unchanged, 0);
        assert_ne!(second.added[0].fingerprint, first.added[0].fingerprint);
    }

    #[test]
    fn timestamp_only_change_refreshes_the_prior_file_instead_of_self_duplicating() {
        if !fixtures_exist() {
            return;
        }
        let dir = temp_dir("retouched");
        let path = copy_fixture(dir.path(), "tagged_book.mp3", "a.mp3");

        let first = scan_folder(dir.path(), dir.path(), &[], None).unwrap();
        let prior = prior_from_books(&first.added);
        let file = std::fs::File::options().write(true).open(&path).unwrap();
        file.set_modified(std::time::SystemTime::now() + std::time::Duration::from_secs(10))
            .unwrap();

        let second = scan_folder(dir.path(), dir.path(), &prior, None).unwrap();
        assert_eq!(second.added.len(), 1);
        assert!(second.duplicates.is_empty());
        assert_eq!(second.added[0].fingerprint, first.added[0].fingerprint);
    }

    #[test]
    fn large_folder_scan_reports_progress() {
        if !fixtures_exist() {
            return;
        }
        let dir = temp_dir("large");
        for i in 0..100 {
            copy_fixture(dir.path(), "tagged_book.mp3", &format!("book_{i:03}.mp3"));
        }

        let mut ticks = Vec::new();
        let result = scan_folder(
            dir.path(),
            dir.path(),
            &[],
            Some(&mut |tick| {
                ticks.push(tick.clone());
            }),
        )
        .unwrap();

        assert_eq!(
            result.added.len(),
            1,
            "identical content collapses to one book"
        );
        assert_eq!(result.duplicates.len(), 99);
        assert_eq!(
            ticks.len(),
            101,
            "one progress tick per candidate plus completion"
        );
        let last = ticks.last().unwrap();
        assert_eq!(last.total, 100);
        assert_eq!(last.processed, 100);
    }

    #[cfg(unix)]
    #[test]
    fn permission_denied_entries_are_reported_not_fatal() {
        use std::os::unix::fs::PermissionsExt;

        if !fixtures_exist() {
            return;
        }
        let dir = temp_dir("perm");
        copy_fixture(dir.path(), "tagged_book.mp3", "ok.mp3");
        let blocked = dir.path().join("blocked");
        std::fs::create_dir(&blocked).unwrap();
        copy_fixture(&blocked, "tagged_book.mp3", "secret.mp3");
        std::fs::set_permissions(&blocked, std::fs::Permissions::from_mode(0o000)).unwrap();
        if std::fs::read_dir(&blocked).is_ok() {
            // Running with privileges that ignore mode bits (e.g. root):
            // nothing to assert about permission errors here.
            let _ = std::fs::set_permissions(&blocked, std::fs::Permissions::from_mode(0o755));
            return;
        }

        let result = scan_folder(dir.path(), dir.path(), &[], None).unwrap();
        let _ = std::fs::set_permissions(&blocked, std::fs::Permissions::from_mode(0o755));

        assert!(
            result.failures.iter().any(|f| f.path.contains("blocked")),
            "unreadable directory reported as a failure, got {:?}",
            result.failures
        );
        assert_eq!(
            result.added.len(),
            1,
            "readable sibling files still scanned"
        );
        assert!(result.added[0].file_path.ends_with("ok.mp3"));
    }

    #[test]
    fn missing_folder_errors() {
        let err = scan_folder(
            Path::new("/nonexistent/audio-books"),
            Path::new("/tmp"),
            &[],
            None,
        )
        .unwrap_err();
        assert!(matches!(err, ScanError::FolderNotFound(_)));

        let err = scan_folder(Path::new("/etc/passwd"), Path::new("/tmp"), &[], None).unwrap_err();
        assert!(matches!(err, ScanError::NotADirectory(_)));
    }

    #[test]
    fn supported_formats_are_the_expected_five() {
        let formats: Vec<String> = supported_formats()
            .iter()
            .map(|f| f.as_str().to_string())
            .collect();
        assert_eq!(formats, ["mp3", "m4b", "m4a", "mp4", "opus"]);
    }

    #[test]
    fn hidden_root_folder_is_scanned() {
        if !fixtures_exist() {
            return;
        }
        let dir = temp_dir("hiddenroot");
        // The selected root itself is a hidden directory; depth-0 entries
        // are exempt from hidden-dir pruning, so its books must be found.
        let hidden_root = dir.path().join(".hidden-library");
        std::fs::create_dir(&hidden_root).unwrap();
        copy_fixture(&hidden_root, "tagged_book.mp3", "book.mp3");

        let result = scan_folder(&hidden_root, dir.path(), &[], None).unwrap();
        assert_eq!(result.added.len(), 1);
        assert!(result.added[0].file_path.ends_with("book.mp3"));
        assert!(result.failures.is_empty());
    }

    #[test]
    fn scan_failures_suppress_removals_of_missing_prior_files() {
        if !fixtures_exist() {
            return;
        }
        let dir = temp_dir("failuresuppress");
        let kept = copy_fixture(dir.path(), "tagged_book.mp3", "kept.mp3");

        let first = scan_folder(dir.path(), dir.path(), &[], None).unwrap();
        assert_eq!(first.added.len(), 1);
        let prior = prior_from_books(&first.added);

        // The known file disappears and a broken candidate appears: the
        // failure means the tree could not be read cleanly, so the prior
        // file must NOT be reported removed this scan.
        std::fs::remove_file(&kept).unwrap();
        copy_fixture(dir.path(), "garbage.mp3", "garbage.mp3");

        let second = scan_folder(dir.path(), dir.path(), &prior, None).unwrap();
        assert_eq!(second.failures.len(), 1);
        assert!(second.added.is_empty());
        assert!(
            second.removed.is_empty(),
            "failures present => removed must be empty, got {:?}",
            second.removed
        );
    }

    #[test]
    fn cancelled_before_start_returns_cancelled() {
        let dir = temp_dir("cancel");
        let cancelled = AtomicBool::new(true);
        let err =
            scan_folder_cancellable(dir.path(), dir.path(), &[], None, &cancelled).unwrap_err();
        assert!(matches!(err, ScanError::Cancelled));
    }
}
