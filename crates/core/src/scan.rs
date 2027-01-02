use std::collections::HashMap;
use std::path::Path;
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::Mutex;
use std::time::{SystemTime, UNIX_EPOCH};

use shrovia_db::{BookRecord, Database, ScanState};
use shrovia_library::scanner::scan_folder_cancellable;
use shrovia_library::ScanError;
use shrovia_metadata::parse_file;

use super::is_remote_uri;
use crate::{CoreError, LibraryStore, ScanSummary};

impl LibraryStore {
    /// Scans a library folder on disk incrementally, updating the database with discovered books
    /// and removing missing ones. Runs off the UI thread via the async bridge wrapper.
    pub fn scan_folder(
        &self,
        folder_path: String,
        cache_dir: String,
    ) -> Result<ScanSummary, CoreError> {
        self.scan_cancelled.store(false, Ordering::Relaxed);
        scan_and_persist(
            &self.database,
            &self.scan_lock,
            folder_path,
            cache_dir,
            Some(&self.scan_cancelled),
        )
    }

    /// Requests cancellation of the in-progress scan, if any.
    pub fn cancel_library_scan(&self) {
        self.scan_cancelled.store(true, Ordering::Relaxed);
    }
}

/// Version of the metadata tag interpretation used at scan time.
/// Bump when tag mapping changes (e.g. M4B book titles now prefer the album
/// tag) so the next scan re-parses files that incremental scans would
/// otherwise skip as unchanged.
pub(crate) const METADATA_MAPPING_VERSION: u32 = 2;
pub(crate) const METADATA_MAPPING_VERSION_KEY: &str = "metadata_mapping_version";

fn scan_and_persist(
    database: &Mutex<Database>,
    scan_lock: &Mutex<()>,
    folder_path: String,
    cache_dir: String,
    cancelled: Option<&AtomicBool>,
) -> Result<ScanSummary, CoreError> {
    scan_and_persist_inner(database, scan_lock, folder_path, cache_dir, cancelled)
        .map(|summary| summary.expect("a scan without a cancellation token cannot be cancelled"))
}

pub(crate) fn scan_and_persist_cancellable(
    database: &Mutex<Database>,
    scan_lock: &Mutex<()>,
    folder_path: String,
    cache_dir: String,
    cancelled: &AtomicBool,
) -> Result<Option<ScanSummary>, CoreError> {
    scan_and_persist_inner(database, scan_lock, folder_path, cache_dir, Some(cancelled))
}

fn scan_and_persist_inner(
    database: &Mutex<Database>,
    scan_lock: &Mutex<()>,
    folder_path: String,
    cache_dir: String,
    cancelled: Option<&AtomicBool>,
) -> Result<Option<ScanSummary>, CoreError> {
    let _scan = scan_lock.lock().map_err(|_| CoreError::ScanLockPoisoned)?;
    if is_cancelled(cancelled) {
        return Ok(None);
    }
    let (prior_books, chapterless_books, force_reparse) = {
        let database = database
            .lock()
            .map_err(|_| CoreError::DatabaseLockPoisoned)?;
        let prior_books = database.list_books()?;
        let book_ids = prior_books
            .iter()
            .map(|book| book.book_id.clone())
            .collect::<std::collections::HashSet<_>>();
        // Single SQL pass instead of one list_chapters() query per book (N+1).
        let chapterless_books = database
            .chapterless_book_ids()?
            .into_iter()
            .filter(|book_id| book_ids.contains(book_id))
            .filter_map(|book_id| {
                prior_books
                    .iter()
                    .find(|book| book.book_id == book_id)
                    .cloned()
            })
            .collect::<Vec<_>>();
        // Tag-interpretation changes (e.g. M4B titles now prefer the album
        // tag) must heal libraries that were scanned with the old mapping.
        // Incremental scans skip unchanged files, so a stale mapping version
        // forces every known file through re-parse once. Safe: upserts keep
        // the earliest added_at and any existing last_played_at, and book
        // IDs are content fingerprints, so playback state is untouched.
        let stored_version = database
            .setting(METADATA_MAPPING_VERSION_KEY)?
            .and_then(|value| value.parse::<u32>().ok())
            .unwrap_or(0);
        let force_reparse = stored_version < METADATA_MAPPING_VERSION;
        (prior_books, chapterless_books, force_reparse)
    };
    let folder = Path::new(&folder_path);
    let cache = Path::new(&cache_dir);
    let prior_files = if force_reparse {
        Vec::new()
    } else {
        prior_books
            .iter()
            .filter(|book| {
                if is_remote_uri(&book.file_path) {
                    return false;
                }
                let p = Path::new(&book.file_path);
                p.starts_with(folder)
            })
            .map(|book| shrovia_library::PriorFile {
                path: Path::new(&book.file_path).to_path_buf(),
                size: book.file_size as u64,
                modified_at: book.modified_at,
                fingerprint: book.fingerprint.clone(),
            })
            .collect::<Vec<_>>()
    };
    let default_cancelled = AtomicBool::new(false);
    let cancelled_flag = cancelled.unwrap_or(&default_cancelled);
    let scan_result =
        match scan_folder_cancellable(folder, cache, &prior_files, None, cancelled_flag) {
            Ok(result) => result,
            Err(ScanError::Cancelled) => return Ok(None),
            Err(error) => return Err(CoreError::Watcher(error.to_string())),
        };
    if is_cancelled(cancelled) {
        return Ok(None);
    }

    // Repair old chapterless records outside the database lock so metadata
    // parsing cannot stall cached library reads while a watch scan runs.
    let mut repaired_chapters = Vec::new();
    for book in chapterless_books {
        if is_cancelled(cancelled) {
            return Ok(None);
        }
        if is_remote_uri(&book.file_path) {
            continue;
        }
        if let Ok(metadata) = parse_file(Path::new(&book.file_path), cache, &book.fingerprint) {
            repaired_chapters.push((
                book.book_id.clone(),
                chapter_records(&book.book_id, metadata.chapters),
            ));
        }
    }

    let summary = ScanSummary {
        added_count: scan_result.added.len(),
        removed_count: scan_result.removed.len(),
        duplicate_count: scan_result.duplicates.len(),
        failure_count: scan_result.failures.len(),
    };
    let removed_paths = scan_result.removed;
    let removed_set = removed_paths
        .iter()
        .map(String::as_str)
        .collect::<std::collections::HashSet<_>>();
    let prior_by_path = prior_books
        .iter()
        .map(|book| (book.file_path.as_str(), book))
        .collect::<HashMap<_, _>>();
    let moved_files = scan_result
        .duplicates
        .iter()
        .filter(|duplicate| removed_set.contains(duplicate.of_path.as_str()))
        .filter_map(|duplicate| {
            let prior = prior_by_path.get(duplicate.of_path.as_str())?;
            let metadata = std::fs::metadata(&duplicate.path).ok();
            let file_size = metadata
                .as_ref()
                .map(|value| value.len() as i64)
                .unwrap_or(prior.file_size);
            let modified_at = metadata
                .and_then(|value| value.modified().ok())
                .and_then(|value| value.duration_since(std::time::UNIX_EPOCH).ok())
                .map(|value| value.as_millis() as i64)
                .unwrap_or(prior.modified_at);
            Some((
                duplicate.of_path.clone(),
                duplicate.path.clone(),
                file_size,
                modified_at,
            ))
        })
        .collect::<Vec<_>>();
    let moved_from = moved_files
        .iter()
        .map(|(old_path, _, _, _)| old_path.clone())
        .collect::<std::collections::HashSet<_>>();
    if is_cancelled(cancelled) {
        return Ok(None);
    }
    let mut database = database
        .lock()
        .map_err(|_| CoreError::DatabaseLockPoisoned)?;
    // Persist phase is one transaction: any mid-loop error (or a
    // cancellation return below, which drops the transaction) rolls back
    // every book/chapter/relocation/removal/state write from this scan.
    let transaction = database.begin_transaction()?;

    for discovered in scan_result.added {
        if is_cancelled(cancelled) {
            return Ok(None);
        }
        let chapters = chapter_records(&discovered.book_id, discovered.chapters);
        let record = BookRecord {
            book_id: discovered.book_id.clone(),
            file_path: discovered.file_path,
            fingerprint: discovered.fingerprint,
            title: discovered.title,
            author: discovered.author,
            album: discovered.album,
            narrator: discovered.narrator,
            series: discovered.series,
            series_position: None,
            publisher: discovered.publisher,
            genre: discovered.genre,
            year: discovered.year,
            description: discovered.description,
            duration_ms: discovered.duration_ms,
            format: discovered.format,
            bitrate_kbps: discovered.bitrate_kbps,
            sample_rate_hz: discovered.sample_rate_hz,
            cover_art_path: discovered.cover_art_path,
            file_size: discovered.file_size,
            modified_at: discovered.modified_at,
            added_at: discovered.added_at,
            last_played_at: discovered.last_played_at,
            // Fresh discoveries are never favorites; rescan upserts preserve
            // the stored flag, so this only applies to brand-new rows.
            resume_position_ms: None,
            is_favorite: false,
        };
        transaction.upsert_book(&record)?;
        transaction.save_chapters(&discovered.book_id, &chapters)?;
    }
    for (old_path, new_path, file_size, modified_at) in moved_files {
        if is_cancelled(cancelled) {
            return Ok(None);
        }
        transaction.relocate_file(&old_path, &new_path, file_size, modified_at)?;
    }
    for (book_id, chapters) in repaired_chapters {
        if is_cancelled(cancelled) {
            return Ok(None);
        }
        transaction.save_chapters(&book_id, &chapters)?;
    }
    for removed_path in removed_paths {
        if is_cancelled(cancelled) {
            return Ok(None);
        }
        if is_remote_uri(&removed_path) {
            continue;
        }
        let p = Path::new(&removed_path);
        if !p.starts_with(folder) {
            continue;
        }
        if !moved_from.contains(&removed_path) {
            transaction.remove_file(&removed_path)?;
        }
    }

    if is_cancelled(cancelled) {
        return Ok(None);
    }
    let now_ms = SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|duration| duration.as_millis() as i64)
        .unwrap_or(0);
    transaction.set_scan_state(&ScanState {
        root_path: folder_path,
        last_scan_at: now_ms,
    })?;
    if force_reparse {
        transaction.set_setting(
            METADATA_MAPPING_VERSION_KEY,
            &METADATA_MAPPING_VERSION.to_string(),
        )?;
    }
    transaction.commit()?;
    Ok(Some(summary))
}

fn is_cancelled(cancelled: Option<&AtomicBool>) -> bool {
    cancelled.is_some_and(|flag| flag.load(Ordering::Acquire))
}

fn chapter_records(
    book_id: &str,
    chapters: Vec<shrovia_metadata::ParsedChapter>,
) -> Vec<shrovia_db::ChapterRecord> {
    chapters
        .into_iter()
        .enumerate()
        .map(|(index, chapter)| shrovia_db::ChapterRecord {
            chapter_id: format!("{book_id}-ch-{index}"),
            book_id: book_id.to_owned(),
            title: chapter.title,
            start_ms: chapter.start_ms,
            end_ms: chapter.end_ms,
            chapter_index: index,
        })
        .collect()
}
