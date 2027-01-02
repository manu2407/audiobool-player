use crate::common::html::strip_tags;
use async_trait::async_trait;
use regex::Regex;
use std::sync::LazyLock;
use uuid::Uuid;
use wddp_core::normalize::parse_filesize_bytes;
use wddp_core::orchestrator::SearchProvider;
use wddp_network::SafeHttpClient;
use wddp_protocol::{
    NormalizedMetadata, ProviderInfo, ResultAvailability, ResultLinks, ScoreInfo, SearchQuery,
    SearchResult, PROTOCOL_VERSION,
};

static ROW_SPLIT: LazyLock<Regex> = LazyLock::new(|| Regex::new(r#"(?i)<tr[^>]*>"#).unwrap());
static CELL_SPLIT: LazyLock<Regex> = LazyLock::new(|| Regex::new(r#"(?i)<td[^>]*>"#).unwrap());

pub struct LibgenProvider {
    client: SafeHttpClient,
    mirrors: Vec<String>,
}

impl LibgenProvider {
    pub fn new(client: SafeHttpClient) -> Self {
        Self {
            client,
            mirrors: vec![
                "https://libgen.li".to_string(),
                "https://libgen.bz".to_string(),
                "https://libgen.gl".to_string(),
            ],
        }
    }
}

#[async_trait]
impl SearchProvider for LibgenProvider {
    fn id(&self) -> &str {
        "libgen"
    }

    fn name(&self) -> &str {
        "Library Genesis"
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

        // Format search query matching RaveBSD:
        // ?req={q}&columns[]=t&columns[]=a&res=50&covers=1
        let search_url = format!(
            "{}/index.php?req={}&columns%5B%5D=t&columns%5B%5D=a&res=50&covers=1",
            mirror, encoded_q
        );

        let resp = self
            .client
            .get_public(&search_url)
            .await
            .map_err(|e| e.to_string())?;

        let html = resp.text().await.map_err(|e| e.to_string())?;
        let rows: Vec<&str> = ROW_SPLIT.split(&html).skip(1).collect();
        let mut results = Vec::new();

        for row in rows {
            let cells: Vec<&str> = CELL_SPLIT.split(row).skip(1).collect();
            if cells.len() < 8 {
                continue;
            }

            let title_raw = strip_tags(cells.get(2).unwrap_or(&""));
            let author_raw = strip_tags(cells.get(1).unwrap_or(&""));
            let publisher_raw = strip_tags(cells.get(3).unwrap_or(&""));
            let year_str = strip_tags(cells.get(4).unwrap_or(&""));
            let year = year_str.parse::<u32>().ok();
            let lang = strip_tags(cells.get(6).unwrap_or(&""));
            let size_raw = strip_tags(cells.get(7).unwrap_or(&""));
            let format_raw = strip_tags(cells.get(8).unwrap_or(&"")).to_lowercase();

            if title_raw.is_empty() {
                continue;
            }

            let (size_val, size_unit) = {
                let parts: Vec<&str> = size_raw.split_whitespace().collect();
                (
                    parts.get(0).copied().unwrap_or("0"),
                    parts.get(1).copied().unwrap_or("k"),
                )
            };
            let filesize_bytes = parse_filesize_bytes(size_val, size_unit);

            results.push(SearchResult {
                id: format!("wddp_lg_{}", Uuid::new_v4().simple()),
                protocol: PROTOCOL_VERSION.to_string(),
                metadata: NormalizedMetadata {
                    title: title_raw,
                    author: author_raw,
                    narrator: None,
                    series: None,
                    series_number: None,
                    year,
                    format: Some(format_raw),
                    filesize_bytes: Some(filesize_bytes),
                    filesize_display: Some(size_raw),
                    language: Some(lang),
                    isbn: None,
                    publisher: Some(publisher_raw),
                    abridged: Some(false),
                    bitrate: None,
                },
                provider: ProviderInfo {
                    id: "libgen".to_string(),
                    name: "Library Genesis".to_string(),
                    media_type: "ebook".to_string(),
                },
                links: ResultLinks {
                    source_page: Some(mirror.clone()),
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
