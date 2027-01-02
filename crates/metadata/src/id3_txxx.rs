//! Raw ID3v2 `TXXX` frame reader.
//!
//! lofty's generic `Tag` API only exposes `TXXX` frames whose description is
//! in its fixed key map; descriptions such as `Narrator` and `Series` are
//! retained inside a private companion tag. To read those audiobook-convention
//! frames we parse the `TXXX` frames directly. The parser is intentionally
//! conservative: it reads only as many bytes as the declared tag size, treats
//! any malformed structure as "no tags", and never allocates more than the
//! input size.

use crate::chapters::ParsedChapter;
use crate::custom::CustomTags;
use crate::embedded::decode_utf16;

const ID3_HEADER_LEN: usize = 10;
const FRAME_HEADER_LEN: usize = 10;

/// One parsed ID3v2 frame: its four-byte identifier and its payload.
#[derive(Debug, Clone, Copy)]
pub(crate) struct Id3Frame<'a> {
    pub id: &'a [u8; 4],
    pub payload: &'a [u8],
}

/// Walks an ID3v2.2/2.3/2.4 tag block and returns its frames.
///
/// Returns an empty list when the bytes are not ID3v2 or the structure is
/// malformed past a safe point. Reading is conservative: frames are never
/// followed beyond the declared tag size, so truncated input yields whatever
/// was intact instead of garbage.
pub(crate) fn id3_frames(bytes: &[u8]) -> Vec<Id3Frame<'_>> {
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
    // Version 2.4 stores frame sizes as synchsafe integers; earlier versions
    // use plain big-endian sizes.
    let synchsafe_sizes = major_version >= 4;
    let tag_size = synchsafe_u32(&header[6..10]);

    let tag_end = (ID3_HEADER_LEN + tag_size as usize).min(bytes.len());

    let mut frames = Vec::new();
    let mut position = ID3_HEADER_LEN;
    while position + FRAME_HEADER_LEN <= tag_end {
        let frame_id = &bytes[position..position + 4];
        // Padding and garbage both read as zero-size frames.
        if frame_id == b"\0\0\0\0" {
            break;
        }
        let size_field = &bytes[position + 4..position + 8];
        let frame_size = if synchsafe_sizes {
            synchsafe_u32(size_field)
        } else {
            u32::from_be_bytes([size_field[0], size_field[1], size_field[2], size_field[3]])
        } as usize;
        let payload_start = position + FRAME_HEADER_LEN;
        let frame_end = payload_start.saturating_add(frame_size);
        if frame_end > tag_end {
            break;
        }

        frames.push(Id3Frame {
            id: frame_id
                .try_into()
                .expect("frame_id has exactly four bytes"),
            payload: &bytes[payload_start..frame_end],
        });

        position = frame_end;
    }
    frames
}

/// Reads `TXXX`-provided narrator and series values from an ID3v2 block.
///
/// Returns [`CustomTags::default()`] when the bytes are not ID3v2, truncated,
/// or contain no matching frames. Never fails.
pub fn narrator_and_series(bytes: &[u8]) -> CustomTags {
    let mut out = CustomTags::default();
    for frame in id3_frames(bytes) {
        if frame.id == b"TXXX" {
            read_txxx_payload(frame.payload, &mut out);
        }
    }
    out
}

fn read_txxx_payload(payload: &[u8], out: &mut CustomTags) {
    let Some((&encoding, rest)) = payload.split_first() else {
        return;
    };
    let (description, value, _) = match split_terminated(rest, encoding) {
        Some(parts) => parts,
        None => return,
    };
    let Some(description) = decode_text(description, encoding) else {
        return;
    };
    let Some(value) = decode_text(value, encoding) else {
        return;
    };
    // ffmpeg pads the value with a NUL terminator inside the frame.
    let value = value.trim_end_matches('\0');
    out.record(&description, value);
}

/// Splits `bytes` at the first NUL terminator using the given text encoding.
/// Returns `(before, after, terminator_len)`, or `None` if no terminator
/// exists within the slice.
fn split_terminated(bytes: &[u8], encoding: u8) -> Option<(&[u8], &[u8], usize)> {
    if encoding == 1 || encoding == 2 {
        // UTF-16: terminator is two NUL bytes; text length must be even.
        let text = &bytes[..bytes.len() & !1];
        let mut pos = 0;
        while pos + 1 < text.len() {
            if text[pos] == 0 && text[pos + 1] == 0 {
                return Some((&text[..pos], &text[pos + 2..], 2));
            }
            pos += 2;
        }
        None
    } else {
        // ISO-8859-1 (0) and UTF-8 (3): single NUL terminator.
        let pos = bytes.iter().position(|&b| b == 0)?;
        Some((&bytes[..pos], &bytes[pos + 1..], 1))
    }
}

fn decode_text(bytes: &[u8], encoding: u8) -> Option<String> {
    match encoding {
        0 => Some(bytes.iter().map(|&b| b as char).collect()),
        1 => {
            // UTF-16 with optional little-endian BOM (ffmpeg writes one).
            let bytes = match bytes {
                [0xFF, 0xFE, rest @ ..] => rest,
                [0xFE, 0xFF, rest @ ..] => return decode_utf16_be(rest),
                other => other,
            };
            decode_utf16_le(bytes)
        }
        2 => decode_utf16_be(bytes),
        3 => Some(String::from_utf8_lossy(bytes).into_owned()),
        _ => None,
    }
}

fn decode_utf16_le(bytes: &[u8]) -> Option<String> {
    let units = bytes
        .as_chunks::<2>()
        .0
        .iter()
        .map(|pair| u16::from_le_bytes(*pair));
    String::from_utf16(&units.collect::<Vec<_>>()).ok()
}

fn decode_utf16_be(bytes: &[u8]) -> Option<String> {
    let units = bytes
        .as_chunks::<2>()
        .0
        .iter()
        .map(|pair| u16::from_be_bytes(*pair));
    String::from_utf16(&units.collect::<Vec<_>>()).ok()
}

pub(crate) fn synchsafe_u32(bytes: &[u8]) -> u32 {
    ((bytes[0] as u32) << 21)
        | ((bytes[1] as u32) << 14)
        | ((bytes[2] as u32) << 7)
        | (bytes[3] as u32)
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
    let (element_id, rest) = crate::embedded::split_terminated(payload)?;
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
    let (_, rest) = crate::embedded::split_terminated(payload)?;
    if rest.len() < 2 {
        return None;
    }
    // Flags: 0x02 = top level, 0x01 = ordered.
    let top_level = rest[0] & 0x02 != 0;
    let child_count = rest[1] as usize;
    let mut children = Vec::with_capacity(child_count);
    let mut position = 2;
    for _ in 0..child_count {
        let (id, _) = crate::embedded::split_terminated(&rest[position..])?;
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

/// Drops a trailing NUL (some muxers pad text values).
fn strip_text_terminator(bytes: &[u8]) -> &[u8] {
    match bytes.split_last() {
        Some((&0, rest)) => rest,
        _ => bytes,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn frame(id: &[u8; 4], payload: &[u8], v2_4: bool) -> Vec<u8> {
        let mut header = Vec::with_capacity(FRAME_HEADER_LEN + payload.len());
        header.extend_from_slice(id);
        if v2_4 {
            let size = payload.len() as u32;
            header.extend_from_slice(&[
                (size >> 21) as u8,
                (size >> 14) as u8,
                (size >> 7) as u8,
                size as u8,
            ]);
        } else {
            header.extend_from_slice(&(payload.len() as u32).to_be_bytes());
        }
        header.extend_from_slice(&[0, 0]);
        header.extend_from_slice(payload);
        header
    }

    fn txxx(description: &str, value: &str) -> Vec<u8> {
        let mut payload = vec![0u8];
        payload.extend_from_slice(description.as_bytes());
        payload.push(0);
        payload.extend_from_slice(value.as_bytes());
        frame(b"TXXX", &payload, true)
    }

    fn id3v2(v2_4: bool, frames: &[Vec<u8>]) -> Vec<u8> {
        let mut bytes = vec![b'I', b'D', b'3', if v2_4 { 4 } else { 3 }, 0, 0];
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
    fn reads_narrator_and_series_from_v2_4_txxx_frames() {
        let bytes = id3v2(
            true,
            &[
                txxx("Narrator", "Nancy Voice"),
                txxx("Series", "Test Series"),
            ],
        );
        let tags = narrator_and_series(&bytes);
        assert_eq!(tags.narrator.as_deref(), Some("Nancy Voice"));
        assert_eq!(tags.series.as_deref(), Some("Test Series"));
    }

    #[test]
    fn reads_v2_3_txxx_frames_with_plain_sizes() {
        let bytes = id3v2(false, &[txxx("NARRATOR", "Nancy")]);
        let tags = narrator_and_series(&bytes);
        assert_eq!(tags.narrator.as_deref(), Some("Nancy"));
    }

    #[test]
    fn handles_utf16_descriptions_and_values() {
        // 0x01 = UTF-16 with BOM; description "Narrator", value "Voix".
        let mut payload = vec![1u8];
        for unit in [
            0xFF, 0xFE, b'N', 0, b'a', 0, b'r', 0, b'r', 0, b'a', 0, b't', 0, b'o', 0, b'r', 0,
        ] {
            payload.push(unit);
        }
        payload.extend_from_slice(&[0, 0]); // terminator
        for unit in [b'V', 0, b'o', 0, b'i', 0, b'x', 0] {
            payload.push(unit);
        }
        let bytes = id3v2(true, &[frame(b"TXXX", &payload, true)]);
        let tags = narrator_and_series(&bytes);
        assert_eq!(tags.narrator.as_deref(), Some("Voix"));
    }

    #[test]
    fn ignores_unrelated_txxx_frames() {
        let bytes = id3v2(true, &[txxx("Comment", "hello")]);
        let tags = narrator_and_series(&bytes);
        assert_eq!(tags, CustomTags::default());
    }

    #[test]
    fn non_id3_input_yields_empty_tags() {
        assert_eq!(
            narrator_and_series(b"not id3 at all"),
            CustomTags::default()
        );
    }

    #[test]
    fn truncated_input_never_panics() {
        let bytes = id3v2(true, &[txxx("Narrator", "Nancy Voice")]);
        for cut in 0..bytes.len() {
            let _ = narrator_and_series(&bytes[..cut]);
        }
        assert_eq!(narrator_and_series(&bytes[..9]), CustomTags::default());
    }

    #[test]
    fn missing_terminator_in_description_is_tolerated() {
        // TXXX payload without any NUL terminator: description runs to the end.
        let payload = vec![0u8];
        let mut p = payload;
        p.extend_from_slice(b"NarratorNancy Voice");
        let bytes = id3v2(true, &[frame(b"TXXX", &p, true)]);
        let tags = narrator_and_series(&bytes);
        assert_eq!(tags, CustomTags::default());
    }

    /// Builds one ID3v2.4 frame: id + synchsafe size + flags + payload.
    ///
    /// Duplicated from `embedded`'s test helpers (same name there) because
    /// `id3_txxx` tests already define a 3-arg `frame(id, payload, v2_4)` and
    /// Rust does not allow overloading; the reader tests in `embedded` keep
    /// using their own copy.
    fn id3_frame(id: &[u8; 4], payload: &[u8]) -> Vec<u8> {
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
        payload.extend_from_slice(&id3_frame(b"TIT2", &tit2));
        id3_frame(b"CHAP", &payload)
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
        id3_frame(b"CTOC", &payload)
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
        let bytes = id3v2_with_frames(&[id3_frame(b"CHAP", &payload)]);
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
}
