mod books;
mod downloads;
mod models;
mod playback;
mod schema;
mod settings;
#[cfg(test)]
mod tests;

use std::path::Path;
use std::time::Duration;

use rusqlite::Connection;

pub use models::{
    BookRecord, BookSort, BookmarkRecord, ChapterRecord, DatabaseError, PlaybackRecord,
    SavedDiscoveryRecord, ScanState,
};
pub use schema::CURRENT_SCHEMA_VERSION;

/// Owns the SQLite connection and applies schema migrations on open.
pub struct Database {
    pub(crate) connection: Connection,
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
        connection.execute_batch(
            "PRAGMA foreign_keys = ON;\n\
             PRAGMA journal_mode = WAL;\n\
             PRAGMA synchronous = NORMAL;\n\
             PRAGMA cache_size = -2000;\n\
             PRAGMA temp_store = MEMORY;\n\
             PRAGMA mmap_size = 16777216;",
        )?;
        schema::apply_migrations(&mut connection)?;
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
}

pub(crate) fn now_ms() -> i64 {
    std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map(|d| d.as_millis() as i64)
        .expect("system clock is before the Unix epoch")
}
