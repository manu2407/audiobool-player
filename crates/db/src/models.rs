use thiserror::Error;

/// A database-level book record. The core crate maps this to its public DTO.
#[derive(Debug, Clone, PartialEq)]
pub struct BookRecord {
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
    /// Last saved playback position in ms, joined from playback_state.
    /// `None` when the book was never played; not stored on the row itself.
    pub resume_position_ms: Option<i64>,
    /// User-marked favorite. Preserved across rescans (never overwritten by
    /// scan upserts, mirroring added_at/last_played_at semantics).
    pub is_favorite: bool,
}

/// A database-level chapter record.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct ChapterRecord {
    pub chapter_id: String,
    pub book_id: String,
    pub title: String,
    pub start_ms: i64,
    pub end_ms: i64,
    pub chapter_index: usize,
}

/// The persisted folder used as the library scan root.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct ScanState {
    pub root_path: String,
    pub last_scan_at: i64,
}

/// The persisted playback position for one audiobook.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct PlaybackRecord {
    pub book_id: String,
    pub position_ms: i64,
    pub duration_ms: i64,
    pub updated_at: i64,
}

/// A timestamped bookmark with an optional note, attached to one audiobook.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct BookmarkRecord {
    pub id: i64,
    pub book_id: String,
    pub position_ms: i64,
    pub note: Option<String>,
    pub created_at: i64,
    pub updated_at: i64,
}

/// A saved audiobook from the Discovery Hub (legacy schema record).
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct SavedDiscoveryRecord {
    pub remote_id: String,
    pub title: String,
    pub author: String,
    pub cover_url: Option<String>,
    pub format: Option<String>,
    pub saved_at: i64,
}

/// Errors returned by the local database layer.
#[derive(Debug, Error)]
pub enum DatabaseError {
    #[error("SQLite operation failed: {0}")]
    Sqlite(#[from] rusqlite::Error),

    #[error("database schema version {found} is newer than supported version {supported}")]
    UnsupportedSchemaVersion { found: u32, supported: u32 },
}

/// A book table column that may be used for ordering search results.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum BookSort {
    AddedAt,
    Title,
    Author,
    Narrator,
    LastPlayedAt,
    DurationMs,
    FileSize,
}

impl BookSort {
    /// SQL column expression, always table-qualified to stay unambiguous.
    pub(crate) fn column(self) -> &'static str {
        match self {
            Self::AddedAt => "b.added_at",
            Self::Title => "b.title",
            Self::Author => "b.author",
            Self::Narrator => "b.narrator",
            Self::LastPlayedAt => "b.last_played_at",
            Self::DurationMs => "b.duration_ms",
            Self::FileSize => "f.file_size",
        }
    }

    /// Maps a wire name (e.g. `"last_played_at"`) to a sort key; unknown
    /// names fall back to `AddedAt` rather than failing the query.
    pub fn parse(name: &str) -> Option<Self> {
        match name {
            "added_at" => Some(Self::AddedAt),
            "title" => Some(Self::Title),
            "author" => Some(Self::Author),
            "narrator" => Some(Self::Narrator),
            "last_played_at" => Some(Self::LastPlayedAt),
            "duration_ms" => Some(Self::DurationMs),
            "file_size" => Some(Self::FileSize),
            _ => None,
        }
    }
}
