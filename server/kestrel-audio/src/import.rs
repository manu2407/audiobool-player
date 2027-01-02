use std::{
    fs::File,
    io,
    path::{Path, PathBuf},
};

use walkdir::WalkDir;

use crate::{
    config::Config,
    db::{Database, DownloadJob},
    scanner::{natural_cmp, scan_book_folder},
};

const MAX_ZIP_ENTRIES: usize = 20_000;
const MAX_ZIP_BYTES: u64 = 20 * 1024 * 1024 * 1024;
const AUDIO_EXTS: &[&str] = &["m4b", "m4a", "mp3", "opus"];

pub struct ImportOutcome {
    pub book_id: String,
    pub dest_dir: PathBuf,
}

pub fn import_download(
    config: &Config,
    db: &Database,
    job: &DownloadJob,
) -> Result<ImportOutcome, String> {
    let incoming = PathBuf::from(&job.incoming_dir);
    if !incoming.exists() {
        return Err("Incoming directory is missing".to_string());
    }

    // Path-traversal guard: the job must point inside our incoming root.
    let incoming_root = config
        .incoming_dir
        .canonicalize()
        .map_err(|e| format!("incoming root: {e}"))?;
    let incoming = incoming
        .canonicalize()
        .map_err(|e| format!("incoming dir: {e}"))?;
    if !incoming.starts_with(&incoming_root) {
        return Err("Refusing to import from outside the incoming directory".to_string());
    }

    extract_archives(&incoming)?;

    let mut audio_files = collect_audio(&incoming);
    if audio_files.is_empty() {
        return Err("No supported audio files found after download".to_string());
    }
    audio_files.sort_by(|a, b| natural_cmp(a, b));

    let dest = choose_destination(config, job)?;
    std::fs::create_dir_all(&dest).map_err(|e| format!("create destination: {e}"))?;

    let multi = audio_files.len() > 1;
    for (idx, src) in audio_files.iter().enumerate() {
        let original = src
            .file_name()
            .and_then(|s| s.to_str())
            .unwrap_or("track")
            .to_string();
        let name = if multi && !starts_with_track_number(&original) {
            format!("{:02} - {}", idx + 1, original)
        } else {
            original
        };
        let target = unique_path(&dest.join(sanitize_filename(&name)));
        move_file(src, &target)?;
    }

    // Preserve a folder cover if the torrent shipped one.
    for name in ["cover.jpg", "cover.jpeg", "folder.jpg", "front.jpg", "cover.png"] {
        let candidate = incoming.join(name);
        if candidate.exists() {
            let ext = candidate
                .extension()
                .and_then(|e| e.to_str())
                .unwrap_or("jpg");
            let _ = std::fs::copy(&candidate, dest.join(format!("cover.{ext}")));
            break;
        }
    }

    let covers_dir = config.data_dir.join("covers");
    let book_id = scan_book_folder(&dest, &covers_dir, db)
        .map_err(|e| format!("scan imported folder: {e}"))?
        .ok_or_else(|| "Imported folder produced no book".to_string())?;

    let _ = std::fs::remove_dir_all(&incoming);

    Ok(ImportOutcome {
        book_id,
        dest_dir: dest,
    })
}

fn choose_destination(config: &Config, job: &DownloadJob) -> Result<PathBuf, String> {
    let title = sanitize_filename(job.title.trim());
    let title = if title.is_empty() { "Untitled".to_string() } else { title };
    let author = sanitize_filename(job.author.trim());
    let base = if author.is_empty() || author.eq_ignore_ascii_case("unknown author") {
        title
    } else {
        format!("{author} - {title}")
    };

    let base = truncate(&base, 150);
    let mut candidate = config.library_dir.join(&base);
    if !candidate.exists() {
        return Ok(candidate);
    }
    for n in 2..1000 {
        candidate = config.library_dir.join(format!("{base} ({n})"));
        if !candidate.exists() {
            return Ok(candidate);
        }
    }
    Err("Could not find a free destination folder name".to_string())
}

fn extract_archives(root: &Path) -> Result<(), String> {
    let zips: Vec<PathBuf> = WalkDir::new(root)
        .into_iter()
        .filter_map(Result::ok)
        .filter(|e| {
            e.file_type().is_file()
                && e.path()
                    .extension()
                    .and_then(|x| x.to_str())
                    .map(|x| x.eq_ignore_ascii_case("zip"))
                    .unwrap_or(false)
        })
        .map(|e| e.path().to_path_buf())
        .collect();

    for zip_path in zips {
        let file = File::open(&zip_path).map_err(|e| format!("open zip: {e}"))?;
        let mut archive = zip::ZipArchive::new(file).map_err(|e| format!("read zip: {e}"))?;
        if archive.len() > MAX_ZIP_ENTRIES {
            return Err("Archive contains too many entries".to_string());
        }

        let out_dir = zip_path.with_extension("extracted");
        std::fs::create_dir_all(&out_dir).map_err(|e| format!("create zip dir: {e}"))?;
        let mut total = 0u64;

        for i in 0..archive.len() {
            let mut entry = archive
                .by_index(i)
                .map_err(|e| format!("zip entry: {e}"))?;
            let Some(rel) = entry.enclosed_name() else {
                continue;
            };
            let out_path = out_dir.join(rel);

            if entry.is_dir() {
                std::fs::create_dir_all(&out_path).map_err(|e| e.to_string())?;
                continue;
            }

            total = total.saturating_add(entry.size());
            if total > MAX_ZIP_BYTES {
                return Err("Archive expands beyond the configured safety limit".to_string());
            }
            if let Some(parent) = out_path.parent() {
                std::fs::create_dir_all(parent).map_err(|e| e.to_string())?;
            }
            let mut out = File::create(&out_path).map_err(|e| e.to_string())?;
            io::copy(&mut entry, &mut out).map_err(|e| e.to_string())?;
        }

        // The archive itself is no longer needed.
        let _ = std::fs::remove_file(&zip_path);
    }
    Ok(())
}

fn collect_audio(root: &Path) -> Vec<PathBuf> {
    WalkDir::new(root)
        .into_iter()
        .filter_map(Result::ok)
        .filter(|e| {
            e.file_type().is_file()
                && e.path()
                    .extension()
                    .and_then(|x| x.to_str())
                    .map(|x| AUDIO_EXTS.contains(&x.to_ascii_lowercase().as_str()))
                    .unwrap_or(false)
        })
        .map(|e| e.path().to_path_buf())
        .collect()
}

fn move_file(src: &Path, target: &Path) -> Result<(), String> {
    match std::fs::rename(src, target) {
        Ok(()) => Ok(()),
        Err(_) => {
            std::fs::copy(src, target).map_err(|e| format!("copy track: {e}"))?;
            let _ = std::fs::remove_file(src);
            Ok(())
        }
    }
}

fn unique_path(path: &Path) -> PathBuf {
    if !path.exists() {
        return path.to_path_buf();
    }
    let stem = path
        .file_stem()
        .and_then(|s| s.to_str())
        .unwrap_or("track");
    let ext = path.extension().and_then(|s| s.to_str()).unwrap_or("");
    for n in 2..1000 {
        let name = if ext.is_empty() {
            format!("{stem} ({n})")
        } else {
            format!("{stem} ({n}).{ext}")
        };
        let candidate = path.with_file_name(name);
        if !candidate.exists() {
            return candidate;
        }
    }
    path.to_path_buf()
}

fn starts_with_track_number(name: &str) -> bool {
    let digits = name.chars().take_while(|c| c.is_ascii_digit()).count();
    digits > 0
        && name
            .chars()
            .nth(digits)
            .map(|c| matches!(c, ' ' | '-' | '_' | '.'))
            .unwrap_or(false)
}

fn sanitize_filename(input: &str) -> String {
    let cleaned: String = input
        .chars()
        .map(|c| {
            if c.is_control() || matches!(c, '/' | '\\' | ':' | '*' | '?' | '"' | '<' | '>' | '|') {
                '_'
            } else {
                c
            }
        })
        .collect();
    let cleaned = cleaned.trim().trim_matches('.').trim().to_string();
    if cleaned.is_empty() {
        "Untitled".to_string()
    } else {
        cleaned
    }
}

fn truncate(input: &str, max_chars: usize) -> String {
    if input.chars().count() <= max_chars {
        return input.to_string();
    }
    input.chars().take(max_chars).collect::<String>().trim().to_string()
}
