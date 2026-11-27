pub mod catalog;
pub mod dedup;
pub mod fuzzy;
pub mod models;
pub mod series;

pub use catalog::{extract_creators, get_top_authors, get_top_narrators};
pub use dedup::compose_deduplicated_feed;
pub use fuzzy::{
    clean_release_title, detect_format, levenshtein_distance, levenshtein_similarity,
    score_candidate_release,
};
pub use models::{
    CatalogBook, CreatorProfile, CreatorRole, DiscoverFeed, ReleaseFormat, ResolvedRelease,
    SeriesContinuation, SeriesMetadata,
};
pub use series::find_series_continuation;

use std::collections::HashSet;

/// High-level entry point to build a clean, deduplicated Discover feed.
pub fn generate_discover_feed(
    current_playing_id: Option<&str>,
    user_saved_ids: &[String],
) -> DiscoverFeed {
    generate_dynamic_discover_feed(
        &[],
        &[],
        &[],
        &[],
        current_playing_id,
        user_saved_ids,
        &[],
        &[],
        None,
    )
}

/// Builds a clean, deduplicated Discover feed from a caller-supplied catalog.
///
/// The catalog is always dynamic: live API results, a SQLite cache, or a test
/// fixture. There is no built-in fallback catalog — when no catalog is supplied
/// the resulting feed is empty and the UI is responsible for showing an honest
/// empty/offline state.
#[allow(clippy::too_many_arguments)]
pub fn generate_dynamic_discover_feed(
    library_authors: &[String],
    library_narrators: &[String],
    _library_series: &[String],
    library_owned_titles: &[String],
    current_playing_id: Option<&str>,
    user_saved_ids: &[String],
    dismissed_ids: &[String],
    listened_ids: &[String],
    catalog_override: Option<Vec<CatalogBook>>,
) -> DiscoverFeed {
    let catalog = catalog_override.unwrap_or_default();
    let saved_set: HashSet<String> = user_saved_ids.iter().cloned().collect();
    let dismissed_set: HashSet<String> = dismissed_ids.iter().cloned().collect();
    let listened_set: HashSet<String> = listened_ids.iter().cloned().collect();

    let has_library = !library_authors.is_empty()
        || !library_narrators.is_empty()
        || !library_owned_titles.is_empty();

    let (top_narrators, top_authors) = if has_library {
        // Build creator profiles based on the user's actual library
        let mut narrators = catalog::extract_creators(&catalog, CreatorRole::Narrator);
        // Prioritize narrators in the user's library
        narrators.sort_by(|a, b| {
            let a_in = library_narrators
                .iter()
                .any(|n| n.eq_ignore_ascii_case(&a.name));
            let b_in = library_narrators
                .iter()
                .any(|n| n.eq_ignore_ascii_case(&b.name));
            b_in.cmp(&a_in)
                .then_with(|| b.book_count.cmp(&a.book_count))
        });

        let mut authors = catalog::extract_creators(&catalog, CreatorRole::Author);
        // Prioritize authors in the user's library
        authors.sort_by(|a, b| {
            let a_in = library_authors
                .iter()
                .any(|n| n.eq_ignore_ascii_case(&a.name));
            let b_in = library_authors
                .iter()
                .any(|n| n.eq_ignore_ascii_case(&b.name));
            b_in.cmp(&a_in)
                .then_with(|| b.book_count.cmp(&a.book_count))
        });

        (narrators, authors)
    } else {
        (
            catalog::get_top_narrators(&catalog),
            catalog::get_top_authors(&catalog),
        )
    };

    // If the user has series in their library, find sequels in the catalog
    let mut owned_ids: HashSet<String> = current_playing_id
        .map(|id| std::iter::once(id.to_string()).collect())
        .unwrap_or_default();
    owned_ids.extend(library_owned_titles.iter().cloned());

    // Also match library books by title into catalog book ids to compute sequels accurately
    for book in &catalog {
        if library_owned_titles
            .iter()
            .any(|t| t.eq_ignore_ascii_case(&book.title))
        {
            owned_ids.insert(book.id.clone());
        }
    }

    compose_deduplicated_feed(
        &catalog,
        top_narrators,
        top_authors,
        current_playing_id,
        &saved_set,
        &owned_ids,
        library_authors,
        library_narrators,
        &dismissed_set,
        &listened_set,
    )
}

/// JSON serialized entry point for JNI and IPC bridges.
pub fn generate_discover_feed_json(
    current_playing_id: Option<&str>,
    user_saved_ids: &[String],
) -> Result<String, String> {
    let feed = generate_discover_feed(current_playing_id, user_saved_ids);
    serde_json::to_string(&feed).map_err(|e| format!("Failed to serialize DiscoverFeed: {e}"))
}
