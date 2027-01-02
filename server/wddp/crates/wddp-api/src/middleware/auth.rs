use axum::http::header::HeaderMap;
use wddp_auth::{AccessMode, ApiKeyManager, Role, SessionManager};

#[derive(Debug, Clone)]
pub struct AuthContext {
    pub role: Role,
    pub user_id: Option<String>,
}

pub fn extract_auth(
    headers: &HeaderMap,
    session_mgr: &SessionManager,
    key_mgr: &ApiKeyManager,
    mode: AccessMode,
    has_admin: bool,
) -> AuthContext {
    // 1. Check X-API-Key header
    if let Some(api_key) = headers.get("X-API-Key").and_then(|v| v.to_str().ok()) {
        if let Some(user_id) = key_mgr.validate_key(api_key) {
            return AuthContext {
                role: Role::User,
                user_id: Some(user_id),
            };
        }
    }

    // 2. Check wddp_session cookie
    if let Some(cookie_hdr) = headers.get(axum::http::header::COOKIE).and_then(|v| v.to_str().ok()) {
        for cookie in cookie_hdr.split(';') {
            let trimmed = cookie.trim();
            if let Some(val) = trimmed.strip_prefix("wddp_session=") {
                if let Some((user_id, _ver)) = session_mgr.verify_session_cookie(val) {
                    return AuthContext {
                        role: Role::Admin, // Or look up user role
                        user_id: Some(user_id),
                    };
                }
            }
        }
    }

    // 3. Fallback based on AccessMode
    match mode {
        AccessMode::Private => {
            if !has_admin {
                AuthContext {
                    role: Role::Admin,
                    user_id: None,
                }
            } else {
                AuthContext {
                    role: Role::None,
                    user_id: None,
                }
            }
        }
        AccessMode::Public => AuthContext {
            role: Role::Visitor,
            user_id: None,
        },
        AccessMode::Family => AuthContext {
            role: Role::None,
            user_id: None,
        },
    }
}
