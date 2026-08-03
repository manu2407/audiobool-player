//! Audiobook-convention custom tags shared by the per-format readers.

/// Custom tag values that the standard tag maps do not cover.
///
/// Different containers store narrator and series information in different
/// places (`TXXX:Narrator` in MP3, `----:com.apple.iTunes:NARRATOR` in M4B,
/// `NARRATOR` in Opus comments). Each format reader normalizes keys the same
/// way and fills this struct.
#[derive(Debug, Clone, Default, PartialEq, Eq)]
pub struct CustomTags {
    pub narrator: Option<String>,
    pub series: Option<String>,
    pub publisher: Option<String>,
    pub description: Option<String>,
}

impl CustomTags {
    /// Records a key/value pair if the normalized key matches the narrator,
    /// series, publisher, or description convention. The first match wins;
    /// empty values are ignored.
    pub fn record(&mut self, key: &str, value: &str) {
        if value.trim().is_empty() {
            return;
        }
        let normalized = normalize_key(key);
        if self.narrator.is_none() && matches_narrator_key(&normalized) {
            self.narrator = Some(value.to_string());
        } else if self.series.is_none() && matches_series_key(&normalized) {
            self.series = Some(value.to_string());
        } else if self.publisher.is_none() && matches_publisher_key(&normalized) {
            self.publisher = Some(value.to_string());
        } else if self.description.is_none() && matches_description_key(&normalized) {
            self.description = Some(value.to_string());
        }
    }
}

/// Normalizes a tag key for matching: lowercase, whitespace removed,
/// `----`-prefixed freeform identifiers reduced to their final component,
/// and ffmpeg's `TXXX:` frame-description prefix stripped.
///
/// Examples:
/// - `"Narrator"` → `"narrator"`
/// - `"TXXX:Narrator"` → `"narrator"` (ffmpeg writes the prefix into the
///   description)
/// - `"----:com.apple.iTunes:NARRATOR"` → `"narrator"`
/// - `"Narrated By"` → `"narratedby"`
fn normalize_key(key: &str) -> String {
    let tail = match key.rsplit_once(':') {
        Some((_, tail)) if key.starts_with("----") || key.starts_with("TXXX:") => tail,
        _ => key,
    };
    tail.chars()
        .filter(|c| !c.is_whitespace())
        .flat_map(|c| c.to_lowercase())
        .collect()
}

fn matches_narrator_key(key: &str) -> bool {
    matches!(
        key,
        "narrator" | "narrators" | "narratedby" | "narratedbyname" | "narration"
    )
}

fn matches_series_key(key: &str) -> bool {
    matches!(
        key,
        "series" | "serie" | "seriesname" | "seriestitle" | "seriestag"
    )
}

fn matches_publisher_key(key: &str) -> bool {
    matches!(
        key,
        "publisher" | "publishername" | "recordlabel" | "label" | "copyright"
    )
}

fn matches_description_key(key: &str) -> bool {
    matches!(
        key,
        "description" | "descriptions" | "synopsis" | "summary"
    )
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn matches_common_key_variants() {
        let mut tags = CustomTags::default();
        tags.record("Narrator", "A");
        tags.record("Series", "S");
        assert_eq!(tags.narrator.as_deref(), Some("A"));
        assert_eq!(tags.series.as_deref(), Some("S"));
    }

    #[test]
    fn matches_ffmpeg_txxx_prefixed_descriptions() {
        let mut tags = CustomTags::default();
        tags.record("TXXX:Narrator", "A");
        tags.record("TXXX:Series", "S");
        assert_eq!(tags.narrator.as_deref(), Some("A"));
        assert_eq!(tags.series.as_deref(), Some("S"));
    }

    #[test]
    fn matches_freeform_and_vorbis_keys() {
        let mut tags = CustomTags::default();
        tags.record("----:com.apple.iTunes:NARRATOR", "A");
        tags.record("----:com.apple.iTunes:SERIES", "S");
        assert_eq!(tags.narrator.as_deref(), Some("A"));
        assert_eq!(tags.series.as_deref(), Some("S"));

        let mut tags = CustomTags::default();
        tags.record("NARRATOR", "A");
        tags.record("narrated by", "B");
        assert_eq!(tags.narrator.as_deref(), Some("A"));
    }

    #[test]
    fn first_match_wins_and_empty_values_are_ignored() {
        let mut tags = CustomTags::default();
        tags.record("Narrator", "");
        tags.record("Narrator", "A");
        tags.record("NARRATOR", "B");
        tags.record("Series", "S");
        tags.record("SERIES", "T");
        assert_eq!(tags.narrator.as_deref(), Some("A"));
        assert_eq!(tags.series.as_deref(), Some("S"));
    }

    #[test]
    fn unrelated_keys_are_ignored() {
        let mut tags = CustomTags::default();
        tags.record("Comment", "hi");
        tags.record("Genre", "Non-Fiction");
        assert_eq!(tags, CustomTags::default());
    }
}
