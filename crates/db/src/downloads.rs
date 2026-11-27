use rusqlite::{params, OptionalExtension};

use crate::models::{DatabaseError, SavedDiscoveryRecord};
use crate::{now_ms, Database};

impl Database {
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

    /// Saves the pre-materialized Discover feed JSON snapshot.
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
        rows.collect::<Result<Vec<_>, _>>()
            .map_err(DatabaseError::from)
    }

    /// Adds or updates one saved book in the Discovery wishlist.
    pub fn save_discovery_book(
        &mut self,
        book: &SavedDiscoveryRecord,
    ) -> Result<(), DatabaseError> {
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
    pub fn get_discovery_cache(&self, category_key: &str) -> Result<Option<String>, DatabaseError> {
        self.connection
            .query_row(
                "SELECT json_data FROM discovery_cache WHERE category_key = ?1",
                params![category_key],
                |row| row.get(0),
            )
            .optional()
            .map_err(DatabaseError::from)
    }

    /// Stores a live-catalog payload (JSON) by category key.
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
            .query_map([], |row| {
                Ok((row.get(0)?, row.get(1)?, row.get(2)?, row.get(3)?))
            })?
            .collect::<Result<Vec<_>, _>>()?;
        Ok(rows)
    }
}
