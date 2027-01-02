use rusqlite::{params, OptionalExtension, Row};

use crate::models::{BookmarkRecord, DatabaseError, PlaybackRecord};
use crate::{now_ms, Database};

impl Database {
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

    /// Returns position, duration, timestamp and speed for one book in a single row read.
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

    /// Inserts a bookmark and returns its row id.
    pub fn add_bookmark(
        &mut self,
        book_id: &str,
        position_ms: i64,
        note: Option<&str>,
    ) -> Result<i64, DatabaseError> {
        let position_ms = position_ms.max(0);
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
    ///
    /// Invalid speeds (non-finite or `<= 0.0`) are clamped to `1.0`; valid
    /// speeds are stored as-is.
    pub fn save_playback_speed(&mut self, book_id: &str, speed: f64) -> Result<(), DatabaseError> {
        let speed = if speed.is_finite() && speed > 0.0 {
            speed
        } else {
            1.0
        };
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

    /// Saves the decoded waveform peaks for one book, replacing any previous peaks.
    pub fn save_waveform(&mut self, book_id: &str, peaks: &[f32]) -> Result<(), DatabaseError> {
        let bytes: Vec<u8> = peaks.iter().flat_map(|peak| peak.to_le_bytes()).collect();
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
                .as_chunks::<4>()
                .0
                .iter()
                .map(|chunk| f32::from_le_bytes(*chunk))
                .collect()
        }))
    }
}

fn playback_from_row(row: &Row<'_>) -> rusqlite::Result<PlaybackRecord> {
    Ok(PlaybackRecord {
        book_id: row.get(0)?,
        position_ms: row.get(1)?,
        duration_ms: row.get(2)?,
        updated_at: row.get(3)?,
    })
}
