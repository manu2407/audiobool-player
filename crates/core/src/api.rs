use super::{
    BookSummary, Bookmark, Chapter, CoreError, LibraryFolder, LibraryStore, LibraryWatchEvent,
    PlaybackResume, PlaybackState, PrepareResume, ScanSummary,
};
use crate::frb_generated::StreamSink;
use flutter_rust_bridge::frb;

/// Opens the persistent SQLite store used by the Android app.
#[frb(sync)]
pub fn open_library_store(path: String) -> Result<LibraryStore, CoreError> {
    LibraryStore::open(path)
}

/// Opens an isolated store for Flutter development and tests.
#[frb(sync)]
pub fn open_library_store_in_memory() -> Result<LibraryStore, CoreError> {
    LibraryStore::open_in_memory()
}

/// Persists a playback position for one book.
#[frb(sync)]
pub fn save_playback_state(store: &LibraryStore, state: PlaybackState) -> Result<(), CoreError> {
    store.save_playback_state(state)
}

/// Reads the raw saved playback position for one book.
#[frb(sync)]
pub fn playback_state(
    store: &LibraryStore,
    book_id: String,
) -> Result<Option<PlaybackState>, CoreError> {
    store.playback_state(book_id)
}

/// Reads a resume point with smart rewind applied.
#[frb(sync)]
pub fn resume_playback(
    store: &LibraryStore,
    book_id: String,
    smart_rewind_ms: i64,
) -> Result<Option<PlaybackResume>, CoreError> {
    store.resume_playback(book_id, smart_rewind_ms)
}

/// One-round-trip resume: rewind preference + saved position + per-book
/// speed, resolved natively for the tap-to-sound path.
#[frb(sync)]
pub fn prepare_resume(
    store: &LibraryStore,
    book_id: String,
    rewind_key: String,
    fallback_rewind_ms: i64,
) -> Result<PrepareResume, CoreError> {
    store.prepare_resume(book_id, rewind_key, fallback_rewind_ms)
}

/// Returns all indexed books.
#[frb(sync)]
pub fn list_books(store: &LibraryStore) -> Result<Vec<BookSummary>, CoreError> {
    store.list_books()
}

/// Searches the library in SQL (see [`LibraryStore::search_books`]).
#[frb(sync)]
pub fn search_books(
    store: &LibraryStore,
    query: Option<String>,
    sort: String,
    desc: bool,
    limit: Option<u32>,
    offset: u32,
) -> Result<Vec<BookSummary>, CoreError> {
    store.search_books(query, sort, desc, limit, offset)
}

/// Returns all stored chapters for one book.
#[frb(sync)]
pub fn list_chapters(store: &LibraryStore, book_id: String) -> Result<Vec<Chapter>, CoreError> {
    store.list_chapters(book_id)
}

/// Inserts or updates one indexed book.
#[frb(sync)]
pub fn upsert_book(store: &LibraryStore, book: BookSummary) -> Result<(), CoreError> {
    store.upsert_book(book)
}

/// Replaces the indexed chapters for one book.
#[frb(sync)]
pub fn save_chapters(
    store: &LibraryStore,
    book_id: String,
    chapters: Vec<Chapter>,
) -> Result<(), CoreError> {
    store.save_chapters(book_id, chapters)
}

/// Adds a timestamped bookmark with an optional note.
#[frb(sync)]
pub fn add_bookmark(
    store: &LibraryStore,
    book_id: String,
    position_ms: i64,
    note: Option<String>,
) -> Result<i64, CoreError> {
    store.add_bookmark(book_id, position_ms, note)
}

/// Returns all bookmarks for one book.
#[frb(sync)]
pub fn list_bookmarks(store: &LibraryStore, book_id: String) -> Result<Vec<Bookmark>, CoreError> {
    store.list_bookmarks(book_id)
}

/// Updates or clears a bookmark note.
#[frb(sync)]
pub fn update_bookmark_note(
    store: &LibraryStore,
    id: i64,
    note: Option<String>,
) -> Result<(), CoreError> {
    store.update_bookmark_note(id, note)
}

/// Deletes a bookmark.
#[frb(sync)]
pub fn delete_bookmark(store: &LibraryStore, id: i64) -> Result<(), CoreError> {
    store.delete_bookmark(id)
}

/// Persists the speed preference for one book.
#[frb(sync)]
pub fn save_playback_speed(
    store: &LibraryStore,
    book_id: String,
    speed: f64,
) -> Result<(), CoreError> {
    store.save_playback_speed(book_id, speed)
}

/// Marks or unmarks a book as favorite. Scan upserts preserve the flag.
#[frb(sync)]
pub fn set_favorite(
    store: &LibraryStore,
    book_id: String,
    favorite: bool,
) -> Result<(), CoreError> {
    store.set_favorite(book_id, favorite)
}

/// Reads the speed preference for one book.
#[frb(sync)]
pub fn playback_speed(store: &LibraryStore, book_id: String) -> Result<f64, CoreError> {
    store.playback_speed(book_id)
}

/// Stores a global preference.
#[frb(sync)]
pub fn set_setting(store: &LibraryStore, key: String, value: String) -> Result<(), CoreError> {
    store.set_setting(key, value)
}

/// Reads a global preference.
#[frb(sync)]
pub fn setting(store: &LibraryStore, key: String) -> Result<Option<String>, CoreError> {
    store.setting(key)
}

/// Returns the selected library folder.
#[frb(sync)]
pub fn library_folder(store: &LibraryStore) -> Result<Option<LibraryFolder>, CoreError> {
    store.library_folder()
}

/// Stores the selected library folder.
#[frb(sync)]
pub fn set_library_folder(store: &LibraryStore, folder: LibraryFolder) -> Result<(), CoreError> {
    store.set_library_folder(folder)
}

/// Returns the cached waveform peaks for one book, if already extracted.
#[frb(sync)]
pub fn waveform_for_book(store: &LibraryStore, book_id: String) -> Result<Option<Vec<f32>>, CoreError> {
    store.waveform_for_book(book_id)
}

/// Decodes one book into waveform peaks (caching them), or `None` when the
/// file cannot be decoded. Runs off the UI thread.
#[frb]
pub async fn generate_waveform(
    store: &LibraryStore,
    book_id: String,
) -> Result<Option<Vec<f32>>, CoreError> {
    store.generate_waveform(book_id).await
}

/// Scans a filesystem folder and updates SQLite.
/// Async so large folder scans do not block the Flutter UI thread.
#[frb]
pub async fn scan_folder(
    store: &LibraryStore,
    folder_path: String,
    cache_dir: String,
) -> Result<ScanSummary, CoreError> {
    store.scan_folder(folder_path, cache_dir)
}

/// Starts recursive event-driven observation of the selected library folder.
///
/// The returned Dart stream emits after startup reconciliation and after each
/// debounced filesystem mutation batch. Starting again replaces the previous
/// watcher; dropping the store also stops it.
pub fn watch_library(
    store: &LibraryStore,
    folder_path: String,
    cache_dir: String,
    sink: StreamSink<LibraryWatchEvent>,
) -> Result<(), CoreError> {
    store.start_library_watch(folder_path, cache_dir, sink)
}

/// Stops automatic library observation, if active.
#[frb(sync)]
pub fn stop_library_watch(store: &LibraryStore) -> Result<(), CoreError> {
    store.stop_library_watch()
}
