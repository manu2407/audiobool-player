use chrono::{DateTime, Utc};
use serde::{Deserialize, Serialize};
use std::collections::HashMap;

pub const PROTOCOL_VERSION: &str = "WDDP/1.0";

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct CapabilitiesResponse {
    pub protocol: String,
    pub version: String,
    pub media_types: Vec<String>,
    pub features: FeatureSet,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct FeatureSet {
    pub magnets: bool,
    pub covers: bool,
    pub sse_streaming: bool,
    pub saved_library: bool,
    pub direct_downloads: bool,
}

impl Default for CapabilitiesResponse {
    fn default() -> Self {
        Self {
            protocol: PROTOCOL_VERSION.to_string(),
            version: env!("CARGO_PKG_VERSION").to_string(),
            media_types: vec!["ebook".to_string(), "audiobook".to_string()],
            features: FeatureSet {
                magnets: true,
                covers: true,
                sse_streaming: true,
                saved_library: true,
                direct_downloads: false,
            },
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "snake_case")]
pub enum ProviderStatus {
    Online,
    Degraded,
    Protected,
    Offline,
    Disabled,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct ProviderDescriptor {
    pub id: String,
    pub name: String,
    pub media_types: Vec<String>,
    pub status: ProviderStatus,
    pub has_magnets: bool,
    pub latency_ms: Option<u64>,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct NormalizedMetadata {
    pub title: String,
    pub author: String,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub narrator: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub series: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub series_number: Option<f32>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub year: Option<u32>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub format: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub filesize_bytes: Option<u64>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub filesize_display: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub language: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub isbn: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub publisher: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub abridged: Option<bool>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub bitrate: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct ProviderInfo {
    pub id: String,
    pub name: String,
    pub media_type: String,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Default)]
pub struct ResultLinks {
    #[serde(skip_serializing_if = "Option::is_none")]
    pub source_page: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub cover_url: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub magnet_uri: Option<String>,
    /// Direct HTTP(S) download (e.g. LibriVox zip). Added for the unified
    /// download engine; existing providers simply leave it empty.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub direct_url: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct ResultAvailability {
    pub source_page: bool,
    pub magnet: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct ScoreInfo {
    pub relevance_band: u8,
    pub confidence_score: f32,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct SearchResult {
    pub id: String,
    pub protocol: String,
    pub metadata: NormalizedMetadata,
    pub provider: ProviderInfo,
    pub links: ResultLinks,
    pub availability: ResultAvailability,
    pub score: ScoreInfo,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct MagnetResponse {
    pub result_id: String,
    pub magnet_uri: String,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub info_hash: Option<String>,
    #[serde(default, skip_serializing_if = "Vec::is_empty")]
    pub trackers: Vec<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "snake_case")]
pub enum ReadingStatus {
    WantToRead,
    Reading,
    Completed,
    Dropped,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct LibraryItem {
    pub id: String,
    pub metadata: NormalizedMetadata,
    pub reading_status: ReadingStatus,
    #[serde(default)]
    pub user_notes: String,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub rating: Option<u8>,
    pub created_at: DateTime<Utc>,
    pub updated_at: DateTime<Utc>,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct LibraryItemInput {
    pub metadata: NormalizedMetadata,
    pub reading_status: ReadingStatus,
    #[serde(default)]
    pub user_notes: String,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub rating: Option<u8>,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct StatusResponse {
    pub uptime_seconds: u64,
    pub memory_mb: f64,
    pub active_searches: usize,
    pub providers: HashMap<String, ProviderHealthStatus>,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct ProviderHealthStatus {
    pub status: ProviderStatus,
    pub avg_latency_ms: Option<u64>,
    pub failures: u32,
    pub cooldown_until: Option<DateTime<Utc>>,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct ApiKeyRecord {
    pub id: String,
    pub user_id: String,
    pub label: String,
    pub created_at: String,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct CreateApiKeyRequest {
    pub label: String,
    #[serde(default = "default_api_key_user_id")]
    pub user_id: String,
}

fn default_api_key_user_id() -> String {
    "admin".to_string()
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct CreateApiKeyResponse {
    pub id: String,
    pub key: String,
    pub label: String,
}
