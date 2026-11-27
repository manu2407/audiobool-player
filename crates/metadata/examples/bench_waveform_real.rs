use shrovia_metadata::{format, waveform};
use std::time::Instant;

fn run(label: &str, path: &std::path::Path) {
    let Some(fmt) = format::from_path(path) else {
        return println!("{label}: unsupported");
    };
    let started = Instant::now();
    let peaks = waveform::waveform_peaks(path, fmt, 4000);
    let elapsed = started.elapsed();
    let size_mib = std::fs::metadata(path).map(|m| m.len()).unwrap_or(0) as f64 / 1_048_576.0;
    println!(
        "{label}: {:?} | {:.1} MiB | sampled extraction {:?} | bars={}",
        fmt,
        size_mib,
        elapsed,
        peaks.map(|p| p.len()).unwrap_or(0)
    );
}

fn main() {
    run(
        "RI ch100 ogg",
        std::path::Path::new("/home/manu/Audiobook/Reverend-Insanity (ch1-100)/Reverend Insanity - Ch.100 - White Jade Gu.ogg"),
    );
    run(
        "MoL Arc3 m4b",
        std::path::Path::new("/home/manu/.local/share/Trash/files/MotherOfLearning/Arc 3 - Mother of Learning Arc 3.m4b"),
    );
}
