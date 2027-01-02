use std::{
    collections::HashSet,
    num::NonZeroUsize,
    sync::Mutex,
    time::{Duration, Instant},
};
use lru::LruCache;
use reqwest::Client;
use serde::{Deserialize, Serialize};
use serde_json::Value;

use crate::db::ChapterRow;

pub const LIBEX_BASE: &str = "https://libexdb.com";
const CACHE_TTL: Duration = Duration::from_secs(5 * 60); // 5 minutes

#[derive(Clone)]
struct CacheEntry {
    expires_at: Instant,
    data: Value,
}

pub struct LibexClient {
    http: Client,
    cache: Mutex<LruCache<String, CacheEntry>>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AuthorRef {
    pub asin: Option<String>,
    pub name: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct NarratorRef {
    pub name: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct GenreRef {
    pub asin: Option<String>,
    pub name: String,
    pub better_type: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SeriesRef {
    pub asin: Option<String>,
    pub name: String,
    pub position: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct NormalizedBook {
    pub asin: String,
    pub title: String,
    pub subtitle: Option<String>,
    pub description: String,
    pub summary: String,
    pub region: String,
    pub regions: Vec<String>,
    pub publisher: Option<String>,
    pub isbn: Option<String>,
    pub language: String,
    pub rating: Option<f64>,
    pub num_ratings: i64,
    pub num_reviews: i64,
    pub book_format: String,
    pub release_date: Option<String>,
    pub explicit: bool,
    pub has_pdf: bool,
    pub whisper_sync: bool,
    pub is_vvab: bool,
    pub image_url: Option<String>,
    pub length_minutes: Option<i64>,
    pub link: Option<String>,
    pub content_type: String,
    pub plans: Vec<String>,
    pub authors: Vec<AuthorRef>,
    pub narrators: Vec<NarratorRef>,
    pub genres: Vec<GenreRef>,
    pub series: Vec<SeriesRef>,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct LibexBookDetail {
    pub asin: String,
    pub title: String,
    pub author: String,
    pub narrator: String,
    pub series: Option<String>,
    pub series_position: Option<f64>,
    pub release_year: Option<i64>,
    pub image_url: Option<String>,
    pub description: Option<String>,
    pub chapters: Vec<ChapterRow>,
}

#[derive(Debug, Clone, Default)]
pub struct SearchParams {
    pub q: String,
    pub author: String,
    pub narrator: String,
    pub series: String,
    pub genre: String,
    pub language: String,
    pub region: String,
    pub rating_better_than: String,
    pub longer_than: String,
    pub shorter_than: String,
    pub limit: usize,
}

impl LibexClient {
    pub fn new(capacity: usize) -> Self {
        let http = Client::builder()
            .timeout(Duration::from_secs(9))
            .pool_max_idle_per_host(4)
            .user_agent("LibexDB-Discovery-Studio/1.0")
            .build()
            .expect("reqwest rustls client");

        Self {
            http,
            cache: Mutex::new(LruCache::new(NonZeroUsize::new(capacity.clamp(32, 4000)).unwrap())),
        }
    }

    pub async fn fetch_libex_json(&self, url_path: &str) -> Result<Value, reqwest::Error> {
        let full_url = format!("{LIBEX_BASE}{url_path}");
        let now = Instant::now();

        {
            let mut cache = self.cache.lock().unwrap();
            if let Some(entry) = cache.get(&full_url) {
                if now < entry.expires_at {
                    return Ok(entry.data.clone());
                } else {
                    cache.pop(&full_url);
                }
            }
        }

        let resp = self
            .http
            .get(&full_url)
            .header("Accept", "application/json")
            .header("User-Agent", "LibexDB-Discovery-Studio/1.0")
            .send()
            .await?
            .error_for_status()?;

        let data: Value = resp.json().await?;

        {
            let mut cache = self.cache.lock().unwrap();
            cache.put(
                full_url,
                CacheEntry {
                    expires_at: now + CACHE_TTL,
                    data: data.clone(),
                },
            );
        }

        Ok(data)
    }

    pub fn normalize_book(&self, b: &Value) -> NormalizedBook {
        let asin = b.get("asin").and_then(|v| v.as_str()).unwrap_or("").trim().to_string();
        let title = b.get("title").and_then(|v| v.as_str()).unwrap_or("Untitled Audiobook").trim().to_string();
        let subtitle = b.get("subtitle").and_then(|v| v.as_str()).map(|s| s.trim().to_string()).filter(|s| !s.is_empty());
        let description = b.get("description").and_then(|v| v.as_str()).unwrap_or("").to_string();

        let summary = b
            .get("summary")
            .and_then(|v| v.as_str())
            .filter(|s| !s.trim().is_empty())
            .or_else(|| {
                b.get("extendedProductDescription")
                    .and_then(|v| v.as_str())
                    .filter(|s| !s.trim().is_empty())
            })
            .or_else(|| {
                b.get("description")
                    .and_then(|v| v.as_str())
                    .filter(|s| !s.trim().is_empty())
            })
            .unwrap_or("")
            .to_string();

        let region = b.get("region").and_then(|v| v.as_str()).unwrap_or("us").to_string();

        let mut regions = Vec::new();
        if let Some(arr) = b.get("regions").and_then(|v| v.as_array()) {
            for r in arr {
                if let Some(s) = r.as_str() {
                    let st = s.trim();
                    if !st.is_empty() {
                        regions.push(st.to_string());
                    }
                }
            }
        }
        if regions.is_empty() {
            regions.push(if region.is_empty() { "us".to_string() } else { region.clone() });
        }

        let publisher = b.get("publisher").and_then(|v| v.as_str()).map(|s| s.trim().to_string()).filter(|s| !s.is_empty());
        let isbn = b.get("isbn").and_then(|v| v.as_str()).map(|s| s.trim().to_string()).filter(|s| !s.is_empty());
        let language = b.get("language").and_then(|v| v.as_str()).unwrap_or("english").to_string();

        let rating = b
            .get("rating")
            .and_then(|v| v.as_f64())
            .filter(|r| !r.is_nan())
            .map(|r| (r * 100.0).round() / 100.0);

        let num_ratings = b.get("numRatings").and_then(|v| v.as_i64()).unwrap_or(0);
        let num_reviews = b.get("numReviews").and_then(|v| v.as_i64()).unwrap_or(0);
        let book_format = b.get("bookFormat").and_then(|v| v.as_str()).unwrap_or("unabridged").to_string();

        let release_date = b
            .get("releaseDate")
            .and_then(|v| v.as_str())
            .filter(|s| !s.trim().is_empty())
            .or_else(|| {
                b.get("publicationDatetime")
                    .and_then(|v| v.as_str())
                    .filter(|s| !s.trim().is_empty())
            })
            .map(|s| s.to_string());

        let explicit = b.get("explicit").and_then(|v| v.as_bool()).unwrap_or(false);
        let has_pdf = b.get("hasPdf").and_then(|v| v.as_bool()).unwrap_or(false);
        let whisper_sync = b.get("whisperSync").and_then(|v| v.as_bool()).unwrap_or(false);
        let is_vvab = b.get("isVvab").and_then(|v| v.as_bool()).unwrap_or(false);
        let image_url = b.get("imageUrl").and_then(|v| v.as_str()).map(|s| s.to_string());
        let length_minutes = b.get("lengthMinutes").and_then(|v| v.as_i64());
        let link = b.get("link").and_then(|v| v.as_str()).map(|s| s.to_string());
        let content_type = b.get("contentType").and_then(|v| v.as_str()).unwrap_or("Product").to_string();

        let plans = b
            .get("plans")
            .and_then(|v| v.as_array())
            .map(|arr| {
                arr.iter()
                    .filter_map(|p| p.as_str().map(|s| s.to_string()))
                    .collect()
            })
            .unwrap_or_default();

        // Authors deduplicated case-insensitively preserving order
        let mut seen_authors = HashSet::new();
        let mut authors = Vec::new();
        if let Some(arr) = b.get("authors").and_then(|v| v.as_array()) {
            for a in arr {
                if let Some(name_str) = a.get("name").and_then(|v| v.as_str()) {
                    let trimmed = name_str.trim();
                    if !trimmed.is_empty() {
                        let key = trimmed.to_lowercase();
                        if seen_authors.insert(key) {
                            let asin = a
                                .get("asin")
                                .and_then(|v| v.as_str())
                                .map(|s| s.trim().to_string())
                                .filter(|s| !s.is_empty());
                            authors.push(AuthorRef {
                                asin,
                                name: trimmed.to_string(),
                            });
                        }
                    }
                }
            }
        }

        // Narrators deduplicated case-insensitively
        let mut seen_narrators = HashSet::new();
        let mut narrators = Vec::new();
        if let Some(arr) = b.get("narrators").and_then(|v| v.as_array()) {
            for n in arr {
                let name_str = n
                    .get("name")
                    .and_then(|v| v.as_str())
                    .or_else(|| n.as_str());
                if let Some(s) = name_str {
                    let trimmed = s.trim();
                    if !trimmed.is_empty() {
                        let key = trimmed.to_lowercase();
                        if seen_narrators.insert(key) {
                            narrators.push(NarratorRef {
                                name: trimmed.to_string(),
                            });
                        }
                    }
                }
            }
        }

        // Genres deduplicated case-insensitively
        let mut seen_genres = HashSet::new();
        let mut genres = Vec::new();
        if let Some(arr) = b.get("genres").and_then(|v| v.as_array()) {
            for g in arr {
                if let Some(name_str) = g.get("name").and_then(|v| v.as_str()) {
                    let trimmed = name_str.trim();
                    if !trimmed.is_empty() {
                        let key = trimmed.to_lowercase();
                        if seen_genres.insert(key) {
                            let asin = g
                                .get("asin")
                                .and_then(|v| v.as_str())
                                .map(|s| s.trim().to_string())
                                .filter(|s| !s.is_empty());

                            let better_type = g
                                .get("betterType")
                                .and_then(|v| v.as_str())
                                .map(|s| s.to_string())
                                .unwrap_or_else(|| {
                                    if g.get("type").and_then(|v| v.as_str()) == Some("Genres") {
                                        "genre".to_string()
                                    } else {
                                        "tag".to_string()
                                    }
                                });

                            genres.push(GenreRef {
                                asin,
                                name: trimmed.to_string(),
                                better_type,
                            });
                        }
                    }
                }
            }
        }

        // Series with valid name
        let mut series = Vec::new();
        if let Some(arr) = b.get("series").and_then(|v| v.as_array()) {
            for s in arr {
                if let Some(name_str) = s.get("name").and_then(|v| v.as_str()) {
                    let trimmed = name_str.trim();
                    if !trimmed.is_empty() {
                        let asin = s
                            .get("asin")
                            .and_then(|v| v.as_str())
                            .map(|x| x.trim().to_string())
                            .filter(|x| !x.is_empty());
                        let position = s.get("position").and_then(|v| {
                            if let Some(p_str) = v.as_str() {
                                Some(p_str.trim().to_string())
                            } else if let Some(p_num) = v.as_i64() {
                                Some(p_num.to_string())
                            } else if let Some(p_f) = v.as_f64() {
                                Some(p_f.to_string())
                            } else {
                                None
                            }
                        });
                        series.push(SeriesRef {
                            asin,
                            name: trimmed.to_string(),
                            position,
                        });
                    }
                }
            }
        }

        NormalizedBook {
            asin,
            title,
            subtitle,
            description,
            summary,
            region,
            regions,
            publisher,
            isbn,
            language,
            rating,
            num_ratings,
            num_reviews,
            book_format,
            release_date,
            explicit,
            has_pdf,
            whisper_sync,
            is_vvab,
            image_url,
            length_minutes,
            link,
            content_type,
            plans,
            authors,
            narrators,
            genres,
            series,
        }
    }

    pub async fn get_stats(&self, region: Option<&str>) -> Result<Value, reqwest::Error> {
        let query = match region {
            Some(r) if !r.trim().is_empty() => format!("?region={}", urlencoding::encode(r.trim())),
            _ => String::new(),
        };
        self.fetch_libex_json(&format!("/db/stats{query}")).await
    }

    pub async fn search_books(&self, p: SearchParams) -> Result<Vec<NormalizedBook>, reqwest::Error> {
        let q = p.q.trim();
        let author = p.author.trim();
        let narrator = p.narrator.trim();
        let series = p.series.trim();
        let genre = p.genre.trim();
        let language = if p.language.trim().is_empty() { "english" } else { p.language.trim() };
        let region = if p.region.trim().is_empty() { "us" } else { p.region.trim() };
        let rating_better_than = p.rating_better_than.trim();
        let longer_than = p.longer_than.trim();
        let shorter_than = p.shorter_than.trim();
        let limit = p.limit.clamp(1, 40);

        let url = if !q.is_empty() && genre.is_empty() && rating_better_than.is_empty() && longer_than.is_empty() && shorter_than.is_empty() {
            // Tier 1: Fast Keyword Search (/search)
            let mut u = format!(
                "/search?keywords={}&region={}&limit={}",
                urlencoding::encode(q),
                urlencoding::encode(region),
                limit
            );
            if !author.is_empty() {
                u.push_str(&format!("&author={}", urlencoding::encode(author)));
            }
            if !narrator.is_empty() {
                u.push_str(&format!("&narrator={}", urlencoding::encode(narrator)));
            }
            u
        } else if (!q.is_empty() || !author.is_empty() || !narrator.is_empty() || !series.is_empty()) && genre.is_empty() {
            // Tier 2: Structured Entity Search (/db/search/books)
            let mut u = format!(
                "/db/search/books?region={}&limit={}",
                urlencoding::encode(region),
                limit
            );
            if !q.is_empty() {
                u.push_str(&format!("&title={}", urlencoding::encode(q)));
            }
            if !author.is_empty() {
                u.push_str(&format!("&author={}", urlencoding::encode(author)));
            }
            if !narrator.is_empty() {
                u.push_str(&format!("&narrator={}", urlencoding::encode(narrator)));
            }
            if !series.is_empty() {
                u.push_str(&format!("&series={}", urlencoding::encode(series)));
            }
            if language != "all" {
                u.push_str(&format!("&language={}", urlencoding::encode(language)));
            }
            u
        } else {
            // Tier 3: Full Catalogue Filter Query (/db/book)
            let mut u = format!(
                "/db/book?region={}&limit={}&content_type=Product&sort=releaseDate&order=desc",
                urlencoding::encode(region),
                limit
            );
            if !q.is_empty() {
                u.push_str(&format!("&title={}", urlencoding::encode(q)));
            }
            if !author.is_empty() {
                u.push_str(&format!("&author_name={}", urlencoding::encode(author)));
            }
            if !series.is_empty() {
                u.push_str(&format!("&series_name={}", urlencoding::encode(series)));
            }
            if !genre.is_empty() {
                u.push_str(&format!("&genre={}", urlencoding::encode(genre)));
            }
            if language != "all" {
                u.push_str(&format!("&language={}", urlencoding::encode(language)));
            }
            if !rating_better_than.is_empty() {
                u.push_str(&format!("&rating_better_than={}", urlencoding::encode(rating_better_than)));
            }
            if !longer_than.is_empty() {
                u.push_str(&format!("&longer_than={}", urlencoding::encode(longer_than)));
            }
            if !shorter_than.is_empty() {
                u.push_str(&format!("&shorter_than={}", urlencoding::encode(shorter_than)));
            }
            u
        };

        let raw = self.fetch_libex_json(&url).await?;
        let books: Vec<NormalizedBook> = raw
            .as_array()
            .map(|arr| {
                arr.iter()
                    .filter(|b| {
                        let asin = b.get("asin").and_then(|v| v.as_str()).unwrap_or("");
                        let c_type = b.get("contentType").and_then(|v| v.as_str());
                        let len = b.get("lengthMinutes").and_then(|v| v.as_i64()).unwrap_or(0);
                        !asin.is_empty() && (c_type != Some("Podcast") || len > 0)
                    })
                    .map(|b| self.normalize_book(b))
                    .collect()
            })
            .unwrap_or_default();

        Ok(books)
    }

    pub async fn new_releases_normalized(&self, region: &str, limit: usize) -> Result<(Vec<NormalizedBook>, String), reqwest::Error> {
        let r = if region.trim().is_empty() { "us" } else { region.trim() };
        let lim = limit.clamp(1, 24);
        let primary_url = format!(
            "/db/new-releases?region={}&days=30&limit={}&language=english&content_type=Product&longer_than=300&sort=releaseDate&order=desc",
            urlencoding::encode(r),
            lim * 2
        );

        match self.fetch_libex_json(&primary_url).await {
            Ok(raw) => {
                let books: Vec<NormalizedBook> = raw
                    .as_array()
                    .map(|arr| {
                        arr.iter()
                            .filter(|b| {
                                let asin = b.get("asin").and_then(|v| v.as_str()).unwrap_or("");
                                let img = b.get("imageUrl").and_then(|v| v.as_str()).unwrap_or("");
                                let len = b.get("lengthMinutes").and_then(|v| v.as_i64()).unwrap_or(0);
                                !asin.is_empty() && !img.is_empty() && len >= 180
                            })
                            .take(lim)
                            .map(|b| self.normalize_book(b))
                            .collect()
                    })
                    .unwrap_or_default();
                Ok((books, "libexdb".to_string()))
            }
            Err(_) => {
                let fallback_url = format!(
                    "/db/book?region={}&language=english&content_type=Product&longer_than=360&sort=releaseDate&order=desc&limit=12",
                    urlencoding::encode(r)
                );
                match self.fetch_libex_json(&fallback_url).await {
                    Ok(raw) => {
                        let books: Vec<NormalizedBook> = raw
                            .as_array()
                            .map(|arr| {
                                arr.iter()
                                    .filter(|b| {
                                        let asin = b.get("asin").and_then(|v| v.as_str()).unwrap_or("");
                                        let img = b.get("imageUrl").and_then(|v| v.as_str()).unwrap_or("");
                                        !asin.is_empty() && !img.is_empty()
                                    })
                                    .take(lim)
                                    .map(|b| self.normalize_book(b))
                                    .collect()
                            })
                            .unwrap_or_default();
                        Ok((books, "libexdb".to_string()))
                    }
                    Err(_) => Ok((Vec::new(), "fallback".to_string())),
                }
            }
        }
    }

    pub async fn get_book_normalized(&self, asin: &str, region: &str) -> Result<NormalizedBook, reqwest::Error> {
        let r = if region.trim().is_empty() { "us" } else { region.trim() };
        let url = format!("/db/book/{}?region={}", urlencoding::encode(asin.trim()), urlencoding::encode(r));
        let raw = self.fetch_libex_json(&url).await?;
        Ok(self.normalize_book(&raw))
    }

    pub async fn get_chapters_raw(&self, asin: &str, region: &str) -> Result<Value, reqwest::Error> {
        let r = if region.trim().is_empty() { "us" } else { region.trim() };
        let url = format!("/db/book/{}/chapters?region={}", urlencoding::encode(asin.trim()), urlencoding::encode(r));
        self.fetch_libex_json(&url).await
    }

    pub async fn get_author_books_normalized(&self, author_asin: &str, region: &str) -> Result<Vec<NormalizedBook>, reqwest::Error> {
        let r = if region.trim().is_empty() { "us" } else { region.trim() };
        let url = format!(
            "/db/author/{}/books?region={}&language=english&content_type=Product",
            urlencoding::encode(author_asin.trim()),
            urlencoding::encode(r)
        );
        let raw = self.fetch_libex_json(&url).await?;
        let books: Vec<NormalizedBook> = raw
            .as_array()
            .map(|arr| {
                arr.iter()
                    .filter(|b| !b.get("asin").and_then(|v| v.as_str()).unwrap_or("").is_empty())
                    .take(24)
                    .map(|b| self.normalize_book(b))
                    .collect()
            })
            .unwrap_or_default();
        Ok(books)
    }

    pub async fn get_series_books_normalized(&self, series_asin: &str, region: &str) -> Result<Vec<NormalizedBook>, reqwest::Error> {
        let r = if region.trim().is_empty() { "us" } else { region.trim() };
        let url = format!(
            "/db/series/{}/books?region={}&language=english",
            urlencoding::encode(series_asin.trim()),
            urlencoding::encode(r)
        );
        let raw = self.fetch_libex_json(&url).await?;
        let books: Vec<NormalizedBook> = raw
            .as_array()
            .map(|arr| {
                arr.iter()
                    .filter(|b| !b.get("asin").and_then(|v| v.as_str()).unwrap_or("").is_empty())
                    .take(30)
                    .map(|b| self.normalize_book(b))
                    .collect()
            })
            .unwrap_or_default();
        Ok(books)
    }

    pub async fn get_narrator_books_normalized(&self, name: &str, region: &str) -> Result<Vec<NormalizedBook>, reqwest::Error> {
        let r = if region.trim().is_empty() { "us" } else { region.trim() };
        let url = format!(
            "/db/narrator/books?name={}&region={}&language=english&content_type=Product&limit=20",
            urlencoding::encode(name.trim()),
            urlencoding::encode(r)
        );
        let raw = self.fetch_libex_json(&url).await?;
        let books: Vec<NormalizedBook> = raw
            .as_array()
            .map(|arr| {
                arr.iter()
                    .filter(|b| !b.get("asin").and_then(|v| v.as_str()).unwrap_or("").is_empty())
                    .map(|b| self.normalize_book(b))
                    .collect()
            })
            .unwrap_or_default();
        Ok(books)
    }

    // ---------------- Backward compatibility methods for existing Kestrel callers ----------------
    pub async fn search(
        &self,
        q: &str,
        mode: Option<&str>,
        region: &str,
    ) -> Result<(Value, Option<String>), reqwest::Error> {
        let param = match mode {
            Some("title") => "title",
            Some("author") => "author",
            Some("narrator") => "narrator",
            _ => "keywords",
        };
        let url = format!("/search?{param}={}&region={region}&limit=24", urlencoding::encode(q));
        let val = self.fetch_libex_json(&url).await?;
        Ok((val, None))
    }

    pub async fn new_releases(&self, region: &str) -> Result<Value, reqwest::Error> {
        let url = format!("/new-releases?region={region}&days=45");
        self.fetch_libex_json(&url).await
    }

    pub async fn series_books(&self, series_asin: &str, region: &str) -> Result<Value, reqwest::Error> {
        let url = format!("/series/books/{series_asin}?region={region}");
        self.fetch_libex_json(&url).await
    }

    pub async fn fetch_book_with_chapters(
        &self,
        asin: &str,
        region: &str,
    ) -> Result<LibexBookDetail, reqwest::Error> {
        let book_url = format!("/book/{asin}?region={region}");
        let chap_url = format!("/book/{asin}/chapters?region={region}");
        let book = self.fetch_libex_json(&book_url).await?;
        let chap_val = self.fetch_libex_json(&chap_url).await.unwrap_or(Value::Null);

        let author = book["authors"]
            .as_array()
            .and_then(|a| a.first())
            .and_then(|x| x["name"].as_str())
            .unwrap_or("Unknown Author")
            .to_string();
        let narrator = book["narrators"]
            .as_array()
            .and_then(|a| a.first())
            .and_then(|x| x["name"].as_str().or_else(|| x.as_str()))
            .unwrap_or("Unknown Narrator")
            .to_string();

        let chapters = chap_val["chapters"]
            .as_array()
            .map(|arr| {
                arr.iter()
                    .enumerate()
                    .map(|(i, c)| {
                        let start = c["startOffsetSec"]
                            .as_i64()
                            .or_else(|| c["startOffsetMs"].as_i64().map(|m| m / 1000))
                            .unwrap_or(0);
                        let len = c["lengthSec"]
                            .as_i64()
                            .or_else(|| c["lengthMs"].as_i64().map(|m| m / 1000))
                            .unwrap_or(0);
                        ChapterRow {
                            index: (i + 1) as i64,
                            title: c["title"].as_str().unwrap_or("Chapter").to_string(),
                            start_sec: start,
                            end_sec: start + len,
                        }
                    })
                    .collect()
            })
            .unwrap_or_default();

        let series_obj = book["series"].as_array().and_then(|a| a.first());
        let series = series_obj
            .and_then(|s| s["name"].as_str())
            .map(String::from);
        let series_position = series_obj
            .and_then(|s| {
                s["position"].as_f64().or_else(|| {
                    s["position"].as_str().and_then(|p| p.parse::<f64>().ok())
                })
            });
        let release_year = book["releaseDate"]
            .as_str()
            .and_then(|d| d.get(..4))
            .and_then(|y| y.parse::<i64>().ok());

        Ok(LibexBookDetail {
            asin: asin.to_string(),
            title: book["title"].as_str().unwrap_or("Untitled").to_string(),
            author,
            narrator,
            series,
            series_position,
            release_year,
            image_url: book["imageUrl"].as_str().map(String::from),
            description: book["description"].as_str().or(book["summary"].as_str()).map(String::from),
            chapters,
        })
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    #[test]
    fn test_normalize_book_exact_1_to_1() {
        let client = LibexClient::new(32);

        let raw = json!({
            "asin": "B08V8B2CGV",
            "title": "Dungeon Crawler Carl",
            "rating": 4.8672,
            "numRatings": 45120,
            "authors": [
                { "asin": "A123", "name": "Matt Dinniman" },
                { "asin": "A123", "name": "matt dinniman" }
            ],
            "narrators": [
                { "name": "Jeff Hays" },
                { "name": "JEFF HAYS" }
            ],
            "genres": [
                { "asin": "G1", "name": "LitRPG", "betterType": "genre" },
                { "asin": "G2", "name": "Humor", "type": "Genres" },
                { "asin": "G3", "name": "litrpg" }
            ],
            "series": [
                { "asin": "S1", "name": "Dungeon Crawler Carl", "position": "1" }
            ],
            "extendedProductDescription": "The world is ending and Carl is in his boxers."
        });

        let norm = client.normalize_book(&raw);

        assert_eq!(norm.asin, "B08V8B2CGV");
        assert_eq!(norm.title, "Dungeon Crawler Carl");
        assert_eq!(norm.rating, Some(4.87));
        assert_eq!(norm.num_ratings, 45120);
        assert_eq!(norm.summary, "The world is ending and Carl is in his boxers.");

        // Author deduplication
        assert_eq!(norm.authors.len(), 1);
        assert_eq!(norm.authors[0].name, "Matt Dinniman");
        assert_eq!(norm.authors[0].asin.as_deref(), Some("A123"));

        // Narrator deduplication
        assert_eq!(norm.narrators.len(), 1);
        assert_eq!(norm.narrators[0].name, "Jeff Hays");

        // Genre deduplication and betterType mapping
        assert_eq!(norm.genres.len(), 2);
        assert_eq!(norm.genres[0].name, "LitRPG");
        assert_eq!(norm.genres[0].better_type, "genre");
        assert_eq!(norm.genres[1].name, "Humor");
        assert_eq!(norm.genres[1].better_type, "genre"); // derived from type === "Genres"

        // Series
        assert_eq!(norm.series.len(), 1);
        assert_eq!(norm.series[0].name, "Dungeon Crawler Carl");
        assert_eq!(norm.series[0].position.as_deref(), Some("1"));

        // Defaults
        assert_eq!(norm.region, "us");
        assert_eq!(norm.regions, vec!["us"]);
        assert_eq!(norm.language, "english");
        assert_eq!(norm.book_format, "unabridged");
        assert_eq!(norm.content_type, "Product");
    }

    #[test]
    fn test_normalize_book_empty_fallbacks() {
        let client = LibexClient::new(32);
        let raw = json!({});

        let norm = client.normalize_book(&raw);
        assert_eq!(norm.asin, "");
        assert_eq!(norm.title, "Untitled Audiobook");
        assert_eq!(norm.rating, None);
        assert_eq!(norm.num_ratings, 0);
        assert_eq!(norm.num_reviews, 0);
        assert_eq!(norm.summary, "");
        assert_eq!(norm.region, "us");
        assert_eq!(norm.regions, vec!["us"]);
        assert_eq!(norm.language, "english");
        assert_eq!(norm.book_format, "unabridged");
    }
}
