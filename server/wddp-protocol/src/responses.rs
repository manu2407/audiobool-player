use crate::schemas::SearchResult;
use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct SearchResponse {
    pub search_id: String,
    pub completed: bool,
    pub total: usize,
    pub results: Vec<SearchResult>,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
#[serde(tag = "event", content = "data")]
#[serde(rename_all = "snake_case")]
pub enum SearchEvent {
    ProviderStart {
        search_id: String,
        provider: String,
    },
    ProviderBatch {
        search_id: String,
        provider: String,
        count: usize,
        results: Vec<SearchResult>,
    },
    ProviderComplete {
        search_id: String,
        provider: String,
        duration_ms: u64,
        status: String,
    },
    ProviderError {
        search_id: String,
        provider: String,
        error: String,
    },
    SearchComplete {
        search_id: String,
        total_results: usize,
        completed_providers: usize,
        failed_providers: usize,
    },
}
