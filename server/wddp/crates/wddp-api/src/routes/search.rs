use crate::router::AppState;
use crate::sse::sse_response;
use axum::extract::{Path, Query, State};
use axum::http::StatusCode;
use axum::response::{IntoResponse, Redirect, Response};
use axum::Json;
use serde::Deserialize;
use tokio::sync::mpsc;
use wddp_protocol::{
    ApiError, ErrorCode, MagnetResponse, MediaType, SearchFilters, SearchOptions, SearchQuery,
    SearchRequest, SearchResponse, SearchResult,
};

#[derive(Debug, Deserialize, Default)]
pub struct SearchQueryParams {
    pub q: Option<String>,
    pub text: Option<String>,
    pub query: Option<String>,
    pub title: Option<String>,
    pub author: Option<String>,
    pub media_type: Option<String>,
    pub sources: Option<String>,
    pub formats: Option<String>,
    pub limit: Option<usize>,
}

pub async fn get_search(
    State(state): State<AppState>,
    headers: axum::http::HeaderMap,
    Query(params): Query<SearchQueryParams>,
) -> Response {
    let search_text = params
        .q
        .or(params.text)
        .or(params.query)
        .or(params.title)
        .unwrap_or_default();

    let accepts_html = headers
        .get(axum::http::header::ACCEPT)
        .and_then(|h| h.to_str().ok())
        .map(|s| s.contains("text/html"))
        .unwrap_or(false);

    if accepts_html && search_text.trim().is_empty() {
        return Redirect::to("/").into_response();
    }

    if search_text.trim().is_empty() {
        return (
            StatusCode::BAD_REQUEST,
            Json(ApiError::new(ErrorCode::BadRequest, "Missing search query parameter 'q'")),
        ).into_response();
    }

    let media_type = match params.media_type.as_deref() {
        Some("audiobook") => MediaType::Audiobook,
        _ => MediaType::Ebook,
    };

    let sources = params
        .sources
        .map(|s| {
            s.split(',')
                .map(|x| x.trim().to_string())
                .filter(|x| !x.is_empty())
                .collect()
        })
        .unwrap_or_default();

    let formats = params
        .formats
        .map(|f| {
            f.split(',')
                .map(|x| x.trim().to_string())
                .filter(|x| !x.is_empty())
                .collect()
        })
        .unwrap_or_default();

    let max_results = params.limit.unwrap_or(50).clamp(1, 100);

    let request = SearchRequest {
        protocol: wddp_protocol::PROTOCOL_VERSION.to_string(),
        query: SearchQuery {
            text: search_text,
            media_type,
            title: None,
            author: params.author,
            isbn: None,
            language: Vec::new(),
        },
        filters: SearchFilters {
            sources,
            formats,
            ..Default::default()
        },
        options: SearchOptions {
            max_results,
            live: false,
            resolve_magnets: false,
            timeout_ms: 12000,
        },
    };

    match post_search(State(state), Json(request)).await {
        Ok(resp) => resp.into_response(),
        Err((code, err)) => (code, err).into_response(),
    }
}

pub async fn post_search(
    State(state): State<AppState>,
    Json(request): Json<SearchRequest>,
) -> Result<Json<SearchResponse>, (StatusCode, Json<ApiError>)> {
    let cache_key = format!(
        "{}:{}:{:?}",
        request.query.text,
        request.filters.formats.join(","),
        request.filters.sources.join(",")
    );

    // 1. Check search cache
    if let Some(cached) = state.cache.get(&cache_key).await {
        return Ok(Json(SearchResponse {
            search_id: format!("wddp_cached_{}", uuid::Uuid::new_v4().simple()),
            completed: true,
            total: cached.len(),
            results: cached,
        }));
    }

    // 2. Dispatch via orchestrator
    let response = state
        .orchestrator
        .execute_search(request, None)
        .await;

    // 3. Cache results
    state
        .cache
        .put(&cache_key, response.results.clone())
        .await;

    // 4. Store in active results lookup
    {
        let mut active = state.active_results.write().await;
        for r in &response.results {
            active.insert(r.id.clone(), r.clone());
        }
    }

    Ok(Json(response))
}

pub async fn get_search_events(
    State(_state): State<AppState>,
    Path(_id): Path<String>,
) -> impl IntoResponse {
    let (_tx, rx) = mpsc::channel(100);
    // Return SSE stream
    sse_response(rx)
}

pub async fn get_result_by_id(
    State(state): State<AppState>,
    Path(id): Path<String>,
) -> Result<Json<SearchResult>, (StatusCode, Json<ApiError>)> {
    let active = state.active_results.read().await;
    if let Some(res) = active.get(&id) {
        Ok(Json(res.clone()))
    } else {
        Err((
            StatusCode::NOT_FOUND,
            Json(ApiError::new(ErrorCode::NotFound, "Result ID not found")),
        ))
    }
}

pub async fn get_result_magnet(
    State(state): State<AppState>,
    Path(id): Path<String>,
) -> Result<Json<MagnetResponse>, (StatusCode, Json<ApiError>)> {
    let item_opt = {
        let active = state.active_results.read().await;
        active.get(&id).cloned()
    };

    let item = match item_opt {
        Some(item) => item,
        None => {
            return Err((
                StatusCode::NOT_FOUND,
                Json(ApiError::new(ErrorCode::NotFound, "Result ID not found")),
            ));
        }
    };

    if let Some(ref mag) = item.links.magnet_uri {
        return Ok(Json(MagnetResponse {
            result_id: id,
            magnet_uri: mag.clone(),
            info_hash: None,
            trackers: Vec::new(),
        }));
    }

    if let Some(provider) = state.registry.get_by_id(&item.provider.id) {
        match provider.resolve_magnet(&item).await {
            Ok(Some(mag_resp)) => {
                let mut active = state.active_results.write().await;
                if let Some(res) = active.get_mut(&id) {
                    res.links.magnet_uri = Some(mag_resp.magnet_uri.clone());
                    res.availability.magnet = true;
                }
                return Ok(Json(mag_resp));
            }
            Ok(None) => {}
            Err(e) => {
                tracing::warn!(id = %id, error = %e, "Failed to resolve magnet on demand");
                return Err((
                    StatusCode::BAD_GATEWAY,
                    Json(ApiError::new(
                        ErrorCode::InternalError,
                        format!("Failed to resolve magnet: {e}"),
                    )),
                ));
            }
        }
    }

    Err((
        StatusCode::NOT_FOUND,
        Json(ApiError::new(ErrorCode::NotFound, "Magnet not available for this item")),
    ))
}
