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

static ARTICLE_SPLIT: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r#"(?i)<article\b(?=[^>]*\b(?:id="post-|class="(?:col_item|entry-card)))"#).unwrap()
});
static ARTICLE_TITLE_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r#"(?i)<h2[^>]*><a href="([^"]+)"[^>]*>([\s\S]*?)</a></h2>"#).unwrap()
});
static ARTICLE_COVER_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r#"(?i)<img[^>]*?\b(?:data-src|src)="([^"]+)""#).unwrap()
});

pub struct AudiobooksBeeProvider {
    client: SafeHttpClient,
}

impl AudiobooksBeeProvider {
    pub fn new(client: SafeHttpClient) -> Self {
        Self { client }
    }
}

#[async_trait]
impl SearchProvider for AudiobooksBeeProvider {
    fn id(&self) -> &str {
        "audiobooksbee"
    }

    fn name(&self) -> &str {
        "AudiobooksBee"
    }

    fn media_types(&self) -> Vec<String> {
        vec!["audiobook".to_string()]
    }

    fn has_magnets(&self) -> bool {
        false
    }

    async fn search(&self, query: &SearchQuery) -> Result<Vec<SearchResult>, String> {
        let encoded_q = urlencoding::encode(&query.text);
        let url = format!("https://audiobooksbee.com/?s={}", encoded_q);

        let resp = self
            .client
            .get_public(&url)
            .await
            .map_err(|e| e.to_string())?;

        let html = resp.text().await.map_err(|e| e.to_string())?;
        let blocks: Vec<&str> = ARTICLE_SPLIT.split(&html).skip(1).collect();
        let mut results = Vec::new();

        for block in blocks.into_iter().take(15) {
            if let Some(t_match) = ARTICLE_TITLE_RE.captures(block) {
                let href = t_match[1].to_string();
                let full_title = strip_tags(&t_match[2]);
                if full_title.is_empty() {
                    continue;
                }

                // Split "<Title> By <Author>"
                let (title, author) = if let Some(idx) = full_title.to_lowercase().find(" by ") {
                    let (t, a) = full_title.split_at(idx);
                    (t.trim().to_string(), a[4..].trim().to_string())
                } else {
                    (full_title, String::new())
                };

                let cover = ARTICLE_COVER_RE.captures(block).map(|c| c[1].to_string());

                results.push(SearchResult {
                    id: format!("wddp_bee_{}", Uuid::new_v4().simple()),
                    protocol: PROTOCOL_VERSION.to_string(),
                    metadata: NormalizedMetadata {
                        title,
                        author,
                        narrator: None,
                        series: None,
                        series_number: None,
                        year: None,
                        format: Some("mp3".to_string()),
                        filesize_bytes: None,
                        filesize_display: None,
                        language: Some("English".to_string()),
                        isbn: None,
                        publisher: Some("AudiobooksBee".to_string()),
                        abridged: Some(false),
                        bitrate: None,
                    },
                    provider: ProviderInfo {
                        id: "audiobooksbee".to_string(),
                        name: "AudiobooksBee".to_string(),
                        media_type: "audiobook".to_string(),
                    },
                    links: ResultLinks {
                        source_page: Some(href),
                        cover_url: cover,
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
        }

        Ok(results)
    }
}
