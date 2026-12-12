use rusqlite::types::Value;
use rusqlite::{params, Connection, OptionalExtension, Row};

use crate::models::{BookRecord, BookSort, ChapterRecord, DatabaseError};
use crate::Database;

/// Full detail SELECT used for single-book inspection (includes description,
/// publisher, genre, and year).
const BOOK_DETAIL_SELECT: &str = "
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

/// Lean SELECT column list for library/search listings. Omits heavy metadata
/// (`publisher`, `genre`, `year`, `description`) as `NULL` so list/search queries
/// stay compact; fetch full fields via [`Database::book_details`] when needed.
const BOOK_LIST_SELECT: &str = "
SELECT
    b.book_id, f.file_path, f.fingerprint, b.title, b.author, b.album,
    b.narrator, b.series, NULL AS publisher, NULL AS genre, NULL AS year, NULL AS description,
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
    /// Inserts or updates one book and its current file record atomically.
    pub fn upsert_book(&mut self, book: &BookRecord) -> Result<(), DatabaseError> {
        let transaction = self.connection.transaction()?;
        upsert_book_conn(&transaction, book)?;
        transaction.commit()?;
        Ok(())
    }

    /// Marks or unmarks a book as favorite. Scan upserts preserve this flag.
    pub fn set_favorite(&mut self, book_id: &str, favorite: bool) -> Result<(), DatabaseError> {
        self.connection.execute(
            "UPDATE books SET is_favorite = ?1 WHERE book_id = ?2",
            params![favorite as i64, book_id],
        )?;
        Ok(())
    }

    /// Relinks an indexed book after its file is renamed without replacing the book row.
    pub fn relocate_file(
        &mut self,
        old_path: &str,
        new_path: &str,
        file_size: i64,
        modified_at: i64,
    ) -> Result<(), DatabaseError> {
        let transaction = self.connection.transaction()?;
        relocate_file_conn(&transaction, old_path, new_path, file_size, modified_at)?;
        transaction.commit()?;
        Ok(())
    }

    /// Searches and pages the library entirely in SQL using [`BOOK_LIST_SELECT`].
    pub fn search_books(
        &self,
        query: Option<&str>,
        sort: BookSort,
        desc: bool,
        limit: Option<u32>,
        offset: u32,
    ) -> Result<Vec<BookRecord>, DatabaseError> {
        let mut sql = String::from(BOOK_LIST_SELECT);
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

    /// Returns books ordered by most recently added, then title, using [`BOOK_LIST_SELECT`].
    pub fn list_books(&self) -> Result<Vec<BookRecord>, DatabaseError> {
        let mut statement = self.connection.prepare(&format!(
            "{BOOK_LIST_SELECT}ORDER BY b.added_at DESC, b.title COLLATE NOCASE ASC"
        ))?;
        let rows = statement.query_map([], book_from_row)?;
        rows.collect::<Result<Vec<_>, _>>()
            .map_err(DatabaseError::from)
    }

    /// Fetches full details (including `description`, `publisher`, `genre`, `year`) for one book.
    pub fn book_details(&self, book_id: &str) -> Result<Option<BookRecord>, DatabaseError> {
        let mut statement = self
            .connection
            .prepare(&format!("{BOOK_DETAIL_SELECT}WHERE b.book_id = ?1 LIMIT 1"))?;
        statement
            .query_row(params![book_id], book_from_row)
            .optional()
            .map_err(DatabaseError::from)
    }

    /// Removes a file while retaining the orphaned book row as a tombstone.
    pub fn remove_file(&mut self, file_path: &str) -> Result<(), DatabaseError> {
        let transaction = self.connection.transaction()?;
        remove_file_conn(&transaction, file_path)?;
        transaction.commit()?;
        Ok(())
    }

    /// Saves all chapters for [book_id], replacing any existing chapters.
    pub fn save_chapters(
        &mut self,
        book_id: &str,
        chapters: &[ChapterRecord],
    ) -> Result<(), DatabaseError> {
        let transaction = self.connection.transaction()?;
        save_chapters_conn(&transaction, book_id, chapters)?;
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
}

/// Connection-level variant of [`Database::upsert_book`] for use inside a
/// caller-managed transaction (see `Database::begin_transaction`).
pub(crate) fn upsert_book_conn(
    connection: &Connection,
    book: &BookRecord,
) -> Result<(), DatabaseError> {
    connection.execute(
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
    series_position = COALESCE(excluded.series_position, books.series_position),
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
    if book.file_path.starts_with("http://")
        || book.file_path.starts_with("https://")
        || book.file_path.starts_with("kestrel://")
    {
        connection.execute(
                "DELETE FROM book_files WHERE book_id = ?1 AND (file_path LIKE 'http://%' OR file_path LIKE 'https://%' OR file_path LIKE 'kestrel://%') AND file_path != ?2",
                params![book.book_id, book.file_path],
            )?;
    }
    connection.execute(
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
    Ok(())
}

/// Connection-level variant of [`Database::relocate_file`].
pub(crate) fn relocate_file_conn(
    connection: &Connection,
    old_path: &str,
    new_path: &str,
    file_size: i64,
    modified_at: i64,
) -> Result<(), DatabaseError> {
    connection.execute(
        "DELETE FROM book_files WHERE file_path = ?1",
        params![new_path],
    )?;
    connection.execute(
        r#"
UPDATE book_files
SET file_path = ?1, file_size = ?2, modified_at = ?3
WHERE file_path = ?4
"#,
        params![new_path, file_size, modified_at, old_path],
    )?;
    Ok(())
}

/// Connection-level variant of [`Database::remove_file`].
pub(crate) fn remove_file_conn(
    connection: &Connection,
    file_path: &str,
) -> Result<(), DatabaseError> {
    connection.execute(
        "DELETE FROM book_files WHERE file_path = ?1",
        params![file_path],
    )?;
    Ok(())
}

/// Connection-level variant of [`Database::save_chapters`].
pub(crate) fn save_chapters_conn(
    connection: &Connection,
    book_id: &str,
    chapters: &[ChapterRecord],
) -> Result<(), DatabaseError> {
    connection.execute("DELETE FROM chapters WHERE book_id = ?1", params![book_id])?;
    {
        let mut insert = connection.prepare_cached(
            r#"
INSERT INTO chapters (
    chapter_id, book_id, title, start_ms, end_ms, chapter_index
) VALUES (?1, ?2, ?3, ?4, ?5, ?6)
"#,
        )?;
        for ch in chapters {
            // The `book_id` parameter wins over `ch.book_id`: rows are
            // deleted for the parameter book, so inserting the record's id
            // would move chapters to a different book after deleting this
            // book's chapters.
            insert.execute(params![
                ch.chapter_id,
                book_id,
                ch.title,
                ch.start_ms,
                ch.end_ms,
                ch.chapter_index as i64,
            ])?;
        }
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
