use std::{
    cmp::Ordering,
    collections::BTreeMap,
    path::{Path, PathBuf},
};

use lofty::{picture::MimeType, prelude::*, probe::Probe};
use walkdir::WalkDir;

use crate::db::{BookInsert, Database, ScannedFile};

const SUPPORTED_EXTS: &[&str] = &["m4b", "m4a", "mp3", "opus"];

#[derive(Debug, Default)]
pub struct ScanOutcome {
    pub count: usize,
    pub ids: Vec<String>,
}

/// Detects if a directory containing multiple audio files represents a collection/bundle
/// of separate books rather than a multi-track rip of a single book.
pub fn is_bundle_of_books(folder: &Path, files: &[PathBuf]) -> bool {
    if files.len() <= 1 {
        return false;
    }

    let folder_name_lower = folder
        .file_name()
        .and_then(|s| s.to_str())
        .unwrap_or("")
        .to_lowercase();

    // 1. Folder explicitly indicates a collection / box set / series bundle
    let bundle_folder_keywords = [
        "books ", "book 1-", "books 1-", "vol 1-", "vols ", "box set", "boxset",
        "collection", "complete series", "anthology", "omnibus", "trilogy",
    ];
    if bundle_folder_keywords.iter().any(|k| folder_name_lower.contains(k)) {
        return true;
    }

    // 2. Multiple .m4b files: .m4b is the standard self-contained audiobook container.
    // If a folder contains 2 or more .m4b files, they are distinct audiobooks.
    let m4b_count = files
        .iter()
        .filter(|f| {
            f.extension()
                .and_then(|e| e.to_str())
                .map(|s| s.eq_ignore_ascii_case("m4b"))
                .unwrap_or(false)
        })
        .count();
    if m4b_count >= 2 {
        return true;
    }

    // 3. File naming indicates distinct books in a series (e.g. "Book 01", "Book 02", "Book 1")
    let book_pattern_count = files
        .iter()
        .filter(|f| {
            let stem = f.file_stem().and_then(|s| s.to_str()).unwrap_or("").to_lowercase();
            stem.contains("book ") || stem.contains("book_") || stem.contains("vol ") || stem.contains("vol_")
        })
        .count();
    if book_pattern_count >= 2 && book_pattern_count >= files.len() / 2 {
        return true;
    }

    // 4. File sizes are all typical for full audiobooks (each file > 150 MB)
    let all_large = files.iter().all(|f| {
        std::fs::metadata(f).map(|m| m.len()).unwrap_or(0) > 150_000_000
    });
    if all_large && files.len() >= 2 {
        return true;
    }

    false
}

fn is_bundle_name(name: &str) -> bool {
    let lower = name.to_lowercase();
    let keywords = [
        "books ", "book 1-", "books 1-", "vol 1-", "vols ", "box set", "boxset",
        "collection", "complete series", "anthology", "omnibus", "trilogy",
    ];
    keywords.iter().any(|k| lower.contains(k))
}

fn is_bundle_file_name(stem: &str) -> bool {
    let lower = stem.to_lowercase();
    lower.contains("book ") || lower.contains("book_") || lower.contains("vol ") || lower.contains("vol_")
}

/// Strip leading track prefixes like "01 - ", "02. ", "11 " from file names
fn clean_file_title(stem: &str) -> String {
    let s = stem.trim();
    if let Some(pos) = s.find(" - ") {
        let prefix = s[..pos].trim();
        if prefix.chars().all(|c| c.is_ascii_digit()) {
            return s[pos + 3..].trim().to_string();
        }
    }
    if let Some(pos) = s.find(". ") {
        let prefix = s[..pos].trim();
        if prefix.chars().all(|c| c.is_ascii_digit()) {
            return s[pos + 2..].trim().to_string();
        }
    }
    let parts: Vec<&str> = s.split_whitespace().collect();
    if parts.len() > 1 && parts[0].chars().all(|c| c.is_ascii_digit()) {
        return parts[1..].join(" ");
    }
    s.to_string()
}

/// Deduce series name from titles like "He Who Fights with Monsters, Book 01" or "He Who Fights with Monsters 12: A LitRPG Adventure"
fn extract_series_name(text: &str) -> Option<String> {
    // Strip trailing subtitles like ": A LitRPG Adventure"
    let base_text = if let Some(pos) = text.find(':') {
        text[..pos].trim()
    } else {
        text.trim()
    };
    let lower = base_text.to_lowercase();
    for sep in [", book ", " - book ", " book ", ", vol ", " - vol ", " vol "] {
        if let Some(pos) = lower.find(sep) {
            let series_part = base_text[..pos].trim();
            let clean_series = if let Some(dash) = series_part.find(" - ") {
                series_part[dash + 3..].trim()
            } else {
                series_part
            };
            if !clean_series.is_empty() {
                return Some(clean_series.to_string());
            }
        }
    }
    // Also handle trailing volume number like "He Who Fights with Monsters 11" or "He Who Fights with Monsters 12"
    let words: Vec<&str> = base_text.split_whitespace().collect();
    if words.len() > 1 && words.last().map(|w| w.chars().all(|c| c.is_ascii_digit())).unwrap_or(false) {
        let series_cand = words[..words.len() - 1].join(" ");
        let clean = if let Some(dash) = series_cand.find(" - ") {
            series_cand[dash + 3..].trim().to_string()
        } else {
            series_cand
        };
        if clean.len() > 3 {
            return Some(clean);
        }
    }
    None
}

pub fn scan_library(
    root: &Path,
    covers_dir: &Path,
    db: &Database,
) -> Result<ScanOutcome, Box<dyn std::error::Error>> {
    // Group tracks by their containing folder. Loose files at the library root
    // are treated as standalone books; other folders are grouped.
    let mut groups: BTreeMap<PathBuf, Vec<PathBuf>> = BTreeMap::new();
    for entry in WalkDir::new(root)
        .follow_links(true)
        .into_iter()
        .filter_map(Result::ok)
    {
        if !entry.file_type().is_file() || !is_supported(entry.path()) {
            continue;
        }
        let path = entry.path().to_path_buf();
        let parent = path.parent().unwrap_or(root);
        if parent == root {
            groups.insert(path.clone(), vec![path]);
        } else {
            groups.entry(parent.to_path_buf()).or_default().push(path);
        }
    }

    let mut outcome = ScanOutcome::default();
    for (folder, mut files) in groups {
        files.sort_by(|a, b| natural_cmp(a, b));

        // Smart check: If folder is a collection/bundle of distinct books,
        // scan each file as an individual standalone book rather than lumping them together.
        if is_bundle_of_books(&folder, &files) {
            tracing::info!(
                "Folder '{}' detected as multi-book bundle ({} files); scanning each book individually",
                folder.display(),
                files.len()
            );
            for file in files {
                if let Ok(Some(id)) = scan_group(&folder, &[file], covers_dir, db) {
                    outcome.count += 1;
                    outcome.ids.push(id);
                }
            }
        } else {
            if let Ok(Some(id)) = scan_group(&folder, &files, covers_dir, db) {
                outcome.count += 1;
                outcome.ids.push(id);
            }
        }
    }

    // Prune stale database entries whose files are no longer on disk
    if let Ok(all_books) = db.list_books(None, None, None) {
        for b in all_books {
            if !outcome.ids.contains(&b.id) && !Path::new(&b.file_path).exists() {
                tracing::info!("Pruning removed audiobook from database: {} (id: {})", b.title, b.id);
                let _ = db.delete_book(&b.id);
            }
        }
    }

    Ok(outcome)
}

/// Scan exactly one folder (used after an import) and return its book id.
pub fn scan_book_folder(
    folder: &Path,
    covers_dir: &Path,
    db: &Database,
) -> Result<Option<String>, Box<dyn std::error::Error>> {
    let mut files: Vec<PathBuf> = WalkDir::new(folder)
        .follow_links(true)
        .into_iter()
        .filter_map(Result::ok)
        .filter(|e| e.file_type().is_file() && is_supported(e.path()))
        .map(|e| e.path().to_path_buf())
        .collect();
    files.sort_by(|a, b| natural_cmp(a, b));
    if files.is_empty() {
        return Ok(None);
    }

    if is_bundle_of_books(folder, &files) {
        let mut first_id = None;
        for file in files {
            if let Ok(Some(id)) = scan_group(folder, &[file], covers_dir, db) {
                if first_id.is_none() {
                    first_id = Some(id);
                }
            }
        }
        Ok(first_id)
    } else {
        scan_group(folder, &files, covers_dir, db)
    }
}

fn scan_group(
    folder: &Path,
    files: &[PathBuf],
    covers_dir: &Path,
    db: &Database,
) -> Result<Option<String>, Box<dyn std::error::Error>> {
    let first = &files[0];
    let ext = first
        .extension()
        .and_then(|e| e.to_str())
        .map(|s| s.to_ascii_lowercase())
        .unwrap_or_else(|| "mp3".into());

    let raw_folder_name = folder
        .file_name()
        .and_then(|s| s.to_str())
        .unwrap_or("Untitled")
        .trim();

    let folder_name = raw_folder_name
        .replace(['_', '-'], " ")
        .trim()
        .to_string();

    let file_stem = first
        .file_stem()
        .and_then(|s| s.to_str())
        .unwrap_or("Untitled")
        .trim();

    let is_bundle = is_bundle_name(raw_folder_name) || (files.len() == 1 && is_bundle_file_name(file_stem));

    let mut title = if files.len() == 1 && is_bundle {
        clean_file_title(file_stem)
    } else {
        folder_name.clone()
    };
    let mut author = String::from("Unknown Author");
    let mut narrator = String::from("Unknown Narrator");
    let mut series: Option<String> = None;
    let mut release_year: Option<i64> = None;
    let mut bitrate_kbps = 128i64;
    let mut sample_rate_hz = 44100i64;
    let mut cover_bytes: Option<(Vec<u8>, &'static str)> = None;
    let mut album_tag: Option<String> = None;

    if let Ok(tagged) = Probe::open(first).and_then(|p| p.read()) {
        let props = tagged.properties();
        bitrate_kbps = props.audio_bitrate().unwrap_or(128) as i64;
        sample_rate_hz = props.sample_rate().unwrap_or(44100) as i64;

        if let Some(tag) = tagged.primary_tag().or_else(|| tagged.first_tag()) {
            if let Some(t) = tag.title() {
                let t = t.trim();
                if !t.is_empty() {
                    title = t.to_string();
                }
            }
            if let Some(a) = tag.artist() {
                let a = a.trim();
                if !a.is_empty() {
                    author = a.to_string();
                }
            }
            if let Some(alb) = tag.album() {
                let alb = alb.trim();
                if !alb.is_empty() {
                    album_tag = Some(alb.to_string());
                }
            }
            if let Some(y) = tag.year() {
                release_year = Some(y as i64);
            }
            if let Some(comp) = tag.get_string(&ItemKey::Composer) {
                let c = comp.trim();
                if !c.is_empty() {
                    narrator = c.to_string();
                }
            }
            if let Some(pic) = tag.pictures().first() {
                let img_ext = if pic.mime_type() == Some(&MimeType::Png) {
                    "png"
                } else {
                    "jpg"
                };
                cover_bytes = Some((pic.data().to_vec(), img_ext));
            }
        }
    }

    // Handle generic chapter/credits titles in audiobook files
    let is_generic_title = title.eq_ignore_ascii_case("opening credits")
        || title.eq_ignore_ascii_case("intro credits")
        || title.eq_ignore_ascii_case("credits")
        || title.to_lowercase().starts_with("chapter ")
        || title.to_lowercase().starts_with("track ");

    if is_generic_title {
        if let Some(ref alb) = album_tag {
            title = alb.clone();
        } else {
            title = clean_file_title(file_stem);
        }
    }

    if files.len() > 1 {
        // Multi-track rips usually put the book title in the album tag and
        // "Chapter 01" in each track title. Prefer the album (or folder).
        title = album_tag.unwrap_or_else(|| folder_name.clone());
    } else if let Some(alb) = album_tag {
        if !alb.eq_ignore_ascii_case(&title) {
            series = Some(alb);
        }
    }

    // Folder convention "Author - Title" (the importer writes exactly that).
    if author == "Unknown Author" || author.chars().all(|c| c.is_ascii_digit()) {
        if let Some((a, t)) = split_author_title(raw_folder_name) {
            author = a;
            if title == folder_name {
                title = t;
            }
        } else if let Some((a, _)) = split_author_title(file_stem) {
            author = a;
        }
    }

    // Standardize series name across all books in a series
    if let Some(ref s) = series {
        if let Some(clean) = extract_series_name(s) {
            series = Some(clean);
        }
    } else {
        if let Some(s) = extract_series_name(&title) {
            series = Some(s);
        } else if let Some(s) = extract_series_name(&folder_name) {
            series = Some(s);
        }
    }

    if cover_bytes.is_none() {
        for name in ["cover.jpg", "cover.jpeg", "folder.jpg", "front.jpg", "cover.png"] {
            let candidate = folder.join(name);
            if let Ok(data) = std::fs::read(&candidate) {
                let ext = if candidate.extension().and_then(|e| e.to_str()) == Some("png") {
                    "png"
                } else {
                    "jpg"
                };
                cover_bytes = Some((data, ext));
                break;
            }
        }
    }

    let mut duration_sec = 0i64;
    let mut file_size_bytes = 0i64;
    let mut scanned_files = Vec::with_capacity(files.len());

    for path in files {
        let meta = std::fs::metadata(path).ok();
        let size = meta.as_ref().map(|m| m.len()).unwrap_or(0) as i64;
        let mtime_sec = meta
            .as_ref()
            .and_then(|m| m.modified().ok())
            .and_then(|t| t.duration_since(std::time::UNIX_EPOCH).ok())
            .map(|d| d.as_secs() as i64)
            .unwrap_or(0);
        file_size_bytes += size;

        let mut track_duration = 0i64;
        if let Ok(tagged) = Probe::open(path).and_then(|p| p.read()) {
            track_duration = tagged.properties().duration().as_secs() as i64;
        }
        duration_sec += track_duration;

        scanned_files.push(ScannedFile {
            path: path.to_string_lossy().to_string(),
            format: path
                .extension()
                .and_then(|e| e.to_str())
                .map(|s| s.to_ascii_lowercase())
                .unwrap_or_else(|| ext.clone()),
            size_bytes: size,
            duration_sec: track_duration,
            mtime_sec,
        });
    }

    let book_fingerprint = compute_group_fingerprint(files);
    let book_id = db.upsert_scanned_book_group(
        &BookInsert {
            title,
            author,
            narrator,
            series,
            release_year,
            format: ext,
            duration_sec,
            bitrate_kbps,
            sample_rate_hz,
            file_size_bytes,
            file_path: first.to_string_lossy().to_string(),
            book_fingerprint,
        },
        &scanned_files,
    )?;

    // Preserve existing chapters! Only extract and save chapters if the book
    // does not already have chapters in the database and is not checked.
    let has_existing_chapters = db.has_chapters(&book_id).unwrap_or(false);
    let is_checked = db.is_book_checked(&book_id).unwrap_or(false);

    if !has_existing_chapters && !is_checked {
        let chapters = if files.len() == 1 {
            crate::chapters::extract_chapters(&files[0], duration_sec)
        } else {
            let mut offset = 0i64;
            let mut chaps = Vec::with_capacity(scanned_files.len());
            for (i, f) in scanned_files.iter().enumerate() {
                let ch_title = Path::new(&f.path)
                    .file_stem()
                    .and_then(|s| s.to_str())
                    .unwrap_or(&format!("Track {}", i + 1))
                    .to_string();
                chaps.push(crate::db::ChapterRow {
                    index: i as i64,
                    title: ch_title,
                    start_sec: offset,
                    end_sec: offset + f.duration_sec,
                });
                offset += f.duration_sec;
            }
            chaps
        };

        if !chapters.is_empty() {
            let _ = db.save_chapters(&book_id, &chapters);
        }
    }

    if let Some((data, img_ext)) = cover_bytes {
        let cover_path = covers_dir.join(format!("{book_id}.{img_ext}"));
        if !cover_path.exists() {
            let _ = std::fs::write(cover_path, data);
        }
    }

    let indexes_dir = crate::stream_index::indexes_dir(covers_dir.parent().unwrap_or(covers_dir));
    crate::stream_index::prune_stale_track_indexes(&indexes_dir, &book_id, scanned_files.len());
    for (idx, sf) in scanned_files.iter().enumerate() {
        if crate::stream_index::is_mp4_format(&sf.format) {
            let etag = format!("{}-{}-{}-{}", book_id, idx, sf.size_bytes, sf.mtime_sec);
            let _ = crate::stream_index::ensure_track_stream_index(
                &indexes_dir,
                &book_id,
                idx,
                Path::new(&sf.path),
                &sf.format,
                &etag,
                sf.size_bytes as u64,
            );
        }
    }

    Ok(Some(book_id))
}

/// Fast O(1)-per-track partial content fingerprint (size + first 64 KB + last 64 KB)
/// across all sorted track files so moved/renamed books keep their logical UUID.
fn compute_group_fingerprint(files: &[PathBuf]) -> String {
    use std::io::{Read, Seek, SeekFrom};
    const WINDOW: u64 = 65_536;
    let mut h1: u64 = 0xcbf29ce484222325;
    let mut h2: u64 = 0xaf63bd4c8601b7df;
    let mut feed = |bytes: &[u8]| {
        for &b in bytes {
            h1 ^= b as u64;
            h1 = h1.wrapping_mul(0x100000001b3);
            h2 = h2.wrapping_mul(0x100000001b3) ^ (b as u64);
        }
    };

    feed(&(files.len() as u64).to_le_bytes());
    let mut buf = vec![0u8; WINDOW as usize];
    for path in files {
        let Ok(mut f) = std::fs::File::open(path) else { continue };
        let Ok(meta) = f.metadata() else { continue };
        let len = meta.len();
        feed(&len.to_le_bytes());
        let head_n = len.min(WINDOW) as usize;
        if head_n > 0 && f.read_exact(&mut buf[..head_n]).is_ok() {
            feed(&buf[..head_n]);
        }
        if len > WINDOW {
            let tail_start = len.saturating_sub(WINDOW);
            let tail_n = (len - tail_start) as usize;
            if f.seek(SeekFrom::Start(tail_start)).is_ok() && f.read_exact(&mut buf[..tail_n]).is_ok() {
                feed(&buf[..tail_n]);
            }
        }
    }
    format!("{:016x}{:016x}", h1, h2)
}

fn is_supported(path: &Path) -> bool {
    path.extension()
        .and_then(|e| e.to_str())
        .map(|e| SUPPORTED_EXTS.contains(&e.to_ascii_lowercase().as_str()))
        .unwrap_or(false)
}

fn split_author_title(folder: &str) -> Option<(String, String)> {
    let (author, title) = folder.split_once(" - ")?;
    let author = author.trim();
    let title = title.trim();
    if author.is_empty() || title.is_empty() || author.chars().all(|c| c.is_ascii_digit()) || author.split_whitespace().count() > 6 {
        return None;
    }
    Some((author.to_string(), title.to_string()))
}

/// Natural sort so "Chapter 2" comes before "Chapter 10".
pub fn natural_cmp(a: &Path, b: &Path) -> Ordering {
    let a = a.to_string_lossy().to_lowercase();
    let b = b.to_string_lossy().to_lowercase();
    let mut ai = a.chars().peekable();
    let mut bi = b.chars().peekable();

    loop {
        match (ai.peek().copied(), bi.peek().copied()) {
            (None, None) => return Ordering::Equal,
            (None, Some(_)) => return Ordering::Less,
            (Some(_), None) => return Ordering::Greater,
            (Some(x), Some(y)) if x.is_ascii_digit() && y.is_ascii_digit() => {
                let mut an = String::new();
                while let Some(c) = ai.peek().copied().filter(|c| c.is_ascii_digit()) {
                    an.push(c);
                    ai.next();
                }
                let mut bn = String::new();
                while let Some(c) = bi.peek().copied().filter(|c| c.is_ascii_digit()) {
                    bn.push(c);
                    bi.next();
                }
                let av = an.trim_start_matches('0');
                let bv = bn.trim_start_matches('0');
                let ord = av.len().cmp(&bv.len()).then_with(|| av.cmp(bv));
                if ord != Ordering::Equal {
                    return ord;
                }
            }
            (Some(x), Some(y)) => {
                if x != y {
                    return x.cmp(&y);
                }
                ai.next();
                bi.next();
            }
        }
    }
}
