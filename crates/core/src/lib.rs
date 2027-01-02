#[cfg(feature = "discovery")]
pub mod discovery;
mod models;
mod scan;
mod watch;
mod waveform;

use std::sync::atomic::AtomicBool;
use std::sync::{Arc, Mutex};

use shrovia_db::{BookRecord, Database, DatabaseError, PlaybackRecord, ScanState};
use thiserror::Error;

pub use models::{
    BookSummary, Bookmark, Chapter, LibraryFolder, LibraryWatchEvent, PlaybackResume,
    PlaybackState, PrepareResume, ScanSummary,
};

fn is_remote_uri(uri: &str) -> bool {
    uri.starts_with("http://") || uri.starts_with("https://") || uri.starts_with("kestrel://")
}

/// Errors exposed by the Rust core to Flutter.
#[derive(Debug, Error)]
pub enum CoreError {
    #[error("database operation failed: {0}")]
    Database(DatabaseError),

    #[error("database lock was poisoned")]
    DatabaseLockPoisoned,

    #[error("library scan lock was poisoned")]
    ScanLockPoisoned,

    #[error("library watcher lock was poisoned")]
    WatcherLockPoisoned,

    #[error("library watcher failed: {0}")]
    Watcher(String),

    #[error("audio waveform extraction failed: {0}")]
    Waveform(String),
}

impl From<DatabaseError> for CoreError {
    fn from(error: DatabaseError) -> Self {
        Self::Database(error)
    }
}

/// The local-first library store exposed through the native bridge.
pub struct LibraryStore {
    database: Arc<Mutex<Database>>,
    scan_lock: Arc<Mutex<()>>,
    scan_cancelled: AtomicBool,
    watcher: Mutex<Option<shrovia_library::FolderWatcher>>,
}

impl LibraryStore {
    /// Opens or creates the database at [path].
    pub fn open(path: String) -> Result<Self, CoreError> {
        Ok(Self {
            database: Arc::new(Mutex::new(Database::open(path)?)),
            scan_lock: Arc::new(Mutex::new(())),
            scan_cancelled: AtomicBool::new(false),
            watcher: Mutex::new(None),
        })
    }

    /// Creates an isolated store for tests and development previews.
    pub fn open_in_memory() -> Result<Self, CoreError> {
        Ok(Self {
            database: Arc::new(Mutex::new(Database::open_in_memory()?)),
            scan_lock: Arc::new(Mutex::new(())),
            scan_cancelled: AtomicBool::new(false),
            watcher: Mutex::new(None),
        })
    }

    /// Returns all indexed audiobook files ordered by recency and title.
    pub fn list_books(&self) -> Result<Vec<BookSummary>, CoreError> {
        let database = self
            .database
            .lock()
            .map_err(|_| CoreError::DatabaseLockPoisoned)?;
        Ok(database
            .list_books()?
            .into_iter()
            .map(BookSummary::from)
            .collect())
    }

    /// Returns full metadata (including description, publisher, genre, year) for one book.
    pub fn book_details(&self, book_id: String) -> Result<Option<BookSummary>, CoreError> {
        let database = self
            .database
            .lock()
            .map_err(|_| CoreError::DatabaseLockPoisoned)?;
        Ok(database.book_details(&book_id)?.map(BookSummary::from))
    }

    /// Searches the library in SQL with optional filtering, sorting, and
    /// pagination. `sort` is one of `added_at`, `title`, `author`,
    /// `narrator`, `last_played_at`, `duration_ms`, `file_size` (unknown names fall back
    /// to `added_at`); `desc` reverses the order; `limit`/`offset` page the
    /// results.
    pub fn search_books(
        &self,
        query: Option<String>,
        sort: String,
        desc: bool,
        limit: Option<u32>,
        offset: u32,
    ) -> Result<Vec<BookSummary>, CoreError> {
        let database = self
            .database
            .lock()
            .map_err(|_| CoreError::DatabaseLockPoisoned)?;
        let sort = shrovia_db::BookSort::parse(&sort).unwrap_or(shrovia_db::BookSort::AddedAt);
        Ok(database
            .search_books(query.as_deref(), sort, desc, limit, offset)?
            .into_iter()
            .map(BookSummary::from)
            .collect())
    }

    /// Returns all chapters for [book_id] ordered by index.
    pub fn list_chapters(&self, book_id: String) -> Result<Vec<Chapter>, CoreError> {
        let database = self
            .database
            .lock()
            .map_err(|_| CoreError::DatabaseLockPoisoned)?;
        Ok(database
            .list_chapters(&book_id)?
            .into_iter()
            .map(Chapter::from)
            .collect())
    }

    /// Replaces the indexed chapters for one book.
    pub fn save_chapters(&self, book_id: String, chapters: Vec<Chapter>) -> Result<(), CoreError> {
        let mut database = self
            .database
            .lock()
            .map_err(|_| CoreError::DatabaseLockPoisoned)?;
        let records = chapters
            .into_iter()
            .map(shrovia_db::ChapterRecord::from)
            .collect::<Vec<_>>();
        database.save_chapters(&book_id, &records)?;
        Ok(())
    }

    /// Inserts or updates one indexed audiobook atomically.
    pub fn upsert_book(&self, book: BookSummary) -> Result<(), CoreError> {
        let mut database = self
            .database
            .lock()
            .map_err(|_| CoreError::DatabaseLockPoisoned)?;
        database.upsert_book(&BookRecord::from(book))?;
        Ok(())
    }

    /// Removes a file and its orphaned book record, if any.
    pub fn remove_file(&self, file_path: String) -> Result<(), CoreError> {
        let mut database = self
            .database
            .lock()
            .map_err(|_| CoreError::DatabaseLockPoisoned)?;
        database.remove_file(&file_path)?;
        Ok(())
    }

    pub fn save_book_download(
        &self,
        book_id: String,
        local_dir: String,
        tracks_json: String,
        total_bytes: i64,
        downloaded_at: i64,
    ) -> Result<(), CoreError> {
        let mut database = self
            .database
            .lock()
            .map_err(|_| CoreError::DatabaseLockPoisoned)?;
        database.save_book_download(
            &book_id,
            &local_dir,
            &tracks_json,
            total_bytes,
            downloaded_at,
        )?;
        Ok(())
    }

    pub fn remove_book_download(&self, book_id: String) -> Result<(), CoreError> {
        let mut database = self
            .database
            .lock()
            .map_err(|_| CoreError::DatabaseLockPoisoned)?;
        database.remove_book_download(&book_id)?;
        Ok(())
    }

    pub fn get_book_download(
        &self,
        book_id: String,
    ) -> Result<Option<(String, String, i64, i64)>, CoreError> {
        let database = self
            .database
            .lock()
            .map_err(|_| CoreError::DatabaseLockPoisoned)?;
        Ok(database.get_book_download(&book_id)?)
    }

    pub fn list_downloaded_book_ids(&self) -> Result<Vec<String>, CoreError> {
        let database = self
            .database
            .lock()
            .map_err(|_| CoreError::DatabaseLockPoisoned)?;
        Ok(database.list_downloaded_book_ids()?)
    }

    pub fn list_book_downloads(&self) -> Result<Vec<(String, String, i64, i64)>, CoreError> {
        let database = self
            .database
            .lock()
            .map_err(|_| CoreError::DatabaseLockPoisoned)?;
        Ok(database.list_book_downloads()?)
    }

    /// Saves the user-selected library folder and scan timestamp.
    pub fn set_library_folder(&self, folder: LibraryFolder) -> Result<(), CoreError> {
        let mut database = self
            .database
            .lock()
            .map_err(|_| CoreError::DatabaseLockPoisoned)?;
        database.set_scan_state(&ScanState::from(folder))?;
        Ok(())
    }

    /// Returns the selected library folder, if configured.
    pub fn library_folder(&self) -> Result<Option<LibraryFolder>, CoreError> {
        let database = self
            .database
            .lock()
            .map_err(|_| CoreError::DatabaseLockPoisoned)?;
        Ok(database.scan_state()?.map(LibraryFolder::from))
    }

    /// Persists the current position and duration for one audiobook.
    pub fn save_playback_state(&self, state: PlaybackState) -> Result<(), CoreError> {
        let mut database = self
            .database
            .lock()
            .map_err(|_| CoreError::DatabaseLockPoisoned)?;
        database.save_playback_state(&PlaybackRecord::from(state))?;
        Ok(())
    }

    /// Returns the raw saved playback state for a book.
    #[cfg(test)]
    pub fn playback_state(&self, book_id: String) -> Result<Option<PlaybackState>, CoreError> {
        let database = self
            .database
            .lock()
            .map_err(|_| CoreError::DatabaseLockPoisoned)?;
        Ok(database.playback_state(&book_id)?.map(PlaybackState::from))
    }

    /// Returns a resume point with the requested smart rewind applied.
    pub fn resume_playback(
        &self,
        book_id: String,
        smart_rewind_ms: i64,
    ) -> Result<Option<PlaybackResume>, CoreError> {
        let database = self
            .database
            .lock()
            .map_err(|_| CoreError::DatabaseLockPoisoned)?;
        Ok(database
            .playback_state(&book_id)?
            .map(|state| PlaybackResume::from_record(state, smart_rewind_ms)))
    }

    /// Resolves everything needed to start playing one book in ONE native
    /// round trip: reads the rewind preference and the playback_state row
    /// (position + speed) locally, applies smart rewind, returns both.
    ///
    /// This exists because the Android shell previously made three sequential
    /// JNI calls (setting → resume → speed) on the tap-to-sound path.
    pub fn prepare_resume(
        &self,
        book_id: String,
        rewind_key: String,
        fallback_rewind_ms: i64,
    ) -> Result<PrepareResume, CoreError> {
        let database = self
            .database
            .lock()
            .map_err(|_| CoreError::DatabaseLockPoisoned)?;
        let rewind_ms = database
            .setting(&rewind_key)?
            .and_then(|value| value.parse::<i64>().ok())
            .unwrap_or(fallback_rewind_ms);
        Ok(match database.playback_resume_row(&book_id)? {
            Some((position_ms, duration_ms, updated_at, speed)) => {
                let clamped_position = if duration_ms > 0 {
                    position_ms.clamp(0, duration_ms)
                } else {
                    position_ms.max(0)
                };
                let record = PlaybackRecord {
                    book_id: book_id.clone(),
                    position_ms: clamped_position,
                    duration_ms,
                    updated_at,
                };
                let resume = PlaybackResume::from_record(record, rewind_ms);
                PrepareResume {
                    resume_position_ms: Some(resume.resume_position_ms),
                    saved_position_ms: Some(resume.saved_position_ms),
                    playback_speed: Some(speed).filter(|s| *s > 0.0),
                }
            }
            None => PrepareResume {
                resume_position_ms: None,
                saved_position_ms: None,
                playback_speed: None,
            },
        })
    }

    /// Adds a timestamped bookmark (with optional note) for one audiobook.
    pub fn add_bookmark(
        &self,
        book_id: String,
        position_ms: i64,
        note: Option<String>,
    ) -> Result<i64, CoreError> {
        let mut database = self
            .database
            .lock()
            .map_err(|_| CoreError::DatabaseLockPoisoned)?;
        Ok(database.add_bookmark(&book_id, position_ms, note.as_deref())?)
    }

    /// Returns all bookmarks for one audiobook ordered by position.
    pub fn list_bookmarks(&self, book_id: String) -> Result<Vec<Bookmark>, CoreError> {
        let database = self
            .database
            .lock()
            .map_err(|_| CoreError::DatabaseLockPoisoned)?;
        Ok(database
            .list_bookmarks(&book_id)?
            .into_iter()
            .map(Bookmark::from)
            .collect())
    }

    /// Updates the note on an existing bookmark.
    #[cfg(test)]
    pub fn update_bookmark_note(&self, id: i64, note: Option<String>) -> Result<(), CoreError> {
        let mut database = self
            .database
            .lock()
            .map_err(|_| CoreError::DatabaseLockPoisoned)?;
        database.update_bookmark_note(id, note.as_deref())?;
        Ok(())
    }

    /// Deletes a bookmark by its id.
    pub fn delete_bookmark(&self, id: i64) -> Result<(), CoreError> {
        let mut database = self
            .database
            .lock()
            .map_err(|_| CoreError::DatabaseLockPoisoned)?;
        database.delete_bookmark(id)?;
        Ok(())
    }

    /// Persists the playback speed for one audiobook (e.g. 1.5).
    pub fn save_playback_speed(&self, book_id: String, speed: f64) -> Result<(), CoreError> {
        let mut database = self
            .database
            .lock()
            .map_err(|_| CoreError::DatabaseLockPoisoned)?;
        database.save_playback_speed(&book_id, speed)?;
        Ok(())
    }

    /// Returns the saved playback speed for one audiobook (default 1.0).
    pub fn playback_speed(&self, book_id: String) -> Result<f64, CoreError> {
        let database = self
            .database
            .lock()
            .map_err(|_| CoreError::DatabaseLockPoisoned)?;
        Ok(database.playback_speed(&book_id)?)
    }

    /// Stores a global preference value by key.
    pub fn set_setting(&self, key: String, value: String) -> Result<(), CoreError> {
        let mut database = self
            .database
            .lock()
            .map_err(|_| CoreError::DatabaseLockPoisoned)?;
        database.set_setting(&key, &value)?;
        Ok(())
    }

    /// Reads a global preference value by key, if set.
    pub fn setting(&self, key: String) -> Result<Option<String>, CoreError> {
        let database = self
            .database
            .lock()
            .map_err(|_| CoreError::DatabaseLockPoisoned)?;
        Ok(database.setting(&key)?)
    }

    /// Reads all stored key/value preferences in one native round-trip.
    pub fn all_settings(&self) -> Result<std::collections::BTreeMap<String, String>, CoreError> {
        let database = self
            .database
            .lock()
            .map_err(|_| CoreError::DatabaseLockPoisoned)?;
        Ok(database.all_settings()?)
    }

    /// Marks or unmarks a book as favorite. Scan upserts preserve the flag.
    pub fn set_favorite(&self, book_id: String, favorite: bool) -> Result<(), CoreError> {
        let mut database = self
            .database
            .lock()
            .map_err(|_| CoreError::DatabaseLockPoisoned)?;
        database.set_favorite(&book_id, favorite)?;
        Ok(())
    }
}

#[cfg(test)]
mod tests;
