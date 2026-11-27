use audiobool_db::{BookRecord, BookmarkRecord, PlaybackRecord, ScanState};
use serde::{Deserialize, Serialize};

/// The stable book DTO shared with Flutter and future scanner modules.
#[derive(Debug, Clone, PartialEq, Serialize, Deserialize, Default)]
#[serde(default)]
pub struct BookSummary {
    pub book_id: String,
    pub file_path: String,
    pub fingerprint: String,
    pub title: String,
    pub author: Option<String>,
    pub album: Option<String>,
    pub narrator: Option<String>,
    pub series: Option<String>,
    pub series_position: Option<f64>,
    pub publisher: Option<String>,
    pub genre: Option<String>,
    pub year: Option<String>,
    pub description: Option<String>,
    pub duration_ms: i64,
    pub format: String,
    pub bitrate_kbps: Option<i64>,
    pub sample_rate_hz: Option<i64>,
    pub cover_art_path: Option<String>,
    pub file_size: i64,
    pub modified_at: i64,
    pub added_at: i64,
    pub last_played_at: Option<i64>,
    /// Last saved playback position in ms (`None` when never played).
    /// Read-only: written by playback state saves, surfaced on every listing.
    pub resume_position_ms: Option<i64>,
    /// User-marked favorite. Preserved across rescans.
    pub is_favorite: bool,
}

/// The stable library-folder DTO shared with Flutter.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct LibraryFolder {
    pub path: String,
    pub last_scan_at: i64,
}

/// The raw playback position persisted for one audiobook.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct PlaybackState {
    pub book_id: String,
    pub position_ms: i64,
    pub duration_ms: i64,
    pub updated_at: i64,
}

/// A saved position prepared for resuming with smart rewind applied.
#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
pub struct PlaybackResume {    pub book_id: String,
    pub saved_position_ms: i64,
    pub resume_position_ms: i64,
    pub duration_ms: i64,
    pub progress: f64,
    pub updated_at: i64,
}

impl PlaybackResume {
    /// Builds a resume point, limiting smart rewind to thirty seconds.
    pub fn from_record(record: PlaybackRecord, smart_rewind_ms: i64) -> Self {
        let rewind_ms = smart_rewind_ms.clamp(0, 30_000);
        let resume_position_ms = record.position_ms.saturating_sub(rewind_ms);
        let progress = if record.duration_ms > 0 {
            (resume_position_ms as f64 / record.duration_ms as f64).clamp(0.0, 1.0)
        } else {
            0.0
        };

        Self {
            book_id: record.book_id,
            saved_position_ms: record.position_ms,
            resume_position_ms,
            duration_ms: record.duration_ms,
            progress,
            updated_at: record.updated_at,
        }
    }
}

/// Everything the player needs to start one book, resolved in a single
/// native call (one settings read + one SQLite row).
#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
pub struct PrepareResume {
    /// Smart-rewind-applied position to seek to; `None` when nothing saved.
    pub resume_position_ms: Option<i64>,
    /// Raw saved position before rewind was applied.
    pub saved_position_ms: Option<i64>,
    /// Per-book speed override; `None` when unset so the global
    /// preference is left untouched.
    pub playback_speed: Option<f64>,
}

/// A timestamped bookmark with an optional note, tied to one audiobook.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct Bookmark {
    pub id: i64,
    pub book_id: String,
    pub position_ms: i64,
    pub note: Option<String>,
    pub created_at: i64,
    pub updated_at: i64,
}

impl From<BookmarkRecord> for Bookmark {
    fn from(bookmark: BookmarkRecord) -> Self {
        Self {
            id: bookmark.id,
            book_id: bookmark.book_id,
            position_ms: bookmark.position_ms,
            note: bookmark.note,
            created_at: bookmark.created_at,
            updated_at: bookmark.updated_at,
        }
    }
}

impl From<Bookmark> for BookmarkRecord {
    fn from(bookmark: Bookmark) -> Self {
        Self {
            id: bookmark.id,
            book_id: bookmark.book_id,
            position_ms: bookmark.position_ms,
            note: bookmark.note,
            created_at: bookmark.created_at,
            updated_at: bookmark.updated_at,
        }
    }
}

/// Summary of a folder scan operation.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct ScanSummary {
    pub added_count: usize,
    pub removed_count: usize,
    pub duplicate_count: usize,
    pub failure_count: usize,
}

/// One automatic library reconciliation emitted to Flutter.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct LibraryWatchEvent {
    /// Paths coalesced from the native event burst; empty for startup repair.
    pub changed_paths: Vec<String>,
    pub added_count: usize,
    pub removed_count: usize,
    pub duplicate_count: usize,
    pub failure_count: usize,
    /// Watcher or scan error; counts are zero when present.
    pub error: Option<String>,
}

impl LibraryWatchEvent {
    pub fn scanned(paths: Vec<std::path::PathBuf>, summary: ScanSummary) -> Self {
        Self {
            changed_paths: paths
                .into_iter()
                .map(|path| path.to_string_lossy().into_owned())
                .collect(),
            added_count: summary.added_count,
            removed_count: summary.removed_count,
            duplicate_count: summary.duplicate_count,
            failure_count: summary.failure_count,
            error: None,
        }
    }

    pub fn failed(error: impl ToString) -> Self {
        Self {
            changed_paths: Vec::new(),
            added_count: 0,
            removed_count: 0,
            duplicate_count: 0,
            failure_count: 0,
            error: Some(error.to_string()),
        }
    }
}

/// The stable chapter DTO shared across flutter_rust_bridge.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct Chapter {
    pub chapter_id: String,
    pub book_id: String,
    pub title: String,
    pub start_ms: i64,
    pub end_ms: i64,
    pub chapter_index: usize,
}

impl From<audiobool_db::ChapterRecord> for Chapter {
    fn from(ch: audiobool_db::ChapterRecord) -> Self {
        Self {
            chapter_id: ch.chapter_id,
            book_id: ch.book_id,
            title: ch.title,
            start_ms: ch.start_ms,
            end_ms: ch.end_ms,
            chapter_index: ch.chapter_index,
        }
    }
}

impl From<Chapter> for audiobool_db::ChapterRecord {
    fn from(ch: Chapter) -> Self {
        Self {
            chapter_id: ch.chapter_id,
            book_id: ch.book_id,
            title: ch.title,
            start_ms: ch.start_ms,
            end_ms: ch.end_ms,
            chapter_index: ch.chapter_index,
        }
    }
}

impl From<BookSummary> for BookRecord {
    fn from(book: BookSummary) -> Self {
        Self {
            book_id: book.book_id,
            file_path: book.file_path,
            fingerprint: book.fingerprint,
            title: book.title,
            author: book.author,
            album: book.album,
            narrator: book.narrator,
            series: book.series,
            series_position: book.series_position,
            publisher: book.publisher,
            genre: book.genre,
            year: book.year,
            description: book.description,
            duration_ms: book.duration_ms,
            format: book.format,
            bitrate_kbps: book.bitrate_kbps,
            sample_rate_hz: book.sample_rate_hz,
            cover_art_path: book.cover_art_path,
            file_size: book.file_size,
            modified_at: book.modified_at,
            added_at: book.added_at,
            last_played_at: book.last_played_at,
            resume_position_ms: book.resume_position_ms,
            is_favorite: book.is_favorite,
        }
    }
}

impl From<BookRecord> for BookSummary {
    fn from(book: BookRecord) -> Self {
        Self {
            book_id: book.book_id,
            file_path: book.file_path,
            fingerprint: book.fingerprint,
            title: book.title,
            author: book.author,
            album: book.album,
            narrator: book.narrator,
            series: book.series,
            series_position: book.series_position,
            publisher: book.publisher,
            genre: book.genre,
            year: book.year,
            description: book.description,
            duration_ms: book.duration_ms,
            format: book.format,
            bitrate_kbps: book.bitrate_kbps,
            sample_rate_hz: book.sample_rate_hz,
            cover_art_path: book.cover_art_path,
            file_size: book.file_size,
            modified_at: book.modified_at,
            added_at: book.added_at,
            last_played_at: book.last_played_at,
            resume_position_ms: book.resume_position_ms,
            is_favorite: book.is_favorite,
        }
    }
}

impl From<LibraryFolder> for ScanState {
    fn from(folder: LibraryFolder) -> Self {
        Self {
            root_path: folder.path,
            last_scan_at: folder.last_scan_at,
        }
    }
}

impl From<ScanState> for LibraryFolder {
    fn from(state: ScanState) -> Self {
        Self {
            path: state.root_path,
            last_scan_at: state.last_scan_at,
        }
    }
}

impl From<PlaybackRecord> for PlaybackState {
    fn from(state: PlaybackRecord) -> Self {
        Self {
            book_id: state.book_id,
            position_ms: state.position_ms,
            duration_ms: state.duration_ms,
            updated_at: state.updated_at,
        }
    }
}

impl From<PlaybackState> for PlaybackRecord {
    fn from(state: PlaybackState) -> Self {
        Self {
            book_id: state.book_id,
            position_ms: state.position_ms,
            duration_ms: state.duration_ms,
            updated_at: state.updated_at,
        }
    }
}
