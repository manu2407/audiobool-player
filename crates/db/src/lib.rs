use std::path::Path;
use std::time::Duration;

use rusqlite::{params, Connection, OptionalExtension, Row};
use thiserror::Error;

/// The schema version used by the first local database release.
pub const CURRENT_SCHEMA_VERSION: u32 = 4;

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
];

/// A database-level book record. The core crate maps this to its public DTO.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct BookRecord {
    pub book_id: String,
    pub file_path: String,
    pub fingerprint: String,
    pub title: String,
    pub author: Option<String>,
    pub narrator: Option<String>,
    pub series: Option<String>,
    pub duration_ms: i64,
    pub format: String,
    pub cover_art_path: Option<String>,
    pub file_size: i64,
    pub modified_at: i64,
    pub added_at: i64,
    pub last_played_at: Option<i64>,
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
        connection.execute_batch("PRAGMA foreign_keys = ON;")?;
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

    /// Inserts or updates one book and its current file record atomically.
    pub fn upsert_book(&mut self, book: &BookRecord) -> Result<(), DatabaseError> {
        let transaction = self.connection.transaction()?;
        transaction.execute(
            r#"
INSERT INTO books (
    book_id, title, author, narrator, series, duration_ms,
    cover_art_path, added_at, last_played_at
) VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9)
ON CONFLICT(book_id) DO UPDATE SET
    title = excluded.title,
    author = excluded.author,
    narrator = excluded.narrator,
    series = excluded.series,
    duration_ms = excluded.duration_ms,
    cover_art_path = excluded.cover_art_path,
    added_at = MIN(books.added_at, excluded.added_at),
    last_played_at = COALESCE(excluded.last_played_at, books.last_played_at)
"#,
            params![
                book.book_id,
                book.title,
                book.author,
                book.narrator,
                book.series,
                book.duration_ms,
                book.cover_art_path,
                book.added_at,
                book.last_played_at,
            ],
        )?;
        transaction.execute(
            r#"
INSERT INTO book_files (
    file_path, book_id, fingerprint, format, file_size, modified_at
) VALUES (?1, ?2, ?3, ?4, ?5, ?6)
ON CONFLICT(file_path) DO UPDATE SET
    book_id = excluded.book_id,
    fingerprint = excluded.fingerprint,
    format = excluded.format,
    file_size = excluded.file_size,
    modified_at = excluded.modified_at
"#,
            params![
                book.file_path,
                book.book_id,
                book.fingerprint,
                book.format,
                book.file_size,
                book.modified_at,
            ],
        )?;
        transaction.commit()?;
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
        self.connection.execute(
            r#"
UPDATE book_files
SET file_path = ?1, file_size = ?2, modified_at = ?3
WHERE file_path = ?4
"#,
            params![new_path, file_size, modified_at, old_path],
        )?;
        Ok(())
    }

    /// Returns books ordered by most recently added, then title.
    pub fn list_books(&self) -> Result<Vec<BookRecord>, DatabaseError> {
        let mut statement = self.connection.prepare(
            r#"
SELECT
    b.book_id, f.file_path, f.fingerprint, b.title, b.author, b.narrator,
    b.series, b.duration_ms, f.format, b.cover_art_path, f.file_size,
    f.modified_at, b.added_at, b.last_played_at
FROM books AS b
JOIN book_files AS f ON f.book_id = b.book_id
ORDER BY b.added_at DESC, b.title COLLATE NOCASE ASC
"#,
        )?;
        let rows = statement.query_map([], book_from_row)?;
        rows.collect::<Result<Vec<_>, _>>()
            .map_err(DatabaseError::from)
    }

    /// Removes a file and any book that no longer has files.
    pub fn remove_file(&mut self, file_path: &str) -> Result<(), DatabaseError> {
        let transaction = self.connection.transaction()?;
        transaction.execute(
            "DELETE FROM book_files WHERE file_path = ?1",
            params![file_path],
        )?;
        transaction.execute(
            "DELETE FROM books WHERE book_id NOT IN (SELECT DISTINCT book_id FROM book_files)",
            [],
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
        let transaction = self.connection.transaction()?;
        transaction.execute(
            r#"
INSERT INTO playback_state (book_id, position_ms, duration_ms, updated_at)
VALUES (?1, ?2, ?3, ?4)
ON CONFLICT(book_id) DO UPDATE SET
    position_ms = excluded.position_ms,
    duration_ms = excluded.duration_ms,
    updated_at = excluded.updated_at
"#,
            params![
                state.book_id,
                state.position_ms,
                state.duration_ms,
                state.updated_at,
            ],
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

    /// Saves all chapters for [book_id], replacing any existing chapters.
    pub fn save_chapters(
        &mut self,
        book_id: &str,
        chapters: &[ChapterRecord],
    ) -> Result<(), DatabaseError> {
        let transaction = self.connection.transaction()?;
        transaction.execute("DELETE FROM chapters WHERE book_id = ?1", params![book_id])?;
        for ch in chapters {
            transaction.execute(
                r#"
INSERT INTO chapters (
    chapter_id, book_id, title, start_ms, end_ms, chapter_index
) VALUES (?1, ?2, ?3, ?4, ?5, ?6)
"#,
                params![
                    ch.chapter_id,
                    ch.book_id,
                    ch.title,
                    ch.start_ms,
                    ch.end_ms,
                    ch.chapter_index as i64,
                ],
            )?;
        }
        transaction.commit()?;
        Ok(())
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
            Ok(ChapterRecord {
                chapter_id: row.get(0)?,
                book_id: row.get(1)?,
                title: row.get(2)?,
                start_ms: row.get(3)?,
                end_ms: row.get(4)?,
                chapter_index: idx as usize,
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

    /// Saves the per-book playback speed, creating a state row if needed.
    pub fn save_playback_speed(&mut self, book_id: &str, speed: f64) -> Result<(), DatabaseError> {
        self.connection.execute(
            r#"
INSERT INTO playback_state (book_id, position_ms, duration_ms, playback_speed, updated_at)
VALUES (?1, 0, 0, ?2, ?3)
ON CONFLICT(book_id) DO UPDATE SET
    playback_speed = excluded.playback_speed,
    updated_at = excluded.updated_at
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
}

fn now_ms() -> i64 {
    std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map(|d| d.as_millis() as i64)
        .unwrap_or(0)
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
        narrator: row.get(5)?,
        series: row.get(6)?,
        duration_ms: row.get(7)?,
        format: row.get(8)?,
        cover_art_path: row.get(9)?,
        file_size: row.get(10)?,
        modified_at: row.get(11)?,
        added_at: row.get(12)?,
        last_played_at: row.get(13)?,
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
            narrator: Some("A Narrator".to_string()),
            series: None,
            duration_ms: 3_600_000,
            format: "m4b".to_string(),
            cover_art_path: None,
            file_size: 42,
            modified_at: 100,
            added_at: 100,
            last_played_at: None,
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
    fn persists_playback_state_and_cascades_on_file_removal() {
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
            Some(updated)
        );
        assert_eq!(database.list_books().unwrap()[0].last_played_at, Some(789));

        database.remove_file(&book.file_path).unwrap();
        assert!(database.playback_state(&book.book_id).unwrap().is_none());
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

        // Removing the book cascades to its bookmarks.
        database.remove_file(&book.file_path).unwrap();
        assert!(database.list_bookmarks(&book.book_id).unwrap().is_empty());
    }

    #[test]
    fn playback_speed_persists_per_book() {
        let mut database = Database::open_in_memory().unwrap();
        let book = sample_book();
        database.upsert_book(&book).unwrap();

        assert_eq!(database.playback_speed(&book.book_id).unwrap(), 1.0);

        database.save_playback_speed(&book.book_id, 1.75).unwrap();
        assert_eq!(database.playback_speed(&book.book_id).unwrap(), 1.75);

        // Existing position state is preserved when only the speed changes.
        database
            .save_playback_state(&PlaybackRecord {
                book_id: book.book_id.clone(),
                position_ms: 90_000,
                duration_ms: book.duration_ms,
                updated_at: 456,
            })
            .unwrap();
        database.save_playback_speed(&book.book_id, 2.0).unwrap();
        let state = database.playback_state(&book.book_id).unwrap().unwrap();
        assert_eq!(state.position_ms, 90_000);
        assert_eq!(database.playback_speed(&book.book_id).unwrap(), 2.0);

        database.remove_file(&book.file_path).unwrap();
        assert_eq!(database.playback_speed(&book.book_id).unwrap(), 1.0);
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
}
