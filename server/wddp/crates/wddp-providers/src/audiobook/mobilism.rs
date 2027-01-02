use async_trait::async_trait;
use wddp_core::orchestrator::SearchProvider;
use wddp_network::SafeHttpClient;
use wddp_protocol::{SearchQuery, SearchResult};

pub struct MobilismProvider {
    _client: SafeHttpClient,
    configured: bool,
}

impl MobilismProvider {
    pub fn new(client: SafeHttpClient, configured: bool) -> Self {
        Self {
            _client: client,
            configured,
        }
    }
}

#[async_trait]
impl SearchProvider for MobilismProvider {
    fn id(&self) -> &str {
        "mobilism"
    }

    fn name(&self) -> &str {
        "Mobilism"
    }

    fn media_types(&self) -> Vec<String> {
        vec!["ebook".to_string(), "audiobook".to_string()]
    }

    fn has_magnets(&self) -> bool {
        false
    }

    async fn search(&self, _query: &SearchQuery) -> Result<Vec<SearchResult>, String> {
        if !self.configured {
            // Disabled unless credentials configured
            return Ok(Vec::new());
        }

        Ok(Vec::new())
    }
}
