use super::models::{CatalogBook, CreatorProfile, DiscoverFeed};
use super::series::find_series_continuation;
use std::collections::HashSet;

/// Composes a rich Discover feed where no book is repeated across any shelf
/// and books already owned in the user's library are strictly excluded from recommendations.
#[allow(clippy::too_many_arguments)]
pub fn compose_deduplicated_feed(
    catalog: &[CatalogBook],
    top_narrators: Vec<CreatorProfile>,
    top_authors: Vec<CreatorProfile>,
    current_playing_id: Option<&str>,
    user_saved_ids: &HashSet<String>,
    owned_ids: &HashSet<String>,
    library_authors: &[String],
    library_narrators: &[String],
    dismissed_ids: &HashSet<String>,
    listened_ids: &HashSet<String>,
) -> DiscoverFeed {
    let mut seen_ids = HashSet::new();

    // 1. Exclude currently playing book
    if let Some(playing_id) = current_playing_id {
        seen_ids.insert(playing_id.to_string());
    }

    // 2. Exclude all books already owned in the user's library
    seen_ids.extend(owned_ids.iter().cloned());

    // 3. Exclude user's saved wishlist books from suggestions
    seen_ids.extend(user_saved_ids.iter().cloned());

    // 4. Exclude books dismissed ("Don't Recommend Again" / "Hide")
    seen_ids.extend(dismissed_ids.iter().cloned());

    // 5. Exclude books marked as already listened externally
    seen_ids.extend(listened_ids.iter().cloned());

    // 6. Compute Series Continuations (Direct sequels to what user owns, plays, or finished)
    let mut full_owned_ids = owned_ids.clone();
    if let Some(playing_id) = current_playing_id {
        full_owned_ids.insert(playing_id.to_string());
    }
    // Treating listened books as completed allows the engine to recommend the NEXT sequel!
    full_owned_ids.extend(listened_ids.iter().cloned());

    let raw_continuations = find_series_continuation(catalog, &full_owned_ids);
    let mut series_continuations = Vec::new();

    for cont in raw_continuations {
        if !seen_ids.contains(&cont.next_book.id) {
            seen_ids.insert(cont.next_book.id.clone());
            series_continuations.push(cont);
        }
    }

    // 7. Hero Spotlight: Intelligent Affinity Scoring Algorithm
    // Evaluates every unowned candidate book based on:
    // - Author affinity (+50 if author is in user's library)
    // - Narrator affinity (+35 if narrator is in user's library)
    // - Series expansion (+25 if part of an acclaimed series)
    // - Interactive preview (+15 if sample audio preview exists)
    let mut candidate_heroes: Vec<(&CatalogBook, i32)> = catalog
        .iter()
        .filter(|b| !seen_ids.contains(&b.id))
        .map(|b| {
            let mut score = 0i32;
            if library_authors
                .iter()
                .any(|a| a.eq_ignore_ascii_case(&b.author))
            {
                score += 50;
            }
            if let Some(narrator) = &b.narrator {
                if library_narrators
                    .iter()
                    .any(|n| n.eq_ignore_ascii_case(narrator))
                {
                    score += 35;
                }
            }
            if b.series.is_some() {
                score += 25;
            }
            if b.sample_audio_url.is_some() {
                score += 15;
            }
            (b, score)
        })
        .collect();

    // Sort descending by calculated affinity score
    candidate_heroes.sort_by_key(|b| std::cmp::Reverse(b.1));

    let mut hero_spotlight = Vec::new();
    for (book, _) in candidate_heroes {
        seen_ids.insert(book.id.clone());
        let mut hero_book = book.clone();
        if hero_book.recommendation_reason.is_none() {
            if library_authors
                .iter()
                .any(|a| a.eq_ignore_ascii_case(&hero_book.author))
            {
                hero_book.recommendation_reason =
                    Some(format!("Author in your library ({})", hero_book.author));
            } else if let Some(narrator) = &hero_book.narrator {
                if library_narrators
                    .iter()
                    .any(|n| n.eq_ignore_ascii_case(narrator))
                {
                    hero_book.recommendation_reason = Some(format!("Voiced by {}", narrator));
                }
            }
        }
        hero_spotlight.push(hero_book);
        if hero_spotlight.len() >= 3 {
            break;
        }
    }

    // 8. Connected Reads: Broad affinity matching across the entire library & catalog
    let anchor_book = current_playing_id
        .and_then(|id| catalog.iter().find(|b| b.id == id))
        .or_else(|| hero_spotlight.first());

    let mut connected_reads = Vec::new();

    // Pass 1: Books matching library authors, narrators, or anchor connections
    for book in catalog {
        if !seen_ids.contains(&book.id) {
            let mut reason: Option<String> = None;

            if let Some(anchor) = anchor_book {
                if anchor.connected_book_ids.contains(&book.id) {
                    reason = Some(format!("Because you liked {}", anchor.title));
                } else if anchor.series.is_some()
                    && book.series.as_ref().map(|s| &s.name)
                        == anchor.series.as_ref().map(|s| &s.name)
                {
                    reason = Some(format!(
                        "From the {} universe",
                        anchor.series.as_ref().unwrap().name
                    ));
                } else if book.author.eq_ignore_ascii_case(&anchor.author) {
                    reason = Some(format!("More from {}", book.author));
                } else if anchor.narrator.is_some() && book.narrator == anchor.narrator {
                    reason = Some(format!(
                        "Voiced by {}",
                        book.narrator.as_deref().unwrap_or("same narrator")
                    ));
                }
            }

            if reason.is_none() {
                if let Some(author) = library_authors
                    .iter()
                    .find(|a| a.eq_ignore_ascii_case(&book.author))
                {
                    reason = Some(format!("Author in your library ({})", author));
                } else if let Some(narrator) = book.narrator.as_ref().and_then(|n| {
                    library_narrators
                        .iter()
                        .find(|ln| ln.eq_ignore_ascii_case(n))
                }) {
                    reason = Some(format!("Voiced by {}", narrator));
                }
            }

            if let Some(r) = reason {
                seen_ids.insert(book.id.clone());
                let mut matched_book = book.clone();
                matched_book.recommendation_reason = Some(r);
                connected_reads.push(matched_book);
                if connected_reads.len() >= 10 {
                    break;
                }
            }
        }
    }

    // Pass 2: Fill remaining shelf slots with diverse unowned catalog titles
    if connected_reads.len() < 8 {
        for book in catalog {
            if !seen_ids.contains(&book.id) {
                seen_ids.insert(book.id.clone());
                let mut matched_book = book.clone();
                let reason = matched_book
                    .genre
                    .as_ref()
                    .map(|g| format!("Top pick in {}", g))
                    .unwrap_or_else(|| "Acclaimed listen".to_string());
                matched_book.recommendation_reason = Some(reason);
                connected_reads.push(matched_book);
                if connected_reads.len() >= 10 {
                    break;
                }
            }
        }
    }

    DiscoverFeed {
        hero_spotlight,
        series_continuations,
        connected_reads,
        top_narrators,
        top_authors,
    }
}
