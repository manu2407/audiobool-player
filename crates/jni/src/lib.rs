use jni::objects::{GlobalRef, JClass, JObject, JString};
use jni::sys::{jboolean, jint, jstring, JNI_VERSION_1_6};
use jni::{JNIEnv, JavaVM};
use serde::Serialize;
use shrovia_core::{LibraryFolder, LibraryStore, PlaybackState};
use std::sync::{Mutex, OnceLock};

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

// Static error envelopes used when serializing the real payload fails or
// allocating its jstring fails. These are pre-built `&str` literals, so
// producing them needs no allocation beyond the jstring itself.
const SERIALIZE_ERROR_JSON: &str = r#"{"ok":false,"error":"serialization failed"}"#;
const ALLOC_ERROR_JSON: &str = r#"{"ok":false,"error":"failed to allocate response string"}"#;

// Helper to convert Result to JSON string for JNI.
// NEVER returns a null jstring on the normal error paths: a serde failure
// falls back to the static error envelope above, and a `new_string` failure
// for the payload retries with the short static envelope. Only if even that
// tiny allocation fails (OOM so severe the JVM cannot allocate a few dozen
// bytes) do we return null — documented here as the unreachable OOM last
// resort; the Kotlin side treats null as an error rather than aborting.
fn to_json_jstring<T: Serialize>(env: &mut JNIEnv, result: Result<T, String>) -> jstring {
    let response = match result {
        Ok(data) => JsonResponse::success(data),
        Err(err) => JsonResponse::error(err),
    };
    let json = match serde_json::to_string(&response) {
        Ok(json) => json,
        Err(_) => SERIALIZE_ERROR_JSON.to_string(),
    };
    match env.new_string(json) {
        Ok(s) => s.into_raw(),
        Err(_) => {
            // A failed `new_string` may leave a pending OOM exception;
            // clear it so the retry runs with a clean thread state.
            let _ = env.exception_clear();
            match env.new_string(ALLOC_ERROR_JSON) {
                Ok(s) => s.into_raw(),
                // Unreachable last resort (see helper comment above).
                Err(_) => std::ptr::null_mut(),
            }
        }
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
    CALLBACK
        .lock()
        .unwrap_or_else(|poisoned| poisoned.into_inner())
}

fn get_store() -> Result<&'static LibraryStore, String> {
    STORE
        .get()
        .ok_or_else(|| "LibraryStore not initialized. Call openLibraryStore first.".to_string())
}

#[no_mangle]
pub extern "system" fn Java_com_shrovia_player_bridge_NativeBridge_openLibraryStore(
    mut env: JNIEnv,
    _class: JClass,
    path: JString,
) -> jstring {
    let result = get_string(&mut env, &path).and_then(|path| {
        if STORE.get().is_some() {
            return Ok("already_open".to_string());
        }

        LibraryStore::open(path)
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
pub extern "system" fn Java_com_shrovia_player_bridge_NativeBridge_setSetting(
    mut env: JNIEnv,
    _class: JClass,
    key: JString,
    value: JString,
) -> jstring {
    let result = get_string(&mut env, &key).and_then(|key| {
        get_string(&mut env, &value).and_then(|value| {
            get_store()
                .and_then(|store| store.set_setting(key, value).map_err(|e| e.to_string()))
                .map(|_| "ok".to_string())
        })
    });

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_shrovia_player_bridge_NativeBridge_setting(
    mut env: JNIEnv,
    _class: JClass,
    key: JString,
) -> jstring {
    let result = get_string(&mut env, &key).and_then(|key| {
        get_store().and_then(|store| store.setting(key).map_err(|e| e.to_string()))
    });

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_shrovia_player_bridge_NativeBridge_allSettings(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    let result = get_store().and_then(|store| store.all_settings().map_err(|e| e.to_string()));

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
pub extern "system" fn Java_com_shrovia_player_bridge_NativeBridge_startWatchLibrary(
    mut env: JNIEnv,
    _class: JClass,
    folder_path: JString,
    cache_dir: JString,
    callback: JObject,
) -> jstring {
    let result = get_string(&mut env, &folder_path).and_then(|folder_path| {
        get_string(&mut env, &cache_dir).and_then(|cache_dir| {
            // Validate BEFORE retaining the callback: store must exist and
            // the callback must be non-null before any GlobalRef is created
            // or stored.
            if callback.is_null() {
                return Err("watch callback must not be null".to_string());
            }
            let store = get_store()?;
            // Retain BEFORE starting the watcher: its startup scan can fire
            // an immediate event, and events read the CALLBACK slot at event
            // time — retaining only after start could drop that first event
            // on fast/small scans. If start then fails, the slot is cleared
            // below so no stale callback is retained.
            let callback_ref = env
                .new_global_ref(&callback)
                .map_err(|e| format!("invalid watch callback: {e}"))?;
            *callback_lock() = Some(callback_ref);
            store
                .start_library_watch_generic(folder_path, cache_dir, move |event| {
                    if let Some(vm) = VM.get() {
                        if let Ok(mut env) = vm.attach_current_thread() {
                            // Duplicate the stored GlobalRef under the lock,
                            // then DROP the lock before calling into Kotlin.
                            // jni 0.21 `GlobalRef: Clone` (Arc-guarded): the
                            // clone shares the underlying global ref, which
                            // DeleteGlobalRef only when the last clone drops
                            // (there is no public `delete_global_ref` in
                            // 0.21). Holding the clone keeps the object alive
                            // for the call even if stopWatchLibrary clears
                            // the slot concurrently.
                            let callback_ref = {
                                let lock = callback_lock();
                                lock.as_ref().map(|stored| stored.clone())
                            };
                            if let Some(callback_ref) = callback_ref {
                                let json = serde_json::to_string(&event).unwrap_or_default();
                                match env.new_string(json) {
                                    Ok(j_json) => {
                                        match env.call_method(
                                            &callback_ref,
                                            "onEvent",
                                            "(Ljava/lang/String;)V",
                                            &[jni::objects::JValue::from(&j_json)],
                                        ) {
                                            Ok(_) => {
                                                if let Ok(true) = env.exception_check() {
                                                    eprintln!(
                                                        "[shrovia-jni] watch callback \
                                                         onEvent left a pending \
                                                         exception; clearing"
                                                    );
                                                    let _ = env.exception_clear();
                                                }
                                            }
                                            Err(e) => {
                                                eprintln!(
                                                    "[shrovia-jni] watch callback \
                                                     onEvent failed: {e}"
                                                );
                                                let _ = env.exception_clear();
                                            }
                                        }
                                    }
                                    Err(e) => {
                                        eprintln!(
                                            "[shrovia-jni] watch callback failed to \
                                             allocate event string: {e}"
                                        );
                                        let _ = env.exception_clear();
                                    }
                                }
                                // `callback_ref` drops here (Arc decrement).
                            }
                        }
                    }
                })
                .map_err(|e| {
                    // Start failed: clear the slot retained above so no stale
                    // callback survives (dropping it DeleteGlobalRefs once
                    // any in-flight clone also drops).
                    *callback_lock() = None;
                    e.to_string()
                })
                .map(|()| "ok".to_string())
        })
    });

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_shrovia_player_bridge_NativeBridge_stopWatchLibrary(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    // Take the callback OUT of the slot FIRST (under lock, then drop the
    // lock): from this moment no event can dup it, so nothing new can be
    // delivered to the old callback once stop begins. Only then stop the
    // core watcher, and only then delete the taken global ref — dropping
    // it on this attached JNI thread DeleteGlobalRefs the object once the
    // last in-flight clone (see startWatchLibrary) also drops.
    let taken_callback = {
        let mut lock = callback_lock();
        lock.take()
    };

    let result = get_store()
        .and_then(|store| store.stop_library_watch().map_err(|e| e.to_string()))
        .map(|_| "ok".to_string());

    drop(taken_callback);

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
mod contract_tests {
    //! Golden envelope tests: `JsonResponse` is private to this cdylib
    //! crate, so its serialization is pinned here against the same
    //! contracts/jni/ fixtures the Kotlin tests decode (docs/JNI_BRIDGE.md).

    use super::*;

    fn fixture_value(name: &str) -> serde_json::Value {
        // crates/jni -> repo root is two levels up.
        let path = std::path::PathBuf::from(env!("CARGO_MANIFEST_DIR"))
            .join("../../contracts/jni")
            .join(name);
        let text = std::fs::read_to_string(&path)
            .unwrap_or_else(|e| panic!("failed to read {}: {e}", path.display()));
        serde_json::from_str(&text)
            .unwrap_or_else(|e| panic!("invalid JSON in {}: {e}", path.display()))
    }

    fn golden_book() -> shrovia_core::BookSummary {
        shrovia_core::BookSummary {
            book_id: "book-0001".to_string(),
            file_path: "/library/The Left Hand of Darkness.m4b".to_string(),
            fingerprint: "fp-0123456789abcdef".to_string(),
            title: "The Left Hand of Darkness".to_string(),
            author: Some("Ursula K. Le Guin".to_string()),
            album: Some("The Left Hand of Darkness".to_string()),
            narrator: Some("George Guidall".to_string()),
            series: Some("Hainish Cycle".to_string()),
            series_position: Some(4.0),
            publisher: Some("Recorded Books".to_string()),
            genre: Some("Science Fiction".to_string()),
            year: Some("2000".to_string()),
            description: Some("A lone envoy journeys across the frozen planet Gethen.".to_string()),
            duration_ms: 46_800_000,
            format: "m4b".to_string(),
            bitrate_kbps: Some(128),
            sample_rate_hz: Some(44_100),
            cover_art_path: Some("/library/covers/left-hand-of-darkness.jpg".to_string()),
            file_size: 749_000_000,
            modified_at: 1_750_000_000_000,
            added_at: 1_751_000_000_000,
            last_played_at: Some(1_760_000_000_000),
            resume_position_ms: Some(12_345_678),
            is_favorite: true,
        }
    }

    #[test]
    fn json_response_success_matches_golden_fixture() {
        let actual =
            serde_json::to_value(JsonResponse::success(golden_book())).expect("serializes");
        assert_eq!(actual, fixture_value("json_response_success.json"));
        assert!(
            !actual
                .as_object()
                .expect("envelope is an object")
                .contains_key("error"),
            "success envelope must omit the error key"
        );
    }

    #[test]
    fn json_response_error_matches_golden_fixture_and_omits_data() {
        let actual = serde_json::to_value(JsonResponse::<shrovia_core::BookSummary>::error(
            "library folder does not exist: /library".to_string(),
        ))
        .expect("serializes");
        assert_eq!(actual, fixture_value("json_response_error.json"));
        assert!(
            !actual
                .as_object()
                .expect("envelope is an object")
                .contains_key("data"),
            "error envelope must omit the data key (skip_serializing_if)"
        );
    }

    #[test]
    fn static_error_envelopes_are_valid_error_json() {
        for raw in [SERIALIZE_ERROR_JSON, ALLOC_ERROR_JSON] {
            let value: serde_json::Value =
                serde_json::from_str(raw).expect("static envelope is valid JSON");
            assert_eq!(value["ok"], serde_json::Value::Bool(false));
            assert!(
                value["error"].is_string(),
                "static envelope carries an error string"
            );
            assert!(
                !value
                    .as_object()
                    .expect("envelope is an object")
                    .contains_key("data"),
                "static error envelope must omit the data key"
            );
        }
    }
}
