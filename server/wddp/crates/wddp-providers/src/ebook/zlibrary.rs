use async_trait::async_trait;
use wddp_core::orchestrator::SearchProvider;
use wddp_network::SafeHttpClient;
use wddp_protocol::{SearchQuery, SearchResult};

pub struct ZLibraryProvider {
    _client: SafeHttpClient,
    configured: bool,
}

impl ZLibraryProvider {
    pub fn new(client: SafeHttpClient, configured: bool) -> Self {
        Self {
            _client: client,
            configured,
        }
    }
}

#[async_trait]
impl SearchProvider for ZLibraryProvider {
    fn id(&self) -> &str {
        "zlibrary"
    }

    fn name(&self) -> &str {
        "Z-Library"
    }

    fn media_types(&self) -> Vec<String> {
        vec!["ebook".to_string()]
    }

    fn has_magnets(&self) -> bool {
        false
    }

    async fn search(&self, _query: &SearchQuery) -> Result<Vec<SearchResult>, String> {
        if !self.configured {
            // Configurable provider policy: disabled unless personal credentials configured
            return Ok(Vec::new());
        }

        // Configured queries use personal eapi endpoint
        Ok(Vec::new())
    }
}
