use audiobool_core::api;
use audiobool_core::{LibraryFolder, LibraryStore, PlaybackState};
use jni::objects::{JClass, JString, JObject, GlobalRef};
use jni::sys::{jstring, jint, jboolean, JNI_VERSION_1_6};
use jni::{JNIEnv, JavaVM};
use serde::Serialize;
use std::sync::{OnceLock, Mutex};

static STORE: OnceLock<LibraryStore> = OnceLock::new();
static VM: OnceLock<JavaVM> = OnceLock::new();
static CALLBACK: Mutex<Option<GlobalRef>> = Mutex::new(None);

#[no_mangle]
pub extern "system" fn JNI_OnLoad(vm: JavaVM, _reserved: *mut std::ffi::c_void) -> jint {
    let _ = VM.set(vm);
    JNI_VERSION_1_6
}

#[derive(Serialize)]
struct JsonResponse<T> {
    ok: bool,
    #[serde(skip_serializing_if = "Option::is_none")]
    data: Option<T>,
    #[serde(skip_serializing_if = "Option::is_none")]
    error: Option<String>,
}

impl<T> JsonResponse<T> {
    fn success(data: T) -> Self {
        Self {
            ok: true,
            data: Some(data),
            error: None,
        }
    }

    fn error(msg: String) -> Self {
        Self {
            ok: false,
            data: None,
            error: Some(msg),
        }
    }
}

// Helper to convert Result to JSON string for JNI.
// A failing `new_string` (OOM) yields a null jstring; the Kotlin side treats
// null/unparseable responses as errors instead of the process aborting here.
fn to_json_jstring<T: Serialize>(env: &mut JNIEnv, result: Result<T, String>) -> jstring {
    let response = match result {
        Ok(data) => JsonResponse::success(data),
        Err(err) => JsonResponse::error(err),
    };
    match serde_json::to_string(&response) {
        Ok(json) => env.new_string(json).map(|s| s.into_raw()).unwrap_or(std::ptr::null_mut()),
        Err(_) => std::ptr::null_mut(),
    }
}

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

/// Poisoned mutexes still contain valid data for this use case; recover
/// instead of panicking on the JNI thread.
fn callback_lock() -> std::sync::MutexGuard<'static, Option<GlobalRef>> {
    CALLBACK.lock().unwrap_or_else(|poisoned| poisoned.into_inner())
}

fn get_store() -> Result<&'static LibraryStore, String> {
    STORE.get().ok_or_else(|| "LibraryStore not initialized. Call openLibraryStore first.".to_string())
}

#[no_mangle]
pub extern "system" fn Java_com_book_player_bridge_NativeBridge_openLibraryStore(
    mut env: JNIEnv,
    _class: JClass,
    path: JString,
) -> jstring {
    let result = get_string(&mut env, &path).and_then(|path| {
        if STORE.get().is_some() {
            return Ok("already_open".to_string());
        }

        api::open_library_store(path)
            .map(|store| {
                if STORE.set(store).is_err() {
                    // Raced with another opener; the first store wins and is shared.
                    return "already_open".to_string();
                }
                "ok".to_string()
            })
            .map_err(|e| e.to_string())
    });

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_book_player_bridge_NativeBridge_listBooks(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    let result = get_store()
        .and_then(|store| api::list_books(store).map_err(|e| e.to_string()));

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_book_player_bridge_NativeBridge_searchBooks(
    mut env: JNIEnv,
    _class: JClass,
    query: JString,
    sort: JString,
    desc: jboolean,
    limit: i64,
    offset: i64,
) -> jstring {
    let query: Option<String> = if query.is_null() {
        None
    } else {
        match get_string(&mut env, &query) {
            Ok(v) => Some(v),
            Err(e) => return to_json_jstring::<Option<Vec<audiobool_core::BookSummary>>>(&mut env, Err(e)),
        }
    };
    let result = get_string(&mut env, &sort).and_then(|sort| {
        let limit = if limit < 0 { None } else { Some(limit as u32) };
        get_store().and_then(|store| {
            api::search_books(store, query, sort, desc != 0, limit, offset as u32)
                .map_err(|e| e.to_string())
        })
    });

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_book_player_bridge_NativeBridge_listChapters(
    mut env: JNIEnv,
    _class: JClass,
    book_id: JString,
) -> jstring {
    let result = get_string(&mut env, &book_id).and_then(|book_id| {
        get_store()
            .and_then(|store| api::list_chapters(store, book_id).map_err(|e| e.to_string()))
    });

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_book_player_bridge_NativeBridge_resumePlayback(
    mut env: JNIEnv,
    _class: JClass,
    book_id: JString,
    smart_rewind_ms: i64,
) -> jstring {
    let result = get_string(&mut env, &book_id).and_then(|book_id| {
        get_store().and_then(|store| {
            api::resume_playback(store, book_id, smart_rewind_ms).map_err(|e| e.to_string())
        })
    });

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_book_player_bridge_NativeBridge_preparePlayback(
    mut env: JNIEnv,
    _class: JClass,
    book_id: JString,
    rewind_key: JString,
    fallback_rewind_ms: i64,
) -> jstring {
    let result = get_string(&mut env, &book_id).and_then(|book_id| {
        get_string(&mut env, &rewind_key).and_then(|rewind_key| {
            get_store().and_then(|store| {
                api::prepare_resume(store, book_id, rewind_key, fallback_rewind_ms)
                    .map_err(|e| e.to_string())
            })
        })
    });

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_book_player_bridge_NativeBridge_savePlaybackState(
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
            .and_then(|store| api::save_playback_state(store, state).map_err(|e| e.to_string()))
            .map(|_| "ok".to_string())
    });

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_book_player_bridge_NativeBridge_savePlaybackSpeed(
    mut env: JNIEnv,
    _class: JClass,
    book_id: JString,
    speed: f64,
) -> jstring {
    let result = get_string(&mut env, &book_id).and_then(|book_id| {
        get_store()
            .and_then(|store| api::save_playback_speed(store, book_id, speed).map_err(|e| e.to_string()))
            .map(|_| "ok".to_string())
    });

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_book_player_bridge_NativeBridge_setFavorite(
    mut env: JNIEnv,
    _class: JClass,
    book_id: JString,
    favorite: jboolean,
) -> jstring {
    let result = get_string(&mut env, &book_id).and_then(|book_id| {
        get_store()
            .and_then(|store| api::set_favorite(store, book_id, favorite != 0).map_err(|e| e.to_string()))
            .map(|_| "ok".to_string())
    });

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_book_player_bridge_NativeBridge_playbackSpeed(
    mut env: JNIEnv,
    _class: JClass,
    book_id: JString,
) -> jstring {
    let result = get_string(&mut env, &book_id).and_then(|book_id| {
        get_store()
            .and_then(|store| api::playback_speed(store, book_id).map_err(|e| e.to_string()))
    });

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_book_player_bridge_NativeBridge_addBookmark(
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
        get_store()
            .and_then(|store| api::add_bookmark(store, book_id, position_ms, note).map_err(|e| e.to_string()))
    });

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_book_player_bridge_NativeBridge_listBookmarks(
    mut env: JNIEnv,
    _class: JClass,
    book_id: JString,
) -> jstring {
    let result = get_string(&mut env, &book_id).and_then(|book_id| {
        get_store()
            .and_then(|store| api::list_bookmarks(store, book_id).map_err(|e| e.to_string()))
    });

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_book_player_bridge_NativeBridge_deleteBookmark(
    mut env: JNIEnv,
    _class: JClass,
    id: i64,
) -> jstring {
    let result = get_store()
        .and_then(|store| api::delete_bookmark(store, id).map_err(|e| e.to_string()))
        .map(|_| "ok".to_string());

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_book_player_bridge_NativeBridge_setSetting(
    mut env: JNIEnv,
    _class: JClass,
    key: JString,
    value: JString,
) -> jstring {
    let result = get_string(&mut env, &key).and_then(|key| {
        get_string(&mut env, &value).and_then(|value| {
            get_store()
                .and_then(|store| api::set_setting(store, key, value).map_err(|e| e.to_string()))
                .map(|_| "ok".to_string())
        })
    });

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_book_player_bridge_NativeBridge_setting(
    mut env: JNIEnv,
    _class: JClass,
    key: JString,
) -> jstring {
    let result = get_string(&mut env, &key).and_then(|key| {
        get_store().and_then(|store| api::setting(store, key).map_err(|e| e.to_string()))
    });

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_book_player_bridge_NativeBridge_libraryFolder(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    let result = get_store()
        .and_then(|store| api::library_folder(store).map_err(|e| e.to_string()));

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_book_player_bridge_NativeBridge_setLibraryFolder(
    mut env: JNIEnv,
    _class: JClass,
    path: JString,
    last_scan_at: i64,
) -> jstring {
    let result = get_string(&mut env, &path).and_then(|path| {
        let folder = LibraryFolder { path, last_scan_at };
        get_store()
            .and_then(|store| api::set_library_folder(store, folder).map_err(|e| e.to_string()))
            .map(|_| "ok".to_string())
    });

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_book_player_bridge_NativeBridge_waveformForBook(
    mut env: JNIEnv,
    _class: JClass,
    book_id: JString,
) -> jstring {
    let result = get_string(&mut env, &book_id).and_then(|book_id| {
        get_store()
            .and_then(|store| api::waveform_for_book(store, book_id).map_err(|e| e.to_string()))
    });

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_book_player_bridge_NativeBridge_startWatchLibrary(
    mut env: JNIEnv,
    _class: JClass,
    folder_path: JString,
    cache_dir: JString,
    callback: JObject,
) -> jstring {
    let result = get_string(&mut env, &folder_path).and_then(|folder_path| {
        get_string(&mut env, &cache_dir).and_then(|cache_dir| {
            let callback_ref = match env.new_global_ref(callback) {
                Ok(r) => r,
                Err(e) => return Err(format!("invalid watch callback: {e}")),
            };
            *callback_lock() = Some(callback_ref);

            get_store()
                .and_then(|store| {
                    store.start_library_watch_generic(folder_path, cache_dir, move |event| {
                        if let Some(vm) = VM.get() {
                            if let Ok(mut env) = vm.attach_current_thread() {
                                let lock = callback_lock();
                                if let Some(callback) = lock.as_ref() {
                                    let json = serde_json::to_string(&event).unwrap_or_default();
                                    if let Ok(j_json) = env.new_string(json) {
                                        let _ = env.call_method(
                                            callback,
                                            "onEvent",
                                            "(Ljava/lang/String;)V",
                                            &[jni::objects::JValue::from(&j_json)],
                                        );
                                    }
                                }
                            }
                        }
                    })
                    .map_err(|e| e.to_string())
                })
                .map(|_| "ok".to_string())
        })
    });

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_book_player_bridge_NativeBridge_stopWatchLibrary(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    let result = get_store()
        .and_then(|store| api::stop_library_watch(store).map_err(|e| e.to_string()))
        .map(|_| "ok".to_string());

    // Clear callback ref
    *callback_lock() = None;

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_book_player_bridge_NativeBridge_generateWaveform(
    mut env: JNIEnv,
    _class: JClass,
    book_id: JString,
) -> jstring {
    let result = get_string(&mut env, &book_id).and_then(|book_id| {
        let store = get_store()?;
        pollster::block_on(api::generate_waveform(store, book_id))
            .map_err(|e| e.to_string())
    });

    to_json_jstring(&mut env, result)
}
