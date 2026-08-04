//! Event-driven observation of the selected audiobook folder.
//!
//! Native filesystem events are noisy: one copied file can produce many
//! create, write, metadata, and close notifications. This module ignores
//! read-only access and emits one deduplicated path batch after a quiet
//! period. The caller decides how to reconcile that batch with its database.

use std::collections::HashSet;
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::mpsc::{self, Receiver, RecvTimeoutError, Sender};
use std::sync::Arc;
use std::thread::{self, JoinHandle};
use std::time::Duration;

use notify::{Event, RecommendedWatcher, RecursiveMode, Watcher};
use thiserror::Error;

/// Quiet period used to collapse upload event bursts into one update.
pub const DEFAULT_DEBOUNCE: Duration = Duration::from_millis(750);

/// One update emitted by a running folder watcher.
#[derive(Debug, Clone, PartialEq, Eq)]
pub enum WatchUpdate {
    /// Mutated paths, sorted and deduplicated after the quiet period. The
    /// first update is intentionally empty and requests startup reconciliation.
    Changed(Vec<PathBuf>),
    /// A runtime error reported by the platform watcher.
    Error(String),
}

/// Failure to install a watcher on the selected folder.
#[derive(Debug, Error)]
pub enum WatchError {
    #[error("library folder does not exist: {0}")]
    FolderNotFound(String),

    #[error("library path is not a directory: {0}")]
    NotADirectory(String),

    #[error("failed to watch library folder {path}: {source}")]
    Notify {
        path: String,
        #[source]
        source: notify::Error,
    },
}

enum Command {
    Event(notify::Result<Event>),
    Stop,
}

/// Owns the native watcher and its debounce worker.
///
/// Dropping the handle stops both. Keep it alive for as long as automatic
/// library detection should remain active.
pub struct FolderWatcher {
    watcher: Option<RecommendedWatcher>,
    commands: Sender<Command>,
    worker: Option<JoinHandle<()>>,
    cancelled: Arc<AtomicBool>,
}

impl Drop for FolderWatcher {
    fn drop(&mut self) {
        self.cancelled.store(true, Ordering::Release);
        drop(self.watcher.take());
        let _ = self.commands.send(Command::Stop);
        // A reconciliation may still be finishing. Detach instead of blocking
        // the Flutter isolate; the cancellation flag prevents another commit
        // or stream event and the worker exits as soon as that work returns.
        drop(self.worker.take());
    }
}

/// Recursively watches `folder` and emits debounced mutation batches.
///
/// Access/read events are ignored. Create, modify, rename, and remove events
/// for both files and directories are retained because a directory operation
/// can add or remove many audiobooks at once.
pub fn watch_folder<F>(
    folder: &Path,
    debounce: Duration,
    on_update: F,
) -> Result<FolderWatcher, WatchError>
where
    F: FnMut(WatchUpdate, &AtomicBool) + Send + 'static,
{
    let path = folder.to_string_lossy().into_owned();
    if !folder.exists() {
        return Err(WatchError::FolderNotFound(path));
    }
    if !folder.is_dir() {
        return Err(WatchError::NotADirectory(path));
    }

    let (commands, receiver) = mpsc::channel();
    let event_commands = commands.clone();
    let mut watcher = notify::recommended_watcher(move |event| {
        let _ = event_commands.send(Command::Event(event));
    })
    .map_err(|source| WatchError::Notify {
        path: path.clone(),
        source,
    })?;
    watcher
        .watch(folder, RecursiveMode::Recursive)
        .map_err(|source| WatchError::Notify {
            path: path.clone(),
            source,
        })?;

    let cancelled = Arc::new(AtomicBool::new(false));
    let worker_cancelled = Arc::clone(&cancelled);
    let worker = thread::spawn(move || run_worker(receiver, debounce, on_update, worker_cancelled));
    Ok(FolderWatcher {
        watcher: Some(watcher),
        commands,
        worker: Some(worker),
        cancelled,
    })
}

fn run_worker<F>(
    receiver: Receiver<Command>,
    debounce: Duration,
    mut on_update: F,
    cancelled: Arc<AtomicBool>,
) where
    F: FnMut(WatchUpdate, &AtomicBool),
{
    on_update(WatchUpdate::Changed(Vec::new()), &cancelled);
    loop {
        let first = match receiver.recv() {
            Ok(Command::Event(event)) => event,
            Ok(Command::Stop) | Err(_) => return,
        };
        let mut paths = HashSet::new();
        record_event(first, &mut paths, &mut on_update, &cancelled);

        loop {
            match receiver.recv_timeout(debounce) {
                Ok(Command::Event(event)) => {
                    record_event(event, &mut paths, &mut on_update, &cancelled)
                }
                Ok(Command::Stop) | Err(RecvTimeoutError::Disconnected) => return,
                Err(RecvTimeoutError::Timeout) => break,
            }
        }

        if !paths.is_empty() {
            let mut paths = paths.into_iter().collect::<Vec<_>>();
            paths.sort();
            on_update(WatchUpdate::Changed(paths), &cancelled);
        }
    }
}

fn record_event<F>(
    event: notify::Result<Event>,
    paths: &mut HashSet<PathBuf>,
    on_update: &mut F,
    cancelled: &AtomicBool,
) where
    F: FnMut(WatchUpdate, &AtomicBool),
{
    match event {
        Ok(event) if !event.kind.is_access() => paths.extend(event.paths),
        Ok(_) => {}
        Err(error) => on_update(WatchUpdate::Error(error.to_string()), cancelled),
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use notify::event::{AccessKind, CreateKind, ModifyKind};
    use notify::EventKind;
    use std::time::{SystemTime, UNIX_EPOCH};

    fn event(kind: EventKind, path: &str) -> Event {
        Event::new(kind).add_path(PathBuf::from(path))
    }

    #[test]
    fn debounces_and_deduplicates_mutation_bursts() {
        let (commands, receiver) = mpsc::channel();
        let (updates, received) = mpsc::channel();
        let worker = thread::spawn(move || {
            run_worker(
                receiver,
                Duration::from_millis(10),
                move |update, _| {
                    updates.send(update).unwrap();
                },
                Arc::new(AtomicBool::new(false)),
            );
        });
        assert_eq!(
            received.recv_timeout(Duration::from_secs(1)).unwrap(),
            WatchUpdate::Changed(Vec::new())
        );

        for _ in 0..100 {
            commands
                .send(Command::Event(Ok(event(
                    EventKind::Modify(ModifyKind::Any),
                    "/library/book.m4b",
                ))))
                .unwrap();
        }

        assert_eq!(
            received.recv_timeout(Duration::from_secs(1)).unwrap(),
            WatchUpdate::Changed(vec![PathBuf::from("/library/book.m4b")])
        );
        commands.send(Command::Stop).unwrap();
        worker.join().unwrap();
    }

    #[test]
    fn ignores_access_events_but_keeps_directory_events() {
        let mut paths = HashSet::new();
        let mut updates = Vec::new();
        record_event(
            Ok(event(
                EventKind::Access(AccessKind::Any),
                "/library/playing.m4b",
            )),
            &mut paths,
            &mut |update, _| updates.push(update),
            &AtomicBool::new(false),
        );
        record_event(
            Ok(event(
                EventKind::Create(CreateKind::Folder),
                "/library/new-series",
            )),
            &mut paths,
            &mut |update, _| updates.push(update),
            &AtomicBool::new(false),
        );

        assert_eq!(paths, HashSet::from([PathBuf::from("/library/new-series")]));
        assert!(updates.is_empty());
    }

    #[test]
    fn reports_runtime_watcher_errors() {
        let mut paths = HashSet::new();
        let mut updates = Vec::new();

        record_event(
            Err(notify::Error::generic("watch failed")),
            &mut paths,
            &mut |update, _| updates.push(update),
            &AtomicBool::new(false),
        );

        assert!(paths.is_empty());
        assert_eq!(updates.len(), 1);
        assert!(matches!(&updates[0], WatchUpdate::Error(error) if error.contains("watch failed")));
    }

    #[test]
    fn rejects_missing_and_non_directory_roots() {
        let missing = std::env::temp_dir().join(format!(
            "audiobool-missing-watch-root-{}",
            std::process::id()
        ));
        assert!(matches!(
            watch_folder(&missing, Duration::ZERO, |_, _| {}),
            Err(WatchError::FolderNotFound(_))
        ));

        let file =
            std::env::temp_dir().join(format!("audiobool-watch-file-{}", std::process::id()));
        std::fs::write(&file, b"not a directory").unwrap();
        assert!(matches!(
            watch_folder(&file, Duration::ZERO, |_, _| {}),
            Err(WatchError::NotADirectory(_))
        ));
        std::fs::remove_file(file).unwrap();
    }

    #[test]
    fn native_watcher_detects_a_new_file() {
        let nonce = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .unwrap()
            .as_nanos();
        let folder = std::env::temp_dir().join(format!(
            "audiobool-native-watch-{}-{nonce}",
            std::process::id()
        ));
        std::fs::create_dir(&folder).unwrap();

        let (updates, received) = mpsc::channel();
        let watcher = watch_folder(&folder, Duration::from_millis(30), move |update, _| {
            updates.send(update).unwrap();
        })
        .unwrap();
        assert_eq!(
            received.recv_timeout(Duration::from_secs(1)).unwrap(),
            WatchUpdate::Changed(Vec::new())
        );

        let uploaded = folder.join("uploaded.m4b");
        std::fs::write(&uploaded, b"new audiobook").unwrap();
        let changed = received.recv_timeout(Duration::from_secs(2)).unwrap();
        assert!(matches!(changed, WatchUpdate::Changed(paths) if paths.contains(&uploaded)));

        drop(watcher);
        std::fs::remove_dir_all(folder).unwrap();
    }

    #[test]
    fn dropping_a_busy_watcher_is_immediate_and_cancels_its_callback() {
        let folder = std::env::temp_dir().join(format!(
            "audiobool-busy-watch-{}-{}",
            std::process::id(),
            SystemTime::now()
                .duration_since(UNIX_EPOCH)
                .unwrap()
                .as_nanos()
        ));
        std::fs::create_dir(&folder).unwrap();
        let (entered, callback_started) = mpsc::channel();
        let (release, may_finish) = mpsc::channel();
        let (states, cancellation_seen) = mpsc::channel();
        let watcher = watch_folder(&folder, Duration::from_millis(30), move |_, cancelled| {
            entered.send(()).unwrap();
            may_finish.recv().unwrap();
            states.send(cancelled.load(Ordering::Acquire)).unwrap();
        })
        .unwrap();
        callback_started
            .recv_timeout(Duration::from_secs(1))
            .unwrap();

        let started = std::time::Instant::now();
        drop(watcher);
        assert!(started.elapsed() < Duration::from_millis(100));
        release.send(()).unwrap();
        assert!(cancellation_seen
            .recv_timeout(Duration::from_secs(1))
            .unwrap());
        std::fs::remove_dir_all(folder).unwrap();
    }
}
