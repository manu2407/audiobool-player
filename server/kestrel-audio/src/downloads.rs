use std::{
    collections::HashMap,
    path::Path,
    sync::{
        atomic::{AtomicU64, Ordering},
        Arc,
    },
    time::{Duration, Instant},
};

use futures::StreamExt;
use librqbit::{
    api::TorrentIdOrHash, AddTorrent, AddTorrentOptions, ManagedTorrent, Session, SessionOptions,
    TorrentStatsState,
};
use serde::{Deserialize, Serialize};
use tokio::{
    io::{AsyncSeekExt, AsyncWriteExt},
    sync::{Mutex, Semaphore},
};
use tokio_util::sync::CancellationToken;
use tracing::{info, warn};
use std::net::IpAddr;

fn is_private_ip(ip: IpAddr) -> bool {
    match ip {
        IpAddr::V4(ipv4) => {
            ipv4.is_loopback()
                || ipv4.is_private()
                || ipv4.is_link_local()
                || ipv4.is_broadcast()
                || ipv4.is_documentation()
                || ipv4.is_unspecified()
        }
        IpAddr::V6(ipv6) => ipv6.is_loopback() || ipv6.is_unspecified(),
    }
}

pub async fn assert_public_url(raw_url: &str) -> Result<url::Url, String> {
    let parsed = url::Url::parse(raw_url).map_err(|e| format!("Invalid URL: {e}"))?;
    if parsed.scheme() != "http" && parsed.scheme() != "https" {
        return Err(format!("Invalid protocol: {}", parsed.scheme()));
    }
    let host_str = parsed.host_str().ok_or_else(|| "Missing host".to_string())?;
    if let Ok(ip) = host_str.parse::<IpAddr>() {
        if is_private_ip(ip) {
            return Err(format!("Private IP blocked: {ip}"));
        }
        return Ok(parsed);
    }
    let addrs: Vec<std::net::SocketAddr> = tokio::net::lookup_host(format!("{}:80", host_str))
        .await
        .map_err(|e| format!("DNS lookup failed for {host_str}: {e}"))?
        .collect();
    if addrs.is_empty() {
        return Err(format!("DNS lookup returned no addresses for {host_str}"));
    }
    for addr in addrs {
        if is_private_ip(addr.ip()) {
            return Err(format!("Private IP blocked: {}", addr.ip()));
        }
    }
    Ok(parsed)
}

use crate::{
    config::Config,
    db::{Database, DownloadJob, NewDownloadJob},
    discovery::Discovery,
    import,
    libex::LibexClient,
};

const EXTRA_TRACKERS: &[&str] = &[
    "udp://tracker.opentrackr.org:1337/announce",
    "udp://open.stealth.si:80/announce",
    "udp://tracker.torrent.eu.org:451/announce",
    "udp://exodus.desync.com:6969/announce",
    "udp://tracker.moeking.me:6969/announce",
];

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ResolvedSource {
    pub magnet_uri: String,
    pub info_hash: String,
    pub trackers: Vec<String>,
    pub author: Option<String>,
    pub narrator: Option<String>,
    pub format: Option<String>,
    pub filesize_display: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub direct_url: Option<String>,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AcquireInput {
    #[serde(default)]
    pub title: String,
    #[serde(default)]
    pub author: String,
    #[serde(default)]
    pub narrator: String,
    pub asin: Option<String>,
    pub cover_url: Option<String>,
    pub source_page: Option<String>,
    pub magnet: Option<String>,
    pub direct_url: Option<String>,
    pub source: Option<String>,
}

pub struct DownloadManager {
    inner: Arc<Inner>,
}

struct Inner {
    db: Arc<Database>,
    config: Arc<Config>,
    discovery: Arc<Discovery>,
    libex: Arc<LibexClient>,
    http: reqwest::Client,
    session: Mutex<Option<Arc<Session>>>,
    active: Mutex<HashMap<String, ActiveJob>>,
    semaphore: Arc<Semaphore>,
    last_activity: Mutex<Instant>,
}

enum ActiveJob {
    Torrent {
        handle: Arc<ManagedTorrent>,
        torrent_id: usize,
        cancel: CancellationToken,
    },
    Direct {
        cancel: CancellationToken,
    },
}

impl DownloadManager {
    pub fn new(
        db: Arc<Database>,
        config: Arc<Config>,
        discovery: Arc<Discovery>,
        libex: Arc<LibexClient>,
    ) -> Self {
        let http = reqwest::Client::builder()
            .connect_timeout(Duration::from_secs(15))
            // Per-read inactivity timeout: a long download must not be killed
            // just because the whole transfer takes more than a few minutes.
            .read_timeout(Duration::from_secs(60))
            .pool_max_idle_per_host(4)
            .redirect(reqwest::redirect::Policy::none())
            .user_agent("KestrelAudiobookServer/0.2")
            .build()
            .expect("download HTTP client");

        let max_concurrent = config.max_concurrent_downloads.max(1);

        Self {
            inner: Arc::new(Inner {
                db,
                config,
                discovery,
                libex,
                http,
                session: Mutex::new(None),
                active: Mutex::new(HashMap::new()),
                semaphore: Arc::new(Semaphore::new(max_concurrent)),
                last_activity: Mutex::new(Instant::now()),
            }),
        }
    }

    pub fn start_background_tasks(&self) {
        let inner = self.inner.clone();
        tokio::spawn(async move {
            if let Ok(jobs) = inner.db.recover_download_jobs() {
                for job in jobs {
                    info!(job = %job.id, title = %job.title, "Resuming download job");
                    spawn_job(inner.clone(), job.id);
                }
            }
            idle_reaper(inner).await;
        });
    }

    /// One-click acquire. Resolves an AudiobookBay source page on demand when
    /// no magnet is supplied, creates the job, and starts the download.
    pub async fn acquire(&self, mut input: AcquireInput) -> Result<DownloadJob, String> {
        let mut magnet = input.magnet.take().filter(|m| !m.trim().is_empty());
        let mut direct_url = input.direct_url.take().filter(|u| !u.trim().is_empty());

        if input.title.trim().is_empty() {
            if let Some(m) = magnet.as_deref() {
                input.title = extract_magnet_name(m).unwrap_or_else(|| "Torrent Download".to_string());
            } else {
                return Err("title is required".to_string());
            }
        }

        if magnet.is_none() && direct_url.is_none() {
            let source_page = input
                .source_page
                .as_deref()
                .ok_or_else(|| "magnet, directUrl or sourcePage is required".to_string())?;
            let resolved = self.inner.discovery.resolve(source_page, &input.title).await?;
            if input.author.trim().is_empty() {
                if let Some(a) = resolved.author {
                    input.author = a;
                }
            }
            if input.narrator.trim().is_empty() {
                if let Some(n) = resolved.narrator {
                    input.narrator = n;
                }
            }
            if !resolved.magnet_uri.is_empty() {
                magnet = Some(resolved.magnet_uri);
            } else if let Some(du) = resolved.direct_url {
                direct_url = Some(du);
            }
        }

        let info_hash = if let Some(m) = magnet.as_deref() {
            validate_magnet(m)?
        } else {
            let url = direct_url.as_deref().unwrap();
            assert_public_url(url)
                .await
                .map_err(|e| format!("Unsafe direct URL: {e}"))?;
            None
        };

        let job_id = uuid::Uuid::new_v4().to_string();
        let incoming_dir = self.inner.config.incoming_dir.join(&job_id);
        std::fs::create_dir_all(&incoming_dir)
            .map_err(|e| format!("Could not create incoming directory: {e}"))?;

        let job = self
            .inner
            .db
            .insert_download_job(&NewDownloadJob {
                id: job_id,
                title: input.title.trim().to_string(),
                author: input.author.trim().to_string(),
                narrator: input.narrator.trim().to_string(),
                asin: input.asin,
                cover_url: input.cover_url,
                source: input.source.unwrap_or_else(|| "audiobookbay".to_string()),
                source_page: input.source_page,
                magnet,
                direct_url,
                info_hash,
                incoming_dir: incoming_dir.to_string_lossy().to_string(),
            })
            .map_err(|e| e.to_string())?;

        spawn_job(self.inner.clone(), job.id.clone());
        Ok(job)
    }

    pub async fn pause(&self, id: &str) -> Result<(), String> {
        self.inner
            .db
            .get_download_job(id)
            .map_err(|e| e.to_string())?
            .ok_or_else(|| "Download not found".to_string())?;

        let removed = self.inner.active.lock().await.remove(id);
        if let Some(active) = removed {
            match active {
                ActiveJob::Torrent {
                    torrent_id, cancel, ..
                } => {
                    // Stop the torrent and release its memory. Files stay on
                    // disk and fastresume picks them up when the job resumes.
                    cancel.cancel();
                    if let Some(session) = self.inner.session.lock().await.as_ref() {
                        let _ = session
                            .delete(TorrentIdOrHash::Id(torrent_id), false)
                            .await;
                    }
                }
                ActiveJob::Direct { cancel } => cancel.cancel(),
            }
        }
        self.inner
            .db
            .set_download_status(id, "paused", None)
            .map_err(|e| e.to_string())?;
        Ok(())
    }

    pub async fn resume(&self, id: &str) -> Result<(), String> {
        let job = self
            .inner
            .db
            .get_download_job(id)
            .map_err(|e| e.to_string())?
            .ok_or_else(|| "Download not found".to_string())?;

        let active = self.inner.active.lock().await;
        if let Some(ActiveJob::Torrent { handle, cancel, .. }) = active.get(id) {
            let session = self.inner.session.lock().await.clone();
            if let Some(session) = session {
                session.unpause(handle).await.map_err(|e| e.to_string())?;
                drop(active);
                self.inner
                    .db
                    .set_download_status(id, "downloading", None)
                    .map_err(|e| e.to_string())?;
                return Ok(());
            }
            // The idle reaper stopped the torrent session; restart the job.
            cancel.cancel();
            drop(active);
            self.inner.active.lock().await.remove(id);
            self.inner
                .db
                .set_download_status(id, "queued", None)
                .map_err(|e| e.to_string())?;
            spawn_job(self.inner.clone(), id.to_string());
            return Ok(());
        }
        drop(active);

        if job.status == "paused" || job.status == "failed" {
            self.inner
                .db
                .set_download_status(id, "queued", None)
                .map_err(|e| e.to_string())?;
            spawn_job(self.inner.clone(), id.to_string());
        }
        Ok(())
    }

    pub async fn retry(&self, id: &str) -> Result<(), String> {
        let job = self
            .inner
            .db
            .get_download_job(id)
            .map_err(|e| e.to_string())?
            .ok_or_else(|| "Download not found".to_string())?;
        if job.status == "downloading" || job.status == "queued" {
            return Ok(());
        }
        self.inner
            .db
            .update_download_progress(id, 0, 0, 0, None)
            .map_err(|e| e.to_string())?;
        self.inner
            .db
            .set_download_status(id, "queued", None)
            .map_err(|e| e.to_string())?;
        spawn_job(self.inner.clone(), id.to_string());
        Ok(())
    }

    pub async fn cancel(&self, id: &str) -> Result<(), String> {
        let job = self
            .inner
            .db
            .get_download_job(id)
            .map_err(|e| e.to_string())?
            .ok_or_else(|| "Download not found".to_string())?;

        // Mark cancelled first so a worker waking from the token cannot
        // briefly overwrite the state with "failed".
        self.inner
            .db
            .set_download_status(id, "cancelled", None)
            .map_err(|e| e.to_string())?;

        let removed = self.inner.active.lock().await.remove(id);
        if let Some(active) = removed {
            match active {
                ActiveJob::Torrent {
                    torrent_id, cancel, ..
                } => {
                    cancel.cancel();
                    if let Some(session) = self.inner.session.lock().await.as_ref() {
                        let _ = session
                            .delete(TorrentIdOrHash::Id(torrent_id), true)
                            .await;
                    }
                }
                ActiveJob::Direct { cancel } => cancel.cancel(),
            }
        }
        let _ = tokio::fs::remove_dir_all(&job.incoming_dir).await;
        Ok(())
    }

    pub async fn delete(&self, id: &str) -> Result<(), String> {
        self.cancel(id).await.ok();
        self.inner
            .db
            .delete_download_job(id)
            .map_err(|e| e.to_string())?;
        Ok(())
    }

    async fn ensure_session(inner: &Arc<Inner>) -> Result<Arc<Session>, String> {
        let mut guard = inner.session.lock().await;
        if let Some(s) = guard.as_ref() {
            return Ok(s.clone());
        }

        let listen = librqbit::ListenerOptions {
            listen_addr: "0.0.0.0:0".parse().unwrap(),
            enable_upnp_port_forwarding: false,
            ipv4_only: true,
            ..Default::default()
        };

        let opts = SessionOptions {
            dht: Some(librqbit::DhtSessionConfig {
                persistence: None,
                ..Default::default()
            }),
            listen: Some(listen),
            fastresume: true,
            persistence: Some(librqbit::SessionPersistenceConfig::Json {
                folder: Some(inner.config.torrent_state_dir.clone()),
            }),
            concurrent_init_limit: Some(1),
            runtime_worker_threads: Some(inner.config.workers),
            peer_limit: Some(inner.config.download_peer_limit),
            disable_local_service_discovery: true,
            ipv4_only: true,
            client_name_and_version: Some("Kestrel".to_string()),
            ..Default::default()
        };

        std::fs::create_dir_all(&inner.config.torrent_state_dir)
            .map_err(|e| format!("torrent state dir: {e}"))?;

        let session = Session::new_with_opts(inner.config.incoming_dir.clone(), opts)
            .await
            .map_err(|e| format!("Could not start torrent session: {e}"))?;
        info!("librqbit session started");
        *guard = Some(session.clone());
        Ok(session)
    }
}

fn spawn_job(inner: Arc<Inner>, job_id: String) {
    tokio::spawn(async move {
        if let Err(err) = run_job(inner.clone(), &job_id).await {
            // A pause or cancel tears the worker down on purpose; never turn
            // that into a failure that overwrites the requested state.
            let keep_status = inner
                .db
                .get_download_job(&job_id)
                .ok()
                .flatten()
                .map(|j| matches!(j.status.as_str(), "paused" | "cancelled" | "imported"))
                .unwrap_or(false);
            if keep_status {
                info!(job = %job_id, reason = %err, "Download worker stopped");
            } else {
                warn!(job = %job_id, error = %err, "Download job failed");
                let _ = inner.db.set_download_status(&job_id, "failed", Some(&err));
            }
        }
        let mut active = inner.active.lock().await;
        active.remove(&job_id);
        drop(active);
        *inner.last_activity.lock().await = Instant::now();
    });
}

async fn run_job(inner: Arc<Inner>, job_id: &str) -> Result<(), String> {
    let permit = inner
        .semaphore
        .clone()
        .acquire_owned()
        .await
        .map_err(|_| "download queue closed".to_string())?;

    let job = inner
        .db
        .get_download_job(job_id)
        .map_err(|e| e.to_string())?
        .ok_or_else(|| "Download not found".to_string())?;
    if job.status != "queued" {
        return Ok(());
    }

    *inner.last_activity.lock().await = Instant::now();

    let result = if let Some(magnet) = job.magnet.clone() {
        run_torrent(inner.clone(), &job, magnet).await
    } else if let Some(url) = job.direct_url.clone() {
        run_direct(inner.clone(), &job, url).await
    } else {
        Err("Job has neither magnet nor direct URL".to_string())
    };

    let result = match result {
        Ok(()) => finish_job(inner.clone(), &job).await,
        Err(e) => Err(e),
    };

    drop(permit);
    result
}

async fn run_torrent(inner: Arc<Inner>, job: &DownloadJob, magnet: String) -> Result<(), String> {
    inner
        .db
        .set_download_status(&job.id, "resolving", None)
        .map_err(|e| e.to_string())?;

    let session = DownloadManager::ensure_session(&inner).await?;

    let trackers: Vec<String> = EXTRA_TRACKERS.iter().map(|s| s.to_string()).collect();
    let opts = AddTorrentOptions {
        overwrite: true,
        output_folder: Some(job.incoming_dir.clone()),
        trackers: Some(trackers),
        peer_limit: Some(inner.config.download_peer_limit),
        ..Default::default()
    };

    let response = session
        .add_torrent(AddTorrent::from_url(magnet), Some(opts))
        .await
        .map_err(|e| format!("Could not add magnet: {e}"))?;

    let handle = response
        .into_handle()
        .ok_or_else(|| "Torrent was not started".to_string())?;
    let torrent_id = handle.id();

    // The user may have paused or cancelled while magnet metadata resolved.
    let current = inner
        .db
        .get_download_job(&job.id)
        .ok()
        .flatten()
        .map(|j| j.status)
        .unwrap_or_default();
    if current == "cancelled" {
        let _ = session
            .delete(TorrentIdOrHash::Id(torrent_id), true)
            .await;
        return Err("Download cancelled".to_string());
    }

    let cancel = CancellationToken::new();
    {
        let mut active = inner.active.lock().await;
        active.insert(
            job.id.clone(),
            ActiveJob::Torrent {
                handle: handle.clone(),
                torrent_id,
                cancel: cancel.clone(),
            },
        );
    }

    if current == "paused" {
        let _ = session
            .delete(TorrentIdOrHash::Id(torrent_id), false)
            .await;
        return Err("Download paused".to_string());
    }
    inner
        .db
        .set_download_status(&job.id, "downloading", None)
        .map_err(|e| e.to_string())?;

    loop {
        let stats = handle.stats();
        let progress = stats.progress_bytes as i64;
        let total = stats.total_bytes as i64;
        let speed = stats
            .live
            .as_ref()
            .map(|l| l.download_speed.as_bytes() as i64)
            .unwrap_or(0);
        let eta = if speed > 0 && total > progress {
            Some((total - progress) / speed)
        } else {
            None
        };

        let _ = inner
            .db
            .update_download_progress(&job.id, progress, total, speed, eta);

        if stats.finished {
            break;
        }

        if matches!(stats.state, TorrentStatsState::Error) {
            let msg = stats.error.unwrap_or_else(|| "Torrent error".to_string());
            let _ = session
                .delete(TorrentIdOrHash::Id(torrent_id), false)
                .await;
            return Err(msg);
        }

        tokio::select! {
            _ = cancel.cancelled() => {
                let _ = session
                    .delete(TorrentIdOrHash::Id(torrent_id), false)
                    .await;
                return Err("Download paused or cancelled".to_string());
            }
            _ = tokio::time::sleep(Duration::from_secs(1)) => {}
        }
    }

    // Stop seeding and free the in-memory torrent state; files stay on disk.
    let _ = session
        .delete(TorrentIdOrHash::Id(torrent_id), false)
        .await;
    inner.active.lock().await.remove(&job.id);

    inner
        .db
        .update_download_progress(&job.id, 1, 1, 0, Some(0))
        .map_err(|e| e.to_string())?;
    Ok(())
}

async fn run_direct(inner: Arc<Inner>, job: &DownloadJob, url: String) -> Result<(), String> {
    inner
        .db
        .set_download_status(&job.id, "downloading", None)
        .map_err(|e| e.to_string())?;

    let cancel = CancellationToken::new();
    {
        let mut active = inner.active.lock().await;
        active.insert(
            job.id.clone(),
            ActiveJob::Direct {
                cancel: cancel.clone(),
            },
        );
    }

    let result = download_http(inner.clone(), job, &url, cancel).await;
    inner.active.lock().await.remove(&job.id);
    result
}

async fn download_http(
    inner: Arc<Inner>,
    job: &DownloadJob,
    url: &str,
    cancel: CancellationToken,
) -> Result<(), String> {
    // Probe with a one-byte range instead of HEAD: some mirrors reject HEAD
    // and others advertise ranges they do not honor.
    let probe = safe_request(&inner.http, reqwest::Method::GET, url, Some((0, 0))).await?;
    let status = probe.status();
    if !status.is_success() && status != reqwest::StatusCode::PARTIAL_CONTENT {
        return Err(format!("HTTP {status}"));
    }
    let filename = filename_from_response(&probe, url);
    let supports_ranges = status == reqwest::StatusCode::PARTIAL_CONTENT;
    let total = if supports_ranges {
        probe
            .headers()
            .get(reqwest::header::CONTENT_RANGE)
            .and_then(|v| v.to_str().ok())
            .and_then(parse_content_range_total)
            .or_else(|| probe.content_length())
            .unwrap_or(0)
    } else {
        probe.content_length().unwrap_or(0)
    };
    drop(probe);

    if total > inner.config.max_download_bytes {
        return Err(format!(
            "Download is {} bytes, above the configured limit",
            total
        ));
    }

    let dest = Path::new(&job.incoming_dir).join(filename);
    if let Some(parent) = dest.parent() {
        tokio::fs::create_dir_all(parent)
            .await
            .map_err(|e| e.to_string())?;
    }

    let progress = Arc::new(AtomicU64::new(0));

    if supports_ranges && total > 4 * 1024 * 1024 {
        segmented_download(inner.clone(), job, url, &dest, total, progress, cancel).await?;
    } else {
        single_download(inner.clone(), job, url, &dest, total, progress, cancel).await?;
    }

    Ok(())
}

fn parse_content_range_total(value: &str) -> Option<u64> {
    // Format: "bytes 0-0/12345" (the total may be "*").
    let total = value.rsplit('/').next()?.trim();
    total.parse().ok()
}

async fn single_download(
    inner: Arc<Inner>,
    job: &DownloadJob,
    url: &str,
    dest: &Path,
    total: u64,
    progress: Arc<AtomicU64>,
    cancel: CancellationToken,
) -> Result<(), String> {
    let resp = safe_request(&inner.http, reqwest::Method::GET, url, None).await?;
    if !resp.status().is_success() {
        return Err(format!("HTTP {}", resp.status()));
    }
    let mut file = tokio::fs::File::create(dest)
        .await
        .map_err(|e| e.to_string())?;
    let mut stream = resp.bytes_stream();
    let mut tick = tokio::time::interval(Duration::from_secs(1));
    let started = Instant::now();

    loop {
        tokio::select! {
            _ = cancel.cancelled() => return Err("Download paused".to_string()),
            _ = tick.tick() => {
                let done = progress.load(Ordering::Relaxed);
                let speed = (done as f64 / started.elapsed().as_secs_f64().max(0.1)) as i64;
                let eta = if speed > 0 && total > done { Some(((total - done) / speed as u64) as i64) } else { None };
                let _ = inner.db.update_download_progress(&job.id, done as i64, total as i64, speed, eta);
            }
            chunk = stream.next() => {
                match chunk {
                    Some(Ok(bytes)) => {
                        file.write_all(&bytes).await.map_err(|e| e.to_string())?;
                        let done = progress.fetch_add(bytes.len() as u64, Ordering::Relaxed)
                            + bytes.len() as u64;
                        if done > inner.config.max_download_bytes {
                            return Err("Download exceeded the configured size limit".to_string());
                        }
                    }
                    Some(Err(e)) => return Err(format!("Download stream error: {e}")),
                    None => break,
                }
            }
        }
    }

    file.flush().await.map_err(|e| e.to_string())?;
    let done = progress.load(Ordering::Relaxed);
    if total > 0 && done != total {
        return Err(format!("Incomplete download: {done}/{total} bytes"));
    }
    let _ = inner
        .db
        .update_download_progress(&job.id, done as i64, done.max(total) as i64, 0, Some(0));
    Ok(())
}

#[allow(clippy::too_many_arguments)]
async fn segmented_download(
    inner: Arc<Inner>,
    job: &DownloadJob,
    url: &str,
    dest: &Path,
    total: u64,
    progress: Arc<AtomicU64>,
    cancel: CancellationToken,
) -> Result<(), String> {
    let parts = inner.config.download_connections.max(1).min(16) as u64;
    let chunk = total / parts;

    let file = tokio::fs::File::create(dest)
        .await
        .map_err(|e| e.to_string())?;
    file.set_len(total).await.map_err(|e| e.to_string())?;
    drop(file);

    let mut join_set = tokio::task::JoinSet::new();
    for i in 0..parts {
        let start = i * chunk;
        let end = if i == parts - 1 { total - 1 } else { (i + 1) * chunk - 1 };
        let client = inner.http.clone();
        let url = url.to_string();
        let dest = dest.to_path_buf();
        let progress = progress.clone();
        let cancel = cancel.clone();

        join_set.spawn(async move {
            let resp = safe_request(
                &client,
                reqwest::Method::GET,
                &url,
                Some((start, end)),
            )
            .await?;
            if resp.status() != reqwest::StatusCode::PARTIAL_CONTENT {
                return Err(format!(
                    "Server ignored byte range {start}-{end} (HTTP {})",
                    resp.status()
                ));
            }

            let mut file = tokio::fs::OpenOptions::new()
                .write(true)
                .open(&dest)
                .await
                .map_err(|e| e.to_string())?;
            file.seek(std::io::SeekFrom::Start(start))
                .await
                .map_err(|e| e.to_string())?;

            let mut stream = resp.bytes_stream();
            let mut written = 0u64;
            loop {
                tokio::select! {
                    _ = cancel.cancelled() => return Err("Download paused".to_string()),
                    chunk = stream.next() => {
                        match chunk {
                            Some(Ok(bytes)) => {
                                file.write_all(&bytes).await.map_err(|e| e.to_string())?;
                                written += bytes.len() as u64;
                                progress.fetch_add(bytes.len() as u64, Ordering::Relaxed);
                            }
                            Some(Err(e)) => return Err(format!("Segment error: {e}")),
                            None => break,
                        }
                    }
                }
            }
            if written != end - start + 1 {
                return Err(format!(
                    "Segment incomplete: {written}/{} bytes",
                    end - start + 1
                ));
            }
            Ok::<(), String>(())
        });
    }

    let mut tick = tokio::time::interval(Duration::from_secs(1));
    let started = Instant::now();
    let mut failed: Option<String> = None;

    loop {
        tokio::select! {
            _ = cancel.cancelled() => {
                join_set.abort_all();
                return Err("Download paused".to_string());
            }
            _ = tick.tick() => {
                let done = progress.load(Ordering::Relaxed);
                let speed = (done as f64 / started.elapsed().as_secs_f64().max(0.1)) as i64;
                let eta = if speed > 0 && total > done { Some(((total - done) / speed as u64) as i64) } else { None };
                let _ = inner.db.update_download_progress(&job.id, done as i64, total as i64, speed, eta);
            }
            res = join_set.join_next() => {
                match res {
                    None => break,
                    Some(Ok(Ok(()))) => {}
                    Some(Ok(Err(e))) => { failed = Some(e); join_set.abort_all(); break; }
                    Some(Err(e)) => { failed = Some(e.to_string()); join_set.abort_all(); break; }
                }
            }
        }
    }

    if let Some(e) = failed {
        return Err(e);
    }
    let done = progress.load(Ordering::Relaxed);
    if done != total {
        return Err(format!("Incomplete download: {done}/{total} bytes"));
    }
    let _ = inner
        .db
        .update_download_progress(&job.id, done as i64, total as i64, 0, Some(0));
    Ok(())
}

async fn finish_job(inner: Arc<Inner>, job: &DownloadJob) -> Result<(), String> {
    inner
        .db
        .set_download_status(&job.id, "importing", None)
        .map_err(|e| e.to_string())?;

    let config = inner.config.clone();
    let db = inner.db.clone();
    let job_for_import = job.clone();
    let outcome =
        tokio::task::spawn_blocking(move || import::import_download(&config, &db, &job_for_import))
            .await
            .map_err(|e| format!("Import task failed: {e}"))?
            .map_err(|e| format!("Import failed: {e}"))?;

    // Prefer the LibexDB cover, then the source cover, then embedded art.
    if let Some(url) = job.cover_url.as_deref() {
        if let Ok(resp) = safe_request(&inner.http, reqwest::Method::GET, url, None).await {
            if let Ok(bytes) = resp.bytes().await {
                if bytes.len() < 8 * 1024 * 1024 {
                    let ext = if bytes.starts_with(b"\x89PNG") { "png" } else { "jpg" };
                    let path = inner
                        .config
                        .data_dir
                        .join("covers")
                        .join(format!("{}.{ext}", outcome.book_id));
                    let _ = std::fs::write(path, bytes);
                }
            }
        }
    }

    // Enrich from LibexDB when the book came from a LibexDB result.
    if let Some(asin) = job.asin.as_deref() {
        if let Ok(detail) = inner
            .libex
            .fetch_book_with_chapters(asin, &inner.config.default_libex_region)
            .await
        {
            let _ = inner.db.apply_libex_match(&outcome.book_id, &detail);
        }
    }

    inner
        .db
        .finish_download(&job.id, &outcome.book_id)
        .map_err(|e| e.to_string())?;

    let _ = tokio::fs::remove_dir_all(&job.incoming_dir).await;
    info!(
        job = %job.id,
        book = %outcome.book_id,
        dir = %outcome.dest_dir.display(),
        "Download imported"
    );
    Ok(())
}

async fn idle_reaper(inner: Arc<Inner>) {
    let idle_limit = Duration::from_secs(inner.config.download_idle_stop_secs);
    loop {
        tokio::time::sleep(Duration::from_secs(60)).await;
        let active_empty = inner.active.lock().await.is_empty();
        let queued_work = inner.db.active_download_count().unwrap_or(0) > 0;
        if !active_empty || queued_work {
            continue;
        }
        let idle_for = inner.last_activity.lock().await.elapsed();
        if idle_for < idle_limit {
            continue;
        }
        let mut guard = inner.session.lock().await;
        if let Some(session) = guard.take() {
            session.stop().await;
            info!("Stopped idle librqbit session to release memory");
        }
    }
}

/// Manual redirect handling so every hop is checked against the SSRF guard.
async fn safe_request(
    client: &reqwest::Client,
    method: reqwest::Method,
    url: &str,
    range: Option<(u64, u64)>,
) -> Result<reqwest::Response, String> {
    let mut current = url.to_string();
    for _ in 0..=5 {
        assert_public_url(&current)
            .await
            .map_err(|e| format!("Unsafe URL: {e}"))?;
        let mut req = client.request(method.clone(), &current);
        if let Some((start, end)) = range {
            req = req.header(
                reqwest::header::RANGE,
                format!("bytes={start}-{end}"),
            );
        }
        let resp = req.send().await.map_err(|e| e.to_string())?;
        if resp.status().is_redirection() {
            if let Some(loc) = resp.headers().get(reqwest::header::LOCATION) {
                let loc = loc.to_str().map_err(|e| e.to_string())?;
                current = url::Url::parse(loc)
                    .or_else(|_| url::Url::parse(&current).and_then(|u| u.join(loc)))
                    .map_err(|e| e.to_string())?
                    .to_string();
                continue;
            }
        }
        return Ok(resp);
    }
    Err("Too many redirects".to_string())
}

fn filename_from_response(resp: &reqwest::Response, url: &str) -> String {
    if let Some(cd) = resp
        .headers()
        .get(reqwest::header::CONTENT_DISPOSITION)
        .and_then(|v| v.to_str().ok())
    {
        if let Some(idx) = cd.to_ascii_lowercase().find("filename=") {
            let raw = cd[idx + 9..].trim().trim_matches('"').trim_matches('\'');
            let safe = sanitize_filename(raw);
            if !safe.is_empty() {
                return safe;
            }
        }
    }
    let path = url::Url::parse(url)
        .ok()
        .map(|u| u.path().to_string())
        .unwrap_or_default();
    let last = path.rsplit('/').next().unwrap_or("");
    let decoded = urlencoding::decode(last)
        .map(|c| c.into_owned())
        .unwrap_or_else(|_| last.to_string());
    let safe = sanitize_filename(&decoded);
    if safe.is_empty() {
        "download.bin".to_string()
    } else {
        safe
    }
}

fn sanitize_filename(input: &str) -> String {
    input
        .chars()
        .map(|c| {
            if c.is_ascii_alphanumeric() || matches!(c, '.' | '-' | '_' | ' ' | '(' | ')') {
                c
            } else {
                '_'
            }
        })
        .collect::<String>()
        .trim_matches(['.', ' '])
        .to_string()
}

fn extract_magnet_name(magnet: &str) -> Option<String> {
    for part in magnet.split('&') {
        if let Some(dn) = part.strip_prefix("dn=") {
            if let Ok(decoded) = urlencoding::decode(dn) {
                let name = decoded.trim().replace(['+', '_'], " ");
                if !name.is_empty() {
                    return Some(name);
                }
            }
        }
    }
    None
}

fn validate_magnet(magnet: &str) -> Result<Option<String>, String> {
    if !magnet.starts_with("magnet:") {
        return Err("Only magnet: URIs are supported".to_string());
    }
    let parsed = librqbit::Magnet::parse(magnet).map_err(|e| format!("Invalid magnet: {e}"))?;
    Ok(parsed.as_id20().map(|h| h.as_string()))
}
