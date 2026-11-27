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

#[no_mangle]
pub extern "system" fn Java_com_book_player_bridge_NativeBridge_getDiscoverFeed(
    mut env: JNIEnv,
    _class: JClass,
    current_book_id: JString,
    saved_ids_json: JString,
) -> jstring {
    let result = (|| -> Result<audiobool_core::discovery::DiscoverFeed, String> {
        let current_id = get_string(&mut env, &current_book_id)
            .ok()
            .filter(|s| !s.trim().is_empty());

        let saved_json = get_string(&mut env, &saved_ids_json).unwrap_or_else(|_| "[]".to_string());
        let saved_ids: Vec<String> = serde_json::from_str(&saved_json).unwrap_or_default();

        // Dynamically inspect user's real library and suppression settings from SQLite
        let (lib_authors, lib_narrators, lib_series, lib_titles, dismissed_ids, listened_ids) = if let Ok(store) = get_store() {
            let (authors, narrators, series, titles) = if let Ok(books) = store.list_books() {
                let a: Vec<String> = books.iter().filter_map(|b| b.author.clone()).collect();
                let n: Vec<String> = books.iter().filter_map(|b| b.narrator.clone()).collect();
                let s: Vec<String> = books.iter().filter_map(|b| b.series.clone()).collect();
                let t: Vec<String> = books.iter().map(|b| b.title.clone()).collect();
                (a, n, s, t)
            } else {
                (vec![], vec![], vec![], vec![])
            };
            let dismissed: Vec<String> = store.setting("discovery_dismissed_ids".to_string()).ok().flatten()
                .and_then(|str_val| serde_json::from_str(&str_val).ok())
                .unwrap_or_default();
            let listened: Vec<String> = store.setting("discovery_listened_ids".to_string()).ok().flatten()
                .and_then(|str_val| serde_json::from_str(&str_val).ok())
                .unwrap_or_default();
            (authors, narrators, series, titles, dismissed, listened)
        } else {
            (vec![], vec![], vec![], vec![], vec![], vec![])
        };

        // Use the last live catalog cached in SQLite. If the app has never
        // fetched one, the feed is empty (never a built-in seed catalog).
        let cached_catalog: Option<Vec<audiobool_core::discovery::CatalogBook>> =
            get_store().ok().and_then(|store| {
                store
                    .discovery_cache("discover.catalog".to_string())
                    .ok()
                    .flatten()
                    .and_then(|raw| serde_json::from_str(&raw).ok())
            });

        Ok(audiobool_core::discovery::generate_dynamic_discover_feed(
            &lib_authors,
            &lib_narrators,
            &lib_series,
            &lib_titles,
            current_id.as_deref(),
            &saved_ids,
            &dismissed_ids,
            &listened_ids,
            cached_catalog,
        ))
    })();

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_book_player_bridge_NativeBridge_getDiscoveryCache(
    mut env: JNIEnv,
    _class: JClass,
    category_key: JString,
) -> jstring {
    let result = get_string(&mut env, &category_key).and_then(|key| {
        get_store()
            .and_then(|store| {
                store
                    .discovery_cache(key)
                    .map_err(|e| e.to_string())
            })
    });

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_book_player_bridge_NativeBridge_setDiscoveryCache(
    mut env: JNIEnv,
    _class: JClass,
    category_key: JString,
    json_data: JString,
) -> jstring {
    let result = get_string(&mut env, &category_key).and_then(|key| {
        get_string(&mut env, &json_data).and_then(|data| {
            get_store()
                .and_then(|store| {
                    store
                        .set_discovery_cache(key, data)
                        .map_err(|e| e.to_string())
                })
                .map(|_| "ok".to_string())
        })
    });

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_book_player_bridge_NativeBridge_updateDiscoverCatalog(
    mut env: JNIEnv,
    _class: JClass,
    catalog_json: JString,
    current_book_id: JString,
    saved_ids_json: JString,
) -> jstring {
    let result = (|| -> Result<audiobool_core::discovery::DiscoverFeed, String> {
        let current_id = get_string(&mut env, &current_book_id)
            .ok()
            .filter(|s| !s.trim().is_empty());

        let saved_json = get_string(&mut env, &saved_ids_json).unwrap_or_else(|_| "[]".to_string());
        let saved_ids: Vec<String> = serde_json::from_str(&saved_json).unwrap_or_default();

        let raw_catalog = get_string(&mut env, &catalog_json)?;
        let catalog_books: Vec<audiobool_core::discovery::CatalogBook> = serde_json::from_str(&raw_catalog)
            .map_err(|e| format!("Failed to parse catalog books JSON: {e}"))?;

        let (lib_authors, lib_narrators, lib_series, lib_titles, dismissed_ids, listened_ids) = if let Ok(store) = get_store() {
            let (authors, narrators, series, titles) = if let Ok(books) = store.list_books() {
                let a: Vec<String> = books.iter().filter_map(|b| b.author.clone()).collect();
                let n: Vec<String> = books.iter().filter_map(|b| b.narrator.clone()).collect();
                let s: Vec<String> = books.iter().filter_map(|b| b.series.clone()).collect();
                let t: Vec<String> = books.iter().map(|b| b.title.clone()).collect();
                (a, n, s, t)
            } else {
                (vec![], vec![], vec![], vec![])
            };
            let dismissed: Vec<String> = store.setting("discovery_dismissed_ids".to_string()).ok().flatten()
                .and_then(|str_val| serde_json::from_str(&str_val).ok())
                .unwrap_or_default();
            let listened: Vec<String> = store.setting("discovery_listened_ids".to_string()).ok().flatten()
                .and_then(|str_val| serde_json::from_str(&str_val).ok())
                .unwrap_or_default();
            (authors, narrators, series, titles, dismissed, listened)
        } else {
            (vec![], vec![], vec![], vec![], vec![], vec![])
        };

        let feed = audiobool_core::discovery::generate_dynamic_discover_feed(
            &lib_authors,
            &lib_narrators,
            &lib_series,
            &lib_titles,
            current_id.as_deref(),
            &saved_ids,
            &dismissed_ids,
            &listened_ids,
            Some(catalog_books),
        );

        // Keep the last successful live catalog in SQLite so the next launch
        // (and offline mode) can rebuild the feed without any network call.
        if let Ok(store) = get_store() {
            let _ = store.set_discovery_cache("discover.catalog".to_string(), raw_catalog);
        }

        Ok(feed)
    })();

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_book_player_bridge_NativeBridge_scoreCandidateRelease(
    mut env: JNIEnv,
    _class: JClass,
    canonical_title: JString,
    canonical_author: JString,
    canonical_narrator: JString,
    canonical_series: JString,
    canonical_volume: jint,
    release_id: JString,
    source_name: JString,
    raw_title: JString,
    magnet_url: JString,
    direct_url: JString,
    seeders: jint,
) -> jstring {
    let result = (|| -> Result<audiobool_core::discovery::ResolvedRelease, String> {
        let title = get_string(&mut env, &canonical_title)?;
        let author = get_string(&mut env, &canonical_author)?;
        let narrator = get_string(&mut env, &canonical_narrator)
            .ok()
            .filter(|s| !s.trim().is_empty());
        let series = get_string(&mut env, &canonical_series)
            .ok()
            .filter(|s| !s.trim().is_empty());
        let volume = if canonical_volume > 0 {
            Some(canonical_volume as u32)
        } else {
            None
        };

        let rel_id = get_string(&mut env, &release_id).unwrap_or_else(|_| "rel-0".to_string());
        let src = get_string(&mut env, &source_name).unwrap_or_else(|_| "RaveBSD".to_string());
        let raw = get_string(&mut env, &raw_title)?;
        let magnet = get_string(&mut env, &magnet_url).ok().filter(|s| !s.trim().is_empty());
        let direct = get_string(&mut env, &direct_url).ok().filter(|s| !s.trim().is_empty());

        let seeders_opt = if seeders >= 0 { Some(seeders as u32) } else { None };

        Ok(audiobool_core::discovery::score_candidate_release(
            &title,
            &author,
            narrator.as_deref(),
            series.as_deref(),
            volume,
            &rel_id,
            &src,
            &raw,
            magnet,
            direct,
            seeders_opt,
            None,
        ))
    })();

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_book_player_bridge_NativeBridge_upsertBook(
    mut env: JNIEnv,
    _class: JClass,
    book_json: JString,
) -> jstring {
    let result = (|| -> Result<String, String> {
        let json_str = get_string(&mut env, &book_json)?;
        let summary: audiobool_core::BookSummary = serde_json::from_str(&json_str)
            .map_err(|e| format!("Failed to parse BookSummary: {e}"))?;
        let store = get_store()?;
        store.upsert_book(summary).map_err(|e| e.to_string())?;
        Ok("ok".to_string())
    })();

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_book_player_bridge_NativeBridge_removeFile(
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
pub extern "system" fn Java_com_book_player_bridge_NativeBridge_saveChapters(
    mut env: JNIEnv,
    _class: JClass,
    book_id: JString,
    chapters_json: JString,
) -> jstring {
    let result = (|| -> Result<String, String> {
        let id = get_string(&mut env, &book_id)?;
        let json_str = get_string(&mut env, &chapters_json)?;
        let chapters: Vec<audiobool_core::Chapter> = serde_json::from_str(&json_str)
            .map_err(|e| format!("Failed to parse chapters: {e}"))?;
        let store = get_store()?;
        store.save_chapters(id, chapters).map_err(|e| e.to_string())?;
        Ok("ok".to_string())
    })();

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_book_player_bridge_NativeBridge_saveBookDownload(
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
pub extern "system" fn Java_com_book_player_bridge_NativeBridge_removeBookDownload(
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
pub extern "system" fn Java_com_book_player_bridge_NativeBridge_getBookDownload(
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
        Ok(rec.map(|(local_dir, tracks_json, total_bytes, downloaded_at)| DownloadDto {
            local_dir,
            tracks_json,
            total_bytes,
            downloaded_at,
        }))
    })();

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_book_player_bridge_NativeBridge_listDownloadedBookIds(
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
pub extern "system" fn Java_com_book_player_bridge_NativeBridge_listBookDownloads(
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

