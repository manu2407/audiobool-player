use std::sync::atomic::Ordering;
use std::sync::Arc;

use crate::scan::scan_and_persist_cancellable;
use crate::{CoreError, LibraryStore, LibraryWatchEvent};

impl LibraryStore {
    pub fn start_library_watch_generic<F>(
        &self,
        folder_path: String,
        cache_dir: String,
        on_event: F,
    ) -> Result<(), CoreError>
    where
        F: Fn(LibraryWatchEvent) + Send + Sync + 'static,
    {
        let previous = self
            .watcher
            .lock()
            .map_err(|_| CoreError::WatcherLockPoisoned)?
            .take();
        drop(previous);

        let database = Arc::clone(&self.database);
        let scan_lock = Arc::clone(&self.scan_lock);
        let watched_folder = folder_path.clone();
        let watched_cache = cache_dir.clone();
        let watcher = shrovia_library::watch_folder(
            std::path::Path::new(&folder_path),
            shrovia_library::DEFAULT_DEBOUNCE,
            move |update, cancelled| {
                let event = match update {
                    shrovia_library::WatchUpdate::Changed(paths) => scan_and_persist_cancellable(
                        &database,
                        &scan_lock,
                        watched_folder.clone(),
                        watched_cache.clone(),
                        cancelled,
                    )
                    .map(|summary| summary.map(|value| LibraryWatchEvent::scanned(paths, value)))
                    .unwrap_or_else(|error| Some(LibraryWatchEvent::failed(error))),
                    shrovia_library::WatchUpdate::Error(error) => {
                        Some(LibraryWatchEvent::failed(error))
                    }
                };
                if !cancelled.load(Ordering::Acquire) {
                    if let Some(event) = event {
                        on_event(event);
                    }
                }
            },
        )
        .map_err(|error| CoreError::Watcher(error.to_string()))?;

        self.watcher
            .lock()
            .map_err(|_| CoreError::WatcherLockPoisoned)?
            .replace(watcher);
        Ok(())
    }

    pub fn stop_library_watch(&self) -> Result<(), CoreError> {
        let watcher = self
            .watcher
            .lock()
            .map_err(|_| CoreError::WatcherLockPoisoned)?
            .take();
        drop(watcher);
        Ok(())
    }
}
