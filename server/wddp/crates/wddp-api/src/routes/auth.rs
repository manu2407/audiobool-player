use crate::router::AppState;
use axum::extract::State;
use axum::http::header::SET_COOKIE;
use axum::http::StatusCode;
use axum::response::{IntoResponse, Response};
use axum::Json;
use serde::Deserialize;
use serde_json::json;
use wddp_protocol::{ApiError, ErrorCode};

#[derive(Debug, Deserialize)]
pub struct LoginPayload {
    pub username: String,
    pub password: String,
}

pub async fn post_login(
    State(state): State<AppState>,
    Json(payload): Json<LoginPayload>,
) -> Result<Response, (StatusCode, Json<ApiError>)> {
    let user = state
        .accounts
        .authenticate(&payload.username, &payload.password)
        .map_err(|_| {
            (
                StatusCode::UNAUTHORIZED,
                Json(ApiError::new(ErrorCode::Unauthorized, "Invalid username or password")),
            )
        })?;

    let cookie = state
        .sessions
        .create_session_cookie(&user.id, user.version, 30);
    let cookie_header = format!("wddp_session={}; Path=/; HttpOnly; SameSite=Strict; Max-Age=2592000", cookie);

    let body = Json(json!({
        "status": "ok",
        "user": {
            "id": user.id,
            "username": user.username,
            "role": user.role
        }
    }));

    let mut response = body.into_response();
    response.headers_mut().insert(
        SET_COOKIE,
        cookie_header.parse().unwrap(),
    );

    Ok(response)
}

pub async fn post_logout() -> Response {
    let clear_header = "wddp_session=; Path=/; HttpOnly; SameSite=Strict; Max-Age=0";
    let body = Json(json!({ "status": "logged_out" }));
    let mut response = body.into_response();
    response.headers_mut().insert(
        SET_COOKIE,
        clear_header.parse().unwrap(),
    );
    response
}

pub async fn get_session() -> Json<serde_json::Value> {
    Json(json!({
        "active": true
    }))
}
