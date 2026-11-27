//! mpv sidecar controller.
//!
//! mpv is a *dumb renderer*: it decodes audio and reports position. All
//! policy — resume, chapters, speed memory, sleep timer — stays in the Rust
//! core / frontend, mirroring the Android split where ExoPlayer never owns
//! playback state.
//!
//! Control channel is mpv's JSON IPC (`--input-ipc-server` over a unix
//! socket). No `observe_property` event loop in slice one; the frontend
//! polls [`MpvController::status`] on the same 500 ms tick the Android
//! `PlayerController` uses.

use std::io::{BufRead, BufReader, Write};
use std::os::unix::net::UnixStream;
use std::path::PathBuf;
use std::process::{Child, Command, Stdio};
use std::time::Duration;

use serde::Serialize;

const IPC_CONNECT_RETRIES: u32 = 40;
const IPC_RETRY_DELAY: Duration = Duration::from_millis(50);
const IPC_TIMEOUT: Duration = Duration::from_secs(3);
const LOAD_TIMEOUT: Duration = Duration::from_secs(15);

/// Snapshot polled by the UI. Field names are camelCase-free on purpose:
/// Svelte reads them as-is.
#[derive(Debug, Clone, Serialize)]
pub struct MpvStatus {
    pub alive: bool,
    pub playing: bool,
    pub position_ms: i64,
    pub duration_ms: i64,
    pub speed: f64,
    pub path: Option<String>,
}

pub struct MpvController {
    child: Option<Child>,
    socket_path: PathBuf,
    current_path: Option<String>,
    extra_args: Vec<String>,
}

impl MpvController {
    pub fn new() -> Self {
        Self {
            child: None,
            socket_path: std::env::temp_dir()
                .join(format!("book-player-mpv-{}.sock", std::process::id())),
            current_path: None,
            extra_args: Vec::new(),
        }
    }

    /// Extra mpv flags (used by headless tests for `--ao=null`).
    #[cfg(test)]
    pub fn with_extra_args(mut self, args: &[&str]) -> Self {
        self.extra_args = args.iter().map(|s| s.to_string()).collect();
        self
    }

    fn alive(&mut self) -> bool {
        match &mut self.child {
            Some(child) => child.try_wait().ok().flatten().is_none(),
            None => false,
        }
    }

    /// Starts the sidecar if needed and returns a connected IPC stream.
    fn ipc(&mut self) -> Result<UnixStream, String> {
        if !self.alive() {
            self.spawn()?;
        }
        let mut last_error = String::from("mpv socket never appeared");
        for _ in 0..IPC_CONNECT_RETRIES {
            match UnixStream::connect(&self.socket_path) {
                Ok(stream) => {
                    stream
                        .set_read_timeout(Some(IPC_TIMEOUT))
                        .map_err(|e| e.to_string())?;
                    stream
                        .set_write_timeout(Some(IPC_TIMEOUT))
                        .map_err(|e| e.to_string())?;
                    return Ok(stream);
                }
                Err(e) => {
                    last_error = e.to_string();
                    std::thread::sleep(IPC_RETRY_DELAY);
                }
            }
        }
        Err(format!("cannot reach mpv IPC socket: {last_error}"))
    }

    fn spawn(&mut self) -> Result<(), String> {
        self.stop_process();
        let _ = std::fs::remove_file(&self.socket_path);
        let socket = self.socket_path.to_string_lossy().into_owned();
        let mut cmd = Command::new("mpv");
        cmd.args([
            "--no-video",
            "--idle=yes",
            "--really-quiet",
            "--no-terminal",
            "--no-input-default-bindings",
            &format!("--input-ipc-server={socket}"),
        ]);
        cmd.args(&self.extra_args);
        cmd.stdin(Stdio::null())
            .stdout(Stdio::null())
            .stderr(Stdio::null());
        let child = cmd.spawn().map_err(|e| {
            format!("failed to start mpv ({e}). Is mpv installed and on PATH?")
        })?;
        self.child = Some(child);
        self.current_path = None;
        Ok(())
    }

    fn stop_process(&mut self) {
        if let Some(mut child) = self.child.take() {
            let _ = child.kill();
            let _ = child.wait();
        }
        self.current_path = None;
    }

    /// Sends one IPC command and returns the `data` field of the matching
    /// response. Responses are matched by `request_id` so a slow reply can
    /// never be mistaken for another call's answer.
    fn request(
        &mut self,
        command: serde_json::Value,
        request_id: u64,
    ) -> Result<serde_json::Value, String> {
        let mut stream = self.ipc()?;
        let payload = serde_json::json!({ "command": command, "request_id": request_id });
        let mut line = serde_json::to_string(&payload).map_err(|e| e.to_string())?;
        line.push('\n');
        stream
            .write_all(line.as_bytes())
            .map_err(|e| format!("mpv IPC write failed: {e}"))?;
        let mut reader = BufReader::new(stream);
        let mut response = String::new();
        loop {
            response.clear();
            let bytes = reader
                .read_line(&mut response)
                .map_err(|e| format!("mpv IPC read failed: {e}"))?;
            if bytes == 0 {
                return Err("mpv closed the IPC connection".to_string());
            }
            let parsed: serde_json::Value =
                serde_json::from_str(&response).map_err(|e| format!("bad mpv reply: {e}"))?;
            // Unsolicited events carry `event`, never `request_id`.
            if parsed.get("request_id").and_then(|v| v.as_u64()) != Some(request_id) {
                continue;
            }
            if parsed.get("error").and_then(|v| v.as_str()) != Some("success") {
                return Err(format!("mpv command failed: {response}"));
            }
            return Ok(parsed.get("data").cloned().unwrap_or(serde_json::Value::Null));
        }
    }

    fn get_property(&mut self, name: &str, request_id: u64) -> Result<serde_json::Value, String> {
        self.request(serde_json::json!(["get_property", name]), request_id)
    }

    fn set_property(
        &mut self,
        name: &str,
        value: serde_json::Value,
        request_id: u64,
    ) -> Result<(), String> {
        self.request(serde_json::json!(["set_property", name, value]), request_id)?;
        Ok(())
    }

    /// Loads a file and seeks to the resume point before unpausing, so the
    /// first audible sample is already the right one (tap-to-sound parity
    /// with the Android `loadBook` path).
    pub fn play(&mut self, path: &str, start_ms: i64, speed: f64) -> Result<(), String> {
        let same_file = self.current_path.as_deref() == Some(path) && self.alive();
        if !same_file {
            self.request(serde_json::json!(["loadfile", path, "replace"]), 1)?;
            self.current_path = Some(path.to_string());
            self.wait_loaded()?;
        }
        let start_s = (start_ms.max(0) as f64) / 1000.0;
        if start_s > 0.0 {
            let _ = self.request(serde_json::json!(["seek", start_s, "absolute"]), 2);
        }
        self.set_property("speed", serde_json::json!(speed.max(0.25).min(3.0)), 3)?;
        self.set_property("pause", serde_json::json!(false), 4)?;
        Ok(())
    }

    /// Blocks until mpv reports a duration for the loaded file.
    fn wait_loaded(&mut self) -> Result<(), String> {
        let deadline = std::time::Instant::now() + LOAD_TIMEOUT;
        let mut id = 100u64;
        while std::time::Instant::now() < deadline {
            id += 1;
            match self.get_property("duration", id) {
                Ok(serde_json::Value::Number(n)) => {
                    if n.as_f64().unwrap_or(0.0) > 0.0 {
                        return Ok(());
                    }
                }
                Ok(_) => {}
                Err(e) => {
                    if e.contains("closed") {
                        return Err(e);
                    }
                }
            }
            std::thread::sleep(Duration::from_millis(50));
        }
        Err("timed out waiting for mpv to load the file".to_string())
    }

    pub fn set_paused(&mut self, paused: bool) -> Result<(), String> {
        self.set_property("pause", serde_json::json!(paused), 10)
    }

    pub fn seek_relative(&mut self, seconds: f64) -> Result<(), String> {
        self.request(serde_json::json!(["seek", seconds, "relative"]), 11)?;
        Ok(())
    }

    pub fn seek_absolute(&mut self, seconds: f64) -> Result<(), String> {
        self.request(serde_json::json!(["seek", seconds.max(0.0), "absolute"]), 12)?;
        Ok(())
    }

    pub fn set_speed(&mut self, speed: f64) -> Result<(), String> {
        self.set_property("speed", serde_json::json!(speed.max(0.25).min(3.0)), 13)
    }

    pub fn set_volume(&mut self, volume_0_1: f64) -> Result<(), String> {
        let volume = (volume_0_1.clamp(0.0, 1.0) * 100.0).round();
        self.set_property("volume", serde_json::json!(volume), 14)
    }

    pub fn stop(&mut self) -> Result<(), String> {
        if self.alive() {
            // Best effort: a dead sidecar is a fine stopped state too.
            let _ = self.request(serde_json::json!(["stop"]), 15);
        }
        self.current_path = None;
        Ok(())
    }

    /// Sets or clears mpv audio filters (e.g. lavfi equalizer or vocal filters).
    pub fn set_audio_filter(&mut self, filter: &str) -> Result<(), String> {
        if self.alive() {
            self.set_property("af", serde_json::json!(filter), 16)?;
        }
        Ok(())
    }

    pub fn status(&mut self) -> MpvStatus {
        if !self.alive() {
            return MpvStatus {
                alive: false,
                playing: false,
                position_ms: 0,
                duration_ms: 0,
                speed: 1.0,
                path: None,
            };
        }
        // Property reads are individually best-effort: a book mid-load has
        // no time-pos yet, and that must never fail the whole poll.
        let paused = self
            .get_property("pause", 20)
            .ok()
            .and_then(|v| v.as_bool())
            .unwrap_or(true);
        let position_s = self
            .get_property("time-pos", 21)
            .ok()
            .and_then(|v| v.as_f64())
            .unwrap_or(0.0);
        let duration_s = self
            .get_property("duration", 22)
            .ok()
            .and_then(|v| v.as_f64())
            .unwrap_or(0.0);
        let speed = self
            .get_property("speed", 23)
            .ok()
            .and_then(|v| v.as_f64())
            .unwrap_or(1.0);
        MpvStatus {
            alive: true,
            playing: !paused,
            position_ms: (position_s * 1000.0) as i64,
            duration_ms: (duration_s * 1000.0) as i64,
            speed,
            path: self.current_path.clone(),
        }
    }
}

impl Drop for MpvController {
    fn drop(&mut self) {
        self.stop_process();
        let _ = std::fs::remove_file(&self.socket_path);
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn fixture(name: &str) -> String {
        std::path::Path::new(env!("CARGO_MANIFEST_DIR"))
            .join("../../..")
            .join("crates/fixtures")
            .join(name)
            .to_string_lossy()
            .into_owned()
    }

    /// Headless proof that the sidecar path works end to end: real mpv,
    /// null audio output, real fixture file. Needs `mpv` on PATH.
    #[test]
    fn sidecar_plays_pauses_and_reports_position() {
        if Command::new("mpv").arg("--version").output().is_err() {
            eprintln!("skipping mpv test: no mpv on PATH");
            return;
        }
        let mut mpv = MpvController::new().with_extra_args(&["--ao=null"]);
        let path = fixture("tagged_book.mp3");
        mpv.play(&path, 0, 1.0).expect("mpv should load fixture");
        std::thread::sleep(Duration::from_millis(800));

        let status = mpv.status();
        assert!(status.alive, "sidecar should be alive");
        assert!(status.playing, "should be playing after play()");
        assert!(status.duration_ms > 0, "mpv should report a duration");

        mpv.set_paused(true).expect("pause should work");
        let paused = mpv.status();
        assert!(!paused.playing, "should report paused");

        // Fixture is 3 s long: seek mid-file, since a seek past EOF
        // idles the player and clears time-pos.
        mpv.seek_absolute(1.5).expect("seek should work");
        std::thread::sleep(Duration::from_millis(300));
        let sought = mpv.status();
        assert!(
            (sought.position_ms - 1500).abs() < 1000,
            "position should be near 1.5s, got {}",
            sought.position_ms
        );

        mpv.set_speed(1.5).expect("speed should work");
        assert!((mpv.status().speed - 1.5).abs() < 0.01);

        mpv.stop().expect("stop should work");
    }
}
