use jni::objects::{JClass, JString};
use jni::sys::{jboolean, jstring};
use jni::JNIEnv;

use shrovia_core::{LibraryFolder, PlaybackState};

mod callback;
mod envelope;
mod settings;
mod store;

use envelope::to_json_jstring;
use store::get_store;

/// Extracts a JString without panicking; a null or invalid reference becomes
/// an error surfaced to Kotlin as `{"ok": false}` rather than an abort.
fn get_string(env: &mut JNIEnv, s: &JString) -> Result<String, String> {
    if s.is_null() {
        return Err("null string argument".to_string());
    }
    env.get_string(s)
        .map(|v| v.into())
        .map_err(|e| format!("invalid string argument: {e}"))
}

#[no_mangle]
pub extern "system" fn Java_com_shrovia_player_bridge_NativeBridge_listBooks(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    let result = get_store().and_then(|store| store.list_books().map_err(|e| e.to_string()));

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_shrovia_player_bridge_NativeBridge_bookDetails(
    mut env: JNIEnv,
    _class: JClass,
    book_id: JString,
) -> jstring {
    let result = get_string(&mut env, &book_id).and_then(|book_id| {
        get_store().and_then(|store| store.book_details(book_id).map_err(|e| e.to_string()))
    });

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_shrovia_player_bridge_NativeBridge_searchBooks(
    mut env: JNIEnv,
    _class: JClass,
    query: JString,
    sort: JString,
    desc: jboolean,
    limit: i64,
    offset: i64,
) -> jstring {
    // A negative offset is a caller bug: wrapping it via `offset as u32`
    // would silently page to a huge offset. Surface an error envelope
    // instead. (Contrast with `limit` below: <0 means "no limit", and a
    // value above u32::MAX is clamped, because limit is only a page-size
    // cap — saturating it has no observable meaning, whereas offset is a
    // position the caller can be wrong about.)
    if offset < 0 {
        return to_json_jstring::<Option<Vec<shrovia_core::BookSummary>>>(
            &mut env,
            Err("offset must be >= 0".to_string()),
        );
    }
    let query: Option<String> = if query.is_null() {
        None
    } else {
        match get_string(&mut env, &query) {
            Ok(v) => Some(v),
            Err(e) => {
                return to_json_jstring::<Option<Vec<shrovia_core::BookSummary>>>(&mut env, Err(e))
            }
        }
    };
    let result = get_string(&mut env, &sort).and_then(|sort| {
        let limit = if limit < 0 {
            None
        } else {
            Some(limit.min(u32::MAX as i64) as u32)
        };
        get_store().and_then(|store| {
            store
                .search_books(query, sort, desc != 0, limit, offset as u32)
                .map_err(|e| e.to_string())
        })
    });

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_shrovia_player_bridge_NativeBridge_listChapters(
    mut env: JNIEnv,
    _class: JClass,
    book_id: JString,
) -> jstring {
    let result = get_string(&mut env, &book_id).and_then(|book_id| {
        get_store().and_then(|store| store.list_chapters(book_id).map_err(|e| e.to_string()))
    });

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_shrovia_player_bridge_NativeBridge_resumePlayback(
    mut env: JNIEnv,
    _class: JClass,
    book_id: JString,
    smart_rewind_ms: i64,
) -> jstring {
    let result = get_string(&mut env, &book_id).and_then(|book_id| {
        get_store().and_then(|store| {
            store
                .resume_playback(book_id, smart_rewind_ms)
                .map_err(|e| e.to_string())
        })
    });

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_shrovia_player_bridge_NativeBridge_preparePlayback(
    mut env: JNIEnv,
    _class: JClass,
    book_id: JString,
    rewind_key: JString,
    fallback_rewind_ms: i64,
) -> jstring {
    let result = get_string(&mut env, &book_id).and_then(|book_id| {
        get_string(&mut env, &rewind_key).and_then(|rewind_key| {
            get_store().and_then(|store| {
                store
                    .prepare_resume(book_id, rewind_key, fallback_rewind_ms)
                    .map_err(|e| e.to_string())
            })
        })
    });

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_shrovia_player_bridge_NativeBridge_savePlaybackState(
    mut env: JNIEnv,
    _class: JClass,
    book_id: JString,
    position_ms: i64,
    duration_ms: i64,
    updated_at: i64,
) -> jstring {
    let result = get_string(&mut env, &book_id).and_then(|book_id| {
        let state = PlaybackState {
            book_id,
            position_ms,
            duration_ms,
            updated_at,
        };
        get_store()
            .and_then(|store| store.save_playback_state(state).map_err(|e| e.to_string()))
            .map(|_| "ok".to_string())
    });

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_shrovia_player_bridge_NativeBridge_savePlaybackSpeed(
    mut env: JNIEnv,
    _class: JClass,
    book_id: JString,
    speed: f64,
) -> jstring {
    let result = get_string(&mut env, &book_id).and_then(|book_id| {
        get_store()
            .and_then(|store| {
                store
                    .save_playback_speed(book_id, speed)
                    .map_err(|e| e.to_string())
            })
            .map(|_| "ok".to_string())
    });

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_shrovia_player_bridge_NativeBridge_setFavorite(
    mut env: JNIEnv,
    _class: JClass,
    book_id: JString,
    favorite: jboolean,
) -> jstring {
    let result = get_string(&mut env, &book_id).and_then(|book_id| {
        get_store()
            .and_then(|store| {
                store
                    .set_favorite(book_id, favorite != 0)
                    .map_err(|e| e.to_string())
            })
            .map(|_| "ok".to_string())
    });

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_shrovia_player_bridge_NativeBridge_playbackSpeed(
    mut env: JNIEnv,
    _class: JClass,
    book_id: JString,
) -> jstring {
    let result = get_string(&mut env, &book_id).and_then(|book_id| {
        get_store().and_then(|store| store.playback_speed(book_id).map_err(|e| e.to_string()))
    });

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_shrovia_player_bridge_NativeBridge_addBookmark(
    mut env: JNIEnv,
    _class: JClass,
    book_id: JString,
    position_ms: i64,
    note: JString,
) -> jstring {
    let result = get_string(&mut env, &book_id).and_then(|book_id| {
        let note: Option<String> = if note.is_null() {
            None
        } else {
            match get_string(&mut env, &note) {
                Ok(v) => Some(v),
                Err(e) => return Err(e),
            }
        };
        get_store().and_then(|store| {
            store
                .add_bookmark(book_id, position_ms, note)
                .map_err(|e| e.to_string())
        })
    });

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_shrovia_player_bridge_NativeBridge_listBookmarks(
    mut env: JNIEnv,
    _class: JClass,
    book_id: JString,
) -> jstring {
    let result = get_string(&mut env, &book_id).and_then(|book_id| {
        get_store().and_then(|store| store.list_bookmarks(book_id).map_err(|e| e.to_string()))
    });

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_shrovia_player_bridge_NativeBridge_deleteBookmark(
    mut env: JNIEnv,
    _class: JClass,
    id: i64,
) -> jstring {
    let result = get_store()
        .and_then(|store| store.delete_bookmark(id).map_err(|e| e.to_string()))
        .map(|_| "ok".to_string());

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_shrovia_player_bridge_NativeBridge_libraryFolder(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    let result = get_store().and_then(|store| store.library_folder().map_err(|e| e.to_string()));

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_shrovia_player_bridge_NativeBridge_setLibraryFolder(
    mut env: JNIEnv,
    _class: JClass,
    path: JString,
    last_scan_at: i64,
) -> jstring {
    let result = get_string(&mut env, &path).and_then(|path| {
        let folder = LibraryFolder { path, last_scan_at };
        get_store()
            .and_then(|store| store.set_library_folder(folder).map_err(|e| e.to_string()))
            .map(|_| "ok".to_string())
    });

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_shrovia_player_bridge_NativeBridge_waveformForBook(
    mut env: JNIEnv,
    _class: JClass,
    book_id: JString,
) -> jstring {
    let result = get_string(&mut env, &book_id).and_then(|book_id| {
        get_store().and_then(|store| store.waveform_for_book(book_id).map_err(|e| e.to_string()))
    });

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_shrovia_player_bridge_NativeBridge_generateWaveform(
    mut env: JNIEnv,
    _class: JClass,
    book_id: JString,
) -> jstring {
    let result = get_string(&mut env, &book_id).and_then(|book_id| {
        let store = get_store()?;
        pollster::block_on(store.generate_waveform(book_id)).map_err(|e| e.to_string())
    });

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_shrovia_player_bridge_NativeBridge_upsertBook(
    mut env: JNIEnv,
    _class: JClass,
    book_json: JString,
) -> jstring {
    let result = (|| -> Result<String, String> {
        let json_str = get_string(&mut env, &book_json)?;
        let summary: shrovia_core::BookSummary = serde_json::from_str(&json_str)
            .map_err(|e| format!("Failed to parse BookSummary: {e}"))?;
        let store = get_store()?;
        store.upsert_book(summary).map_err(|e| e.to_string())?;
        Ok("ok".to_string())
    })();

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_shrovia_player_bridge_NativeBridge_removeFile(
    mut env: JNIEnv,
    _class: JClass,
    file_path: JString,
) -> jstring {
    let result = (|| -> Result<String, String> {
        let path = get_string(&mut env, &file_path)?;
        let store = get_store()?;
        store.remove_file(path).map_err(|e| e.to_string())?;
        Ok("ok".to_string())
    })();

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_shrovia_player_bridge_NativeBridge_saveChapters(
    mut env: JNIEnv,
    _class: JClass,
    book_id: JString,
    chapters_json: JString,
) -> jstring {
    let result = (|| -> Result<String, String> {
        let id = get_string(&mut env, &book_id)?;
        let json_str = get_string(&mut env, &chapters_json)?;
        let chapters: Vec<shrovia_core::Chapter> = serde_json::from_str(&json_str)
            .map_err(|e| format!("Failed to parse chapters: {e}"))?;
        let store = get_store()?;
        store
            .save_chapters(id, chapters)
            .map_err(|e| e.to_string())?;
        Ok("ok".to_string())
    })();

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_shrovia_player_bridge_NativeBridge_saveBookDownload(
    mut env: JNIEnv,
    _class: JClass,
    book_id: JString,
    local_dir: JString,
    tracks_json: JString,
    total_bytes: jni::sys::jlong,
    downloaded_at: jni::sys::jlong,
) -> jstring {
    let result = (|| -> Result<String, String> {
        let id = get_string(&mut env, &book_id)?;
        let dir = get_string(&mut env, &local_dir)?;
        let tracks = get_string(&mut env, &tracks_json)?;
        let store = get_store()?;
        store
            .save_book_download(id, dir, tracks, total_bytes, downloaded_at)
            .map_err(|e| e.to_string())?;
        Ok("ok".to_string())
    })();

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_shrovia_player_bridge_NativeBridge_removeBookDownload(
    mut env: JNIEnv,
    _class: JClass,
    book_id: JString,
) -> jstring {
    let result = (|| -> Result<String, String> {
        let id = get_string(&mut env, &book_id)?;
        let store = get_store()?;
        store.remove_book_download(id).map_err(|e| e.to_string())?;
        Ok("ok".to_string())
    })();

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_shrovia_player_bridge_NativeBridge_getBookDownload(
    mut env: JNIEnv,
    _class: JClass,
    book_id: JString,
) -> jstring {
    #[derive(serde::Serialize)]
    struct DownloadDto {
        local_dir: String,
        tracks_json: String,
        total_bytes: i64,
        downloaded_at: i64,
    }
    let result = (|| -> Result<Option<DownloadDto>, String> {
        let id = get_string(&mut env, &book_id)?;
        let store = get_store()?;
        let rec = store.get_book_download(id).map_err(|e| e.to_string())?;
        Ok(rec.map(
            |(local_dir, tracks_json, total_bytes, downloaded_at)| DownloadDto {
                local_dir,
                tracks_json,
                total_bytes,
                downloaded_at,
            },
        ))
    })();

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_shrovia_player_bridge_NativeBridge_listDownloadedBookIds(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    let result = (|| -> Result<Vec<String>, String> {
        let store = get_store()?;
        store.list_downloaded_book_ids().map_err(|e| e.to_string())
    })();

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_shrovia_player_bridge_NativeBridge_listBookDownloads(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    #[derive(serde::Serialize)]
    struct BookDownloadEntryDto {
        book_id: String,
        local_dir: String,
        total_bytes: i64,
        downloaded_at: i64,
    }
    let result = (|| -> Result<Vec<BookDownloadEntryDto>, String> {
        let store = get_store()?;
        let items = store.list_book_downloads().map_err(|e| e.to_string())?;
        Ok(items
            .into_iter()
            .map(
                |(book_id, local_dir, total_bytes, downloaded_at)| BookDownloadEntryDto {
                    book_id,
                    local_dir,
                    total_bytes,
                    downloaded_at,
                },
            )
            .collect())
    })();

    to_json_jstring(&mut env, result)
}

#[cfg(test)]
mod contract_tests;
