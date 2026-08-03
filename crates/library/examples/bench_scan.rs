//! Quick scan benchmark: `cargo run --release --example bench_scan -- <folder>`
//!
//! Runs a first scan (fingerprint + parse everything) and a rescan (unchanged
//! fast path) of the same folder, printing both timings.

use std::path::{Path, PathBuf};
use std::time::Instant;

fn main() {
    let folder = std::env::args()
        .nth(1)
        .expect("usage: bench_scan <folder>");
    let cache = std::env::temp_dir().join("audiobool-bench-cache");
    let _ = std::fs::create_dir_all(&cache);
    let folder = Path::new(&folder);

    let start = Instant::now();
    let first =
        audiobool_library::scan_folder(folder, &cache, &[], None).expect("first scan failed");
    println!(
        "first scan: {:>10.3}s  added={} duplicates={} failures={} unchanged={}",
        start.elapsed().as_secs_f64(),
        first.added.len(),
        first.duplicates.len(),
        first.failures.len(),
        first.unchanged,
    );

    let prior: Vec<audiobool_library::PriorFile> = first
        .added
        .iter()
        .map(|b| audiobool_library::PriorFile {
            path: PathBuf::from(&b.file_path),
            size: b.file_size as u64,
            modified_at: b.modified_at,
            fingerprint: b.fingerprint.clone(),
        })
        .collect();

    let start = Instant::now();
    let second =
        audiobool_library::scan_folder(folder, &cache, &prior, None).expect("rescan failed");
    println!(
        "rescan:       {:>10.3}s  unchanged={} added={} removed={}",
        start.elapsed().as_secs_f64(),
        second.unchanged,
        second.added.len(),
        second.removed.len(),
    );
}
