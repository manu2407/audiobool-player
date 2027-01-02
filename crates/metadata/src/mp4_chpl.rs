//! Nero `chpl` chapter-box parsing.
//!
//! Parses the payload of an MP4 `chpl` box (the Nero chapter box, also
//! written by FFmpeg as `moov/udta/chpl`) into [`ParsedChapter`]s. Times are
//! stored in 100 ns units and converted to milliseconds here.

use std::io::Read;

use crate::chapters::ParsedChapter;
use crate::embedded::fill_ends_from_next_start;

/// Parses the Nero `chpl` chapter box from a reader positioned at its
/// payload.
///
/// Two layouts appear in the wild:
///  - FFmpeg:   u32 version+flags, u32 zero, u8 count, then entries.
///  - Spec:     u32 version+flags, u32 count, then entries.
///
/// `payload_len` is the total box payload length (after the box header).
pub(crate) fn parse_chpl<R: Read>(mut reader: R, payload_len: u64) -> Vec<ParsedChapter> {
    if payload_len < 12 {
        return Vec::new();
    }

    let mut header = [0_u8; 8];
    if reader.read_exact(&mut header).is_err() {
        return Vec::new();
    }
    // Two layouts appear in the wild:
    //  - FFmpeg:   u32 version+flags, u32 zero, u8 count, then entries.
    //  - Spec:     u32 version+flags, u32 count, then entries.
    let (count, mut remaining) = if header[4..8] == [0, 0, 0, 0] {
        let mut count = [0_u8; 1];
        if reader.read_exact(&mut count).is_err() {
            return Vec::new();
        }
        (count[0] as u64, payload_len - 9)
    } else {
        (
            u32::from_be_bytes(header[4..8].try_into().expect("four-byte slice")) as u64,
            payload_len - 8,
        )
    };

    let mut chapters = Vec::new();
    for _ in 0..count {
        if remaining < 9 {
            break;
        }
        let mut start_units = [0_u8; 8];
        let mut title_len = [0_u8; 1];
        if reader.read_exact(&mut start_units).is_err()
            || reader.read_exact(&mut title_len).is_err()
        {
            break;
        }
        remaining -= 9;
        let title_len = title_len[0] as u64;
        if remaining < title_len {
            break;
        }
        let mut title = vec![0_u8; title_len as usize];
        if reader.read_exact(&mut title).is_err() {
            break;
        }
        remaining -= title_len;
        let start_ms = u64::from_be_bytes(start_units) / 10_000;
        chapters.push(ParsedChapter {
            title: String::from_utf8_lossy(&title).into_owned(),
            start_ms: start_ms as i64,
            end_ms: 0, // Filled in by the caller from the next start.
        });
    }
    fill_ends_from_next_start(chapters)
}
