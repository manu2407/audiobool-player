use crate::router::AppState;
use axum::extract::State;
use axum::Json;
use wddp_protocol::ProviderDescriptor;

pub async fn get_providers(State(state): State<AppState>) -> Json<Vec<ProviderDescriptor>> {
    let descriptors = state.registry.get_descriptors();
    Json(descriptors)
}
