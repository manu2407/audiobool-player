//! Embedded chapter parsing for audiobook containers.
//!
//! Audiobook files carry chapter boundaries in two common places:
//! - MP3: ID3v2.4 `CTOC` (table of contents) and `CHAP` frames.
//! - M4B/M4A/MP4: the Nero `chpl` box inside `moov`.
//!
//! Both are parsed conservatively: any malformed structure yields an empty
//! list instead of partial or garbage chapters.

use std::fs::File;
use std::io::{self, Cursor, Read, Seek, SeekFrom};
use std::path::Path;

use crate::chapters::ParsedChapter;
use crate::id3_txxx::{id3_frames, Id3Frame};

/// Parses embedded chapters from an audio file, if the container has them.
///
/// Returns `None` when the file is not an ID3v2 or MP4 container. Returns an
/// empty list when the container has no recognizable chapter data.
pub fn embedded_chapters(path: &Path) -> Option<Vec<ParsedChapter>> {
    let mut file = File::open(path).ok()?;
    let file_len = file.metadata().ok()?.len();
    embedded_chapters_from(&mut file, file_len).ok()?
}

fn embedded_chapters_from<R: Read + Seek>(
    reader: &mut R,
    file_len: u64,
) -> io::Result<Option<Vec<ParsedChapter>>> {
    let mut header = [0_u8; 10];
    let header_len = file_len.min(header.len() as u64) as usize;
    if header_len == 0 || reader.read_exact(&mut header[..header_len]).is_err() {
        return Ok(None);
    }
    let header = &header[..header_len];

    if header.starts_with(b"ID3") {
        if header.len() < 10 {
            return Ok(Some(Vec::new()));
        }
        let tag_len = synchsafe_u32(&header[6..10]) as u64;
        let readable_len = tag_len.min(file_len.saturating_sub(10));
        let mut tag = Vec::with_capacity(10 + readable_len as usize);
        tag.extend_from_slice(header);
        reader.take(readable_len).read_to_end(&mut tag)?;
        return Ok(Some(id3_chapters(&tag)));
    }

    if is_mp4(header) {
        return Ok(Some(mp4_chapters_from(reader, file_len)?));
    }

    Ok(None)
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
    parse_chpl(&mut Cursor::new(chpl), chpl.len() as u64)
}

fn mp4_chapters_from<R: Read + Seek>(
    reader: &mut R,
    file_len: u64,
) -> io::Result<Vec<ParsedChapter>> {
    let Some(moov) = find_box_in(reader, 0, file_len, b"moov")? else {
        return Ok(Vec::new());
    };

    let Some(chpl) = find_box_recursive_in(reader, moov, b"chpl")? else {
        return Ok(Vec::new());
    };
    reader.seek(SeekFrom::Start(chpl.start))?;
    Ok(parse_chpl(
        reader.take(chpl.end - chpl.start),
        chpl.end - chpl.start,
    ))
}

fn parse_chpl<R: Read>(mut reader: R, payload_len: u64) -> Vec<ParsedChapter> {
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
    fill_ends(chapters)
}

#[derive(Clone, Copy)]
struct BoxPayload {
    start: u64,
    end: u64,
}

fn find_box_in<R: Read + Seek>(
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

fn find_box_recursive_in<R: Read + Seek>(
    reader: &mut R,
    root: BoxPayload,
    kind: &[u8; 4],
) -> io::Result<Option<BoxPayload>> {
    let mut pending = vec![(root.start, root.end)];
    while let Some((position, parent_end)) = pending.pop() {
        let Some((box_kind, payload)) = read_box_at(reader, position, parent_end)? else {
            continue;
        };
        if &box_kind == kind {
            return Ok(Some(payload));
        }
        // Push the sibling first so the child is visited next, preserving the
        // old parser's depth-first discovery order without recursive calls.
        if payload.end < parent_end {
            pending.push((payload.end, parent_end));
        }
        if payload.start < payload.end {
            pending.push((payload.start, payload.end));
        }
    }
    Ok(None)
}

fn read_box_at<R: Read + Seek>(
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

    struct CountingReader {
        inner: Cursor<Vec<u8>>,
        bytes_read: usize,
        fail_reads_after: Option<usize>,
        fail_seeks: bool,
    }

    impl CountingReader {
        fn new(bytes: Vec<u8>) -> Self {
            Self {
                inner: Cursor::new(bytes),
                bytes_read: 0,
                fail_reads_after: None,
                fail_seeks: false,
            }
        }

        fn len(&self) -> u64 {
            self.inner.get_ref().len() as u64
        }

        fn failing_reads_after(mut self, bytes: usize) -> Self {
            self.fail_reads_after = Some(bytes);
            self
        }

        fn failing_seeks(mut self) -> Self {
            self.fail_seeks = true;
            self
        }
    }

    impl Read for CountingReader {
        fn read(&mut self, buffer: &mut [u8]) -> io::Result<usize> {
            if self.fail_reads_after == Some(self.bytes_read) {
                return Err(io::Error::other("injected read failure"));
            }
            let read = self.inner.read(buffer)?;
            self.bytes_read += read;
            Ok(read)
        }
    }

    impl Seek for CountingReader {
        fn seek(&mut self, position: SeekFrom) -> io::Result<u64> {
            if self.fail_seeks {
                return Err(io::Error::other("injected seek failure"));
            }
            self.inner.seek(position)
        }
    }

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

    fn box_with(kind: &[u8; 4], payload: &[u8]) -> Vec<u8> {
        let mut boxed = Vec::with_capacity(8 + payload.len());
        boxed.extend_from_slice(&((8 + payload.len()) as u32).to_be_bytes());
        boxed.extend_from_slice(kind);
        boxed.extend_from_slice(payload);
        boxed
    }

    fn extended_box_with(kind: &[u8; 4], payload: &[u8]) -> Vec<u8> {
        let mut boxed = Vec::with_capacity(16 + payload.len());
        boxed.extend_from_slice(&1_u32.to_be_bytes());
        boxed.extend_from_slice(kind);
        boxed.extend_from_slice(&((16 + payload.len()) as u64).to_be_bytes());
        boxed.extend_from_slice(payload);
        boxed
    }

    fn mp4_file_with_moov(moov: &[u8]) -> Vec<u8> {
        let mut file = Vec::with_capacity(12 + moov.len());
        file.extend_from_slice(&12_u32.to_be_bytes());
        file.extend_from_slice(b"ftyp");
        file.extend_from_slice(b"isom");
        file.extend_from_slice(moov);
        file
    }

    #[test]
    fn embedded_reader_stops_after_the_id3_tag() {
        let mut bytes = id3v2_with_frames(&[chap_frame("c0", 0, 1000, "Only")]);
        let tag_len = bytes.len();
        bytes.resize(4 * 1024 * 1024, 0);
        let mut reader = CountingReader::new(bytes);
        let file_len = reader.len();

        let chapters = embedded_chapters_from(&mut reader, file_len)
            .unwrap()
            .unwrap();

        assert_eq!(chapters.len(), 1);
        assert_eq!(reader.bytes_read, tag_len);
    }

    #[test]
    fn embedded_reader_seeks_past_mp4_media_payload() {
        let chpl = chpl_box(&[(0, "Intro")]);
        let udta = {
            let mut bytes = Vec::new();
            bytes.extend_from_slice(&((8 + chpl.len()) as u32).to_be_bytes());
            bytes.extend_from_slice(b"udta");
            bytes.extend_from_slice(&chpl);
            bytes
        };
        let moov = moov_with(&[&udta]);
        let media_len = 4 * 1024 * 1024;
        let mut bytes = Vec::with_capacity(media_len + moov.len() + 28);
        bytes.extend_from_slice(&12_u32.to_be_bytes());
        bytes.extend_from_slice(b"ftyp");
        bytes.extend_from_slice(b"isom");
        bytes.extend_from_slice(&((media_len + 8) as u32).to_be_bytes());
        bytes.extend_from_slice(b"mdat");
        bytes.resize(bytes.len() + media_len, 0);
        bytes.extend_from_slice(&moov);
        let mut reader = CountingReader::new(bytes);
        let file_len = reader.len();

        let chapters = embedded_chapters_from(&mut reader, file_len)
            .unwrap()
            .unwrap();

        assert_eq!(chapters.len(), 1);
        assert_eq!(chapters[0].title, "Intro");
        assert!(
            reader.bytes_read < 128,
            "read {} bytes instead of seeking over mdat",
            reader.bytes_read
        );
    }

    #[test]
    fn streaming_mp4_parser_preserves_recursive_discovery_order() {
        let empty_udta = box_with(b"udta", &[]);
        let chpl = chpl_box(&[(0, "Nested")]);
        let nested = box_with(b"nest", &chpl);
        let later_udta = box_with(b"udta", &nested);
        let moov = moov_with(&[&empty_udta, &later_udta]);
        let bytes = mp4_file_with_moov(&moov);
        let expected = mp4_chapters(&bytes);
        let mut reader = CountingReader::new(bytes);
        let file_len = reader.len();

        let actual = embedded_chapters_from(&mut reader, file_len)
            .unwrap()
            .unwrap();

        assert_eq!(actual, expected);
        assert_eq!(actual[0].title, "Nested");
    }

    #[test]
    fn streaming_mp4_parser_supports_extended_box_sizes() {
        let chpl = chpl_box(&[(0, "Extended")]);
        let moov = extended_box_with(b"moov", &chpl);
        let bytes = mp4_file_with_moov(&moov);
        let mut reader = CountingReader::new(bytes);
        let file_len = reader.len();

        let chapters = embedded_chapters_from(&mut reader, file_len)
            .unwrap()
            .unwrap();

        assert_eq!(chapters.len(), 1);
        assert_eq!(chapters[0].title, "Extended");
    }

    #[test]
    fn streaming_mp4_parser_rejects_invalid_box_bounds() {
        let mut oversized_moov = Vec::new();
        oversized_moov.extend_from_slice(&1000_u32.to_be_bytes());
        oversized_moov.extend_from_slice(b"moov");
        let bytes = mp4_file_with_moov(&oversized_moov);
        let mut reader = CountingReader::new(bytes);
        let file_len = reader.len();

        let chapters = embedded_chapters_from(&mut reader, file_len)
            .unwrap()
            .unwrap();

        assert!(chapters.is_empty());
    }

    #[test]
    fn streaming_mp4_parser_propagates_read_and_seek_failures() {
        let chpl = chpl_box(&[(0, "Failure")]);
        let moov = moov_with(&[&chpl]);
        let bytes = mp4_file_with_moov(&moov);
        let file_len = bytes.len() as u64;
        let mut read_failure = CountingReader::new(bytes.clone()).failing_reads_after(10);
        let mut seek_failure = CountingReader::new(bytes).failing_seeks();

        assert!(embedded_chapters_from(&mut read_failure, file_len).is_err());
        assert!(embedded_chapters_from(&mut seek_failure, file_len).is_err());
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
