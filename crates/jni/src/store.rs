use crate::{get_string, to_json_jstring};
use jni::objects::{JClass, JString};
use jni::sys::{jint, jstring, JNI_VERSION_1_6};
use jni::{JNIEnv, JavaVM};
use shrovia_core::LibraryStore;
use std::sync::OnceLock;

static STORE: OnceLock<LibraryStore> = OnceLock::new();
pub(crate) static VM: OnceLock<JavaVM> = OnceLock::new();

#[no_mangle]
pub extern "system" fn JNI_OnLoad(vm: JavaVM, _reserved: *mut std::ffi::c_void) -> jint {
    let _ = VM.set(vm);
    JNI_VERSION_1_6
}

pub(crate) fn get_store() -> Result<&'static LibraryStore, String> {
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
