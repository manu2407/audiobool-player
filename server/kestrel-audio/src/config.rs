use std::path::PathBuf;

#[derive(Debug, Clone)]
pub struct Config {
    pub bind_host: String,
    pub port: u16,
    pub library_dir: PathBuf,
    pub data_dir: PathBuf,
    pub web_dir: PathBuf,
    pub api_token: Option<String>,
    pub allow_unauthenticated: bool,
    pub default_libex_region: String,
    pub max_ram_mb: u64,
    // Hardware tuning knobs (scale cleanly from 512MB SBCs to high-end PCs)
    pub workers: usize,
    pub blocking_threads: usize,
    pub stream_chunk_kb: usize,
    pub sqlite_cache_kb: i64,
    pub sqlite_mmap_mb: u64,
    pub libex_cache_max: usize,
    // Download engine (native librqbit + segmented HTTP)
    pub incoming_dir: PathBuf,
    pub torrent_state_dir: PathBuf,
    pub max_concurrent_downloads: usize,
    pub download_connections: usize,
    pub download_peer_limit: usize,
    pub download_idle_stop_secs: u64,
    pub max_download_bytes: u64,
}

impl Config {
    pub fn from_env() -> Self {
        let api_token = std::env::var("KESTREL_API_TOKEN")
            .ok()
            .map(|s| s.trim().to_string())
            .filter(|s| !s.is_empty());
        let allow_unauthenticated = matches!(
            std::env::var("KESTREL_ALLOW_UNAUTHENTICATED")
                .ok()
                .map(|s| s.trim().to_ascii_lowercase())
                .as_deref(),
            Some("1" | "true" | "yes")
        );

        Self {
            // Use "0.0.0.0" for LAN+Tailscale, or set to your Tailscale IPv4 ("100.x.y.z")
            bind_host: env_str("KESTREL_BIND", "0.0.0.0"),
            port: env_parse("KESTREL_PORT", 8484),
            library_dir: PathBuf::from(env_str("KESTREL_LIBRARY_DIR", "./audiobooks")),
            data_dir: PathBuf::from(env_str("KESTREL_DATA_DIR", "./data")),
            web_dir: PathBuf::from(env_str("KESTREL_WEB_DIR", "./web")),
            api_token,
            allow_unauthenticated,
            default_libex_region: env_str("KESTREL_LIBEX_REGION", "us"),
            max_ram_mb: env_parse("KESTREL_MAX_RAM_MB", 100),
            workers: env_parse("KESTREL_WORKERS", 2usize).clamp(1, 16),
            blocking_threads: env_parse("KESTREL_BLOCKING_THREADS", 4usize).clamp(1, 32),
            stream_chunk_kb: env_parse("KESTREL_CHUNK_KB", 64usize).clamp(16, 512),
            sqlite_cache_kb: env_parse("KESTREL_SQLITE_CACHE_KB", 4096i64).clamp(1024, 65536),
            sqlite_mmap_mb: env_parse("KESTREL_MMAP_MB", 0u64).clamp(0, 256),
            libex_cache_max: env_parse("KESTREL_LIBEX_CACHE_MAX", 200usize).clamp(32, 4000),
            incoming_dir: PathBuf::from(env_str("KESTREL_INCOMING_DIR", "./data/incoming")),
            torrent_state_dir: PathBuf::from(env_str("KESTREL_TORRENT_STATE_DIR", "./data/torrents")),
            max_concurrent_downloads: env_parse("KESTREL_MAX_DOWNLOADS", 1usize).clamp(1, 4),
            download_connections: env_parse("KESTREL_DOWNLOAD_CONNECTIONS", 4usize).clamp(1, 16),
            download_peer_limit: env_parse("KESTREL_DOWNLOAD_PEERS", 50usize).clamp(10, 200),
            download_idle_stop_secs: env_parse("KESTREL_DOWNLOAD_IDLE_STOP_SECS", 600u64).clamp(60, 86400),
            max_download_bytes: env_parse("KESTREL_MAX_DOWNLOAD_BYTES", 20u64 * 1024 * 1024 * 1024).clamp(64 * 1024 * 1024, 1024u64 * 1024 * 1024 * 1024),
        }
    }
}

fn env_str(key: &str, default: &str) -> String {
    std::env::var(key).unwrap_or_else(|_| default.into())
}

fn env_parse<T: std::str::FromStr>(key: &str, default: T) -> T {
    std::env::var(key)
        .ok()
        .and_then(|v| v.parse().ok())
        .unwrap_or(default)
}
