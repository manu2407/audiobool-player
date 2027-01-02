use crate::common::html::strip_tags;
use async_trait::async_trait;
use regex::Regex;
use std::sync::LazyLock;
use uuid::Uuid;
use wddp_core::orchestrator::SearchProvider;
use wddp_network::SafeHttpClient;
use wddp_protocol::{
    NormalizedMetadata, ProviderInfo, ResultAvailability, ResultLinks, ScoreInfo, SearchQuery,
    SearchResult, PROTOCOL_VERSION,
};

static ROYAL_ROW_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r#"(?s)<tr[^>]*>\s*<td[^>]*><a href="(/book/[^"]+)"[^>]*>([^<]+)</a></td>\s*<td[^>]*>([^<]*)</td>"#).unwrap()
});

pub struct RoyalLibProvider {
    client: SafeHttpClient,
}

impl RoyalLibProvider {
    pub fn new(client: SafeHttpClient) -> Self {
        Self { client }
    }
}

#[async_trait]
impl SearchProvider for RoyalLibProvider {
    fn id(&self) -> &str {
        "royallib"
    }

    fn name(&self) -> &str {
        "RoyalLib"
    }

    fn media_types(&self) -> Vec<String> {
        vec!["ebook".to_string()]
    }

    fn has_magnets(&self) -> bool {
        false
    }

    async fn search(&self, query: &SearchQuery) -> Result<Vec<SearchResult>, String> {
        let encoded_q = urlencoding::encode(&query.text);
        let url = format!("https://royallib.com/search/?q={}", encoded_q);

        let resp = self
            .client
            .get_public(&url)
            .await
            .map_err(|e| e.to_string())?;

        let html = resp.text().await.map_err(|e| e.to_string())?;
        let mut results = Vec::new();

        for cap in ROYAL_ROW_RE.captures_iter(&html).take(15) {
            let path = &cap[1];
            let title = strip_tags(&cap[2]);
            let author = strip_tags(&cap[3]);

            if title.is_empty() {
                continue;
            }

            let source_page = format!("https://royallib.com{}", path);

            results.push(SearchResult {
                id: format!("wddp_rl_{}", Uuid::new_v4().simple()),
                protocol: PROTOCOL_VERSION.to_string(),
                metadata: NormalizedMetadata {
                    title,
                    author,
                    narrator: None,
                    series: None,
                    series_number: None,
                    year: None,
                    format: Some("fb2".to_string()),
                    filesize_bytes: None,
                    filesize_display: None,
                    language: Some("Russian".to_string()),
                    isbn: None,
                    publisher: Some("RoyalLib".to_string()),
                    abridged: Some(false),
                    bitrate: None,
                },
                provider: ProviderInfo {
                    id: "royallib".to_string(),
                    name: "RoyalLib".to_string(),
                    media_type: "ebook".to_string(),
                },
                links: ResultLinks {
                    source_page: Some(source_page),
                    cover_url: None,
                    magnet_uri: None,
                    direct_url: None,
                },
                availability: ResultAvailability {
                    source_page: true,
                    magnet: false,
                },
                score: ScoreInfo {
                    relevance_band: 0,
                    confidence_score: 0.0,
                },
            });
        }

        Ok(results)
    }
}
