//! Audio format detection for the supported audiobook formats.

use std::path::Path;

/// The audio formats version 1 supports in the library.
///
/// The string form of each variant is the `format` value published in the
/// library contract (e.g. `"m4b"`).
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum AudioFormat {
    Mp3,
    M4b,
    M4a,
    Mp4,
    Opus,
}

impl AudioFormat {
    /// The canonical format identifier used in the shared book contract.
    pub fn as_str(self) -> &'static str {
        match self {
            AudioFormat::Mp3 => "mp3",
            AudioFormat::M4b => "m4b",
            AudioFormat::M4a => "m4a",
            AudioFormat::Mp4 => "mp4",
            AudioFormat::Opus => "opus",
        }
    }

    /// File extensions this format maps to, without the leading dot.
    pub fn extensions(self) -> &'static [&'static str] {
        match self {
            AudioFormat::Mp3 => &["mp3"],
            AudioFormat::M4b => &["m4b"],
            AudioFormat::M4a => &["m4a"],
            AudioFormat::Mp4 => &["mp4"],
            AudioFormat::Opus => &["opus"],
        }
    }
}

/// Detects the audio format from a path's file extension (case-insensitive).
///
/// Returns `None` for unsupported or extension-less files. Detection is
/// deliberately extension-based: the scanner only hands us files it already
/// matched, and content sniffing happens in the parser (see
/// [`crate::parse::parse_file`]) which rejects unreadable content.
pub fn from_path(path: &Path) -> Option<AudioFormat> {
    let extension = path.extension()?.to_str()?.to_ascii_lowercase();
    match extension.as_str() {
        "mp3" => Some(AudioFormat::Mp3),
        "m4b" => Some(AudioFormat::M4b),
        "m4a" => Some(AudioFormat::M4a),
        "mp4" => Some(AudioFormat::Mp4),
        "opus" => Some(AudioFormat::Opus),
        _ => None,
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::path::PathBuf;

    #[test]
    fn detects_all_supported_formats_case_insensitively() {
        assert_eq!(
            from_path(&PathBuf::from("book.mp3")),
            Some(AudioFormat::Mp3)
        );
        assert_eq!(
            from_path(&PathBuf::from("book.MP3")),
            Some(AudioFormat::Mp3)
        );
        assert_eq!(
            from_path(&PathBuf::from("book.m4b")),
            Some(AudioFormat::M4b)
        );
        assert_eq!(
            from_path(&PathBuf::from("book.m4a")),
            Some(AudioFormat::M4a)
        );
        assert_eq!(
            from_path(&PathBuf::from("book.mp4")),
            Some(AudioFormat::Mp4)
        );
        assert_eq!(
            from_path(&PathBuf::from("book.opus")),
            Some(AudioFormat::Opus)
        );
    }

    #[test]
    fn rejects_unsupported_extensions() {
        assert_eq!(from_path(&PathBuf::from("book.flac")), None);
        assert_eq!(from_path(&PathBuf::from("book.ogg")), None);
        assert_eq!(from_path(&PathBuf::from("book.wav")), None);
        assert_eq!(from_path(&PathBuf::from("notes.txt")), None);
        assert_eq!(from_path(&PathBuf::from("cover.png")), None);
    }

    #[test]
    fn rejects_missing_extension() {
        assert_eq!(from_path(&PathBuf::from("book")), None);
    }

    #[test]
    fn format_strings_match_contract() {
        assert_eq!(AudioFormat::Mp3.as_str(), "mp3");
        assert_eq!(AudioFormat::M4b.as_str(), "m4b");
        assert_eq!(AudioFormat::M4a.as_str(), "m4a");
        assert_eq!(AudioFormat::Mp4.as_str(), "mp4");
        assert_eq!(AudioFormat::Opus.as_str(), "opus");
    }
}
