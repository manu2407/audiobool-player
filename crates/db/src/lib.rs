use std::path::Path;
use std::time::Duration;

use rusqlite::{params, Connection, OptionalExtension, Row};
use rusqlite::types::Value;
use thiserror::Error;

/// The schema version used by the first local database release.
pub const CURRENT_SCHEMA_VERSION: u32 = 11;

const MIGRATIONS: &[(u32, &str)] = &[
    (
        1,
        r#"
CREATE TABLE books (
    book_id TEXT PRIMARY KEY NOT NULL,
    title TEXT NOT NULL,
    author TEXT,
    narrator TEXT,
    series TEXT,
    duration_ms INTEGER NOT NULL DEFAULT 0,
    cover_art_path TEXT,
    added_at INTEGER NOT NULL,
    last_played_at INTEGER
);

CREATE TABLE book_files (
    file_path TEXT PRIMARY KEY NOT NULL,
    book_id TEXT NOT NULL REFERENCES books(book_id) ON DELETE CASCADE,
    fingerprint TEXT NOT NULL,
    format TEXT NOT NULL,
    file_size INTEGER NOT NULL DEFAULT 0,
    modified_at INTEGER NOT NULL DEFAULT 0
);

CREATE INDEX book_files_book_id_idx ON book_files(book_id);
CREATE INDEX books_title_idx ON books(title COLLATE NOCASE);

CREATE TABLE library_scan_state (
    id INTEGER PRIMARY KEY CHECK (id = 1),
    root_path TEXT NOT NULL,
    last_scan_at INTEGER NOT NULL
);
"#,
    ),
    (
        2,
        r#"
CREATE TABLE chapters (
    chapter_id TEXT PRIMARY KEY NOT NULL,
    book_id TEXT NOT NULL REFERENCES books(book_id) ON DELETE CASCADE,
    title TEXT NOT NULL,
    start_ms INTEGER NOT NULL,
    end_ms INTEGER NOT NULL,
    chapter_index INTEGER NOT NULL
);

CREATE INDEX chapters_book_id_idx ON chapters(book_id, chapter_index);
"#,
    ),
    (
        3,
        r#"
CREATE TABLE playback_state (
    book_id TEXT PRIMARY KEY NOT NULL REFERENCES books(book_id) ON DELETE CASCADE,
    position_ms INTEGER NOT NULL DEFAULT 0 CHECK (position_ms >= 0),
    duration_ms INTEGER NOT NULL DEFAULT 0 CHECK (duration_ms >= 0),
    updated_at INTEGER NOT NULL
);
"#,
    ),
    (
        4,
        r#"
ALTER TABLE playback_state ADD COLUMN playback_speed REAL NOT NULL DEFAULT 1.0;

CREATE TABLE bookmarks (
    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
    book_id TEXT NOT NULL REFERENCES books(book_id) ON DELETE CASCADE,
    position_ms INTEGER NOT NULL,
    note TEXT,
    created_at INTEGER NOT NULL,
    updated_at INTEGER NOT NULL
);

CREATE INDEX bookmarks_book_id_idx ON bookmarks(book_id, position_ms);

CREATE TABLE settings (
    key TEXT PRIMARY KEY NOT NULL,
    value TEXT NOT NULL,
    updated_at INTEGER NOT NULL
);
"#,
    ),
    (
        5,
        r#"
CREATE TABLE waveforms (
    book_id TEXT PRIMARY KEY NOT NULL REFERENCES books(book_id) ON DELETE CASCADE,
    bar_count INTEGER NOT NULL,
    peaks BLOB NOT NULL,
    generated_at INTEGER NOT NULL
);
"#,
    ),
    (
        6,
        r#"
ALTER TABLE books ADD COLUMN album TEXT;
ALTER TABLE books ADD COLUMN publisher TEXT;
ALTER TABLE books ADD COLUMN genre TEXT;
ALTER TABLE books ADD COLUMN year TEXT;
ALTER TABLE books ADD COLUMN description TEXT;
ALTER TABLE book_files ADD COLUMN bitrate INTEGER;
ALTER TABLE book_files ADD COLUMN sample_rate INTEGER;
"#,
    ),
    (
        7,
        r#"
ALTER TABLE books ADD COLUMN is_favorite INTEGER NOT NULL DEFAULT 0;
"#,
    ),
    (
        8,
        r#"
CREATE TABLE discovery_saved_books (
    remote_id TEXT PRIMARY KEY NOT NULL,
    title TEXT NOT NULL,
    author TEXT NOT NULL,
    cover_url TEXT,
    format TEXT,
    saved_at INTEGER NOT NULL
);

CREATE TABLE discovery_feed_state (
    id INTEGER PRIMARY KEY CHECK (id = 1),
    feed_json TEXT NOT NULL,
    updated_at INTEGER NOT NULL
);
"#,
    ),
    (
        9,
        r#"
CREATE TABLE discovery_cache (
    category_key TEXT PRIMARY KEY NOT NULL,
    json_data TEXT NOT NULL,
    updated_at INTEGER NOT NULL
);

CREATE INDEX discovery_cache_updated_at_idx ON discovery_cache(updated_at);
"#,
    ),
    (
        10,
        r#"
ALTER TABLE books ADD COLUMN series_position REAL;
"#,
    ),
    (
        11,
        r#"
CREATE TABLE book_downloads (
    book_id TEXT PRIMARY KEY NOT NULL REFERENCES books(book_id) ON DELETE CASCADE,
    local_dir TEXT NOT NULL,
    tracks_json TEXT NOT NULL,
    total_bytes INTEGER NOT NULL,
    downloaded_at INTEGER NOT NULL
);
"#,
    ),
];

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

/// A saved audiobook from the Discovery Hub (user wishlist).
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

/// Owns the SQLite connection and applies schema migrations on open.
pub struct Database {
    connection: Connection,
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
    fn column(self) -> &'static str {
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

/// The shared SELECT column list for book queries. New columns go last so
/// positional readers stay obvious. Playback position rides along via a
/// LEFT JOIN so every listing (including search) carries progress + favorite
/// state without extra queries.
const BOOK_SELECT: &str = "
SELECT
    b.book_id, f.file_path, f.fingerprint, b.title, b.author, b.album,
    b.narrator, b.series, b.publisher, b.genre, b.year, b.description,
    b.duration_ms, f.format, f.bitrate, f.sample_rate, b.cover_art_path,
    f.file_size, f.modified_at, b.added_at, b.last_played_at,
    ps.position_ms, b.is_favorite, b.series_position
FROM books AS b
JOIN book_files AS f ON f.file_path = (
    SELECT MIN(file_path) FROM book_files WHERE book_id = b.book_id
)
LEFT JOIN playback_state AS ps ON ps.book_id = b.book_id
";

impl Database {
    /// Opens or creates a database at [path].
    pub fn open(path: impl AsRef<Path>) -> Result<Self, DatabaseError> {
        let connection = Connection::open(path)?;
        Self::from_connection(connection)
    }

    /// Creates an isolated in-memory database for tests and previews.
    pub fn open_in_memory() -> Result<Self, DatabaseError> {
        Self::from_connection(Connection::open_in_memory()?)
    }

    fn from_connection(mut connection: Connection) -> Result<Self, DatabaseError> {
        connection.busy_timeout(Duration::from_secs(5))?;
        connection.execute_batch(
            "PRAGMA foreign_keys = ON;\n\
             PRAGMA journal_mode = WAL;\n\
             PRAGMA synchronous = NORMAL;\n\
             PRAGMA cache_size = -2000;\n\
             PRAGMA temp_store = MEMORY;\n\
             PRAGMA mmap_size = 16777216;",
        )?;
        apply_migrations(&mut connection)?;
        Ok(Self { connection })
    }

    /// Returns the schema version after migrations have been applied.
    pub fn schema_version(&self) -> Result<u32, DatabaseError> {
        let version = self.connection.query_row(
            "SELECT COALESCE(MAX(version), 0) FROM schema_migrations",
            [],
            |row| row.get::<_, u32>(0),
        )?;
        Ok(version)
    }

    /// Exposes the underlying SQLite connection for diagnostics, query planning, and benchmarks.
    pub fn connection(&self) -> &Connection {
        &self.connection
    }

    /// Inserts or updates one book and its current file record atomically.
    pub fn upsert_book(&mut self, book: &BookRecord) -> Result<(), DatabaseError> {
        let transaction = self.connection.transaction()?;
        transaction.execute(
            r#"
INSERT INTO books (
    book_id, title, author, album, narrator, series, series_position, publisher, genre,
    year, description, duration_ms,
    cover_art_path, added_at, last_played_at, is_favorite
) VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9, ?10, ?11, ?12, ?13, ?14, ?15, ?16)
ON CONFLICT(book_id) DO UPDATE SET
    title = excluded.title,
    author = excluded.author,
    album = excluded.album,
    narrator = excluded.narrator,
    series = excluded.series,
    series_position = excluded.series_position,
    publisher = excluded.publisher,
    genre = excluded.genre,
    year = excluded.year,
    description = excluded.description,
    duration_ms = excluded.duration_ms,
    cover_art_path = COALESCE(excluded.cover_art_path, books.cover_art_path),
    added_at = MIN(books.added_at, excluded.added_at),
    last_played_at = COALESCE(excluded.last_played_at, books.last_played_at),
    is_favorite = books.is_favorite
"#,
            params![
                book.book_id,
                book.title,
                book.author,
                book.album,
                book.narrator,
                book.series,
                book.series_position,
                book.publisher,
                book.genre,
                book.year,
                book.description,
                book.duration_ms,
                book.cover_art_path,
                book.added_at,
                book.last_played_at,
                book.is_favorite as i64,
            ],
        )?;
        if book.file_path.starts_with("http://") || book.file_path.starts_with("https://") {
            transaction.execute(
                "DELETE FROM book_files WHERE book_id = ?1 AND (file_path LIKE 'http://%' OR file_path LIKE 'https://%') AND file_path != ?2",
                params![book.book_id, book.file_path],
            )?;
        }
        transaction.execute(
            r#"
INSERT INTO book_files (
    file_path, book_id, fingerprint, format, bitrate, sample_rate,
    file_size, modified_at
) VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8)
ON CONFLICT(file_path) DO UPDATE SET
    book_id = excluded.book_id,
    fingerprint = excluded.fingerprint,
    format = excluded.format,
    bitrate = excluded.bitrate,
    sample_rate = excluded.sample_rate,
    file_size = excluded.file_size,
    modified_at = excluded.modified_at
"#,
            params![
                book.file_path,
                book.book_id,
                book.fingerprint,
                book.format,
                book.bitrate_kbps,
                book.sample_rate_hz,
                book.file_size,
                book.modified_at,
            ],
        )?;
        transaction.commit()?;
        Ok(())
    }

    /// Marks or unmarks a book as favorite. Scan upserts never touch this
    /// flag, so user favorites survive rescans and remuxes.
    pub fn set_favorite(&mut self, book_id: &str, favorite: bool) -> Result<(), DatabaseError> {
        self.connection.execute(
            "UPDATE books SET is_favorite = ?1 WHERE book_id = ?2",
            params![favorite as i64, book_id],
        )?;
        Ok(())
    }

    /// Relinks an indexed book after its file is renamed without replacing
    /// the book row, so chapters, playback state, and bookmarks are retained.
    pub fn relocate_file(
        &mut self,
        old_path: &str,
        new_path: &str,
        file_size: i64,
        modified_at: i64,
    ) -> Result<(), DatabaseError> {
        let transaction = self.connection.transaction()?;
        transaction.execute("DELETE FROM book_files WHERE file_path = ?1", params![new_path])?;
        transaction.execute(
            r#"
UPDATE book_files
SET file_path = ?1, file_size = ?2, modified_at = ?3
WHERE file_path = ?4
"#,
            params![new_path, file_size, modified_at, old_path],
        )?;
        transaction.commit()?;
        Ok(())
    }

/// Searches and pages the library entirely in SQL.
///
/// `query` matches title, author, narrator, and chapter titles with a
/// case-insensitive substring (`%query%`); `%`/`_`/`\` in the query are
/// escaped so they match literally. Chapter matching is an `EXISTS` subquery
/// on the chapters table for the same book, reusing the single escaped
/// parameter (no extra bind, no extra query). `sort`/`desc` select the
/// ordering (whitelisted columns only), and `limit`/`offset` page the results
/// for large libraries.
pub fn search_books(
    &self,
    query: Option<&str>,
    sort: BookSort,
    desc: bool,
    limit: Option<u32>,
    offset: u32,
) -> Result<Vec<BookRecord>, DatabaseError> {
    let mut sql = String::from(BOOK_SELECT);
    let mut values: Vec<Value> = Vec::new();
    let mut index = 1usize;

    if let Some(raw) = query.map(str::trim).filter(|q| !q.is_empty()) {
        let escaped = raw
            .replace('\\', "\\\\")
            .replace('%', "\\%")
            .replace('_', "\\_");
        sql.push_str(&format!(
            " WHERE (b.title LIKE ?{index} ESCAPE '\\' COLLATE NOCASE \
             OR b.author LIKE ?{index} ESCAPE '\\' COLLATE NOCASE \
             OR b.narrator LIKE ?{index} ESCAPE '\\' COLLATE NOCASE \
             OR EXISTS (SELECT 1 FROM chapters \
             WHERE chapters.book_id = b.book_id \
             AND chapters.title LIKE ?{index} ESCAPE '\\' COLLATE NOCASE))"
        ));
        values.push(Value::Text(format!("%{escaped}%")));
        index += 1;
    }

    let direction = if desc { "DESC" } else { "ASC" };
    sql.push_str(&format!(
        " ORDER BY {} {direction}, b.title COLLATE NOCASE ASC",
        sort.column()
    ));

    let limit_value = limit.map(i64::from).unwrap_or(-1);
    sql.push_str(&format!(" LIMIT ?{index} OFFSET ?{}", index + 1));
    values.push(Value::Integer(limit_value));
    values.push(Value::Integer(i64::from(offset)));

    let mut statement = self.connection.prepare(&sql)?;
    let rows = statement.query_map(rusqlite::params_from_iter(values.iter()), book_from_row)?;
    rows.collect::<Result<Vec<_>, _>>()
        .map_err(DatabaseError::from)
}

/// Returns books ordered by most recently added, then title.
pub fn list_books(&self) -> Result<Vec<BookRecord>, DatabaseError> {
    let mut statement = self.connection.prepare(&format!(
        "{BOOK_SELECT}ORDER BY b.added_at DESC, b.title COLLATE NOCASE ASC"
    ))?;
    let rows = statement.query_map([], book_from_row)?;
    rows.collect::<Result<Vec<_>, _>>()
        .map_err(DatabaseError::from)
}

    /// Removes a file while retaining the orphaned book row as a tombstone.
    /// Playback state, bookmarks, chapters, and waveforms can then survive a
    /// transient unmount and be reused if the file reappears.
    pub fn remove_file(&mut self, file_path: &str) -> Result<(), DatabaseError> {
        let transaction = self.connection.transaction()?;
        transaction.execute(
            "DELETE FROM book_files WHERE file_path = ?1",
            params![file_path],
        )?;
        transaction.commit()?;
        Ok(())
    }

    /// Saves the selected library folder and its scan timestamp.
    pub fn set_scan_state(&mut self, state: &ScanState) -> Result<(), DatabaseError> {
        self.connection.execute(
            r#"
INSERT INTO library_scan_state (id, root_path, last_scan_at)
VALUES (1, ?1, ?2)
ON CONFLICT(id) DO UPDATE SET
    root_path = excluded.root_path,
    last_scan_at = excluded.last_scan_at
"#,
            params![state.root_path, state.last_scan_at],
        )?;
        Ok(())
    }

    /// Saves the selected library folder, if one has been saved.
    pub fn scan_state(&self) -> Result<Option<ScanState>, DatabaseError> {
        self.connection
            .query_row(
                "SELECT root_path, last_scan_at FROM library_scan_state WHERE id = 1",
                [],
                |row| {
                    Ok(ScanState {
                        root_path: row.get(0)?,
                        last_scan_at: row.get(1)?,
                    })
                },
            )
            .optional()
            .map_err(DatabaseError::from)
    }

    /// Saves the current playback position for a book.
    pub fn save_playback_state(&mut self, state: &PlaybackRecord) -> Result<(), DatabaseError> {
        let position_ms = state.position_ms.max(0);
        let duration_ms = state.duration_ms.max(0);
        let transaction = self.connection.transaction()?;
        transaction.execute(
            r#"
INSERT INTO playback_state (book_id, position_ms, duration_ms, updated_at)
VALUES (?1, ?2, ?3, ?4)
ON CONFLICT(book_id) DO UPDATE SET
    position_ms = excluded.position_ms,
    duration_ms = CASE WHEN excluded.duration_ms > 0 THEN excluded.duration_ms ELSE playback_state.duration_ms END,
    updated_at = excluded.updated_at
"#,
            params![state.book_id, position_ms, duration_ms, state.updated_at],
        )?;
        transaction.execute(
            "UPDATE books SET last_played_at = ?1 WHERE book_id = ?2",
            params![state.updated_at, state.book_id],
        )?;
        transaction.commit()?;
        Ok(())
    }

    /// Returns the raw saved playback position for a book.
    pub fn playback_state(&self, book_id: &str) -> Result<Option<PlaybackRecord>, DatabaseError> {
        self.connection
            .query_row(
                r#"
SELECT book_id, position_ms, duration_ms, updated_at
FROM playback_state
WHERE book_id = ?1
"#,
                params![book_id],
                playback_from_row,
            )
            .optional()
            .map_err(DatabaseError::from)
    }

    /// Returns position, duration, timestamp and speed for one book in a
    /// single row read — everything `prepare_resume` needs without a second query.
    pub fn playback_resume_row(
        &self,
        book_id: &str,
    ) -> Result<Option<(i64, i64, i64, f64)>, DatabaseError> {
        self.connection
            .query_row(
                r#"
SELECT position_ms, duration_ms, updated_at, playback_speed
FROM playback_state
WHERE book_id = ?1
"#,
                params![book_id],
                |row| Ok((row.get(0)?, row.get(1)?, row.get(2)?, row.get(3)?)),
            )
            .optional()
            .map_err(DatabaseError::from)
    }

    /// Saves all chapters for [book_id], replacing any existing chapters.
    pub fn save_chapters(
        &mut self,
        book_id: &str,
        chapters: &[ChapterRecord],
    ) -> Result<(), DatabaseError> {
        let transaction = self.connection.transaction()?;
        transaction.execute("DELETE FROM chapters WHERE book_id = ?1", params![book_id])?;
        {
            let mut insert = transaction.prepare_cached(
                r#"
INSERT INTO chapters (
    chapter_id, book_id, title, start_ms, end_ms, chapter_index
) VALUES (?1, ?2, ?3, ?4, ?5, ?6)
"#,
            )?;
            for ch in chapters {
                insert.execute(params![
                    ch.chapter_id,
                    ch.book_id,
                    ch.title,
                    ch.start_ms,
                    ch.end_ms,
                    ch.chapter_index as i64,
                ])?;
            }
        }
        transaction.commit()?;
        Ok(())
    }

    /// Returns the canonical file path recorded for [book_id], if indexed.
    pub fn book_file_path(&self, book_id: &str) -> Result<Option<String>, DatabaseError> {
        self.connection
            .query_row(
                r#"
SELECT f.file_path
FROM book_files AS f
WHERE f.book_id = ?1
ORDER BY f.file_path ASC
LIMIT 1
"#,
                params![book_id],
                |row| row.get(0),
            )
            .optional()
            .map_err(DatabaseError::from)
    }

    /// Returns ids of books that have no indexed chapters, in one query.
    ///
    /// Callers previously looped [`Self::list_chapters`] per book (N+1) to
    /// find these; this keeps every scan O(1) queries regardless of library size.
    pub fn chapterless_book_ids(&self) -> Result<Vec<String>, DatabaseError> {
        let mut statement = self.connection.prepare(
            r#"
SELECT b.book_id
FROM books AS b
WHERE NOT EXISTS (SELECT 1 FROM chapters WHERE book_id = b.book_id)
ORDER BY b.book_id ASC
"#,
        )?;
        let rows = statement.query_map([], |row| row.get::<_, String>(0))?;
        rows.collect::<Result<Vec<_>, _>>()
            .map_err(DatabaseError::from)
    }

    /// Returns chapters for [book_id] ordered by index.
    pub fn list_chapters(&self, book_id: &str) -> Result<Vec<ChapterRecord>, DatabaseError> {
        let mut statement = self.connection.prepare(
            r#"
SELECT chapter_id, book_id, title, start_ms, end_ms, chapter_index
FROM chapters
WHERE book_id = ?1
ORDER BY chapter_index ASC
"#,
        )?;
        let rows = statement.query_map(params![book_id], |row| {
            let idx: i64 = row.get(5)?;
            let chapter_index = usize::try_from(idx)
                .map_err(|_| rusqlite::Error::IntegralValueOutOfRange(5, idx))?;
            Ok(ChapterRecord {
                chapter_id: row.get(0)?,
                book_id: row.get(1)?,
                title: row.get(2)?,
                start_ms: row.get(3)?,
                end_ms: row.get(4)?,
                chapter_index,
            })
        })?;
        rows.collect::<Result<Vec<_>, _>>()
            .map_err(DatabaseError::from)
    }

    /// Inserts a bookmark and returns its row id.
    pub fn add_bookmark(
        &mut self,
        book_id: &str,
        position_ms: i64,
        note: Option<&str>,
    ) -> Result<i64, DatabaseError> {
        let now = now_ms();
        self.connection.execute(
            r#"
INSERT INTO bookmarks (book_id, position_ms, note, created_at, updated_at)
VALUES (?1, ?2, ?3, ?4, ?4)
"#,
            params![book_id, position_ms, note, now],
        )?;
        Ok(self.connection.last_insert_rowid())
    }

    /// Returns all bookmarks for [book_id] ordered by position.
    pub fn list_bookmarks(&self, book_id: &str) -> Result<Vec<BookmarkRecord>, DatabaseError> {
        let mut statement = self.connection.prepare(
            r#"
SELECT id, book_id, position_ms, note, created_at, updated_at
FROM bookmarks
WHERE book_id = ?1
ORDER BY position_ms ASC, id ASC
"#,
        )?;
        let rows = statement.query_map(params![book_id], |row| {
            Ok(BookmarkRecord {
                id: row.get(0)?,
                book_id: row.get(1)?,
                position_ms: row.get(2)?,
                note: row.get(3)?,
                created_at: row.get(4)?,
                updated_at: row.get(5)?,
            })
        })?;
        rows.collect::<Result<Vec<_>, _>>()
            .map_err(DatabaseError::from)
    }

    /// Replaces the note of one bookmark; `None` clears it.
    pub fn update_bookmark_note(
        &mut self,
        id: i64,
        note: Option<&str>,
    ) -> Result<(), DatabaseError> {
        self.connection.execute(
            "UPDATE bookmarks SET note = ?1, updated_at = ?2 WHERE id = ?3",
            params![note, now_ms(), id],
        )?;
        Ok(())
    }

    /// Deletes one bookmark by id.
    pub fn delete_bookmark(&mut self, id: i64) -> Result<(), DatabaseError> {
        self.connection
            .execute("DELETE FROM bookmarks WHERE id = ?1", params![id])?;
        Ok(())
    }

    /// Saves the per-book playback speed without creating a fake resume row.
    pub fn save_playback_speed(&mut self, book_id: &str, speed: f64) -> Result<(), DatabaseError> {
        self.connection.execute(
            r#"
UPDATE playback_state
SET playback_speed = ?2, updated_at = ?3
WHERE book_id = ?1
"#,
            params![book_id, speed, now_ms()],
        )?;
        Ok(())
    }

    /// Returns the per-book playback speed, or `1.0` when unset.
    pub fn playback_speed(&self, book_id: &str) -> Result<f64, DatabaseError> {
        let speed = self
            .connection
            .query_row(
                "SELECT playback_speed FROM playback_state WHERE book_id = ?1",
                params![book_id],
                |row| row.get::<_, f64>(0),
            )
            .optional()?
            .unwrap_or(1.0);
        Ok(speed)
    }

    /// Sets one global settings value, upserting on conflict.
    pub fn set_setting(&mut self, key: &str, value: &str) -> Result<(), DatabaseError> {
        self.connection.execute(
            r#"
INSERT INTO settings (key, value, updated_at)
VALUES (?1, ?2, ?3)
ON CONFLICT(key) DO UPDATE SET
    value = excluded.value,
    updated_at = excluded.updated_at
"#,
            params![key, value, now_ms()],
        )?;
        Ok(())
    }

    /// Returns one global settings value, if set.
    pub fn setting(&self, key: &str) -> Result<Option<String>, DatabaseError> {
        self.connection
            .query_row(
                "SELECT value FROM settings WHERE key = ?1",
                params![key],
                |row| row.get(0),
            )
            .optional()
            .map_err(DatabaseError::from)
    }

    /// Saves the decoded waveform peaks for one book, replacing any previous
    /// peaks.
    pub fn save_waveform(&mut self, book_id: &str, peaks: &[f32]) -> Result<(), DatabaseError> {
        let bytes: Vec<u8> = peaks
            .iter()
            .flat_map(|peak| peak.to_le_bytes())
            .collect();
        self.connection.execute(
            r#"
INSERT INTO waveforms (book_id, bar_count, peaks, generated_at)
VALUES (?1, ?2, ?3, ?4)
ON CONFLICT(book_id) DO UPDATE SET
    bar_count = excluded.bar_count,
    peaks = excluded.peaks,
    generated_at = excluded.generated_at
"#,
            params![book_id, peaks.len() as i64, bytes, now_ms()],
        )?;
        Ok(())
    }

    /// Returns the cached waveform peaks for one book, if any.
    pub fn waveform(&self, book_id: &str) -> Result<Option<Vec<f32>>, DatabaseError> {
        let bytes: Option<Vec<u8>> = self
            .connection
            .query_row(
                "SELECT peaks FROM waveforms WHERE book_id = ?1",
                params![book_id],
                |row| row.get(0),
            )
            .optional()?;
        Ok(bytes.map(|bytes| {
            bytes
                .chunks_exact(4)
                .map(|chunk| f32::from_le_bytes([chunk[0], chunk[1], chunk[2], chunk[3]]))
                .collect()
        }))
    }

    /// Returns the pre-materialized Discover feed JSON snapshot if present.
    pub fn get_materialized_discover_feed(&self) -> Result<Option<String>, DatabaseError> {
        let feed: Option<String> = self
            .connection
            .query_row(
                "SELECT feed_json FROM discovery_feed_state WHERE id = 1",
                [],
                |row| row.get(0),
            )
            .optional()?;
        Ok(feed)
    }

    /// Saves the pre-materialized Discover feed JSON snapshot for 0ms startup loading.
    pub fn set_materialized_discover_feed(&mut self, feed_json: &str) -> Result<(), DatabaseError> {
        self.connection.execute(
            r#"
INSERT INTO discovery_feed_state (id, feed_json, updated_at)
VALUES (1, ?1, ?2)
ON CONFLICT(id) DO UPDATE SET
    feed_json = excluded.feed_json,
    updated_at = excluded.updated_at
"#,
            params![feed_json, now_ms()],
        )?;
        Ok(())
    }

    /// Returns all books saved by the user from Discovery.
    pub fn list_saved_discoveries(&self) -> Result<Vec<SavedDiscoveryRecord>, DatabaseError> {
        let mut statement = self.connection.prepare(
            r#"
SELECT remote_id, title, author, cover_url, format, saved_at
FROM discovery_saved_books
ORDER BY saved_at DESC
"#,
        )?;
        let rows = statement.query_map([], |row| {
            Ok(SavedDiscoveryRecord {
                remote_id: row.get(0)?,
                title: row.get(1)?,
                author: row.get(2)?,
                cover_url: row.get(3)?,
                format: row.get(4)?,
                saved_at: row.get(5)?,
            })
        })?;
        rows.collect::<Result<Vec<_>, _>>().map_err(DatabaseError::from)
    }

    /// Adds or updates one saved book in the Discovery wishlist.
    pub fn save_discovery_book(&mut self, book: &SavedDiscoveryRecord) -> Result<(), DatabaseError> {
        self.connection.execute(
            r#"
INSERT INTO discovery_saved_books (remote_id, title, author, cover_url, format, saved_at)
VALUES (?1, ?2, ?3, ?4, ?5, ?6)
ON CONFLICT(remote_id) DO UPDATE SET
    title = excluded.title,
    author = excluded.author,
    cover_url = excluded.cover_url,
    format = excluded.format,
    saved_at = excluded.saved_at
"#,
            params![
                book.remote_id,
                book.title,
                book.author,
                book.cover_url,
                book.format,
                book.saved_at
            ],
        )?;
        Ok(())
    }

    /// Removes one saved book from the Discovery wishlist.
    pub fn remove_saved_discovery_book(&mut self, remote_id: &str) -> Result<(), DatabaseError> {
        self.connection.execute(
            "DELETE FROM discovery_saved_books WHERE remote_id = ?1",
            params![remote_id],
        )?;
        Ok(())
    }

    /// Reads a cached live-catalog payload (JSON) by category key.
    pub fn get_discovery_cache(
        &self,
        category_key: &str,
    ) -> Result<Option<String>, DatabaseError> {
        self.connection
            .query_row(
                "SELECT json_data FROM discovery_cache WHERE category_key = ?1",
                params![category_key],
                |row| row.get(0),
            )
            .optional()
            .map_err(DatabaseError::from)
    }

    /// Stores a live-catalog payload (JSON) by category key for instant
    /// subsequent launch and offline use.
    pub fn set_discovery_cache(
        &mut self,
        category_key: &str,
        json_data: &str,
    ) -> Result<(), DatabaseError> {
        self.connection.execute(
            r#"
INSERT INTO discovery_cache (category_key, json_data, updated_at)
VALUES (?1, ?2, ?3)
ON CONFLICT(category_key) DO UPDATE SET
    json_data = excluded.json_data,
    updated_at = excluded.updated_at
"#,
            params![category_key, json_data, now_ms()],
        )?;
        Ok(())
    }

    /// Clears every cached live-catalog payload.
    pub fn clear_discovery_cache(&mut self) -> Result<(), DatabaseError> {
        self.connection.execute("DELETE FROM discovery_cache", [])?;
        Ok(())
    }

    pub fn save_book_download(
        &mut self,
        book_id: &str,
        local_dir: &str,
        tracks_json: &str,
        total_bytes: i64,
        downloaded_at: i64,
    ) -> Result<(), DatabaseError> {
        self.connection.execute(
            r#"
INSERT INTO book_downloads (book_id, local_dir, tracks_json, total_bytes, downloaded_at)
VALUES (?1, ?2, ?3, ?4, ?5)
ON CONFLICT(book_id) DO UPDATE SET
    local_dir = excluded.local_dir,
    tracks_json = excluded.tracks_json,
    total_bytes = excluded.total_bytes,
    downloaded_at = excluded.downloaded_at
"#,
            params![book_id, local_dir, tracks_json, total_bytes, downloaded_at],
        )?;
        Ok(())
    }

    pub fn remove_book_download(&mut self, book_id: &str) -> Result<(), DatabaseError> {
        self.connection.execute(
            "DELETE FROM book_downloads WHERE book_id = ?1",
            params![book_id],
        )?;
        Ok(())
    }

    pub fn get_book_download(
        &self,
        book_id: &str,
    ) -> Result<Option<(String, String, i64, i64)>, DatabaseError> {
        self.connection
            .query_row(
                "SELECT local_dir, tracks_json, total_bytes, downloaded_at FROM book_downloads WHERE book_id = ?1",
                params![book_id],
                |row| Ok((row.get(0)?, row.get(1)?, row.get(2)?, row.get(3)?)),
            )
            .optional()
            .map_err(DatabaseError::from)
    }

    pub fn list_downloaded_book_ids(&self) -> Result<Vec<String>, DatabaseError> {
        let mut stmt = self
            .connection
            .prepare("SELECT book_id FROM book_downloads")?;
        let rows = stmt
            .query_map([], |row| row.get::<_, String>(0))?
            .collect::<Result<Vec<_>, _>>()?;
        Ok(rows)
    }

    pub fn list_book_downloads(&self) -> Result<Vec<(String, String, i64, i64)>, DatabaseError> {
        let mut stmt = self
            .connection
            .prepare("SELECT book_id, local_dir, total_bytes, downloaded_at FROM book_downloads ORDER BY downloaded_at DESC")?;
        let rows = stmt
            .query_map([], |row| Ok((row.get(0)?, row.get(1)?, row.get(2)?, row.get(3)?)))?
            .collect::<Result<Vec<_>, _>>()?;
        Ok(rows)
    }
}

fn now_ms() -> i64 {
    std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map(|d| d.as_millis() as i64)
        .expect("system clock is before the Unix epoch")
}

fn apply_migrations(connection: &mut Connection) -> Result<(), DatabaseError> {
    connection.execute_batch(
        r#"
CREATE TABLE IF NOT EXISTS schema_migrations (
    version INTEGER PRIMARY KEY NOT NULL,
    applied_at INTEGER NOT NULL
);
"#,
    )?;
    let current = connection.query_row(
        "SELECT COALESCE(MAX(version), 0) FROM schema_migrations",
        [],
        |row| row.get::<_, u32>(0),
    )?;
    if current > CURRENT_SCHEMA_VERSION {
        return Err(DatabaseError::UnsupportedSchemaVersion {
            found: current,
            supported: CURRENT_SCHEMA_VERSION,
        });
    }

    for (version, sql) in MIGRATIONS.iter().filter(|(version, _)| *version > current) {
        let transaction = connection.transaction()?;
        transaction.execute_batch(sql)?;
        transaction.execute(
            "INSERT INTO schema_migrations (version, applied_at) VALUES (?1, strftime('%s', 'now'))",
            params![*version],
        )?;
        transaction.commit()?;
    }
    Ok(())
}

fn book_from_row(row: &Row<'_>) -> rusqlite::Result<BookRecord> {
    Ok(BookRecord {
        book_id: row.get(0)?,
        file_path: row.get(1)?,
        fingerprint: row.get(2)?,
        title: row.get(3)?,
        author: row.get(4)?,
        album: row.get(5)?,
        narrator: row.get(6)?,
        series: row.get(7)?,
        publisher: row.get(8)?,
        genre: row.get(9)?,
        year: row.get(10)?,
        description: row.get(11)?,
        duration_ms: row.get(12)?,
        format: row.get(13)?,
        bitrate_kbps: row.get(14)?,
        sample_rate_hz: row.get(15)?,
        cover_art_path: row.get(16)?,
        file_size: row.get(17)?,
        modified_at: row.get(18)?,
        added_at: row.get(19)?,
        last_played_at: row.get(20)?,
        resume_position_ms: row.get(21)?,
        is_favorite: row.get::<_, i64>(22)? != 0,
        series_position: row.get(23)?,
    })
}

fn playback_from_row(row: &Row<'_>) -> rusqlite::Result<PlaybackRecord> {
    Ok(PlaybackRecord {
        book_id: row.get(0)?,
        position_ms: row.get(1)?,
        duration_ms: row.get(2)?,
        updated_at: row.get(3)?,
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    fn sample_book() -> BookRecord {
        BookRecord {
            book_id: "book-1".to_string(),
            file_path: "/library/book.m4b".to_string(),
            fingerprint: "hash-1".to_string(),
            title: "A Book".to_string(),
            author: Some("An Author".to_string()),
            album: Some("A Collection".to_string()),
            narrator: Some("A Narrator".to_string()),
            series: None,
            series_position: None,
            publisher: Some("A Publisher".to_string()),
            genre: Some("Fantasy".to_string()),
            year: Some("2026".to_string()),
            description: Some("A description".to_string()),
            duration_ms: 3_600_000,
            format: "m4b".to_string(),
            bitrate_kbps: Some(128),
            sample_rate_hz: Some(44_100),
            cover_art_path: None,
            file_size: 42,
            modified_at: 100,
            added_at: 100,
            last_played_at: None,
            resume_position_ms: None,
            is_favorite: false,
        }
    }

    #[test]
    fn creates_schema_and_applies_current_version() {
        let database = Database::open_in_memory().unwrap();

        assert_eq!(database.schema_version().unwrap(), CURRENT_SCHEMA_VERSION);
        assert!(database.scan_state().unwrap().is_none());
        assert!(database.playback_state("missing").unwrap().is_none());
    }

    #[test]
    fn upgrades_v1_database_through_current_schema() {
        let connection = Connection::open_in_memory().unwrap();
        connection
            .execute_batch(
                "CREATE TABLE schema_migrations (version INTEGER PRIMARY KEY NOT NULL, applied_at INTEGER NOT NULL);",
            )
            .unwrap();
        connection.execute_batch(MIGRATIONS[0].1).unwrap();
        connection
            .execute(
                "INSERT INTO schema_migrations (version, applied_at) VALUES (1, 1)",
                [],
            )
            .unwrap();

        let database = Database::from_connection(connection).unwrap();
        assert_eq!(database.schema_version().unwrap(), CURRENT_SCHEMA_VERSION);
        assert_eq!(
            database
                .connection
                .query_row(
                    "SELECT COUNT(*) FROM pragma_table_info('books') WHERE name IN ('album', 'description')",
                    [],
                    |row| row.get::<_, i64>(0),
                )
                .unwrap(),
            2
        );
        assert_eq!(
            database
                .connection
                .query_row(
                    "SELECT COUNT(*) FROM pragma_table_info('book_files') WHERE name IN ('bitrate', 'sample_rate')",
                    [],
                    |row| row.get::<_, i64>(0),
                )
                .unwrap(),
            2
        );
    }

    #[test]
    fn upserts_lists_and_removes_a_book_file() {
        let mut database = Database::open_in_memory().unwrap();
        let book = sample_book();

        database.upsert_book(&book).unwrap();
        assert_eq!(database.list_books().unwrap(), vec![book.clone()]);

        let mut updated = book.clone();
        updated.title = "An Updated Book".to_string();
        database.upsert_book(&updated).unwrap();
        assert_eq!(database.list_books().unwrap(), vec![updated]);

        database.remove_file("/library/book.m4b").unwrap();
        assert!(database.list_books().unwrap().is_empty());
    }

    #[test]
    fn relocating_a_file_preserves_book_relations() {
        let mut database = Database::open_in_memory().unwrap();
        let book = sample_book();
        database.upsert_book(&book).unwrap();
        database
            .save_playback_state(&PlaybackRecord {
                book_id: book.book_id.clone(),
                position_ms: 90_000,
                duration_ms: book.duration_ms,
                updated_at: 456,
            })
            .unwrap();
        database
            .add_bookmark(&book.book_id, 30_000, Some("keep me"))
            .unwrap();

        database
            .relocate_file("/library/book.m4b", "/library/renamed.m4b", 84, 200)
            .unwrap();

        let relocated = database.list_books().unwrap().remove(0);
        assert_eq!(relocated.file_path, "/library/renamed.m4b");
        assert_eq!(relocated.file_size, 84);
        assert_eq!(relocated.modified_at, 200);
        assert_eq!(
            database
                .playback_state(&book.book_id)
                .unwrap()
                .unwrap()
                .position_ms,
            90_000
        );
        assert_eq!(database.list_bookmarks(&book.book_id).unwrap().len(), 1);
    }

    #[test]
    fn persists_scan_state() {
        let mut database = Database::open_in_memory().unwrap();
        let state = ScanState {
            root_path: "/library".to_string(),
            last_scan_at: 123,
        };

        database.set_scan_state(&state).unwrap();
        assert_eq!(database.scan_state().unwrap(), Some(state));
    }

    #[test]
    fn preserves_playback_state_on_transient_file_removal() {
        let mut database = Database::open_in_memory().unwrap();
        let book = sample_book();
        database.upsert_book(&book).unwrap();

        let state = PlaybackRecord {
            book_id: book.book_id.clone(),
            position_ms: 90_000,
            duration_ms: book.duration_ms,
            updated_at: 456,
        };
        database.save_playback_state(&state).unwrap();
        assert_eq!(database.playback_state(&book.book_id).unwrap(), Some(state));

        let updated = PlaybackRecord {
            book_id: book.book_id.clone(),
            position_ms: 120_000,
            duration_ms: book.duration_ms,
            updated_at: 789,
        };
        database.save_playback_state(&updated).unwrap();
        assert_eq!(
            database.playback_state(&book.book_id).unwrap(),
            Some(updated.clone())
        );
        assert_eq!(database.list_books().unwrap()[0].last_played_at, Some(789));

        database.remove_file(&book.file_path).unwrap();
        assert_eq!(
            database.playback_state(&book.book_id).unwrap(),
            Some(updated.clone())
        );
    }

    #[test]
    fn clamps_unknown_duration_and_negative_position() {
        let mut database = Database::open_in_memory().unwrap();
        let book = sample_book();
        database.upsert_book(&book).unwrap();

        database
            .save_playback_state(&PlaybackRecord {
                book_id: book.book_id.clone(),
                position_ms: 90_000,
                duration_ms: i64::MIN,
                updated_at: 456,
            })
            .unwrap();
        let state = database.playback_state(&book.book_id).unwrap().unwrap();
        assert_eq!(state.position_ms, 90_000);
        assert_eq!(state.duration_ms, 0);
        assert_eq!(database.list_books().unwrap()[0].last_played_at, Some(456));

        database
            .save_playback_state(&PlaybackRecord {
                book_id: book.book_id.clone(),
                position_ms: -5,
                duration_ms: 1000,
                updated_at: 789,
            })
            .unwrap();
        let state = database.playback_state(&book.book_id).unwrap().unwrap();
        assert_eq!(state.position_ms, 0);
        assert_eq!(state.duration_ms, 1000);
    }

    #[test]
    fn bookmarks_round_trip_with_notes_and_cascade() {
        let mut database = Database::open_in_memory().unwrap();
        let book = sample_book();
        database.upsert_book(&book).unwrap();

        let first = database
            .add_bookmark(&book.book_id, 60_000, Some("a note"))
            .unwrap();
        let second = database.add_bookmark(&book.book_id, 15_000, None).unwrap();

        let bookmarks = database.list_bookmarks(&book.book_id).unwrap();
        assert_eq!(bookmarks.len(), 2);
        // Ordered by position, not insertion.
        assert_eq!(bookmarks[0].id, second);
        assert_eq!(bookmarks[0].note, None);
        assert_eq!(bookmarks[0].position_ms, 15_000);
        assert_eq!(bookmarks[1].id, first);
        assert_eq!(bookmarks[1].note.as_deref(), Some("a note"));
        assert!(bookmarks[1].created_at > 0);
        assert_eq!(bookmarks[1].updated_at, bookmarks[1].created_at);

        database
            .update_bookmark_note(first, Some("updated note"))
            .unwrap();
        let bookmarks = database.list_bookmarks(&book.book_id).unwrap();
        assert_eq!(bookmarks[1].note.as_deref(), Some("updated note"));
        assert!(bookmarks[1].updated_at >= bookmarks[1].created_at);

        database.delete_bookmark(second).unwrap();
        let bookmarks = database.list_bookmarks(&book.book_id).unwrap();
        assert_eq!(bookmarks.len(), 1);
        assert_eq!(bookmarks[0].id, first);

        // Bookmarking an unknown book fails the foreign key.
        assert!(database.add_bookmark("missing-book", 0, None).is_err());

        // Removing a file retains bookmarks for a possible reappearance.
        database.remove_file(&book.file_path).unwrap();
        assert_eq!(database.list_bookmarks(&book.book_id).unwrap().len(), 1);
    }

    #[test]
    fn playback_speed_persists_per_book() {
        let mut database = Database::open_in_memory().unwrap();
        let book = sample_book();
        database.upsert_book(&book).unwrap();

        assert_eq!(database.playback_speed(&book.book_id).unwrap(), 1.0);

        database.save_playback_speed(&book.book_id, 1.75).unwrap();
        assert_eq!(database.playback_speed(&book.book_id).unwrap(), 1.0);

        // Existing position state is preserved when only the speed changes.
        database
            .save_playback_state(&PlaybackRecord {
                book_id: book.book_id.clone(),
                position_ms: 90_000,
                duration_ms: book.duration_ms,
                updated_at: 456,
            })
            .unwrap();
        database.save_playback_speed(&book.book_id, 1.75).unwrap();
        assert_eq!(database.playback_speed(&book.book_id).unwrap(), 1.75);
        database.save_playback_speed(&book.book_id, 2.0).unwrap();
        let state = database.playback_state(&book.book_id).unwrap().unwrap();
        assert_eq!(state.position_ms, 90_000);
        assert_eq!(database.playback_speed(&book.book_id).unwrap(), 2.0);

        database.remove_file(&book.file_path).unwrap();
        assert_eq!(database.playback_speed(&book.book_id).unwrap(), 2.0);
    }

    #[test]
    fn settings_round_trip() {
        let mut database = Database::open_in_memory().unwrap();
        assert_eq!(database.setting("speed").unwrap(), None);

        database.set_setting("speed", "1.5").unwrap();
        assert_eq!(database.setting("speed").unwrap().as_deref(), Some("1.5"));

        database.set_setting("speed", "2.0").unwrap();
        assert_eq!(database.setting("speed").unwrap().as_deref(), Some("2.0"));
    }

    #[test]
    fn search_books_filters_sorts_and_pages_in_sql() {
        let mut database = Database::open_in_memory().unwrap();

        let mut one = sample_book();
        one.book_id = "b1".into();
        one.file_path = "/library/a.m4b".into();
        one.title = "The Long Winter".into();
        one.author = Some("Alice Author".into());
        one.duration_ms = 3_600_000;
        one.added_at = 100;
        database.upsert_book(&one).unwrap();

        let mut two = sample_book();
        two.book_id = "b2".into();
        two.file_path = "/library/b.m4b".into();
        two.title = "Winter Tales".into();
        two.author = Some("Bob Writer".into());
        two.duration_ms = 1_800_000;
        two.added_at = 200;
        database.upsert_book(&two).unwrap();

        let mut three = sample_book();
        three.book_id = "b3".into();
        three.file_path = "/library/c.m4b".into();
        three.title = "Spring Morning".into();
        three.author = Some("Carol Narrator".into());
        three.duration_ms = 900_000;
        three.added_at = 300;
        database.upsert_book(&three).unwrap();

        // Substring filter across title/author/narrator, case-insensitive.
        let hits = database
            .search_books(Some("winter"), BookSort::Title, false, None, 0)
            .unwrap();
        assert_eq!(
            hits.iter().map(|b| b.title.as_str()).collect::<Vec<_>>(),
            ["The Long Winter", "Winter Tales"]
        );

        // Wildcards are escaped: "win_ter" must match literally, not as a pattern.
        let wild = database
            .search_books(Some("win_ter"), BookSort::Title, false, None, 0)
            .unwrap();
        assert!(wild.is_empty());

        // Sorting by duration, descending.
        let by_duration = database
            .search_books(None, BookSort::DurationMs, true, None, 0)
            .unwrap();
        assert_eq!(
            by_duration
                .iter()
                .map(|b| b.duration_ms)
                .collect::<Vec<_>>(),
            [3_600_000, 1_800_000, 900_000]
        );

        // Pagination: page size 1, second page starts at the third item.
        let page = database
            .search_books(None, BookSort::AddedAt, false, Some(1), 2)
            .unwrap();
        assert_eq!(page.len(), 1);
        assert_eq!(page[0].book_id, "b3");

        // No query, no sort: still returns everything in deterministic order.
        let all = database
            .search_books(None, BookSort::AddedAt, true, None, 0)
            .unwrap();
        assert_eq!(all.len(), 3);
    }

    #[test]
    fn search_books_also_matches_chapter_titles() {
        let mut database = Database::open_in_memory().unwrap();

        let mut one = sample_book();
        one.book_id = "c1".into();
        one.file_path = "/library/c1.m4b".into();
        one.title = "A Quiet Novel".into();
        one.author = Some("Jane Doe".into());
        one.narrator = Some("John Smith".into());
        database.upsert_book(&one).unwrap();
        database
            .save_chapters(
                "c1",
                &[
                    ChapterRecord {
                        chapter_id: "c1-ch1".into(),
                        book_id: "c1".into(),
                        title: "The Lighthouse Keeper".into(),
                        start_ms: 0,
                        end_ms: 60_000,
                        chapter_index: 0,
                    },
                    ChapterRecord {
                        chapter_id: "c1-ch2".into(),
                        book_id: "c1".into(),
                        title: "A Calm Evening".into(),
                        start_ms: 60_000,
                        end_ms: 120_000,
                        chapter_index: 1,
                    },
                ],
            )
            .unwrap();

        let mut two = sample_book();
        two.book_id = "c2".into();
        two.file_path = "/library/c2.m4b".into();
        two.title = "Another Story".into();
        two.author = Some("Someone Else".into());
        two.narrator = None;
        database.upsert_book(&two).unwrap();
        database
            .save_chapters(
                "c2",
                &[ChapterRecord {
                    chapter_id: "c2-ch1".into(),
                    book_id: "c2".into(),
                    title: "Unrelated Chapter".into(),
                    start_ms: 0,
                    end_ms: 60_000,
                    chapter_index: 0,
                }],
            )
            .unwrap();

        // Matches only via the chapter title — book title/author/narrator
        // contain none of these words.
        let hits = database
            .search_books(Some("lighthouse"), BookSort::Title, false, None, 0)
            .unwrap();
        assert_eq!(
            hits.iter().map(|b| b.book_id.as_str()).collect::<Vec<_>>(),
            ["c1"]
        );

        // Case-insensitive chapter match.
        let hits = database
            .search_books(Some("CALM evening"), BookSort::Title, false, None, 0)
            .unwrap();
        assert_eq!(
            hits.iter().map(|b| b.book_id.as_str()).collect::<Vec<_>>(),
            ["c1"]
        );

        // LIKE wildcards in the query stay escaped for chapter titles too.
        let wild = database
            .search_books(Some("light_house"), BookSort::Title, false, None, 0)
            .unwrap();
        assert!(wild.is_empty());

        // A book whose chapters were replaced no longer matches the old title.
        database
            .save_chapters(
                "c1",
                &[ChapterRecord {
                    chapter_id: "c1-ch1".into(),
                    book_id: "c1".into(),
                    title: "Something Entirely Different".into(),
                    start_ms: 0,
                    end_ms: 60_000,
                    chapter_index: 0,
                }],
            )
            .unwrap();
        let stale = database
            .search_books(Some("lighthouse"), BookSort::Title, false, None, 0)
            .unwrap();
        assert!(stale.is_empty());
    }

    #[test]
    fn favorites_round_trip_and_survive_upserts() {
        let mut database = Database::open_in_memory().unwrap();
        assert_eq!(database.schema_version().unwrap(), CURRENT_SCHEMA_VERSION);

        let book = sample_book();
        database.upsert_book(&book).unwrap();
        assert!(!database.list_books().unwrap()[0].is_favorite);

        database.set_favorite(&book.book_id, true).unwrap();
        assert!(database.list_books().unwrap()[0].is_favorite);

        // A rescan upsert (fresh discovery, favorite=false) must not clear it.
        let mut rediscovered = book.clone();
        rediscovered.title = "A Book (Remuxed)".to_string();
        database.upsert_book(&rediscovered).unwrap();
        let kept = &database.list_books().unwrap()[0];
        assert!(kept.is_favorite);
        assert_eq!(kept.title, "A Book (Remuxed)");

        database.set_favorite(&book.book_id, false).unwrap();
        assert!(!database.list_books().unwrap()[0].is_favorite);
    }

    #[test]
    fn listings_carry_resume_position_and_sort_by_file_size() {
        let mut database = Database::open_in_memory().unwrap();

        let mut small = sample_book();
        small.book_id = "small".into();
        small.file_path = "/library/small.m4b".into();
        small.file_size = 10_000_000;
        database.upsert_book(&small).unwrap();

        let mut big = sample_book();
        big.book_id = "big".into();
        big.file_path = "/library/big.m4b".into();
        big.file_size = 900_000_000;
        database.upsert_book(&big).unwrap();

        // No playback yet: no resume position on either row.
        assert!(database.list_books().unwrap().iter().all(|b| b.resume_position_ms.is_none()));

        database
            .save_playback_state(&PlaybackRecord {
                book_id: "big".into(),
                position_ms: 1_800_000,
                duration_ms: 3_600_000,
                updated_at: 999,
            })
            .unwrap();

        // list_books and search_books both carry the joined position.
        let listed = database.list_books().unwrap();
        let big_row = listed.iter().find(|b| b.book_id == "big").unwrap();
        assert_eq!(big_row.resume_position_ms, Some(1_800_000));
        let small_row = listed.iter().find(|b| b.book_id == "small").unwrap();
        assert_eq!(small_row.resume_position_ms, None);

        let searched = database
            .search_books(None, BookSort::AddedAt, true, None, 0)
            .unwrap();
        assert_eq!(
            searched.iter().find(|b| b.book_id == "big").unwrap().resume_position_ms,
            Some(1_800_000)
        );

        // Size sort, descending: biggest file first.
        let by_size = database
            .search_books(None, BookSort::FileSize, true, None, 0)
            .unwrap();
        assert_eq!(
            by_size.iter().map(|b| b.book_id.as_str()).collect::<Vec<_>>(),
            ["big", "small"]
        );
        assert_eq!(BookSort::parse("file_size"), Some(BookSort::FileSize));
    }

    #[test]
    fn discovery_tables_and_methods_round_trip() {
        let mut database = Database::open_in_memory().unwrap();
        assert_eq!(database.schema_version().unwrap(), CURRENT_SCHEMA_VERSION);

        // Feed snapshot round-trip
        assert!(database.get_materialized_discover_feed().unwrap().is_none());
        database.set_materialized_discover_feed(r#"{"hero":[]}"#).unwrap();
        assert_eq!(
            database.get_materialized_discover_feed().unwrap().as_deref(),
            Some(r#"{"hero":[]}"#)
        );

        // Saved discoveries round-trip
        assert!(database.list_saved_discoveries().unwrap().is_empty());
        let saved = SavedDiscoveryRecord {
            remote_id: "book-1".into(),
            title: "Dune".into(),
            author: "Frank Herbert".into(),
            cover_url: Some("https://example.com/cover.jpg".into()),
            format: Some("SingleM4b".into()),
            saved_at: 12345,
        };
        database.save_discovery_book(&saved).unwrap();
        let listed = database.list_saved_discoveries().unwrap();
        assert_eq!(listed.len(), 1);
        assert_eq!(listed[0], saved);

        // Remove saved
        database.remove_saved_discovery_book("book-1").unwrap();
        assert!(database.list_saved_discoveries().unwrap().is_empty());

        // Live catalog cache round-trip
        assert!(database.get_discovery_cache("discover.catalog").unwrap().is_none());
        database
            .set_discovery_cache("discover.catalog", r#"[{"id":"live-1"}]"#)
            .unwrap();
        assert_eq!(
            database
                .get_discovery_cache("discover.catalog")
                .unwrap()
                .as_deref(),
            Some(r#"[{"id":"live-1"}]"#)
        );
        database
            .set_discovery_cache("discover.catalog", r#"[{"id":"live-2"}]"#)
            .unwrap();
        assert_eq!(
            database
                .get_discovery_cache("discover.catalog")
                .unwrap()
                .as_deref(),
            Some(r#"[{"id":"live-2"}]"#)
        );
        database.clear_discovery_cache().unwrap();
        assert!(database.get_discovery_cache("discover.catalog").unwrap().is_none());
    }

    #[test]
    fn save_playback_state_preserves_positive_duration_when_incoming_is_zero() {
        let mut database = Database::open_in_memory().unwrap();
        let mut book = sample_book();
        book.book_id = "book-dur".to_string();
        book.title = "Duration Book".to_string();
        database.upsert_book(&book).unwrap();

        database
            .save_playback_state(&PlaybackRecord {
                book_id: book.book_id.clone(),
                position_ms: 120_000,
                duration_ms: 3_600_000,
                updated_at: 100,
            })
            .unwrap();

        database
            .save_playback_state(&PlaybackRecord {
                book_id: book.book_id.clone(),
                position_ms: 180_000,
                duration_ms: 0,
                updated_at: 200,
            })
            .unwrap();

        let state = database.playback_state(&book.book_id).unwrap().unwrap();
        assert_eq!(state.position_ms, 180_000);
        assert_eq!(state.duration_ms, 3_600_000);
    }

    #[test]
    fn upsert_book_preserves_existing_cover_when_incoming_is_none() {
        let mut database = Database::open_in_memory().unwrap();
        let mut book = sample_book();
        book.book_id = "book-cov".to_string();
        book.title = "Cover Book".to_string();
        book.cover_art_path = Some("/cache/cover.jpg".to_string());
        database.upsert_book(&book).unwrap();

        let mut incoming_without_cover = sample_book();
        incoming_without_cover.book_id = "book-cov".to_string();
        incoming_without_cover.title = "Cover Book".to_string();
        incoming_without_cover.cover_art_path = None;
        database.upsert_book(&incoming_without_cover).unwrap();

        let stored = database
            .list_books()
            .unwrap()
            .into_iter()
            .find(|b| b.book_id == "book-cov")
            .unwrap();
        assert_eq!(stored.cover_art_path.as_deref(), Some("/cache/cover.jpg"));
    }

    #[test]
    fn list_book_downloads_returns_sorted_download_records() {
        let mut database = Database::open_in_memory().unwrap();
        let mut b1 = sample_book();
        b1.book_id = "book-1".to_string();
        b1.file_path = "/library/book-1.m4b".to_string();
        database.upsert_book(&b1).unwrap();

        let mut b2 = sample_book();
        b2.book_id = "book-2".to_string();
        b2.file_path = "/library/book-2.m4b".to_string();
        database.upsert_book(&b2).unwrap();

        database
            .save_book_download("book-1", "/dl/1", "[]", 1_000_000, 100)
            .unwrap();
        database
            .save_book_download("book-2", "/dl/2", "[]", 2_500_000, 200)
            .unwrap();

        let downloads = database.list_book_downloads().unwrap();
        assert_eq!(downloads.len(), 2);
        assert_eq!(downloads[0], ("book-2".to_string(), "/dl/2".to_string(), 2_500_000, 200));
        assert_eq!(downloads[1], ("book-1".to_string(), "/dl/1".to_string(), 1_000_000, 100));
    }
}
