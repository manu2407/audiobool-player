use shrovia_core::discovery::*;
use std::collections::HashSet;

/// A test-only catalog. No production seed data lives in the Rust crate.
fn fixture_catalog() -> Vec<CatalogBook> {
    let series = |id: &str, title: &str, position: u32| CatalogBook {
        id: id.to_string(),
        title: title.to_string(),
        author: "Fixture Author".to_string(),
        narrator: Some("Fixture Narrator".to_string()),
        series: Some(SeriesMetadata {
            name: "Fixture Saga".to_string(),
            position,
            total_count: Some(3),
            next_book_id: None,
        }),
        genre: Some("Epic Fantasy".to_string()),
        description: "A fixture book used to test dynamic feed composition.".to_string(),
        cover_url: Some(format!("https://example.test/{id}.jpg")),
        duration_ms: Some(36_000_000),
        sample_audio_url: None,
        connected_book_ids: vec![],
        rating: Some(4.5),
        recommendation_reason: None,
    };

    vec![
        series("fixture-1", "Fixture Book One", 1),
        series("fixture-2", "Fixture Book Two", 2),
        series("fixture-3", "Fixture Book Three", 3),
        CatalogBook {
            id: "fixture-side".to_string(),
            title: "Fixture Side Story".to_string(),
            author: "Fixture Author".to_string(),
            narrator: Some("Another Narrator".to_string()),
            series: None,
            genre: Some("Mystery".to_string()),
            description: "Same author, different narrator.".to_string(),
            cover_url: None,
            duration_ms: None,
            sample_audio_url: None,
            connected_book_ids: vec!["fixture-1".to_string()],
            rating: Some(4.2),
            recommendation_reason: None,
        },
        CatalogBook {
            id: "fixture-other".to_string(),
            title: "Unrelated Fixture".to_string(),
            author: "Different Author".to_string(),
            narrator: Some("Different Narrator".to_string()),
            series: None,
            genre: Some("Science".to_string()),
            description: "Unrelated to the library.".to_string(),
            cover_url: None,
            duration_ms: None,
            sample_audio_url: None,
            connected_book_ids: vec![],
            rating: None,
            recommendation_reason: None,
        },
        CatalogBook {
            id: "fixture-extra-1".to_string(),
            title: "Fixture Bonus One".to_string(),
            author: "Fixture Author".to_string(),
            narrator: Some("Fixture Narrator".to_string()),
            series: None,
            genre: Some("Adventure".to_string()),
            description: "Another fixture book for the connected shelf.".to_string(),
            cover_url: None,
            duration_ms: None,
            sample_audio_url: None,
            connected_book_ids: vec![],
            rating: Some(4.1),
            recommendation_reason: None,
        },
        CatalogBook {
            id: "fixture-extra-2".to_string(),
            title: "Fixture Bonus Two".to_string(),
            author: "Another Fixture Author".to_string(),
            narrator: Some("Fixture Narrator".to_string()),
            series: None,
            genre: Some("Adventure".to_string()),
            description: "Narrated by the same fixture narrator.".to_string(),
            cover_url: None,
            duration_ms: None,
            sample_audio_url: None,
            connected_book_ids: vec![],
            rating: Some(4.0),
            recommendation_reason: None,
        },
    ]
}

fn dynamic_feed(
    catalog: Option<Vec<CatalogBook>>,
    current: Option<&str>,
    saved: &[String],
    dismissed: &[String],
    listened: &[String],
) -> DiscoverFeed {
    generate_dynamic_discover_feed(
        &["Fixture Author".to_string()],
        &["Fixture Narrator".to_string()],
        &["Fixture Saga".to_string()],
        &["Fixture Book One".to_string()],
        current,
        saved,
        dismissed,
        listened,
        catalog,
    )
}

#[test]
fn empty_catalog_never_produces_seed_books() {
    // The legacy no-argument entry point must be honest: no catalog means no
    // books, never a built-in "curated" list.
    let feed = generate_discover_feed(None, &[]);
    assert!(feed.hero_spotlight.is_empty());
    assert!(feed.connected_reads.is_empty());
    assert!(feed.series_continuations.is_empty());
    assert!(feed.top_narrators.is_empty());
    assert!(feed.top_authors.is_empty());

    // Explicit None behaves the same way.
    let feed_none = dynamic_feed(None, None, &[], &[], &[]);
    assert!(feed_none.hero_spotlight.is_empty());
    assert!(feed_none.connected_reads.is_empty());
}

#[test]
fn feed_deduplication_guarantee_with_fixture() {
    let saved = vec!["fixture-2".to_string()];
    let feed = dynamic_feed(Some(fixture_catalog()), Some("fixture-1"), &saved, &[], &[]);

    let hero_ids: HashSet<_> = feed.hero_spotlight.iter().map(|b| &b.id).collect();
    let connected_ids: HashSet<_> = feed.connected_reads.iter().map(|b| &b.id).collect();
    let series_ids: HashSet<_> = feed
        .series_continuations
        .iter()
        .map(|c| &c.next_book.id)
        .collect();

    assert!(!hero_ids.is_empty(), "Hero spotlight must not be empty");
    assert!(
        !connected_ids.is_empty(),
        "Connected reads must not be empty"
    );
    assert!(
        hero_ids.is_disjoint(&connected_ids),
        "Hero and Connected overlap!"
    );
    assert!(
        hero_ids.is_disjoint(&series_ids),
        "Hero and Series overlap!"
    );
    assert!(
        connected_ids.is_disjoint(&series_ids),
        "Connected and Series overlap!"
    );

    let all_feed_ids: HashSet<_> = feed
        .hero_spotlight
        .iter()
        .map(|b| &b.id)
        .chain(feed.connected_reads.iter().map(|b| &b.id))
        .chain(feed.series_continuations.iter().map(|c| &c.next_book.id))
        .collect();

    assert!(!all_feed_ids.contains(&"fixture-1".to_string()));
    assert!(!all_feed_ids.contains(&"fixture-2".to_string()));
}

#[test]
fn series_progression_uses_the_supplied_catalog() {
    let feed = dynamic_feed(Some(fixture_catalog()), Some("fixture-1"), &[], &[], &[]);

    let cont = feed
        .series_continuations
        .iter()
        .find(|c| c.series_name == "Fixture Saga")
        .expect("Series continuation should be populated");
    assert_eq!(cont.current_book_title, "Fixture Book One");
    assert_eq!(cont.next_book.id, "fixture-2");
    assert_eq!(cont.next_book.title, "Fixture Book Two");
    assert_eq!(cont.position, 2);
    assert_eq!(cont.total, Some(3));
}

#[test]
fn dismissed_and_listened_books_are_suppressed_and_series_advances() {
    let feed = dynamic_feed(
        Some(fixture_catalog()),
        Some("fixture-1"),
        &[],
        &[],
        &["fixture-2".to_string()],
    );

    let all_feed_ids: HashSet<String> = feed
        .hero_spotlight
        .iter()
        .map(|b| b.id.clone())
        .chain(feed.connected_reads.iter().map(|b| b.id.clone()))
        .chain(
            feed.series_continuations
                .iter()
                .map(|c| c.next_book.id.clone()),
        )
        .collect();

    assert!(!all_feed_ids.contains("fixture-2"));
    let advanced = feed
        .series_continuations
        .iter()
        .find(|c| c.series_name == "Fixture Saga")
        .expect("Continuation should exist");
    assert_eq!(advanced.next_book.id, "fixture-3");
    assert_eq!(advanced.position, 3);

    let dismissed = dynamic_feed(
        Some(fixture_catalog()),
        None,
        &[],
        &["fixture-side".to_string()],
        &[],
    );
    let dismissed_ids: HashSet<String> = dismissed
        .hero_spotlight
        .iter()
        .map(|b| b.id.clone())
        .chain(dismissed.connected_reads.iter().map(|b| b.id.clone()))
        .chain(
            dismissed
                .series_continuations
                .iter()
                .map(|c| c.next_book.id.clone()),
        )
        .collect();
    assert!(!dismissed_ids.contains("fixture-side"));
}

#[test]
fn connected_reads_carry_recommendation_reasons() {
    let feed = dynamic_feed(Some(fixture_catalog()), Some("fixture-1"), &[], &[], &[]);

    assert!(!feed.connected_reads.is_empty());
    for book in &feed.connected_reads {
        assert!(
            book.recommendation_reason.is_some(),
            "Recommendation reason must be populated for {}",
            book.title
        );
    }
}

#[test]
fn json_serialization_for_bridges() {
    let feed = dynamic_feed(Some(fixture_catalog()), Some("fixture-1"), &[], &[], &[]);
    let json = serde_json::to_string(&feed).expect("DiscoverFeed must serialize");
    assert!(json.contains("hero_spotlight"));
    assert!(json.contains("series_continuations"));
    assert!(json.contains("connected_reads"));
    assert!(json.contains("top_narrators"));
    assert!(json.contains("top_authors"));

    // The bridge entry point stays honest without a catalog.
    let empty_json = generate_discover_feed_json(None, &[]).expect("JSON serialization failed");
    assert!(empty_json.contains("\"hero_spotlight\":[]"));
}

#[test]
fn creator_extraction_is_dynamic() {
    let catalog = fixture_catalog();
    let authors = get_top_authors(&catalog);
    let narrators = get_top_narrators(&catalog);

    assert!(authors.iter().any(|p| p.name == "Fixture Author"));
    assert!(narrators.iter().any(|p| p.name == "Fixture Narrator"));
    assert!(authors.iter().all(|p| p.name != "Brandon Sanderson"));
}

#[test]
fn fuzzy_release_cleaner_and_scorer() {
    // Real-world messy release title shape (fixture text, not catalog data).
    let raw = "Dune.Messiah.1969.Unabridged.MP3.64kbps-Scott.Brick[AudiobookBay]";
    let cleaned = clean_release_title(raw);
    assert_eq!(cleaned, "dune messiah 1969 scott brick");
    assert_eq!(detect_format(raw), ReleaseFormat::TaggedMp3Collection);

    let release = score_candidate_release(
        "Dune Messiah",
        "Frank Herbert",
        Some("Scott Brick"),
        None,
        None,
        "rel-101",
        "AudiobookBay",
        raw,
        Some("magnet:?xt=urn:btih:dummy".to_string()),
        None,
        Some(48),
        Some(550000000),
    );

    assert!(release.verified_release);
    assert!(release.match_confidence >= 0.80);
    assert!(release.usability_score > 80.0);
    assert_eq!(release.seeders, Some(48));

    let raw_m4b =
        "[2020] Frank Herbert - The Dune Chronicles 02 - Dune Messiah (Scott Brick) [M4B]";
    let m4b_release = score_candidate_release(
        "Dune Messiah",
        "Frank Herbert",
        Some("Scott Brick"),
        None,
        None,
        "rel-102",
        "AudiobookBay",
        raw_m4b,
        Some("magnet:?xt=urn:btih:dummy2".to_string()),
        None,
        Some(48),
        Some(620000000),
    );

    assert_eq!(m4b_release.format, ReleaseFormat::SingleM4bWithChapters);
    assert!(m4b_release.verified_release);
    assert!(m4b_release.usability_score > release.usability_score);

    let unrelated_raw = "Harry.Potter.And.The.Goblet.Of.Fire.Unabridged.MP3";
    let bad_release = score_candidate_release(
        "Dune Messiah",
        "Frank Herbert",
        Some("Scott Brick"),
        None,
        None,
        "rel-999",
        "AudiobookBay",
        unrelated_raw,
        None,
        None,
        Some(100),
        None,
    );
    assert!(!bad_release.verified_release);
    assert!(bad_release.match_confidence < 0.35);
}

/// Live-shape fixture for the thirteen-book "He Who Fights with Monsters"
/// series. Tracker releases append the volume to the series name, often with a
/// marketing subtitle and one of the author's aliases.
fn score_hwfwm(volume: u32, raw_title: &str) -> ResolvedRelease {
    let title = if volume == 1 {
        "He Who Fights with Monsters: A LitRPG Adventure".to_string()
    } else {
        format!("He Who Fights with Monsters {volume}: A LitRPG Adventure")
    };
    score_candidate_release(
        &title,
        "Shirtaloon, Travis Deverell",
        Some("Heath Miller"),
        Some("He Who Fights with Monsters"),
        Some(volume),
        "rel-hwfwm",
        "AudiobookBay",
        raw_title,
        None,
        None,
        None,
        None,
    )
}

#[test]
fn volume_marker_rejects_the_wrong_book_in_a_series() {
    let book_one = "He Who Fights with Monsters - A LitRPG Adventure, Book 1 - Shirtaloon";
    assert!(score_hwfwm(1, book_one).verified_release);

    // The live index returns these for the Book 1 query. They are different
    // books and must not verify against volume 1 just because the title tokens
    // and narrator line up.
    for wrong in [
        "He Who Fights with Monsters 4 A LitRPG Adventure (He Who Fights with Monsters, Book 4) - Shirtaloon, Travis Devrell",
        "He Who Fights with Monsters 5 - Shirtaloon, Travis Deverell",
        "He Who Fights With Monsters 8 - Shirtaloon, Travis Deverell",
        "He Who Fights with Monsters #7 - Shirtaloon",
    ] {
        let release = score_hwfwm(1, wrong);
        assert!(release.volume_mismatch, "expected mismatch for {wrong}");
        assert!(!release.verified_release, "wrong volume verified: {wrong}");
    }
}

#[test]
fn volume_markers_and_unmarked_releases_are_handled_for_sequels() {
    let exact = score_hwfwm(
        8,
        "He Who Fights with Monsters 8 - Shirtaloon, Travis Deverell",
    );
    assert_eq!(exact.release_volume, Some(8));
    assert!(!exact.volume_mismatch);
    assert!(exact.verified_release);

    let hash = score_hwfwm(7, "He Who Fights with Monsters #7 - Shirtaloon");
    assert_eq!(hash.release_volume, Some(7));
    assert!(hash.verified_release);

    // A release with no volume marker cannot be assumed to be Book 8 when the
    // series title has no distinctive words beyond the series name.
    let unmarked = score_hwfwm(
        8,
        "He Who Fights with Monsters - A LitRPG Adventure - Shirtaloon, Heath Miller",
    );
    assert_eq!(unmarked.release_volume, None);
    assert!(!unmarked.verified_release);
}

#[test]
fn omnibus_covering_the_requested_volume_is_a_top_result() {
    let book_one = score_hwfwm(
        1,
        "He Who Fights with Monsters - A LitRPG Adventure, Book 1 - Shirtaloon",
    );
    let omnibus = score_hwfwm(1, "He Who Fights with Monsters, Books 1-12 - Shirtaloon");

    assert!(omnibus.collection_release);
    assert!(omnibus.collection_covers);
    assert_eq!(omnibus.collection_start, Some(1));
    assert_eq!(omnibus.collection_end, Some(12));
    assert!(omnibus.verified_release);
    // One omnibus folder holds nearly the whole series, so it should outrank a
    // thin single-volume listing when both are valid.
    assert!(omnibus.usability_score > book_one.usability_score);

    // Book 8 is inside Books 1-12, so the same omnibus is valid there too.
    let omnibus_for_eight = score_hwfwm(8, "He Who Fights with Monsters, Books 1-12 - Shirtaloon");
    assert!(omnibus_for_eight.collection_covers);
    assert!(omnibus_for_eight.verified_release);

    // Book 13 is not in the range: a different book, and not a match.
    let omnibus_for_thirteen =
        score_hwfwm(13, "He Who Fights with Monsters, Books 1-12 - Shirtaloon");
    assert!(omnibus_for_thirteen.volume_mismatch);
    assert!(!omnibus_for_thirteen.collection_covers);
    assert!(!omnibus_for_thirteen.verified_release);
}

#[test]
fn live_hwfwm_query_set_keeps_only_the_requested_volume() {
    // Actual titles returned by RaveBSD for the Book 1 query.
    let live_titles = [
        "He Who Fights with Monsters 4 A LitRPG Adventure (He Who Fights with Monsters, Book 4) - Shirtaloon, Travis Devrell",
        "He Who Fights with Monsters book 3 A LitRPG Adventure - Shirtaloon",
        "He Who Fights with Monsters - A LitRPG Adventure, Book 1 - Shirtaloon",
        "He Who Fights with Monsters 12 - Shirtaloon, Travis Devrell",
        "He Who Fights With Monsters 8 - Shirtaloon, Travis Deverell",
        "He Who Fights with Monsters #7 - Shirtaloon",
        "He Who Fights with Monsters 5 - Shirtaloon, Travis Deverell",
        "He Who Fights With Monsters 6 - shirtaloon",
        "He Who Fights With Monsters, Books 1-12 - Shirtaloon",
    ];

    let mut releases: Vec<ResolvedRelease> =
        live_titles.iter().map(|raw| score_hwfwm(1, raw)).collect();
    releases.sort_by(|a, b| {
        b.usability_score
            .partial_cmp(&a.usability_score)
            .unwrap_or(std::cmp::Ordering::Equal)
    });

    let verified: Vec<&ResolvedRelease> = releases.iter().filter(|r| r.verified_release).collect();
    assert_eq!(verified.len(), 2, "verified: {verified:#?}");
    assert!(verified[0].collection_covers, "omnibus should rank first");
    assert!(verified.iter().any(|r| r.release_volume == Some(1)));

    for release in releases.iter().filter(|r| !r.collection_release) {
        if release.release_volume.is_some_and(|volume| volume > 1) {
            assert!(
                release.volume_mismatch,
                "unexpected match: {}",
                release.raw_title
            );
            assert!(!release.verified_release);
        }
    }
}

#[test]
fn feed_generation_is_fast_with_a_dynamic_catalog() {
    let catalog = fixture_catalog();
    let start = std::time::Instant::now();
    let iterations = 1000;
    for i in 0..iterations {
        let playing = if i % 2 == 0 {
            Some("fixture-1")
        } else {
            Some("fixture-3")
        };
        let _ = dynamic_feed(Some(catalog.clone()), playing, &[], &[], &[]);
    }
    let elapsed = start.elapsed();
    let per_op = elapsed / iterations;

    println!("1000 feed generations took {elapsed:?} (average: {per_op:?} per feed)");
    assert!(
        per_op.as_micros() < 500,
        "Feed generation was slower than expected: {per_op:?}"
    );
}
