//! Embedded chapter parsing for MP4/M4B and ID3/MP3 containers.
//!
//! The container parsing (ID3 `CTOC`/`CHAP`, MP4 `chpl`, QuickTime chapter
//! tracks) is delegated to `shrovia-metadata`; this module keeps kestrel's
//! public chapter API stable and converts
//! `shrovia_metadata::chapters::ParsedChapter` into kestrel's own
//! `ParsedChapter`. The MP4 box-reading helpers used by `stream_index`
//! (`children_in`, `chunk_offsets_in`, `find_box_in`, `read_box_at`,
//! `read_u32_at`, `read_u64_at`, `track_handler`, `track_timescale`,
//! `BoxPayload`) are retained here unchanged.

use std::io::{self, Read, Seek, SeekFrom};
use std::path::Path;

use crate::db::ChapterRow;
use shrovia_metadata::embedded;

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct ParsedChapter {
    pub title: String,
    pub start_ms: i64,
    pub end_ms: i64,
}

impl From<shrovia_metadata::chapters::ParsedChapter> for ParsedChapter {
    fn from(c: shrovia_metadata::chapters::ParsedChapter) -> Self {
        ParsedChapter {
            title: c.title,
            start_ms: c.start_ms,
            end_ms: c.end_ms,
        }
    }
}

pub fn extract_chapters(path: &Path, total_duration_sec: i64) -> Vec<ChapterRow> {
    if let Some(mut chaps) = embedded_chapters(path) {
        if !chaps.is_empty() {
            if let Some(last) = chaps.last_mut() {
                if (last.end_ms <= last.start_ms || last.end_ms == 0) && total_duration_sec > 0 {
                    last.end_ms = (total_duration_sec * 1000).max(last.start_ms);
                }
            }
            return chaps
                .into_iter()
                .enumerate()
                .map(|(i, c)| ChapterRow {
                    index: i as i64,
                    title: if c.title.trim().is_empty() {
                        format!("Chapter {}", i + 1)
                    } else {
                        c.title.trim().to_string()
                    },
                    start_sec: (c.start_ms / 1000).max(0),
                    end_sec: (c.end_ms / 1000).max(c.start_ms / 1000),
                })
                .collect();
        }
    }
    Vec::new()
}


#[allow(dead_code)]
const ID3_HEADER_LEN: usize = 10;
#[allow(dead_code)]
const FRAME_HEADER_LEN: usize = 10;

#[derive(Debug, Clone, Copy)]
#[allow(dead_code)]
pub struct Id3Frame<'a> {
    pub id: &'a [u8; 4],
    pub payload: &'a [u8],
}

#[allow(dead_code)]
pub fn id3_frames(bytes: &[u8]) -> Vec<Id3Frame<'_>> {
    let Some(header) = bytes.get(..ID3_HEADER_LEN) else {
        return Vec::new();
    };
    if &header[0..3] != b"ID3" {
        return Vec::new();
    }

    let major_version = header[3];
    if !(2..=4).contains(&major_version) {
        return Vec::new();
    }

    let tag_size = ((header[6] as usize & 0x7f) << 21)
        | ((header[7] as usize & 0x7f) << 14)
        | ((header[8] as usize & 0x7f) << 7)
        | (header[9] as usize & 0x7f);

    let tag_bytes = match bytes.get(ID3_HEADER_LEN..ID3_HEADER_LEN + tag_size) {
        Some(slice) => slice,
        None => match bytes.get(ID3_HEADER_LEN..) {
            Some(slice) => slice,
            None => return Vec::new(),
        },
    };

    let mut cursor = 0usize;
    let mut frames = Vec::new();

    while cursor + FRAME_HEADER_LEN <= tag_bytes.len() {
        let frame_header = &tag_bytes[cursor..cursor + FRAME_HEADER_LEN];

        if frame_header.iter().all(|&b| b == 0) {
            break;
        }

        let frame_id = match frame_header[0..4].try_into() {
            Ok(id) => id,
            Err(_) => break,
        };

        let frame_size = if major_version == 4 {
            ((frame_header[4] as usize & 0x7f) << 21)
                | ((frame_header[5] as usize & 0x7f) << 14)
                | ((frame_header[6] as usize & 0x7f) << 7)
                | (frame_header[7] as usize)
        } else {
            ((frame_header[4] as usize) << 24)
                | ((frame_header[5] as usize) << 16)
                | ((frame_header[6] as usize) << 8)
                | (frame_header[7] as usize)
        };

        let payload_start = cursor + FRAME_HEADER_LEN;
        let payload_end = payload_start + frame_size;

        if payload_end > tag_bytes.len() {
            break;
        }

        let payload = &tag_bytes[payload_start..payload_end];
        frames.push(Id3Frame {
            id: frame_id,
            payload,
        });

        cursor = payload_end;
    }

    frames
}

/// Parses embedded chapters from an audio file, if the container has them.
///
/// Delegates to `shrovia_metadata::embedded::embedded_chapters`. Returns
/// `None` when the file is not an ID3v2 or MP4 container. Returns an empty
/// list when the container has no recognizable chapter data.
pub fn embedded_chapters(path: &Path) -> Option<Vec<ParsedChapter>> {
    embedded::embedded_chapters(path).map(|chaps| {
        chaps.into_iter().map(ParsedChapter::from).collect()
    })
}

/// Parses ID3v2 `CTOC`/`CHAP` frames into ordered chapters.
///
/// Delegates to `shrovia_metadata::embedded::id3_chapters`.
#[allow(dead_code)]
pub fn id3_chapters(bytes: &[u8]) -> Vec<ParsedChapter> {
    embedded::id3_chapters(bytes)
        .into_iter()
        .map(ParsedChapter::from)
        .collect()
}

/// Parses the Nero `chpl` chapter box from an MP4 file's top-level boxes.
///
/// Delegates to the streaming `shrovia_metadata::embedded::mp4_chapters_from`.
#[allow(dead_code)]
pub fn mp4_chapters(bytes: &[u8]) -> Vec<ParsedChapter> {
    let mut cursor = std::io::Cursor::new(bytes);
    embedded::mp4_chapters_from(&mut cursor, bytes.len() as u64)
        .unwrap_or_default()
        .into_iter()
        .map(ParsedChapter::from)
        .collect()
}

// ---------------------------------------------------------------------------
// Retained MP4 box readers (pub(crate), used by stream_index).
// ---------------------------------------------------------------------------

/// Iterates the direct children of a container box, in file order.
pub(crate) fn children_in<R: Read + Seek>(
    reader: &mut R,
    parent: BoxPayload,
) -> io::Result<Vec<([u8; 4], BoxPayload)>> {
    let mut children = Vec::new();
    let mut position = parent.start;
    while position < parent.end {
        let Some((kind, payload)) = read_box_at(reader, position, parent.end)? else {
            break;
        };
        children.push((kind, payload));
        position = payload.end;
    }
    Ok(children)
}

/// Reads chunk file offsets from a track's `stbl`/`stco` or `stco64` box.
pub(crate) fn chunk_offsets_in<R: Read + Seek>(reader: &mut R, stbl: BoxPayload) -> io::Result<Vec<u64>> {
    let co64 = find_box_in(reader, stbl.start, stbl.end, b"co64")?;
    let stco = find_box_in(reader, stbl.start, stbl.end, b"stco")?;
    let (payload, wide) = match (co64, stco) {
        (Some(b), _) => (b, true),
        (None, Some(b)) => (b, false),
        (None, None) => return Ok(Vec::new()),
    };
    if payload.end.saturating_sub(payload.start) < 8 {
        return Ok(Vec::new());
    }
    let count = read_u32_at(reader, payload.start + 4)? as usize;
    if count > 10_000_000 {
        return Ok(Vec::new());
    }
    let entry_size = if wide { 8 } else { 4 };
    if payload.end.saturating_sub(payload.start + 8) < count as u64 * entry_size {
        return Ok(Vec::new());
    }
    let mut offsets = Vec::with_capacity(count);
    let mut position = payload.start + 8;
    for _ in 0..count {
        let offset = if wide {
            read_u64_at(reader, position)?
        } else {
            read_u32_at(reader, position)? as u64
        };
        offsets.push(offset);
        position += entry_size;
    }
    Ok(offsets)
}

/// Finds the payload of the first box with `kind` at the current level.
///
/// Handles the 64-bit size variant (`size == 1`).
pub(crate) fn find_box_in<R: Read + Seek>(
    reader: &mut R,
    start: u64,
    end: u64,
    kind: &[u8; 4],
) -> io::Result<Option<BoxPayload>> {
    let mut position = start;
    while position.saturating_add(8) <= end {
        let Some((box_kind, payload)) = read_box_at(reader, position, end)? else {
            return Ok(None);
        };
        if &box_kind == kind {
            return Ok(Some(payload));
        }
        position = payload.end;
    }
    Ok(None)
}

/// Reads a box header at `position`, returning `(kind, payload)` with the
/// payload bounded by `parent_end`. Handles the 64-bit size variant.
pub(crate) fn read_box_at<R: Read + Seek>(
    reader: &mut R,
    position: u64,
    parent_end: u64,
) -> io::Result<Option<([u8; 4], BoxPayload)>> {
    if position.saturating_add(8) > parent_end {
        return Ok(None);
    }
    reader.seek(SeekFrom::Start(position))?;
    let mut header = [0_u8; 8];
    reader.read_exact(&mut header)?;
    let size = u32::from_be_bytes(header[0..4].try_into().expect("four-byte slice"));
    let (header_len, box_end) = match size {
        0 => (8, parent_end),
        1 => {
            if position.saturating_add(16) > parent_end {
                return Ok(None);
            }
            let mut extended = [0_u8; 8];
            reader.read_exact(&mut extended)?;
            let size = u64::from_be_bytes(extended);
            if size < 16 {
                return Ok(None);
            }
            let Some(box_end) = position.checked_add(size) else {
                return Ok(None);
            };
            (16, box_end)
        }
        size if size < 8 => return Ok(None),
        size => {
            let Some(box_end) = position.checked_add(size as u64) else {
                return Ok(None);
            };
            (8, box_end)
        }
    };
    if box_end > parent_end || box_end <= position {
        return Ok(None);
    }
    let Some(payload_start) = position.checked_add(header_len) else {
        return Ok(None);
    };
    Ok(Some((
        header[4..8].try_into().expect("four-byte slice"),
        BoxPayload {
            start: payload_start,
            end: box_end,
        },
    )))
}

/// Reads a `u32` at `position` (big-endian).
pub(crate) fn read_u32_at<R: Read + Seek>(reader: &mut R, position: u64) -> io::Result<u32> {
    reader.seek(SeekFrom::Start(position))?;
    let mut bytes = [0u8; 4];
    reader.read_exact(&mut bytes)?;
    Ok(u32::from_be_bytes(bytes))
}

/// Reads a `u64` at `position` (big-endian).
pub(crate) fn read_u64_at<R: Read + Seek>(reader: &mut R, position: u64) -> io::Result<u64> {
    reader.seek(SeekFrom::Start(position))?;
    let mut bytes = [0u8; 8];
    reader.read_exact(&mut bytes)?;
    Ok(u64::from_be_bytes(bytes))
}

/// Reads the handler type from a trak's `mdia`/`hdlr` box, if present.
pub(crate) fn track_handler<R: Read + Seek>(reader: &mut R, mdia: BoxPayload) -> io::Result<Option<[u8; 4]>> {
    let Some(hdlr) = find_box_in(reader, mdia.start, mdia.end, b"hdlr")? else {
        return Ok(None);
    };
    if hdlr.end.saturating_sub(hdlr.start) < 12 {
        return Ok(None);
    }
    reader.seek(SeekFrom::Start(hdlr.start + 8))?;
    let mut handler = [0u8; 4];
    reader.read_exact(&mut handler)?;
    Ok(Some(handler))
}

/// Reads the media timescale from a trak's `mdia`/`mdhd` box, if present.
pub(crate) fn track_timescale<R: Read + Seek>(reader: &mut R, mdia: BoxPayload) -> io::Result<Option<u64>> {
    let Some(mdhd) = find_box_in(reader, mdia.start, mdia.end, b"mdhd")? else {
        return Ok(None);
    };
    let version = version_byte(reader, mdhd)?;
    let ts_at = if version == 1 { 20 } else { 12 };
    let Some(ts_at) = mdhd.start.checked_add(ts_at) else {
        return Ok(None);
    };
    if ts_at.saturating_add(4) > mdhd.end {
        return Ok(None);
    }
    read_u32_at(reader, ts_at).map(|t| Some(t as u64))
}

/// Reads the version byte from the start of a box payload.
fn version_byte<R: Read + Seek>(reader: &mut R, payload: BoxPayload) -> io::Result<u8> {
    reader.seek(SeekFrom::Start(payload.start))?;
    let mut byte = [0u8; 1];
    reader.read_exact(&mut byte)?;
    Ok(byte[0])
}

#[derive(Clone, Copy)]
pub(crate) struct BoxPayload {
    pub(crate) start: u64,
    pub(crate) end: u64,
}
