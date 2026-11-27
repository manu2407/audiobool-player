//! Measures what "loading chapters/bookmarks/waveform again" actually costs
//! from the existing SQLite cache — the thing a zip+TTL layer was proposed to replace.
use shrovia_db::{ChapterRecord, Database};
use std::time::Instant;

fn main() {
    let mut db = Database::open_in_memory().unwrap();
    let book = shrovia_db::BookRecord {
        book_id: "b1".into(),
        file_path: "/x.m4b".into(),
        fingerprint: "f".into(),
        title: "T".into(),
        author: None,
        album: None,
        narrator: None,
        series: None,
        series_position: None,
        publisher: None,
        genre: None,
        year: None,
        description: None,
        duration_ms: 36_000_000,
        format: "m4b".into(),
        bitrate_kbps: None,
        sample_rate_hz: None,
        cover_art_path: None,
        file_size: 1,
        modified_at: 0,
        added_at: 0,
        last_played_at: None,
        resume_position_ms: None,
        is_favorite: false,
    };
    db.upsert_book(&book).unwrap();
    let chapters: Vec<ChapterRecord> = (0..120)
        .map(|i| ChapterRecord {
            chapter_id: format!("c{i}"),
            book_id: "b1".into(),
            title: format!("Chapter {i} — The Long Expected Party"),
            start_ms: i as i64 * 60_000,
            end_ms: (i as i64 + 1) * 60_000,
            chapter_index: i,
        })
        .collect();
    db.save_chapters("b1", &chapters).unwrap();
    for i in 0..25 {
        db.add_bookmark("b1", i as i64 * 90_000, Some(&format!("note {i}")))
            .unwrap();
    }
    let peaks: Vec<f32> = (0..4000).map(|i| (i % 255) as f32 / 255.0).collect();
    db.save_waveform("b1", &peaks).unwrap();

    const N: usize = 500;
    fn bench(label: &str, db: &Database, n: usize, f: impl Fn(&Database) -> usize) {
        f(db);
        let t = Instant::now();
        for _ in 0..n {
            f(db);
        }
        println!(
            "{label:<28} {:>8.3} µs/op",
            t.elapsed().as_nanos() as f64 / n as f64 / 1000.0
        );
    }
    bench("list_chapters (120)", &db, N, |d| {
        d.list_chapters("b1").unwrap().len()
    });
    bench("list_bookmarks (25)", &db, N, |d| {
        d.list_bookmarks("b1").unwrap().len()
    });
    bench("waveform read (4000 f32)", &db, N, |d| {
        d.waveform("b1").unwrap().map(|p| p.len()).unwrap_or(0)
    });
}
