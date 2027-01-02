use crate::router::AppState;
use axum::extract::{Path, State};
use axum::http::header::CONTENT_TYPE;
use axum::http::StatusCode;
use axum::response::{IntoResponse, Response};
use axum::Json;
use wddp_protocol::{ApiError, ErrorCode};

pub async fn get_cover(
    State(state): State<AppState>,
    Path(id): Path<String>,
) -> Result<Response, (StatusCode, Json<ApiError>)> {
    let cover_url = {
        let active = state.active_results.read().await;
        active
            .get(&id)
            .and_then(|r| r.links.cover_url.clone())
    };

    let target_url = match cover_url {
        Some(url) if url.starts_with("http") => url,
        _ => {
            return Err((
                StatusCode::NOT_FOUND,
                Json(ApiError::new(ErrorCode::NotFound, "Cover image not available")),
            ))
        }
    };

    let resp = state.client.get_public(&target_url).await.map_err(|e| {
        (
            StatusCode::BAD_GATEWAY,
            Json(ApiError::new(ErrorCode::InternalError, format!("Failed to fetch cover: {}", e))),
        )
    })?;

    let content_type = resp
        .headers()
        .get(CONTENT_TYPE)
        .and_then(|v| v.to_str().ok())
        .unwrap_or("image/jpeg")
        .to_string();

    let bytes = resp.bytes().await.map_err(|e| {
        (
            StatusCode::BAD_GATEWAY,
            Json(ApiError::new(ErrorCode::InternalError, e.to_string())),
        )
    })?;

    let mut response = bytes.into_response();
    response
        .headers_mut()
        .insert(CONTENT_TYPE, content_type.parse().unwrap());

    Ok(response)
}
