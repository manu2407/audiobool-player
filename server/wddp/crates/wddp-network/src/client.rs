use crate::circuit_breaker::CircuitBreaker;
use crate::rate_limit::TrafficController;
use crate::safe_fetch::{assert_public_url, SafeFetchError};
use reqwest::header::{HeaderValue, RETRY_AFTER, USER_AGENT};
use std::time::Instant;
use url::Url;

pub const DEFAULT_WDDP_UA: &str = "WDDP/1.0 (+https://github.com/wddp/wddp)";
pub const BROWSER_FALLBACK_UA: &str = "Mozilla/5.0 (X11; Linux x86_64; rv:140.0) Gecko/20100101 Firefox/140.0";

#[derive(Clone)]
pub struct SafeHttpClient {
    client: reqwest::Client,
    traffic: TrafficController,
    circuit_breaker: CircuitBreaker,
    user_agent: String,
}

impl SafeHttpClient {
    pub fn new(
        traffic: TrafficController,
        circuit_breaker: CircuitBreaker,
        use_browser_ua: bool,
    ) -> Self {
        let ua = if use_browser_ua {
            BROWSER_FALLBACK_UA
        } else {
            DEFAULT_WDDP_UA
        };

        let client = reqwest::Client::builder()
            .redirect(reqwest::redirect::Policy::none()) // We manually validate redirects for SSRF
            .timeout(std::time::Duration::from_secs(20))
            .build()
            .expect("Failed to build HTTP client");

        Self {
            client,
            traffic,
            circuit_breaker,
            user_agent: ua.to_string(),
        }
    }

    pub fn circuit_breaker(&self) -> &CircuitBreaker {
        &self.circuit_breaker
    }

    /// Fetches a URL with full SSRF checks, rate limiting, and circuit breaker recording.
    pub async fn get_public(&self, url: &str) -> Result<reqwest::Response, SafeFetchError> {
        let mut current_url = url.to_string();

        for _hop in 0..=5 {
            let validated_url = assert_public_url(&current_url).await?;
            let host = validated_url
                .host_str()
                .ok_or_else(|| SafeFetchError::InvalidUrl("Missing host".to_string()))?
                .to_string();

            // Circuit breaker check
            if !self.circuit_breaker.is_available(&host).await {
                return Err(SafeFetchError::Http(
                    reqwest::Client::new().get("http://localhost").build().unwrap_err(),
                ));
            }

            // Rate limiter acquire
            let _permit = self.traffic.acquire_permit(&host).await;

            let start = Instant::now();
            let mut req = self.client.get(validated_url.clone());
            req = req.header(USER_AGENT, HeaderValue::from_str(&self.user_agent).unwrap());

            let resp = req.send().await;
            let elapsed_ms = start.elapsed().as_millis() as u64;

            match resp {
                Ok(response) => {
                    let status = response.status();

                    // Check for redirects (3xx)
                    if status.is_redirection() {
                        if let Some(loc) = response.headers().get(reqwest::header::LOCATION) {
                            if let Ok(loc_str) = loc.to_str() {
                                let next_url = Url::parse(loc_str)
                                    .or_else(|_| validated_url.join(loc_str))
                                    .map_err(|e| SafeFetchError::InvalidUrl(e.to_string()))?;
                                current_url = next_url.to_string();
                                continue;
                            }
                        }
                    }

                    if status.is_success() {
                        self.circuit_breaker.note_success(&host, elapsed_ms).await;
                        return Ok(response);
                    } else if status == reqwest::StatusCode::TOO_MANY_REQUESTS {
                        let retry_secs = response
                            .headers()
                            .get(RETRY_AFTER)
                            .and_then(|v| v.to_str().ok())
                            .and_then(|v| v.parse::<u64>().ok());
                        self.circuit_breaker.note_rate_limited(&host, retry_secs).await;
                        return Ok(response);
                    } else if status == reqwest::StatusCode::FORBIDDEN {
                        self.circuit_breaker.note_bot_challenge(&host).await;
                        return Ok(response);
                    } else if status.is_server_error() {
                        self.circuit_breaker
                            .note_failure(&host, &format!("HTTP {}", status))
                            .await;
                        return Ok(response);
                    } else {
                        return Ok(response);
                    }
                }
                Err(err) => {
                    self.circuit_breaker
                        .note_failure(&host, &err.to_string())
                        .await;
                    return Err(SafeFetchError::Http(err));
                }
            }
        }

        Err(SafeFetchError::TooManyRedirects)
    }
}
