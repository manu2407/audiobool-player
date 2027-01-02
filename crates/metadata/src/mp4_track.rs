//! QuickTime chapter-track parsing for MP4/M4B/M4A containers.
//!
//! Extracted verbatim from `embedded.rs`. Parses a dedicated QuickTime text
//! track referenced via `tref`/`chap`: each sample is a length-prefixed
//! chapter title and its timestamp (in the track's timescale) is the chapter
//! start. The shared low-level box readers (`find_box_in`, `read_u32_at`,
//! `read_u64_at`, `version_byte`), `BoxPayload`, `children_in` and
//! `fill_ends_from_next_start` stay in `embedded` and are imported here as
//! `pub(crate)` items.

use std::io::{self, Read, Seek, SeekFrom};

use crate::chapters::ParsedChapter;
use crate::embedded::{
    children_in, decode_utf16, fill_ends_from_next_start, find_box_in, read_u32_at, read_u64_at,
    version_byte, BoxPayload,
};

/// Upper bound for upfront sample-vector capacities driven by a declared
/// sample count before that count is corroborated by the boxes that carry
/// the samples. Vectors grow to their real size as entries are read.
const MAX_PREALLOC_SAMPLES: usize = 1024 * 1024;

/// Chapter start in milliseconds for a QuickTime text-track sample, or
/// `None` when the timescale is zero or the arithmetic overflows (checked
/// u64 multiply, then checked conversion to i64). Overflowing chapters are
/// skipped by the caller rather than wrapping to a bogus timestamp.
pub(crate) fn chapter_start_ms(edit_offset: u64, sample_start: u64, timescale: u64) -> Option<i64> {
    if timescale == 0 {
        return None;
    }
    let ms = edit_offset.checked_add(sample_start)?.checked_mul(1000)? / timescale;
    i64::try_from(ms).ok()
}

/// Parses a QuickTime/iTunes chapter track (`tref`/`chap` + companion text
/// track) from an MP4 file's `moov` box.
///
/// Chapter boundaries live in a dedicated text track: each sample is a
/// length-prefixed title, and its timestamp (in the track's timescale) is the
/// chapter start time. The media track's `tref`/`chap` box lists the text
/// track ids. Returns an empty list when the container has no chapter track.
pub(crate) fn mp4_chapter_track_from<R: Read + Seek>(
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
                return Ok(fill_ends_from_next_start(chapters));
            }
        }
    }
    Ok(Vec::new())
}

/// Reads every chapter from one text track, if it looks like a chapter track.
pub(crate) fn read_text_track_chapters<R: Read + Seek>(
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

/// Reads a trak's `tkhd` track id, if the track has one.
pub(crate) fn track_id<R: Read + Seek>(
    reader: &mut R,
    trak: BoxPayload,
) -> io::Result<Option<u32>> {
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
pub(crate) fn chap_refs_in<R: Read + Seek>(
    reader: &mut R,
    trak: BoxPayload,
) -> io::Result<Option<Vec<u32>>> {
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
pub(crate) fn track_handler<R: Read + Seek>(
    reader: &mut R,
    mdia: BoxPayload,
) -> io::Result<Option<[u8; 4]>> {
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
pub(crate) fn track_timescale<R: Read + Seek>(
    reader: &mut R,
    mdia: BoxPayload,
) -> io::Result<Option<u64>> {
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
pub(crate) fn edit_list_media_time<R: Read + Seek>(
    reader: &mut R,
    trak: BoxPayload,
) -> io::Result<u64> {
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
pub(crate) fn stts_total_samples<R: Read + Seek>(
    reader: &mut R,
    stbl: BoxPayload,
) -> io::Result<Option<u64>> {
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
pub(crate) fn sample_sizes<R: Read + Seek>(
    reader: &mut R,
    stbl: BoxPayload,
) -> io::Result<(usize, Vec<u32>)> {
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
pub(crate) fn sample_starts<R: Read + Seek>(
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
pub(crate) fn chunk_offsets_in<R: Read + Seek>(
    reader: &mut R,
    stbl: BoxPayload,
) -> io::Result<Vec<u64>> {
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
pub(crate) fn chunk_first_sample<R: Read + Seek>(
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
pub(crate) fn read_sample_title<R: Read + Seek>(
    reader: &mut R,
    offset: u64,
    size: u64,
) -> io::Result<String> {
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

pub(crate) fn decode_utf16_be(bytes: &[u8]) -> Option<String> {
    let units = bytes
        .as_chunks::<2>()
        .0
        .iter()
        .map(|pair| u16::from_be_bytes(*pair));
    String::from_utf16(&units.collect::<Vec<_>>()).ok()
}
