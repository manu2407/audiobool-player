use std::collections::BTreeMap;

use rusqlite::Connection;

use crate::schema::MIGRATIONS;
use crate::*;

fn sample_book() -> BookRecord {
    BookRecord {
        book_id: "book-1".to_string(),
        file_path: "/library/book.m4b".to_string(),
        fingerprint: "hash-1".to_string(),
        title: "A Book".to_string(),
        author: Some("An Author".to_string()),
        album: Some("A Collection".to_string()),
        narrator: Some("A Narrator".to_string()),
        series: None,
        series_position: None,
        publisher: Some("A Publisher".to_string()),
        genre: Some("Fantasy".to_string()),
        year: Some("2026".to_string()),
        description: Some("A description".to_string()),
        duration_ms: 3_600_000,
        format: "m4b".to_string(),
        bitrate_kbps: Some(128),
        sample_rate_hz: Some(44_100),
        cover_art_path: None,
        file_size: 42,
        modified_at: 100,
        added_at: 100,
        last_played_at: None,
        resume_position_ms: None,
        is_favorite: false,
    }
}

/// Converts a full `BookRecord` into the lean list projection returned by `list_books`.
fn as_list_projection(mut book: BookRecord) -> BookRecord {
    book.publisher = None;
    book.genre = None;
    book.year = None;
    book.description = None;
    book
}

#[test]
fn creates_schema_and_applies_current_version() {
    let database = Database::open_in_memory().unwrap();

    assert_eq!(database.schema_version().unwrap(), CURRENT_SCHEMA_VERSION);
    assert!(database.scan_state().unwrap().is_none());
    assert!(database.playback_state("missing").unwrap().is_none());
}

#[test]
fn upgrades_v1_database_through_current_schema() {
    let connection = Connection::open_in_memory().unwrap();
    connection
        .execute_batch(
            "CREATE TABLE schema_migrations (version INTEGER PRIMARY KEY NOT NULL, applied_at INTEGER NOT NULL);",
        )
        .unwrap();
    connection.execute_batch(MIGRATIONS[0].1).unwrap();
    connection
        .execute(
            "INSERT INTO schema_migrations (version, applied_at) VALUES (1, 1)",
            [],
        )
        .unwrap();

    let database = Database::from_connection(connection).unwrap();
    assert_eq!(database.schema_version().unwrap(), CURRENT_SCHEMA_VERSION);
    assert_eq!(
        database
            .connection
            .query_row(
                "SELECT COUNT(*) FROM pragma_table_info('books') WHERE name IN ('album', 'description')",
                [],
                |row| row.get::<_, i64>(0),
            )
            .unwrap(),
        2
    );
    assert_eq!(
        database
            .connection
            .query_row(
                "SELECT COUNT(*) FROM pragma_table_info('book_files') WHERE name IN ('bitrate', 'sample_rate')",
                [],
                |row| row.get::<_, i64>(0),
            )
            .unwrap(),
        2
    );
    let integrity: String = database
        .connection
        .query_row("PRAGMA integrity_check", [], |row| row.get(0))
        .unwrap();
    assert_eq!(integrity, "ok");
}

#[test]
fn upserts_lists_and_removes_a_book_file() {
    let mut database = Database::open_in_memory().unwrap();
    let book = sample_book();

    database.upsert_book(&book).unwrap();
    assert_eq!(
        database.list_books().unwrap(),
        vec![as_list_projection(book.clone())]
    );
    assert_eq!(
        database.book_details(&book.book_id).unwrap(),
        Some(book.clone())
    );

    let mut updated = book.clone();
    updated.title = "An Updated Book".to_string();
    database.upsert_book(&updated).unwrap();
    assert_eq!(
        database.list_books().unwrap(),
        vec![as_list_projection(updated.clone())]
    );
    assert_eq!(database.book_details(&book.book_id).unwrap(), Some(updated));

    database.remove_file("/library/book.m4b").unwrap();
    assert!(database.list_books().unwrap().is_empty());
}

#[test]
fn relocating_a_file_preserves_book_relations() {
    let mut database = Database::open_in_memory().unwrap();
    let book = sample_book();
    database.upsert_book(&book).unwrap();
    database
        .save_playback_state(&PlaybackRecord {
            book_id: book.book_id.clone(),
            position_ms: 90_000,
            duration_ms: book.duration_ms,
            updated_at: 456,
        })
        .unwrap();
    database
        .add_bookmark(&book.book_id, 30_000, Some("keep me"))
        .unwrap();

    database
        .relocate_file("/library/book.m4b", "/library/renamed.m4b", 84, 200)
        .unwrap();

    let relocated = database.list_books().unwrap().remove(0);
    assert_eq!(relocated.file_path, "/library/renamed.m4b");
    assert_eq!(relocated.file_size, 84);
    assert_eq!(relocated.modified_at, 200);
    assert_eq!(
        database
            .playback_state(&book.book_id)
            .unwrap()
            .unwrap()
            .position_ms,
        90_000
    );
    assert_eq!(database.list_bookmarks(&book.book_id).unwrap().len(), 1);
}

#[test]
fn persists_scan_state() {
    let mut database = Database::open_in_memory().unwrap();
    let state = ScanState {
        root_path: "/library".to_string(),
        last_scan_at: 123,
    };

    database.set_scan_state(&state).unwrap();
    assert_eq!(database.scan_state().unwrap(), Some(state));
}

#[test]
fn preserves_playback_state_on_transient_file_removal() {
    let mut database = Database::open_in_memory().unwrap();
    let book = sample_book();
    database.upsert_book(&book).unwrap();

    let state = PlaybackRecord {
        book_id: book.book_id.clone(),
        position_ms: 90_000,
        duration_ms: book.duration_ms,
        updated_at: 456,
    };
    database.save_playback_state(&state).unwrap();
    assert_eq!(database.playback_state(&book.book_id).unwrap(), Some(state));

    let updated = PlaybackRecord {
        book_id: book.book_id.clone(),
        position_ms: 120_000,
        duration_ms: book.duration_ms,
        updated_at: 789,
    };
    database.save_playback_state(&updated).unwrap();
    assert_eq!(
        database.playback_state(&book.book_id).unwrap(),
        Some(updated.clone())
    );
    assert_eq!(database.list_books().unwrap()[0].last_played_at, Some(789));

    database.remove_file(&book.file_path).unwrap();
    assert_eq!(
        database.playback_state(&book.book_id).unwrap(),
        Some(updated.clone())
    );
}

#[test]
fn clamps_unknown_duration_and_negative_position() {
    let mut database = Database::open_in_memory().unwrap();
    let book = sample_book();
    database.upsert_book(&book).unwrap();

    database
        .save_playback_state(&PlaybackRecord {
            book_id: book.book_id.clone(),
            position_ms: 90_000,
            duration_ms: i64::MIN,
            updated_at: 456,
        })
        .unwrap();
    let state = database.playback_state(&book.book_id).unwrap().unwrap();
    assert_eq!(state.position_ms, 90_000);
    assert_eq!(state.duration_ms, 0);
    assert_eq!(database.list_books().unwrap()[0].last_played_at, Some(456));

    database
        .save_playback_state(&PlaybackRecord {
            book_id: book.book_id.clone(),
            position_ms: -5,
            duration_ms: 1000,
            updated_at: 789,
        })
        .unwrap();
    let state = database.playback_state(&book.book_id).unwrap().unwrap();
    assert_eq!(state.position_ms, 0);
    assert_eq!(state.duration_ms, 1000);
}

#[test]
fn bookmarks_round_trip_with_notes_and_cascade() {
    let mut database = Database::open_in_memory().unwrap();
    let book = sample_book();
    database.upsert_book(&book).unwrap();

    let first = database
        .add_bookmark(&book.book_id, 60_000, Some("a note"))
        .unwrap();
    let second = database.add_bookmark(&book.book_id, 15_000, None).unwrap();

    let bookmarks = database.list_bookmarks(&book.book_id).unwrap();
    assert_eq!(bookmarks.len(), 2);
    assert_eq!(bookmarks[0].id, second);
    assert_eq!(bookmarks[0].note, None);
    assert_eq!(bookmarks[0].position_ms, 15_000);
    assert_eq!(bookmarks[1].id, first);
    assert_eq!(bookmarks[1].note.as_deref(), Some("a note"));
    assert!(bookmarks[1].created_at > 0);
    assert_eq!(bookmarks[1].updated_at, bookmarks[1].created_at);

    database
        .update_bookmark_note(first, Some("updated note"))
        .unwrap();
    let bookmarks = database.list_bookmarks(&book.book_id).unwrap();
    assert_eq!(bookmarks[1].note.as_deref(), Some("updated note"));
    assert!(bookmarks[1].updated_at >= bookmarks[1].created_at);

    database.delete_bookmark(second).unwrap();
    let bookmarks = database.list_bookmarks(&book.book_id).unwrap();
    assert_eq!(bookmarks.len(), 1);
    assert_eq!(bookmarks[0].id, first);

    assert!(database.add_bookmark("missing-book", 0, None).is_err());

    database.remove_file(&book.file_path).unwrap();
    assert_eq!(database.list_bookmarks(&book.book_id).unwrap().len(), 1);
}

#[test]
fn playback_speed_persists_per_book() {
    let mut database = Database::open_in_memory().unwrap();
    let book = sample_book();
    database.upsert_book(&book).unwrap();

    assert_eq!(database.playback_speed(&book.book_id).unwrap(), 1.0);

    database.save_playback_speed(&book.book_id, 1.75).unwrap();
    assert_eq!(database.playback_speed(&book.book_id).unwrap(), 1.0);

    database
        .save_playback_state(&PlaybackRecord {
            book_id: book.book_id.clone(),
            position_ms: 90_000,
            duration_ms: book.duration_ms,
            updated_at: 456,
        })
        .unwrap();
    database.save_playback_speed(&book.book_id, 1.75).unwrap();
    assert_eq!(database.playback_speed(&book.book_id).unwrap(), 1.75);
    database.save_playback_speed(&book.book_id, 2.0).unwrap();
    let state = database.playback_state(&book.book_id).unwrap().unwrap();
    assert_eq!(state.position_ms, 90_000);
    assert_eq!(database.playback_speed(&book.book_id).unwrap(), 2.0);

    database.remove_file(&book.file_path).unwrap();
    assert_eq!(database.playback_speed(&book.book_id).unwrap(), 2.0);
}

#[test]
fn settings_round_trip_and_batch_read() {
    let mut database = Database::open_in_memory().unwrap();
    assert_eq!(database.setting("speed").unwrap(), None);
    assert!(database.all_settings().unwrap().is_empty());

    database.set_setting("speed", "1.5").unwrap();
    assert_eq!(database.setting("speed").unwrap().as_deref(), Some("1.5"));

    database.set_setting("speed", "2.0").unwrap();
    database.set_setting("theme_preset", "DeepSpace").unwrap();
    assert_eq!(database.setting("speed").unwrap().as_deref(), Some("2.0"));

    let mut expected = BTreeMap::new();
    expected.insert("speed".to_string(), "2.0".to_string());
    expected.insert("theme_preset".to_string(), "DeepSpace".to_string());
    assert_eq!(database.all_settings().unwrap(), expected);
}

#[test]
fn search_books_filters_sorts_and_pages_in_sql() {
    let mut database = Database::open_in_memory().unwrap();

    let mut one = sample_book();
    one.book_id = "b1".into();
    one.file_path = "/library/a.m4b".into();
    one.title = "The Long Winter".into();
    one.author = Some("Alice Author".into());
    one.duration_ms = 3_600_000;
    one.added_at = 100;
    database.upsert_book(&one).unwrap();

    let mut two = sample_book();
    two.book_id = "b2".into();
    two.file_path = "/library/b.m4b".into();
    two.title = "Winter Tales".into();
    two.author = Some("Bob Writer".into());
    two.duration_ms = 1_800_000;
    two.added_at = 200;
    database.upsert_book(&two).unwrap();

    let mut three = sample_book();
    three.book_id = "b3".into();
    three.file_path = "/library/c.m4b".into();
    three.title = "Spring Morning".into();
    three.author = Some("Carol Narrator".into());
    three.duration_ms = 900_000;
    three.added_at = 300;
    database.upsert_book(&three).unwrap();

    let hits = database
        .search_books(Some("winter"), BookSort::Title, false, None, 0)
        .unwrap();
    assert_eq!(
        hits.iter().map(|b| b.title.as_str()).collect::<Vec<_>>(),
        ["The Long Winter", "Winter Tales"]
    );

    let wild = database
        .search_books(Some("win_ter"), BookSort::Title, false, None, 0)
        .unwrap();
    assert!(wild.is_empty());

    let by_duration = database
        .search_books(None, BookSort::DurationMs, true, None, 0)
        .unwrap();
    assert_eq!(
        by_duration
            .iter()
            .map(|b| b.duration_ms)
            .collect::<Vec<_>>(),
        [3_600_000, 1_800_000, 900_000]
    );

    let page = database
        .search_books(None, BookSort::AddedAt, false, Some(1), 2)
        .unwrap();
    assert_eq!(page.len(), 1);
    assert_eq!(page[0].book_id, "b3");

    let all = database
        .search_books(None, BookSort::AddedAt, true, None, 0)
        .unwrap();
    assert_eq!(all.len(), 3);
}

#[test]
fn search_books_also_matches_chapter_titles() {
    let mut database = Database::open_in_memory().unwrap();

    let mut one = sample_book();
    one.book_id = "c1".into();
    one.file_path = "/library/c1.m4b".into();
    one.title = "A Quiet Novel".into();
    one.author = Some("Jane Doe".into());
    one.narrator = Some("John Smith".into());
    database.upsert_book(&one).unwrap();
    database
        .save_chapters(
            "c1",
            &[
                ChapterRecord {
                    chapter_id: "c1-ch1".into(),
                    book_id: "c1".into(),
                    title: "The Lighthouse Keeper".into(),
                    start_ms: 0,
                    end_ms: 60_000,
                    chapter_index: 0,
                },
                ChapterRecord {
                    chapter_id: "c1-ch2".into(),
                    book_id: "c1".into(),
                    title: "A Calm Evening".into(),
                    start_ms: 60_000,
                    end_ms: 120_000,
                    chapter_index: 1,
                },
            ],
        )
        .unwrap();

    let mut two = sample_book();
    two.book_id = "c2".into();
    two.file_path = "/library/c2.m4b".into();
    two.title = "Another Story".into();
    two.author = Some("Someone Else".into());
    two.narrator = None;
    database.upsert_book(&two).unwrap();
    database
        .save_chapters(
            "c2",
            &[ChapterRecord {
                chapter_id: "c2-ch1".into(),
                book_id: "c2".into(),
                title: "Unrelated Chapter".into(),
                start_ms: 0,
                end_ms: 60_000,
                chapter_index: 0,
            }],
        )
        .unwrap();

    let hits = database
        .search_books(Some("lighthouse"), BookSort::Title, false, None, 0)
        .unwrap();
    assert_eq!(
        hits.iter().map(|b| b.book_id.as_str()).collect::<Vec<_>>(),
        ["c1"]
    );

    let hits = database
        .search_books(Some("CALM evening"), BookSort::Title, false, None, 0)
        .unwrap();
    assert_eq!(
        hits.iter().map(|b| b.book_id.as_str()).collect::<Vec<_>>(),
        ["c1"]
    );

    let wild = database
        .search_books(Some("light_house"), BookSort::Title, false, None, 0)
        .unwrap();
    assert!(wild.is_empty());

    database
        .save_chapters(
            "c1",
            &[ChapterRecord {
                chapter_id: "c1-ch1".into(),
                book_id: "c1".into(),
                title: "Something Entirely Different".into(),
                start_ms: 0,
                end_ms: 60_000,
                chapter_index: 0,
            }],
        )
        .unwrap();
    let stale = database
        .search_books(Some("lighthouse"), BookSort::Title, false, None, 0)
        .unwrap();
    assert!(stale.is_empty());
}

#[test]
fn favorites_round_trip_and_survive_upserts() {
    let mut database = Database::open_in_memory().unwrap();
    assert_eq!(database.schema_version().unwrap(), CURRENT_SCHEMA_VERSION);

    let book = sample_book();
    database.upsert_book(&book).unwrap();
    assert!(!database.list_books().unwrap()[0].is_favorite);

    database.set_favorite(&book.book_id, true).unwrap();
    assert!(database.list_books().unwrap()[0].is_favorite);

    let mut rediscovered = book.clone();
    rediscovered.title = "A Book (Remuxed)".to_string();
    database.upsert_book(&rediscovered).unwrap();
    let kept = &database.list_books().unwrap()[0];
    assert!(kept.is_favorite);
    assert_eq!(kept.title, "A Book (Remuxed)");

    database.set_favorite(&book.book_id, false).unwrap();
    assert!(!database.list_books().unwrap()[0].is_favorite);
}

#[test]
fn listings_carry_resume_position_and_sort_by_file_size() {
    let mut database = Database::open_in_memory().unwrap();

    let mut small = sample_book();
    small.book_id = "small".into();
    small.file_path = "/library/small.m4b".into();
    small.file_size = 10_000_000;
    database.upsert_book(&small).unwrap();

    let mut big = sample_book();
    big.book_id = "big".into();
    big.file_path = "/library/big.m4b".into();
    big.file_size = 900_000_000;
    database.upsert_book(&big).unwrap();

    assert!(database
        .list_books()
        .unwrap()
        .iter()
        .all(|b| b.resume_position_ms.is_none()));

    database
        .save_playback_state(&PlaybackRecord {
            book_id: "big".into(),
            position_ms: 1_800_000,
            duration_ms: 3_600_000,
            updated_at: 999,
        })
        .unwrap();

    let listed = database.list_books().unwrap();
    let big_row = listed.iter().find(|b| b.book_id == "big").unwrap();
    assert_eq!(big_row.resume_position_ms, Some(1_800_000));
    let small_row = listed.iter().find(|b| b.book_id == "small").unwrap();
    assert_eq!(small_row.resume_position_ms, None);

    let searched = database
        .search_books(None, BookSort::AddedAt, true, None, 0)
        .unwrap();
    assert_eq!(
        searched
            .iter()
            .find(|b| b.book_id == "big")
            .unwrap()
            .resume_position_ms,
        Some(1_800_000)
    );

    let by_size = database
        .search_books(None, BookSort::FileSize, true, None, 0)
        .unwrap();
    assert_eq!(
        by_size
            .iter()
            .map(|b| b.book_id.as_str())
            .collect::<Vec<_>>(),
        ["big", "small"]
    );
    assert_eq!(BookSort::parse("file_size"), Some(BookSort::FileSize));
}

#[test]
fn discovery_tables_and_methods_round_trip() {
    let mut database = Database::open_in_memory().unwrap();
    assert_eq!(database.schema_version().unwrap(), CURRENT_SCHEMA_VERSION);

    assert!(database.get_materialized_discover_feed().unwrap().is_none());
    database
        .set_materialized_discover_feed(r#"{"hero":[]}"#)
        .unwrap();
    assert_eq!(
        database
            .get_materialized_discover_feed()
            .unwrap()
            .as_deref(),
        Some(r#"{"hero":[]}"#)
    );

    assert!(database.list_saved_discoveries().unwrap().is_empty());
    let saved = SavedDiscoveryRecord {
        remote_id: "book-1".into(),
        title: "Dune".into(),
        author: "Frank Herbert".into(),
        cover_url: Some("https://example.com/cover.jpg".into()),
        format: Some("SingleM4b".into()),
        saved_at: 12345,
    };
    database.save_discovery_book(&saved).unwrap();
    let listed = database.list_saved_discoveries().unwrap();
    assert_eq!(listed.len(), 1);
    assert_eq!(listed[0], saved);

    database.remove_saved_discovery_book("book-1").unwrap();
    assert!(database.list_saved_discoveries().unwrap().is_empty());

    assert!(database
        .get_discovery_cache("discover.catalog")
        .unwrap()
        .is_none());
    database
        .set_discovery_cache("discover.catalog", r#"[{"id":"live-1"}]"#)
        .unwrap();
    assert_eq!(
        database
            .get_discovery_cache("discover.catalog")
            .unwrap()
            .as_deref(),
        Some(r#"[{"id":"live-1"}]"#)
    );
    database
        .set_discovery_cache("discover.catalog", r#"[{"id":"live-2"}]"#)
        .unwrap();
    assert_eq!(
        database
            .get_discovery_cache("discover.catalog")
            .unwrap()
            .as_deref(),
        Some(r#"[{"id":"live-2"}]"#)
    );
    database.clear_discovery_cache().unwrap();
    assert!(database
        .get_discovery_cache("discover.catalog")
        .unwrap()
        .is_none());
}

#[test]
fn save_playback_state_preserves_positive_duration_when_incoming_is_zero() {
    let mut database = Database::open_in_memory().unwrap();
    let mut book = sample_book();
    book.book_id = "book-dur".to_string();
    book.title = "Duration Book".to_string();
    database.upsert_book(&book).unwrap();

    database
        .save_playback_state(&PlaybackRecord {
            book_id: book.book_id.clone(),
            position_ms: 120_000,
            duration_ms: 3_600_000,
            updated_at: 100,
        })
        .unwrap();

    database
        .save_playback_state(&PlaybackRecord {
            book_id: book.book_id.clone(),
            position_ms: 180_000,
            duration_ms: 0,
            updated_at: 200,
        })
        .unwrap();

    let state = database.playback_state(&book.book_id).unwrap().unwrap();
    assert_eq!(state.position_ms, 180_000);
    assert_eq!(state.duration_ms, 3_600_000);
}

#[test]
fn upsert_book_preserves_existing_cover_when_incoming_is_none() {
    let mut database = Database::open_in_memory().unwrap();
    let mut book = sample_book();
    book.book_id = "book-cov".to_string();
    book.title = "Cover Book".to_string();
    book.cover_art_path = Some("/cache/cover.jpg".to_string());
    database.upsert_book(&book).unwrap();

    let mut incoming_without_cover = sample_book();
    incoming_without_cover.book_id = "book-cov".to_string();
    incoming_without_cover.title = "Cover Book".to_string();
    incoming_without_cover.cover_art_path = None;
    database.upsert_book(&incoming_without_cover).unwrap();

    let stored = database
        .list_books()
        .unwrap()
        .into_iter()
        .find(|b| b.book_id == "book-cov")
        .unwrap();
    assert_eq!(stored.cover_art_path.as_deref(), Some("/cache/cover.jpg"));
}

#[test]
fn list_book_downloads_returns_sorted_download_records() {
    let mut database = Database::open_in_memory().unwrap();
    let mut b1 = sample_book();
    b1.book_id = "book-1".to_string();
    b1.file_path = "/library/book-1.m4b".to_string();
    database.upsert_book(&b1).unwrap();

    let mut b2 = sample_book();
    b2.book_id = "book-2".to_string();
    b2.file_path = "/library/book-2.m4b".to_string();
    database.upsert_book(&b2).unwrap();

    database
        .save_book_download("book-1", "/dl/1", "[]", 1_000_000, 100)
        .unwrap();
    database
        .save_book_download("book-2", "/dl/2", "[]", 2_500_000, 200)
        .unwrap();

    let downloads = database.list_book_downloads().unwrap();
    assert_eq!(downloads.len(), 2);
    assert_eq!(
        downloads[0],
        ("book-2".to_string(), "/dl/2".to_string(), 2_500_000, 200)
    );
    assert_eq!(
        downloads[1],
        ("book-1".to_string(), "/dl/1".to_string(), 1_000_000, 100)
    );
}

#[test]
fn explain_query_plan_uses_v12_indexes_for_list_books() {
    let database = Database::open_in_memory().unwrap();
    let mut stmt = database
        .connection()
        .prepare(
            "EXPLAIN QUERY PLAN \
             SELECT b.book_id FROM books AS b \
             JOIN book_files AS f ON f.file_path = (SELECT MIN(file_path) FROM book_files WHERE book_id = b.book_id) \
             ORDER BY b.added_at DESC, b.title COLLATE NOCASE ASC",
        )
        .unwrap();
    let plan: Vec<String> = stmt
        .query_map([], |row| row.get::<_, String>(3))
        .unwrap()
        .collect::<Result<Vec<_>, _>>()
        .unwrap();
    let joined = plan.join("\n");
    assert!(
        joined.contains("books_added_at_idx"),
        "expected books_added_at_idx in plan:\n{joined}"
    );
    assert!(
        joined.contains("book_files_book_id_path_idx"),
        "expected book_files_book_id_path_idx in plan:\n{joined}"
    );
    assert!(
        !joined.contains("USE TEMP B-TREE FOR ORDER BY"),
        "unexpected temp B-tree in plan:\n{joined}"
    );
}

#[test]
fn now_ms_pre_epoch_helper_returns_zero() {
    // A system clock set before the Unix epoch must yield 0, not panic.
    // The wall clock cannot be rewound in a test, so exercise the extracted
    // helper with a genuine pre-epoch duration error.
    let future = std::time::SystemTime::now() + std::time::Duration::from_secs(3600);
    let pre_epoch = std::time::SystemTime::now().duration_since(future);
    assert!(pre_epoch.is_err());
    assert_eq!(ms_since_unix_epoch(pre_epoch), 0);
    assert_eq!(
        ms_since_unix_epoch(Ok(std::time::Duration::from_millis(1500))),
        1500
    );
    assert!(now_ms() > 0);
}

#[test]
fn series_position_is_preserved_when_reupserted_with_none() {
    let mut database = Database::open_in_memory().unwrap();
    let mut book = sample_book();
    book.series_position = Some(2.5);
    database.upsert_book(&book).unwrap();
    assert_eq!(database.list_books().unwrap()[0].series_position, Some(2.5));

    let mut without_position = book.clone();
    without_position.series_position = None;
    database.upsert_book(&without_position).unwrap();
    assert_eq!(
        database.list_books().unwrap()[0].series_position,
        Some(2.5),
        "None on re-add must preserve the stored series_position"
    );

    let mut with_new_position = book.clone();
    with_new_position.series_position = Some(3.0);
    database.upsert_book(&with_new_position).unwrap();
    assert_eq!(
        database.list_books().unwrap()[0].series_position,
        Some(3.0),
        "Some on re-add must update the stored series_position"
    );
}

#[test]
fn save_chapters_uses_parameter_book_id_over_record_book_id() {
    let mut database = Database::open_in_memory().unwrap();
    let mut one = sample_book();
    one.book_id = "param-book".into();
    one.file_path = "/library/param.m4b".into();
    database.upsert_book(&one).unwrap();
    let mut two = sample_book();
    two.book_id = "record-book".into();
    two.file_path = "/library/record.m4b".into();
    database.upsert_book(&two).unwrap();

    database
        .save_chapters(
            "param-book",
            &[ChapterRecord {
                chapter_id: "param-book-ch-0".into(),
                // Mismatched on purpose: the parameter must win.
                book_id: "record-book".into(),
                title: "Moved Chapter".into(),
                start_ms: 0,
                end_ms: 60_000,
                chapter_index: 0,
            }],
        )
        .unwrap();

    let param_chapters = database.list_chapters("param-book").unwrap();
    assert_eq!(param_chapters.len(), 1);
    assert_eq!(param_chapters[0].book_id, "param-book");
    assert!(database.list_chapters("record-book").unwrap().is_empty());
}

#[test]
fn add_bookmark_clamps_negative_position_to_zero() {
    let mut database = Database::open_in_memory().unwrap();
    let book = sample_book();
    database.upsert_book(&book).unwrap();

    database
        .add_bookmark(&book.book_id, -42, Some("before start"))
        .unwrap();
    let bookmarks = database.list_bookmarks(&book.book_id).unwrap();
    assert_eq!(bookmarks.len(), 1);
    assert_eq!(bookmarks[0].position_ms, 0);
}

#[test]
fn save_playback_speed_clamps_invalid_speeds_to_one() {
    let mut database = Database::open_in_memory().unwrap();
    let book = sample_book();
    database.upsert_book(&book).unwrap();
    database
        .save_playback_state(&PlaybackRecord {
            book_id: book.book_id.clone(),
            position_ms: 1_000,
            duration_ms: book.duration_ms,
            updated_at: 1,
        })
        .unwrap();

    for invalid in [f64::NAN, f64::INFINITY, f64::NEG_INFINITY, -1.5, 0.0] {
        database
            .save_playback_speed(&book.book_id, invalid)
            .unwrap();
        assert_eq!(
            database.playback_speed(&book.book_id).unwrap(),
            1.0,
            "invalid speed {invalid} must be clamped to 1.0"
        );
    }

    database.save_playback_speed(&book.book_id, 1.75).unwrap();
    assert_eq!(database.playback_speed(&book.book_id).unwrap(), 1.75);
}

fn sample_chapter(chapter_id: &str, book_id: &str, index: usize) -> ChapterRecord {
    ChapterRecord {
        chapter_id: chapter_id.to_string(),
        book_id: book_id.to_string(),
        title: format!("Chapter {index}"),
        start_ms: (index as i64) * 60_000,
        end_ms: (index as i64 + 1) * 60_000,
        chapter_index: index,
    }
}

#[test]
fn transaction_rolls_back_everything_on_failing_save_chapters() {
    let mut database = Database::open_in_memory().unwrap();
    {
        let transaction = database.begin_transaction().unwrap();
        transaction.upsert_book(&sample_book()).unwrap();
        transaction
            .set_scan_state(&ScanState {
                root_path: "/library".to_string(),
                last_scan_at: 123,
            })
            .unwrap();
        // Duplicate chapter_id violates the PK on the second insert,
        // failing the save mid-transaction.
        let result = transaction.save_chapters(
            "book-1",
            &[
                sample_chapter("dup-chapter", "book-1", 0),
                sample_chapter("dup-chapter", "book-1", 1),
            ],
        );
        assert!(result.is_err());
        // Transaction dropped here without commit: full rollback.
    }
    assert!(database.list_books().unwrap().is_empty());
    assert!(database.scan_state().unwrap().is_none());
    assert!(database.list_chapters("book-1").unwrap().is_empty());
}

#[test]
fn transaction_commits_all_writes_together() {
    let mut database = Database::open_in_memory().unwrap();
    let transaction = database.begin_transaction().unwrap();
    transaction.upsert_book(&sample_book()).unwrap();
    transaction
        .save_chapters("book-1", &[sample_chapter("book-1-ch-0", "book-1", 0)])
        .unwrap();
    transaction
        .set_scan_state(&ScanState {
            root_path: "/library".to_string(),
            last_scan_at: 456,
        })
        .unwrap();
    transaction.set_setting("k", "v").unwrap();
    transaction.commit().unwrap();

    assert_eq!(database.list_books().unwrap().len(), 1);
    assert_eq!(database.list_chapters("book-1").unwrap().len(), 1);
    assert_eq!(
        database.scan_state().unwrap().unwrap().root_path,
        "/library"
    );
    assert_eq!(database.setting("k").unwrap().as_deref(), Some("v"));
}

#[test]
fn relocate_same_path_is_noop_preserves_file_row() {
    let mut database = Database::open_in_memory().unwrap();
    let book = sample_book();
    database.upsert_book(&book).unwrap();

    database
        .relocate_file(&book.file_path, &book.file_path, 999, 999)
        .unwrap();

    assert_eq!(
        database.book_file_path(&book.book_id).unwrap(),
        Some(book.file_path.clone())
    );
    assert_eq!(database.list_books().unwrap().len(), 1);
    assert_eq!(database.list_books().unwrap()[0].file_size, 42);
}

#[test]
fn chapterless_book_ids_tracks_books_without_chapters() {
    let mut database = Database::open_in_memory().unwrap();
    let book = sample_book();
    database.upsert_book(&book).unwrap();

    assert!(database
        .chapterless_book_ids()
        .unwrap()
        .contains(&book.book_id));

    database
        .save_chapters(&book.book_id, &[sample_chapter("ch-1", &book.book_id, 0)])
        .unwrap();

    assert!(!database
        .chapterless_book_ids()
        .unwrap()
        .contains(&book.book_id));
}

#[test]
fn book_file_path_returns_canonical_path() {
    let mut database = Database::open_in_memory().unwrap();
    let book = sample_book();
    database.upsert_book(&book).unwrap();

    assert_eq!(
        database.book_file_path(&book.book_id).unwrap(),
        Some(book.file_path.clone())
    );
}

#[test]
fn set_favorite_missing_book_is_noop() {
    let mut database = Database::open_in_memory().unwrap();

    assert!(database.set_favorite("no-such-book", true).is_ok());
    assert_eq!(database.book_details("no-such-book").unwrap(), None);
}

#[test]
fn open_on_disk_roundtrip() {
    let dir = std::env::temp_dir().join(format!("shrovia-db-test-{}", std::process::id()));
    let _ = std::fs::remove_dir_all(&dir);
    std::fs::create_dir_all(&dir).unwrap();
    let db_path = dir.join("test.db");

    {
        let mut database = Database::open(&db_path).unwrap();
        let book = sample_book();
        database.upsert_book(&book).unwrap();
        assert_eq!(database.list_books().unwrap().len(), 1);
    }

    let database = Database::open(&db_path).unwrap();
    assert!(database
        .list_books()
        .unwrap()
        .iter()
        .any(|b| b.book_id == "book-1"));

    drop(database);
    let _ = std::fs::remove_dir_all(&dir);
}
