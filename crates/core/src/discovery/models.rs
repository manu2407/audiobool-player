use serde::{Deserialize, Serialize};

/// Clean metadata representation for a book discovered via the Tier 1 Public Catalog Engine.
#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
pub struct CatalogBook {
    pub id: String,
    pub title: String,
    pub author: String,
    pub narrator: Option<String>,
    pub series: Option<SeriesMetadata>,
    pub genre: Option<String>,
    pub description: String,
    pub cover_url: Option<String>,
    pub duration_ms: Option<u64>,
    pub sample_audio_url: Option<String>,
    pub connected_book_ids: Vec<String>,
    /// Public catalog rating (0.0–5.0) when the live provider supplies one.
    #[serde(default)]
    pub rating: Option<f64>,
    #[serde(default)]
    pub recommendation_reason: Option<String>,
}

impl CatalogBook {
    /// Generates the canonical query string for the Tier 2 RaveBSD resolver.
    pub fn to_ravebsd_query(&self) -> String {
        let mut q = self.title.trim().to_string();
        let author = self.author.trim();
        if !author.is_empty() && !author.eq_ignore_ascii_case("unknown") {
            q.push(' ');
            q.push_str(author);
        }
        q
    }
}

/// Structured series sequencing for audiobooks.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct SeriesMetadata {
    pub name: String,
    pub position: u32,
    pub total_count: Option<u32>,
    pub next_book_id: Option<String>,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum CreatorRole {
    Author,
    Narrator,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct CreatorProfile {
    pub name: String,
    pub role: CreatorRole,
    pub sample_cover_url: Option<String>,
    pub sample_book_title: Option<String>,
    pub book_count: usize,
}

/// Next-in-series progression card.
#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
pub struct SeriesContinuation {
    pub series_name: String,
    pub current_book_title: String,
    pub next_book: CatalogBook,
    pub position: u32,
    pub total: Option<u32>,
}

/// The complete deduplicated feed payload for the Discover screen.
#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
pub struct DiscoverFeed {
    /// Flagship featured recommendations (strictly unique).
    pub hero_spotlight: Vec<CatalogBook>,
    /// Direct continuation of series the user has started.
    pub series_continuations: Vec<SeriesContinuation>,
    /// Books related by shared author, narrator, or universe.
    pub connected_reads: Vec<CatalogBook>,
    /// Curated voice artists.
    pub top_narrators: Vec<CreatorProfile>,
    /// Authors from library or spotlight.
    pub top_authors: Vec<CreatorProfile>,
}

/// Physical format of a resolved audio release from RaveBSD / Archive.org.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum ReleaseFormat {
    SingleM4bWithChapters,
    TaggedMp3Collection,
    SingleAudioFile,
    CompressedZip,
    Unknown,
}

/// Normalized audio release candidate with health & verification metrics.
#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
pub struct ResolvedRelease {
    pub release_id: String,
    pub source_name: String,
    pub raw_title: String,
    pub magnet_url: Option<String>,
    pub direct_url: Option<String>,
    pub format: ReleaseFormat,
    pub seeders: Option<u32>,
    pub size_bytes: Option<u64>,
    /// Levenshtein + token similarity match confidence (0.0 to 1.0).
    pub match_confidence: f32,
    /// Verified true when the title/creator match and the release's volume
    /// covers the requested book.
    pub verified_release: bool,
    /// Composite usability score combining confidence, seeders, format, and an
    /// omnibus bonus when the collection contains the requested volume.
    pub usability_score: f32,
    /// Volume number parsed from the release title ("Book 4", "#7", "Monsters 4").
    #[serde(default)]
    pub release_volume: Option<u32>,
    /// Volume number the catalog says this book occupies in its series.
    #[serde(default)]
    pub expected_volume: Option<u32>,
    /// True when the release explicitly names a different volume (or an
    /// omnibus range that does not contain the requested book).
    #[serde(default)]
    pub volume_mismatch: bool,
    /// True for omnibus / box-set / complete-series releases.
    #[serde(default)]
    pub collection_release: bool,
    /// True when a collection contains the requested volume. An omnibus holds
    /// nearly the whole series in one folder, so it is a first-class result.
    #[serde(default)]
    pub collection_covers: bool,
    /// First volume in an omnibus range ("Books 1-12" -> 1).
    #[serde(default)]
    pub collection_start: Option<u32>,
    /// Last volume in an omnibus range ("Books 1-12" -> 12).
    #[serde(default)]
    pub collection_end: Option<u32>,
}
