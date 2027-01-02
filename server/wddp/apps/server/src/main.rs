use std::collections::HashMap;
use std::net::SocketAddr;
use std::path::PathBuf;
use std::sync::Arc;
use std::time::Instant;
use tokio::sync::RwLock;
use tracing::info;
use wddp_api::{create_router, AppState};
use wddp_auth::{AccountManager, ApiKeyManager, SessionManager};
use wddp_core::orchestrator::SearchOrchestrator;
use wddp_network::{CircuitBreaker, MirrorHealthTracker, SafeHttpClient, SearchCache, TrafficController};
use wddp_providers::{
    AnnasArchiveProvider, ArchiveProvider, AudiobookBayProvider, AudiobooksBeeProvider,
    GutenbergProvider, LibgenProvider, LibreTextsProvider, LibriVoxProvider,
    MemoryOfTheWorldProvider, MobilismProvider, OpenStaxProvider, ProviderRegistry,
    RoyalLibProvider, ZLibraryProvider,
};
use wddp_storage::{BookmarkStore, Database, SettingsStore};

#[tokio::main]
async fn main() -> Result<(), Box<dyn std::error::Error>> {
    // Initialize structured logging
    tracing_subscriber::fmt()
        .with_env_filter(
            tracing_subscriber::EnvFilter::try_from_default_env()
                .unwrap_or_else(|_| "wddp=info,tower_http=info".into()),
        )
        .init();

    info!("Starting WDDP (Web Distributed Discovery Protocol) Server v{}", env!("CARGO_PKG_VERSION"));

    let args: Vec<String> = std::env::args().collect();
    let mut cli_data_dir = None;
    let mut cli_port = None;
    let mut i = 1;
    while i < args.len() {
        if args[i] == "--data-dir" && i + 1 < args.len() {
            cli_data_dir = Some(PathBuf::from(&args[i + 1]));
            i += 2;
        } else if args[i] == "--port" && i + 1 < args.len() {
            cli_port = args[i + 1].parse().ok();
            i += 2;
        } else {
            i += 1;
        }
    }

    let data_dir = cli_data_dir
        .or_else(|| std::env::var("DATA_DIR").ok().map(PathBuf::from))
        .unwrap_or_else(|| PathBuf::from("./data"));
    std::fs::create_dir_all(&data_dir)?;

    let db_path = data_dir.join("wddp.sqlite");
    info!(db = %db_path.display(), "Opening SQLite storage");
    let db = Database::open(&db_path)?;

    let bookmark_store = BookmarkStore::new(db.clone());
    let settings_store = SettingsStore::new(db.clone());
    let account_mgr = AccountManager::new(db.clone());
    let api_key_mgr = ApiKeyManager::new(db.clone());
    let session_mgr = SessionManager::generate_random_secret();

    // Provider Traffic Controller
    let max_concurrency = std::env::var("MAX_CONCURRENCY")
        .ok()
        .and_then(|v| v.parse().ok())
        .unwrap_or(4);
    let traffic = TrafficController::new(max_concurrency);
    let breaker = CircuitBreaker::new();
    let use_browser_ua = std::env::var("USER_AGENT_MODE")
        .map(|v| v != "default" && v != "false")
        .unwrap_or(true);
    let safe_client = SafeHttpClient::new(traffic, breaker.clone(), use_browser_ua);
    let cache = SearchCache::new(600); // 10 minutes TTL

    // Spawn background SLUM poller (refreshes open-slum.org every 30 minutes)
    let slum_tracker = Arc::new(MirrorHealthTracker::new(breaker.clone()));
    let slum_client = reqwest::Client::new();
    let slum_runner = slum_tracker.clone();
    tokio::spawn(async move {
        let mut interval = tokio::time::interval(std::time::Duration::from_secs(30 * 60));
        loop {
            interval.tick().await;
            slum_runner.refresh_slum(&slum_client).await;
        }
    });

    // Register All 13 Provider Adapters
    let mut registry = ProviderRegistry::new();
    registry.register(Arc::new(AudiobookBayProvider::new(safe_client.clone())));
    registry.register(Arc::new(LibgenProvider::new(safe_client.clone())));
    registry.register(Arc::new(GutenbergProvider::new(safe_client.clone())));
    registry.register(Arc::new(LibriVoxProvider::new(safe_client.clone())));
    registry.register(Arc::new(ArchiveProvider::new(safe_client.clone())));
    registry.register(Arc::new(OpenStaxProvider::new(safe_client.clone())));
    registry.register(Arc::new(LibreTextsProvider::new(safe_client.clone())));
    registry.register(Arc::new(MemoryOfTheWorldProvider::new(safe_client.clone())));
    registry.register(Arc::new(RoyalLibProvider::new(safe_client.clone())));
    registry.register(Arc::new(AudiobooksBeeProvider::new(safe_client.clone())));
    registry.register(Arc::new(AnnasArchiveProvider::new(safe_client.clone())));
    registry.register(Arc::new(ZLibraryProvider::new(safe_client.clone(), false)));
    registry.register(Arc::new(MobilismProvider::new(safe_client.clone(), false)));

    let orchestrator = Arc::new(SearchOrchestrator::new(registry.get_all()));

    let app_state = AppState {
        orchestrator,
        registry: Arc::new(registry),
        cache,
        bookmarks: bookmark_store,
        settings: settings_store,
        accounts: account_mgr,
        sessions: session_mgr,
        api_keys: api_key_mgr,
        client: safe_client,
        start_time: Instant::now(),
        active_results: Arc::new(RwLock::new(HashMap::new())),
    };

    let router = create_router(app_state);

    let port: u16 = cli_port
        .or_else(|| std::env::var("PORT").ok().and_then(|p| p.parse().ok()))
        .unwrap_or(8765);
    let addr = SocketAddr::from(([0, 0, 0, 0], port));

    info!(addr = %addr, "WDDP Discovery Engine listening");
    let listener = tokio::net::TcpListener::bind(addr).await?;
    axum::serve(listener, router).await?;

    Ok(())
}
