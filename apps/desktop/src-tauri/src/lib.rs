//! Book Player — Linux desktop shell (Tauri + Svelte).
//!
//! Architecture: the Svelte frontend owns screens and presentation only.
//! [`audiobool_core`] owns library indexing, chapters, resume policy, and
//! SQLite. mpv (sidecar process, see `mpv.rs`) owns raw audio decode.
//! This crate is the thin Tauri calling convention between them.

mod library;
mod mpv;

use library::AppState;
use tauri::Manager;

#[cfg_attr(mobile, tauri::mobile_entry_point)]
pub fn run() {
    tauri::Builder::default()
        .plugin(tauri_plugin_opener::init())
        .plugin(tauri_plugin_dialog::init())
        .setup(|app| {
            let state = AppState::new(app.handle())?;
            app.manage(state);
            Ok(())
        })
        .invoke_handler(tauri::generate_handler![
            library::scan_library,
            library::list_books,
            library::search_books,
            library::get_book,
            library::library_folder,
            library::save_position,
            library::save_speed,
            library::list_bookmarks,
            library::add_bookmark,
            library::delete_bookmark,
            library::mpv_play,
            library::mpv_set_paused,
            library::mpv_seek_relative,
            library::mpv_seek_absolute,
            library::mpv_set_speed,
            library::mpv_set_volume,
            library::mpv_stop,
            library::mpv_set_audio_filter,
            library::mpv_status,
            library::cover_accent,
            library::get_cover_data,
            library::set_favorite,
            library::set_setting,
            library::get_setting,
        ])
        .run(tauri::generate_context!())
        .expect("error while running Book Player");
}
