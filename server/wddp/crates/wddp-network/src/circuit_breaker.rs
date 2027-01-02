use chrono::{DateTime, Duration as ChronoDuration, Utc};
use std::collections::HashMap;
use std::sync::Arc;
use tokio::sync::Mutex;
use tracing::warn;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum HostStatus {
    Healthy,
    CoolingDown,
    VerificationRequired,
}

#[derive(Debug, Clone)]
pub struct HostRecord {
    pub fails: u32,
    pub cool_until: Option<DateTime<Utc>>,
    pub avg_ms: Option<u64>,
    pub status: HostStatus,
}

impl Default for HostRecord {
    fn default() -> Self {
        Self {
            fails: 0,
            cool_until: None,
            avg_ms: None,
            status: HostStatus::Healthy,
        }
    }
}

#[derive(Clone, Default)]
pub struct CircuitBreaker {
    hosts: Arc<Mutex<HashMap<String, HostRecord>>>,
}

impl CircuitBreaker {
    pub fn new() -> Self {
        Self {
            hosts: Arc::new(Mutex::new(HashMap::new())),
        }
    }

    /// Checks if a host is currently blocked or cooling down.
    pub async fn is_available(&self, host: &str) -> bool {
        let hosts = self.hosts.lock().await;
        if let Some(record) = hosts.get(host) {
            if let Some(until) = record.cool_until {
                if Utc::now() < until {
                    return false;
                }
            }
        }
        true
    }

    /// Records a successful response and updates the running average latency.
    pub async fn note_success(&self, host: &str, elapsed_ms: u64) {
        let mut hosts = self.hosts.lock().await;
        let record = hosts.entry(host.to_string()).or_default();
        record.fails = 0;
        record.status = HostStatus::Healthy;
        record.cool_until = None;
        record.avg_ms = match record.avg_ms {
            Some(prev) => Some(((prev as f64 * 0.7) + (elapsed_ms as f64 * 0.3)).round() as u64),
            None => Some(elapsed_ms),
        };
    }

    /// Records a failure. After 3 consecutive failures, imposes a 5-minute cooldown.
    pub async fn note_failure(&self, host: &str, reason: &str) {
        warn!(host = host, reason = reason, "Host failure noted");
        let mut hosts = self.hosts.lock().await;
        let record = hosts.entry(host.to_string()).or_default();
        record.fails += 1;
        if record.fails >= 3 {
            record.status = HostStatus::CoolingDown;
            record.cool_until = Some(Utc::now() + ChronoDuration::minutes(5));
            record.fails = 0;
            warn!(host = host, "Host placed on 5-minute cooldown");
        }
    }

    /// Handles an HTTP 429 (Rate Limited) response.
    pub async fn note_rate_limited(&self, host: &str, retry_after_secs: Option<u64>) {
        let secs = retry_after_secs.unwrap_or(60).max(10);
        warn!(host = host, cooldown_secs = secs, "Host 429 Rate Limited");
        let mut hosts = self.hosts.lock().await;
        let record = hosts.entry(host.to_string()).or_default();
        record.status = HostStatus::CoolingDown;
        record.cool_until = Some(Utc::now() + ChronoDuration::seconds(secs as i64));
    }

    /// Handles an HTTP 403 or bot challenge. Stops all requests and imposes a 10-minute cooldown.
    pub async fn note_bot_challenge(&self, host: &str) {
        warn!(host = host, "Host presented bot verification challenge");
        let mut hosts = self.hosts.lock().await;
        let record = hosts.entry(host.to_string()).or_default();
        record.status = HostStatus::VerificationRequired;
        record.cool_until = Some(Utc::now() + ChronoDuration::minutes(10));
    }

    pub async fn get_record(&self, host: &str) -> Option<HostRecord> {
        self.hosts.lock().await.get(host).cloned()
    }

    pub async fn get_all(&self) -> HashMap<String, HostRecord> {
        self.hosts.lock().await.clone()
    }
}
