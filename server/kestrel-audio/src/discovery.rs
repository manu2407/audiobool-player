use std::collections::HashMap;
use std::sync::Arc;
use tokio::sync::RwLock;
use serde::Deserialize;
use tracing::{info, warn};
use wddp_protocol::{
    NormalizedMetadata, ProviderInfo, ResultAvailability, ResultLinks, ScoreInfo, SearchResult,
};

use crate::downloads::ResolvedSource;

fn deserialize_flexible_u64<'de, D>(deserializer: D) -> Result<Option<u64>, D::Error>
where
    D: serde::Deserializer<'de>,
{
    let val: Option<serde_json::Value> = serde::Deserialize::deserialize(deserializer)?;
    match val {
        Some(serde_json::Value::Number(n)) => {
            if let Some(u) = n.as_u64() {
                Ok(Some(u))
            } else if let Some(f) = n.as_f64() {
                Ok(Some(f.round() as u64))
            } else {
                Ok(None)
            }
        }
        Some(serde_json::Value::String(s)) => Ok(s.parse::<f64>().ok().map(|f| f.round() as u64)),
        _ => Ok(None),
    }
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RaveItem {
    pub title: String,
    #[serde(default)]
    pub author: Option<String>,
    #[serde(default)]
    pub year: Option<serde_json::Value>,
    #[serde(default)]
    pub format: Option<String>,
    #[serde(default, deserialize_with = "deserialize_flexible_u64")]
    pub filesize: Option<u64>,
    #[serde(default)]
    pub language: Option<String>,
    #[serde(default)]
    pub source: Option<String>,
    #[serde(default)]
    pub download_url: Option<String>,
    #[serde(default)]
    pub detail_url: Option<String>,
    #[serde(default)]
    pub magnet: Option<String>,
    #[serde(default)]
    pub info_hash: Option<String>,
    #[serde(default)]
    pub direct_url: Option<String>,
    #[serde(default)]
    pub cover_url: Option<String>,
    #[serde(default)]
    pub narrator: Option<String>,
    #[serde(default)]
    pub bitrate: Option<String>,
    #[serde(default)]
    pub abridged: Option<bool>,
}

/// Decode common HTML entities found in scraped torrent and web titles
fn decode_html_entities(s: &str) -> String {
    s.replace("&#8217;", "'")
        .replace("&#8216;", "'")
        .replace("&#8220;", "\"")
        .replace("&#8221;", "\"")
        .replace("&#8211;", "-")
        .replace("&#8212;", "—")
        .replace("&#038;", "&")
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&nbsp;", " ")
}

/// Calculate relevance match score between an item and search query.
/// Returns -1 if the item has no relevant keywords matching the search.
fn score_item(title: &str, author: Option<&str>, query: &str) -> i32 {
    let title_lower = title.to_lowercase();
    let author_lower = author.map(|a| a.to_lowercase()).unwrap_or_default();
    let query_lower = query.to_lowercase();

    let mut score = 0;

    // Exact query string in title gives a large boost
    if title_lower.contains(&query_lower) {
        score += 200;
    }

    // Significant query words (ignoring common noise stopwords)
    let stopwords = [
        "the", "a", "an", "and", "or", "of", "in", "on", "at", "to", "for", "by", "with", "is",
        "it", "audiobook", "audio", "edition", "unabridged",
    ];
    let sanitized_query: String = query_lower
        .chars()
        .map(|c| if c.is_alphanumeric() { c } else { ' ' })
        .collect();
    let q_words: Vec<&str> = sanitized_query.split_whitespace().collect();

    let significant_words: Vec<&str> = q_words
        .iter()
        .cloned()
        .filter(|w| !stopwords.contains(w) && w.len() > 1)
        .collect();

    if significant_words.is_empty() {
        return 50; // Fallback for very short queries
    }

    let mut matched_significant = 0;
    for &w in &significant_words {
        if title_lower.contains(w) {
            matched_significant += 1;
            score += 40;
        } else if author_lower.contains(w) {
            matched_significant += 1;
            score += 25;
        }
    }

    // Discard any item that does not match ANY significant search keyword!
    // This stops homepage redirects or unrelated search results from polluting the view.
    if matched_significant == 0 {
        return -1;
    }

    // High bonus if all significant words matched
    if matched_significant == significant_words.len() {
        score += 150;
    }

    score
}

/// Discovery backed by embedded WDDP protocol models and direct provider scraping.
pub struct Discovery {
    client: reqwest::Client,
    cache: Arc<RwLock<HashMap<String, ResolvedSource>>>,
}

impl Discovery {
    pub fn new() -> Self {
        let client = reqwest::Client::builder()
            .timeout(std::time::Duration::from_secs(15))
            .redirect(reqwest::redirect::Policy::none())
            .build()
            .unwrap_or_default();

        info!("Kestrel discovery configured in embedded WDDP direct mode");

        Self {
            client,
            cache: Arc::new(RwLock::new(HashMap::new())),
        }
    }

    pub async fn search(
        &self,
        text: &str,
        provider: Option<&str>,
        max_results: usize,
    ) -> Result<Vec<SearchResult>, String> {
        let text = text.trim();
        if text.is_empty() {
            return Ok(Vec::new());
        }

        let prov = provider.unwrap_or("").to_ascii_lowercase();
        let mut results = match prov.as_str() {
            "audiobookbay" | "abb" => self.scrape_audiobookbay(text).await,
            "audiobooksbee" | "bee" => self.search_audiobooksbee(text).await,
            "librivox" => self.search_librivox(text).await,
            "archive" | "ia" => self.search_archive(text).await,
            "all" | "meta" => {
                let (abb, bee, lv, ia) = tokio::join!(
                    self.scrape_audiobookbay(text),
                    self.search_audiobooksbee(text),
                    self.search_librivox(text),
                    self.search_archive(text),
                );
                let mut combined = abb;
                combined.extend(bee);
                combined.extend(lv);
                combined.extend(ia);
                combined
            }
            _ => {
                let mut abb = self.scrape_audiobookbay(text).await;
                if abb.len() < 3 {
                    let (bee, lv, ia) = tokio::join!(
                        self.search_audiobooksbee(text),
                        self.search_librivox(text),
                        self.search_archive(text),
                    );
                    abb.extend(bee);
                    abb.extend(lv);
                    abb.extend(ia);
                }
                abb
            }
        };

        // Pre-resolve magnets for the top 3 results concurrently to provide immediate 1-click downloads
        let top_candidates: Vec<(usize, String, String)> = results
            .iter()
            .take(3)
            .enumerate()
            .filter_map(|(idx, item)| {
                if item.magnet.is_none() {
                    let source_url = item.detail_url.as_deref().or(item.download_url.as_deref())?;
                    Some((idx, source_url.to_string(), item.title.clone()))
                } else {
                    None
                }
            })
            .collect();

        if !top_candidates.is_empty() {
            let futures = top_candidates.iter().map(|(_, url, title)| {
                self.scrape_detail_magnet(url, title)
            });
            let resolved_list = futures::future::join_all(futures).await;
            for ((idx, _, _), res) in top_candidates.into_iter().zip(resolved_list) {
                if let Ok(resolved) = res {
                    if let Some(it) = results.get_mut(idx) {
                        it.magnet = Some(resolved.magnet_uri);
                        it.info_hash = Some(resolved.info_hash);
                    }
                }
            }
        }

        let mut out = Vec::new();
        let mut cache_lock = self.cache.write().await;

        for (idx, item) in results.into_iter().enumerate() {
            if idx >= max_results {
                break;
            }

            let source_page = item
                .detail_url
                .clone()
                .or_else(|| item.download_url.clone())
                .unwrap_or_default();

            let title = item.title.clone();
            let author = item.author.clone().unwrap_or_default();
            let narrator = item.narrator.clone();
            let format_str = item.format.clone();
            let magnet = item.magnet.clone();
            let direct_url = item.direct_url.clone();
            let info_hash = item.info_hash.clone().unwrap_or_default();
            let source_name = item.source.clone().unwrap_or_else(|| "AudiobookBay".to_string());

            let filesize_display = item.filesize.map(|bytes| {
                if bytes >= 1_000_000_000 {
                    format!("{:.2} GB", bytes as f64 / 1_000_000_000.0)
                } else if bytes >= 1_000_000 {
                    format!("{:.1} MB", bytes as f64 / 1_000_000.0)
                } else {
                    format!("{} KB", bytes / 1000)
                }
            });

            // Cache the resolved source (magnet or direct URL) so resolve() can retrieve it instantly
            let resolved = ResolvedSource {
                magnet_uri: magnet.clone().unwrap_or_default(),
                info_hash: info_hash.clone(),
                trackers: vec![],
                author: if author.is_empty() { None } else { Some(author.clone()) },
                narrator: narrator.clone(),
                format: format_str.clone(),
                filesize_display: filesize_display.clone(),
                direct_url: direct_url.clone(),
            };

            if !source_page.is_empty() {
                cache_lock.insert(source_page.clone(), resolved.clone());
            }
            cache_lock.insert(title.clone(), resolved);

            let provider_id = source_name.to_ascii_lowercase().replace(' ', "-");

            let result = SearchResult {
                id: if !info_hash.is_empty() {
                    info_hash.clone()
                } else if !source_page.is_empty() {
                    uuid::Uuid::new_v4().to_string()
                } else {
                    format!("res-{}", idx)
                },
                protocol: "wddp/1.0".to_string(),
                metadata: NormalizedMetadata {
                    title,
                    author,
                    narrator,
                    series: None,
                    series_number: None,
                    year: None,
                    format: format_str,
                    filesize_bytes: item.filesize,
                    filesize_display,
                    language: item.language,
                    isbn: None,
                    publisher: None,
                    abridged: item.abridged,
                    bitrate: item.bitrate,
                },
                provider: ProviderInfo {
                    id: provider_id,
                    name: source_name,
                    media_type: "audiobook".to_string(),
                },
                links: ResultLinks {
                    source_page: if source_page.is_empty() { None } else { Some(source_page) },
                    cover_url: item.cover_url,
                    magnet_uri: magnet.clone(),
                    direct_url,
                },
                availability: ResultAvailability {
                    source_page: true,
                    magnet: magnet.is_some(),
                },
                score: ScoreInfo {
                    relevance_band: 1,
                    confidence_score: 1.0,
                },
            };

            out.push(result);
        }

        Ok(out)
    }

    /// Used by the "Find source" button on a LibexDB book.
    pub async fn find_sources(
        &self,
        title: &str,
        author: &str,
        provider: Option<&str>,
    ) -> Result<Vec<SearchResult>, String> {
        let text = if author.trim().is_empty() {
            title.trim().to_string()
        } else {
            format!("{} {}", title.trim(), author.trim())
        };
        self.search(&text, provider, 20).await
    }

    /// Resolve one Audiobook source page into a magnet or direct download URL.
    pub async fn resolve(&self, source_page: &str, title: &str) -> Result<ResolvedSource, String> {
        // 1. First check in-memory cache
        {
            let cache = self.cache.read().await;
            if let Some(hit) = cache.get(source_page) {
                return Ok(hit.clone());
            }
            if let Some(hit) = cache.get(title) {
                return Ok(hit.clone());
            }
        }

        // 2. Direct scrape of source_page only if it passes strict allowlist + SSRF checks
        if validate_audiobookbay_url(source_page).is_ok() {
            if let Ok(resolved) = self.scrape_detail_magnet(source_page, title).await {
                let mut cache = self.cache.write().await;
                cache.insert(source_page.to_string(), resolved.clone());
                cache.insert(title.to_string(), resolved.clone());
                return Ok(resolved);
            }
        }

        // 3. Fallback: Query search
        let search_results = self.search(title, Some("all"), 5).await?;
        {
            let cache = self.cache.read().await;
            if let Some(hit) = cache.get(source_page) {
                return Ok(hit.clone());
            }
            if let Some(hit) = cache.get(title) {
                return Ok(hit.clone());
            }
            // Return first item with magnet or direct_url if available
            for r in &search_results {
                if r.links.magnet_uri.is_some() || r.links.direct_url.is_some() {
                    return Ok(ResolvedSource {
                        magnet_uri: r.links.magnet_uri.clone().unwrap_or_default(),
                        info_hash: r.id.clone(),
                        trackers: vec![],
                        author: if r.metadata.author.is_empty() { None } else { Some(r.metadata.author.clone()) },
                        narrator: r.metadata.narrator.clone(),
                        format: r.metadata.format.clone(),
                        filesize_display: r.metadata.filesize_display.clone(),
                        direct_url: r.links.direct_url.clone(),
                    });
                }
            }
        }

        Err(format!("Could not resolve source for '{title}' ({source_page})"))
    }

    /// Scrape detail page directly from AudiobookBay to extract the Info Hash and trackers
    pub async fn scrape_detail_magnet(&self, url: &str, title: &str) -> Result<ResolvedSource, String> {
        let mut current = validate_audiobookbay_url(url)?;
        let mut resp = None;
        for _ in 0..=3 {
            verify_public_dns(&current).await?;
            let r = self
                .client
                .get(current.clone())
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .send()
                .await
                .map_err(|e| format!("Failed to reach detail page: {e}"))?;

            if r.status().is_redirection() {
                let Some(loc) = r.headers().get(reqwest::header::LOCATION).and_then(|h| h.to_str().ok()) else {
                    return Err("Redirect missing Location header".to_string());
                };
                let next = current
                    .join(loc)
                    .map_err(|e| format!("Invalid redirect URL: {e}"))?;
                current = validate_audiobookbay_url(next.as_str())?;
                continue;
            }
            resp = Some(r);
            break;
        }
        let resp = resp.ok_or_else(|| "Too many redirects".to_string())?;

        if !resp.status().is_success() {
            return Err(format!("Detail page returned HTTP {}", resp.status()));
        }

        let html = resp.text().await.map_err(|e| format!("Failed to read detail page HTML: {e}"))?;
        if let Some(pos) = html.find("Info Hash:") {
            let rest = &html[pos..];
            if let Some(td_pos) = rest.find("<td>") {
                let after_td = &rest[td_pos + 4..];
                if let Some(td_end) = after_td.find("</td>") {
                    let hash = after_td[..td_end].trim().to_lowercase();
                    if hash.len() == 40 && hash.chars().all(|c| c.is_ascii_hexdigit()) {
                        // Extract trackers from html table
                        let mut trackers = Vec::new();
                        for t_chunk in html.split("Tracker:</td>").skip(1) {
                            if let Some(td_start) = t_chunk.find("<td>") {
                                let after = &t_chunk[td_start + 4..];
                                if let Some(td_close) = after.find("</td>") {
                                    let tracker = after[..td_close].trim();
                                    if (tracker.starts_with("udp://") || tracker.starts_with("http://"))
                                        && !trackers.contains(&tracker.to_string())
                                    {
                                        trackers.push(tracker.to_string());
                                    }
                                }
                            }
                        }
                        if trackers.is_empty() {
                            trackers = vec![
                                "udp://tracker.opentrackr.org:1337/announce".to_string(),
                                "udp://open.stealth.si:80/announce".to_string(),
                                "udp://tracker.torrent.eu.org:451/announce".to_string(),
                                "udp://exodus.desync.com:6969/announce".to_string(),
                            ];
                        }
                        let mut magnet = format!(
                            "magnet:?xt=urn:btih:{}&dn={}",
                            hash,
                            urlencoding::encode(title)
                        );
                        for tr in &trackers {
                            magnet.push_str(&format!("&tr={}", urlencoding::encode(tr)));
                        }
                        return Ok(ResolvedSource {
                            magnet_uri: magnet,
                            info_hash: hash,
                            trackers,
                            author: None,
                            narrator: None,
                            format: None,
                            filesize_display: None,
                            direct_url: None,
                        });
                    }
                }
            }
        }

        Err("No Info Hash found on detail page".to_string())
    }

    /// Internal query executor for AudiobookBay with given URL-encoded query terms
    async fn scrape_abb_query(&self, plus_query: &str, original_query: &str) -> Vec<RaveItem> {
        let url = format!("https://audiobookbay.lu/?s={}&cat=undefined%2Cundefined", plus_query);
        info!("Querying AudiobookBay directly: {}", url);

        let resp = match self.client.get(&url)
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .send()
            .await
        {
            Ok(r) if r.status().is_success() => r,
            _ => return Vec::new(),
        };

        let html = match resp.text().await {
            Ok(h) => h,
            Err(_) => return Vec::new(),
        };

        // CRITICAL CHECK: AudiobookBay returns HTTP 200 on redirects to homepage when query is invalid or redirected.
        // A genuine search results archive page MUST contain "archiveTitle" or "Audiobooks Free Download".
        if !html.contains("archiveTitle") && !html.contains("Audiobooks Free Download") {
            warn!("AudiobookBay search page missing archiveTitle; redirected to homepage or empty");
            return Vec::new();
        }

        let mut scored_items: Vec<(i32, RaveItem)> = Vec::new();

        // Split by posts. In ABB html, posts start with `<div class="post">`
        let post_delimiter = if html.contains("<div class=\"post\">") {
            "<div class=\"post\">"
        } else {
            "<div class='post'>"
        };

        for chunk in html.split(post_delimiter).skip(1) {
            // Ignore sponsored/hidden base64 ads
            if chunk.starts_with(" re-ab") || (chunk.contains("display:none") && chunk.find("display:none").unwrap_or(999) < 100) {
                continue;
            }

            let post_content = chunk.split("<div class='postMeta'>")
                .next()
                .or_else(|| chunk.split("<div class=\"postMeta\">").next())
                .unwrap_or(chunk);

            // Extract detail URL and title
            let (detail_url, raw_title) = match post_content.find("<div class=\"postTitle\">") {
                Some(pos) => {
                    let sub = &post_content[pos..];
                    let href = sub.find("href=\"").and_then(|h_pos| {
                        let rest = &sub[h_pos + 6..];
                        rest.find('"').map(|end| rest[..end].to_string())
                    });
                    let title_text = sub.find(">").and_then(|t_pos| {
                        let after_first = &sub[t_pos + 1..];
                        after_first.find("</a>").and_then(|a_end| {
                            let link_inner = &after_first[..a_end];
                            link_inner.rfind('>').map(|tag_end| link_inner[tag_end + 1..].trim().to_string())
                                .or_else(|| Some(link_inner.trim().to_string()))
                        })
                    });
                    (href, title_text)
                }
                None => (None, None),
            };

            let raw_title = match raw_title {
                Some(t) if !t.is_empty() => t,
                _ => continue,
            };

            let title = decode_html_entities(&raw_title);

            let full_detail_url = detail_url.map(|u| {
                if u.starts_with('/') {
                    format!("https://audiobookbay.lu{}", u)
                } else {
                    u
                }
            });

            // Extract cover image
            let cover_url = post_content.find("<img src=\"").and_then(|pos| {
                let rest = &post_content[pos + 10..];
                rest.find('"').map(|end| rest[..end].to_string())
            });

            // Extract format (e.g. M4B, MP3)
            let format_str = post_content.find("Format:").and_then(|pos| {
                let rest = &post_content[pos..];
                rest.find("<span").and_then(|s_pos| {
                    let after_span = &rest[s_pos..];
                    after_span.find('>').and_then(|gt| {
                        let inner = &after_span[gt + 1..];
                        inner.find('<').map(|lt| inner[..lt].trim().to_uppercase())
                    })
                })
            });

            // Extract bitrate (e.g. 64 Kbps, 256 Kbps)
            let bitrate = post_content.find("Bitrate:").and_then(|pos| {
                let rest = &post_content[pos..];
                rest.find("<span").and_then(|s_pos| {
                    let after_span = &rest[s_pos..];
                    after_span.find('>').and_then(|gt| {
                        let inner = &after_span[gt + 1..];
                        inner.find('<').map(|lt| inner[..lt].trim().to_string())
                    })
                })
            });

            // Extract file size (e.g. 1.21 GB, 790.44 MB)
            let filesize_val = post_content.find("File Size:").and_then(|pos| {
                let rest = &post_content[pos..];
                rest.find("<span").and_then(|s_pos| {
                    let after_span = &rest[s_pos..];
                    after_span.find('>').and_then(|gt| {
                        let inner = &after_span[gt + 1..];
                        inner.find('<').and_then(|lt| {
                            let num_str = inner[..lt].trim();
                            let num = num_str.parse::<f64>().ok()?;
                            let after_tag = &inner[lt..];
                            let is_gb = after_tag.contains("GB");
                            let is_mb = after_tag.contains("MB");
                            if is_gb {
                                Some((num * 1_000_000_000.0) as u64)
                            } else if is_mb {
                                Some((num * 1_000_000.0) as u64)
                            } else {
                                Some((num * 1_000.0) as u64)
                            }
                        })
                    })
                })
            });

            // Extract author from "Title - Author"
            let author = if let Some(dash) = title.rfind(" - ") {
                let a = title[dash + 3..].trim();
                if !a.is_empty() {
                    Some(a.to_string())
                } else {
                    None
                }
            } else {
                None
            };

            // Calculate relevance score against original query
            let score = score_item(&title, author.as_deref(), original_query);
            if score < 0 {
                // Completely unrelated (0 keyword overlap) - ignore
                continue;
            }

            let item = RaveItem {
                title,
                author,
                year: None,
                format: format_str,
                filesize: filesize_val,
                language: Some("English".to_string()),
                source: Some("AudiobookBay".to_string()),
                download_url: full_detail_url.clone(),
                detail_url: full_detail_url,
                magnet: None,
                info_hash: None,
                direct_url: None,
                cover_url,
                narrator: None,
                bitrate,
                abridged: None,
            };

            scored_items.push((score, item));
        }

        // Sort descending by relevance score (highest match at the top)
        scored_items.sort_by(|a, b| b.0.cmp(&a.0));

        scored_items.into_iter().map(|(_, item)| item).collect()
    }

    /// Direct fallback scraper for AudiobookBay with smart query sanitization and fallback
    pub async fn scrape_audiobookbay(&self, query: &str) -> Vec<RaveItem> {
        let clean_query = query.trim();
        if clean_query.is_empty() {
            return Vec::new();
        }

        // 1. AudiobookBay requires lowercase words joined with '+'
        let sanitized: String = clean_query
            .chars()
            .map(|c| if c.is_alphanumeric() { c } else { ' ' })
            .collect();
        let query_words: Vec<&str> = sanitized.split_whitespace().collect();
        if query_words.is_empty() {
            return Vec::new();
        }

        let plus_query = query_words.join("+").to_lowercase();
        let mut results = self.scrape_abb_query(&plus_query, clean_query).await;

        // 2. If no results found and query was long or contained subtitle/series words, try primary title
        if results.is_empty() && query_words.len() > 3 {
            let short_query = query_words.iter().take(4).cloned().collect::<Vec<_>>().join("+").to_lowercase();
            if short_query != plus_query {
                info!("AudiobookBay fallback with shortened title query: {}", short_query);
                results = self.scrape_abb_query(&short_query, clean_query).await;
            }
        }

        results
    }

    async fn search_audiobooksbee(&self, query: &str) -> Vec<RaveItem> {
        let encoded = urlencoding::encode(query);
        let url = format!("https://audiobooksbee.com/?s={}", encoded);
        info!("Querying AudiobooksBee directly: {}", url);

        let resp = match self
            .client
            .get(&url)
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
            .send()
            .await
        {
            Ok(r) if r.status().is_success() => r,
            _ => return Vec::new(),
        };

        let html = match resp.text().await {
            Ok(h) => h,
            Err(_) => return Vec::new(),
        };

        let mut items = Vec::new();
        for chunk in html.split("<article ").skip(1).take(15) {
            if !chunk.contains("entry-card") && !chunk.contains("post-") && !chunk.contains("col_item") {
                continue;
            }
            let Some(h2_pos) = chunk.find("<h2") else { continue };
            let after_h2 = &chunk[h2_pos..];
            let Some(href_start) = after_h2.find("href=\"") else { continue };
            let href_rest = &after_h2[href_start + 6..];
            let Some(href_end) = href_rest.find('"') else { continue };
            let href = href_rest[..href_end].to_string();

            let Some(title_start) = href_rest.find('>') else { continue };
            let title_rest = &href_rest[title_start + 1..];
            let Some(title_end) = title_rest.find("</a>") else { continue };
            let raw_title = title_rest[..title_end]
                .replace("&amp;", "&")
                .replace("&#8217;", "'")
                .replace("&#8211;", "-")
                .replace("&nbsp;", " ")
                .trim()
                .to_string();
            if raw_title.is_empty() {
                continue;
            }

            let (title, author) = if let Some(idx) = raw_title.to_lowercase().find(" by ") {
                (
                    raw_title[..idx].trim().to_string(),
                    Some(raw_title[idx + 4..].trim().to_string()),
                )
            } else {
                (raw_title, None)
            };

            let cover_url = chunk.find("<img ").and_then(|img_pos| {
                let img_slice = &chunk[img_pos..];
                let src_start = img_slice.find("src=\"")?;
                let src_rest = &img_slice[src_start + 5..];
                let src_end = src_rest.find('"')?;
                let src = src_rest[..src_end].trim();
                if src.starts_with("http") { Some(src.to_string()) } else { None }
            });

            items.push(RaveItem {
                title,
                author,
                narrator: None,
                format: Some("mp3".to_string()),
                bitrate: None,
                filesize: None,
                detail_url: Some(href),
                download_url: None,
                magnet: None,
                direct_url: None,
                info_hash: None,
                source: Some("AudiobooksBee".to_string()),
                year: None,
                language: Some("English".to_string()),
                abridged: Some(false),
                cover_url,
            });
        }
        items
    }

    async fn search_librivox(&self, query: &str) -> Vec<RaveItem> {
        #[derive(Deserialize)]
        struct LvAuthor {
            first_name: Option<String>,
            last_name: Option<String>,
        }
        #[derive(Deserialize)]
        struct LvBook {
            title: String,
            #[serde(default)]
            authors: Vec<LvAuthor>,
            #[serde(default)]
            url_librivox: Option<String>,
            #[serde(default)]
            url_zip_file: Option<String>,
            #[serde(default)]
            language: Option<String>,
        }
        #[derive(Deserialize)]
        struct LvResp {
            #[serde(default)]
            books: Vec<LvBook>,
        }

        let url = format!(
            "https://librivox.org/api/feed/audiobooks/?format=json&limit=10&title={}",
            urlencoding::encode(query)
        );
        info!("Querying LibriVox API: {}", url);

        let Ok(resp) = self.client.get(&url).send().await else {
            return Vec::new();
        };
        if !resp.status().is_success() {
            return Vec::new();
        }
        let Ok(parsed) = resp.json::<LvResp>().await else {
            return Vec::new();
        };

        parsed
            .books
            .into_iter()
            .map(|b| {
                let author = b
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
                    .filter(|s| !s.is_empty())
                    .collect::<Vec<_>>()
                    .join(", ");
                RaveItem {
                    title: b.title,
                    author: if author.is_empty() { None } else { Some(author) },
                    narrator: None,
                    format: Some("mp3".to_string()),
                    bitrate: Some("64 kbps".to_string()),
                    filesize: None,
                    detail_url: b.url_librivox,
                    download_url: b.url_zip_file.clone(),
                    magnet: None,
                    direct_url: b.url_zip_file,
                    info_hash: None,
                    source: Some("LibriVox".to_string()),
                    year: None,
                    language: b.language,
                    abridged: Some(false),
                    cover_url: None,
                }
            })
            .collect()
    }

    async fn search_archive(&self, query: &str) -> Vec<RaveItem> {
        #[derive(Deserialize)]
        struct IaDoc {
            #[serde(default)]
            identifier: Option<String>,
            #[serde(default)]
            title: Option<String>,
            #[serde(default)]
            creator: Option<serde_json::Value>,
            #[serde(default)]
            language: Option<serde_json::Value>,
        }
        #[derive(Deserialize)]
        struct IaInner {
            #[serde(default)]
            docs: Vec<IaDoc>,
        }
        #[derive(Deserialize)]
        struct IaResp {
            #[serde(default)]
            response: Option<IaInner>,
        }

        let url = format!(
            "https://archive.org/advancedsearch.php?q={}+AND+mediatype:audio+AND+NOT+collection:(inlibrary+OR+printdisabled)+AND+NOT+access-restricted-item:true&fl[]=identifier,title,creator,language&sort[]=downloads+desc&rows=10&page=1&output=json",
            urlencoding::encode(query)
        );
        info!("Querying Internet Archive API: {}", url);

        let Ok(resp) = self.client.get(&url).send().await else {
            return Vec::new();
        };
        if !resp.status().is_success() {
            return Vec::new();
        }
        let Ok(parsed) = resp.json::<IaResp>().await else {
            return Vec::new();
        };

        parsed
            .response
            .map(|r| r.docs)
            .unwrap_or_default()
            .into_iter()
            .filter_map(|d| {
                let id = d.identifier?.trim().to_string();
                if id.is_empty() {
                    return None;
                }
                let title = d.title.unwrap_or_else(|| id.clone());
                let author = match d.creator {
                    Some(serde_json::Value::Array(arr)) => arr
                        .iter()
                        .filter_map(|v| v.as_str())
                        .collect::<Vec<_>>()
                        .join(", "),
                    Some(serde_json::Value::String(s)) => s,
                    _ => String::new(),
                };
                let language = match d.language {
                    Some(serde_json::Value::Array(arr)) => arr.first().and_then(|v| v.as_str()).map(str::to_string),
                    Some(serde_json::Value::String(s)) => Some(s),
                    _ => None,
                };
                Some(RaveItem {
                    title,
                    author: if author.is_empty() { None } else { Some(author) },
                    narrator: None,
                    format: Some("mp3".to_string()),
                    bitrate: None,
                    filesize: None,
                    detail_url: Some(format!("https://archive.org/details/{}", id)),
                    download_url: None,
                    magnet: None,
                    direct_url: None,
                    info_hash: None,
                    source: Some("Internet Archive".to_string()),
                    year: None,
                    language,
                    abridged: None,
                    cover_url: Some(format!("https://archive.org/services/img/{}", id)),
                })
            })
            .collect()
    }
}

const ALLOWED_ABB_HOSTS: &[&str] = &["audiobookbay.lu", "www.audiobookbay.lu"];

pub(crate) fn validate_audiobookbay_url(raw: &str) -> Result<url::Url, String> {
    let parsed = url::Url::parse(raw.trim()).map_err(|e| format!("Invalid URL: {e}"))?;
    if parsed.scheme() != "https" {
        return Err("Only HTTPS URLs are allowed".to_string());
    }
    if !parsed.username().is_empty() || parsed.password().is_some() {
        return Err("URL credentials are not allowed".to_string());
    }
    if parsed.fragment().is_some() {
        return Err("URL fragments are not allowed".to_string());
    }
    let host = parsed
        .host_str()
        .ok_or_else(|| "URL missing host".to_string())?
        .to_ascii_lowercase();
    if host.parse::<std::net::IpAddr>().is_ok() {
        return Err("IP literal hosts are not allowed".to_string());
    }
    if !ALLOWED_ABB_HOSTS.contains(&host.as_str()) {
        return Err(format!("Disallowed host: {host}"));
    }
    Ok(parsed)
}

fn is_public_ip(ip: std::net::IpAddr) -> bool {
    match ip {
        std::net::IpAddr::V4(v4) => {
            let o = v4.octets();
            let is_cgnat = o[0] == 100 && (64..=127).contains(&o[1]);
            let is_doc = (o[0] == 192 && o[1] == 0 && o[2] == 2)
                || (o[0] == 198 && o[1] == 51 && o[2] == 100)
                || (o[0] == 203 && o[1] == 0 && o[2] == 113);
            !v4.is_private()
                && !v4.is_loopback()
                && !v4.is_link_local()
                && !v4.is_broadcast()
                && !v4.is_multicast()
                && !v4.is_unspecified()
                && !is_cgnat
                && !is_doc
        }
        std::net::IpAddr::V6(v6) => {
            !v6.is_loopback()
                && !v6.is_unspecified()
                && !v6.is_multicast()
                && !v6.is_unique_local()
                && !v6.is_unicast_link_local()
        }
    }
}

async fn verify_public_dns(url: &url::Url) -> Result<(), String> {
    let host = url
        .host_str()
        .ok_or_else(|| "URL missing host".to_string())?;
    let port = url.port_or_known_default().unwrap_or(443);
    let addrs = tokio::net::lookup_host((host, port))
        .await
        .map_err(|e| format!("DNS resolution failed for {host}: {e}"))?;
    let mut saw_any = false;
    for addr in addrs {
        saw_any = true;
        if !is_public_ip(addr.ip()) {
            return Err(format!("Blocked non-public IP {} for {host}", addr.ip()));
        }
    }
    if !saw_any {
        return Err(format!("No DNS records resolved for {host}"));
    }
    Ok(())
}

#[cfg(test)]
mod ssrf_tests {
    use super::*;
    use std::net::IpAddr;

    #[test]
    fn allows_valid_audiobookbay_https_url() {
        assert!(validate_audiobookbay_url("https://audiobookbay.lu/abss/dune-frank-herbert/").is_ok());
        assert!(validate_audiobookbay_url("https://www.audiobookbay.lu/abss/test/").is_ok());
    }

    #[test]
    fn rejects_ssrf_and_bypass_urls() {
        let bad = [
            "http://127.0.0.1/audiobookbay",
            "http://audiobookbay.lu/abss/dune/",
            "https://user:pass@audiobookbay.lu/abss/dune/",
            "https://audiobookbay.lu/abss/dune/#frag",
            "https://audiobookbay.lu.evil.com/abss/dune/",
            "https://evil.com/?q=audiobookbay.lu",
            "https://169.254.169.254/latest/meta-data/",
            "https://[::1]/audiobookbay",
        ];
        for url in bad {
            assert!(
                validate_audiobookbay_url(url).is_err(),
                "expected rejection for {url}"
            );
        }
    }

    #[test]
    fn rejects_non_public_ips() {
        for raw in ["127.0.0.1", "10.0.0.1", "172.16.0.5", "192.168.1.10", "169.254.169.254", "100.64.0.1", "::1", "fc00::1"] {
            let ip: IpAddr = raw.parse().unwrap();
            assert!(!is_public_ip(ip), "expected {raw} to be non-public");
        }
        assert!(is_public_ip("1.1.1.1".parse().unwrap()));
    }
}
