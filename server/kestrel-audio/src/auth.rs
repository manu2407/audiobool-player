use axum::{
    extract::{Request, State},
    http::{header, StatusCode},
    middleware::Next,
    response::Response,
};

use crate::AppState;

pub async fn bearer_guard(
    State(state): State<AppState>,
    req: Request,
    next: Next,
) -> Result<Response, StatusCode> {
    let Some(expected) = state.config.api_token.as_deref() else {
        // Deny by default unless operator explicitly opted into unauthenticated mode.
        if state.config.allow_unauthenticated {
            return Ok(next.run(req).await);
        }
        return Err(StatusCode::UNAUTHORIZED);
    };

    if let Some(auth_header) = req.headers().get(header::AUTHORIZATION).and_then(|h| h.to_str().ok()) {
        if let Some(token) = auth_header.strip_prefix("Bearer ") {
            if constant_time_eq(token.as_bytes(), expected.as_bytes()) {
                return Ok(next.run(req).await);
            }
        }
    }

    // Allow ?token= for native <audio> elements that cannot send custom headers
    if let Some(query) = req.uri().query() {
        for pair in query.split('&') {
            if let Some(val) = pair.strip_prefix("token=") {
                if constant_time_eq(val.as_bytes(), expected.as_bytes()) {
                    return Ok(next.run(req).await);
                }
            }
        }
    }

    Err(StatusCode::UNAUTHORIZED)
}

fn constant_time_eq(a: &[u8], b: &[u8]) -> bool {
    if a.len() != b.len() {
        return false;
    }
    a.iter().zip(b.iter()).fold(0u8, |acc, (x, y)| acc | (x ^ y)) == 0
}
