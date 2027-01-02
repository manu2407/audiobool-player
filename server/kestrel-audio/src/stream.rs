use std::io::SeekFrom;
use axum::{
    body::Body,
    extract::{Path, Query, State},
    http::{header, HeaderMap, Method, StatusCode},
    response::{IntoResponse, Response},
    Json,
};
use serde::Deserialize;
use tokio::{
    fs::File,
    io::{AsyncReadExt, AsyncSeekExt},
};
use tokio_util::io::ReaderStream;

use crate::AppState;

#[derive(Debug, Deserialize)]
pub struct StreamQuery {
    /// Zero-based track index. Omit for single-file books.
    pub track: Option<usize>,
}

/// Checks RFC 9110 `If-Range` validator against `raw_etag`, tolerating quoted or unquoted values.
pub fn if_range_allows(req_headers: &HeaderMap, raw_etag: &str) -> bool {
    match req_headers.get(header::IF_RANGE).and_then(|v| v.to_str().ok()) {
        Some(if_range) => if_range.trim().trim_matches('"') == raw_etag.trim_matches('"'),
        None => true,
    }
}

/// Builds an RFC 9110-compliant `416 Range Not Satisfiable` response carrying the
/// authoritative `Content-Range: bytes */<len>` and current `ETag`.
pub fn range_not_satisfiable(file_len: u64, quoted_etag: &str) -> Response {
    let mut headers = HeaderMap::new();
    headers.insert(header::ACCEPT_RANGES, "bytes".parse().unwrap());
    headers.insert(
        header::CONTENT_RANGE,
        format!("bytes */{file_len}").parse().unwrap(),
    );
    if let Ok(val) = quoted_etag.parse() {
        headers.insert(header::ETAG, val);
    }
    headers.insert(
        header::CACHE_CONTROL,
        "public, max-age=3600, must-revalidate".parse().unwrap(),
    );
    (StatusCode::RANGE_NOT_SATISFIABLE, headers).into_response()
}

/// Pure pass-through audio streaming:
/// - Zero transcoding -> bit-perfect original quality for m4b, m4a, mp3, opus
/// - Instant seeking -> O(1) file seek + HTTP 206 Partial Content
/// - Zero-IO `HEAD` fast path returning `Content-Length` / `Accept-Ranges` / `ETag`
/// - Predictable RAM -> bounded per-stream buffer (32 KB on low-end, 64 KB balanced, 256 KB high-end)
/// - Multi-track audiobooks -> `?track=N`, one file per HTTP request
pub async fn stream_book_audio(
    method: Method,
    State(state): State<AppState>,
    Path(id): Path<String>,
    Query(q): Query<StreamQuery>,
    req_headers: HeaderMap,
) -> Response {
    let book = match state.db.get_book(&id) {
        Ok(Some(b)) => b,
        Ok(None) => return StatusCode::NOT_FOUND.into_response(),
        Err(_) => return StatusCode::INTERNAL_SERVER_ERROR.into_response(),
    };

    let files = match state.db.get_book_files(&id) {
        Ok(f) if !f.is_empty() => f,
        Ok(_) => vec![],
        Err(_) => return StatusCode::INTERNAL_SERVER_ERROR.into_response(),
    };
    let track = q.track.unwrap_or(0);
    let (path, format) = if files.is_empty() {
        // Legacy row with no track table entry.
        (book.file_path.clone(), book.format.clone())
    } else {
        match files.get(track) {
            Some(f) => (f.path.clone(), f.format.clone()),
            None => return StatusCode::NOT_FOUND.into_response(),
        }
    };

    let meta = match tokio::fs::metadata(&path).await {
        Ok(m) => m,
        Err(_) => return StatusCode::NOT_FOUND.into_response(),
    };
    let file_len = meta.len();
    let mtime_sec = meta
        .modified()
        .ok()
        .and_then(|t| t.duration_since(std::time::UNIX_EPOCH).ok())
        .map(|d| d.as_secs() as i64)
        .unwrap_or(0);
    let mime = format_mime(&format);
    let chunk_bytes = state.config.stream_chunk_kb * 1024;
    let raw_etag = format!("{}-{}-{}-{}", book.id, track, file_len, mtime_sec);
    let etag = format!("\"{}\"", raw_etag);

    let mut headers = HeaderMap::new();
    headers.insert(header::CONTENT_TYPE, mime.parse().unwrap());
    headers.insert(header::ACCEPT_RANGES, "bytes".parse().unwrap());
    headers.insert(
        header::CACHE_CONTROL,
        "public, max-age=3600, must-revalidate".parse().unwrap(),
    );
    headers.insert(header::ETAG, etag.parse().unwrap());

    // Honor RFC 9110 If-Range so resuming clients never splice mismatched files
    let range_allowed = if_range_allows(&req_headers, &raw_etag);

    if range_allowed {
        if let Some(range_val) = req_headers.get(header::RANGE).and_then(|v| v.to_str().ok()) {
            let Some((start, end)) = parse_byte_range(range_val, file_len) else {
                return range_not_satisfiable(file_len, &etag);
            };
            let chunk_len = end - start + 1;
            headers.insert(
                header::CONTENT_RANGE,
                format!("bytes {start}-{end}/{file_len}").parse().unwrap(),
            );
            headers.insert(
                header::CONTENT_LENGTH,
                chunk_len.to_string().parse().unwrap(),
            );

            if method == Method::HEAD {
                return (StatusCode::PARTIAL_CONTENT, headers, Body::empty()).into_response();
            }

            let mut file = match File::open(&path).await {
                Ok(f) => f,
                Err(_) => return StatusCode::NOT_FOUND.into_response(),
            };
            if file.seek(SeekFrom::Start(start)).await.is_err() {
                return range_not_satisfiable(file_len, &etag);
            }

            let limited = file.take(chunk_len);
            let stream = ReaderStream::with_capacity(limited, chunk_bytes);
            return (StatusCode::PARTIAL_CONTENT, headers, Body::from_stream(stream)).into_response();
        }
    }

    headers.insert(
        header::CONTENT_LENGTH,
        file_len.to_string().parse().unwrap(),
    );
    if method == Method::HEAD {
        return (StatusCode::OK, headers, Body::empty()).into_response();
    }

    let file = match File::open(&path).await {
        Ok(f) => f,
        Err(_) => return StatusCode::NOT_FOUND.into_response(),
    };
    let stream = ReaderStream::with_capacity(file, chunk_bytes);
    (StatusCode::OK, headers, Body::from_stream(stream)).into_response()
}

fn parse_byte_range(header_val: &str, total: u64) -> Option<(u64, u64)> {
    let spec = header_val.strip_prefix("bytes=")?;
    let first_range = spec.split(',').next()?.trim();
    let (start_str, end_str) = first_range.split_once('-')?;

    if start_str.is_empty() {
        let suffix: u64 = end_str.parse().ok()?;
        let start = total.saturating_sub(suffix);
        return Some((start, total.saturating_sub(1)));
    }

    let start: u64 = start_str.parse().ok()?;
    let end: u64 = if end_str.is_empty() {
        total.saturating_sub(1)
    } else {
        end_str.parse::<u64>().ok()?.min(total.saturating_sub(1))
    };

    if start <= end && start < total {
        Some((start, end))
    } else {
        None
    }
}

fn format_mime(ext: &str) -> &'static str {
    match ext {
        "m4b" | "m4a" => "audio/mp4",
        "mp3" => "audio/mpeg",
        "opus" => "audio/ogg; codecs=opus",
        _ => "application/octet-stream",
    }
}

pub async fn stream_book_index(
    State(state): State<AppState>,
    Path(id): Path<String>,
    Query(q): Query<StreamQuery>,
    req_headers: HeaderMap,
) -> impl IntoResponse {
    let book = match state.db.get_book(&id) {
        Ok(Some(b)) => b,
        Ok(None) => return StatusCode::NOT_FOUND.into_response(),
        Err(_) => return StatusCode::INTERNAL_SERVER_ERROR.into_response(),
    };

    let files = match state.db.get_book_files(&id) {
        Ok(f) => f,
        Err(_) => return StatusCode::INTERNAL_SERVER_ERROR.into_response(),
    };
    let track = q.track.unwrap_or(0);
    let (path, format) = if files.is_empty() {
        (book.file_path.clone(), book.format.clone())
    } else {
        match files.get(track) {
            Some(f) => (f.path.clone(), f.format.clone()),
            None => return StatusCode::NOT_FOUND.into_response(),
        }
    };

    if !crate::stream_index::is_mp4_format(&format) {
        return StatusCode::NOT_FOUND.into_response();
    }

    let meta = match tokio::fs::metadata(&path).await {
        Ok(m) => m,
        Err(_) => return StatusCode::NOT_FOUND.into_response(),
    };
    let file_len = meta.len();
    let mtime_sec = meta
        .modified()
        .ok()
        .and_then(|t| t.duration_since(std::time::UNIX_EPOCH).ok())
        .map(|d| d.as_secs() as i64)
        .unwrap_or(0);
    let raw_etag = format!("{}-{}-{}-{}", book.id, track, file_len, mtime_sec);
    let quoted_etag = format!("\"{}\"", raw_etag);

    if let Some(inm) = req_headers.get(header::IF_NONE_MATCH).and_then(|v| v.to_str().ok()) {
        if inm.split(',').any(|t| t.trim() == quoted_etag || t.trim() == "*") {
            let mut headers = HeaderMap::new();
            headers.insert(header::ETAG, quoted_etag.parse().unwrap());
            headers.insert(header::CACHE_CONTROL, "public, max-age=3600".parse().unwrap());
            return (StatusCode::NOT_MODIFIED, headers).into_response();
        }
    }

    let indexes_dir = crate::stream_index::indexes_dir(&state.config.data_dir);
    let manifest = if let Some(cached) = crate::stream_index::load_valid_sidecar(
        &indexes_dir,
        &book.id,
        track,
        &raw_etag,
        file_len,
    ) {
        Some(cached)
    } else {
        let dir = indexes_dir.clone();
        let bid = book.id.clone();
        let p = std::path::PathBuf::from(path);
        let fmt = format.clone();
        let et = raw_etag.clone();
        tokio::task::spawn_blocking(move || {
            crate::stream_index::ensure_track_stream_index(&dir, &bid, track, &p, &fmt, &et, file_len)
        })
        .await
        .ok()
        .flatten()
    };

    match manifest {
        Some(index) => {
            let mut headers = HeaderMap::new();
            headers.insert(header::ETAG, quoted_etag.parse().unwrap());
            headers.insert(
                header::CACHE_CONTROL,
                "public, max-age=3600, must-revalidate".parse().unwrap(),
            );
            (headers, Json(index)).into_response()
        }
        None => StatusCode::NOT_FOUND.into_response(),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn if_range_allows_handles_quoted_unquoted_and_mismatch() {
        let mut hdrs = HeaderMap::new();
        assert!(if_range_allows(&hdrs, "book1-0-1000-1700"));

        hdrs.insert(header::IF_RANGE, "\"book1-0-1000-1700\"".parse().unwrap());
        assert!(if_range_allows(&hdrs, "book1-0-1000-1700"));

        hdrs.insert(header::IF_RANGE, "book1-0-1000-1700".parse().unwrap());
        assert!(if_range_allows(&hdrs, "book1-0-1000-1700"));

        hdrs.insert(header::IF_RANGE, "\"book1-0-999-1600\"".parse().unwrap());
        assert!(!if_range_allows(&hdrs, "book1-0-1000-1700"));
    }

    #[test]
    fn range_not_satisfiable_includes_rfc_content_range_and_etag() {
        let resp = range_not_satisfiable(12_345, "\"book1-0-12345-1700\"");
        assert_eq!(resp.status(), StatusCode::RANGE_NOT_SATISFIABLE);
        assert_eq!(resp.headers().get(header::CONTENT_RANGE).unwrap(), "bytes */12345");
        assert_eq!(resp.headers().get(header::ETAG).unwrap(), "\"book1-0-12345-1700\"");
        assert_eq!(resp.headers().get(header::ACCEPT_RANGES).unwrap(), "bytes");
    }

    #[test]
    fn parse_byte_range_validates_bounds() {
        assert_eq!(parse_byte_range("bytes=0-99", 1000), Some((0, 99)));
        assert_eq!(parse_byte_range("bytes=500-", 1000), Some((500, 999)));
        assert_eq!(parse_byte_range("bytes=1000-", 1000), None);
        assert_eq!(parse_byte_range("bytes=500-200", 1000), None);
    }
}
