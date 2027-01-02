use async_trait::async_trait;
use serde::Deserialize;
use uuid::Uuid;
use wddp_core::orchestrator::SearchProvider;
use wddp_network::SafeHttpClient;
use wddp_protocol::{
    NormalizedMetadata, ProviderInfo, ResultAvailability, ResultLinks, ScoreInfo, SearchQuery,
    SearchResult, PROTOCOL_VERSION,
};

pub struct LibreTextsProvider {
    client: SafeHttpClient,
}

impl LibreTextsProvider {
    pub fn new(client: SafeHttpClient) -> Self {
        Self { client }
    }
}

#[derive(Debug, Deserialize)]
struct LibreCommonsResponse {
    #[serde(default)]
    results: Vec<LibreCommonsBook>,
}

#[derive(Debug, Deserialize)]
struct LibreCommonsBook {
    title: Option<String>,
    author: Option<String>,
    links: Option<LibreCommonsLinks>,
}

#[allow(dead_code)]
#[derive(Debug, Deserialize)]
struct LibreCommonsLinks {
    online: Option<String>,
    pdf: Option<String>,
}

#[async_trait]
impl SearchProvider for LibreTextsProvider {
    fn id(&self) -> &str {
        "libretexts"
    }

    fn name(&self) -> &str {
        "LibreTexts"
    }

    fn media_types(&self) -> Vec<String> {
        vec!["ebook".to_string()]
    }

    fn has_magnets(&self) -> bool {
        false
    }

    async fn search(&self, query: &SearchQuery) -> Result<Vec<SearchResult>, String> {
        let encoded_q = urlencoding::encode(&query.text);
        let url = format!(
            "https://commons.libretexts.org/api/v1/search/books-v2?searchQuery={}&limit=10&page=1",
            encoded_q
        );

        let resp = self
            .client
            .get_public(&url)
            .await
            .map_err(|e| e.to_string())?;

        let data: LibreCommonsResponse = resp.json().await.map_err(|e| e.to_string())?;
        let mut results = Vec::new();

        for book in data.results {
            let title = match book.title {
                Some(t) if !t.trim().is_empty() => t,
                _ => continue,
            };

            let source_page = book.links.as_ref().and_then(|l| l.online.clone());

            results.push(SearchResult {
                id: format!("wddp_lt_{}", Uuid::new_v4().simple()),
                protocol: PROTOCOL_VERSION.to_string(),
                metadata: NormalizedMetadata {
                    title,
                    author: book.author.unwrap_or_default(),
                    narrator: None,
                    series: None,
                    series_number: None,
                    year: None,
                    format: Some("pdf".to_string()),
                    filesize_bytes: None,
                    filesize_display: None,
                    language: Some("English".to_string()),
                    isbn: None,
                    publisher: Some("LibreTexts OER".to_string()),
                    abridged: Some(false),
                    bitrate: None,
                },
                provider: ProviderInfo {
                    id: "libretexts".to_string(),
                    name: "LibreTexts".to_string(),
                    media_type: "ebook".to_string(),
                },
                links: ResultLinks {
                    source_page,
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
