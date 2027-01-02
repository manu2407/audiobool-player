use crate::router::AppState;
use axum::extract::{Path, State};
use axum::http::StatusCode;
use axum::Json;
use wddp_protocol::{ApiError, ErrorCode, LibraryItem, LibraryItemInput};

pub async fn list_library(
    State(state): State<AppState>,
) -> Result<Json<Vec<LibraryItem>>, (StatusCode, Json<ApiError>)> {
    let items = state
        .bookmarks
        .list()
        .map_err(|e| (StatusCode::INTERNAL_SERVER_ERROR, Json(ApiError::new(ErrorCode::InternalError, e.to_string()))))?;
    Ok(Json(items))
}

pub async fn add_library_item(
    State(state): State<AppState>,
    Json(input): Json<LibraryItemInput>,
) -> Result<(StatusCode, Json<LibraryItem>), (StatusCode, Json<ApiError>)> {
    let item = state
        .bookmarks
        .add(input)
        .map_err(|e| (StatusCode::INTERNAL_SERVER_ERROR, Json(ApiError::new(ErrorCode::InternalError, e.to_string()))))?;
    Ok((StatusCode::CREATED, Json(item)))
}

pub async fn delete_library_item(
    State(state): State<AppState>,
    Path(id): Path<String>,
) -> Result<StatusCode, (StatusCode, Json<ApiError>)> {
    let deleted = state
        .bookmarks
        .delete(&id)
        .map_err(|e| (StatusCode::INTERNAL_SERVER_ERROR, Json(ApiError::new(ErrorCode::InternalError, e.to_string()))))?;

    if deleted {
        Ok(StatusCode::NO_CONTENT)
    } else {
        Err((
            StatusCode::NOT_FOUND,
            Json(ApiError::new(ErrorCode::NotFound, "Bookmark not found")),
        ))
    }
}
