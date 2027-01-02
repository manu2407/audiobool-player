use async_trait::async_trait;
use serde::Deserialize;
use uuid::Uuid;
use wddp_core::orchestrator::SearchProvider;
use wddp_network::SafeHttpClient;
use wddp_protocol::{
    NormalizedMetadata, ProviderInfo, ResultAvailability, ResultLinks, ScoreInfo, SearchQuery,
    SearchResult, PROTOCOL_VERSION,
};

pub struct ArchiveProvider {
    client: SafeHttpClient,
}

impl ArchiveProvider {
    pub fn new(client: SafeHttpClient) -> Self {
        Self { client }
    }
}

#[derive(Debug, Deserialize)]
struct ArchiveSearchResponse {
    #[serde(default)]
    response: Option<ArchiveDocsWrapper>,
}

#[derive(Debug, Deserialize)]
struct ArchiveDocsWrapper {
    #[serde(default)]
    docs: Vec<ArchiveDoc>,
}

#[allow(dead_code)]
#[derive(Debug, Deserialize)]
struct ArchiveDoc {
    #[serde(default)]
    identifier: Option<String>,
    #[serde(default)]
    title: Option<String>,
    #[serde(default)]
    creator: Option<serde_json::Value>,
    #[serde(default)]
    year: Option<serde_json::Value>,
    #[serde(default)]
    format: Option<serde_json::Value>,
    #[serde(default)]
    language: Option<serde_json::Value>,
}

#[async_trait]
impl SearchProvider for ArchiveProvider {
    fn id(&self) -> &str {
        "archive"
    }

    fn name(&self) -> &str {
        "Internet Archive"
    }

    fn media_types(&self) -> Vec<String> {
        vec!["ebook".to_string(), "audiobook".to_string()]
    }

    fn has_magnets(&self) -> bool {
        false
    }

    async fn search(&self, query: &SearchQuery) -> Result<Vec<SearchResult>, String> {
        let is_audio = matches!(query.media_type, wddp_protocol::MediaType::Audiobook);
        let media_type = if is_audio { "audio" } else { "texts" };
        let encoded_q = urlencoding::encode(&query.text);

        let url = format!(
            "https://archive.org/advancedsearch.php?q={}+AND+mediatype:{}+AND+NOT+collection:(inlibrary+OR+printdisabled)+AND+NOT+access-restricted-item:true&fl[]=identifier,title,creator,year,format,downloads,language&sort[]=downloads+desc&rows=15&page=1&output=json",
            encoded_q, media_type
        );

        let resp = self
            .client
            .get_public(&url)
            .await
            .map_err(|e| e.to_string())?;

        let data: ArchiveSearchResponse = resp.json().await.map_err(|e| e.to_string())?;
        let docs = data.response.map(|r| r.docs).unwrap_or_default();

        let preferred_formats = if is_audio {
            vec!["mp3", "m4b", "flac", "ogg"]
        } else {
            vec!["epub", "pdf", "mobi", "djvu", "txt"]
        };

        let mut results = Vec::new();
        for doc in docs {
            let identifier = match doc.identifier {
                Some(ref id) if !id.trim().is_empty() => id.trim(),
                _ => continue,
            };

            let title = doc.title.unwrap_or_else(|| "Unknown Title".to_string());
            let author = match doc.creator {
                Some(serde_json::Value::Array(arr)) => arr
                    .iter()
                    .filter_map(|v| v.as_str())
                    .collect::<Vec<_>>()
                    .join(", "),
                Some(serde_json::Value::String(s)) => s,
                _ => String::new(),
            };

            let year = doc
                .year
                .and_then(|y| y.as_str().map(|s| s.to_string()).or_else(|| y.as_u64().map(|n| n.to_string())))
                .and_then(|s| s.get(0..4).and_then(|sub| sub.parse::<u32>().ok()));

            let formats_list = match doc.format {
                Some(serde_json::Value::Array(arr)) => arr
                    .iter()
                    .filter_map(|v| v.as_str().map(|s| s.to_lowercase()))
                    .collect(),
                Some(serde_json::Value::String(s)) => vec![s.to_lowercase()],
                _ => Vec::new(),
            };

            let best_format = preferred_formats
                .iter()
                .find(|pref| formats_list.iter().any(|f| f.contains(*pref)))
                .map(|s| s.to_string())
                .unwrap_or_else(|| if is_audio { "mp3".to_string() } else { "epub".to_string() });

            let cover_url = format!("https://archive.org/services/img/{}", identifier);
            let source_page = format!("https://archive.org/details/{}", identifier);

            results.push(SearchResult {
                id: format!("wddp_ia_{}", Uuid::new_v4().simple()),
                protocol: PROTOCOL_VERSION.to_string(),
                metadata: NormalizedMetadata {
                    title,
                    author,
                    narrator: None,
                    series: None,
                    series_number: None,
                    year,
                    format: Some(best_format),
                    filesize_bytes: None,
                    filesize_display: None,
                    language: None,
                    isbn: None,
                    publisher: Some("Internet Archive".to_string()),
                    abridged: Some(false),
                    bitrate: None,
                },
                provider: ProviderInfo {
                    id: "archive".to_string(),
                    name: "Internet Archive".to_string(),
                    media_type: if is_audio { "audiobook".to_string() } else { "ebook".to_string() },
                },
                links: ResultLinks {
                    source_page: Some(source_page),
                    cover_url: Some(cover_url),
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
