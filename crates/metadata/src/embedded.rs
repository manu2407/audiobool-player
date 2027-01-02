//! Embedded chapter parsing for audiobook containers.
//!
//! Audiobook files carry chapter boundaries in three common places:
//! - MP3: ID3v2.4 `CTOC` (table of contents) and `CHAP` frames.
//! - M4B/M4A/MP4: the Nero `chpl` box inside `moov`.
//! - M4B/M4A/MP4: a QuickTime chapter track (`tref`/`chap` reference plus a
//!   companion text track whose samples are the chapter titles).
//!
//! All three are parsed conservatively: any malformed structure yields an
//! empty list instead of partial or garbage chapters.

use std::fs::File;
use std::io::{self, Read, Seek, SeekFrom};

#[cfg(test)]
use std::io::Cursor;
use std::path::Path;

use crate::chapters::ParsedChapter;
use crate::id3_txxx::synchsafe_u32;
use crate::mp4_chpl::parse_chpl;
use crate::mp4_track::mp4_chapter_track_from;

pub use crate::id3_txxx::id3_chapters;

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
        // Cap the pre-allocation hint: a claimed huge tag in a large file
        // must not force a huge upfront allocation before any bytes are
        // read. The vector grows as the tag is actually read.
        let mut tag = Vec::with_capacity(tag_capacity_hint(readable_len));
        tag.extend_from_slice(header);
        reader.take(readable_len).read_to_end(&mut tag)?;
        return Ok(Some(id3_chapters(&tag)));
    }

    if is_mp4(header) {
        // Nero chpl box (FFmpeg-style) first; falls back to a QuickTime
        // chapter track when the container has no chpl.
        let chapters = mp4_chapters_from(reader, file_len)?;
        if !chapters.is_empty() {
            return Ok(Some(chapters));
        }
        return Ok(Some(mp4_chapter_track_from(reader, file_len)?));
    }

    Ok(None)
}

fn is_mp4(bytes: &[u8]) -> bool {
    bytes.get(4..8) == Some(b"ftyp") || bytes.get(4..8) == Some(b"moov")
}

/// Splits at the first NUL; returns `(before, bytes_after_terminator)`.
///
/// Kept in `embedded` (and `pub(crate)`) because `id3_txxx` already defines
/// its own encoding-aware `split_terminated` for `TXXX` text, so the two must
/// not share a name. Called by `id3_txxx` via `crate::embedded::split_terminated`.
pub(crate) fn split_terminated(bytes: &[u8]) -> Option<(&[u8], &[u8])> {
    let pos = bytes.iter().position(|&b| b == 0)?;
    Some((&bytes[..pos], &bytes[pos + 1..]))
}

/// Decodes UTF-16 (little-endian, optional BOM) text into a `String`.
///
/// Kept in `embedded` (and `pub(crate)`) because it is also used by the MP4
/// chapter-track sample reader below. Called by `id3_txxx` via
/// `crate::embedded::decode_utf16`.
pub(crate) fn decode_utf16(bytes: &[u8]) -> Option<String> {
    let units = bytes
        .as_chunks::<2>()
        .0
        .iter()
        .map(|pair| u16::from_le_bytes(*pair));
    String::from_utf16(&units.collect::<Vec<_>>()).ok()
}

/// Upper bound for upfront allocations driven by untrusted length fields.
const MAX_PREALLOC_BYTES: usize = 1024 * 1024;

/// Capacity hint for the whole-ID3-tag buffer: the claimed length capped
/// at 1 MiB so a hostile header cannot force a giant allocation.
fn tag_capacity_hint(readable_len: u64) -> usize {
    readable_len
        .saturating_add(10)
        .min(MAX_PREALLOC_BYTES as u64) as usize
}

/// Parses the Nero `chpl` chapter box from an MP4 file's top-level boxes.
///
/// The box lives inside `moov`. Times are stored in 100 ns units, which this
/// function converts to milliseconds.
#[cfg(test)]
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

pub fn mp4_chapters_from<R: Read + Seek>(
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

/// Reads a trak's `tkhd` track id, if the track has one.
pub(crate) fn read_u32_at<R: Read + Seek>(reader: &mut R, position: u64) -> io::Result<u32> {
    reader.seek(SeekFrom::Start(position))?;
    let mut bytes = [0u8; 4];
    reader.read_exact(&mut bytes)?;
    Ok(u32::from_be_bytes(bytes))
}

pub(crate) fn read_u64_at<R: Read + Seek>(reader: &mut R, position: u64) -> io::Result<u64> {
    reader.seek(SeekFrom::Start(position))?;
    let mut bytes = [0u8; 8];
    reader.read_exact(&mut bytes)?;
    Ok(u64::from_be_bytes(bytes))
}

/// Reads the version byte from the start of a box payload.
pub(crate) fn version_byte<R: Read + Seek>(reader: &mut R, payload: BoxPayload) -> io::Result<u8> {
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

fn find_box_recursive_in<R: Read + Seek>(
    reader: &mut R,
    root: BoxPayload,
    kind: &[u8; 4],
) -> io::Result<Option<BoxPayload>> {
    let mut pending = vec![(root.start, root.end, 0)];
    while let Some((position, parent_end, depth)) = pending.pop() {
        let Some((box_kind, payload)) = read_box_at(reader, position, parent_end)? else {
            continue;
        };
        if &box_kind == kind {
            return Ok(Some(payload));
        }
        // Push the sibling first so the child is visited next, preserving the
        // old parser's depth-first discovery order without recursive calls.
        if payload.end < parent_end {
            pending.push((payload.end, parent_end, depth));
        }
        if depth < MAX_BOX_DEPTH && payload.start < payload.end {
            pending.push((payload.start, payload.end, depth + 1));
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
pub(crate) fn fill_ends_from_next_start(chapters: Vec<ParsedChapter>) -> Vec<ParsedChapter> {
    let mut chapters = chapters;
    for i in 0..chapters.len() {
        // The last chapter has no next start; leave end_ms at 0 so the
        // caller (resolve_chapters) can fill it from the total duration.
        let end_ms = chapters.get(i + 1).map(|next| next.start_ms).unwrap_or(0);
        chapters[i].end_ms = end_ms;
    }
    chapters
}

/// Maximum container nesting depth descended by both MP4 box searches. Real
/// chapter layouts nest at most a handful of levels
/// (`moov/udta/chpl` is 3; `moov/trak/mdia/minf/stbl` is 5), so 32 leaves
/// generous headroom while bounding traversal of crafted deeply nested boxes.
const MAX_BOX_DEPTH: usize = 32;

/// Parses one box header at `position` in a byte slice, returning
/// `(kind, payload_start, payload_end)` with checked arithmetic. Returns
/// `None` for truncated headers, malformed sizes (< header length), and
/// boxes whose claimed end runs past the end of the slice -- overflow
/// yields `None`, never a wrapped position.
#[cfg(test)]
fn slice_box_header(bytes: &[u8], position: usize) -> Option<([u8; 4], usize, usize)> {
    let header_end = position.checked_add(8)?;
    let header = bytes.get(position..header_end)?;
    let mut kind = [0u8; 4];
    kind.copy_from_slice(header.get(4..8)?);
    let size32 = u32::from_be_bytes(header.get(0..4)?.try_into().ok()?);
    match size32 {
        1 => {
            // 64-bit size follows the header; the box header is 16 bytes.
            let extended_end = position.checked_add(16)?;
            let extended = bytes.get(position.checked_add(8)?..extended_end)?;
            let size64 = u64::from_be_bytes(extended.try_into().ok()?);
            if size64 < 16 {
                return None;
            }
            let payload_start = extended_end;
            let total = usize::try_from(size64).ok()?;
            let payload_end = position.checked_add(total)?;
            if payload_end > bytes.len() {
                return None;
            }
            Some((kind, payload_start, payload_end))
        }
        0 => {
            // Size 0 means the box extends to the end of the input.
            let payload_start = position.checked_add(8)?;
            Some((kind, payload_start, bytes.len()))
        }
        size => {
            if size < 8 {
                return None;
            }
            let payload_start = position.checked_add(8)?;
            let payload_end = position.checked_add(size as usize)?;
            if payload_end > bytes.len() {
                return None;
            }
            Some((kind, payload_start, payload_end))
        }
    }
}

/// Finds the payload of the first box with `kind` at the current level.
///
/// Handles the 64-bit size variant (`size == 1`).
#[cfg(test)]
fn find_box<'a>(bytes: &'a [u8], kind: &[u8; 4]) -> Option<&'a [u8]> {
    let mut position = 0;
    while position < bytes.len() {
        let (box_kind, payload_start, payload_end) = slice_box_header(bytes, position)?;
        if &box_kind == kind {
            return bytes.get(payload_start..payload_end);
        }
        if payload_end <= position {
            return None;
        }
        position = payload_end;
    }
    None
}

/// Finds the payload of the first box with `kind`, descending into any
/// container boxes along the way (FFmpeg writes chapters as
/// `moov/udta/chpl`).
#[cfg(test)]
fn find_box_recursive<'a>(bytes: &'a [u8], kind: &[u8; 4]) -> Option<&'a [u8]> {
    find_box_recursive_depth(bytes, kind, 0)
}

#[cfg(test)]
fn find_box_recursive_depth<'a>(bytes: &'a [u8], kind: &[u8; 4], depth: usize) -> Option<&'a [u8]> {
    let mut position = 0;
    while position < bytes.len() {
        let (box_kind, payload_start, payload_end) = slice_box_header(bytes, position)?;
        if &box_kind == kind {
            return bytes.get(payload_start..payload_end);
        }
        if depth < MAX_BOX_DEPTH && payload_end > payload_start {
            if let Some(child) = bytes.get(payload_start..payload_end) {
                if let Some(found) = find_box_recursive_depth(child, kind, depth + 1) {
                    return Some(found);
                }
            }
        }
        if payload_end <= position {
            return None;
        }
        position = payload_end;
    }
    None
}

#[cfg(test)]
mod tests {
    use super::*;

    use crate::mp4_track::{chapter_start_ms, sample_sizes};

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
    fn streaming_mp4_parser_bounds_nesting_depth() {
        let mut nested = chpl_box(&[(0, "Too Deep")]);
        for _ in 0..=MAX_BOX_DEPTH {
            nested = box_with(b"nest", &nested);
        }
        let moov = moov_with(&[&nested]);
        let bytes = mp4_file_with_moov(&moov);
        let expected = mp4_chapters(&bytes);
        let mut reader = CountingReader::new(bytes);
        let file_len = reader.len();

        let actual = embedded_chapters_from(&mut reader, file_len)
            .unwrap()
            .unwrap();

        assert!(expected.is_empty());
        assert_eq!(actual, expected);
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

    fn concat_boxes(boxes: &[&[u8]]) -> Vec<u8> {
        boxes.iter().flat_map(|b| b.iter().copied()).collect()
    }

    fn tkhd_box(track_id: u32) -> Vec<u8> {
        let mut payload = vec![0u8; 12];
        payload.extend_from_slice(&track_id.to_be_bytes());
        box_with(b"tkhd", &payload)
    }

    fn tref_chap_box(ids: &[u32]) -> Vec<u8> {
        let ids: Vec<u8> = ids.iter().flat_map(|id| id.to_be_bytes()).collect();
        box_with(b"tref", &box_with(b"chap", &ids))
    }

    fn mdhd_box(timescale: u32) -> Vec<u8> {
        let mut payload = vec![0u8; 12];
        payload.extend_from_slice(&timescale.to_be_bytes());
        box_with(b"mdhd", &payload)
    }

    fn hdlr_box(handler: &[u8; 4]) -> Vec<u8> {
        let mut payload = vec![0u8; 8];
        payload.extend_from_slice(handler);
        box_with(b"hdlr", &payload)
    }

    fn stts_box(entries: &[(u32, u32)]) -> Vec<u8> {
        let mut payload = vec![0u8; 4];
        payload.extend_from_slice(&(entries.len() as u32).to_be_bytes());
        for (count, delta) in entries {
            payload.extend_from_slice(&count.to_be_bytes());
            payload.extend_from_slice(&delta.to_be_bytes());
        }
        box_with(b"stts", &payload)
    }

    fn stsc_box(runs: &[(u32, u32)]) -> Vec<u8> {
        let mut payload = vec![0u8; 4];
        payload.extend_from_slice(&(runs.len() as u32).to_be_bytes());
        for (first_chunk, per_chunk) in runs {
            payload.extend_from_slice(&first_chunk.to_be_bytes());
            payload.extend_from_slice(&per_chunk.to_be_bytes());
            payload.extend_from_slice(&1u32.to_be_bytes());
        }
        box_with(b"stsc", &payload)
    }

    fn stsz_box(sizes: &[u32]) -> Vec<u8> {
        let mut payload = vec![0u8; 8];
        payload.extend_from_slice(&(sizes.len() as u32).to_be_bytes());
        for size in sizes {
            payload.extend_from_slice(&size.to_be_bytes());
        }
        box_with(b"stsz", &payload)
    }

    fn stco_box(offsets: &[u32]) -> Vec<u8> {
        let mut payload = vec![0u8; 4];
        payload.extend_from_slice(&(offsets.len() as u32).to_be_bytes());
        for offset in offsets {
            payload.extend_from_slice(&offset.to_be_bytes());
        }
        box_with(b"stco", &payload)
    }

    fn elst_box(media_times: &[u32]) -> Vec<u8> {
        let mut payload = vec![0u8; 4];
        payload.extend_from_slice(&(media_times.len() as u32).to_be_bytes());
        for media_time in media_times {
            payload.extend_from_slice(&1000u32.to_be_bytes());
            payload.extend_from_slice(&media_time.to_be_bytes());
            payload.extend_from_slice(&0x0001_0000u32.to_be_bytes());
        }
        box_with(b"elst", &payload)
    }

    fn text_sample(title: &str) -> Vec<u8> {
        let mut sample = Vec::new();
        sample.extend_from_slice(&(title.len() as u16).to_be_bytes());
        sample.extend_from_slice(title.as_bytes());
        sample
    }

    /// Builds a minimal MP4 with a QuickTime chapter track: an audio trak
    /// (id 1) carrying `tref`/`chap` -> a text trak (id 2) whose samples are
    /// the chapter titles. The mdat box holds the text samples.
    fn chapter_track_file(media_times: &[u32]) -> Vec<u8> {
        let titles = [
            "Opening Credits",
            "Chapter 1: Threshold",
            "Chapter 2: Obscure",
        ];
        let samples: Vec<Vec<u8>> = titles.iter().map(|t| text_sample(t)).collect();
        let sizes: Vec<u32> = samples.iter().map(|s| s.len() as u32).collect();

        let audio_trak = concat_boxes(&[&tkhd_box(1), &tref_chap_box(&[2])]);
        // stco offsets depend on moov's size; measure it with dummy offsets
        // first, then patch the real ones.
        let dummy_stco = stco_box(&[0, 0, 0]);
        let text_trak_with = |stco: Vec<u8>| {
            concat_boxes(&[
                &tkhd_box(2),
                &box_with(b"edts", &elst_box(media_times)),
                &box_with(
                    b"mdia",
                    &concat_boxes(&[
                        &mdhd_box(1000),
                        &hdlr_box(b"text"),
                        &box_with(
                            b"minf",
                            &box_with(
                                b"stbl",
                                &concat_boxes(&[
                                    &stts_box(&[(1, 1000), (1, 1000), (1, 1000)]),
                                    &stsc_box(&[(1, 1)]),
                                    &stsz_box(&sizes),
                                    &stco,
                                ]),
                            ),
                        ),
                    ]),
                ),
            ])
        };
        let dummy_moov = moov_with(&[
            &box_with(b"trak", &audio_trak),
            &box_with(b"trak", &text_trak_with(dummy_stco)),
        ]);

        // The stco offsets point into mdat's payload, which follows moov.
        let mdat_payload_start = (12 + dummy_moov.len() + 8) as u32;
        let stco = stco_box(&[
            mdat_payload_start,
            mdat_payload_start + sizes[0],
            mdat_payload_start + sizes[0] + sizes[1],
        ]);
        let moov = moov_with(&[
            &box_with(b"trak", &audio_trak),
            &box_with(b"trak", &text_trak_with(stco)),
        ]);

        let mut file = Vec::new();
        file.extend_from_slice(&12u32.to_be_bytes());
        file.extend_from_slice(b"ftyp");
        file.extend_from_slice(b"isom");
        file.extend_from_slice(&moov);
        file.extend_from_slice(&box_with(b"mdat", &samples.concat()));
        file
    }

    #[test]
    fn parses_quicktime_chapter_track() {
        let bytes = chapter_track_file(&[0]);
        let mut reader = CountingReader::new(bytes);
        let file_len = reader.len();

        let chapters = embedded_chapters_from(&mut reader, file_len)
            .unwrap()
            .unwrap();
        let titles: Vec<&str> = chapters.iter().map(|c| c.title.as_str()).collect();
        assert_eq!(
            titles,
            [
                "Opening Credits",
                "Chapter 1: Threshold",
                "Chapter 2: Obscure"
            ]
        );
        assert_eq!(chapters[0].start_ms, 0);
        assert_eq!(chapters[1].start_ms, 1000);
        assert_eq!(chapters[2].start_ms, 2000);
        assert_eq!(chapters[0].end_ms, 1000);
        assert_eq!(chapters[1].end_ms, 2000);
        assert_eq!(chapters[2].end_ms, 0);
    }

    #[test]
    fn chapter_track_honors_the_edit_list_offset() {
        let bytes = chapter_track_file(&[5000]);
        let mut reader = CountingReader::new(bytes);
        let file_len = reader.len();

        let chapters = embedded_chapters_from(&mut reader, file_len)
            .unwrap()
            .unwrap();
        assert_eq!(chapters[0].start_ms, 5000);
        assert_eq!(chapters[1].start_ms, 6000);
        assert_eq!(chapters[2].start_ms, 7000);
    }

    #[test]
    fn chpl_box_takes_precedence_over_chapter_track() {
        // A file with BOTH layouts keeps the established chpl behavior.
        let chpl = chpl_box(&[(0, "Intro")]);
        let udta = {
            let mut bytes = Vec::new();
            bytes.extend_from_slice(&((8 + chpl.len()) as u32).to_be_bytes());
            bytes.extend_from_slice(b"udta");
            bytes.extend_from_slice(&chpl);
            bytes
        };
        let bytes = chapter_track_file(&[0]);
        // Inject the udta/chpl box inside moov, before its first trak
        // (moov payload starts at byte 20: after ftyp's 12-byte box and
        // moov's 8-byte header).
        let mut with_chpl = Vec::new();
        with_chpl.extend_from_slice(&bytes[..20]);
        with_chpl.extend_from_slice(&udta);
        with_chpl.extend_from_slice(&bytes[20..]);
        let mut reader = CountingReader::new(with_chpl);
        let file_len = reader.len();

        let chapters = embedded_chapters_from(&mut reader, file_len)
            .unwrap()
            .unwrap();
        assert_eq!(chapters.len(), 1);
        assert_eq!(chapters[0].title, "Intro");
    }

    #[test]
    fn chapter_track_without_references_has_no_chapters() {
        let mut bytes = chapter_track_file(&[0]);
        // Remove the tref/chap reference so no chapter track is reachable.
        let tref_len = 8 + 8 + 4; // tref header + chap header + one track id
        let tref_at = bytes
            .windows(4)
            .position(|w| w == b"tref")
            .expect("tref box")
            - 4;
        bytes.drain(tref_at..tref_at + tref_len);
        let mut reader = CountingReader::new(bytes);
        let file_len = reader.len();

        let chapters = embedded_chapters_from(&mut reader, file_len)
            .unwrap()
            .unwrap();
        assert!(chapters.is_empty());
    }

    #[test]
    fn tag_capacity_hint_caps_preallocation_at_one_mib() {
        assert_eq!(tag_capacity_hint(0), 10);
        assert_eq!(tag_capacity_hint(100), 110);
        assert_eq!(tag_capacity_hint(u64::MAX), 1024 * 1024);
        assert_eq!(tag_capacity_hint(64 * 1024 * 1024), 1024 * 1024);
    }

    #[test]
    fn chapter_start_ms_uses_checked_arithmetic() {
        assert_eq!(chapter_start_ms(0, 0, 1000), Some(0));
        assert_eq!(chapter_start_ms(5000, 2000, 1000), Some(7000));
        assert_eq!(chapter_start_ms(0, 1500, 1000), Some(1500));
        // Zero timescale guard.
        assert_eq!(chapter_start_ms(0, 0, 0), None);
        // u64 addition / multiplication overflow.
        assert_eq!(chapter_start_ms(u64::MAX, 1, 1000), None);
        assert_eq!(chapter_start_ms(u64::MAX / 1000 + 1, 0, 1000), None);
        // Result fits u64 after the multiply but exceeds i64::MAX
        // (10^16 * 1000 / 1 = 10^19 > i64::MAX ~= 9.22 * 10^18).
        assert_eq!(chapter_start_ms(10_000_000_000_000_000, 0, 1), None);
    }

    fn oversized_extended_box(kind: &[u8; 4], claimed: u64) -> Vec<u8> {
        let mut boxed = Vec::new();
        boxed.extend_from_slice(&1_u32.to_be_bytes());
        boxed.extend_from_slice(kind);
        boxed.extend_from_slice(&claimed.to_be_bytes());
        boxed
    }

    #[test]
    fn find_box_rejects_oversized_64bit_sizes_without_wrapping() {
        // Matching kind with a claimed size past the end of the input.
        let matching = oversized_extended_box(b"moov", u64::MAX);
        assert_eq!(find_box(&matching, b"moov"), None);
        assert_eq!(find_box_recursive(&matching, b"moov"), None);

        // Oversized non-matching box in front of a valid box: the walk
        // must terminate with None instead of wrapping the position.
        let mut bytes = oversized_extended_box(b"free", u64::MAX);
        bytes.extend_from_slice(&box_with(b"moov", b"payload"));
        assert_eq!(find_box(&bytes, b"moov"), None);

        // Ordinary size that runs past the remaining input.
        let mut short = Vec::new();
        short.extend_from_slice(&1000_u32.to_be_bytes());
        short.extend_from_slice(b"moov");
        short.extend_from_slice(b"tiny");
        assert_eq!(find_box(&short, b"moov"), None);
    }

    #[test]
    fn find_box_supports_extended_and_to_end_sizes() {
        let extended = extended_box_with(b"moov", b"extended-payload");
        assert_eq!(find_box(&extended, b"moov"), Some(&b"extended-payload"[..]));

        // size == 0 extends to the end of the input.
        let mut to_end = Vec::new();
        to_end.extend_from_slice(&0_u32.to_be_bytes());
        to_end.extend_from_slice(b"moov");
        to_end.extend_from_slice(b"rest-of-file");
        assert_eq!(find_box(&to_end, b"moov"), Some(&b"rest-of-file"[..]));
        assert_eq!(
            find_box_recursive(&to_end, b"moov"),
            Some(&b"rest-of-file"[..])
        );
    }

    #[test]
    fn find_box_recursive_bounds_nesting_depth() {
        fn nest(depth: usize, innermost: &[u8]) -> Vec<u8> {
            let mut current = innermost.to_vec();
            for _ in 0..depth {
                current = box_with(b"nest", &current);
            }
            current
        }
        let target = box_with(b"chpl", b"chpl-payload");
        let shallow = nest(3, &target);
        assert_eq!(
            find_box_recursive(&shallow, b"chpl"),
            Some(&b"chpl-payload"[..])
        );
        let deep = nest(40, &target);
        assert_eq!(find_box_recursive(&deep, b"chpl"), None);
    }

    fn stsz_uniform_box(uniform: u32, count: u32) -> Vec<u8> {
        let mut payload = vec![0u8; 4];
        payload.extend_from_slice(&uniform.to_be_bytes());
        payload.extend_from_slice(&count.to_be_bytes());
        box_with(b"stsz", &payload)
    }

    #[test]
    fn uniform_sample_sizes_require_a_matching_stts_total() {
        // Valid: uniform table corroborated by an stts entry total of 3.
        let bytes = concat_boxes(&[&stsz_uniform_box(42, 3), &stts_box(&[(3, 1000)])]);
        let stbl = BoxPayload {
            start: 0,
            end: bytes.len() as u64,
        };
        let mut reader = Cursor::new(bytes.clone());
        assert_eq!(
            sample_sizes(&mut reader, stbl).unwrap(),
            (3, vec![42, 42, 42])
        );

        // Mismatch: stts totals 2 samples but stsz declares 5. No vector
        // is allocated for the uncorroborated count.
        let bytes = concat_boxes(&[&stsz_uniform_box(42, 5), &stts_box(&[(2, 1000)])]);
        let stbl = BoxPayload {
            start: 0,
            end: bytes.len() as u64,
        };
        let mut reader = Cursor::new(bytes);
        assert_eq!(sample_sizes(&mut reader, stbl).unwrap(), (0, Vec::new()));

        // No stts box at all: a chapter track cannot be built, and the
        // uniform count must not be trusted on its own.
        let bytes = stsz_uniform_box(42, 3);
        let stbl = BoxPayload {
            start: 0,
            end: bytes.len() as u64,
        };
        let mut reader = Cursor::new(bytes);
        assert_eq!(sample_sizes(&mut reader, stbl).unwrap(), (0, Vec::new()));
    }
}
