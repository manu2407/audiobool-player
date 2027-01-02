use async_trait::async_trait;
use serde::Deserialize;
use uuid::Uuid;
use wddp_core::orchestrator::SearchProvider;
use wddp_network::SafeHttpClient;
use wddp_protocol::{
    NormalizedMetadata, ProviderInfo, ResultAvailability, ResultLinks, ScoreInfo, SearchQuery,
    SearchResult, PROTOCOL_VERSION,
};

pub struct LibriVoxProvider {
    client: SafeHttpClient,
}

impl LibriVoxProvider {
    pub fn new(client: SafeHttpClient) -> Self {
        Self { client }
    }
}

#[derive(Debug, Deserialize)]
struct LibriVoxResponse {
    #[serde(default)]
    books: Vec<LibriVoxBook>,
}

#[allow(dead_code)]
#[derive(Debug, Deserialize)]
struct LibriVoxBook {
    title: String,
    #[serde(default)]
    description: Option<String>,
    #[serde(default)]
    authors: Vec<LibriVoxAuthor>,
    #[serde(default)]
    url_librivox: Option<String>,
    #[serde(default)]
    url_zip_file: Option<String>,
    #[serde(default)]
    totaltime: Option<String>,
    #[serde(default)]
    language: Option<String>,
}

#[derive(Debug, Deserialize)]
struct LibriVoxAuthor {
    first_name: Option<String>,
    last_name: Option<String>,
}

#[async_trait]
impl SearchProvider for LibriVoxProvider {
    fn id(&self) -> &str {
        "librivox"
    }

    fn name(&self) -> &str {
        "LibriVox"
    }

    fn media_types(&self) -> Vec<String> {
        vec!["audiobook".to_string()]
    }

    fn has_magnets(&self) -> bool {
        false
    }

    async fn search(&self, query: &SearchQuery) -> Result<Vec<SearchResult>, String> {
        let encoded_q = urlencoding::encode(&query.text);
        let api_url = format!(
            "https://librivox.org/api/feed/audiobooks/?format=json&title={}",
            encoded_q
        );

        let resp = self
            .client
            .get_public(&api_url)
            .await
            .map_err(|e| e.to_string())?;

        let data: LibriVoxResponse = resp.json().await.map_err(|e| e.to_string())?;

        let mut results = Vec::new();
        for book in data.books {
            let author_name = book
                .authors
                .iter()
                .map(|a| {
                    format!(
                        "{} {}",
                        a.first_name.as_deref().unwrap_or(""),
                        a.last_name.as_deref().unwrap_or("")
                    )
                    .trim()
                    .to_string()
                })
                .collect::<Vec<_>>()
                .join(", ");

            results.push(SearchResult {
                id: format!("wddp_lv_{}", Uuid::new_v4().simple()),
                protocol: PROTOCOL_VERSION.to_string(),
                metadata: NormalizedMetadata {
                    title: book.title,
                    author: author_name,
                    narrator: None,
                    series: None,
                    series_number: None,
                    year: None,
                    format: Some("mp3".to_string()),
                    filesize_bytes: None,
                    filesize_display: None,
                    language: book.language,
                    isbn: None,
                    publisher: Some("LibriVox Public Domain".to_string()),
                    abridged: Some(false),
                    bitrate: Some("64 kbps".to_string()),
                },
                provider: ProviderInfo {
                    id: "librivox".to_string(),
                    name: "LibriVox".to_string(),
                    media_type: "audiobook".to_string(),
                },
                links: ResultLinks {
                    source_page: book.url_librivox,
                    cover_url: None,
                    magnet_uri: None,
                    direct_url: book.url_zip_file,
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
