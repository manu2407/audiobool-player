use crate::circuit_breaker::CircuitBreaker;
use regex::Regex;
use std::collections::HashMap;
use std::sync::Arc;
use tokio::sync::RwLock;
use tracing::{info, warn};

pub const RANK_UP: f32 = 0.0;
pub const RANK_DEGRADED: f32 = 1.0;
pub const RANK_PROTECTED: f32 = 2.0;
pub const RANK_UNKNOWN: f32 = 2.5;
pub const RANK_DOWN: f32 = 3.0;

#[derive(Debug, Clone, PartialEq)]
pub struct SlumDomain {
    pub host: String,
    pub status: String,
    pub rank: f32,
}

pub struct SlumParser;

impl SlumParser {
    pub fn parse(html: &str) -> HashMap<String, Vec<SlumDomain>> {
        let mut sites = HashMap::new();
        let card_re = Regex::new(r#"(?s)<div class="site-card">(.*?)</div>\s*(?:<div class="site-card">|$)"#).unwrap();
        let title_re = Regex::new(r#"class="site-card-title">\s*([^<]+?)\s*<"#).unwrap();
        let domain_re = Regex::new(r#"(?s)<a\s[^>]*href="https?://([^"/]+)[^"]*"[^>]*class="domain-link"[^>]*>.*?status-badge compact (\w+)"#).unwrap();

        for card_cap in card_re.captures_iter(html) {
            let card_content = &card_cap[1];
            if let Some(title_cap) = title_re.captures(card_content) {
                let site_name = title_cap[1].trim().to_lowercase();
                let mut domains = Vec::new();

                for dom_cap in domain_re.captures_iter(card_content) {
                    let host = dom_cap[1].trim().to_lowercase();
                    let status = dom_cap[2].trim().to_lowercase();
                    let rank = match status.as_str() {
                        "up" => RANK_UP,
                        "degraded" => RANK_DEGRADED,
                        "protected" => RANK_PROTECTED,
                        "down" => RANK_DOWN,
                        _ => RANK_UNKNOWN,
                    };
                    domains.push(SlumDomain { host, status, rank });
                }

                if !domains.is_empty() {
                    sites.insert(site_name, domains);
                }
            }
        }

        sites
    }
}

/// Orders mirrors best-first based on latency, cooldown state, and SLUM status.
/// Faithfully reproduces RaveBSD rankMirrors().
pub async fn rank_mirrors(
    static_list: &[String],
    breaker: &CircuitBreaker,
) -> Vec<String> {
    let mut ok_mirrors = Vec::new();

    for (idx, mirror) in static_list.iter().enumerate() {
        let host = mirror
            .replace("https://", "")
            .replace("http://", "")
            .split('/')
            .next()
            .unwrap_or("")
            .to_string();

        if breaker.is_available(&host).await {
            let record = breaker.get_record(&host).await;
            let avg_ms = record.and_then(|r| r.avg_ms);
            ok_mirrors.push((mirror.clone(), host, idx, avg_ms));
        }
    }

    if ok_mirrors.is_empty() {
        return static_list.to_vec();
    }

    // Sort by observed latency; unknown latency goes last; ties broken by static list index
    ok_mirrors.sort_by(|a, b| {
        match (a.3, b.3) {
            (Some(la), Some(lb)) => la.cmp(&lb).then(a.2.cmp(&b.2)),
            (Some(_), None) => std::cmp::Ordering::Less,
            (None, Some(_)) => std::cmp::Ordering::Greater,
            (None, None) => a.2.cmp(&b.2),
        }
    });

    ok_mirrors.into_iter().map(|(m, _, _, _)| m).collect()
}

pub struct MirrorHealthTracker {
    slum_sites: Arc<RwLock<HashMap<String, Vec<SlumDomain>>>>,
    breaker: CircuitBreaker,
}

impl MirrorHealthTracker {
    pub fn new(breaker: CircuitBreaker) -> Self {
        Self {
            slum_sites: Arc::new(RwLock::new(HashMap::new())),
            breaker,
        }
    }

    pub async fn refresh_slum(&self, client: &reqwest::Client) {
        match client.get("https://open-slum.org/").send().await {
            Ok(resp) if resp.status().is_success() => {
                if let Ok(text) = resp.text().await {
                    let sites = SlumParser::parse(&text);
                    if !sites.is_empty() {
                        let mut lock = self.slum_sites.write().await;
                        *lock = sites;
                        info!("Refreshed SLUM mirror status");
                    }
                }
            }
            Ok(resp) => {
                warn!(status = %resp.status(), "open-slum.org answered with error status");
            }
            Err(e) => {
                warn!(error = %e, "Could not reach open-slum.org");
            }
        }
    }

    pub async fn order_mirrors(&self, service: &str, static_list: &[String]) -> Vec<String> {
        let slum_lock = self.slum_sites.read().await;
        if let Some(domains) = slum_lock.get(service) {
            let mut ordered = static_list.to_vec();
            ordered.sort_by(|a, b| {
                let ha = a.replace("https://", "").replace("http://", "");
                let hb = b.replace("https://", "").replace("http://", "");
                let ra = domains.iter().find(|d| d.host == ha).map(|d| d.rank).unwrap_or(RANK_UNKNOWN);
                let rb = domains.iter().find(|d| d.host == hb).map(|d| d.rank).unwrap_or(RANK_UNKNOWN);
                ra.partial_cmp(&rb).unwrap_or(std::cmp::Ordering::Equal)
            });
            rank_mirrors(&ordered, &self.breaker).await
        } else {
            rank_mirrors(static_list, &self.breaker).await
        }
    }
}
