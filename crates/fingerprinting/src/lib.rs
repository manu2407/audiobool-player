//! Content fingerprinting for audiobook files.
//!
//! A fingerprint is the BLAKE3 hex digest of a file's size plus its head and
//! tail bytes. It is the stable identity the library uses to detect duplicate
//! files and to key book records (the scanner publishes `book_id ==
//! fingerprint`).
//!
//! Hashing only the first and last MiB keeps scanning fast: audiobooks are
//! typically hundreds of MiB, and a full-file hash would re-read every byte of
//! every new file. Two files that differ only in the middle of the stream
//! (while sharing size, head, and tail) are treated as the same book, which is
//! the intended trade-off for an identity key.
//!
//! Format & stability
//! ------------------
//! Framing: a u64 little-endian file-size prefix, then HEAD_BYTES (1 MiB) of
//! head bytes and TAIL_BYTES (128 KiB) of tail bytes. Files with size at or
//! under HEAD_BYTES + TAIL_BYTES are hashed whole (head and tail overlap).
//! Output: BLAKE3 rendered as a 64-character lowercase hex string through the
//! `Fingerprint` newtype. Collision window: files differing only in the unread
//! middle collide by design — this is the intended trade-off for an identity
//! key. Changing HEAD_BYTES/TAIL_BYTES, endianness, or the size prefix changes
//! every fingerprint, hence every `book_id` (the scanner sets `book_id ==
//! fingerprint`); no migration happens automatically. Versioning: currently
//! unversioned (implicit v1). Any future format change needs a migration plan
//! (re-fingerprint or an alias map in the db); do not alter the algorithm
//! here.

use std::fs::File;
use std::io::{self, Read, Seek, SeekFrom};
use std::path::Path;

use thiserror::Error;

/// Read buffer size used while hashing. 128 KiB is large enough that the hash
/// loop stays on the fast path without allocating much memory.
const READ_BUFFER_SIZE: usize = 128 * 1024;

/// Bytes hashed from the start of every file (1 MiB).
const HEAD_BYTES: u64 = 1024 * 1024;

/// Bytes hashed from the end of every file (128 KiB).
const TAIL_BYTES: u64 = 128 * 1024;

/// Errors returned by the fingerprinting module.
#[derive(Debug, Error)]
pub enum FingerprintError {
    #[error("failed to open {path}: {source}")]
    Open {
        path: String,
        #[source]
        source: io::Error,
    },

    #[error("failed to read {path}: {source}")]
    Read {
        path: String,
        #[source]
        source: io::Error,
    },

    #[error("failed to seek {path}: {source}")]
    Seek {
        path: String,
        #[source]
        source: io::Error,
    },
}

/// A content fingerprint: BLAKE3 hex digest of size + head + tail bytes.
///
/// Wrapping the raw hex string gives compile-time distinction from ordinary
/// paths and titles. It compares, hashes, and displays like a string, and
/// converts back to one without allocation surprises.
#[derive(Debug, Clone, PartialEq, Eq, Hash, PartialOrd, Ord)]
pub struct Fingerprint(String);

impl Fingerprint {
    /// Returns the underlying lowercase hex string.
    pub fn as_str(&self) -> &str {
        &self.0
    }
}

impl AsRef<str> for Fingerprint {
    fn as_ref(&self) -> &str {
        &self.0
    }
}

impl AsRef<[u8]> for Fingerprint {
    fn as_ref(&self) -> &[u8] {
        self.0.as_bytes()
    }
}

impl std::ops::Deref for Fingerprint {
    type Target = str;
    fn deref(&self) -> &str {
        &self.0
    }
}

impl std::fmt::Display for Fingerprint {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        f.write_str(&self.0)
    }
}

impl From<Fingerprint> for String {
    fn from(fp: Fingerprint) -> Self {
        fp.0
    }
}

/// Fingerprint of a byte slice, returned as a lowercase 64-character hex digest.
pub fn fingerprint_bytes(bytes: &[u8]) -> Fingerprint {
    Fingerprint(blake3::hash(bytes).to_hex().to_string())
}

/// Fingerprint of a file's size plus head and tail bytes, returned as a
/// lowercase 64-character hex digest.
///
/// # Errors
///
/// Returns [`FingerprintError`] if the file cannot be opened, read, or seeked.
pub fn fingerprint_file(path: &Path) -> Result<Fingerprint, FingerprintError> {
    let path_str = path.to_string_lossy().into_owned();
    let mut file = File::open(path).map_err(|source| FingerprintError::Open {
        path: path_str.clone(),
        source,
    })?;

    let size = file
        .metadata()
        .map_err(|source| FingerprintError::Read {
            path: path_str.clone(),
            source,
        })?
        .len();

    let mut hasher = blake3::Hasher::new();
    hasher.update(&size.to_le_bytes());
    let mut buffer = vec![0u8; READ_BUFFER_SIZE];

    if size <= HEAD_BYTES + TAIL_BYTES {
        // Small file: hash everything (head and tail overlap).
        loop {
            let read = file
                .read(&mut buffer)
                .map_err(|source| FingerprintError::Read {
                    path: path_str.clone(),
                    source,
                })?;
            if read == 0 {
                break;
            }
            hasher.update(&buffer[..read]);
        }
    } else {
        // Large file: hash the head, then seek to the tail.
        read_up_to(&mut file, &mut hasher, &mut buffer, HEAD_BYTES, &path_str)?;
        file.seek(SeekFrom::Start(size - TAIL_BYTES))
            .map_err(|source| FingerprintError::Seek {
                path: path_str.clone(),
                source,
            })?;
        read_up_to(&mut file, &mut hasher, &mut buffer, TAIL_BYTES, &path_str)?;
    }

    Ok(Fingerprint(hasher.finalize().to_hex().to_string()))
}

/// Reads and hashes exactly `want` bytes from the current position, or fewer
/// if the stream ends first.
fn read_up_to(
    file: &mut File,
    hasher: &mut blake3::Hasher,
    buffer: &mut [u8],
    mut want: u64,
    path: &str,
) -> Result<(), FingerprintError> {
    while want > 0 {
        let chunk = (buffer.len() as u64).min(want) as usize;
        let read = file
            .read(&mut buffer[..chunk])
            .map_err(|source| FingerprintError::Read {
                path: path.to_string(),
                source,
            })?;
        if read == 0 {
            break;
        }
        hasher.update(&buffer[..read]);
        want -= read as u64;
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::ops::Deref;

    #[test]
    fn same_bytes_produce_same_fingerprint() {
        let a = fingerprint_bytes(b"the quick brown fox");
        let b = fingerprint_bytes(b"the quick brown fox");
        assert_eq!(a, b);
    }

    #[test]
    fn different_bytes_produce_different_fingerprints() {
        let a = fingerprint_bytes(b"the quick brown fox");
        let b = fingerprint_bytes(b"the quick brown fox.");
        assert_ne!(a, b);
    }

    #[test]
    fn fingerprint_is_lowercase_hex_of_expected_length() {
        let digest = fingerprint_bytes(b"x");
        assert_eq!(digest.as_str().len(), 64);
        assert!(digest.as_str().chars().all(|c| c.is_ascii_hexdigit()));
        assert!(digest.as_str().chars().all(|c| !c.is_ascii_uppercase()));
    }

    #[test]
    fn fingerprint_newtype_behaves_like_a_string() {
        let fp = fingerprint_bytes(b"x");
        assert_eq!(fp.as_str(), fingerprint_bytes(b"x").as_str());
        assert_ne!(fp, fingerprint_bytes(b"y"));
        assert_eq!(format!("{fp}"), fp.as_str());
        assert_eq!(String::from(fp.clone()), fp.as_str());
        assert_eq!(fp.deref(), fp.as_str());
        assert_eq!(fp.len(), 64);
    }

    #[test]
    fn file_fingerprint_matches_scheme() {
        let dir = temp_dir("fingerprint");
        let path = dir.path().join("sample.bin");
        std::fs::write(&path, b"file contents").unwrap();

        let mut expected_bytes = b"file contents".len().to_le_bytes().to_vec();
        expected_bytes.extend_from_slice(b"file contents");
        let expected = fingerprint_bytes(&expected_bytes);
        assert_eq!(fingerprint_file(&path).unwrap(), expected);
    }

    #[test]
    fn large_files_only_hash_head_and_tail() {
        let dir = temp_dir("fingerprint");

        let make = |middle: u8| {
            let path = dir.path().join(format!("large-{middle}.bin"));
            let mut content = vec![middle; 4 * 1024 * 1024 + 256 * 1024];
            // Distinct middles, identical head and tail regions.
            content[..1024 * 1024].fill(1);
            let tail_start = content.len() - 128 * 1024;
            content[tail_start..].fill(2);
            content[1024 * 1024..tail_start].fill(middle);
            std::fs::write(&path, &content).unwrap();
            path
        };

        // Same size/head/tail but different middle bytes -> same fingerprint
        // (documented trade-off of the partial scheme).
        let a = fingerprint_file(&make(0)).unwrap();
        let b = fingerprint_file(&make(9)).unwrap();
        assert_eq!(a, b);

        // Different size -> different fingerprint.
        let small = dir.path().join("small.bin");
        std::fs::write(&small, vec![3u8; 1024 * 1024]).unwrap();
        assert_ne!(fingerprint_file(&small).unwrap(), a);
    }

    #[test]
    fn missing_file_returns_error() {
        let err = fingerprint_file(Path::new("/nonexistent/nope.bin")).unwrap_err();
        assert!(err.to_string().contains("failed to open"));
    }

    /// Minimal test temp dir: created under the system temp dir and removed on
    /// drop. Kept dependency-free on purpose (see PR notes).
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
            "shrovia-test-{tag}-{}-{}",
            std::process::id(),
            COUNTER.fetch_add(1, std::sync::atomic::Ordering::Relaxed)
        );
        let path = std::env::temp_dir().join(unique);
        std::fs::create_dir_all(&path).unwrap();
        TempDir { path }
    }
}
