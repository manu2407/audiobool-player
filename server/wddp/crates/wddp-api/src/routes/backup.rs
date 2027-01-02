use crate::router::AppState;
use axum::extract::State;
use axum::http::StatusCode;
use axum::Json;
use chrono::Utc;
use serde::{Deserialize, Serialize};
use wddp_protocol::{ApiError, ErrorCode, LibraryItem};
use wddp_storage::settings::WddpSettings;

#[derive(Debug, Serialize, Deserialize)]
pub struct BackupPayload {
    pub version: u32,
    pub exported_at: String,
    pub settings: WddpSettings,
    pub library: Vec<LibraryItem>,
}

pub async fn get_backup(
    State(state): State<AppState>,
) -> Result<Json<BackupPayload>, (StatusCode, Json<ApiError>)> {
    let settings = state.settings.get_settings().map_err(|e| {
        (
            StatusCode::INTERNAL_SERVER_ERROR,
            Json(ApiError::new(ErrorCode::InternalError, e.to_string())),
        )
    })?;

    let library = state.bookmarks.list().map_err(|e| {
        (
            StatusCode::INTERNAL_SERVER_ERROR,
            Json(ApiError::new(ErrorCode::InternalError, e.to_string())),
        )
    })?;

    Ok(Json(BackupPayload {
        version: 1,
        exported_at: Utc::now().to_rfc3339(),
        settings,
        library,
    }))
}

pub async fn post_restore(
    State(state): State<AppState>,
    Json(payload): Json<BackupPayload>,
) -> Result<Json<serde_json::Value>, (StatusCode, Json<ApiError>)> {
    if payload.version != 1 {
        return Err((
            StatusCode::BAD_REQUEST,
            Json(ApiError::new(ErrorCode::BadRequest, "Unsupported backup version")),
        ));
    }

    state.settings.save_settings(&payload.settings).map_err(|e| {
        (
            StatusCode::INTERNAL_SERVER_ERROR,
            Json(ApiError::new(ErrorCode::InternalError, e.to_string())),
        )
    })?;

    for item in payload.library {
        let input = wddp_protocol::LibraryItemInput {
            metadata: item.metadata,
            reading_status: item.reading_status,
            user_notes: item.user_notes,
            rating: item.rating,
        };
        let _ = state.bookmarks.add(input);
    }

    Ok(Json(serde_json::json!({
        "status": "ok",
        "message": "Settings and library restored successfully"
    })))
}
