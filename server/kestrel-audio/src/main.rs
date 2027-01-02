mod auth;
mod chapters;
mod config;
mod db;
mod discovery;
mod downloads;
mod import;
mod libex;
mod scanner;
mod stream;
mod stream_index;

use std::{net::SocketAddr, path::Path as StdPath, sync::Arc};
use axum::{
    extract::{DefaultBodyLimit, Multipart, Path, Query, State},
    http::{header, HeaderMap, StatusCode},
    middleware,
    response::IntoResponse,
    routing::{get, patch, post},
    Json, Router,
};
use serde::Deserialize;
use tokio::io::AsyncWriteExt;
use tower_http::{
    cors::{Any, CorsLayer},
    services::{ServeDir, ServeFile},
};
use tracing::info;

use crate::{
    auth::bearer_guard,
    config::Config,
    db::{BookUpdate, Database, WishlistInput, WishlistPatch},
    discovery::Discovery,
    downloads::{AcquireInput, DownloadManager},
    libex::{LibexClient, SearchParams, LIBEX_BASE},
    scanner::scan_library,
    stream::{stream_book_audio, stream_book_index},
};

#[derive(Clone)]
pub struct AppState {
    pub config: Arc<Config>,
    pub db: Arc<Database>,
    pub libex: Arc<LibexClient>,
    pub discovery: Arc<Discovery>,
    pub downloads: Arc<DownloadManager>,
    pub scan_lock: Arc<tokio::sync::Mutex<()>>,
}

fn main() -> Result<(), Box<dyn std::error::Error>> {
    tracing_subscriber::fmt()
        .with_env_filter(std::env::var("RUST_LOG").unwrap_or_else(|_| "kestrel_audio=info".into()))
        .init();

    let config = Config::from_env();

    let is_loopback = matches!(
        config.bind_host.trim().to_ascii_lowercase().as_str(),
        "127.0.0.1" | "::1" | "localhost"
    );
    if !is_loopback && config.api_token.is_none() && !config.allow_unauthenticated {
        return Err(format!(
            "Refusing to bind {} without authentication: set KESTREL_API_TOKEN to a strong secret, \
             bind KESTREL_BIND=127.0.0.1, or explicitly set KESTREL_ALLOW_UNAUTHENTICATED=true \
             for an isolated trusted network.",
            config.bind_host
        )
        .into());
    }

    // Scale Tokio thread pool cleanly from 1 worker (Pi / low-end PC) to 4+ (high-end desktop)
    let runtime = tokio::runtime::Builder::new_multi_thread()
        .worker_threads(config.workers)
        .max_blocking_threads(config.blocking_threads)
        .thread_stack_size(1024 * 1024)
        .enable_all()
        .build()?;

    runtime.block_on(async_main(Arc::new(config)))
}

async fn async_main(config: Arc<Config>) -> Result<(), Box<dyn std::error::Error>> {
    std::fs::create_dir_all(&config.library_dir)?;
    std::fs::create_dir_all(&config.data_dir)?;
    std::fs::create_dir_all(config.data_dir.join("covers"))?;
    std::fs::create_dir_all(&config.incoming_dir)?;
    std::fs::create_dir_all(&config.torrent_state_dir)?;

    let db_path = config.data_dir.join("kestrel.db");
    let db = Arc::new(Database::open(
        &db_path,
        config.sqlite_cache_kb,
        config.sqlite_mmap_mb,
    )?);
    let scan = scan_library(&config.library_dir, &config.data_dir.join("covers"), &db)?;
    info!(
        books = scan.count,
        workers = config.workers,
        chunk_kb = config.stream_chunk_kb,
        web_dir = %config.web_dir.display(),
        "Initial library scan complete"
    );

    let libex = Arc::new(LibexClient::new(config.libex_cache_max));
    let discovery = Arc::new(Discovery::new());
    let downloads = Arc::new(DownloadManager::new(
        db.clone(),
        config.clone(),
        discovery.clone(),
        libex.clone(),
    ));
    downloads.start_background_tasks();

    let state = AppState {
        config: config.clone(),
        db,
        libex,
        discovery,
        downloads,
        scan_lock: Arc::new(tokio::sync::Mutex::new(())),
    };

    // Streaming multipart upload route (writes chunks straight to disk, never buffers file in RAM)
    let upload_route = Router::new()
        .route("/api/v1/books/upload", post(upload_book))
        .layer(DefaultBodyLimit::max(1024 * 1024 * 1024));

    // Pure streaming-first API: zero server-side playback state, history, or user sessions.
    let protected = Router::new()
        .route("/api/v1/books", get(list_books))
        .route("/api/v1/probe", get(probe_throughput))
        .route("/api/v1/books/rescan", post(rescan_books))
        .route("/api/v1/books/:id", get(get_book).patch(patch_book).delete(delete_book))
        .route("/api/v1/books/:id/chapters", get(get_chapters))
        .route("/api/v1/books/:id/tracks", get(get_book_tracks))
        .route("/api/v1/books/:id/cover", get(get_cover))
        .route("/api/v1/books/:id/stream", get(stream_book_audio).head(stream_book_audio))
        .route("/api/v1/books/:id/stream-index", get(stream_book_index))
        .route("/api/v1/books/:id/match-libex", post(match_book_libex))
        .route("/api/v1/series/:name/check", post(check_series_handler))
        .route("/api/v1/discover/search", get(discover_search))
        .route("/api/v1/discover/new-releases", get(discover_new_releases))
        .route("/api/v1/discover/book/:asin", get(discover_book))
        .route("/api/v1/discover/series/:asin", get(discover_series))
        .route("/api/v1/sources/search", get(sources_search))
        .route("/api/v1/sources/resolve", post(sources_resolve))
        .route("/api/v1/acquire", post(acquire))
        .route("/api/v1/downloads", get(list_downloads))
        .route("/api/v1/downloads/:id", get(get_download).delete(delete_download))
        .route("/api/v1/downloads/:id/pause", post(pause_download))
        .route("/api/v1/downloads/:id/resume", post(resume_download))
        .route("/api/v1/downloads/:id/retry", post(retry_download))
        .route("/api/v1/wishlist", get(list_wishlist).post(add_wishlist))
        .route(
            "/api/v1/wishlist/:asin",
            patch(update_wishlist).delete(remove_wishlist),
        )
        .merge(upload_route)
        .layer(middleware::from_fn_with_state(state.clone(), bearer_guard));

    // Serve the bundled Web UI from KESTREL_WEB_DIR (default ./web) with SPA fallback
    let index_file = config.web_dir.join("index.html");
    let web_ui = ServeDir::new(&config.web_dir)
        .append_index_html_on_directories(true)
        .fallback(ServeFile::new(index_file));

    // 1-to-1 Public LibexDB Discovery and Health endpoints matching codex-audio/server.ts
    let libex_public = Router::new()
        .route("/api/health", get(libex_health))
        .route("/api/libex/stats", get(libex_stats))
        .route("/api/libex/search", get(libex_search))
        .route("/api/libex/new-releases", get(libex_new_releases))
        .route("/api/libex/book/:asin", get(libex_book))
        .route("/api/libex/book/:asin/chapters", get(libex_book_chapters))
        .route("/api/libex/author/:asin/books", get(libex_author_books))
        .route("/api/libex/series/:asin/books", get(libex_series_books))
        .route("/api/libex/narrator/books", get(libex_narrator_books));

    let app = Router::new()
        .route("/api/v1/health", get(health))
        .route("/api/v1/ping", get(ping))
        .merge(libex_public)
        .merge(protected)
        .fallback_service(web_ui)
        .layer(middleware::from_fn(cache_control_layer))
        .layer(CorsLayer::new().allow_origin(Any).allow_headers(Any).allow_methods(Any))
        .with_state(state);

    let addr: SocketAddr = format!("{}:{}", config.bind_host, config.port).parse()?;
    info!(%addr, max_ram_mb = config.max_ram_mb, "Kestrel listening (API + bundled Web UI)");

    let listener = tokio::net::TcpListener::bind(addr).await?;
    axum::serve(listener, app)
        .with_graceful_shutdown(shutdown_signal())
        .await?;

    Ok(())
}

async fn shutdown_signal() {
    let ctrl_c = async {
        let _ = tokio::signal::ctrl_c().await;
    };
    #[cfg(unix)]
    let terminate = async {
        if let Ok(mut sig) =
            tokio::signal::unix::signal(tokio::signal::unix::SignalKind::terminate())
        {
            let _ = sig.recv().await;
        } else {
            std::future::pending::<()>().await;
        }
    };
    #[cfg(not(unix))]
    let terminate = std::future::pending::<()>();

    tokio::select! {
        _ = ctrl_c => {}
        _ = terminate => {}
    }
    info!("Shutdown signal received, flushing SQLite WAL...");
}

async fn run_library_scan_async(s: &AppState) -> Result<crate::scanner::ScanOutcome, String> {
    let _guard = s.scan_lock.lock().await;
    let library_dir = s.config.library_dir.clone();
    let covers_dir = s.config.data_dir.join("covers");
    let db = s.db.clone();
    tokio::task::spawn_blocking(move || {
        scan_library(&library_dir, &covers_dir, &db).map_err(|e| e.to_string())
    })
    .await
    .map_err(|e| e.to_string())?
}

async fn cache_control_layer(
    req: axum::extract::Request,
    next: axum::middleware::Next,
) -> axum::response::Response {
    let path = req.uri().path().to_string();
    let mut res = next.run(req).await;
    let headers = res.headers_mut();
    if path.starts_with("/assets/") {
        headers.insert(
            header::CACHE_CONTROL,
            header::HeaderValue::from_static("public, max-age=31536000, immutable"),
        );
    } else if !path.starts_with("/api/") {
        headers.insert(
            header::CACHE_CONTROL,
            header::HeaderValue::from_static("no-cache, no-store, must-revalidate"),
        );
        headers.insert(
            header::PRAGMA,
            header::HeaderValue::from_static("no-cache"),
        );
        headers.insert(
            header::EXPIRES,
            header::HeaderValue::from_static("0"),
        );
    }
    res
}

async fn health(State(state): State<AppState>) -> impl IntoResponse {
    let (books, wishlist) = state.db.counts().unwrap_or((0, 0));
    let downloads = state.db.active_download_count().unwrap_or(0);
    Json(serde_json::json!({
        "status": "ok",
        "engine": "kestrel-rust-axum",
        "mode": "streaming-first-stateless",
        "discovery": "wddp-direct",
        "downloadEngine": "librqbit+segmented-http",
        "serverId": state.db.server_id(),
        "libraryVersion": state.db.library_version(),
        "rssMb": read_proc_rss_mb(),
        "maxRamMb": state.config.max_ram_mb,
        "workers": state.config.workers,
        "streamChunkKb": state.config.stream_chunk_kb,
        "webDir": state.config.web_dir,
        "supportedFormats": ["m4b", "m4a", "mp3", "opus"],
        "bookCount": books,
        "wishlistCount": wishlist,
        "activeDownloads": downloads,
        "authEnabled": state.config.api_token.is_some(),
    }))
}

async fn ping(State(state): State<AppState>) -> impl IntoResponse {
    let ts_ms = std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map(|d| d.as_millis() as i64)
        .unwrap_or(0);
    Json(serde_json::json!({
        "status": "ok",
        "serverId": state.db.server_id(),
        "libraryVersion": state.db.library_version(),
        "tsMs": ts_ms,
    }))
}

#[derive(Deserialize)]
struct ProbeQuery {
    bytes: Option<usize>,
}

static PROBE_SLICE: [u8; 65_536] = [0xA5u8; 65_536];

async fn probe_throughput(Query(q): Query<ProbeQuery>) -> impl IntoResponse {
    let total = q.bytes.unwrap_or(1_048_576).clamp(1_024, 4 * 1024 * 1024);
    let mut remaining = total;
    let stream = futures::stream::poll_fn(move |_| -> std::task::Poll<Option<Result<axum::body::Bytes, std::convert::Infallible>>> {
        if remaining == 0 {
            return std::task::Poll::Ready(None);
        }
        let n = remaining.min(PROBE_SLICE.len());
        remaining -= n;
        std::task::Poll::Ready(Some(Ok(axum::body::Bytes::from_static(&PROBE_SLICE[..n]))))
    });
    let mut headers = HeaderMap::new();
    headers.insert(header::CONTENT_TYPE, "application/octet-stream".parse().unwrap());
    headers.insert(header::CONTENT_LENGTH, total.to_string().parse().unwrap());
    headers.insert(header::CACHE_CONTROL, "no-store".parse().unwrap());
    (StatusCode::OK, headers, axum::body::Body::from_stream(stream))
}

fn read_proc_rss_mb() -> f64 {
    std::fs::read_to_string("/proc/self/statm")
        .ok()
        .and_then(|s| s.split_whitespace().nth(1)?.parse::<u64>().ok())
        .map(|pages| ((pages * 4096) as f64 / (1024.0 * 1024.0) * 10.0).round() / 10.0)
        .unwrap_or(14.0)
}

#[derive(Deserialize)]
struct BookListQuery {
    q: Option<String>,
    format: Option<String>,
    sort: Option<String>,
}

async fn list_books(
    State(s): State<AppState>,
    Query(q): Query<BookListQuery>,
    req_headers: HeaderMap,
) -> impl IntoResponse {
    let version = s.db.library_version();
    let etag = format!("\"v{version}\"");
    let has_filters = q.q.is_some() || q.format.is_some() || q.sort.is_some();

    if !has_filters {
        if let Some(inm) = req_headers.get(header::IF_NONE_MATCH).and_then(|v| v.to_str().ok()) {
            if inm.split(',').any(|t| t.trim() == etag || t.trim() == "*") {
                let mut h = HeaderMap::new();
                h.insert(header::ETAG, etag.parse().unwrap());
                h.insert(header::CACHE_CONTROL, "private, no-cache".parse().unwrap());
                return (StatusCode::NOT_MODIFIED, h).into_response();
            }
        }
    }

    match s.db.list_books(q.q.as_deref(), q.format.as_deref(), q.sort.as_deref()) {
        Ok(items) => {
            let mut h = HeaderMap::new();
            h.insert(header::ETAG, etag.parse().unwrap());
            h.insert(header::CACHE_CONTROL, "private, no-cache".parse().unwrap());
            (h, Json(serde_json::json!({ "libraryVersion": version, "books": items }))).into_response()
        }
        Err(e) => (StatusCode::INTERNAL_SERVER_ERROR, e.to_string()).into_response(),
    }
}

async fn upload_book(State(s): State<AppState>, mut multipart: Multipart) -> impl IntoResponse {
    while let Ok(Some(mut field)) = multipart.next_field().await {
        let Some(orig_name) = field.file_name().map(String::from) else {
            continue;
        };
        let ext = StdPath::new(&orig_name)
            .extension()
            .and_then(|e| e.to_str())
            .map(|e| e.to_ascii_lowercase())
            .unwrap_or_default();
        if !matches!(ext.as_str(), "m4b" | "m4a" | "mp3" | "opus") {
            return (
                StatusCode::BAD_REQUEST,
                Json(serde_json::json!({ "message": "Only .m4b, .m4a, .mp3, and .opus files are supported" })),
            )
                .into_response();
        }

        let safe_name: String = orig_name
            .chars()
            .map(|c| if c.is_ascii_alphanumeric() || matches!(c, '.' | '-' | '_') { c } else { '_' })
            .collect();
        let dest = s.config.library_dir.join(safe_name);

        let mut file = match tokio::fs::File::create(&dest).await {
            Ok(f) => f,
            Err(e) => return (StatusCode::INTERNAL_SERVER_ERROR, e.to_string()).into_response(),
        };

        while let Ok(Some(chunk)) = field.chunk().await {
            if let Err(e) = file.write_all(&chunk).await {
                return (StatusCode::INTERNAL_SERVER_ERROR, e.to_string()).into_response();
            }
        }
        let _ = file.flush().await;
        let _ = run_library_scan_async(&s).await;
        return (StatusCode::CREATED, Json(serde_json::json!({ "uploaded": dest.file_name().and_then(|n| n.to_str()).unwrap_or("") }))).into_response();
    }

    (StatusCode::BAD_REQUEST, Json(serde_json::json!({ "message": "Missing file field" }))).into_response()
}

async fn rescan_books(State(s): State<AppState>) -> impl IntoResponse {
    match run_library_scan_async(&s).await {
        Ok(outcome) => Json(serde_json::json!({ "indexed": outcome.count })).into_response(),
        Err(e) => (StatusCode::INTERNAL_SERVER_ERROR, e).into_response(),
    }
}

async fn get_book(State(s): State<AppState>, Path(id): Path<String>) -> impl IntoResponse {
    match s.db.get_book(&id) {
        Ok(Some(book)) => Json(book).into_response(),
        Ok(None) => StatusCode::NOT_FOUND.into_response(),
        Err(e) => (StatusCode::INTERNAL_SERVER_ERROR, e.to_string()).into_response(),
    }
}

async fn get_cover(State(s): State<AppState>, Path(id): Path<String>) -> impl IntoResponse {
    let jpg = s.config.data_dir.join("covers").join(format!("{id}.jpg"));
    if let Ok(bytes) = tokio::fs::read(&jpg).await {
        return ([(header::CONTENT_TYPE, "image/jpeg")], bytes).into_response();
    }
    let png = s.config.data_dir.join("covers").join(format!("{id}.png"));
    if let Ok(bytes) = tokio::fs::read(&png).await {
        return ([(header::CONTENT_TYPE, "image/png")], bytes).into_response();
    }
    StatusCode::NOT_FOUND.into_response()
}

async fn patch_book(
    State(s): State<AppState>,
    Path(id): Path<String>,
    Json(payload): Json<BookUpdate>,
) -> impl IntoResponse {
    match s.db.update_book(&id, &payload) {
        Ok(Some(book)) => Json(book).into_response(),
        Ok(None) => StatusCode::NOT_FOUND.into_response(),
        Err(e) => (StatusCode::INTERNAL_SERVER_ERROR, e.to_string()).into_response(),
    }
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct CheckSeriesPayload {
    #[serde(default = "default_check_true")]
    is_checked: bool,
}
fn default_check_true() -> bool {
    true
}

async fn check_series_handler(
    State(s): State<AppState>,
    Path(name): Path<String>,
    Json(payload): Json<CheckSeriesPayload>,
) -> impl IntoResponse {
    match s.db.check_series(&name, payload.is_checked) {
        Ok(count) => Json(serde_json::json!({
            "series": name,
            "updatedCount": count,
            "isChecked": payload.is_checked
        }))
        .into_response(),
        Err(e) => (StatusCode::INTERNAL_SERVER_ERROR, e.to_string()).into_response(),
    }
}

async fn delete_book(State(s): State<AppState>, Path(id): Path<String>) -> impl IntoResponse {
    match s.db.delete_book(&id) {
        Ok(true) => {
            crate::stream_index::delete_book_indexes(
                &crate::stream_index::indexes_dir(&s.config.data_dir),
                &id,
            );
            StatusCode::NO_CONTENT.into_response()
        }
        Ok(false) => StatusCode::NOT_FOUND.into_response(),
        Err(e) => (StatusCode::INTERNAL_SERVER_ERROR, e.to_string()).into_response(),
    }
}

async fn get_chapters(State(s): State<AppState>, Path(id): Path<String>) -> impl IntoResponse {
    match s.db.get_chapters(&id) {
        Ok(chapters) => Json(serde_json::json!({ "bookId": id, "chapters": chapters })).into_response(),
        Err(e) => (StatusCode::INTERNAL_SERVER_ERROR, e.to_string()).into_response(),
    }
}

async fn get_book_tracks(State(s): State<AppState>, Path(id): Path<String>) -> impl IntoResponse {
    match s.db.get_book_files(&id) {
        Ok(mut files) => {
            // Hydrate live size/mtime/contentEtag so 416/If-Range re-alignment matches /stream & /stream-index immediately.
            for f in &mut files {
                if let Ok(meta) = tokio::fs::metadata(&f.path).await {
                    let len = meta.len() as i64;
                    let mtime_sec = meta
                        .modified()
                        .ok()
                        .and_then(|t| t.duration_since(std::time::UNIX_EPOCH).ok())
                        .map(|d| d.as_secs() as i64)
                        .unwrap_or(f.mtime_sec);
                    if len != f.size_bytes || mtime_sec != f.mtime_sec || f.content_etag.is_none() {
                        f.size_bytes = len;
                        f.mtime_sec = mtime_sec;
                        f.content_etag = Some(format!("{id}-{}-{len}-{mtime_sec}", f.index));
                    }
                }
            }
            Json(serde_json::json!({ "bookId": id, "tracks": files })).into_response()
        }
        Err(e) => (StatusCode::INTERNAL_SERVER_ERROR, e.to_string()).into_response(),
    }
}

#[derive(Deserialize)]
struct SourcesQuery {
    q: Option<String>,
    title: Option<String>,
    author: Option<String>,
    provider: Option<String>,
}

async fn sources_search(
    State(s): State<AppState>,
    Query(q): Query<SourcesQuery>,
) -> impl IntoResponse {
    let result = match (q.title.as_deref(), q.q.as_deref()) {
        (Some(title), _) => {
            s.discovery
                .find_sources(title, q.author.as_deref().unwrap_or(""), q.provider.as_deref())
                .await
        }
        (None, Some(text)) => {
            s.discovery
                .search(text, q.provider.as_deref(), 20)
                .await
        }
        _ => Err("Provide q or title".to_string()),
    };
    match result {
        Ok(results) => Json(serde_json::json!({ "results": results })).into_response(),
        Err(e) => (StatusCode::BAD_GATEWAY, Json(serde_json::json!({ "message": e }))).into_response(),
    }
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct ResolveInput {
    source_page: String,
    title: String,
}

async fn sources_resolve(
    State(s): State<AppState>,
    Json(body): Json<ResolveInput>,
) -> impl IntoResponse {
    match s.discovery.resolve(&body.source_page, &body.title).await {
        Ok(resolved) => Json(resolved).into_response(),
        Err(e) => (StatusCode::BAD_GATEWAY, Json(serde_json::json!({ "message": e }))).into_response(),
    }
}

async fn acquire(State(s): State<AppState>, Json(body): Json<AcquireInput>) -> impl IntoResponse {
    match s.downloads.acquire(body).await {
        Ok(job) => (StatusCode::CREATED, Json(job)).into_response(),
        Err(e) => (StatusCode::BAD_REQUEST, Json(serde_json::json!({ "message": e }))).into_response(),
    }
}

async fn list_downloads(State(s): State<AppState>) -> impl IntoResponse {
    match s.db.list_download_jobs() {
        Ok(jobs) => Json(serde_json::json!({ "jobs": jobs })).into_response(),
        Err(e) => (StatusCode::INTERNAL_SERVER_ERROR, e.to_string()).into_response(),
    }
}

async fn get_download(State(s): State<AppState>, Path(id): Path<String>) -> impl IntoResponse {
    match s.db.get_download_job(&id) {
        Ok(Some(job)) => Json(job).into_response(),
        Ok(None) => StatusCode::NOT_FOUND.into_response(),
        Err(e) => (StatusCode::INTERNAL_SERVER_ERROR, e.to_string()).into_response(),
    }
}

async fn pause_download(State(s): State<AppState>, Path(id): Path<String>) -> impl IntoResponse {
    match s.downloads.pause(&id).await {
        Ok(()) => StatusCode::NO_CONTENT.into_response(),
        Err(e) => (StatusCode::BAD_REQUEST, Json(serde_json::json!({ "message": e }))).into_response(),
    }
}

async fn resume_download(State(s): State<AppState>, Path(id): Path<String>) -> impl IntoResponse {
    match s.downloads.resume(&id).await {
        Ok(()) => StatusCode::NO_CONTENT.into_response(),
        Err(e) => (StatusCode::BAD_REQUEST, Json(serde_json::json!({ "message": e }))).into_response(),
    }
}

async fn retry_download(State(s): State<AppState>, Path(id): Path<String>) -> impl IntoResponse {
    match s.downloads.retry(&id).await {
        Ok(()) => StatusCode::NO_CONTENT.into_response(),
        Err(e) => (StatusCode::BAD_REQUEST, Json(serde_json::json!({ "message": e }))).into_response(),
    }
}

async fn delete_download(State(s): State<AppState>, Path(id): Path<String>) -> impl IntoResponse {
    match s.downloads.delete(&id).await {
        Ok(()) => StatusCode::NO_CONTENT.into_response(),
        Err(e) => (StatusCode::BAD_REQUEST, Json(serde_json::json!({ "message": e }))).into_response(),
    }
}

#[derive(Deserialize)]
struct MatchPayload {
    asin: String,
    region: Option<String>,
}

async fn match_book_libex(
    State(s): State<AppState>,
    Path(id): Path<String>,
    Json(body): Json<MatchPayload>,
) -> impl IntoResponse {
    let region = body.region.as_deref().unwrap_or(&s.config.default_libex_region);
    match s.libex.fetch_book_with_chapters(&body.asin, region).await {
        Ok(detail) => match s.db.apply_libex_match(&id, &detail) {
            Ok(Some(book)) => Json(book).into_response(),
            Ok(None) => StatusCode::NOT_FOUND.into_response(),
            Err(e) => (StatusCode::INTERNAL_SERVER_ERROR, e.to_string()).into_response(),
        },
        Err(e) => (StatusCode::BAD_GATEWAY, e.to_string()).into_response(),
    }
}

#[derive(Deserialize)]
struct DiscoverQuery {
    q: String,
    region: Option<String>,
    mode: Option<String>,
}

async fn discover_search(State(s): State<AppState>, Query(q): Query<DiscoverQuery>) -> impl IntoResponse {
    let region = q.region.as_deref().unwrap_or(&s.config.default_libex_region);
    match s.libex.search(&q.q, q.mode.as_deref(), region).await {
        Ok((items, source)) => {
            let mut headers = HeaderMap::new();
            if let Some(src) = source {
                if let Ok(val) = src.parse() {
                    headers.insert("X-Libex-Source", val);
                }
            }
            (headers, Json(serde_json::json!({ "items": items }))).into_response()
        }
        Err(e) => (StatusCode::BAD_GATEWAY, e.to_string()).into_response(),
    }
}

#[derive(Deserialize)]
struct RegionQuery {
    region: Option<String>,
}

async fn discover_new_releases(State(s): State<AppState>, Query(q): Query<RegionQuery>) -> impl IntoResponse {
    let region = q.region.as_deref().unwrap_or(&s.config.default_libex_region);
    match s.libex.new_releases(region).await {
        Ok(items) => Json(serde_json::json!({ "items": items })).into_response(),
        Err(e) => (StatusCode::BAD_GATEWAY, e.to_string()).into_response(),
    }
}

async fn discover_book(
    State(s): State<AppState>,
    Path(asin): Path<String>,
    Query(q): Query<RegionQuery>,
) -> impl IntoResponse {
    let region = q.region.as_deref().unwrap_or(&s.config.default_libex_region);
    match s.libex.fetch_book_with_chapters(&asin, region).await {
        Ok(detail) => Json(detail).into_response(),
        Err(e) => (StatusCode::BAD_GATEWAY, e.to_string()).into_response(),
    }
}

async fn discover_series(
    State(s): State<AppState>,
    Path(asin): Path<String>,
    Query(q): Query<RegionQuery>,
) -> impl IntoResponse {
    let region = q.region.as_deref().unwrap_or(&s.config.default_libex_region);
    match s.libex.series_books(&asin, region).await {
        Ok(items) => Json(serde_json::json!({ "items": items })).into_response(),
        Err(e) => (StatusCode::BAD_GATEWAY, e.to_string()).into_response(),
    }
}

async fn list_wishlist(State(s): State<AppState>) -> impl IntoResponse {
    match s.db.list_wishlist() {
        Ok(items) => Json(serde_json::json!({ "items": items })).into_response(),
        Err(e) => (StatusCode::INTERNAL_SERVER_ERROR, e.to_string()).into_response(),
    }
}

async fn add_wishlist(State(s): State<AppState>, Json(mut item): Json<WishlistInput>) -> impl IntoResponse {
    if item.asin.trim().is_empty() {
        item.asin = format!("wish_{}", &uuid::Uuid::new_v4().simple().to_string()[..12]);
    }
    match s.db.upsert_wishlist(&item) {
        Ok(_) => (StatusCode::CREATED, Json(item)).into_response(),
        Err(e) => (StatusCode::INTERNAL_SERVER_ERROR, e.to_string()).into_response(),
    }
}

async fn update_wishlist(
    State(s): State<AppState>,
    Path(asin): Path<String>,
    Json(patch): Json<WishlistPatch>,
) -> impl IntoResponse {
    match s.db.update_wishlist(&asin, &patch) {
        Ok(true) => StatusCode::OK.into_response(),
        Ok(false) => StatusCode::NOT_FOUND.into_response(),
        Err(e) => (StatusCode::INTERNAL_SERVER_ERROR, e.to_string()).into_response(),
    }
}

async fn remove_wishlist(State(s): State<AppState>, Path(asin): Path<String>) -> impl IntoResponse {
    match s.db.delete_wishlist(&asin) {
        Ok(true) => StatusCode::NO_CONTENT.into_response(),
        Ok(false) => StatusCode::NOT_FOUND.into_response(),
        Err(e) => (StatusCode::INTERNAL_SERVER_ERROR, e.to_string()).into_response(),
    }
}

// -----------------------------------------------------------------------------
// 1-to-1 Public Libex Discovery Handlers (Matching codex-audio/server.ts)
// -----------------------------------------------------------------------------

#[derive(Debug, Deserialize)]
pub struct LibexStatsQuery {
    pub region: Option<String>,
}

#[derive(Debug, Deserialize)]
pub struct LibexSearchQuery {
    pub q: Option<String>,
    pub author: Option<String>,
    pub narrator: Option<String>,
    pub series: Option<String>,
    pub genre: Option<String>,
    pub language: Option<String>,
    pub region: Option<String>,
    pub rating_better_than: Option<String>,
    pub longer_than: Option<String>,
    pub shorter_than: Option<String>,
    pub limit: Option<usize>,
}

#[derive(Debug, Deserialize)]
pub struct LibexNewReleasesQuery {
    pub region: Option<String>,
    pub limit: Option<usize>,
}

#[derive(Debug, Deserialize)]
pub struct LibexRegionQuery {
    pub region: Option<String>,
}

#[derive(Debug, Deserialize)]
pub struct LibexNarratorQuery {
    pub name: Option<String>,
    pub region: Option<String>,
}

async fn libex_health() -> impl IntoResponse {
    Json(serde_json::json!({
        "status": "ok",
        "upstream": LIBEX_BASE
    }))
}

async fn libex_stats(
    State(s): State<AppState>,
    Query(q): Query<LibexStatsQuery>,
) -> impl IntoResponse {
    match s.libex.get_stats(q.region.as_deref()).await {
        Ok(stats) => (StatusCode::OK, Json(stats)).into_response(),
        Err(e) => (
            StatusCode::BAD_GATEWAY,
            Json(serde_json::json!({
                "error": "Unable to reach LibexDB stats endpoint",
                "detail": e.to_string()
            })),
        )
            .into_response(),
    }
}

async fn libex_search(
    State(s): State<AppState>,
    Query(q): Query<LibexSearchQuery>,
) -> impl IntoResponse {
    let p = SearchParams {
        q: q.q.unwrap_or_default(),
        author: q.author.unwrap_or_default(),
        narrator: q.narrator.unwrap_or_default(),
        series: q.series.unwrap_or_default(),
        genre: q.genre.unwrap_or_default(),
        language: q.language.unwrap_or_else(|| "english".to_string()),
        region: q.region.unwrap_or_else(|| "us".to_string()),
        rating_better_than: q.rating_better_than.unwrap_or_default(),
        longer_than: q.longer_than.unwrap_or_default(),
        shorter_than: q.shorter_than.unwrap_or_default(),
        limit: q.limit.unwrap_or(24),
    };

    match s.libex.search_books(p).await {
        Ok(books) => (
            StatusCode::OK,
            Json(serde_json::json!({
                "books": books,
                "source": "libexdb"
            })),
        )
            .into_response(),
        Err(e) => (
            StatusCode::BAD_GATEWAY,
            Json(serde_json::json!({
                "error": "LibexDB search failed",
                "detail": e.to_string(),
                "books": []
            })),
        )
            .into_response(),
    }
}

async fn libex_new_releases(
    State(s): State<AppState>,
    Query(q): Query<LibexNewReleasesQuery>,
) -> impl IntoResponse {
    let region = q.region.as_deref().unwrap_or("us");
    let limit = q.limit.unwrap_or(12);

    match s.libex.new_releases_normalized(region, limit).await {
        Ok((books, source)) => (
            StatusCode::OK,
            Json(serde_json::json!({
                "books": books,
                "source": source
            })),
        )
            .into_response(),
        Err(e) => (
            StatusCode::BAD_GATEWAY,
            Json(serde_json::json!({
                "error": "LibexDB new releases failed",
                "detail": e.to_string(),
                "books": []
            })),
        )
            .into_response(),
    }
}

async fn libex_book(
    State(s): State<AppState>,
    Path(asin): Path<String>,
    Query(q): Query<LibexRegionQuery>,
) -> impl IntoResponse {
    let region = q.region.as_deref().unwrap_or("us");
    match s.libex.get_book_normalized(&asin, region).await {
        Ok(book) => (
            StatusCode::OK,
            Json(serde_json::json!({
                "book": book,
                "source": "libexdb"
            })),
        )
            .into_response(),
        Err(e) => (
            StatusCode::BAD_GATEWAY,
            Json(serde_json::json!({
                "error": "Failed to load book metadata",
                "detail": e.to_string()
            })),
        )
            .into_response(),
    }
}

async fn libex_book_chapters(
    State(s): State<AppState>,
    Path(asin): Path<String>,
    Query(q): Query<LibexRegionQuery>,
) -> impl IntoResponse {
    let region = q.region.as_deref().unwrap_or("us");
    match s.libex.get_chapters_raw(&asin, region).await {
        Ok(json_val) => (StatusCode::OK, Json(json_val)).into_response(),
        Err(e) => (
            StatusCode::NOT_FOUND,
            Json(serde_json::json!({
                "chapters": [],
                "error": e.to_string()
            })),
        )
            .into_response(),
    }
}

async fn libex_author_books(
    State(s): State<AppState>,
    Path(asin): Path<String>,
    Query(q): Query<LibexRegionQuery>,
) -> impl IntoResponse {
    let region = q.region.as_deref().unwrap_or("us");
    match s.libex.get_author_books_normalized(&asin, region).await {
        Ok(books) => (
            StatusCode::OK,
            Json(serde_json::json!({
                "books": books,
                "source": "libexdb"
            })),
        )
            .into_response(),
        Err(e) => (
            StatusCode::BAD_GATEWAY,
            Json(serde_json::json!({
                "error": "Failed to fetch author bibliography",
                "detail": e.to_string(),
                "books": []
            })),
        )
            .into_response(),
    }
}

async fn libex_series_books(
    State(s): State<AppState>,
    Path(asin): Path<String>,
    Query(q): Query<LibexRegionQuery>,
) -> impl IntoResponse {
    let region = q.region.as_deref().unwrap_or("us");
    match s.libex.get_series_books_normalized(&asin, region).await {
        Ok(books) => (
            StatusCode::OK,
            Json(serde_json::json!({
                "books": books,
                "source": "libexdb"
            })),
        )
            .into_response(),
        Err(e) => (
            StatusCode::BAD_GATEWAY,
            Json(serde_json::json!({
                "error": "Failed to fetch series entries",
                "detail": e.to_string(),
                "books": []
            })),
        )
            .into_response(),
    }
}

async fn libex_narrator_books(
    State(s): State<AppState>,
    Query(q): Query<LibexNarratorQuery>,
) -> impl IntoResponse {
    let name = match q.name {
        Some(ref n) if !n.trim().is_empty() => n.trim().to_string(),
        _ => {
            return (
                StatusCode::BAD_REQUEST,
                Json(serde_json::json!({
                    "error": "Missing narrator name",
                    "books": []
                })),
            )
                .into_response();
        }
    };
    let region = q.region.as_deref().unwrap_or("us");
    match s.libex.get_narrator_books_normalized(&name, region).await {
        Ok(books) => (
            StatusCode::OK,
            Json(serde_json::json!({
                "books": books,
                "source": "libexdb"
            })),
        )
            .into_response(),
        Err(e) => (
            StatusCode::BAD_GATEWAY,
            Json(serde_json::json!({
                "error": "Failed to fetch narrator catalogue",
                "detail": e.to_string(),
                "books": []
            })),
        )
            .into_response(),
    }
}
