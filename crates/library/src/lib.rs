//! Incremental library scanning for audiobook folders.
//!
//! The scanner walks a user-selected folder, fingerprints new or modified
//! files with BLAKE3, parses metadata through `audiobool-metadata`, and
//! reports additions, duplicates, removals, and per-file failures. It has no
//! database dependency: the caller persists the results and passes the known
//! file state back as [`PriorFile`]s on the next scan.

pub mod model;
pub mod scanner;
pub mod watcher;

pub use model::{DiscoveredBook, DuplicateFile, PriorFile, ScanFailure, ScanProgress, ScanResult};
pub use scanner::{scan_folder, ScanError};
pub use watcher::{watch_folder, FolderWatcher, WatchError, WatchUpdate, DEFAULT_DEBOUNCE};
