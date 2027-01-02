use std::collections::HashMap;
use std::sync::Arc;
use std::time::{Duration, Instant};
use tokio::sync::RwLock;
use wddp_protocol::SearchResult;

struct CacheEntry {
    results: Vec<SearchResult>,
    created_at: Instant,
}

#[derive(Clone)]
pub struct SearchCache {
    ttl: Duration,
    entries: Arc<RwLock<HashMap<String, CacheEntry>>>,
}

impl SearchCache {
    pub fn new(ttl_secs: u64) -> Self {
        Self {
            ttl: Duration::from_secs(ttl_secs),
            entries: Arc::new(RwLock::new(HashMap::new())),
        }
    }

    pub async fn get(&self, key: &str) -> Option<Vec<SearchResult>> {
        let lock = self.entries.read().await;
        if let Some(entry) = lock.get(key) {
            if entry.created_at.elapsed() < self.ttl {
                return Some(entry.results.clone());
            }
        }
        None
    }

    pub async fn put(&self, key: &str, results: Vec<SearchResult>) {
        let mut lock = self.entries.write().await;
        // Basic cap on cache size to keep low memory footprint
        if lock.len() > 200 {
            lock.retain(|_, v| v.created_at.elapsed() < self.ttl);
        }
        lock.insert(
            key.to_string(),
            CacheEntry {
                results,
                created_at: Instant::now(),
            },
        );
    }
}
