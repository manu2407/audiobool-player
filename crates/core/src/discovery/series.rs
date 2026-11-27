use super::models::{CatalogBook, SeriesContinuation};
use std::collections::HashSet;

/// Finds the next unread/unowned sequel in a series given the books the user already has.
pub fn find_series_continuation(
    all_catalog_books: &[CatalogBook],
    owned_or_playing_book_ids: &HashSet<String>,
) -> Vec<SeriesContinuation> {
    let mut continuations = Vec::new();

    // Group catalog books by series
    for owned_id in owned_or_playing_book_ids {
        if let Some(owned_book) = all_catalog_books.iter().find(|b| &b.id == owned_id) {
            if let Some(series) = &owned_book.series {
                let next_pos = series.position + 1;

                // Find candidate for position + 1 in the same series
                if let Some(next_book) = all_catalog_books.iter().find(|b| {
                    if let Some(s) = &b.series {
                        s.name == series.name
                            && s.position == next_pos
                            && !owned_or_playing_book_ids.contains(&b.id)
                    } else {
                        false
                    }
                }) {
                    continuations.push(SeriesContinuation {
                        series_name: series.name.clone(),
                        current_book_title: owned_book.title.clone(),
                        next_book: next_book.clone(),
                        position: next_pos,
                        total: series.total_count,
                    });
                }
            }
        }
    }

    continuations
}
