#![allow(unexpected_cfgs)]

mod frb_generated; /* AUTO INJECTED BY flutter_rust_bridge. This line may not be accurate, and you can change it according to your needs. */

pub mod api;
mod models;

use std::sync::Mutex;

use audiobool_db::{BookRecord, Database, DatabaseError, PlaybackRecord, ScanState};
use audiobool_metadata::parse_file;
use flutter_rust_bridge::frb;
use serde::{Deserialize, Serialize};
use thiserror::Error;

pub use models::{
    BookSummary, Bookmark, Chapter, LibraryFolder, PlaybackResume, PlaybackState, ScanSummary,
};

/// Errors exposed by the Rust core to Flutter.
#[derive(Debug, Error, Serialize, Deserialize)]
pub enum CoreError {
    #[error("database operation failed: {0}")]
    Database(String),

    #[error("database lock was poisoned")]
    DatabaseLockPoisoned,
}

impl From<DatabaseError> for CoreError {
    fn from(error: DatabaseError) -> Self {
        Self::Database(error.to_string())
    }
}

/// The local-first library store exposed through flutter_rust_bridge.
#[frb(opaque)]
pub struct LibraryStore {
    database: Mutex<Database>,
}

impl LibraryStore {
    /// Opens or creates the database at [path].
    #[frb(sync)]
    pub fn open(path: String) -> Result<Self, CoreError> {
        Ok(Self {
            database: Mutex::new(Database::open(path)?),
        })
    }

    /// Creates an isolated store for tests and development previews.
    #[frb(sync)]
    pub fn open_in_memory() -> Result<Self, CoreError> {
        Ok(Self {
            database: Mutex::new(Database::open_in_memory()?),
        })
    }

    /// Returns the current database schema version.
    #[frb(sync)]
    pub fn schema_version(&self) -> Result<u32, CoreError> {
        let database = self
            .database
            .lock()
            .map_err(|_| CoreError::DatabaseLockPoisoned)?;
        Ok(database.schema_version()?)
    }

    /// Returns all indexed audiobook files ordered by recency and title.
    #[frb(sync)]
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

    /// Returns all chapters for [book_id] ordered by index.
    #[frb(sync)]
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
    #[frb(sync)]
    pub fn save_chapters(&self, book_id: String, chapters: Vec<Chapter>) -> Result<(), CoreError> {
        let mut database = self
            .database
            .lock()
            .map_err(|_| CoreError::DatabaseLockPoisoned)?;
        let records = chapters
            .into_iter()
            .map(audiobool_db::ChapterRecord::from)
            .collect::<Vec<_>>();
        database.save_chapters(&book_id, &records)?;
        Ok(())
    }

    /// Inserts or updates one indexed audiobook atomically.
    #[frb(sync)]
    pub fn upsert_book(&self, book: BookSummary) -> Result<(), CoreError> {
        let mut database = self
            .database
            .lock()
            .map_err(|_| CoreError::DatabaseLockPoisoned)?;
        database.upsert_book(&BookRecord::from(book))?;
        Ok(())
    }

    /// Removes a file and its orphaned book record, if any.
    #[frb(sync)]
    pub fn remove_file(&self, file_path: String) -> Result<(), CoreError> {
        let mut database = self
            .database
            .lock()
            .map_err(|_| CoreError::DatabaseLockPoisoned)?;
        database.remove_file(&file_path)?;
        Ok(())
    }

    /// Saves the user-selected library folder and scan timestamp.
    #[frb(sync)]
    pub fn set_library_folder(&self, folder: LibraryFolder) -> Result<(), CoreError> {
        let mut database = self
            .database
            .lock()
            .map_err(|_| CoreError::DatabaseLockPoisoned)?;
        database.set_scan_state(&ScanState::from(folder))?;
        Ok(())
    }

    /// Returns the selected library folder, if configured.
    #[frb(sync)]
    pub fn library_folder(&self) -> Result<Option<LibraryFolder>, CoreError> {
        let database = self
            .database
            .lock()
            .map_err(|_| CoreError::DatabaseLockPoisoned)?;
        Ok(database.scan_state()?.map(LibraryFolder::from))
    }

    /// Persists the current position and duration for one audiobook.
    #[frb(sync)]
    pub fn save_playback_state(&self, state: PlaybackState) -> Result<(), CoreError> {
        let mut database = self
            .database
            .lock()
            .map_err(|_| CoreError::DatabaseLockPoisoned)?;
        database.save_playback_state(&PlaybackRecord::from(state))?;
        Ok(())
    }

    /// Returns the raw saved playback state for a book.
    #[frb(sync)]
    pub fn playback_state(&self, book_id: String) -> Result<Option<PlaybackState>, CoreError> {
        let database = self
            .database
            .lock()
            .map_err(|_| CoreError::DatabaseLockPoisoned)?;
        Ok(database.playback_state(&book_id)?.map(PlaybackState::from))
    }

    /// Returns a resume point with the requested smart rewind applied.
    #[frb(sync)]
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

    /// Adds a timestamped bookmark (with optional note) for one audiobook.
    #[frb(sync)]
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
    #[frb(sync)]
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
    #[frb(sync)]
    pub fn update_bookmark_note(&self, id: i64, note: Option<String>) -> Result<(), CoreError> {
        let mut database = self
            .database
            .lock()
            .map_err(|_| CoreError::DatabaseLockPoisoned)?;
        database.update_bookmark_note(id, note.as_deref())?;
        Ok(())
    }

    /// Deletes a bookmark by its id.
    #[frb(sync)]
    pub fn delete_bookmark(&self, id: i64) -> Result<(), CoreError> {
        let mut database = self
            .database
            .lock()
            .map_err(|_| CoreError::DatabaseLockPoisoned)?;
        database.delete_bookmark(id)?;
        Ok(())
    }

    /// Persists the playback speed for one audiobook (e.g. 1.5).
    #[frb(sync)]
    pub fn save_playback_speed(&self, book_id: String, speed: f64) -> Result<(), CoreError> {
        let mut database = self
            .database
            .lock()
            .map_err(|_| CoreError::DatabaseLockPoisoned)?;
        database.save_playback_speed(&book_id, speed)?;
        Ok(())
    }

    /// Returns the saved playback speed for one audiobook (default 1.0).
    #[frb(sync)]
    pub fn playback_speed(&self, book_id: String) -> Result<f64, CoreError> {
        let database = self
            .database
            .lock()
            .map_err(|_| CoreError::DatabaseLockPoisoned)?;
        Ok(database.playback_speed(&book_id)?)
    }

    /// Stores a global preference value by key.
    #[frb(sync)]
    pub fn set_setting(&self, key: String, value: String) -> Result<(), CoreError> {
        let mut database = self
            .database
            .lock()
            .map_err(|_| CoreError::DatabaseLockPoisoned)?;
        database.set_setting(&key, &value)?;
        Ok(())
    }

    /// Reads a global preference value by key, if set.
    #[frb(sync)]
    pub fn setting(&self, key: String) -> Result<Option<String>, CoreError> {
        let database = self
            .database
            .lock()
            .map_err(|_| CoreError::DatabaseLockPoisoned)?;
        Ok(database.setting(&key)?)
    }

    /// Scans a library folder on disk incrementally, updating the database with discovered books
    /// and removing missing ones. Runs off the UI thread via the async bridge wrapper.
    pub fn scan_folder(
        &self,
        folder_path: String,
        cache_dir: String,
    ) -> Result<ScanSummary, CoreError> {
        let mut database = self
            .database
            .lock()
            .map_err(|_| CoreError::DatabaseLockPoisoned)?;

        let prior_books = database.list_books()?;
        let prior_files: Vec<audiobool_library::PriorFile> = prior_books
            .iter()
            .map(|b| audiobool_library::PriorFile {
                path: std::path::PathBuf::from(&b.file_path),
                size: b.file_size as u64,
                modified_at: b.modified_at,
                fingerprint: b.fingerprint.clone(),
            })
            .collect();

        let folder = std::path::Path::new(&folder_path);
        let cache = std::path::Path::new(&cache_dir);

        let scan_result = audiobool_library::scan_folder(folder, cache, &prior_files, None)
            .map_err(|e| CoreError::Database(e.to_string()))?;

        let added_count = scan_result.added.len();
        let removed_count = scan_result.removed.len();
        let duplicate_count = scan_result.duplicates.len();
        let failure_count = scan_result.failures.len();

        for discovered in scan_result.added {
            let record = BookRecord {
                book_id: discovered.book_id.clone(),
                file_path: discovered.file_path,
                fingerprint: discovered.fingerprint,
                title: discovered.title,
                author: discovered.author,
                narrator: discovered.narrator,
                series: discovered.series,
                duration_ms: discovered.duration_ms,
                format: discovered.format,
                cover_art_path: discovered.cover_art_path,
                file_size: discovered.file_size,
                modified_at: discovered.modified_at,
                added_at: discovered.added_at,
                last_played_at: discovered.last_played_at,
            };
            database.upsert_book(&record)?;

            // Save resolved chapters
            let chapter_records: Vec<audiobool_db::ChapterRecord> = discovered
                .chapters
                .into_iter()
                .enumerate()
                .map(|(index, ch)| audiobool_db::ChapterRecord {
                    chapter_id: format!("{}-ch-{}", discovered.book_id, index),
                    book_id: discovered.book_id.clone(),
                    title: ch.title,
                    start_ms: ch.start_ms,
                    end_ms: ch.end_ms,
                    chapter_index: index,
                })
                .collect();

            database.save_chapters(&discovered.book_id, &chapter_records)?;
        }

        // Older databases may contain books indexed before chapter extraction
        // was wired into the scan path. Reparse only those records so a normal
        // rescan repairs their chapter rows without rereading every audiobook.
        for known in prior_books {
            if !database.list_chapters(&known.book_id)?.is_empty() {
                continue;
            }
            let Ok(metadata) = parse_file(
                std::path::Path::new(&known.file_path),
                cache,
                &known.fingerprint,
            ) else {
                continue;
            };
            let chapter_records: Vec<audiobool_db::ChapterRecord> = metadata
                .chapters
                .into_iter()
                .enumerate()
                .map(|(index, ch)| audiobool_db::ChapterRecord {
                    chapter_id: format!("{}-ch-{}", known.book_id, index),
                    book_id: known.book_id.clone(),
                    title: ch.title,
                    start_ms: ch.start_ms,
                    end_ms: ch.end_ms,
                    chapter_index: index,
                })
                .collect();
            database.save_chapters(&known.book_id, &chapter_records)?;
        }

        for removed_path in scan_result.removed {
            database.remove_file(&removed_path)?;
        }

        let now_ms = std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .map(|d| d.as_millis() as i64)
            .unwrap_or(0);

        database.set_scan_state(&ScanState {
            root_path: folder_path,
            last_scan_at: now_ms,
        })?;

        Ok(ScanSummary {
            added_count,
            removed_count,
            duplicate_count,
            failure_count,
        })
    }
}

/// Initializes platform logging when generated bridge code starts the core.
#[frb(init)]
pub fn init_core() {
    flutter_rust_bridge::setup_default_user_utils();
}

#[cfg(test)]
mod tests {
    use super::*;

    fn sample_book() -> BookSummary {
        BookSummary {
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
    fn store_exposes_bridge_models_without_leaking_database_types() {
        let store = LibraryStore::open_in_memory().unwrap();
        let book = sample_book();

        store.upsert_book(book.clone()).unwrap();

        assert_eq!(store.list_books().unwrap(), vec![book]);
    }

    #[test]
    fn store_round_trips_library_folder() {
        let store = LibraryStore::open_in_memory().unwrap();
        let folder = LibraryFolder {
            path: "/library".to_string(),
            last_scan_at: 123,
        };

        store.set_library_folder(folder.clone()).unwrap();
        assert_eq!(store.library_folder().unwrap(), Some(folder));
    }

    #[test]
    fn store_restores_playback_with_smart_rewind() {
        let store = LibraryStore::open_in_memory().unwrap();
        let book = sample_book();
        store.upsert_book(book.clone()).unwrap();

        store
            .save_playback_state(PlaybackState {
                book_id: book.book_id.clone(),
                position_ms: 90_000,
                duration_ms: book.duration_ms,
                updated_at: 456,
            })
            .unwrap();

        assert_eq!(
            store.playback_state(book.book_id.clone()).unwrap(),
            Some(PlaybackState {
                book_id: book.book_id.clone(),
                position_ms: 90_000,
                duration_ms: book.duration_ms,
                updated_at: 456,
            })
        );

        let resume = store
            .resume_playback(book.book_id, 15_000)
            .unwrap()
            .unwrap();
        assert_eq!(resume.saved_position_ms, 90_000);
        assert_eq!(resume.resume_position_ms, 75_000);
        assert_eq!(resume.progress, 75_000.0 / 3_600_000.0);

        let clamped_resume = store
            .resume_playback("book-1".to_string(), 90_000)
            .unwrap()
            .unwrap();
        assert_eq!(clamped_resume.resume_position_ms, 60_000);
    }

    #[test]
    fn store_scans_folder_and_persists_discovered_books() {
        let store = LibraryStore::open_in_memory().unwrap();
        let temp_dir =
            std::env::temp_dir().join(format!("audiobool-core-test-{}", std::process::id()));
        std::fs::create_dir_all(&temp_dir).unwrap();

        let summary = store
            .scan_folder(
                temp_dir.to_string_lossy().to_string(),
                temp_dir.to_string_lossy().to_string(),
            )
            .unwrap();

        assert_eq!(summary.added_count, 0);
        let _ = std::fs::remove_dir_all(&temp_dir);
    }

    #[test]
    fn store_lists_chapters_for_book() {
        let store = LibraryStore::open_in_memory().unwrap();
        let book = sample_book();
        store.upsert_book(book.clone()).unwrap();

        let chapters = store.list_chapters("book-1".to_string()).unwrap();
        assert!(chapters.is_empty());
    }

    #[test]
    fn store_round_trips_bookmarks_with_notes() {
        let store = LibraryStore::open_in_memory().unwrap();
        let book = sample_book();
        store.upsert_book(book.clone()).unwrap();

        let first = store
            .add_bookmark(book.book_id.clone(), 10_000, Some("Intro".to_string()))
            .unwrap();
        let second = store
            .add_bookmark(book.book_id.clone(), 25_000, None)
            .unwrap();

        let bookmarks = store.list_bookmarks(book.book_id.clone()).unwrap();
        assert_eq!(bookmarks.len(), 2);
        assert_eq!(bookmarks[0].position_ms, 10_000);
        assert_eq!(bookmarks[0].note.as_deref(), Some("Intro"));
        assert_eq!(bookmarks[1].position_ms, 25_000);

        store
            .update_bookmark_note(first, Some("Chapter one".to_string()))
            .unwrap();
        assert_eq!(
            store.list_bookmarks(book.book_id.clone()).unwrap()[0]
                .note
                .as_deref(),
            Some("Chapter one")
        );

        store.delete_bookmark(second).unwrap();
        assert_eq!(store.list_bookmarks(book.book_id).unwrap().len(), 1);
    }

    #[test]
    fn store_round_trips_playback_speed_and_settings() {
        let store = LibraryStore::open_in_memory().unwrap();
        let book = sample_book();
        store.upsert_book(book.clone()).unwrap();

        assert_eq!(store.playback_speed(book.book_id.clone()).unwrap(), 1.0);
        store
            .save_playback_speed(book.book_id.clone(), 1.5)
            .unwrap();
        assert_eq!(store.playback_speed(book.book_id).unwrap(), 1.5);

        assert_eq!(store.setting("sleep_timer".to_string()).unwrap(), None);
        store
            .set_setting("sleep_timer".to_string(), "15".to_string())
            .unwrap();
        assert_eq!(
            store.setting("sleep_timer".to_string()).unwrap().as_deref(),
            Some("15")
        );
    }
}
