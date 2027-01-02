use async_trait::async_trait;
use serde::Deserialize;
use uuid::Uuid;
use wddp_core::orchestrator::SearchProvider;
use wddp_network::SafeHttpClient;
use wddp_protocol::{
    NormalizedMetadata, ProviderInfo, ResultAvailability, ResultLinks, ScoreInfo, SearchQuery,
    SearchResult, PROTOCOL_VERSION,
};

pub struct MemoryOfTheWorldProvider {
    client: SafeHttpClient,
}

impl MemoryOfTheWorldProvider {
    pub fn new(client: SafeHttpClient) -> Self {
        Self { client }
    }
}

#[derive(Debug, Deserialize)]
struct MotwResponse {
    #[serde(default)]
    _items: Vec<MotwItem>,
}

#[derive(Debug, Deserialize)]
struct MotwItem {
    title: Option<String>,
    #[serde(default)]
    authors: Vec<String>,
    pubdate: Option<serde_json::Value>,
    library_url: Option<String>,
    cover_url: Option<String>,
    #[serde(default)]
    formats: Vec<MotwFormat>,
}

#[derive(Debug, Deserialize)]
struct MotwFormat {
    format: Option<String>,
    size: Option<u64>,
}

#[async_trait]
impl SearchProvider for MemoryOfTheWorldProvider {
    fn id(&self) -> &str {
        "memoryoftheworld"
    }

    fn name(&self) -> &str {
        "Memory of the World"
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
            "https://library.memoryoftheworld.org/search?q={}",
            encoded_q
        );

        let resp = self
            .client
            .get_public(&url)
            .await
            .map_err(|e| e.to_string())?;

        let data: MotwResponse = resp.json().await.map_err(|e| e.to_string())?;
        let mut results = Vec::new();

        for item in data._items.into_iter().take(10) {
            let title = match item.title {
                Some(t) if !t.trim().is_empty() => t,
                _ => continue,
            };

            let author = item.authors.join(", ");
            let year = item
                .pubdate
                .as_ref()
                .and_then(|v| v.as_str().or_else(|| v.as_u64().map(|_| "")))
                .and_then(|s| s.get(0..4).and_then(|y| y.parse::<u32>().ok()));

            let preferred_format = item
                .formats
                .iter()
                .find(|f| {
                    if let Some(ref fmt) = f.format {
                        matches!(fmt.to_lowercase().as_str(), "epub" | "pdf" | "mobi")
                    } else {
                        false
                    }
                })
                .or_else(|| item.formats.first());

            let (format, size) = match preferred_format {
                Some(f) => (f.format.clone(), f.size),
                None => (Some("epub".to_string()), None),
            };

            let base = "https://library.memoryoftheworld.org";
            let cover_url = item
                .cover_url
                .map(|c| format!("{}{}", base, c));

            let source_page = item.library_url.map(|u| format!("{}{}", base, u));

            results.push(SearchResult {
                id: format!("wddp_motw_{}", Uuid::new_v4().simple()),
                protocol: PROTOCOL_VERSION.to_string(),
                metadata: NormalizedMetadata {
                    title,
                    author,
                    narrator: None,
                    series: None,
                    series_number: None,
                    year,
                    format,
                    filesize_bytes: size,
                    filesize_display: None,
                    language: None,
                    isbn: None,
                    publisher: Some("Memory of the World".to_string()),
                    abridged: Some(false),
                    bitrate: None,
                },
                provider: ProviderInfo {
                    id: "memoryoftheworld".to_string(),
                    name: "Memory of the World".to_string(),
                    media_type: "ebook".to_string(),
                },
                links: ResultLinks {
                    source_page,
                    cover_url,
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
