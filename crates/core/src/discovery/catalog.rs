//! Creator extraction for live Discover catalogs.
//!
//! This module intentionally contains no built-in book data. Every profile is
//! derived from the catalog slice supplied by the caller (normally the live
//! LibexDB/iTunes results cached by the Android layer).

use super::models::{CatalogBook, CreatorProfile, CreatorRole};

/// Aggregates creators of one role from a dynamic catalog, ordered by how many
/// books they appear on.
pub fn extract_creators(catalog: &[CatalogBook], role: CreatorRole) -> Vec<CreatorProfile> {
    use std::collections::HashMap;

    let mut counts: HashMap<String, (usize, Option<String>, Option<String>)> = HashMap::new();

    for book in catalog {
        let name_opt = match role {
            CreatorRole::Author => Some(book.author.clone()),
            CreatorRole::Narrator => book.narrator.clone(),
        };

        if let Some(name) = name_opt {
            let name = name.trim();
            if !name.is_empty() && name != "Unknown Author" {
                let entry = counts.entry(name.to_string()).or_insert((
                    0,
                    book.cover_url.clone(),
                    Some(book.title.clone()),
                ));
                entry.0 += 1;
                if entry.1.is_none() && book.cover_url.is_some() {
                    entry.1 = book.cover_url.clone();
                }
            }
        }
    }

    let mut profiles: Vec<CreatorProfile> = counts
        .into_iter()
        .map(|(name, (count, cover, title))| CreatorProfile {
            name,
            role,
            sample_cover_url: cover,
            sample_book_title: title,
            book_count: count,
        })
        .collect();

    profiles.sort_by(|a, b| {
        b.book_count
            .cmp(&a.book_count)
            .then_with(|| a.name.cmp(&b.name))
    });
    profiles.truncate(10);
    profiles
}

pub fn get_top_narrators(catalog: &[CatalogBook]) -> Vec<CreatorProfile> {
    extract_creators(catalog, CreatorRole::Narrator)
}

pub fn get_top_authors(catalog: &[CatalogBook]) -> Vec<CreatorProfile> {
    extract_creators(catalog, CreatorRole::Author)
}
