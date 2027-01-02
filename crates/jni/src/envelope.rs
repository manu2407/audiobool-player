use jni::sys::jstring;
use jni::JNIEnv;
use serde::Serialize;

/// A JSON envelope for every JNI response: `{"ok": bool, "data"?: T, "error"?: String}`.
#[derive(Serialize)]
pub(crate) struct JsonResponse<T> {
    ok: bool,
    #[serde(skip_serializing_if = "Option::is_none")]
    data: Option<T>,
    #[serde(skip_serializing_if = "Option::is_none")]
    error: Option<String>,
}

impl<T> JsonResponse<T> {
    pub(crate) fn success(data: T) -> Self {
        Self {
            ok: true,
            data: Some(data),
            error: None,
        }
    }

    pub(crate) fn error(msg: String) -> Self {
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
pub(crate) const SERIALIZE_ERROR_JSON: &str = r#"{"ok":false,"error":"serialization failed"}"#;
pub(crate) const ALLOC_ERROR_JSON: &str =
    r#"{"ok":false,"error":"failed to allocate response string"}"#;

// Helper to convert Result to JSON string for JNI.
// NEVER returns a null jstring on the normal error paths: a serde failure
// falls back to the static error envelope above, and a `new_string` failure
// for the payload retries with the short static envelope. Only if even that
// tiny allocation fails (OOM so severe the JVM cannot allocate a few dozen
// bytes) do we return null — documented here as the unreachable OOM last
// resort; the Kotlin side treats null as an error rather than aborting.
pub(crate) fn to_json_jstring<T: Serialize>(
    env: &mut JNIEnv,
    result: Result<T, String>,
) -> jstring {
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
