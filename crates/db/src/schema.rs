use rusqlite::{params, Connection};

use crate::models::DatabaseError;

/// Current SQLite schema version.
///
/// v12 adds composite lookup/sort indexes (`book_files_book_id_path_idx`,
/// `books_added_at_idx`) without altering any table layout.
pub const CURRENT_SCHEMA_VERSION: u32 = 12;

pub(crate) const MIGRATIONS: &[(u32, &str)] = &[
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
    (
        12,
        r#"
CREATE INDEX IF NOT EXISTS book_files_book_id_path_idx ON book_files(book_id, file_path);
CREATE INDEX IF NOT EXISTS books_added_at_idx ON books(added_at DESC, title COLLATE NOCASE ASC);
"#,
    ),
];

pub(crate) fn apply_migrations(connection: &mut Connection) -> Result<(), DatabaseError> {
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
