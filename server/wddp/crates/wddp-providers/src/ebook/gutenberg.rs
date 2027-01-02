use async_trait::async_trait;
use serde::Deserialize;
use std::collections::HashMap;
use uuid::Uuid;
use wddp_core::orchestrator::SearchProvider;
use wddp_network::SafeHttpClient;
use wddp_protocol::{
    NormalizedMetadata, ProviderInfo, ResultAvailability, ResultLinks, ScoreInfo, SearchQuery,
    SearchResult, PROTOCOL_VERSION,
};

pub struct GutenbergProvider {
    client: SafeHttpClient,
}

impl GutenbergProvider {
    pub fn new(client: SafeHttpClient) -> Self {
        Self { client }
    }
}

#[derive(Debug, Deserialize)]
struct GutendexResponse {
    #[serde(default)]
    results: Vec<GutendexBook>,
}

#[derive(Debug, Deserialize)]
struct GutendexBook {
    title: String,
    #[serde(default)]
    authors: Vec<GutendexAuthor>,
    #[serde(default)]
    formats: HashMap<String, String>,
    #[serde(default)]
    languages: Vec<String>,
}

#[allow(dead_code)]
#[derive(Debug, Deserialize)]
struct GutendexAuthor {
    name: String,
    birth_year: Option<u32>,
    death_year: Option<u32>,
}

#[async_trait]
impl SearchProvider for GutenbergProvider {
    fn id(&self) -> &str {
        "gutenberg"
    }

    fn name(&self) -> &str {
        "Project Gutenberg"
    }

    fn media_types(&self) -> Vec<String> {
        vec!["ebook".to_string()]
    }

    fn has_magnets(&self) -> bool {
        false
    }

    async fn search(&self, query: &SearchQuery) -> Result<Vec<SearchResult>, String> {
        let encoded_q = urlencoding::encode(&query.text);
        let api_url = format!("https://gutendex.com/books/?search={}", encoded_q);

        let resp = self
            .client
            .get_public(&api_url)
            .await
            .map_err(|e| e.to_string())?;

        let data: GutendexResponse = resp.json().await.map_err(|e| e.to_string())?;

        let mut results = Vec::new();
        for book in data.results {
            let author_name = book
                .authors
                .iter()
                .map(|a| a.name.clone())
                .collect::<Vec<_>>()
                .join(", ");

            let cover_url = book.formats.get("image/jpeg").cloned();
            let source_page = book.formats.get("text/html").cloned();

            let format = if book.formats.contains_key("application/epub+zip") {
                Some("epub".to_string())
            } else if book.formats.contains_key("application/x-mobipocket-ebook") {
                Some("mobi".to_string())
            } else if book.formats.contains_key("text/plain") {
                Some("txt".to_string())
            } else {
                Some("html".to_string())
            };

            results.push(SearchResult {
                id: format!("wddp_gb_{}", Uuid::new_v4().simple()),
                protocol: PROTOCOL_VERSION.to_string(),
                metadata: NormalizedMetadata {
                    title: book.title,
                    author: author_name,
                    narrator: None,
                    series: None,
                    series_number: None,
                    year: None,
                    format,
                    filesize_bytes: None,
                    filesize_display: None,
                    language: book.languages.first().cloned(),
                    isbn: None,
                    publisher: Some("Project Gutenberg".to_string()),
                    abridged: Some(false),
                    bitrate: None,
                },
                provider: ProviderInfo {
                    id: "gutenberg".to_string(),
                    name: "Project Gutenberg".to_string(),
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
