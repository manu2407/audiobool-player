//! Top-level metadata parsing for one audio file.

use std::io;
use std::path::{Path, PathBuf};

use lofty::file::{AudioFile, TaggedFileExt};
use thiserror::Error;

use crate::cover;
use crate::duration;
use crate::format::{self, AudioFormat};
use crate::tags;

/// Everything the library needs to know about one audiobook file, extracted
/// from tags and the container.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct ParsedMetadata {
    /// Best-known book title (see [`book_title`] for the per-format
    /// preference); falls back to the file stem when untagged.
    pub title: String,
    pub author: Option<String>,
    pub album: Option<String>,
    pub narrator: Option<String>,
    pub series: Option<String>,
    pub publisher: Option<String>,
    pub genre: Option<String>,
    /// Year or release date as written in the tag.
    pub year: Option<String>,
    pub description: Option<String>,
    /// Duration in whole milliseconds; `0` when unknown (broken files).
    pub duration_ms: i64,
    /// Overall bitrate in kbps when the container reports it.
    pub bitrate_kbps: Option<i64>,
    /// Sample rate in Hz when the container reports it.
    pub sample_rate_hz: Option<i64>,
    pub format: AudioFormat,
    /// Path of the extracted cover art in the cover cache, if any.
    pub cover_art_path: Option<PathBuf>,
    /// Resolved chapters from embedded tags or sidecars.
    pub chapters: Vec<crate::chapters::ParsedChapter>,
}

/// Errors returned by [`parse_file`].
#[derive(Debug, Error)]
pub enum MetadataError {
    #[error("unsupported audio extension: {path}")]
    UnsupportedFormat { path: String },

    #[error("failed to open {path}: {source}")]
    Io {
        path: String,
        #[source]
        source: io::Error,
    },

    #[error("file is not a readable audio file: {path}")]
    UnrecognizedAudio { path: String },
}

/// Parses one audio file's metadata.
///
/// - Tags are read with lofty; narrator/series come from the format-specific
///   custom readers.
/// - Duration comes from lofty when available, with symphonia as fallback.
/// - Embedded cover art is written into `cache_dir` as
///   `<fingerprint>.<ext>` when present.
///
/// # Failure behavior
///
/// Fails with [`MetadataError::UnsupportedFormat`] for unsupported
/// extensions, [`MetadataError::Io`] when the file cannot be opened, and
/// [`MetadataError::UnrecognizedAudio`] when neither lofty nor symphonia can
/// recognize the container. Files that ARE recognized but have broken or
/// missing tags parse successfully with fallback values, so a scan keeps
/// going when a single file is damaged.
pub fn parse_file(
    path: &Path,
    cache_dir: &Path,
    fingerprint: &str,
) -> Result<ParsedMetadata, MetadataError> {
    let format = format::from_path(path).ok_or_else(|| MetadataError::UnsupportedFormat {
        path: path.to_string_lossy().into_owned(),
    })?;
    let path_str = path.to_string_lossy().into_owned();

    let open = std::fs::File::open(path).map_err(|source| MetadataError::Io {
        path: path_str.clone(),
        source,
    })?;
    drop(open);

    let lofty = lofty::read_from_path(path).ok();
    let recognized_by_lofty = lofty.is_some();

    let tags = lofty
        .as_ref()
        .map(|tagged| tags::extract(tagged, path, format))
        .unwrap_or_default();

    let properties = lofty.as_ref().map(|tagged| tagged.properties());
    let lofty_duration_ms = properties
        .map(|p| p.duration())
        .map(|d| if d.is_zero() { 0 } else { d.as_millis() as i64 })
        .unwrap_or(0);

    let bitrate_kbps = properties
        .and_then(|p| p.overall_bitrate().or_else(|| p.audio_bitrate()))
        .map(|kbps| kbps as i64);
    let sample_rate_hz = properties.and_then(|p| p.sample_rate()).map(|hz| hz as i64);

    let symphonia_duration_ms = duration::symphonia_duration_ms(path, format);
    let duration_ms = if lofty_duration_ms > 0 {
        lofty_duration_ms
    } else {
        symphonia_duration_ms.unwrap_or(0)
    };

    if !recognized_by_lofty && symphonia_duration_ms.is_none() {
        return Err(MetadataError::UnrecognizedAudio { path: path_str });
    }

    let cover_art_path = embedded_cover(cache_dir, fingerprint, lofty.as_ref(), tags.has_cover)
        .or_else(|| folder_cover(path));

    let title = book_title(
        format,
        tags.title,
        tags.album.clone(),
        file_stem(path).unwrap_or_else(|| path_str.clone()),
    );

    let chapters = crate::chapters::resolve_chapters(path, duration_ms, &title);

    Ok(ParsedMetadata {
        title,
        author: tags.author,
        album: tags.album,
        narrator: tags.narrator,
        series: tags.series,
        publisher: tags.publisher,
        genre: tags.genre,
        year: tags.year,
        description: tags.description,
        duration_ms,
        bitrate_kbps,
        sample_rate_hz,
        format,
        cover_art_path,
        chapters,
    })
}

/// Picks the book title from the parsed tags for one audio file.
///
/// Single-file audiobook containers (M4B/M4A/MP4) conventionally store the
/// book title in the album tag, while the track title names the first
/// chapter (e.g. "Opening Credits" or "Part 1"). Using the track title as
/// the book title mislabels the whole library, so for those formats the
/// album wins when present. All other formats keep the track title first,
/// and everything falls back to the file stem when untagged.
pub fn book_title(
    format: AudioFormat,
    track_title: Option<String>,
    album: Option<String>,
    file_stem_fallback: String,
) -> String {
    match format {
        AudioFormat::M4b | AudioFormat::M4a | AudioFormat::Mp4 => album
            .or(track_title)
            .unwrap_or(file_stem_fallback),
        _ => track_title.unwrap_or(file_stem_fallback),
    }
}

/// Extracts the embedded cover (if any) into the cache, honoring a
/// write-once cache: an already-cached picture is never written again.
fn embedded_cover(
    cache_dir: &Path,
    fingerprint: &str,
    lofty: Option<&lofty::file::TaggedFile>,
    has_cover: bool,
) -> Option<PathBuf> {
    if !has_cover {
        return None;
    }
    let lofty = lofty?;
    let picture = lofty
        .tags()
        .iter()
        .find(|tag| !tag.pictures().is_empty())?
        .pictures()
        .first()?;
    cover::write_cover(cache_dir, fingerprint, picture)
}

/// Falls back to common cover images in the book's directory when the
/// audio file has no embedded artwork (Audiobookshelf & Audible/Libation-style priority).
fn folder_cover(audio_path: &Path) -> Option<PathBuf> {
    let parent = audio_path.parent()?;
    const NAMES: &[&str] = &[
        "cover.jpg",
        "cover.jpeg",
        "cover.png",
        "cover.webp",
        "folder.jpg",
        "folder.jpeg",
        "folder.png",
        "folder.webp",
        "EmbeddedCover.jpg",
        "EmbeddedCover.jpeg",
        "EmbeddedCover.png",
        "Cover.jpg",
        "Cover.jpeg",
        "Cover.png",
        "Folder.jpg",
        "Folder.jpeg",
        "Folder.png",
        "artwork.jpg",
        "artwork.png",
        "front.jpg",
        "front.png",
    ];
    for name in NAMES {
        let candidate = parent.join(name);
        if candidate.is_file() {
            return Some(candidate);
        }
    }
    // Inspect directory entries for any image file
    if let Ok(entries) = std::fs::read_dir(parent) {
        for entry in entries.flatten() {
            let p = entry.path();
            if p.is_file() {
                if let Some(ext) = p.extension().and_then(|e| e.to_str()) {
                    let ext = ext.to_ascii_lowercase();
                    if ext == "jpg" || ext == "jpeg" || ext == "png" || ext == "webp" {
                        return Some(p);
                    }
                }
            }
        }
    }
    None
}

fn file_stem(path: &Path) -> Option<String> {
    path.file_stem()
        .and_then(|stem| stem.to_str())
        .map(str::to_string)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn unsupported_extension_errors_cleanly() {
        let err = parse_file(Path::new("book.flac"), Path::new("/tmp/cache"), "fp").unwrap_err();
        assert!(matches!(err, MetadataError::UnsupportedFormat { .. }));
    }

    #[test]
    fn missing_file_errors_with_io() {
        let err = parse_file(
            Path::new("/nonexistent/book.mp3"),
            Path::new("/tmp/cache"),
            "fp",
        )
        .unwrap_err();
        assert!(matches!(err, MetadataError::Io { .. }));
    }

    #[test]
    fn empty_payload_is_not_recognized_audio() {
        let dir = temp_dir("parse");
        let path = dir.path().join("empty.mp3");
        std::fs::write(&path, b"").unwrap();
        let err = parse_file(&path, dir.path(), "fp").unwrap_err();
        assert!(matches!(err, MetadataError::UnrecognizedAudio { .. }));
    }

    #[test]
    fn file_stem_fallback_works() {
        assert_eq!(
            file_stem(Path::new("/a/b/My Book.mp3")),
            Some("My Book".to_string())
        );
        assert_eq!(file_stem(Path::new("/a/b")), Some("b".to_string()));
    }

    #[test]
    fn m4b_prefers_album_over_chapter_track_title() {
        // Real-world case: track title is the first chapter ("Opening
        // Credits"), album carries the book title.
        assert_eq!(
            book_title(
                AudioFormat::M4b,
                Some("Opening Credits".to_string()),
                Some("Mother of Learning Arc 3 (Unabridged)".to_string()),
                "fallback".to_string(),
            ),
            "Mother of Learning Arc 3 (Unabridged)".to_string()
        );
    }

    #[test]
    fn m4b_without_album_keeps_track_title() {
        assert_eq!(
            book_title(
                AudioFormat::M4a,
                Some("Part 1".to_string()),
                None,
                "fallback".to_string(),
            ),
            "Part 1".to_string()
        );
    }

    #[test]
    fn mp3_keeps_track_title_even_with_album() {
        // Multi-file books tag each part; the track title stays authoritative.
        assert_eq!(
            book_title(
                AudioFormat::Mp3,
                Some("Chapter 12".to_string()),
                Some("The Book".to_string()),
                "fallback".to_string(),
            ),
            "Chapter 12".to_string()
        );
    }

    #[test]
    fn untagged_title_falls_back_to_file_stem() {
        assert_eq!(
            book_title(AudioFormat::M4b, None, None, "My Book".to_string()),
            "My Book".to_string()
        );
        assert_eq!(
            book_title(AudioFormat::Opus, None, None, "My Book".to_string()),
            "My Book".to_string()
        );
    }

    // --- Fixture-based tests (generated by crates/fixtures/generate.sh) ------

    fn fixtures_dir() -> std::path::PathBuf {
        Path::new(env!("CARGO_MANIFEST_DIR"))
            .join("..")
            .join("fixtures")
    }

    fn fixture(name: &str) -> std::path::PathBuf {
        fixtures_dir().join(name)
    }

    fn has_fixtures() -> bool {
        fixtures_dir().is_dir()
    }

    #[test]
    fn ffmpeg_tagged_mp3_exposes_all_audiobook_fields() {
        if !has_fixtures() {
            return;
        }
        let dir = temp_dir("parse");
        let parsed = parse_file(&fixture("tagged_book.mp3"), dir.path(), "fp").unwrap();
        assert_eq!(parsed.title, "The Test Book");
        assert_eq!(parsed.author.as_deref(), Some("Ada Author"));
        assert_eq!(parsed.narrator.as_deref(), Some("Nancy Voice"));
        assert_eq!(parsed.series.as_deref(), Some("Test Series"));
        assert!(parsed.duration_ms > 2500, "duration {}", parsed.duration_ms);
        assert_eq!(parsed.format, AudioFormat::Mp3);
        assert_eq!(
            parsed.cover_art_path.unwrap().file_name().unwrap(),
            "fp.jpg"
        );
    }

    #[test]
    fn m4b_lofty_freeform_tags_are_read() {
        if !has_fixtures() {
            return;
        }
        let dir = temp_dir("parse");
        let parsed = parse_file(&fixture("tagged_book.m4b"), dir.path(), "fp").unwrap();
        assert_eq!(parsed.title, "The Test Book");
        assert_eq!(parsed.narrator.as_deref(), Some("Nancy Voice"));
        assert_eq!(parsed.series.as_deref(), Some("Test Series"));
        assert!(parsed.duration_ms > 2500, "duration {}", parsed.duration_ms);
        assert_eq!(parsed.format, AudioFormat::M4b);
        assert!(parsed.cover_art_path.is_some());
    }

    #[test]
    fn opus_vorbis_comments_are_read() {
        if !has_fixtures() {
            return;
        }
        let dir = temp_dir("parse");
        let parsed = parse_file(&fixture("tagged_book.opus"), dir.path(), "fp").unwrap();
        assert_eq!(parsed.title, "The Test Book");
        assert_eq!(parsed.narrator.as_deref(), Some("Nancy Voice"));
        assert_eq!(parsed.series.as_deref(), Some("Test Series"));
        assert!(parsed.duration_ms > 2500, "duration {}", parsed.duration_ms);
        assert_eq!(parsed.format, AudioFormat::Opus);
    }

    #[test]
    fn untagged_file_falls_back_to_file_stem() {
        if !has_fixtures() {
            return;
        }
        let dir = temp_dir("parse");
        let parsed = parse_file(&fixture("untagged.mp3"), dir.path(), "fp").unwrap();
        assert_eq!(parsed.title, "untagged");
        assert_eq!(parsed.author, None);
        assert_eq!(parsed.narrator, None);
        assert_eq!(parsed.series, None);
        assert!(parsed.duration_ms > 2500, "duration {}", parsed.duration_ms);
    }

    #[test]
    fn truncated_mp3_with_intact_tags_still_parses() {
        if !has_fixtures() {
            return;
        }
        let dir = temp_dir("parse");
        let parsed = parse_file(&fixture("broken.mp3"), dir.path(), "fp").unwrap();
        assert_eq!(parsed.title, "The Test Book");
        assert!(parsed.duration_ms > 2500, "duration {}", parsed.duration_ms);
    }

    #[test]
    fn random_bytes_are_not_recognized_audio() {
        if !has_fixtures() {
            return;
        }
        let dir = temp_dir("parse");
        let err = parse_file(&fixture("garbage.mp3"), dir.path(), "fp").unwrap_err();
        assert!(matches!(err, MetadataError::UnrecognizedAudio { .. }));
    }

    #[test]
    fn mp3_embedded_chap_frames_are_extracted() {
        if !has_fixtures() {
            return;
        }
        let dir = temp_dir("parse");
        let parsed = parse_file(&fixture("chaptered_book.mp3"), dir.path(), "fp").unwrap();
        let titles: Vec<&str> = parsed.chapters.iter().map(|c| c.title.as_str()).collect();
        assert_eq!(titles, ["Intro", "Chapter One", "Chapter Two"]);
        let times: Vec<i64> = parsed.chapters.iter().map(|c| c.start_ms).collect();
        assert_eq!(times, [0, 1000, 2000]);
        assert!(parsed.chapters.iter().all(|c| c.end_ms > c.start_ms));
        assert!(
            parsed.chapters[2].end_ms >= 3000,
            "end {}",
            parsed.chapters[2].end_ms
        );
    }

    #[test]
    fn m4b_embedded_chpl_box_is_extracted() {
        if !has_fixtures() {
            return;
        }
        let dir = temp_dir("parse");
        let parsed = parse_file(&fixture("chaptered_book.m4b"), dir.path(), "fp").unwrap();
        let titles: Vec<&str> = parsed.chapters.iter().map(|c| c.title.as_str()).collect();
        assert_eq!(titles, ["Intro", "Chapter One", "Chapter Two"]);
        let times: Vec<i64> = parsed.chapters.iter().map(|c| c.start_ms).collect();
        assert_eq!(times, [0, 1000, 2000]);
        assert!(parsed.chapters.iter().all(|c| c.end_ms > c.start_ms));
        assert!(
            parsed.chapters[2].end_ms >= 3000,
            "end {}",
            parsed.chapters[2].end_ms
        );
    }

    #[test]
    fn folder_cover_finds_embedded_cover_and_png() {
        let dir = temp_dir("folder_cover");
        let audio_path = dir.path().join("book.mp3");
        let cover_path = dir.path().join("EmbeddedCover.jpg");
        std::fs::write(&cover_path, b"fake-jpg").unwrap();
        let found = folder_cover(&audio_path).expect("must find EmbeddedCover.jpg");
        assert_eq!(found, cover_path);

        let dir2 = temp_dir("folder_cover2");
        let audio_path2 = dir2.path().join("book2.mp3");
        let cover_path2 = dir2.path().join("artwork.png");
        std::fs::write(&cover_path2, b"fake-png").unwrap();
        let found2 = folder_cover(&audio_path2).expect("must find artwork.png");
        assert_eq!(found2, cover_path2);
    }

    pub(super) struct TempDir {
        path: std::path::PathBuf,
    }

    impl TempDir {
        pub(super) fn path(&self) -> &std::path::Path {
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
            "audiobool-test-{tag}-{}-{}",
            std::process::id(),
            COUNTER.fetch_add(1, std::sync::atomic::Ordering::Relaxed)
        );
        let path = std::env::temp_dir().join(unique);
        std::fs::create_dir_all(&path).unwrap();
        TempDir { path }
    }
}
