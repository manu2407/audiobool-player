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
            return fill_ends_from_duration(embedded, total_duration_ms);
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

    // 3. Check sidecar openbook.json file
    if let Some(json_path) = find_sidecar_json(audio_path) {
        if let Ok(content) = fs::read_to_string(&json_path) {
            let chapters = parse_openbook_sidecar(&content);
            if !chapters.is_empty() {
                return chapters;
            }
        }
    }

    // 4. Check sidecar libby.txt file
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
fn fill_ends_from_duration(
    chapters: Vec<ParsedChapter>,
    total_duration_ms: i64,
) -> Vec<ParsedChapter> {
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
    if minutes < 0 || seconds < 0 || frames < 0 {
        return None;
    }

    // Checked arithmetic: absurd timestamps overflow instead of wrapping.
    let total_ms = minutes
        .checked_mul(60)?
        .checked_add(seconds)?
        .checked_mul(1000)?
        .checked_add(frames.checked_mul(1000)? / 75)?;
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
        if start_ms < 0 {
            continue;
        }
        let end_ms = match ch.end {
            Some(end) => end,
            None => match ch.duration {
                Some(dur) => {
                    if dur < 0 {
                        continue;
                    }
                    match start_ms.checked_add(dur) {
                        Some(end) => end,
                        None => continue,
                    }
                }
                None => start_ms,
            },
        };
        if end_ms < 0 {
            continue;
        }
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
            if mm < 0 || ss < 0 {
                return None;
            }
            Some(mm.checked_mul(60)?.checked_add(ss)?.checked_mul(1000)?)
        }
        3 => {
            let hh: i64 = parts[0].parse().ok()?;
            let mm: i64 = parts[1].parse().ok()?;
            let ss: i64 = parts[2].parse().ok()?;
            if hh < 0 || mm < 0 || ss < 0 {
                return None;
            }
            Some(
                hh.checked_mul(3600)?
                    .checked_add(mm.checked_mul(60)?)?
                    .checked_add(ss)?
                    .checked_mul(1000)?,
            )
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
        if start_ms < 0 {
            continue;
        }
        let end_ms = if i + 1 < raw.len() {
            raw[i + 1].1
        } else if total_duration_ms > start_ms {
            total_duration_ms
        } else {
            match start_ms.checked_add(60_000) {
                Some(end) => end,
                // Overflow: skip this chapter instead of wrapping its end.
                None => continue,
            }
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

    #[test]
    fn cue_timestamps_reject_overflow_and_negative_components() {
        assert_eq!(parse_cue_timestamp("9223372036854775807:00:00"), None);
        assert_eq!(parse_cue_timestamp("-1:00:00"), None);
        assert_eq!(parse_cue_timestamp("00:-5:00"), None);
        assert_eq!(parse_cue_timestamp("00:00:00"), Some(0));
        assert_eq!(parse_cue_timestamp("01:30:75"), Some(91_000));

        // An overflowing INDEX line is skipped; neighbouring chapters remain.
        let cue =
            "TITLE \"A\"\nINDEX 01 00:00:00\nTITLE \"B\"\nINDEX 01 9223372036854775807:00:00\n";
        let chapters = parse_cue_sidecar(cue, 600_000);
        assert_eq!(chapters.len(), 1);
        assert_eq!(chapters[0].title, "A");
    }

    #[test]
    fn standard_timestamps_reject_overflow_and_negative_components() {
        assert_eq!(parse_standard_timestamp("9223372036854775807:00"), None);
        assert_eq!(parse_standard_timestamp("9223372036854775807:00:00"), None);
        assert_eq!(parse_standard_timestamp("-1:00"), None);
        assert_eq!(parse_standard_timestamp("01:-1:00"), None);
        assert_eq!(parse_standard_timestamp("25:00"), Some(1_500_000));
        assert_eq!(parse_standard_timestamp("01:00:00"), Some(3_600_000));
    }

    #[test]
    fn libby_overflow_lines_are_skipped_but_valid_lines_remain() {
        let libby = "00:00:00 Intro\n9223372036854775807:00:00 Bogus\n00:10:00 Second\n";
        let chapters = parse_libby_sidecar(libby, 3_600_000);
        assert_eq!(chapters.len(), 2);
        assert_eq!(chapters[0].title, "Intro");
        assert_eq!(chapters[1].title, "Second");
        assert_eq!(chapters[1].start_ms, 600_000);
    }

    #[test]
    fn openbook_overflow_and_negative_chapters_are_skipped() {
        let json = r#"{
  "chapters": [
    {"title": "Valid", "start": 0, "end": 60000},
    {"title": "OverflowEnd", "start": 9223372036854775807, "duration": 1},
    {"title": "NegativeStart", "start": -5, "end": 60000},
    {"title": "NegativeDuration", "start": 60000, "duration": -1},
    {"title": "NegativeEnd", "start": 60000, "end": -1},
    {"title": "AlsoValid", "start": 60000, "duration": 60000}
  ]
}"#;
        let chapters = parse_openbook_sidecar(json);
        let titles: Vec<&str> = chapters.iter().map(|c| c.title.as_str()).collect();
        assert_eq!(titles, ["Valid", "AlsoValid"]);
        assert_eq!(chapters[1].end_ms, 120_000);
    }

    #[test]
    fn build_chapter_spans_skips_last_chapter_whose_end_overflows() {
        let chapters =
            build_chapter_spans(vec![("A".to_string(), 0), ("B".to_string(), i64::MAX)], 0);
        assert_eq!(chapters.len(), 1);
        assert_eq!(chapters[0].title, "A");
    }
}
