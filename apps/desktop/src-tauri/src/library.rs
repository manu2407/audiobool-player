//! Tauri commands over the shared Rust engine.
//!
//! Every command here delegates to [`audiobool_core::LibraryStore`] — the
//! same store, scanner, chapter parser, and resume policy the Android and
//! Flutter shells use. No logic is duplicated; this module is only the
//! Tauri-shaped calling convention (String errors, owned DTOs).
//!
//! Commands are synchronous on purpose: Tauri runs them on a worker pool,
//! so even a full folder scan never blocks the webview UI thread.

use std::sync::Mutex;

use audiobool_core::{
    BookSummary, Bookmark, Chapter, LibraryFolder, LibraryStore, PrepareResume, ScanSummary,
};
use serde::Serialize;
use tauri::{AppHandle, Manager, State};

use crate::mpv::{MpvController, MpvStatus};

/// Everything the player screen needs in one round trip: the book row, its
/// chapters, and the smart-rewind resume point (mirrors Android's
/// `prepare_resume` tap-to-sound path).
#[derive(Debug, Clone, Serialize)]
pub struct BookDetail {
    pub book: BookSummary,
    pub chapters: Vec<Chapter>,
    pub resume: PrepareResume,
}

pub struct AppState {
    store: Mutex<LibraryStore>,
    mpv: Mutex<MpvController>,
}

impl AppState {
    pub fn new(app: &AppHandle) -> Result<Self, String> {
        let data_dir = app
            .path()
            .app_data_dir()
            .map_err(|e| e.to_string())?
            .join("book-player");
        std::fs::create_dir_all(&data_dir).map_err(|e| e.to_string())?;
        let db_path = data_dir.join("library.db");
        let store = LibraryStore::open(db_path.to_string_lossy().into_owned())
            .map_err(|e| e.to_string())?;
        Ok(Self {
            store: Mutex::new(store),
            mpv: Mutex::new(MpvController::new()),
        })
    }

    fn cache_dir(app: &AppHandle) -> Result<String, String> {
        let dir = app
            .path()
            .cache_dir()
            .map_err(|e| e.to_string())?
            .join("book-player")
            .join("covers");
        std::fs::create_dir_all(&dir).map_err(|e| e.to_string())?;
        Ok(dir.to_string_lossy().into_owned())
    }
}

fn lock_error() -> String {
    "library store lock was poisoned".to_string()
}

// ---------------------------------------------------------------------------
// Library
// ---------------------------------------------------------------------------

/// Scans a folder incrementally (unchanged files are never re-hashed) and
/// persists the result to SQLite. Returns counts, like the Android scanner.
#[tauri::command]
pub fn scan_library(
    state: State<'_, AppState>,
    app: AppHandle,
    folder_path: String,
) -> Result<ScanSummary, String> {
    let cache_dir = AppState::cache_dir(&app)?;
    let store = state.store.lock().map_err(|_| lock_error())?;
    store
        .scan_folder(folder_path, cache_dir)
        .map_err(|e| e.to_string())
}

#[tauri::command]
pub fn list_books(state: State<'_, AppState>) -> Result<Vec<BookSummary>, String> {
    let store = state.store.lock().map_err(|_| lock_error())?;
    store.list_books().map_err(|e| e.to_string())
}

#[tauri::command]
pub fn search_books(
    state: State<'_, AppState>,
    query: Option<String>,
    sort: String,
    desc: bool,
    limit: Option<u32>,
    offset: u32,
) -> Result<Vec<BookSummary>, String> {
    let store = state.store.lock().map_err(|_| lock_error())?;
    store
        .search_books(query, sort, desc, limit, offset)
        .map_err(|e| e.to_string())
}

#[tauri::command]
pub fn get_book(state: State<'_, AppState>, book_id: String) -> Result<BookDetail, String> {
    let store = state.store.lock().map_err(|_| lock_error())?;
    let book = store
        .list_books()
        .map_err(|e| e.to_string())?
        .into_iter()
        .find(|b| b.book_id == book_id)
        .ok_or_else(|| format!("unknown book: {book_id}"))?;
    let chapters = store
        .list_chapters(book_id.clone())
        .map_err(|e| e.to_string())?;
    // Same rewind key the Android shell uses for its smart-rewind setting.
    let resume = store
        .prepare_resume(book_id, "smart_rewind_ms".to_string(), 30_000)
        .map_err(|e| e.to_string())?;
    Ok(BookDetail {
        book,
        chapters,
        resume,
    })
}

#[tauri::command]
pub fn library_folder(state: State<'_, AppState>) -> Result<Option<LibraryFolder>, String> {
    let store = state.store.lock().map_err(|_| lock_error())?;
    store.library_folder().map_err(|e| e.to_string())
}

// ---------------------------------------------------------------------------
// Playback state (policy lives here; raw decode lives in mpv)
// ---------------------------------------------------------------------------

#[tauri::command]
pub fn save_position(
    state: State<'_, AppState>,
    book_id: String,
    position_ms: i64,
    duration_ms: i64,
) -> Result<(), String> {
    let store = state.store.lock().map_err(|_| lock_error())?;
    let now_ms = std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map(|d| d.as_millis() as i64)
        .unwrap_or(0);
    store
        .save_playback_state(audiobool_core::PlaybackState {
            book_id,
            position_ms,
            duration_ms,
            updated_at: now_ms,
        })
        .map_err(|e| e.to_string())
}

#[tauri::command]
pub fn save_speed(state: State<'_, AppState>, book_id: String, speed: f64) -> Result<(), String> {
    let store = state.store.lock().map_err(|_| lock_error())?;
    store
        .save_playback_speed(book_id, speed)
        .map_err(|e| e.to_string())
}

// ---------------------------------------------------------------------------
// Bookmarks
// ---------------------------------------------------------------------------

#[tauri::command]
pub fn list_bookmarks(
    state: State<'_, AppState>,
    book_id: String,
) -> Result<Vec<Bookmark>, String> {
    let store = state.store.lock().map_err(|_| lock_error())?;
    store.list_bookmarks(book_id).map_err(|e| e.to_string())
}

#[tauri::command]
pub fn add_bookmark(
    state: State<'_, AppState>,
    book_id: String,
    position_ms: i64,
    note: Option<String>,
) -> Result<i64, String> {
    let store = state.store.lock().map_err(|_| lock_error())?;
    store
        .add_bookmark(book_id, position_ms, note)
        .map_err(|e| e.to_string())
}

#[tauri::command]
pub fn delete_bookmark(state: State<'_, AppState>, id: i64) -> Result<(), String> {
    let store = state.store.lock().map_err(|_| lock_error())?;
    store.delete_bookmark(id).map_err(|e| e.to_string())
}

// ---------------------------------------------------------------------------
// mpv transport (dumb renderer; state stays in the store)
// ---------------------------------------------------------------------------

#[tauri::command]
pub fn mpv_play(
    state: State<'_, AppState>,
    path: String,
    start_ms: i64,
    speed: f64,
) -> Result<(), String> {
    let mut mpv = state.mpv.lock().map_err(|_| lock_error())?;
    mpv.play(&path, start_ms, speed)
}

#[tauri::command]
pub fn mpv_set_paused(state: State<'_, AppState>, paused: bool) -> Result<(), String> {
    let mut mpv = state.mpv.lock().map_err(|_| lock_error())?;
    mpv.set_paused(paused)
}

#[tauri::command]
pub fn mpv_seek_relative(state: State<'_, AppState>, seconds: f64) -> Result<(), String> {
    let mut mpv = state.mpv.lock().map_err(|_| lock_error())?;
    mpv.seek_relative(seconds)
}

#[tauri::command]
pub fn mpv_seek_absolute(state: State<'_, AppState>, seconds: f64) -> Result<(), String> {
    let mut mpv = state.mpv.lock().map_err(|_| lock_error())?;
    mpv.seek_absolute(seconds)
}

#[tauri::command]
pub fn mpv_set_speed(state: State<'_, AppState>, speed: f64) -> Result<(), String> {
    let mut mpv = state.mpv.lock().map_err(|_| lock_error())?;
    mpv.set_speed(speed)
}

#[tauri::command]
pub fn mpv_set_volume(state: State<'_, AppState>, volume: f64) -> Result<(), String> {
    let mut mpv = state.mpv.lock().map_err(|_| lock_error())?;
    mpv.set_volume(volume)
}

#[tauri::command]
pub fn mpv_stop(state: State<'_, AppState>) -> Result<(), String> {
    let mut mpv = state.mpv.lock().map_err(|_| lock_error())?;
    mpv.stop()
}

#[tauri::command]
pub fn mpv_set_audio_filter(state: State<'_, AppState>, filter: String) -> Result<(), String> {
    let mut mpv = state.mpv.lock().map_err(|_| lock_error())?;
    mpv.set_audio_filter(&filter)
}

/// Polled by the UI every 500 ms — same tick as Android's PlayerController.
#[tauri::command]
pub fn mpv_status(state: State<'_, AppState>) -> Result<MpvStatus, String> {
    let mut mpv = state.mpv.lock().map_err(|_| lock_error())?;
    Ok(mpv.status())
}

// ---------------------------------------------------------------------------
// Cover accent (feeds the stage's ambient glow)
// ---------------------------------------------------------------------------

/// Returns the average hue of a book's cached cover art as `#rrggbb`, or
/// `None` when the book has no readable cover. The UI washes the stage
/// glow with it; failure always degrades to the steel-blue accent.
#[tauri::command]
pub fn cover_accent(state: State<'_, AppState>, book_id: String) -> Result<Option<String>, String> {
    let store = state.store.lock().map_err(|_| lock_error())?;
    let cover = store
        .list_books()
        .map_err(|e| e.to_string())?
        .into_iter()
        .find(|b| b.book_id == book_id)
        .and_then(|b| b.cover_art_path);
    Ok(cover.and_then(|path| average_hex(&path)))
}

#[tauri::command]
pub fn set_favorite(
    state: State<'_, AppState>,
    book_id: String,
    favorite: bool,
) -> Result<(), String> {
    let store = state.store.lock().map_err(|_| lock_error())?;
    store.set_favorite(book_id, favorite).map_err(|e| e.to_string())
}

#[tauri::command]
pub fn set_setting(
    state: State<'_, AppState>,
    key: String,
    value: String,
) -> Result<(), String> {
    let store = state.store.lock().map_err(|_| lock_error())?;
    store.set_setting(key, value).map_err(|e| e.to_string())
}

#[tauri::command]
pub fn get_setting(
    state: State<'_, AppState>,
    key: String,
) -> Result<Option<String>, String> {
    let store = state.store.lock().map_err(|_| lock_error())?;
    store.setting(key).map_err(|e| e.to_string())
}

/// Downsamples to a thumbnail and averages sRGB channels. Small input,
/// small output — never run on the UI thread for more than a frame.
fn average_hex(path: &str) -> Option<String> {
    let img = image::open(path).ok()?;
    let thumb = img.thumbnail(48, 48).to_rgb8();
    let (mut r, mut g, mut b, mut n) = (0u64, 0u64, 0u64, 0u64);
    for pixel in thumb.pixels() {
        r += pixel[0] as u64;
        g += pixel[1] as u64;
        b += pixel[2] as u64;
        n += 1;
    }
    if n == 0 {
        return None;
    }
    Some(format!("#{:02x}{:02x}{:02x}", r / n, g / n, b / n))
}

/// Reads a local cover art image from disk and returns it as a data URI
/// (e.g. `data:image/jpeg;base64,...`). This guarantees that cover art displays
/// reliably in WebKitGTK regardless of asset-protocol sandbox quirks or origin policies.
#[tauri::command]
pub fn get_cover_data(path: String) -> Result<Option<String>, String> {
    let p = std::path::Path::new(&path);
    if !p.is_file() {
        return Ok(None);
    }
    let bytes = match std::fs::read(p) {
        Ok(b) => b,
        Err(e) => return Err(e.to_string()),
    };
    let mime = if path.ends_with(".png") || path.ends_with(".PNG") {
        "image/png"
    } else if path.ends_with(".webp") || path.ends_with(".WEBP") {
        "image/webp"
    } else if path.ends_with(".gif") || path.ends_with(".GIF") {
        "image/gif"
    } else {
        "image/jpeg"
    };
    Ok(Some(format!("data:{};base64,{}", mime, to_base64(&bytes))))
}

fn to_base64(bytes: &[u8]) -> String {
    const TABLE: &[u8; 64] = b"ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
    let mut out = String::with_capacity(bytes.len() * 4 / 3 + 4);
    for chunk in bytes.chunks(3) {
        let b0 = chunk[0];
        let b1 = chunk.get(1).copied().unwrap_or(0);
        let b2 = chunk.get(2).copied().unwrap_or(0);
        out.push(TABLE[(b0 >> 2) as usize] as char);
        out.push(TABLE[(((b0 & 0x03) << 4) | (b1 >> 4)) as usize] as char);
        if chunk.len() > 1 {
            out.push(TABLE[(((b1 & 0x0F) << 2) | (b2 >> 6)) as usize] as char);
        } else {
            out.push('=');
        }
        if chunk.len() > 2 {
            out.push(TABLE[(b2 & 0x3F) as usize] as char);
        } else {
            out.push('=');
        }
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn cover_accent_reads_fixture_art() {
        let path = std::path::Path::new(env!("CARGO_MANIFEST_DIR"))
            .join("../../..")
            .join("crates/fixtures")
            .join("cover.png");
        let hex = average_hex(&path.to_string_lossy());
        let hex = hex.expect("fixture cover should decode");
        assert!(hex.starts_with('#') && hex.len() == 7, "got {hex}");
        assert!(average_hex("/does/not/exist.png").is_none());
    }

    #[test]
    fn get_cover_data_reads_fixture() {
        let path = std::path::Path::new(env!("CARGO_MANIFEST_DIR"))
            .join("../../..")
            .join("crates/fixtures")
            .join("cover.png");
        let data = get_cover_data(path.to_string_lossy().into_owned()).unwrap();
        assert!(data.is_some());
        let uri = data.unwrap();
        assert!(uri.starts_with("data:image/png;base64,"));
        assert!(uri.len() > 100);
    }
}
