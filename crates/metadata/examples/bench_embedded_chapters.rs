use std::fs::{self, File};
use std::io::{Cursor, Seek, SeekFrom, Write};
use std::time::Instant;

use shrovia_metadata::embedded::{embedded_chapters, mp4_chapters_from};

fn boxed(kind: &[u8; 4], payload: &[u8]) -> Vec<u8> {
    let mut bytes = Vec::with_capacity(8 + payload.len());
    bytes.extend_from_slice(&((8 + payload.len()) as u32).to_be_bytes());
    bytes.extend_from_slice(kind);
    bytes.extend_from_slice(payload);
    bytes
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

fn main() {
    let mut arguments = std::env::args().skip(1);
    let media_mib = arguments
        .next()
        .and_then(|value| value.parse::<u64>().ok())
        .unwrap_or(256);
    let iterations = arguments
        .next()
        .and_then(|value| value.parse::<usize>().ok())
        .unwrap_or(11);
    let mode = arguments.next().unwrap_or_else(|| "bounded".to_owned());
    assert!(iterations > 0);
    assert!(mode == "baseline" || mode == "bounded");
    let media_bytes = media_mib * 1024 * 1024;
    assert!(media_bytes + 8 <= u32::MAX as u64);

    let path = std::env::temp_dir().join(format!(
        "shrovia-chapter-benchmark-{}.m4b",
        std::process::id()
    ));
    let mut file = File::create(&path).expect("create benchmark file");
    file.write_all(&boxed(b"ftyp", b"M4B "))
        .expect("write ftyp");
    file.write_all(&((media_bytes + 8) as u32).to_be_bytes())
        .expect("write mdat size");
    file.write_all(b"mdat").expect("write mdat type");
    file.seek(SeekFrom::Current(media_bytes as i64))
        .expect("create sparse media payload");

    let mut chapter_payload = Vec::new();
    chapter_payload.extend_from_slice(&0x0100_0000u32.to_be_bytes());
    chapter_payload.extend_from_slice(&0u32.to_be_bytes());
    chapter_payload.push(1);
    chapter_payload.extend_from_slice(&0u64.to_be_bytes());
    chapter_payload.push(5);
    chapter_payload.extend_from_slice(b"Intro");
    let chapter = boxed(b"chpl", &chapter_payload);
    let user_data = boxed(b"udta", &chapter);
    file.write_all(&boxed(b"moov", &user_data))
        .expect("write moov");
    drop(file);

    let mut samples = Vec::with_capacity(iterations);
    for _ in 0..iterations {
        let started = Instant::now();
        let chapter_count = if mode == "baseline" {
            let bytes = fs::read(&path).expect("read complete benchmark file");
            let mut cursor = Cursor::new(&bytes);
            mp4_chapters_from(&mut cursor, bytes.len() as u64)
                .expect("parse chapters")
                .len()
        } else {
            embedded_chapters(&path).expect("recognize MP4").len()
        };
        assert_eq!(chapter_count, 1);
        samples.push(started.elapsed().as_secs_f64() * 1000.0);
    }
    samples.sort_by(f64::total_cmp);
    let median = samples[samples.len() / 2];
    println!(
        "mode={mode} file_mib={media_mib} iterations={iterations} median_ms={median:.3} min_ms={:.3} max_ms={:.3} peak_rss_kib={}",
        samples[0],
        samples[samples.len() - 1],
        peak_rss_kib()
            .map(|value| value.to_string())
            .unwrap_or_else(|| "unavailable".to_owned())
    );

    fs::remove_file(path).expect("remove benchmark file");
}
