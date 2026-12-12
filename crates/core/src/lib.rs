#[cfg(feature = "discovery")]
pub mod discovery;
mod models;

use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, Mutex};

use serde::{Deserialize, Serialize};
use shrovia_db::{BookRecord, Database, DatabaseError, PlaybackRecord, ScanState};
use shrovia_metadata::parse_file;
use thiserror::Error;

pub use models::{
    BookSummary, Bookmark, Chapter, LibraryFolder, LibraryWatchEvent, PlaybackResume,
    PlaybackState, PrepareResume, ScanSummary,
};

fn is_remote_uri(uri: &str) -> bool {
    uri.starts_with("http://") || uri.starts_with("https://") || uri.starts_with("kestrel://")
}

/// Errors exposed by the Rust core to Flutter.
#[derive(Debug, Error, Serialize, Deserialize)]
pub enum CoreError {
    #[error("database operation failed: {0}")]
    Database(String),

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
        Self::Database(error.to_string())
    }
}

/// The local-first library store exposed through the native bridge.
pub struct LibraryStore {
    database: Arc<Mutex<Database>>,
    scan_lock: Arc<Mutex<()>>,
    watcher: Mutex<Option<shrovia_library::FolderWatcher>>,
}

impl LibraryStore {
    /// Opens or creates the database at [path].
    pub fn open(path: String) -> Result<Self, CoreError> {
        Ok(Self {
            database: Arc::new(Mutex::new(Database::open(path)?)),
            scan_lock: Arc::new(Mutex::new(())),
            watcher: Mutex::new(None),
        })
    }

    /// Creates an isolated store for tests and development previews.
    pub fn open_in_memory() -> Result<Self, CoreError> {
        Ok(Self {
            database: Arc::new(Mutex::new(Database::open_in_memory()?)),
            scan_lock: Arc::new(Mutex::new(())),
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

    /// Scans a library folder on disk incrementally, updating the database with discovered books
    /// and removing missing ones. Runs off the UI thread via the async bridge wrapper.
    pub fn scan_folder(
        &self,
        folder_path: String,
        cache_dir: String,
    ) -> Result<ScanSummary, CoreError> {
        scan_and_persist(&self.database, &self.scan_lock, folder_path, cache_dir)
    }

    /// Returns the cached waveform peaks for one book, if already extracted.
    pub fn waveform_for_book(&self, book_id: String) -> Result<Option<Vec<f32>>, CoreError> {
        let database = self
            .database
            .lock()
            .map_err(|_| CoreError::DatabaseLockPoisoned)?;
        Ok(database.waveform(&book_id)?)
    }

    /// Decodes one book into waveform peaks, caches them, and returns them.
    ///
    /// The heavy decode runs on a dedicated thread so the bridge executor and
    /// the Dart UI stay responsive; a slow or unsupported file yields `None`
    /// instead of an error so playback is never blocked.
    pub async fn generate_waveform(&self, book_id: String) -> Result<Option<Vec<f32>>, CoreError> {
        const BARS: usize = 4000;
        let database = self.database.clone();
        let file_path = {
            let database = database
                .lock()
                .map_err(|_| CoreError::DatabaseLockPoisoned)?;
            database.book_file_path(&book_id)?
        };
        let Some(file_path) = file_path else {
            return Ok(None);
        };
        if is_remote_uri(&file_path) {
            return Ok(None);
        }
        let format = match shrovia_metadata::format::from_path(std::path::Path::new(&file_path)) {
            Some(format) => format,
            None => return Ok(None),
        };
        let path = file_path.clone();
        let (sender, receiver) = std::sync::mpsc::channel();
        std::thread::spawn(move || {
            let peaks = shrovia_metadata::waveform::waveform_peaks(
                std::path::Path::new(&path),
                format,
                BARS,
            );
            if let Some(peaks) = &peaks {
                if let Ok(mut database) = database.lock() {
                    let _ = database.save_waveform(&book_id, peaks);
                }
            }
            let _ = sender.send(peaks);
        });
        let peaks = receiver
            .recv()
            .map_err(|_| CoreError::Waveform("decode thread failed".to_string()))?;
        Ok(peaks)
    }

    pub fn start_library_watch_generic<F>(
        &self,
        folder_path: String,
        cache_dir: String,
        on_event: F,
    ) -> Result<(), CoreError>
    where
        F: Fn(LibraryWatchEvent) + Send + Sync + 'static,
    {
        let previous = self
            .watcher
            .lock()
            .map_err(|_| CoreError::WatcherLockPoisoned)?
            .take();
        drop(previous);

        let database = Arc::clone(&self.database);
        let scan_lock = Arc::clone(&self.scan_lock);
        let watched_folder = folder_path.clone();
        let watched_cache = cache_dir.clone();
        let watcher = shrovia_library::watch_folder(
            std::path::Path::new(&folder_path),
            shrovia_library::DEFAULT_DEBOUNCE,
            move |update, cancelled| {
                let event = match update {
                    shrovia_library::WatchUpdate::Changed(paths) => scan_and_persist_cancellable(
                        &database,
                        &scan_lock,
                        watched_folder.clone(),
                        watched_cache.clone(),
                        cancelled,
                    )
                    .map(|summary| summary.map(|value| LibraryWatchEvent::scanned(paths, value)))
                    .unwrap_or_else(|error| Some(LibraryWatchEvent::failed(error))),
                    shrovia_library::WatchUpdate::Error(error) => {
                        Some(LibraryWatchEvent::failed(error))
                    }
                };
                if !cancelled.load(Ordering::Acquire) {
                    if let Some(event) = event {
                        on_event(event);
                    }
                }
            },
        )
        .map_err(|error| CoreError::Watcher(error.to_string()))?;

        self.watcher
            .lock()
            .map_err(|_| CoreError::WatcherLockPoisoned)?
            .replace(watcher);
        Ok(())
    }

    pub fn stop_library_watch(&self) -> Result<(), CoreError> {
        let watcher = self
            .watcher
            .lock()
            .map_err(|_| CoreError::WatcherLockPoisoned)?
            .take();
        drop(watcher);
        Ok(())
    }
}

/// Version of the metadata tag interpretation used at scan time.
/// Bump when tag mapping changes (e.g. M4B book titles now prefer the album
/// tag) so the next scan re-parses files that incremental scans would
/// otherwise skip as unchanged.
const METADATA_MAPPING_VERSION: u32 = 2;
const METADATA_MAPPING_VERSION_KEY: &str = "metadata_mapping_version";

fn scan_and_persist(
    database: &Mutex<Database>,
    scan_lock: &Mutex<()>,
    folder_path: String,
    cache_dir: String,
) -> Result<ScanSummary, CoreError> {
    scan_and_persist_inner(database, scan_lock, folder_path, cache_dir, None)
        .map(|summary| summary.expect("a scan without a cancellation token cannot be cancelled"))
}

fn scan_and_persist_cancellable(
    database: &Mutex<Database>,
    scan_lock: &Mutex<()>,
    folder_path: String,
    cache_dir: String,
    cancelled: &AtomicBool,
) -> Result<Option<ScanSummary>, CoreError> {
    scan_and_persist_inner(database, scan_lock, folder_path, cache_dir, Some(cancelled))
}

fn scan_and_persist_inner(
    database: &Mutex<Database>,
    scan_lock: &Mutex<()>,
    folder_path: String,
    cache_dir: String,
    cancelled: Option<&AtomicBool>,
) -> Result<Option<ScanSummary>, CoreError> {
    let _scan = scan_lock.lock().map_err(|_| CoreError::ScanLockPoisoned)?;
    if is_cancelled(cancelled) {
        return Ok(None);
    }
    let (prior_books, chapterless_books, force_reparse) = {
        let database = database
            .lock()
            .map_err(|_| CoreError::DatabaseLockPoisoned)?;
        let prior_books = database.list_books()?;
        let book_ids = prior_books
            .iter()
            .map(|book| book.book_id.clone())
            .collect::<std::collections::HashSet<_>>();
        // Single SQL pass instead of one list_chapters() query per book (N+1).
        let chapterless_books = database
            .chapterless_book_ids()?
            .into_iter()
            .filter(|book_id| book_ids.contains(book_id))
            .filter_map(|book_id| {
                prior_books
                    .iter()
                    .find(|book| book.book_id == book_id)
                    .cloned()
            })
            .collect::<Vec<_>>();
        // Tag-interpretation changes (e.g. M4B titles now prefer the album
        // tag) must heal libraries that were scanned with the old mapping.
        // Incremental scans skip unchanged files, so a stale mapping version
        // forces every known file through re-parse once. Safe: upserts keep
        // the earliest added_at and any existing last_played_at, and book
        // IDs are content fingerprints, so playback state is untouched.
        let stored_version = database
            .setting(METADATA_MAPPING_VERSION_KEY)?
            .and_then(|value| value.parse::<u32>().ok())
            .unwrap_or(0);
        let force_reparse = stored_version < METADATA_MAPPING_VERSION;
        (prior_books, chapterless_books, force_reparse)
    };
    let folder = std::path::Path::new(&folder_path);
    let cache = std::path::Path::new(&cache_dir);
    let prior_files = if force_reparse {
        Vec::new()
    } else {
        prior_books
            .iter()
            .filter(|book| {
                if is_remote_uri(&book.file_path) {
                    return false;
                }
                let p = std::path::Path::new(&book.file_path);
                p.starts_with(folder)
            })
            .map(|book| shrovia_library::PriorFile {
                path: std::path::PathBuf::from(&book.file_path),
                size: book.file_size as u64,
                modified_at: book.modified_at,
                fingerprint: book.fingerprint.clone(),
            })
            .collect::<Vec<_>>()
    };
    let scan_result = shrovia_library::scan_folder(folder, cache, &prior_files, None)
        .map_err(|error| CoreError::Database(error.to_string()))?;
    if is_cancelled(cancelled) {
        return Ok(None);
    }

    // Repair old chapterless records outside the database lock so metadata
    // parsing cannot stall cached library reads while a watch scan runs.
    let mut repaired_chapters = Vec::new();
    for book in chapterless_books {
        if is_cancelled(cancelled) {
            return Ok(None);
        }
        if is_remote_uri(&book.file_path) {
            continue;
        }
        if let Ok(metadata) = parse_file(
            std::path::Path::new(&book.file_path),
            cache,
            &book.fingerprint,
        ) {
            repaired_chapters.push((
                book.book_id.clone(),
                chapter_records(&book.book_id, metadata.chapters),
            ));
        }
    }

    let summary = ScanSummary {
        added_count: scan_result.added.len(),
        removed_count: scan_result.removed.len(),
        duplicate_count: scan_result.duplicates.len(),
        failure_count: scan_result.failures.len(),
    };
    let removed_paths = scan_result.removed;
    let removed_set = removed_paths
        .iter()
        .map(String::as_str)
        .collect::<std::collections::HashSet<_>>();
    let prior_by_path = prior_books
        .iter()
        .map(|book| (book.file_path.as_str(), book))
        .collect::<std::collections::HashMap<_, _>>();
    let moved_files = scan_result
        .duplicates
        .iter()
        .filter(|duplicate| removed_set.contains(duplicate.of_path.as_str()))
        .filter_map(|duplicate| {
            let prior = prior_by_path.get(duplicate.of_path.as_str())?;
            let metadata = std::fs::metadata(&duplicate.path).ok();
            let file_size = metadata
                .as_ref()
                .map(|value| value.len() as i64)
                .unwrap_or(prior.file_size);
            let modified_at = metadata
                .and_then(|value| value.modified().ok())
                .and_then(|value| value.duration_since(std::time::UNIX_EPOCH).ok())
                .map(|value| value.as_millis() as i64)
                .unwrap_or(prior.modified_at);
            Some((
                duplicate.of_path.clone(),
                duplicate.path.clone(),
                file_size,
                modified_at,
            ))
        })
        .collect::<Vec<_>>();
    let moved_from = moved_files
        .iter()
        .map(|(old_path, _, _, _)| old_path.clone())
        .collect::<std::collections::HashSet<_>>();
    if is_cancelled(cancelled) {
        return Ok(None);
    }
    let mut database = database
        .lock()
        .map_err(|_| CoreError::DatabaseLockPoisoned)?;
    // Persist phase is one transaction: any mid-loop error (or a
    // cancellation return below, which drops the transaction) rolls back
    // every book/chapter/relocation/removal/state write from this scan.
    let transaction = database.begin_transaction()?;

    for discovered in scan_result.added {
        if is_cancelled(cancelled) {
            return Ok(None);
        }
        let chapters = chapter_records(&discovered.book_id, discovered.chapters);
        let record = BookRecord {
            book_id: discovered.book_id.clone(),
            file_path: discovered.file_path,
            fingerprint: discovered.fingerprint,
            title: discovered.title,
            author: discovered.author,
            album: discovered.album,
            narrator: discovered.narrator,
            series: discovered.series,
            series_position: None,
            publisher: discovered.publisher,
            genre: discovered.genre,
            year: discovered.year,
            description: discovered.description,
            duration_ms: discovered.duration_ms,
            format: discovered.format,
            bitrate_kbps: discovered.bitrate_kbps,
            sample_rate_hz: discovered.sample_rate_hz,
            cover_art_path: discovered.cover_art_path,
            file_size: discovered.file_size,
            modified_at: discovered.modified_at,
            added_at: discovered.added_at,
            last_played_at: discovered.last_played_at,
            // Fresh discoveries are never favorites; rescan upserts preserve
            // the stored flag, so this only applies to brand-new rows.
            resume_position_ms: None,
            is_favorite: false,
        };
        transaction.upsert_book(&record)?;
        transaction.save_chapters(&discovered.book_id, &chapters)?;
    }
    for (old_path, new_path, file_size, modified_at) in moved_files {
        if is_cancelled(cancelled) {
            return Ok(None);
        }
        transaction.relocate_file(&old_path, &new_path, file_size, modified_at)?;
    }
    for (book_id, chapters) in repaired_chapters {
        if is_cancelled(cancelled) {
            return Ok(None);
        }
        transaction.save_chapters(&book_id, &chapters)?;
    }
    for removed_path in removed_paths {
        if is_cancelled(cancelled) {
            return Ok(None);
        }
        if is_remote_uri(&removed_path) {
            continue;
        }
        let p = std::path::Path::new(&removed_path);
        if !p.starts_with(folder) {
            continue;
        }
        if !moved_from.contains(&removed_path) {
            transaction.remove_file(&removed_path)?;
        }
    }

    if is_cancelled(cancelled) {
        return Ok(None);
    }
    let now_ms = std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map(|duration| duration.as_millis() as i64)
        .unwrap_or(0);
    transaction.set_scan_state(&ScanState {
        root_path: folder_path,
        last_scan_at: now_ms,
    })?;
    if force_reparse {
        transaction.set_setting(
            METADATA_MAPPING_VERSION_KEY,
            &METADATA_MAPPING_VERSION.to_string(),
        )?;
    }
    transaction.commit()?;
    Ok(Some(summary))
}

fn is_cancelled(cancelled: Option<&AtomicBool>) -> bool {
    cancelled.is_some_and(|flag| flag.load(Ordering::Acquire))
}

fn chapter_records(
    book_id: &str,
    chapters: Vec<shrovia_metadata::ParsedChapter>,
) -> Vec<shrovia_db::ChapterRecord> {
    chapters
        .into_iter()
        .enumerate()
        .map(|(index, chapter)| shrovia_db::ChapterRecord {
            chapter_id: format!("{book_id}-ch-{index}"),
            book_id: book_id.to_owned(),
            title: chapter.title,
            start_ms: chapter.start_ms,
            end_ms: chapter.end_ms,
            chapter_index: index,
        })
        .collect()
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::time::{SystemTime, UNIX_EPOCH};

    fn sample_book() -> BookSummary {
        BookSummary {
            book_id: "book-1".to_string(),
            file_path: "/library/book.m4b".to_string(),
            fingerprint: "hash-1".to_string(),
            title: "A Book".to_string(),
            author: Some("An Author".to_string()),
            album: None,
            narrator: Some("A Narrator".to_string()),
            series: None,
            series_position: None,
            publisher: None,
            genre: None,
            year: None,
            description: None,
            duration_ms: 3_600_000,
            format: "m4b".to_string(),
            bitrate_kbps: None,
            sample_rate_hz: None,
            cover_art_path: None,
            file_size: 42,
            modified_at: 100,
            added_at: 100,
            last_played_at: None,
            resume_position_ms: None,
            is_favorite: false,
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
            std::env::temp_dir().join(format!("shrovia-core-test-{}", std::process::id()));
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
    fn scan_preserves_playback_and_bookmarks_when_a_file_is_renamed() {
        let store = LibraryStore::open_in_memory().unwrap();
        let nonce = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .unwrap()
            .as_nanos();
        let temp_dir = std::env::temp_dir().join(format!(
            "shrovia-core-rename-test-{}-{nonce}",
            std::process::id()
        ));
        let library_dir = temp_dir.join("library");
        let cache_dir = temp_dir.join("cache");
        std::fs::create_dir_all(&library_dir).unwrap();
        std::fs::create_dir_all(&cache_dir).unwrap();
        let fixture =
            std::path::Path::new(env!("CARGO_MANIFEST_DIR")).join("../fixtures/tagged_book.mp3");
        let original = library_dir.join("original.mp3");
        let renamed = library_dir.join("renamed.mp3");
        std::fs::copy(fixture, &original).unwrap();

        store
            .scan_folder(
                library_dir.to_string_lossy().into_owned(),
                cache_dir.to_string_lossy().into_owned(),
            )
            .unwrap();
        let book = store.list_books().unwrap().remove(0);
        store
            .save_playback_state(PlaybackState {
                book_id: book.book_id.clone(),
                position_ms: 90_000,
                duration_ms: book.duration_ms,
                updated_at: 456,
            })
            .unwrap();
        store
            .add_bookmark(book.book_id.clone(), 30_000, Some("keep me".to_string()))
            .unwrap();

        std::fs::rename(&original, &renamed).unwrap();
        store
            .scan_folder(
                library_dir.to_string_lossy().into_owned(),
                cache_dir.to_string_lossy().into_owned(),
            )
            .unwrap();

        let relocated = store.list_books().unwrap().remove(0);
        assert_eq!(relocated.book_id, book.book_id);
        assert_eq!(relocated.file_path, renamed.to_string_lossy());
        assert_eq!(
            store
                .playback_state(book.book_id.clone())
                .unwrap()
                .unwrap()
                .position_ms,
            90_000
        );
        assert_eq!(store.list_bookmarks(book.book_id).unwrap().len(), 1);
        std::fs::remove_dir_all(temp_dir).unwrap();
    }

    #[test]
    fn stale_mapping_version_forces_reparse_and_heals_titles() {
        let store = LibraryStore::open_in_memory().unwrap();
        let nonce = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .unwrap()
            .as_nanos();
        let temp_dir = std::env::temp_dir().join(format!(
            "shrovia-core-reparse-test-{}-{nonce}",
            std::process::id()
        ));
        let library_dir = temp_dir.join("library");
        let cache_dir = temp_dir.join("cache");
        std::fs::create_dir_all(&library_dir).unwrap();
        std::fs::create_dir_all(&cache_dir).unwrap();
        let fixture =
            std::path::Path::new(env!("CARGO_MANIFEST_DIR")).join("../fixtures/tagged_book.mp3");
        std::fs::copy(fixture, library_dir.join("tagged_book.mp3")).unwrap();

        let expected_version = METADATA_MAPPING_VERSION.to_string();
        let scan = || {
            store.scan_folder(
                library_dir.to_string_lossy().into_owned(),
                cache_dir.to_string_lossy().into_owned(),
            )
        };

        // First scan parses the file and stamps the current mapping version.
        assert_eq!(scan().unwrap().added_count, 1);
        let book = store.list_books().unwrap().remove(0);
        assert_eq!(book.title, "The Test Book");
        assert_eq!(
            store
                .setting(METADATA_MAPPING_VERSION_KEY.to_string())
                .unwrap()
                .as_deref(),
            Some(expected_version.as_str())
        );

        // Poison the title the way an old mapping would have left it, pin an
        // old version, and record known added/played markers.
        store
            .upsert_book(BookSummary {
                title: "Stale Title".to_string(),
                added_at: 100,
                last_played_at: Some(200),
                ..book.clone()
            })
            .unwrap();
        store
            .set_setting(METADATA_MAPPING_VERSION_KEY.to_string(), "1".to_string())
            .unwrap();

        // Next scan re-parses despite the file being unchanged: the title is
        // healed while added_at/last_played_at survive via MIN/COALESCE.
        assert_eq!(scan().unwrap().added_count, 1);
        let healed = store.list_books().unwrap().remove(0);
        assert_eq!(healed.book_id, book.book_id);
        assert_eq!(healed.title, "The Test Book");
        assert_eq!(healed.added_at, 100);
        assert_eq!(healed.last_played_at, Some(200));
        assert_eq!(
            store
                .setting(METADATA_MAPPING_VERSION_KEY.to_string())
                .unwrap()
                .as_deref(),
            Some(expected_version.as_str())
        );

        // A further scan with nothing changed parses nothing again.
        assert_eq!(scan().unwrap().added_count, 0);
        std::fs::remove_dir_all(temp_dir).unwrap();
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
            .save_playback_state(PlaybackState {
                book_id: book.book_id.clone(),
                position_ms: 1_000,
                duration_ms: book.duration_ms,
                updated_at: 1,
            })
            .unwrap();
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

    #[test]
    fn store_toggles_favorite_without_touching_playback_state() {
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

        assert!(!store.list_books().unwrap()[0].is_favorite);
        store.set_favorite(book.book_id.clone(), true).unwrap();
        let marked = store.list_books().unwrap().remove(0);
        assert!(marked.is_favorite);
        // Progress join rides along on the same listing.
        assert_eq!(marked.resume_position_ms, Some(90_000));

        store.set_favorite(book.book_id.clone(), false).unwrap();
        assert!(!store.list_books().unwrap()[0].is_favorite);
        // Playback position is untouched by favorite toggles.
        assert_eq!(
            store
                .playback_state(book.book_id)
                .unwrap()
                .unwrap()
                .position_ms,
            90_000
        );
    }

    #[test]
    fn prepare_resume_clamps_position_exceeding_duration() {
        let store = LibraryStore::open_in_memory().unwrap();
        let book = sample_book();
        store.upsert_book(book.clone()).unwrap();
        store
            .save_playback_state(PlaybackState {
                book_id: book.book_id.clone(),
                position_ms: book.duration_ms + 500_000,
                duration_ms: book.duration_ms,
                updated_at: 789,
            })
            .unwrap();

        let prepared = store
            .prepare_resume(book.book_id, "smart_rewind".to_string(), 15_000)
            .unwrap();
        assert_eq!(prepared.saved_position_ms, Some(book.duration_ms));
        assert_eq!(prepared.resume_position_ms, Some(book.duration_ms - 15_000));
    }

    #[test]
    fn cancelled_scan_persists_nothing_and_returns_none() {
        let database = Mutex::new(Database::open_in_memory().unwrap());
        let scan_lock = Mutex::new(());
        let cancelled = AtomicBool::new(true);
        let nonce = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .unwrap()
            .as_nanos();
        let temp_dir = std::env::temp_dir().join(format!("shrovia-core-cancel-test-{nonce}"));
        std::fs::create_dir_all(&temp_dir).unwrap();

        let result = scan_and_persist_cancellable(
            &database,
            &scan_lock,
            temp_dir.to_string_lossy().into_owned(),
            temp_dir.to_string_lossy().into_owned(),
            &cancelled,
        )
        .unwrap();

        assert!(result.is_none());
        let database = database.lock().unwrap();
        assert!(database.list_books().unwrap().is_empty());
        assert!(database.scan_state().unwrap().is_none());
        drop(database);
        std::fs::remove_dir_all(temp_dir).unwrap();
    }
}
