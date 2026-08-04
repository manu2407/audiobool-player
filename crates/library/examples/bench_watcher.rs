use std::collections::HashSet;
use std::sync::mpsc;
use std::time::{Duration, Instant, SystemTime, UNIX_EPOCH};

use audiobool_library::{watch_folder, WatchUpdate};

const FILE_COUNT: usize = 1_000;

fn main() {
    let nonce = SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .expect("clock should be after Unix epoch")
        .as_nanos();
    let folder = std::env::temp_dir().join(format!(
        "audiobool-watch-benchmark-{}-{nonce}",
        std::process::id()
    ));
    std::fs::create_dir(&folder).expect("create benchmark folder");

    let (updates, received) = mpsc::channel();
    let watcher = watch_folder(&folder, Duration::from_millis(100), move |update, _| {
        updates.send(update).expect("receive watcher update");
    })
    .expect("start watcher");
    received
        .recv_timeout(Duration::from_secs(1))
        .expect("startup reconciliation event");

    let started = Instant::now();
    for index in 0..FILE_COUNT {
        std::fs::write(folder.join(format!("book-{index}.m4b")), b"benchmark")
            .expect("write benchmark file");
    }

    let mut detected = HashSet::new();
    let mut batches = 0;
    while detected.len() < FILE_COUNT && started.elapsed() < Duration::from_secs(10) {
        match received.recv_timeout(Duration::from_secs(1)) {
            Ok(WatchUpdate::Changed(paths)) => {
                batches += 1;
                detected.extend(paths);
            }
            Ok(WatchUpdate::Error(error)) => panic!("watcher error: {error}"),
            Err(_) => break,
        }
    }
    let elapsed = started.elapsed();

    println!(
        "files={FILE_COUNT} detected={} batches={batches} elapsed_ms={} files_per_second={:.0}",
        detected.len(),
        elapsed.as_millis(),
        detected.len() as f64 / elapsed.as_secs_f64()
    );
    assert_eq!(detected.len(), FILE_COUNT, "some file events were missed");

    drop(watcher);
    std::fs::remove_dir_all(folder).expect("remove benchmark folder");
}
