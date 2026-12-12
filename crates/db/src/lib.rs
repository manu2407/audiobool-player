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
    ms_since_unix_epoch(std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH))
}

/// Milliseconds since the Unix epoch, or 0 when the clock is before the epoch.
/// A pre-epoch system clock must not panic the database layer.
fn ms_since_unix_epoch(elapsed: Result<std::time::Duration, std::time::SystemTimeError>) -> i64 {
    elapsed.map(|d| d.as_millis() as i64).unwrap_or(0)
}

/// A multi-statement transaction scoped to one [`Database`].
///
/// Dropping a transaction without calling [`DatabaseTransaction::commit`]
/// rolls back every statement executed through it (rusqlite semantics), so
/// callers can simply return early on error or cancellation.
pub struct DatabaseTransaction<'a> {
    transaction: rusqlite::Transaction<'a>,
}

impl<'a> DatabaseTransaction<'a> {
    /// Inserts or updates one book and its current file record.
    pub fn upsert_book(&self, book: &BookRecord) -> Result<(), DatabaseError> {
        books::upsert_book_conn(&self.transaction, book)
    }

    /// Saves all chapters for [book_id], replacing any existing chapters.
    pub fn save_chapters(
        &self,
        book_id: &str,
        chapters: &[ChapterRecord],
    ) -> Result<(), DatabaseError> {
        books::save_chapters_conn(&self.transaction, book_id, chapters)
    }

    /// Relinks an indexed book after its file is renamed.
    pub fn relocate_file(
        &self,
        old_path: &str,
        new_path: &str,
        file_size: i64,
        modified_at: i64,
    ) -> Result<(), DatabaseError> {
        books::relocate_file_conn(
            &self.transaction,
            old_path,
            new_path,
            file_size,
            modified_at,
        )
    }

    /// Removes a file while retaining its book row as a tombstone.
    pub fn remove_file(&self, file_path: &str) -> Result<(), DatabaseError> {
        books::remove_file_conn(&self.transaction, file_path)
    }

    /// Saves the selected library folder and its scan timestamp.
    pub fn set_scan_state(&self, state: &ScanState) -> Result<(), DatabaseError> {
        settings::set_scan_state_conn(&self.transaction, state)
    }

    /// Sets one global settings value, upserting on conflict.
    pub fn set_setting(&self, key: &str, value: &str) -> Result<(), DatabaseError> {
        settings::set_setting_conn(&self.transaction, key, value)
    }

    /// Commits every statement executed through this transaction.
    pub fn commit(self) -> Result<(), DatabaseError> {
        let Self { transaction } = self;
        transaction.commit()?;
        Ok(())
    }
}

impl Database {
    /// Begins a transaction covering several [`DatabaseTransaction`] calls.
    ///
    /// The transaction commits only when [`DatabaseTransaction::commit`] is
    /// called; dropping it (error, early return, cancellation) rolls back.
    pub fn begin_transaction(&mut self) -> Result<DatabaseTransaction<'_>, DatabaseError> {
        Ok(DatabaseTransaction {
            transaction: self.connection.transaction()?,
        })
    }
}
