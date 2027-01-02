use crate::router::AppState;
use axum::extract::{Path, State};
use axum::http::StatusCode;
use axum::Json;
use serde_json::json;
use wddp_protocol::{ApiError, ApiKeyRecord, CreateApiKeyRequest, CreateApiKeyResponse, ErrorCode};

pub async fn list_api_keys(
    State(state): State<AppState>,
) -> Result<Json<Vec<ApiKeyRecord>>, (StatusCode, Json<ApiError>)> {
    let keys = state
        .api_keys
        .list_keys()
        .map_err(|e| (StatusCode::INTERNAL_SERVER_ERROR, Json(ApiError::new(ErrorCode::InternalError, e.to_string()))))?;
    Ok(Json(keys))
}

pub async fn create_api_key(
    State(state): State<AppState>,
    Json(payload): Json<CreateApiKeyRequest>,
) -> Result<(StatusCode, Json<CreateApiKeyResponse>), (StatusCode, Json<ApiError>)> {
    let (id, key) = state
        .api_keys
        .create_key_record(&payload.user_id, &payload.label)
        .map_err(|e| (StatusCode::INTERNAL_SERVER_ERROR, Json(ApiError::new(ErrorCode::InternalError, e.to_string()))))?;

    Ok((
        StatusCode::CREATED,
        Json(CreateApiKeyResponse {
            id,
            key,
            label: payload.label,
        }),
    ))
}

pub async fn revoke_api_key(
    State(state): State<AppState>,
    Path(id): Path<String>,
) -> Result<Json<serde_json::Value>, (StatusCode, Json<ApiError>)> {
    let deleted = state
        .api_keys
        .revoke_key(&id)
        .map_err(|e| (StatusCode::INTERNAL_SERVER_ERROR, Json(ApiError::new(ErrorCode::InternalError, e.to_string()))))?;

    if deleted {
        Ok(Json(json!({ "status": "revoked", "id": id })))
    } else {
        Err((
            StatusCode::NOT_FOUND,
            Json(ApiError::new(ErrorCode::NotFound, "API key not found")),
        ))
    }
}
