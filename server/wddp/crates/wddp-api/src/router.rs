use crate::routes::{
    auth::{get_session, post_login, post_logout},
    backup::{get_backup, post_restore},
    capabilities::get_capabilities,
    covers::get_cover,
    keys::{create_api_key, list_api_keys, revoke_api_key},
    library::{add_library_item, delete_library_item, list_library},
    linkouts::get_linkouts,
    providers::get_providers,
    search::{get_result_by_id, get_result_magnet, get_search, get_search_events, post_search},
    settings::{get_settings, patch_settings},
    status::get_status,
};
use crate::ui::serve_ui;
use axum::{
    response::{IntoResponse, Redirect},
    routing::{delete, get, post},
    Router,
};
use std::collections::HashMap;
use std::sync::Arc;
use std::time::Instant;
use tokio::sync::RwLock;
use tower_http::cors::{Any, CorsLayer};
use tower_http::trace::TraceLayer;
use wddp_auth::{AccountManager, ApiKeyManager, SessionManager};
use wddp_core::orchestrator::SearchOrchestrator;
use wddp_network::{SafeHttpClient, SearchCache};
use wddp_protocol::SearchResult;
use wddp_providers::ProviderRegistry;
use wddp_storage::{BookmarkStore, SettingsStore};

#[derive(Clone)]
pub struct AppState {
    pub orchestrator: Arc<SearchOrchestrator>,
    pub registry: Arc<ProviderRegistry>,
    pub cache: SearchCache,
    pub bookmarks: BookmarkStore,
    pub settings: SettingsStore,
    pub accounts: AccountManager,
    pub sessions: SessionManager,
    pub api_keys: ApiKeyManager,
    pub client: SafeHttpClient,
    pub start_time: Instant,
    pub active_results: Arc<RwLock<HashMap<String, SearchResult>>>,
}

async fn redirect_home() -> impl IntoResponse {
    Redirect::to("/")
}

async fn fallback_handler(headers: axum::http::HeaderMap) -> impl IntoResponse {
    let accepts_html = headers
        .get(axum::http::header::ACCEPT)
        .and_then(|h| h.to_str().ok())
        .map(|s| s.contains("text/html"))
        .unwrap_or(false);

    if accepts_html {
        Redirect::to("/").into_response()
    } else {
        (
            axum::http::StatusCode::NOT_FOUND,
            axum::Json(serde_json::json!({
                "code": "not_found",
                "message": "Endpoint not found"
            })),
        )
            .into_response()
    }
}

pub fn create_router(state: AppState) -> Router {
    let cors = CorsLayer::new()
        .allow_origin(Any)
        .allow_methods(Any)
        .allow_headers([
            axum::http::header::CONTENT_TYPE,
            axum::http::header::HeaderName::from_static("x-api-key"),
        ]);

    Router::new()
        .route("/", get(serve_ui))
        .route("/ui", get(serve_ui))
        .route("/dashboard", get(serve_ui))
        .route("/search", get(get_search).post(post_search))
        .route("/v1/capabilities", get(get_capabilities))
        .route("/v1/providers", get(get_providers))
        .route("/v1/search", get(get_search).post(post_search))
        .route("/v1/search/{id}/events", get(get_search_events))
        .route("/v1/results/{id}", get(get_result_by_id))
        .route("/v1/results/{id}/magnet", get(get_result_magnet))
        .route("/v1/covers/{id}", get(get_cover))
        .route("/v1/linkouts", get(get_linkouts))
        .route("/v1/library", get(list_library).post(add_library_item))
        .route("/v1/library/{id}", delete(delete_library_item))
        .route("/v1/status", get(get_status))
        .route("/v1/settings", get(get_settings).patch(patch_settings))
        .route("/v1/backup", get(get_backup))
        .route("/v1/restore", get(redirect_home).post(post_restore))
        .route("/v1/auth/login", get(redirect_home).post(post_login))
        .route("/v1/auth/logout", get(redirect_home).post(post_logout))
        .route("/v1/auth/session", get(get_session))
        .route("/v1/auth/keys", get(list_api_keys).post(create_api_key))
        .route("/v1/auth/keys/{id}", delete(revoke_api_key))
        .fallback(fallback_handler)
        .layer(cors)
        .layer(TraceLayer::new_for_http())
        .with_state(state)
}
