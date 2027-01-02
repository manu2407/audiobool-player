use crate::common::html::strip_tags;
use async_trait::async_trait;
use regex::Regex;
use std::collections::hash_map::DefaultHasher;
use std::hash::{Hash, Hasher};
use std::sync::LazyLock;
use tracing::warn;
use wddp_core::orchestrator::SearchProvider;
use wddp_network::SafeHttpClient;
use wddp_protocol::{
    NormalizedMetadata, ProviderInfo, ResultAvailability, ResultLinks, ScoreInfo, SearchQuery,
    SearchResult, PROTOCOL_VERSION,
};

static POST_SPLIT: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r#"(?i)<div class=['"]post['"]"#).unwrap());
static TITLE_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r#"(?i)<div class=['"]postTitle['"]>\s*<h2>\s*<a href="([^"]+)"[^>]*>([\s\S]*?)</a>"#)
        .unwrap()
});
static COVER_RE: LazyLock<Regex> = LazyLock::new(|| Regex::new(r#"(?i)<img src="([^"]+)""#).unwrap());
static HASH_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r#"(?i)Info Hash:</td>\s*<td>([a-fA-F0-9]{40})</td>"#).unwrap()
});
static ANNOUNCE_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r#"(?i)Announce URL:</td>\s*<td[^>]*>([^<]+)</td>"#).unwrap()
});
static TRACKER_RE: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r#"(?i)Tracker:</td>\s*<td>([^<]+)</td>"#).unwrap());
static NARRATOR_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r#"(?i)<span class=['"]narrator['"][^>]*>([^<]+)</span>"#).unwrap()
});
static AUTHOR_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r#"(?i)<span class=['"]author['"][^>]*>([^<]+)</span>"#).unwrap()
});
static FORMAT_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r#"(?i)class=['"]format['"][^>]*>([^<]+)<"#).unwrap()
});
static SIZE_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r#"(?i)(?:File Size|Size):</td>\s*<td[^>]*>([\s\S]*?)</td>"#).unwrap()
});
static BAN_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r#"(?i)you (?:have been|are) banned|too many requests|rate.?limit(?:ed)?|flood control|access denied|just a moment|checking your browser"#).unwrap()
});
static LIST_FORMAT_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r#"(?i)Format:\s*<span[^>]*>([^<]+)</span>"#).unwrap()
});
static LIST_SIZE_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r#"(?i)File Size:\s*<span[^>]*>([\d\.]+)\s*</span>\s*([a-zA-Z]+)"#).unwrap()
});
static LIST_LANG_RE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r#"(?i)Language:\s*([^<]+)<"#).unwrap()
});

pub struct AudiobookBayProvider {
    client: SafeHttpClient,
    mirrors: Vec<String>,
}

#[derive(Debug, Clone)]
pub struct AbbDetail {
    pub magnet_uri: String,
    pub info_hash: String,
    pub trackers: Vec<String>,
    pub author: Option<String>,
    pub narrator: Option<String>,
    pub format: Option<String>,
    pub filesize_display: Option<String>,
}

impl AudiobookBayProvider {
    pub fn new(client: SafeHttpClient) -> Self {
        let mirrors = if let Ok(val) = std::env::var("AUDIOBOOKBAY_MIRRORS") {
            let list: Vec<String> = val
                .split(',')
                .map(|s| s.trim().to_string())
                .filter(|s| !s.is_empty())
                .collect();
            if list.is_empty() {
                vec!["https://audiobookbay.lu".to_string()]
            } else {
                list
            }
        } else {
            vec!["https://audiobookbay.lu".to_string()]
        };
        Self { client, mirrors }
    }

    /// Parses search listing HTML into basic results.
    pub fn parse_search_html(html: &str, base_url: &str) -> Vec<ParsedAbbItem> {
        let mut results = Vec::new();
        let blocks: Vec<&str> = POST_SPLIT.split(html).skip(1).collect();

        for block in blocks {
            if let Some(t_match) = TITLE_RE.captures(block) {
                let mut href = t_match[1].to_string();
                if href.starts_with('/') {
                    href = format!("{}{}", base_url, href);
                }
                let raw_title = strip_tags(&t_match[2]);
                if raw_title.is_empty() {
                    continue;
                }

                let cover = COVER_RE.captures(block).map(|c| {
                    let src = c[1].to_string();
                    if src.starts_with("//") {
                        format!("https:{src}")
                    } else if src.starts_with('/') {
                        format!("{base_url}{src}")
                    } else {
                        src
                    }
                });

                let format = LIST_FORMAT_RE.captures(block).map(|c| c[1].trim().to_lowercase());
                let (filesize_display, filesize_bytes) = if let Some(c) = LIST_SIZE_RE.captures(block) {
                    let val = c[1].trim();
                    let raw_unit = c[2].trim();
                    let clean_unit = raw_unit.replace("Bs", "B").replace("bs", "B");
                    let disp = format!("{val} {clean_unit}");
                    let bytes = wddp_core::parse_filesize_bytes(val, &clean_unit);
                    (Some(disp), if bytes > 0 { Some(bytes) } else { None })
                } else {
                    (None, None)
                };
                let language = LIST_LANG_RE.captures(block).map(|c| c[1].trim().to_string());

                results.push(ParsedAbbItem {
                    title: raw_title,
                    detail_url: href,
                    cover_url: cover,
                    format,
                    filesize_display,
                    filesize_bytes,
                    language,
                });
            }
        }

        results
    }

    pub fn is_banned_or_challenged(html: &str) -> bool {
        // If the HTML contains valid search posts or post content / info hash, it's not a ban/challenge page.
        if POST_SPLIT.is_match(html) || HASH_RE.is_match(html) {
            return false;
        }
        BAN_RE.is_match(html)
    }

    /// Extracts Info Hash, announce trackers, and builds standard magnet URI.
    pub fn extract_magnet(html: &str, title: &str) -> Option<(String, String, Vec<String>)> {
        let hash = HASH_RE.captures(html)?[1].to_string();

        let mut trackers = Vec::new();
        if let Some(ann) = ANNOUNCE_RE.captures(html) {
            trackers.push(ann[1].trim().to_string());
        }
        for tr in TRACKER_RE.captures_iter(html) {
            let t = tr[1].trim().to_string();
            if !trackers.contains(&t) {
                trackers.push(t);
            }
        }

        let encoded_title = urlencoding::encode(title);
        let mut magnet = format!("magnet:?xt=urn:btih:{}&dn={}", hash, encoded_title);
        for tr in &trackers {
            magnet.push_str(&format!("&tr={}", urlencoding::encode(tr)));
        }

        Some((magnet, hash, trackers))
    }

    /// Parses a detail page into a full magnet + metadata record.
    pub fn parse_detail_html(html: &str, title: &str) -> Option<AbbDetail> {
        let (magnet_uri, info_hash, trackers) = Self::extract_magnet(html, title)?;
        let author = AUTHOR_RE.captures(html).map(|c| strip_tags(&c[1]));
        let narrator = NARRATOR_RE.captures(html).map(|c| strip_tags(&c[1]));
        let format = FORMAT_RE
            .captures(html)
            .map(|c| strip_tags(&c[1]).to_lowercase());
        let filesize_display = SIZE_RE.captures(html).map(|c| {
            strip_tags(&c[1])
                .replace("MBs", "MB")
                .replace("GBs", "GB")
                .replace("KBs", "KB")
        });
        Some(AbbDetail {
            magnet_uri,
            info_hash,
            trackers,
            author,
            narrator,
            format,
            filesize_display,
        })
    }

    /// Fetch a detail page on demand (one request per user click).
    pub async fn resolve_detail(&self, detail_url: &str, title: &str) -> Result<AbbDetail, String> {
        let resp = self
            .client
            .get_public(detail_url)
            .await
            .map_err(|e| e.to_string())?;
        let html = resp.text().await.map_err(|e| e.to_string())?;
        if Self::is_banned_or_challenged(&html) {
            warn!(url = %detail_url, "AudiobookBay detail returned anti-bot challenge");
            self.client
                .circuit_breaker()
                .note_bot_challenge("audiobookbay.lu")
                .await;
            return Err("AudiobookBay rate limit or anti-bot challenge".to_string());
        }
        Self::parse_detail_html(&html, title)
            .ok_or_else(|| "No magnet found on AudiobookBay detail page".to_string())
    }
}

pub struct ParsedAbbItem {
    pub title: String,
    pub detail_url: String,
    pub cover_url: Option<String>,
    pub format: Option<String>,
    pub filesize_display: Option<String>,
    pub filesize_bytes: Option<u64>,
    pub language: Option<String>,
}

#[async_trait]
impl SearchProvider for AudiobookBayProvider {
    fn id(&self) -> &str {
        "audiobookbay"
    }

    fn name(&self) -> &str {
        "AudiobookBay"
    }

    fn media_types(&self) -> Vec<String> {
        vec!["audiobook".to_string()]
    }

    fn has_magnets(&self) -> bool {
        true
    }

    /// Listing-only search: one HTTP request, no per-result detail fetches.
    /// Magnets are resolved on demand by `resolve_detail` when the user clicks.
    async fn search(&self, query: &SearchQuery) -> Result<Vec<SearchResult>, String> {
        let encoded_q = urlencoding::encode(&query.text);
        let mut last_err = String::from("AudiobookBay unavailable");

        for mirror in &self.mirrors {
            let search_url = format!("{}/?s={}&cat=undefined%2Cundefined", mirror, encoded_q);
            let resp = match self.client.get_public(&search_url).await {
                Ok(r) => r,
                Err(e) => {
                    last_err = e.to_string();
                    continue;
                }
            };
            let html = match resp.text().await {
                Ok(h) => h,
                Err(e) => {
                    last_err = e.to_string();
                    continue;
                }
            };
            if Self::is_banned_or_challenged(&html) {
                warn!(mirror = %mirror, "AudiobookBay returned anti-bot / rate-limit challenge");
                last_err = "Rate limit or anti-bot challenge detected from AudiobookBay".into();
                continue;
            }

            let parsed_items = Self::parse_search_html(&html, mirror);
            if parsed_items.is_empty() {
                last_err = "AudiobookBay returned no parseable results".into();
                continue;
            }

            let mut results = Vec::new();
            for item in parsed_items.into_iter().take(24) {
                let (title, author) = split_by_author(&item.title);
                results.push(SearchResult {
                    id: stable_id("wddp_abb", &item.detail_url),
                    protocol: PROTOCOL_VERSION.to_string(),
                    metadata: NormalizedMetadata {
                        title,
                        author,
                        narrator: None,
                        series: None,
                        series_number: None,
                        year: None,
                        format: item.format,
                        filesize_bytes: item.filesize_bytes,
                        filesize_display: item.filesize_display,
                        language: item.language.or_else(|| Some("English".to_string())),
                        isbn: None,
                        publisher: None,
                        abridged: None,
                        bitrate: None,
                    },
                    provider: ProviderInfo {
                        id: "audiobookbay".to_string(),
                        name: "AudiobookBay".to_string(),
                        media_type: "audiobook".to_string(),
                    },
                    links: ResultLinks {
                        source_page: Some(item.detail_url),
                        cover_url: item.cover_url,
                        magnet_uri: None,
                        direct_url: None,
                    },
                    availability: ResultAvailability {
                        source_page: true,
                        magnet: true,
                    },
                    score: ScoreInfo {
                        relevance_band: 0,
                        confidence_score: 0.0,
                    },
                });
            }
            return Ok(results);
        }

        Err(last_err)
    }

    async fn resolve_magnet(
        &self,
        result: &SearchResult,
    ) -> Result<Option<wddp_protocol::MagnetResponse>, String> {
        if let Some(ref source_page) = result.links.source_page {
            let detail = self.resolve_detail(source_page, &result.metadata.title).await?;
            Ok(Some(wddp_protocol::MagnetResponse {
                result_id: result.id.clone(),
                magnet_uri: detail.magnet_uri,
                info_hash: Some(detail.info_hash),
                trackers: detail.trackers,
            }))
        } else {
            Ok(None)
        }
    }
}

fn split_by_author(raw: &str) -> (String, String) {
    let lower = raw.to_lowercase();
    if let Some(idx) = lower.rfind(" by ") {
        let (title, author) = raw.split_at(idx);
        return (title.trim().to_string(), author[4..].trim().to_string());
    }
    // AudiobookBay listings commonly use "Title - Author".
    if let Some(idx) = raw.rfind(" - ") {
        let (title, author) = raw.split_at(idx);
        let author = author[3..].trim();
        if !author.is_empty() {
            return (title.trim().to_string(), author.to_string());
        }
    }
    (raw.trim().to_string(), String::new())
}

fn stable_id(prefix: &str, value: &str) -> String {
    let mut hasher = DefaultHasher::new();
    value.hash(&mut hasher);
    format!("{prefix}_{:016x}", hasher.finish())
}
