//! Duration probing with symphonia as a fallback when lofty reports none
//! (notably Opus, where lofty does not compute durations).

use std::fs::File;
use std::path::Path;

use symphonia::core::formats::probe::Hint;
use symphonia::core::formats::FormatOptions;
use symphonia::core::io::MediaSourceStream;
use symphonia::core::meta::MetadataOptions;
use symphonia::core::units::Timestamp;

use crate::format::AudioFormat;

/// Probes the duration of an audio file in whole milliseconds.
///
/// Only the container format readers are enabled in this crate's symphonia
/// features; no audio decoding happens.
///
/// Returns `None` when the file cannot be probed or no duration is derivable.
pub fn symphonia_duration_ms(path: &Path, format: AudioFormat) -> Option<i64> {
    let file = File::open(path).ok()?;
    let mut hint = Hint::new();
    hint.with_extension(format.as_str());
    let mss = MediaSourceStream::new(Box::new(file), Default::default());
    let reader = symphonia::default::get_probe()
        .probe(
            &hint,
            mss,
            FormatOptions::default(),
            MetadataOptions::default(),
        )
        .ok()?;

    let info = reader.media_info();
    let time_base = info.time_base?;
    let duration = info.duration?;
    let nanos = time_base
        .calc_time(Timestamp::new(duration.get() as i64))?
        .as_nanos();
    Some((nanos / 1_000_000) as i64)
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::path::PathBuf;

    #[test]
    fn missing_file_returns_none() {
        assert_eq!(
            symphonia_duration_ms(&PathBuf::from("/nonexistent/nope.mp3"), AudioFormat::Mp3),
            None
        );
    }
}
