use async_trait::async_trait;
use serde::Deserialize;
use uuid::Uuid;
use wddp_core::orchestrator::SearchProvider;
use wddp_network::SafeHttpClient;
use wddp_protocol::{
    NormalizedMetadata, ProviderInfo, ResultAvailability, ResultLinks, ScoreInfo, SearchQuery,
    SearchResult, PROTOCOL_VERSION,
};

pub struct OpenStaxProvider {
    client: SafeHttpClient,
}

impl OpenStaxProvider {
    pub fn new(client: SafeHttpClient) -> Self {
        Self { client }
    }
}

#[derive(Debug, Deserialize)]
struct OpenStaxResponse {
    #[serde(default)]
    items: Vec<OpenStaxBook>,
}

#[derive(Debug, Deserialize)]
struct OpenStaxBook {
    title: Option<String>,
    #[serde(default)]
    authors: Vec<OpenStaxAuthorWrapper>,
    publish_date: Option<String>,
    cover_url: Option<String>,
    meta: Option<OpenStaxMeta>,
}

#[derive(Debug, Deserialize)]
struct OpenStaxAuthorWrapper {
    value: Option<OpenStaxAuthorValue>,
}

#[derive(Debug, Deserialize)]
struct OpenStaxAuthorValue {
    name: Option<String>,
}

#[derive(Debug, Deserialize)]
struct OpenStaxMeta {
    html_url: Option<String>,
}

#[async_trait]
impl SearchProvider for OpenStaxProvider {
    fn id(&self) -> &str {
        "openstax"
    }

    fn name(&self) -> &str {
        "OpenStax"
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
            "https://openstax.org/api/v2/pages/?type=books.Book&fields=title,authors(value(name)),publish_date,cover_url,pdf_url,meta(html_url)&search={}",
            encoded_q
        );

        let resp = self
            .client
            .get_public(&url)
            .await
            .map_err(|e| e.to_string())?;

        let data: OpenStaxResponse = resp.json().await.map_err(|e| e.to_string())?;
        let mut results = Vec::new();

        for book in data.items {
            let title = match book.title {
                Some(t) if !t.trim().is_empty() => t,
                _ => continue,
            };

            let authors = book
                .authors
                .iter()
                .filter_map(|a| a.value.as_ref().and_then(|v| v.name.clone()))
                .collect::<Vec<_>>()
                .join(", ");

            let year = book
                .publish_date
                .as_deref()
                .and_then(|p| p.get(0..4).and_then(|y| y.parse::<u32>().ok()));

            let source_page = book.meta.and_then(|m| m.html_url);

            results.push(SearchResult {
                id: format!("wddp_os_{}", Uuid::new_v4().simple()),
                protocol: PROTOCOL_VERSION.to_string(),
                metadata: NormalizedMetadata {
                    title,
                    author: authors,
                    narrator: None,
                    series: None,
                    series_number: None,
                    year,
                    format: Some("pdf".to_string()),
                    filesize_bytes: None,
                    filesize_display: None,
                    language: Some("English".to_string()),
                    isbn: None,
                    publisher: Some("OpenStax College".to_string()),
                    abridged: Some(false),
                    bitrate: None,
                },
                provider: ProviderInfo {
                    id: "openstax".to_string(),
                    name: "OpenStax".to_string(),
                    media_type: "ebook".to_string(),
                },
                links: ResultLinks {
                    source_page,
                    cover_url: book.cover_url,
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
