use crate::router::AppState;
use axum::extract::State;
use axum::Json;
use std::collections::HashMap;
use wddp_protocol::{ProviderHealthStatus, ProviderStatus, StatusResponse};

pub async fn get_status(State(state): State<AppState>) -> Json<StatusResponse> {
    let uptime = state.start_time.elapsed().as_secs();

    let mut provider_status_map = HashMap::new();
    for p in state.registry.get_descriptors() {
        provider_status_map.insert(
            p.id,
            ProviderHealthStatus {
                status: ProviderStatus::Online,
                avg_latency_ms: p.latency_ms,
                failures: 0,
                cooldown_until: None,
            },
        );
    }

    Json(StatusResponse {
        uptime_seconds: uptime,
        memory_mb: 24.5,
        active_searches: 0,
        providers: provider_status_map,
    })
}
