//! Comprehensive benchmark suite for the Audiobool Rust backend.
//!
//! Measures:
//! 1. Database scalability (100, 1,000, 5,000 books)
//! 2. Database query plans (EXPLAIN QUERY PLAN for hot paths)
//! 3. Search and pagination performance (prefix, substring, chapter EXISTS, deep offset)
//! 4. Fast-path chapterless detection and book file lookup
//! 5. Content fingerprinting throughput (partial sampling vs full hashing)
//! 6. Streaming MP4 chapter extraction vs full-file baseline
//! 7. Library scanner performance (cold scan vs incremental unchanged vs modified)
//! 8. Inotify watcher event ingestion rate
//! 9. Waveform extraction performance on audio fixtures
//! 10. Concurrency and mutex lock contention under simulated UI reads
//! 11. JNI / Serde JSON marshalling overhead
//!
//! Run with:
//! cargo run --release -p shrovia_core --example bench_suite

use std::collections::HashSet;
use std::fs::{self, File};
use std::io::{Seek, SeekFrom, Write};
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{mpsc, Arc};
use std::time::{Duration, Instant, SystemTime, UNIX_EPOCH};

use shrovia_core::{BookSummary, LibraryStore};
use shrovia_db::{BookRecord, BookSort, ChapterRecord, Database, PlaybackRecord};
use shrovia_fingerprinting::{fingerprint_bytes, fingerprint_file};

use shrovia_library::{scan_folder, watch_folder, PriorFile, WatchUpdate};
use shrovia_metadata::chapters::resolve_chapters;
use shrovia_metadata::embedded::embedded_chapters;
use shrovia_metadata::format::AudioFormat;
use shrovia_metadata::waveform::waveform_peaks;

// --- Timing and Metric Helpers ---

struct StatResult {
    mean_us: f64,
    p50_us: f64,
    p95_us: f64,
    min_us: f64,
    max_us: f64,
}

fn measure<F: FnMut()>(iterations: usize, mut f: F) -> StatResult {
    // Warmup
    f();
    let mut samples = Vec::with_capacity(iterations);
    for _ in 0..iterations {
        let t0 = Instant::now();
        f();
        samples.push(t0.elapsed().as_nanos() as f64 / 1000.0);
    }
    samples.sort_by(|a, b| a.partial_cmp(b).unwrap());
    let sum: f64 = samples.iter().sum();
    let mean_us = sum / iterations as f64;
    let p50_us = samples[iterations / 2];
    let p95_us = samples[((iterations as f64 * 0.95) as usize).min(iterations - 1)];
    let min_us = samples[0];
    let max_us = samples[iterations - 1];

    StatResult {
        mean_us,
        p50_us,
        p95_us,
        min_us,
        max_us,
    }
}

fn print_stat(label: &str, stat: &StatResult) {
    println!(
        "  {:<48} | mean: {:>9.2} µs | p50: {:>9.2} µs | p95: {:>9.2} µs | min..max: [{:>8.1} .. {:>8.1}] µs",
        label, stat.mean_us, stat.p50_us, stat.p95_us, stat.min_us, stat.max_us
    );
}

fn peak_rss_kib() -> Option<u64> {
    let status = fs::read_to_string("/proc/self/status").ok()?;
    status.lines().find_map(|line| {
        line.strip_prefix("VmHWM:")?
            .split_whitespace()
            .next()?
            .parse()
            .ok()
    })
}

// --- Synthetic Data Generators ---

fn make_book_record(id: usize) -> BookRecord {
    let author_names = [
        "Brandon Sanderson",
        "Robert Jordan",
        "Frank Herbert",
        "J.R.R. Tolkien",
        "George R.R. Martin",
    ];
    let narrators = [
        "Michael Kramer",
        "Kate Reading",
        "Tim Gerard Reynolds",
        "Simon Vance",
        "Roy Dotrice",
    ];
    let series_names = [
        "The Stormlight Archive",
        "The Wheel of Time",
        "Dune Chronicles",
        "The Lord of the Rings",
        "A Song of Ice and Fire",
    ];

    let a_idx = id % author_names.len();
    let s_idx = id % series_names.len();

    BookRecord {
        book_id: format!("book-{id:06}"),
        file_path: format!(
            "/audiobooks/{}/{}/book-{id:06}.m4b",
            author_names[a_idx], series_names[s_idx]
        ),
        fingerprint: format!("fp-{id:06}-{:08x}", id * 31337),
        title: format!(
            "{} Vol. {} - Part {}",
            series_names[s_idx],
            (id / 10) + 1,
            id % 10
        ),
        author: Some(author_names[a_idx].to_string()),
        album: Some(format!("{} Audiobook Series", series_names[s_idx])),
        narrator: Some(narrators[a_idx].to_string()),
        series: Some(series_names[s_idx].to_string()),
        series_position: None,
        publisher: Some("Tor Audio".to_string()),
        genre: Some("Fantasy / Sci-Fi".to_string()),
        year: Some(format!("{}", 2010 + (id % 15))),
        description: Some(format!(
            "Epic fantasy saga chapter {} featuring thrilling battles and magic systems.",
            id
        )),
        duration_ms: (3_600_000 + (id % 72_000_000)) as i64,
        format: "m4b".to_string(),
        bitrate_kbps: Some(128),
        sample_rate_hz: Some(44_100),
        cover_art_path: Some(format!("/cache/covers/fp-{id:06}.jpg")),
        file_size: (50_000_000 + (id * 1_000_000)) as i64,
        modified_at: 1_700_000_000 + (id as i64 * 3600),
        added_at: 1_700_000_000 + (id as i64 * 7200),
        last_played_at: if id.is_multiple_of(3) {
            Some(1_700_000_000 + (id as i64 * 10000))
        } else {
            None
        },
        resume_position_ms: if id.is_multiple_of(3) {
            Some((id % 3_600_000) as i64)
        } else {
            None
        },
        is_favorite: id.is_multiple_of(7),
    }
}

fn make_chapters(book_id: &str, count: usize) -> Vec<ChapterRecord> {
    (0..count)
        .map(|i| ChapterRecord {
            chapter_id: format!("{book_id}-c{i:03}"),
            book_id: book_id.to_string(),
            title: format!("Chapter {i} — The Gathering Storm"),
            start_ms: (i * 300_000) as i64,
            end_ms: ((i + 1) * 300_000) as i64,
            chapter_index: i,
        })
        .collect()
}

// --- Benchmark Sections ---

fn bench_database() {
    println!("\n================================================================================");
    println!(" [1] DATABASE OPERATIONS & QUERY LATENCY BENCHMARKS");
    println!("================================================================================");

    for &size in &[100usize, 1_000, 5_000] {
        println!("\n--- Testing Scale: {} Books ---", size);
        let mut db = Database::open_in_memory().unwrap();

        // 1. Insertion benchmark on a dedicated db
        {
            let mut test_insert_db = Database::open_in_memory().unwrap();
            let insert_single_stat = measure(size.min(100), || {
                let id = rand_u32() as usize;
                test_insert_db.upsert_book(&make_book_record(id)).unwrap();
            });
            print_stat("upsert_book (single transaction)", &insert_single_stat);
        }

        // Prepopulate database to full target size
        let t_pop = Instant::now();
        for i in 0..size {
            db.upsert_book(&make_book_record(i)).unwrap();
            if i % 2 == 0 {
                db.save_chapters(
                    &format!("book-{i:06}"),
                    &make_chapters(&format!("book-{i:06}"), 15),
                )
                .unwrap();
            }
            if i % 4 == 0 {
                db.save_playback_state(&PlaybackRecord {
                    book_id: format!("book-{i:06}"),
                    position_ms: 1_250_000,
                    duration_ms: 10_000_000,
                    updated_at: 1_700_500_000,
                })
                .unwrap();
            }
        }
        println!(
            "  Populated {} books in {:.2} ms",
            size,
            t_pop.elapsed().as_secs_f64() * 1000.0
        );

        // 2. Query benchmarks
        let list_stat = measure(50, || {
            let books = db.list_books().unwrap();
            assert_eq!(books.len(), size);
        });
        print_stat("list_books (full list scan + sort)", &list_stat);

        // search_books queries
        let search_empty_stat = measure(50, || {
            let res = db
                .search_books(None, BookSort::AddedAt, true, Some(20), 0)
                .unwrap();
            assert_eq!(res.len(), 20.min(size));
        });
        print_stat(
            "search_books (no query, LIMIT 20 OFFSET 0)",
            &search_empty_stat,
        );

        let search_prefix_stat = measure(50, || {
            let res = db
                .search_books(Some("The Stormlight"), BookSort::AddedAt, true, Some(20), 0)
                .unwrap();
            assert!(!res.is_empty());
        });
        print_stat(
            "search_books (prefix: 'The Stormlight', paged)",
            &search_prefix_stat,
        );

        let search_substring_stat = measure(50, || {
            let res = db
                .search_books(Some("Storm"), BookSort::Title, false, Some(20), 0)
                .unwrap();
            assert!(!res.is_empty());
        });
        print_stat(
            "search_books (substring: 'Storm', sort title)",
            &search_substring_stat,
        );

        let search_chapter_stat = measure(30, || {
            let res = db
                .search_books(Some("Gathering"), BookSort::AddedAt, true, Some(20), 0)
                .unwrap();
            let _ = res;
        });
        print_stat(
            "search_books (chapter title EXISTS: 'Gathering')",
            &search_chapter_stat,
        );

        let search_miss_stat = measure(50, || {
            let res = db
                .search_books(
                    Some("NonExistentString12345"),
                    BookSort::AddedAt,
                    true,
                    Some(20),
                    0,
                )
                .unwrap();
            assert!(res.is_empty());
        });
        print_stat(
            "search_books (worst-case no match: scans table)",
            &search_miss_stat,
        );

        // Deep pagination test
        if size >= 1000 {
            let deep_offset = (size / 2) as u32;
            let offset_stat = measure(50, || {
                let res = db
                    .search_books(None, BookSort::AddedAt, true, Some(20), deep_offset)
                    .unwrap();
                assert_eq!(res.len(), 20);
            });
            let label = format!("search_books (deep pagination OFFSET {})", deep_offset);
            print_stat(&label, &offset_stat);
        }

        // Fast path query tests
        let probe_id = format!("book-{:06}", size / 2);
        let path_lookup_stat = measure(100, || {
            let path = db.book_file_path(&probe_id).unwrap();
            assert!(path.is_some());
        });
        print_stat("book_file_path (direct indexed lookup)", &path_lookup_stat);

        let chapterless_stat = measure(50, || {
            let ids = db.chapterless_book_ids().unwrap();
            assert_eq!(ids.len(), size / 2);
        });
        print_stat(
            "chapterless_book_ids (single NOT EXISTS query)",
            &chapterless_stat,
        );

        // Chapter and Bookmark operations
        let chs = make_chapters(&probe_id, 50);
        let save_ch_stat = measure(50, || {
            db.save_chapters(&probe_id, &chs).unwrap();
        });
        print_stat(
            "save_chapters (50 chapters, cached statement)",
            &save_ch_stat,
        );

        let list_ch_stat = measure(100, || {
            let c = db.list_chapters(&probe_id).unwrap();
            assert_eq!(c.len(), 50);
        });
        print_stat("list_chapters (50 chapters indexed read)", &list_ch_stat);

        // Playback state and resume row
        let resume_row_stat = measure(100, || {
            let row = db.playback_resume_row(&probe_id).unwrap();
            let _ = row;
        });
        print_stat("playback_resume_row (single row read)", &resume_row_stat);

        // Waveform caching
        let dummy_peaks: Vec<f32> = (0..4000).map(|i| i as f32 / 4000.0).collect();
        let save_wf_stat = measure(50, || {
            db.save_waveform(&probe_id, &dummy_peaks).unwrap();
        });
        print_stat("save_waveform (4000 f32 = 16 KB blob write)", &save_wf_stat);

        let read_wf_stat = measure(100, || {
            let wf = db.waveform(&probe_id).unwrap().unwrap();
            assert_eq!(wf.len(), 4000);
        });
        print_stat("read_waveform (4000 f32 = 16 KB blob read)", &read_wf_stat);
    }
}

fn bench_query_plans() {
    println!("\n================================================================================");
    println!(" [2] SQL QUERY PLAN INSPECTION (EXPLAIN QUERY PLAN)");
    println!("================================================================================");

    let mut db = Database::open_in_memory().unwrap();
    for i in 0..100 {
        db.upsert_book(&make_book_record(i)).unwrap();
    }

    let queries = [
        ("BOOK_SELECT (Correlated MIN(file_path))",
         "SELECT b.book_id, f.file_path, f.fingerprint, b.title \
          FROM books AS b \
          JOIN book_files AS f ON f.file_path = ( \
              SELECT MIN(file_path) FROM book_files WHERE book_id = b.book_id \
          ) \
          ORDER BY b.added_at DESC LIMIT 20;"),
        ("search_books (LIKE query + chapter EXISTS)",
         "SELECT b.book_id, b.title FROM books AS b \
          WHERE (b.title LIKE '%Storm%' ESCAPE '\\' \
          OR EXISTS (SELECT 1 FROM chapters WHERE chapters.book_id = b.book_id AND chapters.title LIKE '%Storm%')) \
          ORDER BY b.added_at DESC LIMIT 20 OFFSET 0;"),
        ("chapterless_book_ids (NOT EXISTS anti-join)",
         "SELECT b.book_id FROM books AS b WHERE NOT EXISTS (SELECT 1 FROM chapters WHERE chapters.book_id = b.book_id);"),
        ("book_file_path (Indexed seek)",
         "SELECT file_path FROM book_files WHERE book_id = 'book-000001' ORDER BY file_path ASC LIMIT 1;"),
    ];

    for (name, sql) in queries {
        println!("\n-- Query: {} --", name);
        let mut stmt = db
            .connection()
            .prepare(&format!("EXPLAIN QUERY PLAN {}", sql))
            .unwrap();
        let mut rows = stmt.query([]).unwrap();
        while let Ok(Some(row)) = rows.next() {
            let id: i64 = row.get(0).unwrap_or(0);
            let parent: i64 = row.get(1).unwrap_or(0);
            let detail: String = row.get(3).unwrap_or_default();
            println!("  [id={:<2} parent={:<2}] {}", id, parent, detail);
        }
    }
}

fn bench_fingerprinting() {
    println!("\n================================================================================");
    println!(" [3] CONTENT FINGERPRINTING & HASHING THROUGHPUT");
    println!("================================================================================");

    // In-memory buffer hashing
    for size_kb in &[64usize, 512, 1024, 8192] {
        let bytes = vec![0xABu8; size_kb * 1024];
        let stat = measure(100, || {
            let fp = fingerprint_bytes(&bytes);
            assert_eq!(fp.len(), 64);
        });
        let mb_per_sec = (*size_kb as f64 / 1024.0) / (stat.mean_us / 1_000_000.0);
        let label = format!("fingerprint_bytes ({} KiB)", size_kb);
        println!(
            "  {:<48} | mean: {:>8.2} µs | {:>8.1} MiB/s",
            label, stat.mean_us, mb_per_sec
        );
    }

    // Disk file partial-hash vs full-hash comparison
    let temp_dir = std::env::temp_dir().join(format!("shrovia-bench-fp-{}", std::process::id()));
    fs::create_dir_all(&temp_dir).unwrap();

    for size_mb in &[10u64, 50, 200] {
        let file_path = temp_dir.join(format!("sparse_{}mb.m4b", size_mb));
        {
            let mut f = File::create(&file_path).unwrap();
            f.write_all(b"head-marker-data").unwrap();
            f.seek(SeekFrom::Start(size_mb * 1024 * 1024 - 16)).unwrap();
            f.write_all(b"tail-marker-data").unwrap();
        }

        let stat_sampled = measure(50, || {
            let fp = fingerprint_file(&file_path).unwrap();
            assert_eq!(fp.len(), 64);
        });

        // Compare with theoretical full-read cost
        let label = format!("fingerprint_file ({} MiB sparse file)", size_mb);
        println!(
            "  {:<48} | mean: {:>8.2} µs | p50: {:>8.2} µs | p95: {:>8.2} µs",
            label, stat_sampled.mean_us, stat_sampled.p50_us, stat_sampled.p95_us
        );
    }

    fs::remove_dir_all(temp_dir).ok();
}

fn bench_metadata_parsing() {
    println!("\n================================================================================");
    println!(" [4] METADATA & STREAMING CHAPTER EXTRACTION");
    println!("================================================================================");

    // 1. Streaming MP4 chapter extraction on 256 MiB sparse file
    let path = std::env::temp_dir().join(format!("bench-mp4-{}.m4b", std::process::id()));
    {
        let mut file = File::create(&path).unwrap();
        // ftyp
        let ftyp_box = boxed(b"ftyp", b"M4B ");
        file.write_all(&ftyp_box).unwrap();
        // sparse mdat
        let mdat_size: u64 = 256 * 1024 * 1024;
        file.write_all(&((mdat_size + 8) as u32).to_be_bytes())
            .unwrap();
        file.write_all(b"mdat").unwrap();
        file.seek(SeekFrom::Current(mdat_size as i64)).unwrap();
        // moov with chpl
        let mut chpl = Vec::new();
        chpl.extend_from_slice(&0x0100_0000u32.to_be_bytes());
        chpl.extend_from_slice(&0u32.to_be_bytes());
        chpl.push(3);
        for i in 0..3 {
            chpl.extend_from_slice(&(i as u64 * 1_000_000).to_be_bytes());
            let title = format!("Ch {i}");
            chpl.push(title.len() as u8);
            chpl.extend_from_slice(title.as_bytes());
        }
        let chpl_box = boxed(b"chpl", &chpl);
        let udta_box = boxed(b"udta", &chpl_box);
        let moov_box = boxed(b"moov", &udta_box);
        file.write_all(&moov_box).unwrap();
    }

    let streaming_stat = measure(50, || {
        let chaps = embedded_chapters(&path).unwrap();
        assert_eq!(chaps.len(), 3);
    });
    print_stat(
        "embedded_chapters (streaming seek 256 MiB MP4)",
        &streaming_stat,
    );

    fs::remove_file(path).ok();

    // 2. Sidecar parsing benchmarks
    let cue_content = r#"
TITLE "Oathbringer"
FILE "Oathbringer.mp3" MP3
  TRACK 01 AUDIO
    TITLE "Prologue: To Weep"
    INDEX 01 00:00:00
  TRACK 02 AUDIO
    TITLE "Chapter 1: The Storm"
    INDEX 01 15:30:00
  TRACK 03 AUDIO
    TITLE "Chapter 2: Parshmen"
    INDEX 01 32:45:00
  TRACK 04 AUDIO
    TITLE "Chapter 3: Unity"
    INDEX 01 48:10:00
"#;
    let cue_path = std::env::temp_dir().join(format!("bench-cue-{}.cue", std::process::id()));
    let audio_dummy = std::env::temp_dir().join(format!("bench-cue-{}.mp3", std::process::id()));
    fs::write(&cue_path, cue_content).unwrap();
    fs::write(&audio_dummy, b"dummy").unwrap();

    let cue_stat = measure(100, || {
        let chaps = resolve_chapters(&audio_dummy, 3_600_000, "Book");
        assert_eq!(chaps.len(), 4);
    });
    print_stat("resolve_chapters (CUE sidecar parsing)", &cue_stat);

    fs::remove_file(cue_path).ok();
    fs::remove_file(audio_dummy).ok();

    // 3. Audio fixtures real metadata parsing
    let fixtures_dir = Path::new("crates/fixtures");
    if fixtures_dir.exists() {
        for entry in [
            "tagged_book.m4b",
            "tagged_book.mp3",
            "tagged_book.m4a",
            "tagged_book.opus",
        ] {
            let fixture = fixtures_dir.join(entry);
            if fixture.exists() {
                let cache_dir = std::env::temp_dir().join("shrovia-bench-cache");
                let stat = measure(30, || {
                    let meta = shrovia_metadata::parse_file(&fixture, &cache_dir, "fp123").unwrap();
                    assert!(!meta.title.is_empty());
                });
                let label = format!("parse_file ({})", entry);
                print_stat(&label, &stat);
            }
        }
    }
}

fn bench_scanner_and_watcher() {
    println!("\n================================================================================");
    println!(" [5] SCANNER & WATCHER PIPELINE");
    println!("================================================================================");

    let test_folder =
        std::env::temp_dir().join(format!("shrovia-bench-scanner-{}", std::process::id()));
    let cache_dir =
        std::env::temp_dir().join(format!("shrovia-bench-cache-{}", std::process::id()));
    fs::create_dir_all(&test_folder).unwrap();
    fs::create_dir_all(&cache_dir).unwrap();

    // Copy a fixture into 50 files with slight size variations to simulate a real library
    let src_fixture = Path::new("crates/fixtures/tagged_book.mp3");
    let content = if src_fixture.exists() {
        fs::read(src_fixture).unwrap()
    } else {
        vec![0u8; 1024]
    };

    const BOOK_COUNT: usize = 50;
    for i in 0..BOOK_COUNT {
        let mut book_bytes = content.clone();
        // ensure distinct fingerprints and sizes
        book_bytes.extend_from_slice(&(i as u32).to_le_bytes());
        fs::write(
            test_folder.join(format!("audiobook_{i:03}.mp3")),
            &book_bytes,
        )
        .unwrap();
    }

    // 1. Cold Scan (nothing in prior)
    let t0 = Instant::now();
    let cold_res = scan_folder(&test_folder, &cache_dir, &[], None).unwrap();
    let cold_dur = t0.elapsed();
    println!(
        "  Cold Scan ({} files): {:>8.2} ms total ({:>6.2} ms/file) | added={} failures={}",
        BOOK_COUNT,
        cold_dur.as_secs_f64() * 1000.0,
        cold_dur.as_secs_f64() * 1000.0 / BOOK_COUNT as f64,
        cold_res.added.len(),
        cold_res.failures.len()
    );

    // Build prior list
    let prior: Vec<PriorFile> = cold_res
        .added
        .iter()
        .map(|b| PriorFile {
            path: PathBuf::from(&b.file_path),
            size: b.file_size as u64,
            modified_at: b.modified_at,
            fingerprint: b.fingerprint.clone(),
        })
        .collect();

    // 2. Incremental Rescan (all unchanged)
    let inc_stat = measure(50, || {
        let res = scan_folder(&test_folder, &cache_dir, &prior, None).unwrap();
        assert_eq!(res.unchanged, BOOK_COUNT);
        assert_eq!(res.added.len(), 0);
    });
    print_stat(
        "Incremental Scan (50 files unchanged: fast path)",
        &inc_stat,
    );

    // 3. Incremental Rescan with 1 modified file
    let target_file = test_folder.join("audiobook_000.mp3");
    let mut modified_bytes = fs::read(&target_file).unwrap();
    modified_bytes.push(0xFF);
    fs::write(&target_file, &modified_bytes).unwrap();

    let mod_stat = measure(20, || {
        let res = scan_folder(&test_folder, &cache_dir, &prior, None).unwrap();
        assert_eq!(res.unchanged, BOOK_COUNT - 1);
        assert_eq!(res.added.len(), 1);
    });
    print_stat("Incremental Scan (1 modified, 49 unchanged)", &mod_stat);

    // 4. Watcher burst benchmark
    let (tx, rx) = mpsc::channel();
    let watcher = watch_folder(&test_folder, Duration::from_millis(50), move |update, _| {
        let _ = tx.send(update);
    })
    .unwrap();

    // Drain initial startup event
    let _ = rx.recv_timeout(Duration::from_millis(500));

    let t_burst = Instant::now();
    const BURST_COUNT: usize = 200;
    for i in 0..BURST_COUNT {
        let _ = fs::write(test_folder.join(format!("burst_{i}.mp3")), b"event");
    }

    let mut detected = HashSet::new();
    while detected.len() < BURST_COUNT && t_burst.elapsed() < Duration::from_secs(3) {
        if let Ok(WatchUpdate::Changed(paths)) = rx.recv_timeout(Duration::from_millis(500)) {
            detected.extend(paths);
        } else {
            break;
        }
    }
    let burst_elapsed = t_burst.elapsed();
    println!(
        "  Watcher Event Throughput: {} / {} events coalesced in {:>6.2} ms ({:.0} files/sec)",
        detected.len(),
        BURST_COUNT,
        burst_elapsed.as_secs_f64() * 1000.0,
        detected.len() as f64 / burst_elapsed.as_secs_f64()
    );

    drop(watcher);
    fs::remove_dir_all(test_folder).ok();
    fs::remove_dir_all(cache_dir).ok();
}

fn bench_waveform() {
    println!("\n================================================================================");
    println!(" [6] WAVEFORM EXTRACTION & DECODER EFFICIENCY");
    println!("================================================================================");

    let fixtures = [
        ("tagged_book.m4b", AudioFormat::M4b),
        ("tagged_book.mp3", AudioFormat::Mp3),
        ("audio_track.mp4", AudioFormat::Mp4),
    ];

    for (file_name, format) in fixtures {
        let fixture_path = Path::new("crates/fixtures").join(file_name);
        if !fixture_path.exists() {
            continue;
        }
        let size_kb = fs::metadata(&fixture_path).map(|m| m.len()).unwrap_or(0) / 1024;

        let stat = measure(20, || {
            let peaks = waveform_peaks(&fixture_path, format, 4000).unwrap();
            assert_eq!(peaks.len(), 4000);
        });
        let label = format!("waveform_peaks 4000 bars ({}, {} KiB)", file_name, size_kb);
        print_stat(&label, &stat);
    }
}

fn bench_concurrency_and_contention() {
    println!("\n================================================================================");
    println!(" [7] CONCURRENCY & MUTEX LOCK CONTENTION UNDER LOAD");
    println!("================================================================================");

    let store = Arc::new(LibraryStore::open_in_memory().unwrap());
    for i in 0..1000 {
        store.upsert_book(make_book_summary(i)).unwrap();
    }

    // Baseline: un-contended read latency
    let baseline_read_stat = measure(50, || {
        let books = store
            .search_books(
                Some("Sanderson".to_string()),
                "added_at".to_string(),
                true,
                Some(20),
                0,
            )
            .unwrap();
        assert!(!books.is_empty());
    });
    print_stat("Baseline search_books (no contention)", &baseline_read_stat);

    // Contended: background thread continuously writes/updates books holding the mutex
    let stop_flag = Arc::new(AtomicBool::new(false));
    let writer_stop = Arc::clone(&stop_flag);
    let writer_store = Arc::clone(&store);

    let writer_thread = std::thread::spawn(move || {
        let mut id = 20_000usize;
        while !writer_stop.load(Ordering::Relaxed) {
            id += 1;
            let _ = writer_store.upsert_book(make_book_summary(id));
            std::thread::yield_now();
        }
    });

    let contended_read_stat = measure(50, || {
        let books = store
            .search_books(
                Some("Sanderson".to_string()),
                "added_at".to_string(),
                true,
                Some(20),
                0,
            )
            .unwrap();
        assert!(!books.is_empty());
    });
    print_stat(
        "Contended search_books (during active writes)",
        &contended_read_stat,
    );

    stop_flag.store(true, Ordering::Relaxed);
    writer_thread.join().unwrap();

    let slowdown = contended_read_stat.mean_us / baseline_read_stat.mean_us;
    println!(
        "  -> Contention slowdown factor: {:.2}x higher latency under write load",
        slowdown
    );
}

fn bench_jni_marshalling() {
    println!("\n================================================================================");
    println!(" [8] JNI / IPC JSON MARSHALLING OVERHEAD");
    println!("================================================================================");

    for &count in &[20usize, 100, 500] {
        let summaries: Vec<BookSummary> = (0..count).map(make_book_summary).collect();
        let mut json_len = 0;
        let stat = measure(100, || {
            let json = serde_json::to_string(&summaries).unwrap();
            json_len = json.len();
        });
        let label = format!(
            "serde_json::to_string ({} books, {} KiB JSON)",
            count,
            json_len / 1024
        );
        print_stat(&label, &stat);
    }
}

// Helper to make BookSummary
fn make_book_summary(id: usize) -> BookSummary {
    BookSummary {
        book_id: format!("book-{id:06}"),
        file_path: format!("/audiobooks/author/book-{id:06}.m4b"),
        fingerprint: format!("fp-{id:06}"),
        title: format!("Audiobook Title Number {id}"),
        author: Some("Brandon Sanderson".to_string()),
        album: Some("Cosmere Saga".to_string()),
        narrator: Some("Michael Kramer".to_string()),
        series: Some("Stormlight".to_string()),
        series_position: None,
        publisher: Some("Tor".to_string()),
        genre: Some("Fantasy".to_string()),
        year: Some("2024".to_string()),
        description: Some("An epic tale of knights and radiants.".to_string()),
        duration_ms: 36_000_000,
        format: "m4b".to_string(),
        bitrate_kbps: Some(128),
        sample_rate_hz: Some(44_100),
        cover_art_path: Some(format!("/cache/covers/book-{id:06}.jpg")),
        file_size: 150_000_000,
        modified_at: 1_700_000_000,
        added_at: 1_700_000_000 + id as i64,
        last_played_at: Some(1_700_100_000),
        resume_position_ms: Some(120_000),
        is_favorite: id.is_multiple_of(5),
    }
}

fn boxed(kind: &[u8; 4], payload: &[u8]) -> Vec<u8> {
    let mut bytes = Vec::with_capacity(8 + payload.len());
    bytes.extend_from_slice(&((8 + payload.len()) as u32).to_be_bytes());
    bytes.extend_from_slice(kind);
    bytes.extend_from_slice(payload);
    bytes
}

static mut RAND_STATE: u32 = 123456789;
fn rand_u32() -> u32 {
    unsafe {
        RAND_STATE = RAND_STATE.wrapping_mul(1664525).wrapping_add(1013904223);
        RAND_STATE
    }
}

fn main() {
    println!("================================================================================");
    println!(" AUDIOBOOL RUST-CORE BACKEND BENCHMARK SUITE");
    println!("================================================================================");
    println!(
        "  Timestamp: {:?}",
        SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .unwrap()
            .as_secs()
    );
    println!(
        "  CPUs:      {}",
        std::thread::available_parallelism()
            .map(|n| n.get())
            .unwrap_or(1)
    );
    println!("  Initial RSS: {} KiB", peak_rss_kib().unwrap_or(0));

    bench_database();
    bench_query_plans();
    bench_fingerprinting();
    bench_metadata_parsing();
    bench_scanner_and_watcher();
    bench_waveform();
    bench_concurrency_and_contention();
    bench_jni_marshalling();

    println!("\n================================================================================");
    println!(" BENCHMARK SUITE FINISHED SUCCESSFULLY");
    println!(" Peak Process RSS: {} KiB", peak_rss_kib().unwrap_or(0));
    println!("================================================================================");
}
