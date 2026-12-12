//! Real audio waveform extraction into per-time bucket peak levels.
//!
//! Two strategies share one output contract:
//! - Dense: full decode, exact peaks. Used for short files where it is cheap.
//! - Sampled: coarse-seek to evenly spaced windows and decode only those.
//!   Long audiobooks (10+ hours) cost milliseconds of CPU instead of minutes,
//!   while staying visually indistinguishable for ambient/waveform rendering.

use std::fs::File;
use std::path::Path;

use symphonia::core::codecs::audio::{AudioDecoder, AudioDecoderOptions};
use symphonia::core::errors::Error as SymphoniaError;
use symphonia::core::formats::probe::Hint;
use symphonia::core::formats::{FormatOptions, FormatReader, SeekMode, SeekTo, TrackType};
use symphonia::core::io::MediaSourceStream;
use symphonia::core::meta::MetadataOptions;
use symphonia::core::units::Time;

use crate::format::AudioFormat;

/// Decode windows sampled across the file in sparse mode. Ambient visuals
/// need smooth energy over time, not sample-exact peaks.
const SAMPLE_WINDOWS: usize = 512;
/// Packets decoded per window (~a fraction of a second of audio each).
const PACKETS_PER_WINDOW: usize = 8;
/// Files shorter than this are dense-decoded; sampling saves nothing there.
const SPARSE_MIN_DURATION_MS: f64 = 20_000.0;
/// Consecutive packet/decode errors tolerated by the dense scan before it
/// stops and returns the peaks gathered so far. Isolated corrupt packets
/// occur in real files, but 64 failures in a row mean a broken stream the
/// decoder is not advancing through; without a cap such a stream loops
/// forever producing errors instead of packets.
const MAX_CONSECUTIVE_DECODE_ERRORS: usize = 64;

/// Counts consecutive decode errors, resetting on a successful decode.
struct ConsecutiveErrorBudget {
    consecutive: usize,
    limit: usize,
}

impl ConsecutiveErrorBudget {
    fn new(limit: usize) -> Self {
        Self {
            consecutive: 0,
            limit,
        }
    }

    /// Records one error; returns `true` when the budget is exhausted.
    fn record_error(&mut self) -> bool {
        self.consecutive += 1;
        self.consecutive >= self.limit
    }

    fn record_success(&mut self) {
        self.consecutive = 0;
    }
}

struct Probe {
    reader: Box<dyn FormatReader>,
    decoder: Box<dyn AudioDecoder>,
    track_id: u32,
    time_base: Option<symphonia::core::units::TimeBase>,
    total_ms: f64,
}

fn probe(path: &Path, format: AudioFormat) -> Option<Probe> {
    let file = File::open(path).ok()?;
    let mut hint = Hint::new();
    hint.with_extension(format.as_str());
    let mss = MediaSourceStream::new(Box::new(file), Default::default());
    let probed_metadata = symphonia::default::get_probe()
        .probe(
            &hint,
            mss,
            FormatOptions::default(),
            MetadataOptions::default(),
        )
        .ok()?;
    let track = probed_metadata.default_track(TrackType::Audio)?.clone();
    let track_id = track.id;
    let params = match track.codec_params {
        Some(symphonia::core::codecs::CodecParameters::Audio(params)) => params,
        _ => return None,
    };
    let decoder = symphonia::default::get_codecs()
        .make_audio_decoder(&params, &AudioDecoderOptions::default())
        .ok()?;
    let time_base = track.time_base;
    let total_ms = probed_metadata
        .media_info()
        .duration
        .and_then(|duration| {
            time_base.map(|tb| {
                tb.calc_time(symphonia::core::units::Timestamp::new(duration.get() as i64))
            })
        })
        .flatten()
        .map(|time| time.as_secs_f64())
        .map(|secs| secs * 1000.0)
        .unwrap_or(0.0);

    Some(Probe {
        reader: probed_metadata,
        decoder,
        track_id,
        time_base,
        total_ms,
    })
}

fn packet_ms(probe: &Probe, pts: symphonia::core::units::Timestamp) -> f64 {
    probe
        .time_base
        .as_ref()
        .and_then(|tb| tb.calc_time(pts))
        .map(|t| t.as_secs_f64() * 1000.0)
        .unwrap_or(0.0)
}

/// Decodes [path] and returns [bar_count] peak levels in 0.0–1.0, one per
/// time bucket spread evenly across the whole file.
///
/// Returns `None` when the file cannot be probed, contains no decodable
/// audio track, or produces no audio frames at all. Decode errors on
/// individual packets are skipped rather than fatal.
pub fn waveform_peaks(path: &Path, format: AudioFormat, bar_count: usize) -> Option<Vec<f32>> {
    let bar_count = bar_count.max(2);

    if let Some(mut probed) = probe(path, format) {
        if probed.total_ms >= SPARSE_MIN_DURATION_MS {
            if let Some(peaks) = sampled_peaks(&mut probed, bar_count) {
                return Some(peaks);
            }
        } else if let Some(peaks) = dense_peaks(&mut probed, bar_count) {
            return Some(peaks);
        }
    }

    // Sampling can bail on unseekable streams; fall back to the exact scan.
    let mut probed = probe(path, format)?;
    dense_peaks(&mut probed, bar_count)
}

/// Exact peaks: decode every packet into its timestamp bucket.
fn dense_peaks(probe: &mut Probe, bar_count: usize) -> Option<Vec<f32>> {
    let mut peaks = vec![0.0f32; bar_count];
    let mut saw_audio = false;
    let mut errors = ConsecutiveErrorBudget::new(MAX_CONSECUTIVE_DECODE_ERRORS);

    loop {
        let packet = match probe.reader.next_packet() {
            Ok(Some(packet)) => packet,
            Ok(None) => break,
            Err(SymphoniaError::IoError(_))
            | Err(SymphoniaError::DecodeError(_))
            | Err(SymphoniaError::ResetRequired)
            | Err(SymphoniaError::Unsupported(_)) => {
                if errors.record_error() {
                    break;
                }
                continue;
            }
            Err(_) => break,
        };
        if packet.track_id != probe.track_id {
            continue;
        }
        // Bucket index by packet timestamp so every frame lands where it
        // plays, even when the decoder reports an unknown number of frames.
        // Computed before decoding: the decoded buffer borrows the decoder.
        let frame_ms = packet_ms(probe, packet.pts);
        let decoded = match probe.decoder.decode(&packet) {
            Ok(decoded) => decoded,
            Err(SymphoniaError::DecodeError(_)) => {
                if errors.record_error() {
                    break;
                }
                continue;
            }
            Err(_) => break,
        };
        errors.record_success();
        saw_audio = true;

        let bucket = if probe.total_ms > 0.0 {
            ((frame_ms / probe.total_ms) * bar_count as f64) as usize
        } else {
            0
        };
        let bucket = bucket.min(bar_count - 1);

        peaks[bucket] = peaks[bucket].max(packet_peak(&decoded));
    }

    normalize(peaks, saw_audio)
}

/// Sampled peaks: seek to evenly spaced windows, decode a few packets per
/// window, then interpolate window peaks out to [bar_count] buckets.
fn sampled_peaks(probe: &mut Probe, bar_count: usize) -> Option<Vec<f32>> {
    let mut windows = vec![0.0f32; SAMPLE_WINDOWS];
    let mut saw_audio = false;
    let window_ms = probe.total_ms / SAMPLE_WINDOWS as f64;

    for (w, slot) in windows.iter_mut().enumerate() {
        let start_ms = w as f64 * window_ms;
        let end_ms = start_ms + window_ms;
        let seek = SeekTo::Time {
            time: Time::from_millis(start_ms as i64),
            track_id: Some(probe.track_id),
        };
        if probe.reader.seek(SeekMode::Coarse, seek).is_err() {
            return None;
        }

        for _ in 0..PACKETS_PER_WINDOW {
            let packet = match probe.reader.next_packet() {
                Ok(Some(packet)) => packet,
                _ => break,
            };
            if packet.track_id != probe.track_id {
                continue;
            }
            if packet_ms(probe, packet.pts) >= end_ms {
                break;
            }
            let Ok(decoded) = probe.decoder.decode(&packet) else {
                continue;
            };
            saw_audio = true;
            *slot = slot.max(packet_peak(&decoded));
        }
    }

    if !saw_audio {
        return None;
    }

    let mut peaks = vec![0.0f32; bar_count];
    let last = SAMPLE_WINDOWS - 1;
    for (i, peak) in peaks.iter_mut().enumerate() {
        let pos = (i as f64 + 0.5) / bar_count as f64 * last as f64;
        let i0 = (pos.floor() as usize).min(last);
        let i1 = (i0 + 1).min(last);
        let t = (pos - i0 as f64) as f32;
        *peak = windows[i0] * (1.0 - t) + windows[i1] * t;
    }
    normalize(peaks, true)
}

/// Loudest sample (across channels) in a decoded audio buffer.
fn packet_peak(decoded: &symphonia::core::audio::GenericAudioBufferRef<'_>) -> f32 {
    let channel_count = decoded.spec().channels().count();
    let mut samples: Vec<f32> = Vec::with_capacity(decoded.frames() * channel_count);
    decoded.copy_to_vec_interleaved(&mut samples);
    let mut peak = 0.0f32;
    for sample in samples {
        let abs = sample.abs();
        if abs > peak {
            peak = abs;
        }
    }
    peak.min(1.0)
}

/// Normalize so the loudest bucket fills the bar, keeping a small floor so
/// quiet passages stay visible.
fn normalize(mut peaks: Vec<f32>, saw_audio: bool) -> Option<Vec<f32>> {
    if !saw_audio {
        return None;
    }
    let max = peaks.iter().copied().fold(0.0f32, f32::max);
    if max <= 0.0 {
        return Some(peaks);
    }
    for peak in &mut peaks {
        *peak = (*peak / max).max(0.03);
    }
    Some(peaks)
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::Write;
    use std::path::PathBuf;

    /// Writes a 16-bit mono PCM WAV: `pre_secs` silence, one second of a loud
    /// sine, `post_secs` silence.
    fn sine_wav(path: &Path, pre_secs: f32, post_secs: f32) {
        const RATE: u32 = 8_000;
        const BEEP_FREQ: f32 = 440.0;
        let total = (pre_secs + 1.0 + post_secs) * RATE as f32;
        let mut data = Vec::with_capacity(total as usize * 2);
        for sample_index in 0..(total as u32) {
            let t = sample_index as f32 / RATE as f32;
            let value = if (pre_secs..pre_secs + 1.0).contains(&t) {
                (2.0 * std::f32::consts::PI * BEEP_FREQ * t).sin() * 10_000.0
            } else {
                0.0
            };
            data.extend_from_slice(&(value as i16).to_le_bytes());
        }
        let mut wav = Vec::new();
        wav.extend_from_slice(b"RIFF");
        wav.extend_from_slice(&(36 + data.len() as u32).to_le_bytes());
        wav.extend_from_slice(b"WAVEfmt ");
        wav.extend_from_slice(&16u32.to_le_bytes());
        wav.extend_from_slice(&1u16.to_le_bytes()); // PCM
        wav.extend_from_slice(&1u16.to_le_bytes()); // mono
        wav.extend_from_slice(&RATE.to_le_bytes());
        wav.extend_from_slice(&(RATE * 2).to_le_bytes());
        wav.extend_from_slice(&2u16.to_le_bytes());
        wav.extend_from_slice(&16u16.to_le_bytes());
        wav.extend_from_slice(b"data");
        wav.extend_from_slice(&(data.len() as u32).to_le_bytes());
        wav.extend_from_slice(&data);
        let mut file = File::create(path).unwrap();
        file.write_all(&wav).unwrap();
    }

    /// Back-compat shim used by the original tests: 1s silence, 1s sine, 1s silence.
    fn silence_sine_wav(path: &Path) {
        sine_wav(path, 1.0, 1.0);
    }

    #[test]
    fn missing_file_returns_none() {
        assert_eq!(
            waveform_peaks(
                &PathBuf::from("/nonexistent/nope.wav"),
                AudioFormat::M4b,
                32
            ),
            None
        );
    }

    #[test]
    fn loud_middle_section_lands_in_the_middle_buckets() {
        let path = std::env::temp_dir().join("audiobool_waveform_middle_test.wav");
        silence_sine_wav(&path);
        let peaks = waveform_peaks(&path, AudioFormat::M4b, 12).expect("decodes");
        // The sine occupies the middle third of the file, so the middle
        // buckets must be loud while the edges stay near the floor.
        assert!(peaks[5] > 0.8, "middle loud, got {:?}", peaks);
        assert!(peaks[6] > 0.8, "middle loud, got {:?}", peaks);
        assert!(peaks[0] < 0.1, "leading silence, got {:?}", peaks);
        assert!(peaks[11] < 0.1, "trailing silence, got {:?}", peaks);
        std::fs::remove_file(&path).ok();
    }

    #[test]
    fn normalized_so_loudest_bucket_is_one() {
        let path = std::env::temp_dir().join("audiobool_waveform_norm_test.wav");
        silence_sine_wav(&path);
        let peaks = waveform_peaks(&path, AudioFormat::M4b, 4).expect("decodes");
        assert!((peaks.iter().copied().fold(0.0f32, f32::max) - 1.0).abs() < 1e-6);
        std::fs::remove_file(&path).ok();
    }

    /// Long enough to trigger the sampled path (>20 s), loud in the middle.
    #[test]
    fn long_file_uses_sampling_and_stays_accurate() {
        let path = std::env::temp_dir().join("audiobool_waveform_sparse_test.wav");
        sine_wav(&path, 20.0, 20.0); // 41 s total, sine at 20–21 s ≈ middle
        let started = std::time::Instant::now();
        let peaks = waveform_peaks(&path, AudioFormat::M4b, 4000).expect("decodes");
        println!("sampled extraction took {:?}", started.elapsed());

        assert_eq!(peaks.len(), 4000);
        let mid = peaks[1900..2100].iter().copied().fold(0.0f32, f32::max);
        let edge = peaks[..200].iter().copied().fold(0.0f32, f32::max);
        assert!(mid > 0.5, "middle loud, got {mid}");
        assert!(edge < 0.2, "leading silence quiet, got {edge}");
        std::fs::remove_file(&path).ok();
    }

    #[test]
    fn consecutive_error_budget_caps_errors_and_resets_on_success() {
        let mut budget = ConsecutiveErrorBudget::new(3);
        assert!(!budget.record_error());
        assert!(!budget.record_error());
        assert!(budget.record_error(), "third consecutive error exhausts");

        budget.record_success();
        assert!(!budget.record_error());
        assert!(!budget.record_error());
        budget.record_success();
        assert!(!budget.record_error());
    }

    #[test]
    fn dense_error_cap_constant_is_bounded() {
        assert_eq!(MAX_CONSECUTIVE_DECODE_ERRORS, 64);
    }

    #[test]
    fn corrupt_file_returns_none_instead_of_looping() {
        let path = std::env::temp_dir().join("audiobool_waveform_corrupt_test.wav");
        let mut file = File::create(&path).unwrap();
        file.write_all(b"this is not audio data, just text repeated ")
            .unwrap();
        for _ in 0..10_000 {
            file.write_all(b"garbage-garbage-garbage ").unwrap();
        }
        drop(file);
        assert_eq!(waveform_peaks(&path, AudioFormat::M4b, 32), None);
        std::fs::remove_file(&path).ok();
    }
}
