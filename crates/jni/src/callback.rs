use crate::store::{get_store, VM};
use crate::{get_string, to_json_jstring};
use jni::objects::{GlobalRef, JClass, JObject, JString};
use jni::sys::jstring;
use jni::JNIEnv;
use std::sync::Mutex;

static CALLBACK: Mutex<Option<GlobalRef>> = Mutex::new(None);

/// Poisoned mutexes still contain valid data for this use case; recover
/// instead of panicking on the JNI thread.
fn callback_lock() -> std::sync::MutexGuard<'static, Option<GlobalRef>> {
    CALLBACK
        .lock()
        .unwrap_or_else(|poisoned| poisoned.into_inner())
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
