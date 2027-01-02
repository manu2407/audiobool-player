//! Server-side one-time MP4/M4B sample-table indexing (`stts` + `stsc` + `stsz` + `stco`/`co64`)
//! and atomic versioned sidecar manifests (`data_dir/stream_indexes/{book}_t{track}.index.json`).

use std::{
    fs::{self, File},
    io::{self, BufReader, Read, Seek, SeekFrom},
    path::{Path, PathBuf},
};

use serde::{Deserialize, Serialize};

use crate::chapters::{
    children_in, chunk_offsets_in, find_box_in, read_box_at, read_u32_at, track_handler,
    track_timescale, BoxPayload,
};

pub const STREAM_INDEX_VERSION: u32 = 2;
pub const SEGMENT_DURATION_US: u64 = 1_800_000_000; // 30 minutes per logical segment
const MAX_COALESCE_GAP_BYTES: u64 = 65_536; // Merge small interleaved non-audio gaps (e.g. chap text)
const MAX_SAMPLES: usize = 20_000_000;

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ByteSpan {
    pub start: u64,
    pub length: u64,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct StreamIndexSegment {
    pub index: usize,
    pub start_us: u64,
    pub end_us: u64,
    pub ranges: Vec<ByteSpan>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct StreamIndexManifest {
    pub version: u32,
    pub book_id: String,
    pub track_index: usize,
    pub format: String,
    pub duration_us: u64,
    pub file_size: u64,
    pub etag: String,
    pub codec: String,
    pub sample_rate: i64,
    pub channels: u32,
    pub segment_duration_us: u64,
    pub init_ranges: Vec<ByteSpan>,
    pub segments: Vec<StreamIndexSegment>,
}

impl StreamIndexManifest {
    pub fn matches_version(&self, etag: &str, file_size: u64) -> bool {
        self.version == STREAM_INDEX_VERSION
            && self.etag == etag
            && self.file_size == file_size
            && self.duration_us > 0
            && !self.segments.is_empty()
    }
}

pub fn indexes_dir(data_dir: &Path) -> PathBuf {
    data_dir.join("stream_indexes")
}

pub fn is_mp4_format(format: &str) -> bool {
    matches!(
        format.to_ascii_lowercase().as_str(),
        "m4b" | "m4a" | "mp4" | "m4v"
    )
}

pub fn sidecar_path(dir: &Path, book_id: &str, track_index: usize) -> PathBuf {
    let clean_book: String = book_id
        .chars()
        .map(|c| {
            if c.is_ascii_alphanumeric() || matches!(c, '-' | '_' | '.') {
                c
            } else {
                '_'
            }
        })
        .collect();
    dir.join(format!("{clean_book}_t{track_index}.index.json"))
}

pub fn delete_book_indexes(dir: &Path, book_id: &str) {
    let prefix = format!(
        "{}_t",
        book_id
            .chars()
            .map(|c| if c.is_ascii_alphanumeric() || matches!(c, '-' | '_' | '.') { c } else { '_' })
            .collect::<String>()
    );
    let Ok(entries) = fs::read_dir(dir) else {
        return;
    };
    for entry in entries.flatten() {
        let name = entry.file_name();
        if let Some(s) = name.to_str() {
            if s.starts_with(&prefix) && s.ends_with(".index.json") {
                let _ = fs::remove_file(entry.path());
            }
        }
    }
}

pub fn prune_stale_track_indexes(dir: &Path, book_id: &str, valid_track_count: usize) {
    let prefix = format!(
        "{}_t",
        book_id
            .chars()
            .map(|c| if c.is_ascii_alphanumeric() || matches!(c, '-' | '_' | '.') { c } else { '_' })
            .collect::<String>()
    );
    let Ok(entries) = fs::read_dir(dir) else {
        return;
    };
    for entry in entries.flatten() {
        let name = entry.file_name();
        if let Some(s) = name.to_str() {
            if let Some(rest) = s.strip_prefix(&prefix).and_then(|r| r.strip_suffix(".index.json")) {
                if let Ok(idx) = rest.parse::<usize>() {
                    if idx >= valid_track_count {
                        let _ = fs::remove_file(entry.path());
                    }
                }
            }
        }
    }
}

pub fn load_valid_sidecar(
    dir: &Path,
    book_id: &str,
    track_index: usize,
    etag: &str,
    file_size: u64,
) -> Option<StreamIndexManifest> {
    let path = sidecar_path(dir, book_id, track_index);
    let raw = fs::read_to_string(path).ok()?;
    let manifest: StreamIndexManifest = serde_json::from_str(&raw).ok()?;
    if manifest.matches_version(etag, file_size) && validate_manifest(&manifest, file_size) {
        Some(manifest)
    } else {
        None
    }
}

/// Ensures a valid sidecar exists for `(book_id, track_index)` matching `etag`, indexing once on
/// ingestion or when the file's ETag/size changes.
pub fn ensure_track_stream_index(
    dir: &Path,
    book_id: &str,
    track_index: usize,
    audio_path: &Path,
    format: &str,
    etag: &str,
    file_size: u64,
) -> Option<StreamIndexManifest> {
    if !is_mp4_format(format) || file_size == 0 {
        return None;
    }
    if let Some(cached) = load_valid_sidecar(dir, book_id, track_index, etag, file_size) {
        return Some(cached);
    }

    let Some(manifest) = build_mp4_stream_index_file(book_id, track_index, audio_path, format, etag).ok().flatten() else {
        // Remove stale sidecar if the file was replaced with an unindexable container.
        let _ = fs::remove_file(sidecar_path(dir, book_id, track_index));
        return None;
    };
    if !validate_manifest(&manifest, file_size) {
        let _ = fs::remove_file(sidecar_path(dir, book_id, track_index));
        return None;
    }

    if fs::create_dir_all(dir).is_ok() {
        let target = sidecar_path(dir, book_id, track_index);
        let tmp = dir.join(format!("{book_id}_t{track_index}.index.json.tmp"));
        if let Ok(json) = serde_json::to_string(&manifest) {
            if fs::write(&tmp, json).is_ok() {
                if fs::rename(&tmp, &target).is_err() {
                    let _ = fs::remove_file(&tmp);
                }
            }
        }
    }
    Some(manifest)
}

pub fn build_mp4_stream_index_file(
    book_id: &str,
    track_index: usize,
    audio_path: &Path,
    format: &str,
    etag: &str,
) -> io::Result<Option<StreamIndexManifest>> {
    let mut file = File::open(audio_path)?;
    let file_len = file.metadata()?.len();
    build_mp4_stream_index_from_reader(
        &mut file,
        file_len,
        book_id,
        track_index,
        format,
        etag,
    )
}

pub fn build_mp4_stream_index_from_reader<R: Read + Seek>(
    reader: &mut R,
    file_len: u64,
    book_id: &str,
    track_index: usize,
    format: &str,
    etag: &str,
) -> io::Result<Option<StreamIndexManifest>> {
    let mut header = [0u8; 8];
    if file_len < 8 || reader.read_exact(&mut header).is_err() {
        return Ok(None);
    }
    if &header[4..8] != b"ftyp" && &header[4..8] != b"moov" {
        return Ok(None);
    }

    let mut ftyp_span: Option<ByteSpan> = None;
    let mut moov_box: Option<(u64, BoxPayload)> = None;

    let mut pos = 0u64;
    while pos.saturating_add(8) <= file_len {
        let Some((kind, payload)) = read_box_at(reader, pos, file_len)? else {
            break;
        };
        if &kind == b"ftyp" && ftyp_span.is_none() {
            ftyp_span = Some(ByteSpan {
                start: pos,
                length: payload.end - pos,
            });
        } else if &kind == b"moov" {
            moov_box = Some((pos, payload));
            break;
        }
        pos = payload.end;
    }

    let Some((moov_box_start, moov)) = moov_box else {
        return Ok(None);
    };

    let init_ranges = coalesce_init_ranges(ftyp_span, moov_box_start, moov.end);

    // Find primary audio (`soun`) track with valid timescale and sample tables
    for (kind, trak) in children_in(reader, moov)? {
        if &kind != b"trak" {
            continue;
        }
        let Some(mdia) = find_box_in(reader, trak.start, trak.end, b"mdia")? else {
            continue;
        };
        if track_handler(reader, mdia)? != Some(*b"soun") {
            continue;
        }
        let Some(timescale) = track_timescale(reader, mdia)? else {
            continue;
        };
        if timescale == 0 {
            continue;
        }
        let Some(minf) = find_box_in(reader, mdia.start, mdia.end, b"minf")? else {
            continue;
        };
        let Some(stbl) = find_box_in(reader, minf.start, minf.end, b"stbl")? else {
            continue;
        };

        let (codec, sample_rate, channels) = read_audio_sample_entry(reader, stbl)?.unwrap_or_else(|| {
            ("aac".to_string(), 44_100, 2)
        });
        let stts_runs = read_stts_runs(reader, stbl)?;
        let stsc_runs = read_stsc_runs(reader, stbl)?;
        let chunk_offsets = chunk_offsets_in(reader, stbl)?;
        let Some((uniform_size, sample_count, stsz_table_start)) = read_stsz_header(reader, stbl)? else {
            continue;
        };

        if stts_runs.is_empty()
            || stsc_runs.is_empty()
            || chunk_offsets.is_empty()
            || sample_count == 0
            || sample_count > MAX_SAMPLES
        {
            continue;
        }

        if let Some((duration_us, segments)) = build_segments_streaming(
            reader,
            file_len,
            timescale,
            &stts_runs,
            &stsc_runs,
            &chunk_offsets,
            uniform_size,
            sample_count,
            stsz_table_start,
        )? {
            return Ok(Some(StreamIndexManifest {
                version: STREAM_INDEX_VERSION,
                book_id: book_id.to_string(),
                track_index,
                format: format.to_ascii_lowercase(),
                duration_us,
                file_size: file_len,
                etag: etag.to_string(),
                codec,
                sample_rate,
                channels,
                segment_duration_us: SEGMENT_DURATION_US,
                init_ranges,
                segments,
            }));
        }
    }

    Ok(None)
}

fn coalesce_init_ranges(
    ftyp: Option<ByteSpan>,
    moov_box_start: u64,
    moov_end: u64,
) -> Vec<ByteSpan> {
    let moov_span = ByteSpan {
        start: moov_box_start,
        length: moov_end.saturating_sub(moov_box_start),
    };
    match ftyp {
        Some(f) => {
            let f_end = f.start.saturating_add(f.length);
            if moov_box_start <= f_end.saturating_add(MAX_COALESCE_GAP_BYTES) {
                vec![ByteSpan {
                    start: f.start.min(moov_span.start),
                    length: moov_end.saturating_sub(f.start.min(moov_span.start)),
                }]
            } else {
                vec![f, moov_span]
            }
        }
        None => vec![moov_span],
    }
}

fn read_audio_sample_entry<R: Read + Seek>(
    reader: &mut R,
    stbl: BoxPayload,
) -> io::Result<Option<(String, i64, u32)>> {
    let Some(stsd) = find_box_in(reader, stbl.start, stbl.end, b"stsd")? else {
        return Ok(None);
    };
    if stsd.end.saturating_sub(stsd.start) < 8 {
        return Ok(None);
    }
    let entry_count = read_u32_at(reader, stsd.start + 4)?;
    if entry_count == 0 {
        return Ok(None);
    }
    let Some((entry_kind, entry)) = read_box_at(reader, stsd.start + 8, stsd.end)? else {
        return Ok(None);
    };
    if entry.end.saturating_sub(entry.start) < 28 {
        return Ok(None);
    }
    let mut header = [0u8; 28];
    reader.seek(SeekFrom::Start(entry.start))?;
    reader.read_exact(&mut header)?;

    let channels = u16::from_be_bytes([header[16], header[17]]) as u32;
    let sample_rate_int = u16::from_be_bytes([header[24], header[25]]) as i64;
    let codec = match &entry_kind {
        b"mp4a" => "aac".to_string(),
        b"alac" => "alac".to_string(),
        b"Opus" => "opus".to_string(),
        b"fLaC" => "flac".to_string(),
        other => String::from_utf8_lossy(other).to_ascii_lowercase(),
    };
    Ok(Some((codec, sample_rate_int.max(8000), channels.max(1))))
}

fn read_stts_runs<R: Read + Seek>(reader: &mut R, stbl: BoxPayload) -> io::Result<Vec<(u32, u32)>> {
    let Some(stts) = find_box_in(reader, stbl.start, stbl.end, b"stts")? else {
        return Ok(Vec::new());
    };
    if stts.end.saturating_sub(stts.start) < 8 {
        return Ok(Vec::new());
    }
    let count = read_u32_at(reader, stts.start + 4)? as usize;
    if count > 500_000 {
        return Ok(Vec::new());
    }
    let avail = stts.end.saturating_sub(stts.start + 8) as usize;
    let actual = count.min(avail / 8);
    let mut raw = vec![0u8; actual * 8];
    reader.seek(SeekFrom::Start(stts.start + 8))?;
    reader.read_exact(&mut raw)?;
    Ok(raw
        .chunks_exact(8)
        .map(|c| {
            (
                u32::from_be_bytes([c[0], c[1], c[2], c[3]]),
                u32::from_be_bytes([c[4], c[5], c[6], c[7]]),
            )
        })
        .collect())
}

fn read_stsc_runs<R: Read + Seek>(reader: &mut R, stbl: BoxPayload) -> io::Result<Vec<(u32, u32)>> {
    let Some(stsc) = find_box_in(reader, stbl.start, stbl.end, b"stsc")? else {
        return Ok(Vec::new());
    };
    if stsc.end.saturating_sub(stsc.start) < 8 {
        return Ok(Vec::new());
    }
    let count = read_u32_at(reader, stsc.start + 4)? as usize;
    if count > 500_000 {
        return Ok(Vec::new());
    }
    let avail = stsc.end.saturating_sub(stsc.start + 8) as usize;
    let actual = count.min(avail / 12);
    let mut raw = vec![0u8; actual * 12];
    reader.seek(SeekFrom::Start(stsc.start + 8))?;
    reader.read_exact(&mut raw)?;
    let runs: Vec<(u32, u32)> = raw
        .chunks_exact(12)
        .map(|c| {
            (
                u32::from_be_bytes([c[0], c[1], c[2], c[3]]),
                u32::from_be_bytes([c[4], c[5], c[6], c[7]]),
            )
        })
        .collect();
    if runs.first().map(|r| r.0) != Some(1) {
        return Ok(Vec::new());
    }
    Ok(runs)
}

fn read_stsz_header<R: Read + Seek>(
    reader: &mut R,
    stbl: BoxPayload,
) -> io::Result<Option<(u32, usize, u64)>> {
    let Some(stsz) = find_box_in(reader, stbl.start, stbl.end, b"stsz")? else {
        return Ok(None);
    };
    if stsz.end.saturating_sub(stsz.start) < 12 {
        return Ok(None);
    }
    let uniform_size = read_u32_at(reader, stsz.start + 4)?;
    let sample_count = read_u32_at(reader, stsz.start + 8)? as usize;
    if sample_count == 0 || sample_count > MAX_SAMPLES {
        return Ok(None);
    }
    if uniform_size == 0 && stsz.end.saturating_sub(stsz.start + 12) < sample_count as u64 * 4 {
        return Ok(None);
    }
    Ok(Some((uniform_size, sample_count, stsz.start + 12)))
}

#[allow(clippy::too_many_arguments)]
fn build_segments_streaming<R: Read + Seek>(
    reader: &mut R,
    file_len: u64,
    timescale: u64,
    stts_runs: &[(u32, u32)],
    stsc_runs: &[(u32, u32)],
    chunk_offsets: &[u64],
    uniform_size: u32,
    sample_count: usize,
    stsz_table_start: u64,
) -> io::Result<Option<(u64, Vec<StreamIndexSegment>)>> {
    reader.seek(SeekFrom::Start(stsz_table_start))?;
    let mut buf_reader = BufReader::with_capacity(64 * 1024, reader);

    let mut stts_idx = 0usize;
    let mut stts_rem = stts_runs[0].0;
    let mut stts_delta = stts_runs[0].1 as u64;
    let mut cur_time_units = 0u64;

    let mut chunk_idx = 0usize;
    let mut stsc_idx = 0usize;
    let mut samples_left_in_chunk = stsc_runs[0].1;
    if samples_left_in_chunk == 0 {
        return Ok(None);
    }
    let mut offset_in_chunk = 0u64;

    let mut segments: Vec<StreamIndexSegment> = Vec::new();
    let mut size_buf = [0u8; 4];

    for _sample_idx in 0..sample_count {
        if chunk_idx >= chunk_offsets.len() {
            return Ok(None);
        }

        // Pull next non-empty stts delta if needed
        while stts_rem == 0 {
            stts_idx += 1;
            if stts_idx >= stts_runs.len() {
                break;
            }
            stts_rem = stts_runs[stts_idx].0;
            stts_delta = stts_runs[stts_idx].1 as u64;
        }

        let sample_size = if uniform_size > 0 {
            uniform_size as u64
        } else {
            buf_reader.read_exact(&mut size_buf)?;
            u32::from_be_bytes(size_buf) as u64
        };

        let sample_start = chunk_offsets[chunk_idx].saturating_add(offset_in_chunk);
        let sample_end = sample_start.saturating_add(sample_size);
        if sample_end > file_len {
            return Ok(None);
        }

        if sample_size > 0 {
            let t_us = (cur_time_units as u128 * 1_000_000u128 / timescale as u128) as u64;
            let seg_idx = (t_us / SEGMENT_DURATION_US) as usize;
            while segments.len() <= seg_idx {
                let idx = segments.len();
                let start_us = idx as u64 * SEGMENT_DURATION_US;
                segments.push(StreamIndexSegment {
                    index: idx,
                    start_us,
                    end_us: start_us + SEGMENT_DURATION_US,
                    ranges: Vec::new(),
                });
            }
            push_or_coalesce_span(&mut segments[seg_idx].ranges, sample_start, sample_size);
        }

        if stts_rem > 0 {
            cur_time_units = cur_time_units.saturating_add(stts_delta);
            stts_rem -= 1;
        }

        offset_in_chunk = offset_in_chunk.saturating_add(sample_size);
        samples_left_in_chunk -= 1;
        if samples_left_in_chunk == 0 {
            chunk_idx += 1;
            offset_in_chunk = 0;
            if chunk_idx < chunk_offsets.len() {
                let chunk_num_one_based = chunk_idx as u32 + 1;
                while stsc_idx + 1 < stsc_runs.len() && stsc_runs[stsc_idx + 1].0 <= chunk_num_one_based {
                    stsc_idx += 1;
                }
                samples_left_in_chunk = stsc_runs[stsc_idx].1;
                if samples_left_in_chunk == 0 {
                    return Ok(None);
                }
            }
        }
    }

    let duration_us = (cur_time_units as u128 * 1_000_000u128 / timescale as u128) as u64;
    if duration_us == 0 {
        return Ok(None);
    }

    segments.retain(|s| !s.ranges.is_empty());
    for (new_idx, seg) in segments.iter_mut().enumerate() {
        seg.index = new_idx;
        if seg.end_us > duration_us {
            seg.end_us = duration_us;
        }
    }
    if let Some(last) = segments.last_mut() {
        last.end_us = duration_us;
    }

    if segments.is_empty() {
        return Ok(None);
    }

    Ok(Some((duration_us, segments)))
}

fn push_or_coalesce_span(ranges: &mut Vec<ByteSpan>, start: u64, length: u64) {
    if let Some(last) = ranges.last_mut() {
        let last_end = last.start.saturating_add(last.length);
        if start >= last.start && start <= last_end.saturating_add(MAX_COALESCE_GAP_BYTES) {
            let new_end = start.saturating_add(length).max(last_end);
            last.length = new_end - last.start;
            return;
        }
    }
    ranges.push(ByteSpan { start, length });
}

fn validate_manifest(m: &StreamIndexManifest, file_len: u64) -> bool {
    if m.duration_us == 0 || m.file_size != file_len || m.segments.is_empty() {
        return false;
    }
    for span in &m.init_ranges {
        if span.length == 0 || span.start.saturating_add(span.length) > file_len {
            return false;
        }
    }
    let mut prev_end = 0u64;
    for seg in &m.segments {
        if seg.end_us <= seg.start_us || seg.start_us < prev_end || seg.ranges.is_empty() {
            return false;
        }
        for r in &seg.ranges {
            if r.length == 0 || r.start.saturating_add(r.length) > file_len {
                return false;
            }
        }
        prev_end = seg.end_us;
    }
    true
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::Cursor;

    fn make_box(kind: &[u8; 4], payload: &[u8]) -> Vec<u8> {
        let mut out = Vec::with_capacity(8 + payload.len());
        out.extend_from_slice(&((8 + payload.len()) as u32).to_be_bytes());
        out.extend_from_slice(kind);
        out.extend_from_slice(payload);
        out
    }

    fn build_moov(
        timescale: u32,
        chunk_offsets: &[u64],
        chunk_samples: u32,
        sample_duration: u32,
        sample_size: u32,
        wide_co64: bool,
    ) -> Vec<u8> {
        let total_samples = chunk_offsets.len() as u32 * chunk_samples;
        let duration_units = total_samples * sample_duration;

        let mut mvhd = vec![0u8; 100];
        mvhd[12..16].copy_from_slice(&timescale.to_be_bytes());
        mvhd[16..20].copy_from_slice(&duration_units.to_be_bytes());

        let mut mdhd = vec![0u8; 24];
        mdhd[12..16].copy_from_slice(&timescale.to_be_bytes());
        mdhd[16..20].copy_from_slice(&duration_units.to_be_bytes());

        let mut hdlr = vec![0u8; 24];
        hdlr[8..12].copy_from_slice(b"soun");

        let mut mp4a = vec![0u8; 28];
        mp4a[16..18].copy_from_slice(&2u16.to_be_bytes());
        mp4a[24..26].copy_from_slice(&44100u16.to_be_bytes());
        let mp4a_box = make_box(b"mp4a", &mp4a);

        let mut stsd = Vec::new();
        stsd.extend_from_slice(&0u32.to_be_bytes());
        stsd.extend_from_slice(&1u32.to_be_bytes());
        stsd.extend_from_slice(&mp4a_box);

        let mut stts = Vec::new();
        stts.extend_from_slice(&0u32.to_be_bytes());
        stts.extend_from_slice(&1u32.to_be_bytes());
        stts.extend_from_slice(&total_samples.to_be_bytes());
        stts.extend_from_slice(&sample_duration.to_be_bytes());

        let mut stsc = Vec::new();
        stsc.extend_from_slice(&0u32.to_be_bytes());
        stsc.extend_from_slice(&1u32.to_be_bytes());
        stsc.extend_from_slice(&1u32.to_be_bytes());
        stsc.extend_from_slice(&chunk_samples.to_be_bytes());
        stsc.extend_from_slice(&1u32.to_be_bytes());

        let mut stsz = Vec::new();
        stsz.extend_from_slice(&0u32.to_be_bytes());
        stsz.extend_from_slice(&sample_size.to_be_bytes());
        stsz.extend_from_slice(&total_samples.to_be_bytes());

        let mut offset_box_payload = Vec::new();
        offset_box_payload.extend_from_slice(&0u32.to_be_bytes());
        offset_box_payload.extend_from_slice(&(chunk_offsets.len() as u32).to_be_bytes());
        for &off in chunk_offsets {
            if wide_co64 {
                offset_box_payload.extend_from_slice(&off.to_be_bytes());
            } else {
                offset_box_payload.extend_from_slice(&(off as u32).to_be_bytes());
            }
        }
        let offset_box = make_box(if wide_co64 { b"co64" } else { b"stco" }, &offset_box_payload);

        let mut stbl = Vec::new();
        stbl.extend_from_slice(&make_box(b"stsd", &stsd));
        stbl.extend_from_slice(&make_box(b"stts", &stts));
        stbl.extend_from_slice(&make_box(b"stsc", &stsc));
        stbl.extend_from_slice(&make_box(b"stsz", &stsz));
        stbl.extend_from_slice(&offset_box);

        let mut minf = Vec::new();
        minf.extend_from_slice(&make_box(b"smhd", &[0u8; 8]));
        minf.extend_from_slice(&make_box(b"stbl", &stbl));

        let mut mdia = Vec::new();
        mdia.extend_from_slice(&make_box(b"mdhd", &mdhd));
        mdia.extend_from_slice(&make_box(b"hdlr", &hdlr));
        mdia.extend_from_slice(&make_box(b"minf", &minf));

        let mut moov = Vec::new();
        moov.extend_from_slice(&make_box(b"mvhd", &mvhd));
        moov.extend_from_slice(&make_box(b"trak", &make_box(b"mdia", &mdia)));
        make_box(b"moov", &moov)
    }

    #[test]
    fn indexes_faststart_and_eof_moov_accurately() {
        let ftyp = make_box(b"ftyp", b"M4B \x00\x00\x00\x00isom");
        // 5 chunks x 60 samples (15s per sample at timescale 1000) -> 4500s (75 minutes => 3 segments: 30m, 30m, 15m)
        let sample_size = 512u32;
        let chunk_samples = 60u32;
        let sample_duration = 15_000u32;
        let chunk_bytes = sample_size as u64 * chunk_samples as u64;
        let mdat_payload_len = 5 * chunk_bytes;
        let mdat = make_box(b"mdat", &vec![0xAAu8; mdat_payload_len as usize]);

        // Case 1: EOF moov (mdat before moov)
        let mdat_payload_start = ftyp.len() as u64 + 8;
        let offsets: Vec<u64> = (0..5).map(|i| mdat_payload_start + i * chunk_bytes).collect();
        let moov = build_moov(1000, &offsets, chunk_samples, sample_duration, sample_size, true);

        let mut eof_file = Vec::new();
        eof_file.extend_from_slice(&ftyp);
        eof_file.extend_from_slice(&mdat);
        let moov_start = eof_file.len() as u64;
        eof_file.extend_from_slice(&moov);

        let mut cursor = Cursor::new(&eof_file);
        let manifest = build_mp4_stream_index_from_reader(
            &mut cursor,
            eof_file.len() as u64,
            "book-eof",
            0,
            "m4b",
            "etag-1",
        )
        .unwrap()
        .expect("manifest");

        assert_eq!(manifest.version, 2);
        assert_eq!(manifest.duration_us, 4_500_000_000);
        assert_eq!(manifest.codec, "aac");
        assert_eq!(manifest.sample_rate, 44100);
        assert_eq!(manifest.channels, 2);
        // Non-adjacent ftyp + EOF moov produce two distinct init ranges
        assert_eq!(manifest.init_ranges.len(), 2);
        assert_eq!(manifest.init_ranges[1].start, moov_start);

        assert_eq!(manifest.segments.len(), 3);
        assert_eq!(manifest.segments[0].start_us, 0);
        assert_eq!(manifest.segments[0].end_us, 1_800_000_000);
        assert_eq!(manifest.segments[0].ranges, vec![ByteSpan { start: mdat_payload_start, length: 2 * chunk_bytes }]);

        assert_eq!(manifest.segments[1].start_us, 1_800_000_000);
        assert_eq!(manifest.segments[1].end_us, 3_600_000_000);
        assert_eq!(
            manifest.segments[1].ranges,
            vec![ByteSpan { start: mdat_payload_start + 2 * chunk_bytes, length: 2 * chunk_bytes }]
        );

        assert_eq!(manifest.segments[2].start_us, 3_600_000_000);
        assert_eq!(manifest.segments[2].end_us, 4_500_000_000);
        assert_eq!(
            manifest.segments[2].ranges,
            vec![ByteSpan { start: mdat_payload_start + 4 * chunk_bytes, length: chunk_bytes }]
        );
        assert!(validate_manifest(&manifest, eof_file.len() as u64));
    }
}
