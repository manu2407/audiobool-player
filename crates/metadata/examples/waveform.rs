//! Diagnostic tool: decodes an audiobook and reports waveform extraction
//! timing plus peak statistics.
//!
//! Usage: cargo run -q -p audiobool-metadata --example waveform -- <path> [bars]

use std::path::PathBuf;
use std::time::Instant;

use audiobool_metadata::format::from_path;
use audiobool_metadata::waveform::waveform_peaks;

fn main() {
    let args: Vec<String> = std::env::args().collect();
    let path = PathBuf::from(args.get(1).expect("usage: waveform <path> [bars]"));
    let bars: usize = args
        .get(2)
        .and_then(|value| value.parse().ok())
        .unwrap_or(120);
    let format = from_path(&path)
        .unwrap_or_else(|| panic!("unsupported format for {}", path.display()));

    let started = Instant::now();
    match waveform_peaks(&path, format, bars) {
        Some(peaks) => {
            let elapsed = started.elapsed();
            let max = peaks.iter().copied().fold(0.0f32, f32::max);
            let min = peaks.iter().copied().fold(1.0f32, f32::min);
            println!(
                "decoded in {:.1}s ({} bars, max {max:.2}, min {min:.2})",
                elapsed.as_secs_f64(),
                peaks.len()
            );
        }
        None => println!("no decodable audio track"),
    }
}