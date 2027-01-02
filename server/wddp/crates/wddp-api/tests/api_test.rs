use axum::body::Body;
use axum::http::{Request, StatusCode};
use http_body_util::BodyExt;
use std::collections::HashMap;
use std::sync::Arc;
use std::time::Instant;
use tokio::sync::RwLock;
use tower::ServiceExt;
use wddp_api::{create_router, AppState};
use wddp_auth::{AccountManager, ApiKeyManager, SessionManager};
use wddp_core::orchestrator::SearchOrchestrator;
use wddp_network::{CircuitBreaker, SafeHttpClient, SearchCache, TrafficController};
use wddp_protocol::{CapabilitiesResponse, LibraryItemInput, NormalizedMetadata, ReadingStatus};
use wddp_providers::ProviderRegistry;
use wddp_storage::{BookmarkStore, Database, SettingsStore};

fn setup_test_app() -> axum::Router {
    let db = Database::open_in_memory().unwrap();
    let bookmarks = BookmarkStore::new(db.clone());
    let settings = SettingsStore::new(db.clone());
    let accounts = AccountManager::new(db.clone());
    let api_keys = ApiKeyManager::new(db);
    let sessions = SessionManager::generate_random_secret();
    let traffic = TrafficController::new(2);
    let breaker = CircuitBreaker::new();
    let client = SafeHttpClient::new(traffic, breaker, false);
    let cache = SearchCache::new(60);
    let registry = ProviderRegistry::new();
    let orchestrator = Arc::new(SearchOrchestrator::new(Vec::new()));

    let state = AppState {
        orchestrator,
        registry: Arc::new(registry),
        cache,
        bookmarks,
        settings,
        accounts,
        sessions,
        api_keys,
        client,
        start_time: Instant::now(),
        active_results: Arc::new(RwLock::new(HashMap::new())),
    };

    create_router(state)
}

#[tokio::test]
async fn test_get_capabilities_route() {
    let app = setup_test_app();
    let req = Request::builder()
        .uri("/v1/capabilities")
        .method("GET")
        .body(Body::empty())
        .unwrap();

    let response = app.oneshot(req).await.unwrap();
    assert_eq!(response.status(), StatusCode::OK);

    let bytes = response.into_body().collect().await.unwrap().to_bytes();
    let caps: CapabilitiesResponse = serde_json::from_slice(&bytes).unwrap();
    assert_eq!(caps.protocol, "WDDP/1.0");
    assert!(caps.features.magnets);
    assert!(!caps.features.direct_downloads);
}

#[tokio::test]
async fn test_linkouts_catalog_and_query_substitution() {
    let app = setup_test_app();
    let req = Request::builder()
        .uri("/v1/linkouts?q=Mistborn")
        .method("GET")
        .body(Body::empty())
        .unwrap();

    let response = app.oneshot(req).await.unwrap();
    assert_eq!(response.status(), StatusCode::OK);

    let bytes = response.into_body().collect().await.unwrap().to_bytes();
    let v: serde_json::Value = serde_json::from_slice(&bytes).unwrap();

    let ebooks = v["ebooks"].as_array().unwrap();
    let audiobooks = v["audiobooks"].as_array().unwrap();

    assert_eq!(ebooks.len(), 24);
    assert_eq!(audiobooks.len(), 12);

    let zlib = ebooks.iter().find(|i| i["name"] == "Z-Library").unwrap();
    assert_eq!(zlib["url"], "https://z-lib.gd/s/Mistborn");

    let audible = audiobooks.iter().find(|i| i["name"] == "Audible").unwrap();
    assert_eq!(audible["url"], "https://www.audible.com/search?keywords=Mistborn");
}

#[tokio::test]
async fn test_backup_and_restore_roundtrip() {
    let app = setup_test_app();

    // 1. Fetch empty backup
    let req = Request::builder()
        .uri("/v1/backup")
        .method("GET")
        .body(Body::empty())
        .unwrap();

    let response = app.clone().oneshot(req).await.unwrap();
    assert_eq!(response.status(), StatusCode::OK);

    let bytes = response.into_body().collect().await.unwrap().to_bytes();
    let mut backup: serde_json::Value = serde_json::from_slice(&bytes).unwrap();

    // 2. Modify settings inside backup payload
    backup["settings"]["access_mode"] = serde_json::json!("family");
    let restore_json = serde_json::to_string(&backup).unwrap();

    // 3. Post restore
    let restore_req = Request::builder()
        .uri("/v1/restore")
        .method("POST")
        .header("Content-Type", "application/json")
        .body(Body::from(restore_json))
        .unwrap();

    let restore_resp = app.clone().oneshot(restore_req).await.unwrap();
    assert_eq!(restore_resp.status(), StatusCode::OK);

    // 4. Verify settings updated
    let settings_req = Request::builder()
        .uri("/v1/settings")
        .method("GET")
        .body(Body::empty())
        .unwrap();

    let settings_resp = app.oneshot(settings_req).await.unwrap();
    let s_bytes = settings_resp.into_body().collect().await.unwrap().to_bytes();
    let s_val: serde_json::Value = serde_json::from_slice(&s_bytes).unwrap();
    assert_eq!(s_val["access_mode"], "family");
}

#[tokio::test]
async fn test_library_crud_routes() {
    let app = setup_test_app();

    // 1. Add item to library
    let input = LibraryItemInput {
        metadata: NormalizedMetadata {
            title: "Test Book".to_string(),
            author: "Test Author".to_string(),
            narrator: None,
            series: None,
            series_number: None,
            year: Some(2025),
            format: Some("epub".to_string()),
            filesize_bytes: Some(1048576),
            filesize_display: Some("1.0 MB".to_string()),
            language: Some("English".to_string()),
            isbn: None,
            publisher: None,
            abridged: None,
            bitrate: None,
        },
        reading_status: ReadingStatus::Reading,
        user_notes: "Great chapter 1".to_string(),
        rating: Some(5),
    };

    let post_req = Request::builder()
        .uri("/v1/library")
        .method("POST")
        .header("Content-Type", "application/json")
        .body(Body::from(serde_json::to_string(&input).unwrap()))
        .unwrap();

    let post_resp = app.clone().oneshot(post_req).await.unwrap();
    assert_eq!(post_resp.status(), StatusCode::CREATED);

    // 2. List library items
    let list_req = Request::builder()
        .uri("/v1/library")
        .method("GET")
        .body(Body::empty())
        .unwrap();

    let list_resp = app.oneshot(list_req).await.unwrap();
    assert_eq!(list_resp.status(), StatusCode::OK);
    let bytes = list_resp.into_body().collect().await.unwrap().to_bytes();
    let items: Vec<serde_json::Value> = serde_json::from_slice(&bytes).unwrap();
    assert_eq!(items.len(), 1);
    assert_eq!(items[0]["metadata"]["title"], "Test Book");
    assert_eq!(items[0]["reading_status"], "reading");
}

#[tokio::test]
async fn test_ui_route() {
    let app = setup_test_app();
    let req = Request::builder()
        .uri("/")
        .method("GET")
        .body(Body::empty())
        .unwrap();

    let response = app.oneshot(req).await.unwrap();
    assert_eq!(response.status(), StatusCode::OK);
    let bytes = response.into_body().collect().await.unwrap().to_bytes();
    let html = String::from_utf8(bytes.to_vec()).unwrap();
    assert!(html.contains("WDDP Discovery"));
    assert!(html.contains("Provider Status"));
}

#[tokio::test]
async fn test_api_key_lifecycle() {
    let app = setup_test_app();

    // 1. Create API key
    let create_payload = serde_json::json!({
        "label": "Test Key",
        "user_id": "test_user"
    });
    let req = Request::builder()
        .uri("/v1/auth/keys")
        .method("POST")
        .header("Content-Type", "application/json")
        .body(Body::from(serde_json::to_string(&create_payload).unwrap()))
        .unwrap();

    let resp = app.clone().oneshot(req).await.unwrap();
    assert_eq!(resp.status(), StatusCode::CREATED);
    let bytes = resp.into_body().collect().await.unwrap().to_bytes();
    let created: serde_json::Value = serde_json::from_slice(&bytes).unwrap();
    assert_eq!(created["label"], "Test Key");
    let key_id = created["id"].as_str().unwrap().to_string();
    assert!(created["key"].as_str().unwrap().starts_with("wddp_key_"));

    // 2. List API keys
    let list_req = Request::builder()
        .uri("/v1/auth/keys")
        .method("GET")
        .body(Body::empty())
        .unwrap();
    let list_resp = app.clone().oneshot(list_req).await.unwrap();
    assert_eq!(list_resp.status(), StatusCode::OK);
    let list_bytes = list_resp.into_body().collect().await.unwrap().to_bytes();
    let list_val: Vec<serde_json::Value> = serde_json::from_slice(&list_bytes).unwrap();
    assert_eq!(list_val.len(), 1);
    assert_eq!(list_val[0]["id"], key_id);

    // 3. Revoke API key
    let del_req = Request::builder()
        .uri(format!("/v1/auth/keys/{}", key_id))
        .method("DELETE")
        .body(Body::empty())
        .unwrap();
    let del_resp = app.clone().oneshot(del_req).await.unwrap();
    assert_eq!(del_resp.status(), StatusCode::OK);

    // 4. Verify list is now empty
    let list_req2 = Request::builder()
        .uri("/v1/auth/keys")
        .method("GET")
        .body(Body::empty())
        .unwrap();
    let list_resp2 = app.oneshot(list_req2).await.unwrap();
    let list_bytes2 = list_resp2.into_body().collect().await.unwrap().to_bytes();
    let list_val2: Vec<serde_json::Value> = serde_json::from_slice(&list_bytes2).unwrap();
    assert_eq!(list_val2.len(), 0);
}

#[tokio::test]
async fn test_get_result_magnet_route_and_on_demand_resolution() {
    use async_trait::async_trait;
    use wddp_core::orchestrator::SearchProvider;
    use wddp_protocol::{
        MagnetResponse, ProviderInfo, ResultAvailability, ResultLinks, ScoreInfo, SearchQuery,
        SearchResult, PROTOCOL_VERSION,
    };

    struct MockMagnetProvider;

    #[async_trait]
    impl SearchProvider for MockMagnetProvider {
        fn id(&self) -> &str {
            "mock_mag"
        }
        fn name(&self) -> &str {
            "Mock Magnet Provider"
        }
        fn media_types(&self) -> Vec<String> {
            vec!["audiobook".to_string()]
        }
        fn has_magnets(&self) -> bool {
            true
        }
        async fn search(&self, _query: &SearchQuery) -> Result<Vec<SearchResult>, String> {
            Ok(Vec::new())
        }
        async fn resolve_magnet(
            &self,
            result: &SearchResult,
        ) -> Result<Option<MagnetResponse>, String> {
            Ok(Some(MagnetResponse {
                result_id: result.id.clone(),
                magnet_uri: "magnet:?xt=urn:btih:mock1234567890abcdef1234567890abcdef12&dn=Resolved".to_string(),
                info_hash: Some("mock1234567890abcdef1234567890abcdef12".to_string()),
                trackers: vec!["udp://tracker.example.com:6969/announce".to_string()],
            }))
        }
    }

    let db = Database::open_in_memory().unwrap();
    let bookmarks = BookmarkStore::new(db.clone());
    let settings = SettingsStore::new(db.clone());
    let accounts = AccountManager::new(db.clone());
    let api_keys = ApiKeyManager::new(db);
    let sessions = SessionManager::generate_random_secret();
    let traffic = TrafficController::new(2);
    let breaker = CircuitBreaker::new();
    let client = SafeHttpClient::new(traffic, breaker, false);
    let cache = SearchCache::new(60);
    let mut registry = ProviderRegistry::new();
    registry.register(Arc::new(MockMagnetProvider));
    let orchestrator = Arc::new(SearchOrchestrator::new(Vec::new()));

    let active_results = Arc::new(RwLock::new(HashMap::new()));
    // Insert an item with no magnet_uri initially (like AudiobookBay listing result)
    let item_id = "test_item_01".to_string();
    active_results.write().await.insert(
        item_id.clone(),
        SearchResult {
            id: item_id.clone(),
            protocol: PROTOCOL_VERSION.to_string(),
            metadata: NormalizedMetadata {
                title: "Test Book".to_string(),
                author: "Test Author".to_string(),
                narrator: None,
                series: None,
                series_number: None,
                year: None,
                format: Some("m4b".to_string()),
                filesize_bytes: None,
                filesize_display: None,
                language: Some("English".to_string()),
                isbn: None,
                publisher: None,
                abridged: None,
                bitrate: None,
            },
            provider: ProviderInfo {
                id: "mock_mag".to_string(),
                name: "Mock Magnet Provider".to_string(),
                media_type: "audiobook".to_string(),
            },
            links: ResultLinks {
                source_page: Some("https://example.com/item/1".to_string()),
                cover_url: None,
                magnet_uri: None, // No magnet yet!
                direct_url: None,
            },
            availability: ResultAvailability {
                source_page: true,
                magnet: true,
            },
            score: ScoreInfo {
                relevance_band: 5,
                confidence_score: 99.0,
            },
        },
    );

    let state = AppState {
        orchestrator,
        registry: Arc::new(registry),
        cache,
        bookmarks,
        settings,
        accounts,
        sessions,
        api_keys,
        client,
        start_time: Instant::now(),
        active_results: active_results.clone(),
    };

    let app = create_router(state);

    // 1. Call GET /v1/results/test_item_01/magnet
    let req = Request::builder()
        .uri("/v1/results/test_item_01/magnet")
        .method("GET")
        .body(Body::empty())
        .unwrap();

    let resp = app.clone().oneshot(req).await.unwrap();
    assert_eq!(resp.status(), StatusCode::OK);
    let bytes = resp.into_body().collect().await.unwrap().to_bytes();
    let mag_resp: MagnetResponse = serde_json::from_slice(&bytes).unwrap();
    assert_eq!(mag_resp.result_id, "test_item_01");
    assert!(mag_resp.magnet_uri.contains("mock1234567890abcdef"));
    assert_eq!(mag_resp.info_hash, Some("mock1234567890abcdef1234567890abcdef12".to_string()));
    assert_eq!(mag_resp.trackers.len(), 1);

    // 2. Verify that active_results was updated with the cached magnet URI
    let active_read = active_results.read().await;
    let cached = active_read.get("test_item_01").unwrap();
    assert_eq!(cached.links.magnet_uri.as_deref(), Some(mag_resp.magnet_uri.as_str()));

    // 3. Requesting a non-existent item should return 404
    let req_not_found = Request::builder()
        .uri("/v1/results/non_existent/magnet")
        .method("GET")
        .body(Body::empty())
        .unwrap();
    let resp_not_found = app.oneshot(req_not_found).await.unwrap();
    assert_eq!(resp_not_found.status(), StatusCode::NOT_FOUND);
}
