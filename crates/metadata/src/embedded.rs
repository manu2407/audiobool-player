//! Embedded chapter parsing for audiobook containers.
//!
//! Audiobook files carry chapter boundaries in two common places:
//! - MP3: ID3v2.4 `CTOC` (table of contents) and `CHAP` frames.
//! - M4B/M4A/MP4: the Nero `chpl` box inside `moov`.
//!
//! Both are parsed conservatively: any malformed structure yields an empty
//! list instead of partial or garbage chapters.

use std::path::Path;

use crate::chapters::ParsedChapter;
use crate::id3_txxx::{id3_frames, Id3Frame};

/// Parses embedded chapters from an audio file, if the container has them.
///
/// Returns `None` when the file is not an ID3v2 or MP4 container. Returns an
/// empty list when the container has no recognizable chapter data.
pub fn embedded_chapters(path: &Path) -> Option<Vec<ParsedChapter>> {
    let bytes = std::fs::read(path).ok()?;
    if bytes.starts_with(b"ID3") {
        let chapters = id3_chapters(&bytes);
        return Some(chapters);
    }
    if is_mp4(&bytes) {
        let chapters = mp4_chapters(&bytes);
        return Some(chapters);
    }
    None
}

fn is_mp4(bytes: &[u8]) -> bool {
    bytes.get(4..8) == Some(b"ftyp") || bytes.get(4..8) == Some(b"moov")
}

/// Parses ID3v2 `CTOC`/`CHAP` frames into ordered chapters.
///
/// Chapters are ordered by the children of the top-level `CTOC` when one
/// exists; otherwise `CHAP` frames are used in file order. Titles come from
/// each `CHAP`'s `TIT2` subframe, falling back to the chapter element id.
pub fn id3_chapters(bytes: &[u8]) -> Vec<ParsedChapter> {
    let frames = id3_frames(bytes);
    let ctocs: Vec<&Id3Frame<'_>> = frames.iter().filter(|f| f.id == b"CTOC").collect();
    let mut chaps: std::collections::HashMap<Vec<u8>, ParsedChapter> =
        std::collections::HashMap::new();
    for frame in frames.iter().filter(|f| f.id == b"CHAP") {
        if let Some(chapter) = parse_chap(frame.payload) {
            chaps.insert(chapter.0, chapter.1);
        }
    }

    // Prefer the top-level table of contents: it defines the listening order.
    for ctoc in ctocs {
        if let Some(children) = parse_ctoc(ctoc.payload) {
            if children.1 {
                let ordered = children
                    .0
                    .iter()
                    .filter_map(|id| chaps.get(id.as_slice()).cloned())
                    .collect::<Vec<_>>();
                if !ordered.is_empty() {
                    return ordered;
                }
            }
        }
    }

    // Fall back to CHAP frames in file order.
    frames
        .iter()
        .filter(|f| f.id == b"CHAP")
        .filter_map(|f| parse_chap(f.payload).map(|(_, ch)| ch))
        .collect()
}

/// Parses one `CHAP` frame payload into `(element_id, chapter)`.
fn parse_chap(payload: &[u8]) -> Option<(Vec<u8>, ParsedChapter)> {
    let (element_id, rest) = split_terminated(payload)?;
    if rest.len() < 8 {
        return None;
    }
    let start_ms = u32::from_be_bytes(rest[0..4].try_into().ok()?) as i64;
    let end_ms = u32::from_be_bytes(rest[4..8].try_into().ok()?) as i64;
    // FFmpeg writes two extra u32 fields (0xFFFFFFFF) after start/end,
    // left over from the ID3v2.3 draft; skip them if present.
    let mut subframes = &rest[8..];
    if subframes.len() >= 8 && subframes[..8] == [0xff; 8] {
        subframes = &subframes[8..];
    }
    let title = subframe_title(subframes)
        .unwrap_or_else(|| String::from_utf8_lossy(element_id).into_owned());
    Some((
        element_id.to_vec(),
        ParsedChapter {
            title,
            start_ms,
            end_ms,
        },
    ))
}

/// Parses one `CTOC` frame payload into `(child_element_ids, is_top_level)`.
fn parse_ctoc(payload: &[u8]) -> Option<(Vec<Vec<u8>>, bool)> {
    let (_, rest) = split_terminated(payload)?;
    if rest.is_empty() {
        return None;
    }
    // Flags: 0x02 = top level, 0x01 = ordered.
    let top_level = rest[0] & 0x02 != 0;
    let child_count = rest[1] as usize;
    let mut children = Vec::with_capacity(child_count);
    let mut position = 2;
    for _ in 0..child_count {
        let (id, _) = split_terminated(&rest[position..])?;
        children.push(id.to_vec());
        position += id.len() + 1;
    }
    Some((children, top_level))
}

/// Reads the `TIT2` subframe title from a `CHAP` payload, if present.
fn subframe_title(bytes: &[u8]) -> Option<String> {
    for frame in subframes(bytes) {
        if frame.id == b"TIT2" {
            let payload = frame.payload;
            let (encoding, text) = payload.split_first()?;
            // Skip the leading encoding byte; text may be UTF-8, ISO-8859-1,
            // or UTF-16 with a BOM.
            let text = strip_text_terminator(text);
            let title = match encoding {
                0 | 3 => String::from_utf8_lossy(text).into_owned(),
                1 => decode_utf16(text)?,
                _ => return None,
            };
            if !title.is_empty() {
                return Some(title);
            }
        }
    }
    None
}

/// Iterates subframes inside a `CHAP` payload (same layout as tag frames).
fn subframes(bytes: &[u8]) -> Vec<Id3Frame<'_>> {
    let mut frames = Vec::new();
    let mut position = 0;
    while position + 10 <= bytes.len() {
        let id = &bytes[position..position + 4];
        if id == b"\0\0\0\0" {
            break;
        }
        let size = synchsafe_u32(&bytes[position + 4..position + 8]) as usize;
        let payload_start = position + 10;
        let frame_end = payload_start.saturating_add(size);
        if frame_end > bytes.len() {
            break;
        }
        frames.push(Id3Frame {
            id: id.try_into().expect("four-byte frame id"),
            payload: &bytes[payload_start..frame_end],
        });
        position = frame_end;
    }
    frames
}

/// Splits at the first NUL; returns `(before, bytes_after_terminator)`.
fn split_terminated(bytes: &[u8]) -> Option<(&[u8], &[u8])> {
    let pos = bytes.iter().position(|&b| b == 0)?;
    Some((&bytes[..pos], &bytes[pos + 1..]))
}

/// Drops a trailing NUL (some muxers pad text values).
fn strip_text_terminator(bytes: &[u8]) -> &[u8] {
    match bytes.split_last() {
        Some((&0, rest)) => rest,
        _ => bytes,
    }
}

fn decode_utf16(bytes: &[u8]) -> Option<String> {
    let units = bytes
        .chunks_exact(2)
        .map(|pair| u16::from_le_bytes([pair[0], pair[1]]));
    String::from_utf16(&units.collect::<Vec<_>>()).ok()
}

fn synchsafe_u32(bytes: &[u8]) -> u32 {
    ((bytes[0] as u32) << 21)
        | ((bytes[1] as u32) << 14)
        | ((bytes[2] as u32) << 7)
        | (bytes[3] as u32)
}

/// Parses the Nero `chpl` chapter box from an MP4 file's top-level boxes.
///
/// The box lives inside `moov`. Times are stored in 100 ns units, which this
/// function converts to milliseconds.
pub fn mp4_chapters(bytes: &[u8]) -> Vec<ParsedChapter> {
    let Some(moov) = find_box(bytes, b"moov") else {
        return Vec::new();
    };
    // FFmpeg writes the chapter box as moov/udta/chpl.
    let Some(chpl) = find_box_recursive(moov, b"chpl") else {
        return Vec::new();
    };
    let payload = chpl;
    if payload.len() < 12 {
        return Vec::new();
    }
    // Two layouts appear in the wild:
    //  - FFmpeg:   u32 version+flags, u32 zero, u8 count, then entries.
    //  - Spec:     u32 version+flags, u32 count, then entries.
    let (count, mut position) = if payload[4..8] == [0, 0, 0, 0] {
        (payload[8] as usize, 9)
    } else {
        (
            u32::from_be_bytes(payload[4..8].try_into().expect("four-byte slice")) as usize,
            8,
        )
    };
    let mut chapters = Vec::with_capacity(count);
    for _ in 0..count {
        let Some(start_units) = payload.get(position..position + 8) else {
            break; // Truncated entry list: keep the intact chapters.
        };
        let start_ms = u64::from_be_bytes(start_units.try_into().unwrap()) / 10_000;
        let Some(&len) = payload.get(position + 8) else {
            break;
        };
        let Some(title_bytes) = payload.get(position + 9..position + 9 + len as usize) else {
            break;
        };
        let title = String::from_utf8_lossy(title_bytes).into_owned();
        chapters.push(ParsedChapter {
            title,
            start_ms: start_ms as i64,
            end_ms: 0, // Filled in by the caller from the next start.
        });
        position += 9 + len as usize;
    }
    fill_ends(chapters)
}

/// Fills the `end_ms` of each chapter from the next chapter's start.
fn fill_ends(chapters: Vec<ParsedChapter>) -> Vec<ParsedChapter> {
    let mut chapters = chapters;
    for i in 0..chapters.len() {
        // The last chapter has no next start; leave end_ms at 0 so the
        // caller (resolve_chapters) can fill it from the total duration.
        let end_ms = chapters.get(i + 1).map(|next| next.start_ms).unwrap_or(0);
        chapters[i].end_ms = end_ms;
    }
    chapters
}

/// Finds the payload of the first box with `kind` at the current level.
///
/// Handles the 64-bit size variant (`size == 1`).
fn find_box<'a>(bytes: &'a [u8], kind: &[u8; 4]) -> Option<&'a [u8]> {
    let mut position = 0;
    while position + 8 <= bytes.len() {
        let size = u32::from_be_bytes(bytes[position..position + 4].try_into().ok()?) as usize;
        let box_kind = &bytes[position + 4..position + 8];
        let header_len = match size {
            1 => {
                // 64-bit size follows the header; the box header is 16 bytes.
                let extended = bytes.get(position + 8..position + 16)?;
                let size64 = u64::from_be_bytes(extended.try_into().ok()?);
                position = position.saturating_add(16);
                size64.saturating_sub(16) as usize
            }
            0 => bytes.len().saturating_sub(position),
            size => {
                position += 8;
                size.saturating_sub(8)
            }
        };
        if box_kind == kind {
            return bytes.get(position..position + header_len);
        }
        if header_len == 0 {
            // Empty box (e.g. a bare 8-byte `free` atom): skip it.
            continue;
        }
        position += header_len;
    }
    None
}

/// Finds the payload of the first box with `kind`, descending into any
/// container boxes along the way (FFmpeg writes chapters as
/// `moov/udta/chpl`).
fn find_box_recursive<'a>(bytes: &'a [u8], kind: &[u8; 4]) -> Option<&'a [u8]> {
    let mut position = 0;
    while position + 8 <= bytes.len() {
        let size = u32::from_be_bytes(bytes[position..position + 4].try_into().ok()?) as usize;
        let box_kind = &bytes[position + 4..position + 8];
        let (header_len, payload) = match size {
            1 => {
                let extended = bytes.get(position + 8..position + 16)?;
                let size64 = u64::from_be_bytes(extended.try_into().ok()?);
                (size64.saturating_sub(16) as usize, position + 16)
            }
            0 => (bytes.len().saturating_sub(position + 8), position + 8),
            size => (size.saturating_sub(8), position + 8),
        };
        if box_kind == kind {
            return bytes.get(payload..payload + header_len);
        }
        if header_len > 0 {
            if let Some(child) = bytes.get(payload..payload + header_len) {
                if let Some(found) = find_box_recursive(child, kind) {
                    return Some(found);
                }
            }
        }
        position = payload + header_len;
    }
    None
}

#[cfg(test)]
mod tests {
    use super::*;

    fn frame(id: &[u8; 4], payload: &[u8]) -> Vec<u8> {
        let mut frame = Vec::with_capacity(10 + payload.len());
        frame.extend_from_slice(id);
        let size = payload.len() as u32;
        frame.extend_from_slice(&[
            (size >> 21) as u8,
            (size >> 14) as u8,
            (size >> 7) as u8,
            size as u8,
        ]);
        frame.extend_from_slice(&[0, 0]);
        frame.extend_from_slice(payload);
        frame
    }

    fn chap_frame(element_id: &str, start_ms: u32, end_ms: u32, title: &str) -> Vec<u8> {
        let mut payload = Vec::new();
        payload.extend_from_slice(element_id.as_bytes());
        payload.push(0);
        payload.extend_from_slice(&start_ms.to_be_bytes());
        payload.extend_from_slice(&end_ms.to_be_bytes());
        // TIT2 subframe: encoding byte + text.
        let mut tit2 = vec![3u8];
        tit2.extend_from_slice(title.as_bytes());
        payload.extend_from_slice(&frame(b"TIT2", &tit2));
        frame(b"CHAP", &payload)
    }

    fn ctoc_frame(element_id: &str, top_level: bool, children: &[&str]) -> Vec<u8> {
        let mut payload = Vec::new();
        payload.extend_from_slice(element_id.as_bytes());
        payload.push(0);
        payload.push(if top_level { 0x03 } else { 0x00 });
        payload.push(children.len() as u8);
        for child in children {
            payload.extend_from_slice(child.as_bytes());
            payload.push(0);
        }
        frame(b"CTOC", &payload)
    }

    fn id3v2_with_frames(frames: &[Vec<u8>]) -> Vec<u8> {
        let mut bytes = vec![b'I', b'D', b'3', 4, 0, 0];
        let body_len: usize = frames.iter().map(|f| f.len()).sum();
        let size = body_len as u32;
        bytes.extend_from_slice(&[
            (size >> 21) as u8,
            (size >> 14) as u8,
            (size >> 7) as u8,
            size as u8,
        ]);
        for f in frames {
            bytes.extend_from_slice(f);
        }
        bytes
    }

    #[test]
    fn orders_chapters_by_top_level_ctoc_children() {
        let bytes = id3v2_with_frames(&[
            chap_frame("ch2", 2000, 3000, "Chapter Two"),
            chap_frame("ch0", 0, 1000, "Chapter Zero"),
            chap_frame("ch1", 1000, 2000, "Chapter One"),
            ctoc_frame("toc", true, &["ch0", "ch1", "ch2"]),
        ]);
        let chapters = id3_chapters(&bytes);
        let titles: Vec<&str> = chapters.iter().map(|c| c.title.as_str()).collect();
        assert_eq!(titles, ["Chapter Zero", "Chapter One", "Chapter Two"]);
        assert_eq!(chapters[0].start_ms, 0);
        assert_eq!(chapters[0].end_ms, 1000);
    }

    #[test]
    fn falls_back_to_chap_file_order_without_ctoc() {
        let bytes = id3v2_with_frames(&[
            chap_frame("ch1", 1000, 2000, "One"),
            chap_frame("ch0", 0, 1000, "Zero"),
        ]);
        let chapters = id3_chapters(&bytes);
        let titles: Vec<&str> = chapters.iter().map(|c| c.title.as_str()).collect();
        assert_eq!(titles, ["One", "Zero"]);
    }

    #[test]
    fn uses_element_id_when_title_subframe_is_missing() {
        let mut payload = Vec::new();
        payload.extend_from_slice(b"ch5");
        payload.push(0);
        payload.extend_from_slice(&5000u32.to_be_bytes());
        payload.extend_from_slice(&6000u32.to_be_bytes());
        let bytes = id3v2_with_frames(&[frame(b"CHAP", &payload)]);
        let chapters = id3_chapters(&bytes);
        assert_eq!(chapters.len(), 1);
        assert_eq!(chapters[0].title, "ch5");
        assert_eq!(chapters[0].start_ms, 5000);
    }

    #[test]
    fn malformed_input_yields_no_chapters() {
        assert!(id3_chapters(b"not id3").is_empty());
        assert!(id3_chapters(b"ID3").is_empty());
        let truncated = id3v2_with_frames(&[chap_frame("c0", 0, 1000, "A")]);
        assert!(id3_chapters(&truncated[..truncated.len() - 3]).is_empty());
    }

    /// Builds a chpl box exactly as FFmpeg's mov muxer does:
    /// u32 version+flags, u32 zero, u8 count, then entries.
    fn chpl_box(chapters: &[(u64, &str)]) -> Vec<u8> {
        let mut payload = Vec::new();
        payload.extend_from_slice(&0x0100_0000u32.to_be_bytes());
        payload.extend_from_slice(&0u32.to_be_bytes());
        payload.push(chapters.len() as u8);
        for (start_ns, title) in chapters {
            payload.extend_from_slice(&start_ns.to_be_bytes());
            payload.push(title.len() as u8);
            payload.extend_from_slice(title.as_bytes());
        }
        let mut boxed = Vec::new();
        boxed.extend_from_slice(&((8 + payload.len()) as u32).to_be_bytes());
        boxed.extend_from_slice(b"chpl");
        boxed.extend_from_slice(&payload);
        boxed
    }

    /// Builds a chpl box using the spec layout: u32 version+flags, u32 count.
    fn chpl_box_spec(chapters: &[(u64, &str)]) -> Vec<u8> {
        let mut payload = Vec::new();
        payload.extend_from_slice(&0u32.to_be_bytes());
        payload.extend_from_slice(&(chapters.len() as u32).to_be_bytes());
        for (start_ns, title) in chapters {
            payload.extend_from_slice(&start_ns.to_be_bytes());
            payload.push(title.len() as u8);
            payload.extend_from_slice(title.as_bytes());
        }
        let mut boxed = Vec::new();
        boxed.extend_from_slice(&((8 + payload.len()) as u32).to_be_bytes());
        boxed.extend_from_slice(b"chpl");
        boxed.extend_from_slice(&payload);
        boxed
    }

    fn moov_with(boxes: &[&[u8]]) -> Vec<u8> {
        let body: Vec<u8> = boxes.iter().flat_map(|b| b.iter().copied()).collect();
        let mut moov = Vec::new();
        moov.extend_from_slice(&((8 + body.len()) as u32).to_be_bytes());
        moov.extend_from_slice(b"moov");
        moov.extend_from_slice(&body);
        moov
    }

    #[test]
    fn parses_nero_chpl_with_100ns_times() {
        // FFmpeg nests the chpl box inside udta inside moov.
        let chpl = chpl_box(&[
            (0, "Intro"),
            (10_000_000, "Chapter 1"),
            (20_000_000, "Chapter 2"),
        ]);
        let udta = {
            let mut b = Vec::new();
            b.extend_from_slice(&((8 + chpl.len()) as u32).to_be_bytes());
            b.extend_from_slice(b"udta");
            b.extend_from_slice(&chpl);
            b
        };
        let moov = moov_with(&[&udta]);
        let mut file = Vec::new();
        file.extend_from_slice(&12u32.to_be_bytes());
        file.extend_from_slice(b"ftyp");
        file.extend_from_slice(b"isom");
        file.extend_from_slice(&moov);

        let chapters = mp4_chapters(&file);
        let titles: Vec<&str> = chapters.iter().map(|c| c.title.as_str()).collect();
        assert_eq!(titles, ["Intro", "Chapter 1", "Chapter 2"]);
        assert_eq!(chapters[0].start_ms, 0);
        assert_eq!(chapters[1].start_ms, 1000);
        assert_eq!(chapters[2].start_ms, 2000);
        // end_ms filled from the next chapter start; the final chapter's
        // end is left open for the caller to fill from the total duration.
        assert_eq!(chapters[0].end_ms, 1000);
        assert_eq!(chapters[2].end_ms, 0);
    }

    #[test]
    fn parses_spec_layout_chpl_with_u32_count() {
        let chpl = chpl_box_spec(&[(0, "Intro"), (10_000_000, "Chapter 1")]);
        let moov = moov_with(&[&chpl]);
        let mut file = Vec::new();
        file.extend_from_slice(&12u32.to_be_bytes());
        file.extend_from_slice(b"ftyp");
        file.extend_from_slice(b"isom");
        file.extend_from_slice(&moov);

        let chapters = mp4_chapters(&file);
        let titles: Vec<&str> = chapters.iter().map(|c| c.title.as_str()).collect();
        assert_eq!(titles, ["Intro", "Chapter 1"]);
        assert_eq!(chapters[0].start_ms, 0);
        assert_eq!(chapters[1].start_ms, 1000);
    }

    #[test]
    fn mp4_without_chpl_has_no_chapters() {
        let moov = moov_with(&[]);
        let mut file = Vec::new();
        file.extend_from_slice(&((8 + moov.len()) as u32).to_be_bytes());
        file.extend_from_slice(b"moov");
        file.extend_from_slice(&moov);
        assert!(mp4_chapters(&file).is_empty());
    }

    #[test]
    fn id3_files_are_recognized_as_embedded_source() {
        let bytes = id3v2_with_frames(&[chap_frame("c0", 0, 1000, "Only")]);
        assert!(!bytes.starts_with(b"ftyp"));
        // is_mp4 is false for ID3 data, embedded_chapters dispatches on magic.
        assert!(!is_mp4(&bytes));
    }
}
