//! Cover-art extraction to a cache directory.

use std::fs;
use std::path::{Path, PathBuf};

use lofty::picture::{MimeType, Picture};

/// Writes one cover picture into `cache_dir` as `<fingerprint>.<ext>`.
///
/// The file name is derived from the content fingerprint so identical covers
/// are written once, and the same fingerprint always maps to the same file.
/// The cache is write-once: if the target already exists it is returned
/// without re-writing, so artwork is never decoded twice for a cached book.
/// Returns `None` (without failing the scan) when the picture is empty or the
/// write fails.
pub fn write_cover(cache_dir: &Path, fingerprint: &str, picture: &Picture) -> Option<PathBuf> {
    let data = picture.data();
    if data.is_empty() {
        return None;
    }
    let extension = extension_for_mime(picture.mime_type().map(MimeType::as_str), data);
    let target = cache_dir.join(format!("{fingerprint}.{extension}"));

    if target.is_file() {
        return Some(target);
    }
    fs::create_dir_all(cache_dir).ok()?;
    fs::write(&target, data).ok()?;
    Some(target)
}

fn extension_for_mime(mime: Option<&str>, data: &[u8]) -> &'static str {
    if let Some(m) = mime {
        match m {
            "image/jpeg" => return "jpg",
            "image/png" => return "png",
            "image/webp" => return "webp",
            "image/gif" => return "gif",
            "image/bmp" => return "bmp",
            "image/tiff" => return "tiff",
            _ => {}
        }
    }
    if data.starts_with(&[0xFF, 0xD8, 0xFF]) {
        "jpg"
    } else if data.starts_with(&[0x89, b'P', b'N', b'G']) {
        "png"
    } else if data.len() >= 12 && &data[0..4] == b"RIFF" && &data[8..12] == b"WEBP" {
        "webp"
    } else if data.starts_with(b"GIF87a") || data.starts_with(b"GIF89a") {
        "gif"
    } else {
        "jpg"
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn writes_cover_and_derives_extension_from_mime() {
        let dir = temp_dir("cover");
        let picture = Picture::unchecked(vec![1, 2, 3]).build();
        let path = write_cover(dir.path(), "abc123", &picture).unwrap();
        assert_eq!(path.file_name().unwrap().to_str().unwrap(), "abc123.jpg");
        assert_eq!(fs::read(&path).unwrap(), vec![1, 2, 3]);
    }

    #[test]
    fn jpeg_mime_gets_jpg_extension() {
        let dir = temp_dir("cover");
        let picture = Picture::unchecked(vec![9])
            .mime_type(MimeType::Jpeg)
            .build();
        let path = write_cover(dir.path(), "fp", &picture).unwrap();
        assert_eq!(path.file_name().unwrap().to_str().unwrap(), "fp.jpg");
    }

    #[test]
    fn empty_picture_returns_none() {
        let dir = temp_dir("cover");
        let picture = Picture::unchecked(vec![]).mime_type(MimeType::Png).build();
        assert!(write_cover(dir.path(), "fp", &picture).is_none());
    }

    #[test]
    fn unwritable_cache_dir_returns_none() {
        let picture = Picture::unchecked(vec![1])
            .mime_type(MimeType::Jpeg)
            .build();
        // A file in the way of the cache directory makes create_dir_all fail.
        let dir = temp_dir("cover");
        let blocker = dir.path().join("blocker");
        fs::write(&blocker, b"x").unwrap();
        assert!(write_cover(&blocker.join("nested"), "fp", &picture).is_none());
    }

    pub(super) struct TempDir {
        path: std::path::PathBuf,
    }

    impl TempDir {
        pub(super) fn path(&self) -> &std::path::Path {
            &self.path
        }
    }

    impl Drop for TempDir {
        fn drop(&mut self) {
            let _ = std::fs::remove_dir_all(&self.path);
        }
    }

    pub(super) fn temp_dir(tag: &str) -> TempDir {
        static COUNTER: std::sync::atomic::AtomicU64 = std::sync::atomic::AtomicU64::new(0);
        let unique = format!(
            "audiobool-test-{tag}-{}-{}",
            std::process::id(),
            COUNTER.fetch_add(1, std::sync::atomic::Ordering::Relaxed)
        );
        let path = std::env::temp_dir().join(unique);
        std::fs::create_dir_all(&path).unwrap();
        TempDir { path }
    }
}
