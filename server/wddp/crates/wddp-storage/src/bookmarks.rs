use crate::sqlite::{Database, StorageError};
use chrono::Utc;
use rusqlite::params;
use uuid::Uuid;
use wddp_protocol::{LibraryItem, LibraryItemInput, ReadingStatus};

#[derive(Clone)]
pub struct BookmarkStore {
    db: Database,
}

impl BookmarkStore {
    pub fn new(db: Database) -> Self {
        Self { db }
    }

    pub fn add(&self, input: LibraryItemInput) -> Result<LibraryItem, StorageError> {
        let id = format!("wddp_lib_{}", Uuid::new_v4().simple());
        let now = Utc::now();
        let metadata_json = serde_json::to_string(&input.metadata)?;
        let status_str = match input.reading_status {
            ReadingStatus::WantToRead => "want_to_read",
            ReadingStatus::Reading => "reading",
            ReadingStatus::Completed => "completed",
            ReadingStatus::Dropped => "dropped",
        };

        let conn = self.db.conn();
        conn.execute(
            "INSERT INTO wddp_library (id, metadata_json, reading_status, user_notes, rating, created_at, updated_at)
             VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7)",
            params![
                id,
                metadata_json,
                status_str,
                input.user_notes,
                input.rating,
                now.to_rfc3339(),
                now.to_rfc3339(),
            ],
        )?;

        Ok(LibraryItem {
            id,
            metadata: input.metadata,
            reading_status: input.reading_status,
            user_notes: input.user_notes,
            rating: input.rating,
            created_at: now,
            updated_at: now,
        })
    }

    pub fn list(&self) -> Result<Vec<LibraryItem>, StorageError> {
        let conn = self.db.conn();
        let mut stmt = conn.prepare(
            "SELECT id, metadata_json, reading_status, user_notes, rating, created_at, updated_at
             FROM wddp_library ORDER BY created_at DESC",
        )?;

        let rows = stmt.query_map([], |row| {
            let id: String = row.get(0)?;
            let meta_str: String = row.get(1)?;
            let status_str: String = row.get(2)?;
            let notes: String = row.get(3)?;
            let rating: Option<u8> = row.get(4)?;
            let created_str: String = row.get(5)?;
            let updated_str: String = row.get(6)?;

            Ok((id, meta_str, status_str, notes, rating, created_str, updated_str))
        })?;

        let mut out = Vec::new();
        for r in rows {
            let (id, meta_str, status_str, user_notes, rating, created_str, updated_str) = r?;
            let metadata = serde_json::from_str(&meta_str)?;
            let reading_status = match status_str.as_str() {
                "reading" => ReadingStatus::Reading,
                "completed" => ReadingStatus::Completed,
                "dropped" => ReadingStatus::Dropped,
                _ => ReadingStatus::WantToRead,
            };
            let created_at = chrono::DateTime::parse_from_rfc3339(&created_str)
                .map(|dt| dt.with_timezone(&Utc))
                .unwrap_or_else(|_| Utc::now());
            let updated_at = chrono::DateTime::parse_from_rfc3339(&updated_str)
                .map(|dt| dt.with_timezone(&Utc))
                .unwrap_or_else(|_| Utc::now());

            out.push(LibraryItem {
                id,
                metadata,
                reading_status,
                user_notes,
                rating,
                created_at,
                updated_at,
            });
        }

        Ok(out)
    }

    pub fn delete(&self, id: &str) -> Result<bool, StorageError> {
        let conn = self.db.conn();
        let count = conn.execute("DELETE FROM wddp_library WHERE id = ?1", params![id])?;
        Ok(count > 0)
    }
}
