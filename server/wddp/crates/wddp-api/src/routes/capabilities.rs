use axum::Json;
use wddp_protocol::CapabilitiesResponse;

pub async fn get_capabilities() -> Json<CapabilitiesResponse> {
    Json(CapabilitiesResponse::default())
}
