use jni::objects::{JClass, JString};
use jni::sys::jstring;
use jni::JNIEnv;
use serde::Serialize;
use std::panic;
use audiobool_core::{LibraryStore, PlaybackState, PlaybackResume, BookSummary, Chapter, Bookmark, LibraryFolder, ScanSummary};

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

// Helper to convert Result to JSON string for JNI
fn to_json_jstring<T: Serialize>(env: &mut JNIEnv, result: Result<T, String>) -> jstring {
    let response = match result {
        Ok(data) => JsonResponse::success(data),
        Err(err) => JsonResponse::error(err),
    };
    let json = serde_json::to_string(&response).unwrap_or_else(|_| "{\"ok\":false,\"error\":\"Serialization error\"}".to_string());
    env.new_string(json).unwrap().into_raw()
}

#[no_mangle]
pub extern "system" fn Java_com_audiobool_player_bridge_NativeBridge_openLibraryStore(
    mut env: JNIEnv,
    _class: JClass,
    path: JString,
) -> jstring {
    let path: String = env.get_string(&path).unwrap().into();
    let result = audiobool_core::open_library_store(path)
        .map(|_| "ok".to_string()) // We'll need a way to manage store handle if not static
        .map_err(|e| e.to_string());

    to_json_jstring(&mut env, result)
}

// TODO: Add more JNI exports mirroring crates/core/src/api.rs
