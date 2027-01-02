//! Audio metadata parsing for the supported audiobook formats.
//!
//! This crate owns tag extraction, duration probing, and cover-art caching
//! for MP3, M4B, M4A, MP4 audio, and Opus files. It is pure parsing: it never
//! touches the database and has no knowledge of the library scanner.

pub mod chapters;
pub mod cover;
pub mod custom;
pub mod duration;
pub mod embedded;
pub mod format;
pub mod id3_txxx;
pub(crate) mod mp4_chpl;
pub mod mp4_ilst;
pub(crate) mod mp4_track;
pub mod parse;
pub mod tags;
pub mod vorbis_comments;
pub mod waveform;

pub use chapters::{resolve_chapters, ParsedChapter};
pub use format::AudioFormat;
pub use parse::{parse_file, MetadataError, ParsedMetadata};
