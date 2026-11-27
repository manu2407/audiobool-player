//! Speed test for the hot library queries changed in the efficiency pass.
//!
//! A/B compares:
//! 1. chapterless detection: N+1 (`list_books` + `list_chapters` per book)
//!    vs single-query `chapterless_book_ids`
//! 2. book path lookup: full-table `list_books` scan vs indexed `book_file_path`
//! 3. `save_chapters` throughput with the prepared-statement cache
//!
//! Run: cargo run --release -p shrovia-db --example bench_queries

use std::time::Instant;

use shrovia_db::{ChapterRecord, Database};

fn book(id: usize) -> shrovia_db::BookRecord {
    shrovia_db::BookRecord {
        book_id: format!("book-{id:06}"),
        file_path: format!("/library/book-{id:06}.m4b"),
        fingerprint: format!("fp-{id:06}"),
        title: format("Book Number {id}"),
        author: Some("Ada Author".to_string()),
        album: None,
        narrator: None,
        series: None,
        series_position: None,
        publisher: None,
        genre: None,
        year: None,
        description: None,
        duration_ms: 3_600_000,
        format: "m4b".to_string(),
        bitrate_kbps: Some(128),
        sample_rate_hz: Some(44_100),
        cover_art_path: None,
        file_size: 50_000_000,
        modified_at: 1_000,
        added_at: 1_000,
        last_played_at: None,
        resume_position_ms: None,
        is_favorite: false,
    }
}

// Small helper kept separate so the literal above stays readable.
fn format(s: impl std::fmt::Display) -> String {
    s.to_string()
}

fn chapters(book_id: &str, count: usize) -> Vec<ChapterRecord> {
    (0..count)
        .map(|i| ChapterRecord {
            chapter_id: format!("{book_id}-ch-{i}"),
            book_id: book_id.to_string(),
            title: format!("Chapter {i}"),
            start_ms: (i * 60_000) as i64,
            end_ms: ((i + 1) * 60_000) as i64,
            chapter_index: i,
        })
        .collect()
}

/// Old implementation: one list_chapters() query per book.
fn chapterless_old(database: &Database) -> Vec<String> {
    database
        .list_books()
        .unwrap()
        .into_iter()
        .filter(|book| database.list_chapters(&book.book_id).unwrap().is_empty())
        .map(|book| book.book_id)
        .collect()
}

fn bench<F: FnMut()>(label: &str, iterations: usize, mut f: F) {
    // Warm-up.
    f();
    let cpu_before = cpu_seconds();
    let started = Instant::now();
    for _ in 0..iterations {
        f();
    }
    let elapsed = started.elapsed();
    let cpu_used = cpu_seconds() - cpu_before;
    let wall_us = elapsed.as_micros() as f64 / iterations as f64;
    // CPU energy scales with CPU-time. Package power for one busy Comet
    // Lake-H core is roughly 4.5 W (measured RAPL counters need root);
    // treat joules as an estimate for comparing variants, not an absolute.
    const ASSUMED_PACKAGE_WATTS: f64 = 4.5;
    let uj_per_op = cpu_used * 1_000_000.0 / iterations as f64 * ASSUMED_PACKAGE_WATTS;
    println!(
        "{label:<58} {wall_us:>9.2} µs wall  {:>7.2} µs cpu  ~{uj_per_op:>6.1} µJ/op",
        cpu_used * 1_000_000.0 / iterations as f64
    );
}

/// Total user+system CPU seconds consumed by this process.
fn cpu_seconds() -> f64 {
    let stat = std::fs::read_to_string("/proc/self/stat").expect("read /proc/self/stat");
    let fields: Vec<&str> = stat
        .rsplit(')')
        .next()
        .unwrap_or_default()
        .split_whitespace()
        .collect();
    // After the comm field: field 14 (utime) and 15 (stime) are indices 11 and 12 here.
    let utime: f64 = fields[11].parse().unwrap_or(0.0);
    let stime: f64 = fields[12].parse().unwrap_or(0.0);
    (utime + stime) * 0.01 // assume 100 Hz clock ticks
}

fn main() {
    let iterations = std::env::args()
        .nth(1)
        .and_then(|n| n.parse::<usize>().ok())
        .unwrap_or(20);

    for &books in &[500usize, 2_000] {
        let mut database = Database::open_in_memory().unwrap();
        for id in 0..books {
            database.upsert_book(&book(id)).unwrap();
            if id % 2 == 0 {
                // Half the library has chapters (10 per book).
                database
                    .save_chapters(
                        &format!("book-{id:06}"),
                        &chapters(&format!("book-{id:06}"), 10),
                    )
                    .unwrap();
            }
        }

        println!(
            "\n== library size: {books} books ({}/2 with chapters)",
            books
        );
        bench(
            "chapterless OLD (N+1 list_chapters per book)",
            iterations,
            || {
                let found = chapterless_old(&database);
                assert_eq!(found.len(), books / 2);
            },
        );
        bench(
            "chapterless NEW (single NOT EXISTS query)",
            iterations,
            || {
                let found = database.chapterless_book_ids().unwrap();
                assert_eq!(found.len(), books / 2);
            },
        );

        let probe_id = format!("book-{:06}", books / 2);
        bench(
            "file-path lookup OLD (full list_books scan)",
            iterations,
            || {
                assert!(database
                    .list_books()
                    .unwrap()
                    .into_iter()
                    .find(|b| b.book_id == probe_id)
                    .is_some());
            },
        );
        bench(
            "file-path lookup NEW (indexed book_file_path)",
            iterations,
            || {
                assert!(database.book_file_path(&probe_id).unwrap().is_some());
            },
        );

        let ch = chapters(&probe_id, 100);
        bench(
            "save_chapters 100 chapters (prepared cache)",
            iterations,
            || {
                database.save_chapters(&probe_id, &ch).unwrap();
            },
        );
    }
}
