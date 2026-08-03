//! Data model of the scanner's output, matching the shared library contract.
//!
//! Field-for-field this matches `audiobool-core`'s `BookSummary` (the DTO
//! Agent 1 publishes across flutter_rust_bridge). The scanner deliberately
//! does NOT depend on `audiobool-core`: the core crate will depend on this
//! scanner later, so a dependency here would form a cycle. The integration PR
//! converts `DiscoveredBook` to `BookSummary` with a trivial `From` impl.

use std::path::PathBuf;

use serde::{Deserialize, Serialize};

/// A book discovered by a scan, in the shared contract shape.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct DiscoveredBook {
    /// Stable identity; the scanner uses the content fingerprint, so the same
    /// file is always the same book.
    pub book_id: String,
    pub file_path: String,
    pub fingerprint: String,
    pub title: String,
    pub author: Option<String>,
    pub album: Option<String>,
    pub narrator: Option<String>,
    pub series: Option<String>,
    pub publisher: Option<String>,
    pub genre: Option<String>,
    pub year: Option<String>,
    pub description: Option<String>,
    /// Duration in whole milliseconds; `0` when the file is broken and duration is unknown.
    pub duration_ms: i64,
    /// Overall bitrate in kbps when the container reported it.
    pub bitrate_kbps: Option<i64>,
    /// Sample rate in Hz when the container reported it.
    pub sample_rate_hz: Option<i64>,
    /// One of `mp3`, `m4b`, `m4a`, `mp4`, `opus`.
    pub format: String,
    /// Path of the extracted cover art in the cover cache, if any.
    pub cover_art_path: Option<String>,
    /// File size in bytes.
    pub file_size: i64,
    /// File modification time as Unix milliseconds.
    pub modified_at: i64,
    /// Discovery time as Unix milliseconds.
    pub added_at: i64,
    /// Always `None` at discovery; the database owns playback history.
    pub last_played_at: Option<i64>,
    /// Resolved chapter metadata list.
    pub chapters: Vec<audiobool_metadata::ParsedChapter>,
}

/// One file the scanner knew about from a previous scan.
///
/// The caller (the database layer) persists these after each scan and passes
/// them back so the next scan can skip unchanged files without re-hashing or
/// re-parsing them.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct PriorFile {
    pub path: PathBuf,
    /// Size in bytes at the previous scan.
    pub size: u64,
    /// Modification time as Unix milliseconds at the previous scan.
    pub modified_at: i64,
    pub fingerprint: String,
}

/// A file whose content already exists in the library (same fingerprint).
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct DuplicateFile {
    /// The newly discovered file that was skipped.
    pub path: String,
    /// The previously known file with identical content.
    pub of_path: String,
}

/// A file that could not be hashed or parsed; the scan continued past it.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct ScanFailure {
    pub path: String,
    pub error: String,
}

/// One emitted progress tick while a scan is running.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct ScanProgress {
    /// Total number of supported audio files found by the walk.
    pub total: usize,
    /// Files processed so far (including skipped-unchanged ones).
    pub processed: usize,
    /// The file currently being fingerprinted or parsed, if any.
    pub current: Option<String>,
    /// Running counts so the last tick doubles as the scan summary.
    pub added: usize,
    pub duplicates: usize,
    pub failures: usize,
    pub removed: usize,
}

/// Everything that changed during one scan of the library folder.
#[derive(Debug, Clone, Default, PartialEq, Eq)]
pub struct ScanResult {
    /// Newly discovered or re-discovered (modified) books, ready to upsert.
    pub added: Vec<DiscoveredBook>,
    /// Files skipped because identical content is already known.
    pub duplicates: Vec<DuplicateFile>,
    /// Files that existed in the previous scan but are gone now.
    pub removed: Vec<String>,
    /// Files that were unchanged and carried over without re-parsing.
    pub unchanged: usize,
    /// Files that could not be processed; each one is skipped, not fatal.
    pub failures: Vec<ScanFailure>,
}
