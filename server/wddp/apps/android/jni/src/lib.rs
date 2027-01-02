use jni::objects::{JClass, JString};
use jni::sys::{jboolean, jint};
use jni::JNIEnv;
use std::collections::HashMap;
use std::net::SocketAddr;
use std::path::PathBuf;
use std::sync::{Arc, Mutex};
use std::time::Instant;
use tokio::sync::oneshot;
use tokio::sync::RwLock;
use tracing::info;
use wddp_api::{create_router, AppState};
use wddp_auth::{AccountManager, ApiKeyManager, SessionManager};
use wddp_core::orchestrator::SearchOrchestrator;
use wddp_network::{CircuitBreaker, SafeHttpClient, SearchCache, TrafficController};
use wddp_providers::{
    AnnasArchiveProvider, ArchiveProvider, AudiobookBayProvider, AudiobooksBeeProvider,
    GutenbergProvider, LibgenProvider, LibreTextsProvider, LibriVoxProvider,
    MemoryOfTheWorldProvider, MobilismProvider, OpenStaxProvider, ProviderRegistry,
    RoyalLibProvider, ZLibraryProvider,
};
use wddp_storage::{BookmarkStore, Database, SettingsStore};

static SHUTDOWN_TX: Mutex<Option<oneshot::Sender<()>>> = Mutex::new(None);

#[no_mangle]
pub extern "system" fn Java_org_wddp_server_WddpService_startServer(
    mut env: JNIEnv,
    _class: JClass,
    data_dir_str: JString,
    port: jint,
) -> jboolean {
    let data_dir: String = match env.get_string(&data_dir_str) {
        Ok(s) => s.into(),
        Err(_) => return 0,
    };

    let (shutdown_tx, shutdown_rx) = oneshot::channel();
    {
        let mut lock = SHUTDOWN_TX.lock().unwrap();
        *lock = Some(shutdown_tx);
    }

    std::thread::spawn(move || {
        // Clamped to 2 worker threads on Android to stay within low-memory bounds
        let runtime = tokio::runtime::Builder::new_multi_thread()
            .worker_threads(2)
            .enable_all()
            .build()
            .expect("Failed to build Android Tokio runtime");

        runtime.block_on(async move {
            let path = PathBuf::from(&data_dir);
            let _ = std::fs::create_dir_all(&path);
            let db_path = path.join("wddp.sqlite");

            let db = match Database::open(&db_path) {
                Ok(db) => db,
                Err(e) => {
                    eprintln!("Failed to open DB: {}", e);
                    return;
                }
            };

            let bookmark_store = BookmarkStore::new(db.clone());
            let settings_store = SettingsStore::new(db.clone());
            let account_mgr = AccountManager::new(db.clone());
            let api_key_mgr = ApiKeyManager::new(db.clone());
            let session_mgr = SessionManager::generate_random_secret();

            // Mobile traffic limits: max 2 concurrent requests
            let traffic = TrafficController::new(2);
            let breaker = CircuitBreaker::new();
            let safe_client = SafeHttpClient::new(traffic, breaker, true);
            let cache = SearchCache::new(300); // 5 min TTL on mobile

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
            let listen_port = if port > 0 { port as u16 } else { 8765 };
            // Loopback only default for security on Android
            let addr = SocketAddr::from(([127, 0, 0, 1], listen_port));

            info!(addr = %addr, "Android embedded WDDP server starting");
            if let Ok(listener) = tokio::net::TcpListener::bind(addr).await {
                let _ = axum::serve(listener, router)
                    .with_graceful_shutdown(async {
                        let _ = shutdown_rx.await;
                    })
                    .await;
            }
        });
    });

    1
}

#[no_mangle]
pub extern "system" fn Java_org_wddp_server_WddpService_stopServer(
    _env: JNIEnv,
    _class: JClass,
) -> jboolean {
    let mut lock = SHUTDOWN_TX.lock().unwrap();
    if let Some(tx) = lock.take() {
        let _ = tx.send(());
        1
    } else {
        0
    }
}
