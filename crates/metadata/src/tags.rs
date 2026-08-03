//! Tag extraction combining lofty's standard tag map with the custom
//! audiobook-convention readers (narrator, series).

use lofty::file::{TaggedFile, TaggedFileExt};
use lofty::tag::ItemKey;

use crate::custom::CustomTags;
use crate::format::AudioFormat;
use crate::id3_txxx;
use crate::mp4_ilst;
use crate::vorbis_comments;
use std::path::Path;

/// The tag fields the library stores, plus whether cover art is embedded.
#[derive(Debug, Clone, Default, PartialEq, Eq)]
pub struct Tags {
    pub title: Option<String>,
    pub author: Option<String>,
    pub album: Option<String>,
    pub narrator: Option<String>,
    pub series: Option<String>,
    pub publisher: Option<String>,
    pub genre: Option<String>,
    /// Year or full release date as written in the tag (e.g. `2024` or
    /// `2024-03-01`).
    pub year: Option<String>,
    pub description: Option<String>,
    pub has_cover: bool,
}

/// Extracts tags from an already-probed [`lofty::TaggedFile`].
///
/// Standard fields (title, author, album, genre, year, description,
/// publisher-as-label) come from lofty's generic tag. Narrator, series, and
/// the audiobook-convention publisher/description come from the per-format
/// custom readers, because lofty's generic tag drops unmapped keys like
/// `TXXX:Narrator` and the iTunes freeform atoms.
///
/// Missing or empty values are reported as `None`; the caller decides on
/// fallbacks (e.g. title from the file name).
pub fn extract(tagged: &TaggedFile, path: &Path, format: AudioFormat) -> Tags {
    let mut title = None;
    let mut author = None;
    let mut album = None;
    let mut genre = None;
    let mut year = None;
    let mut description = None;
    let mut publisher = None;

    for tag in tagged.tags() {
        if title.is_none() {
            title = non_empty(tag.get_string(ItemKey::TrackTitle));
        }
        if author.is_none() {
            author = non_empty(tag.get_string(ItemKey::TrackArtist));
        }
        if author.is_none() {
            author = non_empty(tag.get_string(ItemKey::Writer));
        }
        if album.is_none() {
            album = non_empty(tag.get_string(ItemKey::AlbumTitle));
        }
        if genre.is_none() {
            genre = non_empty(tag.get_string(ItemKey::Genre));
        }
        if year.is_none() {
            year = non_empty(tag.get_string(ItemKey::Year));
        }
        if year.is_none() {
            year = non_empty(tag.get_string(ItemKey::RecordingDate));
        }
        if description.is_none() {
            description = non_empty(tag.get_string(ItemKey::Description));
        }
        if publisher.is_none() {
            publisher = non_empty(tag.get_string(ItemKey::Label));
        }
    }

    let custom = custom_tags(path, format);
    let has_cover = tagged.tags().iter().any(|tag| !tag.pictures().is_empty());

    Tags {
        title,
        author,
        album,
        narrator: custom.narrator,
        series: custom.series,
        publisher: publisher.or(custom.publisher),
        genre,
        year,
        description: description.or(custom.description),
        has_cover,
    }
}

fn custom_tags(path: &Path, format: AudioFormat) -> CustomTags {
    match format {
        AudioFormat::Mp3 => id3_txxx::narrator_and_series(&read_prefix(path, 1024 * 1024)),
        AudioFormat::M4b | AudioFormat::M4a | AudioFormat::Mp4 => {
            mp4_ilst::narrator_and_series(path)
        }
        AudioFormat::Opus => vorbis_comments::narrator_and_series(&read_prefix(path, 1024 * 1024)),
    }
}

/// Reads at most `limit` bytes from the start of a file; an empty slice on
/// failure. The ID3v2 tag and the OpusTags block both live near the start.
fn read_prefix(path: &Path, limit: usize) -> Vec<u8> {
    use std::io::Read;
    let Ok(file) = std::fs::File::open(path) else {
        return Vec::new();
    };
    let mut bytes = Vec::with_capacity(limit);
    let _ = file.take(limit as u64).read_to_end(&mut bytes);
    bytes
}

fn non_empty(value: Option<&str>) -> Option<String> {
    value
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .map(str::to_string)
}

/// Convenience: probes a file with lofty and extracts standard tags.
///
/// Used by tests and by callers that only need tag-level information.
pub fn probe(path: &Path) -> Result<TaggedFile, lofty::error::LoftyError> {
    lofty::read_from_path(path)
}
#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn ignores_whitespace_only_values() {
        assert_eq!(non_empty(Some("   ")), None);
        assert_eq!(
            non_empty(Some("  Ada Author ")),
            Some("Ada Author".to_string())
        );
        assert_eq!(non_empty(None), None);
    }
}
