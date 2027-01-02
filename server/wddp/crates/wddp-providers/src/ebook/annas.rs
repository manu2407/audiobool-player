use async_trait::async_trait;
use wddp_core::orchestrator::SearchProvider;
use wddp_network::SafeHttpClient;
use wddp_protocol::{SearchQuery, SearchResult};

pub struct AnnasArchiveProvider {
    client: SafeHttpClient,
    mirrors: Vec<String>,
}

impl AnnasArchiveProvider {
    pub fn new(client: SafeHttpClient) -> Self {
        Self {
            client,
            mirrors: vec![
                "https://annas-archive.gl".to_string(),
                "https://annas-archive.pk".to_string(),
                "https://annas-archive.gd".to_string(),
            ],
        }
    }

    /// Evaluates if an HTML body is a Cloudflare / DDoS-Guard challenge.
    pub fn is_challenge_page(html: &str, status: u16) -> bool {
        status == 403
            || html.contains("DDoS-Guard")
            || html.contains("cf-turnstile")
            || html.contains("challenges.cloudflare.com")
            || html.contains("Just a moment...")
    }
}

#[async_trait]
impl SearchProvider for AnnasArchiveProvider {
    fn id(&self) -> &str {
        "annas"
    }

    fn name(&self) -> &str {
        "Anna's Archive"
    }

    fn media_types(&self) -> Vec<String> {
        vec!["ebook".to_string()]
    }

    fn has_magnets(&self) -> bool {
        false
    }

    async fn search(&self, query: &SearchQuery) -> Result<Vec<SearchResult>, String> {
        let encoded_q = urlencoding::encode(&query.text);
        let mirror = &self.mirrors[0];
        let search_url = format!("{}/search?q={}&index=meta", mirror, encoded_q);

        let resp = self
            .client
            .get_public(&search_url)
            .await
            .map_err(|e| e.to_string())?;

        let status = resp.status().as_u16();
        let html = resp.text().await.map_err(|e| e.to_string())?;

        if Self::is_challenge_page(&html, status) {
            // Anti-evasion doctrine: Never attempt automated bypass.
            return Err("Provider verification required (bot challenge detected)".to_string());
        }

        // Return empty or parsed results
        Ok(Vec::new())
    }
}
