use std::collections::HashMap;
use std::sync::Arc;
use std::time::{Duration, Instant};
use tokio::sync::{Mutex, Semaphore};

/// Enforces per-host interval spacing and global concurrency limits.
#[derive(Clone)]
pub struct TrafficController {
    global_gate: Arc<Semaphore>,
    host_last_request: Arc<Mutex<HashMap<String, Instant>>>,
    host_semaphores: Arc<Mutex<HashMap<String, Arc<Semaphore>>>>,
}

impl TrafficController {
    pub fn new(max_global_concurrent: usize) -> Self {
        Self {
            global_gate: Arc::new(Semaphore::new(max_global_concurrent)),
            host_last_request: Arc::new(Mutex::new(HashMap::new())),
            host_semaphores: Arc::new(Mutex::new(HashMap::new())),
        }
    }

    /// Determines minimum time between requests for sensitive shadow libraries.
    /// Matches RaveBSD hostGapMs().
    pub fn host_gap_ms(host: &str) -> u64 {
        let h = host.to_lowercase();
        if h.contains("audiobookbay") {
            1500
        } else if h.contains("annas-archive") {
            1000
        } else if h.contains("mobilism") {
            1000
        } else if h.contains("libgen") {
            300
        } else {
            0
        }
    }

    /// Acquires permission to query the host, waiting if necessary to honor min host gaps.
    pub async fn acquire_permit(&self, host: &str) -> TrafficPermit {
        // 1. Acquire global concurrency slot
        let global_permit = self.global_gate.clone().acquire_owned().await.unwrap();

        // 2. Acquire per-host single concurrency slot
        let host_sem = {
            let mut sems = self.host_semaphores.lock().await;
            sems.entry(host.to_string())
                .or_insert_with(|| Arc::new(Semaphore::new(1)))
                .clone()
        };
        let host_permit = host_sem.acquire_owned().await.unwrap();

        // 3. Enforce spacing
        let gap_ms = Self::host_gap_ms(host);
        if gap_ms > 0 {
            let now = Instant::now();
            let mut last_map = self.host_last_request.lock().await;
            if let Some(last_time) = last_map.get(host) {
                let elapsed = now.duration_since(*last_time);
                let needed = Duration::from_millis(gap_ms);
                if elapsed < needed {
                    tokio::time::sleep(needed - elapsed).await;
                }
            }
            last_map.insert(host.to_string(), Instant::now());
        }

        TrafficPermit {
            _global_permit: global_permit,
            _host_permit: host_permit,
            host: host.to_string(),
            last_map: self.host_last_request.clone(),
        }
    }
}

pub struct TrafficPermit {
    _global_permit: tokio::sync::OwnedSemaphorePermit,
    _host_permit: tokio::sync::OwnedSemaphorePermit,
    host: String,
    last_map: Arc<Mutex<HashMap<String, Instant>>>,
}

impl Drop for TrafficPermit {
    fn drop(&mut self) {
        let host = self.host.clone();
        let map = self.last_map.clone();
        tokio::spawn(async move {
            let mut m = map.lock().await;
            m.insert(host, Instant::now());
        });
    }
}
