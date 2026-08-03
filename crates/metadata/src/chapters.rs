//! Chapter parsing for embedded audio containers and sidecar files (.cue, openbook.json, libby.txt).

use std::fs;
use std::path::Path;

use serde::{Deserialize, Serialize};

/// Represents one chapter within an audiobook file.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct ParsedChapter {
    pub title: String,
    pub start_ms: i64,
    pub end_ms: i64,
}

/// Attempts to resolve chapters from embedded audio tags or sidecar files.
///
/// `book_title` names the single-chapter fallback when the book has no
/// chapters at all.
pub fn resolve_chapters(
    audio_path: &Path,
    total_duration_ms: i64,
    book_title: &str,
) -> Vec<ParsedChapter> {
    // 1. Embedded chapters from the audio container itself (ID3 CHAP/CTOC,
    //    MP4 chpl). These are the primary source for real audiobooks.
    if let Some(embedded) = crate::embedded::embedded_chapters(audio_path) {
        if !embedded.is_empty() {
            return fill_ends(embedded, total_duration_ms);
        }
    }

    // 2. Check sidecar .cue file
    if let Some(cue_path) = find_sidecar(audio_path, "cue") {
        if let Ok(content) = fs::read_to_string(&cue_path) {
            let chapters = parse_cue_sidecar(&content, total_duration_ms);
            if !chapters.is_empty() {
                return chapters;
            }
        }
    }

    // 2. Check sidecar openbook.json file
    if let Some(json_path) = find_sidecar_json(audio_path) {
        if let Ok(content) = fs::read_to_string(&json_path) {
            let chapters = parse_openbook_sidecar(&content);
            if !chapters.is_empty() {
                return chapters;
            }
        }
    }

    // 3. Check sidecar libby.txt file
    if let Some(libby_path) = find_sidecar(audio_path, "libby.txt") {
        if let Ok(content) = fs::read_to_string(&libby_path) {
            let chapters = parse_libby_sidecar(&content, total_duration_ms);
            if !chapters.is_empty() {
                return chapters;
            }
        }
    }

    // 5. Default fallback: single overall chapter named after the book.
    if total_duration_ms > 0 {
        let title = if book_title.trim().is_empty() {
            "Full Audiobook".to_string()
        } else {
            book_title.trim().to_string()
        };
        vec![ParsedChapter {
            title,
            start_ms: 0,
            end_ms: total_duration_ms,
        }]
    } else {
        Vec::new()
    }
}

/// Fills the `end_ms` of the final chapter from the book's total duration
/// when the container left it open.
fn fill_ends(chapters: Vec<ParsedChapter>, total_duration_ms: i64) -> Vec<ParsedChapter> {
    let Some(last) = chapters.last() else {
        return chapters;
    };
    if last.end_ms >= last.start_ms && last.end_ms > 0 {
        return chapters;
    }
    let mut chapters = chapters;
    if let Some(last) = chapters.last_mut() {
        last.end_ms = total_duration_ms.max(last.start_ms);
    }
    chapters
}

fn find_sidecar(audio_path: &Path, ext: &str) -> Option<std::path::PathBuf> {
    let same_stem = audio_path.with_extension(ext);
    if same_stem.exists() {
        return Some(same_stem);
    }
    if let Some(parent) = audio_path.parent() {
        let generic = parent.join(format!("sidecar.{ext}"));
        if generic.exists() {
            return Some(generic);
        }
    }
    None
}

fn find_sidecar_json(audio_path: &Path) -> Option<std::path::PathBuf> {
    let same_stem = audio_path.with_extension("openbook.json");
    if same_stem.exists() {
        return Some(same_stem);
    }
    if let Some(parent) = audio_path.parent() {
        let generic = parent.join("openbook.json");
        if generic.exists() {
            return Some(generic);
        }
    }
    None
}

/// Parses `.cue` sidecar files containing `TRACK` and `INDEX 01 MM:SS:FF` timestamps.
pub fn parse_cue_sidecar(content: &str, total_duration_ms: i64) -> Vec<ParsedChapter> {
    let mut raw_chapters: Vec<(String, i64)> = Vec::new();
    let mut current_title: Option<String> = None;

    for line in content.lines() {
        let trimmed = line.trim();
        if let Some(rest) = trimmed.strip_prefix("TITLE ") {
            let title = rest.trim_matches('"').trim_matches('\'').to_string();
            current_title = Some(title);
        } else if let Some(rest) = trimmed.strip_prefix("INDEX 01 ") {
            let timestamp_str = rest.trim();
            if let Some(ms) = parse_cue_timestamp(timestamp_str) {
                let title = current_title
                    .take()
                    .unwrap_or_else(|| format!("Chapter {}", raw_chapters.len() + 1));
                raw_chapters.push((title, ms));
            }
        }
    }

    build_chapter_spans(raw_chapters, total_duration_ms)
}

fn parse_cue_timestamp(ts: &str) -> Option<i64> {
    let parts: Vec<&str> = ts.split(':').collect();
    if parts.len() != 3 {
        return None;
    }
    let minutes: i64 = parts[0].parse().ok()?;
    let seconds: i64 = parts[1].parse().ok()?;
    let frames: i64 = parts[2].parse().ok()?; // 75 frames per second

    let total_ms = (minutes * 60 + seconds) * 1000 + (frames * 1000 / 75);
    Some(total_ms)
}

/// Parses `openbook.json` sidecar files.
pub fn parse_openbook_sidecar(content: &str) -> Vec<ParsedChapter> {
    #[derive(Deserialize)]
    struct OpenBookJson {
        chapters: Option<Vec<OpenBookChapter>>,
    }

    #[derive(Deserialize)]
    struct OpenBookChapter {
        title: Option<String>,
        start: Option<i64>,
        end: Option<i64>,
        duration: Option<i64>,
    }

    let Ok(data) = serde_json::from_str::<OpenBookJson>(content) else {
        return Vec::new();
    };

    let Some(chapters) = data.chapters else {
        return Vec::new();
    };

    let mut result = Vec::new();
    for (i, ch) in chapters.into_iter().enumerate() {
        let title = ch.title.unwrap_or_else(|| format!("Chapter {}", i + 1));
        let start_ms = ch.start.unwrap_or(0);
        let end_ms = ch.end.unwrap_or_else(|| {
            if let Some(dur) = ch.duration {
                start_ms + dur
            } else {
                start_ms
            }
        });
        result.push(ParsedChapter {
            title,
            start_ms,
            end_ms,
        });
    }

    result
}

/// Parses `libby.txt` sidecar files containing timestamps like `00:15:30 Chapter 2`.
pub fn parse_libby_sidecar(content: &str, total_duration_ms: i64) -> Vec<ParsedChapter> {
    let mut raw_chapters: Vec<(String, i64)> = Vec::new();

    for line in content.lines() {
        let trimmed = line.trim();
        if trimmed.is_empty() {
            continue;
        }

        let parts: Vec<&str> = trimmed.splitn(2, ' ').collect();
        if parts.len() < 2 {
            continue;
        }

        if let Some(ms) = parse_standard_timestamp(parts[0]) {
            let title = parts[1].trim().to_string();
            raw_chapters.push((title, ms));
        }
    }

    build_chapter_spans(raw_chapters, total_duration_ms)
}

fn parse_standard_timestamp(ts: &str) -> Option<i64> {
    let parts: Vec<&str> = ts.split(':').collect();
    match parts.len() {
        2 => {
            let mm: i64 = parts[0].parse().ok()?;
            let ss: i64 = parts[1].parse().ok()?;
            Some((mm * 60 + ss) * 1000)
        }
        3 => {
            let hh: i64 = parts[0].parse().ok()?;
            let mm: i64 = parts[1].parse().ok()?;
            let ss: i64 = parts[2].parse().ok()?;
            Some(((hh * 3600) + (mm * 60) + ss) * 1000)
        }
        _ => None,
    }
}

fn build_chapter_spans(raw: Vec<(String, i64)>, total_duration_ms: i64) -> Vec<ParsedChapter> {
    if raw.is_empty() {
        return Vec::new();
    }

    let mut result = Vec::with_capacity(raw.len());
    for i in 0..raw.len() {
        let (title, start_ms) = raw[i].clone();
        let end_ms = if i + 1 < raw.len() {
            raw[i + 1].1
        } else if total_duration_ms > start_ms {
            total_duration_ms
        } else {
            start_ms + 60_000
        };

        result.push(ParsedChapter {
            title,
            start_ms,
            end_ms,
        });
    }

    result
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_cue_sidecar_correctly() {
        let cue = r#"
TITLE "Test Book Album"
TRACK 01 AUDIO
  TITLE "Prologue"
  INDEX 01 00:00:00
TRACK 02 AUDIO
  TITLE "The Awakening"
  INDEX 01 05:30:00
"#;
        let chapters = parse_cue_sidecar(cue, 600000);
        assert_eq!(chapters.len(), 2);
        assert_eq!(chapters[0].title, "Prologue");
        assert_eq!(chapters[0].start_ms, 0);
        assert_eq!(chapters[0].end_ms, 330000);

        assert_eq!(chapters[1].title, "The Awakening");
        assert_eq!(chapters[1].start_ms, 330000);
        assert_eq!(chapters[1].end_ms, 600000);
    }

    #[test]
    fn parses_openbook_sidecar_correctly() {
        let json = r#"{
  "chapters": [
    {"title": "Chapter 1", "start": 0, "end": 300000},
    {"title": "Chapter 2", "start": 300000, "end": 600000}
  ]
}"#;
        let chapters = parse_openbook_sidecar(json);
        assert_eq!(chapters.len(), 2);
        assert_eq!(chapters[0].title, "Chapter 1");
        assert_eq!(chapters[0].start_ms, 0);
        assert_eq!(chapters[0].end_ms, 300000);
        assert_eq!(chapters[1].title, "Chapter 2");
        assert_eq!(chapters[1].start_ms, 300000);
        assert_eq!(chapters[1].end_ms, 600000);
    }

    #[test]
    fn parses_libby_sidecar_correctly() {
        let libby = r#"
00:00:00 Introduction
00:10:00 Chapter 1: The Secret
01:00:00 Chapter 2: The Discovery
"#;
        let chapters = parse_libby_sidecar(libby, 7200000);
        assert_eq!(chapters.len(), 3);
        assert_eq!(chapters[0].title, "Introduction");
        assert_eq!(chapters[0].start_ms, 0);
        assert_eq!(chapters[0].end_ms, 600000);

        assert_eq!(chapters[1].title, "Chapter 1: The Secret");
        assert_eq!(chapters[1].start_ms, 600000);
        assert_eq!(chapters[1].end_ms, 3600000);

        assert_eq!(chapters[2].title, "Chapter 2: The Discovery");
        assert_eq!(chapters[2].start_ms, 3600000);
        assert_eq!(chapters[2].end_ms, 7200000);
    }
}
