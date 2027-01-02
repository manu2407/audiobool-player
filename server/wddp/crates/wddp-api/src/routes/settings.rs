use crate::router::AppState;
use axum::extract::State;
use axum::http::StatusCode;
use axum::Json;
use wddp_protocol::{ApiError, ErrorCode};
use wddp_storage::settings::WddpSettings;

pub async fn get_settings(
    State(state): State<AppState>,
) -> Result<Json<WddpSettings>, (StatusCode, Json<ApiError>)> {
    let settings = state
        .settings
        .get_settings()
        .map_err(|e| (StatusCode::INTERNAL_SERVER_ERROR, Json(ApiError::new(ErrorCode::InternalError, e.to_string()))))?;
    Ok(Json(settings))
}

pub async fn patch_settings(
    State(state): State<AppState>,
    Json(new_settings): Json<WddpSettings>,
) -> Result<Json<WddpSettings>, (StatusCode, Json<ApiError>)> {
    state
        .settings
        .save_settings(&new_settings)
        .map_err(|e| (StatusCode::INTERNAL_SERVER_ERROR, Json(ApiError::new(ErrorCode::InternalError, e.to_string()))))?;
    Ok(Json(new_settings))
}
