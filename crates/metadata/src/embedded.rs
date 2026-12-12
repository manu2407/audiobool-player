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
    if rest.len() < 2 {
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

/// Upper bound for upfront allocations driven by untrusted length fields.
const MAX_PREALLOC_BYTES: usize = 1024 * 1024;
/// Upper bound for upfront sample-vector capacities driven by a declared
/// sample count before that count is corroborated by the boxes that carry
/// the samples. Vectors grow to their real size as entries are read.
const MAX_PREALLOC_SAMPLES: usize = 1024 * 1024;

/// Capacity hint for the whole-ID3-tag buffer: the claimed length capped
/// at 1 MiB so a hostile header cannot force a giant allocation.
fn tag_capacity_hint(readable_len: u64) -> usize {
    readable_len
        .saturating_add(10)
        .min(MAX_PREALLOC_BYTES as u64) as usize
}

/// Chapter start in milliseconds for a QuickTime text-track sample, or
/// `None` when the timescale is zero or the arithmetic overflows (checked
/// u64 multiply, then checked conversion to i64). Overflowing chapters are
/// skipped by the caller rather than wrapping to a bogus timestamp.
fn chapter_start_ms(edit_offset: u64, sample_start: u64, timescale: u64) -> Option<i64> {
    if timescale == 0 {
        return None;
    }
    let ms = edit_offset.checked_add(sample_start)?.checked_mul(1000)? / timescale;
    i64::try_from(ms).ok()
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

/// Parses a QuickTime/iTunes chapter track (`tref`/`chap` + companion text
/// track) from an MP4 file's `moov` box.
///
/// Chapter boundaries live in a dedicated text track: each sample is a
/// length-prefixed title, and its timestamp (in the track's timescale) is the
/// chapter start time. The media track's `tref`/`chap` box lists the text
/// track ids. Returns an empty list when the container has no chapter track.
fn mp4_chapter_track_from<R: Read + Seek>(
    reader: &mut R,
    file_len: u64,
) -> io::Result<Vec<ParsedChapter>> {
    let Some(moov) = find_box_in(reader, 0, file_len, b"moov")? else {
        return Ok(Vec::new());
    };

    // Map every trak id to its box and collect the `tref`/`chap` references.
    let mut tracks: std::collections::HashMap<u32, BoxPayload> = std::collections::HashMap::new();
    let mut chapter_track_ids: Vec<u32> = Vec::new();
    for (kind, trak) in children_in(reader, moov)? {
        if kind != *b"trak" {
            continue;
        }
        let Some(track_id) = track_id(reader, trak)? else {
            continue;
        };
        tracks.insert(track_id, trak);
        if let Some(refs) = chap_refs_in(reader, trak)? {
            chapter_track_ids.extend(refs);
        }
    }
    if chapter_track_ids.is_empty() {
        return Ok(Vec::new());
    }

    let mut seen: Vec<u32> = Vec::new();
    for id in chapter_track_ids {
        if id == 0 || seen.contains(&id) {
            continue;
        }
        seen.push(id);
        let Some(trak) = tracks.get(&id) else {
            continue;
        };
        if let Some(chapters) = read_text_track_chapters(reader, *trak)? {
            if !chapters.is_empty() {
                return Ok(fill_ends(chapters));
            }
        }
    }
    Ok(Vec::new())
}

/// Reads every chapter from one text track, if it looks like a chapter track.
fn read_text_track_chapters<R: Read + Seek>(
    reader: &mut R,
    trak: BoxPayload,
) -> io::Result<Option<Vec<ParsedChapter>>> {
    let Some(mdia) = find_box_in(reader, trak.start, trak.end, b"mdia")? else {
        return Ok(None);
    };
    // Only QuickTime text/subtitle handlers carry chapter titles.
    let Some(handler) = track_handler(reader, mdia)? else {
        return Ok(None);
    };
    if handler != *b"text" && handler != *b"sbtl" && handler != *b"subt" {
        return Ok(None);
    }
    let Some(timescale) = track_timescale(reader, mdia)? else {
        return Ok(None);
    };
    if timescale == 0 {
        return Ok(None);
    }
    let Some(minf) = find_box_in(reader, mdia.start, mdia.end, b"minf")? else {
        return Ok(None);
    };
    let Some(stbl) = find_box_in(reader, minf.start, minf.end, b"stbl")? else {
        return Ok(None);
    };

    let (sample_count, sizes) = sample_sizes(reader, stbl)?;
    if sample_count == 0 {
        return Ok(None);
    }
    let starts = sample_starts(reader, stbl, sample_count)?;
    if starts.len() != sample_count {
        return Ok(None);
    }
    let chunk_offsets = chunk_offsets_in(reader, stbl)?;
    if chunk_offsets.is_empty() {
        return Ok(None);
    }
    let chunk_first = chunk_first_sample(reader, stbl, chunk_offsets.len(), sample_count)?;
    if chunk_first.len() != chunk_offsets.len() {
        return Ok(None);
    }
    let edit_offset = edit_list_media_time(reader, trak)?;

    let mut chapters = Vec::with_capacity(sample_count.min(MAX_PREALLOC_SAMPLES));
    let mut chunk = 0usize;
    let mut sum_in_chunk = 0u64;
    for i in 0..sample_count {
        // Advance to the chunk containing sample i; chunk payloads are
        // contiguous, so the file offset is the chunk start plus the sum of
        // the sizes of the preceding samples in the same chunk.
        while chunk + 1 < chunk_offsets.len() && chunk_first[chunk + 1] <= i as u32 {
            chunk += 1;
            sum_in_chunk = 0;
        }
        let size = sizes[i] as u64;
        let offset = chunk_offsets[chunk].saturating_add(sum_in_chunk);
        let title = read_sample_title(reader, offset, size).unwrap_or_default();
        let title = if title.is_empty() {
            format!("Chapter {}", i + 1)
        } else {
            title
        };
        let start_ms = chapter_start_ms(edit_offset, starts[i], timescale);
        sum_in_chunk = sum_in_chunk.saturating_add(size);
        // Skip chapters whose start time overflows instead of wrapping.
        let Some(start_ms) = start_ms else {
            continue;
        };
        chapters.push(ParsedChapter {
            title,
            start_ms,
            end_ms: 0, // Filled in by the caller from the next start.
        });
    }
    Ok(Some(chapters))
}

/// Iterates the direct children of a container box, in file order.
fn children_in<R: Read + Seek>(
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
fn track_id<R: Read + Seek>(reader: &mut R, trak: BoxPayload) -> io::Result<Option<u32>> {
    let Some(tkhd) = find_box_in(reader, trak.start, trak.end, b"tkhd")? else {
        return Ok(None);
    };
    let version = version_byte(reader, tkhd)?;
    let id_offset = if version == 1 { 20 } else { 12 };
    let Some(id_at) = tkhd.start.checked_add(id_offset) else {
        return Ok(None);
    };
    if id_at.saturating_add(4) > tkhd.end {
        return Ok(None);
    }
    read_u32_at(reader, id_at).map(Some)
}

/// Reads the chapter-track ids from a trak's `tref`/`chap` box, if any.
fn chap_refs_in<R: Read + Seek>(reader: &mut R, trak: BoxPayload) -> io::Result<Option<Vec<u32>>> {
    let Some(tref) = find_box_in(reader, trak.start, trak.end, b"tref")? else {
        return Ok(None);
    };
    let mut ids = Vec::new();
    for (kind, chap) in children_in(reader, tref)? {
        if kind != *b"chap" {
            continue;
        }
        let mut position = chap.start;
        while position.saturating_add(4) <= chap.end {
            let Some(id) = read_u32_at(reader, position).ok() else {
                break;
            };
            ids.push(id);
            position += 4;
        }
    }
    if ids.is_empty() {
        Ok(None)
    } else {
        Ok(Some(ids))
    }
}

/// Reads the handler type from a trak's `mdia`/`hdlr` box, if present.
fn track_handler<R: Read + Seek>(reader: &mut R, mdia: BoxPayload) -> io::Result<Option<[u8; 4]>> {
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
fn track_timescale<R: Read + Seek>(reader: &mut R, mdia: BoxPayload) -> io::Result<Option<u64>> {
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

/// Returns the `elst` media-time offset of the first non-empty edit, in track
/// timescale units. 0 when the track has no edit list.
fn edit_list_media_time<R: Read + Seek>(reader: &mut R, trak: BoxPayload) -> io::Result<u64> {
    let Some(edts) = find_box_in(reader, trak.start, trak.end, b"edts")? else {
        return Ok(0);
    };
    let Some(elst) = find_box_in(reader, edts.start, edts.end, b"elst")? else {
        return Ok(0);
    };
    if elst.end.saturating_sub(elst.start) < 8 {
        return Ok(0);
    }
    let version = version_byte(reader, elst)?;
    let entry_size = if version == 1 { 20 } else { 12 };
    let media_time_offset = if version == 1 { 8 } else { 4 };
    let count = read_u32_at(reader, elst.start + 4)?.min(64);
    let Some(mut entry_at) = elst.start.checked_add(8) else {
        return Ok(0);
    };
    for _ in 0..count {
        if entry_at.saturating_add(entry_size) > elst.end {
            break;
        }
        let media_time = if version == 1 {
            read_u64_at(reader, entry_at + media_time_offset)?
        } else {
            read_u32_at(reader, entry_at + media_time_offset)? as u64
        };
        // -1 marks an empty edit; skip to the next entry.
        if media_time != u64::MAX {
            return Ok(media_time);
        }
        entry_at += entry_size;
    }
    Ok(0)
}

/// Total sample count declared by a track's `stbl`/`stts` box, summing only
/// entries that actually fit in the box payload. `None` when the track has
/// no `stts` box.
fn stts_total_samples<R: Read + Seek>(reader: &mut R, stbl: BoxPayload) -> io::Result<Option<u64>> {
    let Some(stts) = find_box_in(reader, stbl.start, stbl.end, b"stts")? else {
        return Ok(None);
    };
    let payload_len = stts.end.saturating_sub(stts.start);
    if payload_len < 8 {
        return Ok(Some(0));
    }
    let entry_count = read_u32_at(reader, stts.start + 4)? as u64;
    // Entries are 8 bytes each; never read beyond the declared payload.
    let entries_fit = (payload_len - 8) / 8;
    let effective = entry_count.min(entries_fit);
    let mut total = 0u64;
    let mut position = stts.start + 8;
    for _ in 0..effective {
        let samples = read_u32_at(reader, position)? as u64;
        total = total.saturating_add(samples);
        position += 8;
    }
    Ok(Some(total))
}

/// Reads per-sample byte sizes from a track's `stbl`/`stsz` box.
fn sample_sizes<R: Read + Seek>(reader: &mut R, stbl: BoxPayload) -> io::Result<(usize, Vec<u32>)> {
    let Some(stsz) = find_box_in(reader, stbl.start, stbl.end, b"stsz")? else {
        return Ok((0, Vec::new()));
    };
    if stsz.end.saturating_sub(stsz.start) < 12 {
        return Ok((0, Vec::new()));
    }
    let uniform = read_u32_at(reader, stsz.start + 4)?;
    let count = read_u32_at(reader, stsz.start + 8)? as usize;
    if count > 10_000_000 {
        return Ok((0, Vec::new()));
    }
    let sizes = if uniform > 0 {
        if count == 0 {
            return Ok((0, Vec::new()));
        }
        // A uniform-size table carries no per-sample bytes to validate the
        // declared count against, so corroborate it against the track's
        // `stts` entries (bounded by the actual `stts` payload bytes)
        // before allocating a vector of that many sizes. Valid chapter
        // tracks always have `stts` totals equal to the `stsz` count (the
        // caller already requires the derived starts to match exactly).
        match stts_total_samples(reader, stbl)? {
            Some(total) if total == count as u64 => {}
            _ => return Ok((0, Vec::new())),
        }
        let mut sizes = Vec::with_capacity(count.min(MAX_PREALLOC_SAMPLES));
        sizes.resize(count, uniform);
        sizes
    } else {
        let table_len = stsz.end.saturating_sub(stsz.start + 12);
        let Some(table_bytes_needed) = (count as u64).checked_mul(4) else {
            return Ok((0, Vec::new()));
        };
        if table_len < table_bytes_needed {
            return Ok((0, Vec::new()));
        }
        (0..count)
            .map(|i| read_u32_at(reader, stsz.start + 12 + i as u64 * 4))
            .collect::<io::Result<Vec<_>>>()?
    };
    Ok((count, sizes))
}

/// Returns each sample's cumulative start time in track timescale units, from
/// the track's `stbl`/`stts` box.
fn sample_starts<R: Read + Seek>(
    reader: &mut R,
    stbl: BoxPayload,
    sample_count: usize,
) -> io::Result<Vec<u64>> {
    let Some(stts) = find_box_in(reader, stbl.start, stbl.end, b"stts")? else {
        return Ok(Vec::new());
    };
    if stts.end.saturating_sub(stts.start) < 8 {
        return Ok(Vec::new());
    }
    let entry_count_raw = read_u32_at(reader, stts.start + 4)? as u64;
    if entry_count_raw > 100_000 {
        return Ok(Vec::new());
    }
    // Entries are 8 bytes each; only entries fitting the actual box
    // payload may be read (the loop's bounds check remains as a guard).
    let payload_len = stts.end.saturating_sub(stts.start);
    let entries_fit = payload_len.saturating_sub(8) / 8;
    let entry_count = entry_count_raw.min(entries_fit) as usize;
    // Cap the upfront hint: `sample_count` is a declared value, so do not
    // allocate for all of it before any `stts` entry is read.
    let mut starts = Vec::with_capacity(sample_count.min(MAX_PREALLOC_SAMPLES));
    let mut time = 0u64;
    let mut position = stts.start + 8;
    for _ in 0..entry_count {
        if position.saturating_add(8) > stts.end {
            break;
        }
        let samples = read_u32_at(reader, position)? as usize;
        let delta = read_u32_at(reader, position + 4)? as u64;
        position += 8;
        if starts.len().saturating_add(samples) > sample_count {
            break;
        }
        for _ in 0..samples {
            starts.push(time);
            time = time.saturating_add(delta);
        }
    }
    Ok(starts)
}

/// Reads chunk file offsets from a track's `stbl`/`stco` or `stco64` box.
fn chunk_offsets_in<R: Read + Seek>(reader: &mut R, stbl: BoxPayload) -> io::Result<Vec<u64>> {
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

/// Maps each chunk (0-based) to the index of its first sample, from the
/// track's `stbl`/`stsc` box.
fn chunk_first_sample<R: Read + Seek>(
    reader: &mut R,
    stbl: BoxPayload,
    chunk_count: usize,
    sample_count: usize,
) -> io::Result<Vec<u32>> {
    let Some(stsc) = find_box_in(reader, stbl.start, stbl.end, b"stsc")? else {
        return Ok(Vec::new());
    };
    if stsc.end.saturating_sub(stsc.start) < 8 {
        return Ok(Vec::new());
    }
    let run_count = read_u32_at(reader, stsc.start + 4)? as usize;
    if run_count > 100_000 {
        return Ok(Vec::new());
    }
    let mut runs = Vec::with_capacity(run_count);
    let mut position = stsc.start + 8;
    for _ in 0..run_count {
        if position.saturating_add(12) > stsc.end {
            break;
        }
        runs.push((
            read_u32_at(reader, position)?,
            read_u32_at(reader, position + 4)?,
        ));
        position += 12;
    }
    if runs.is_empty() || runs[0].0 != 1 {
        return Ok(Vec::new());
    }
    let mut first = Vec::with_capacity(chunk_count);
    let mut sample = 0u32;
    let mut run = 0usize;
    for chunk in 0..chunk_count {
        while run + 1 < runs.len() && runs[run + 1].0 <= chunk as u32 + 1 {
            run += 1;
        }
        first.push(sample);
        sample = sample.saturating_add(runs[run].1);
        if sample as usize > sample_count {
            return Ok(Vec::new());
        }
    }
    Ok(first)
}

/// Reads one chapter-track sample: a length-prefixed title (QuickTime text
/// samples are `u16 BE length` + text; some muxers wrap it in a `name` box).
fn read_sample_title<R: Read + Seek>(reader: &mut R, offset: u64, size: u64) -> io::Result<String> {
    if size == 0 || size > 4096 {
        return Ok(String::new());
    }
    reader.seek(SeekFrom::Start(offset))?;
    let mut bytes = vec![0u8; size as usize];
    reader.read_exact(&mut bytes)?;
    // Strip a full box header when the sample itself is a `name` box.
    if bytes.len() >= 8 && &bytes[4..8] == b"name" {
        bytes.drain(..8);
    }
    if bytes.len() < 2 {
        return Ok(String::new());
    }
    let text_len = u16::from_be_bytes([bytes[0], bytes[1]]) as usize;
    let text = &bytes[2..(2 + text_len).min(bytes.len())];
    if text.starts_with(&[0xFE, 0xFF]) {
        return Ok(decode_utf16_be(&text[2..]).unwrap_or_default());
    }
    if text.starts_with(&[0xFF, 0xFE]) {
        return Ok(decode_utf16(&text[2..]).unwrap_or_default());
    }
    Ok(String::from_utf8_lossy(text).into_owned())
}

fn decode_utf16_be(bytes: &[u8]) -> Option<String> {
    let units = bytes
        .chunks_exact(2)
        .map(|pair| u16::from_be_bytes([pair[0], pair[1]]));
    String::from_utf16(&units.collect::<Vec<_>>()).ok()
}

fn read_u32_at<R: Read + Seek>(reader: &mut R, position: u64) -> io::Result<u32> {
    reader.seek(SeekFrom::Start(position))?;
    let mut bytes = [0u8; 4];
    reader.read_exact(&mut bytes)?;
    Ok(u32::from_be_bytes(bytes))
}

fn read_u64_at<R: Read + Seek>(reader: &mut R, position: u64) -> io::Result<u64> {
    reader.seek(SeekFrom::Start(position))?;
    let mut bytes = [0u8; 8];
    reader.read_exact(&mut bytes)?;
    Ok(u64::from_be_bytes(bytes))
}

/// Reads the version byte from the start of a box payload.
fn version_byte<R: Read + Seek>(reader: &mut R, payload: BoxPayload) -> io::Result<u8> {
    reader.seek(SeekFrom::Start(payload.start))?;
    let mut byte = [0u8; 1];
    reader.read_exact(&mut byte)?;
    Ok(byte[0])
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

/// Maximum container nesting depth descended by the slice-based MP4 box
/// search. Real MP4 chapter layouts nest at most a handful of levels
/// (`moov/udta/chpl` is 3; `moov/trak/mdia/minf/stbl` is 5), so 32 leaves
/// generous headroom while bounding recursion on crafted deeply-nested
/// boxes that would otherwise overflow the stack.
const MAX_BOX_DEPTH: usize = 32;

/// Parses one box header at `position` in a byte slice, returning
/// `(kind, payload_start, payload_end)` with checked arithmetic. Returns
/// `None` for truncated headers, malformed sizes (< header length), and
/// boxes whose claimed end runs past the end of the slice -- overflow
/// yields `None`, never a wrapped position.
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
fn find_box_recursive<'a>(bytes: &'a [u8], kind: &[u8; 4]) -> Option<&'a [u8]> {
    find_box_recursive_depth(bytes, kind, 0)
}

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
