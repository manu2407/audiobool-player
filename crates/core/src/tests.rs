use super::*;
use crate::scan::scan_and_persist_cancellable;
use crate::scan::{METADATA_MAPPING_VERSION, METADATA_MAPPING_VERSION_KEY};
use std::time::{SystemTime, UNIX_EPOCH};

fn sample_book() -> BookSummary {
    BookSummary {
        book_id: "book-1".to_string(),
        file_path: "/library/book.m4b".to_string(),
        fingerprint: "hash-1".to_string(),
        title: "A Book".to_string(),
        author: Some("An Author".to_string()),
        album: None,
        narrator: Some("A Narrator".to_string()),
        series: None,
        series_position: None,
        publisher: None,
        genre: None,
        year: None,
        description: None,
        duration_ms: 3_600_000,
        format: "m4b".to_string(),
        bitrate_kbps: None,
        sample_rate_hz: None,
        cover_art_path: None,
        file_size: 42,
        modified_at: 100,
        added_at: 100,
        last_played_at: None,
        resume_position_ms: None,
        is_favorite: false,
    }
}

#[test]
fn store_exposes_bridge_models_without_leaking_database_types() {
    let store = LibraryStore::open_in_memory().unwrap();
    let book = sample_book();

    store.upsert_book(book.clone()).unwrap();

    assert_eq!(store.list_books().unwrap(), vec![book]);
}

#[test]
fn store_round_trips_library_folder() {
    let store = LibraryStore::open_in_memory().unwrap();
    let folder = LibraryFolder {
        path: "/library".to_string(),
        last_scan_at: 123,
    };

    store.set_library_folder(folder.clone()).unwrap();
    assert_eq!(store.library_folder().unwrap(), Some(folder));
}

#[test]
fn store_restores_playback_with_smart_rewind() {
    let store = LibraryStore::open_in_memory().unwrap();
    let book = sample_book();
    store.upsert_book(book.clone()).unwrap();

    store
        .save_playback_state(PlaybackState {
            book_id: book.book_id.clone(),
            position_ms: 90_000,
            duration_ms: book.duration_ms,
            updated_at: 456,
        })
        .unwrap();

    assert_eq!(
        store.playback_state(book.book_id.clone()).unwrap(),
        Some(PlaybackState {
            book_id: book.book_id.clone(),
            position_ms: 90_000,
            duration_ms: book.duration_ms,
            updated_at: 456,
        })
    );

    let resume = store
        .resume_playback(book.book_id, 15_000)
        .unwrap()
        .unwrap();
    assert_eq!(resume.saved_position_ms, 90_000);
    assert_eq!(resume.resume_position_ms, 75_000);
    assert_eq!(resume.progress, 75_000.0 / 3_600_000.0);

    let clamped_resume = store
        .resume_playback("book-1".to_string(), 90_000)
        .unwrap()
        .unwrap();
    assert_eq!(clamped_resume.resume_position_ms, 60_000);
}

#[test]
fn store_scans_folder_and_persists_discovered_books() {
    let store = LibraryStore::open_in_memory().unwrap();
    let temp_dir = std::env::temp_dir().join(format!("shrovia-core-test-{}", std::process::id()));
    std::fs::create_dir_all(&temp_dir).unwrap();

    let summary = store
        .scan_folder(
            temp_dir.to_string_lossy().to_string(),
            temp_dir.to_string_lossy().to_string(),
        )
        .unwrap();

    assert_eq!(summary.added_count, 0);
    let _ = std::fs::remove_dir_all(&temp_dir);
}

#[test]
fn scan_preserves_playback_and_bookmarks_when_a_file_is_renamed() {
    let store = LibraryStore::open_in_memory().unwrap();
    let nonce = SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .unwrap()
        .as_nanos();
    let temp_dir = std::env::temp_dir().join(format!(
        "shrovia-core-rename-test-{}-{nonce}",
        std::process::id()
    ));
    let library_dir = temp_dir.join("library");
    let cache_dir = temp_dir.join("cache");
    std::fs::create_dir_all(&library_dir).unwrap();
    std::fs::create_dir_all(&cache_dir).unwrap();
    let fixture =
        std::path::Path::new(env!("CARGO_MANIFEST_DIR")).join("../fixtures/tagged_book.mp3");
    let original = library_dir.join("original.mp3");
    let renamed = library_dir.join("renamed.mp3");
    std::fs::copy(fixture, &original).unwrap();

    store
        .scan_folder(
            library_dir.to_string_lossy().into_owned(),
            cache_dir.to_string_lossy().into_owned(),
        )
        .unwrap();
    let book = store.list_books().unwrap().remove(0);
    store
        .save_playback_state(PlaybackState {
            book_id: book.book_id.clone(),
            position_ms: 90_000,
            duration_ms: book.duration_ms,
            updated_at: 456,
        })
        .unwrap();
    store
        .add_bookmark(book.book_id.clone(), 30_000, Some("keep me".to_string()))
        .unwrap();

    std::fs::rename(&original, &renamed).unwrap();
    store
        .scan_folder(
            library_dir.to_string_lossy().into_owned(),
            cache_dir.to_string_lossy().into_owned(),
        )
        .unwrap();

    let relocated = store.list_books().unwrap().remove(0);
    assert_eq!(relocated.book_id, book.book_id);
    assert_eq!(relocated.file_path, renamed.to_string_lossy());
    assert_eq!(
        store
            .playback_state(book.book_id.clone())
            .unwrap()
            .unwrap()
            .position_ms,
        90_000
    );
    assert_eq!(store.list_bookmarks(book.book_id).unwrap().len(), 1);
    std::fs::remove_dir_all(temp_dir).unwrap();
}

#[test]
fn stale_mapping_version_forces_reparse_and_heals_titles() {
    let store = LibraryStore::open_in_memory().unwrap();
    let nonce = SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .unwrap()
        .as_nanos();
    let temp_dir = std::env::temp_dir().join(format!(
        "shrovia-core-reparse-test-{}-{nonce}",
        std::process::id()
    ));
    let library_dir = temp_dir.join("library");
    let cache_dir = temp_dir.join("cache");
    std::fs::create_dir_all(&library_dir).unwrap();
    std::fs::create_dir_all(&cache_dir).unwrap();
    let fixture =
        std::path::Path::new(env!("CARGO_MANIFEST_DIR")).join("../fixtures/tagged_book.mp3");
    std::fs::copy(fixture, library_dir.join("tagged_book.mp3")).unwrap();

    let expected_version = METADATA_MAPPING_VERSION.to_string();
    let scan = || {
        store.scan_folder(
            library_dir.to_string_lossy().into_owned(),
            cache_dir.to_string_lossy().into_owned(),
        )
    };

    // First scan parses the file and stamps the current mapping version.
    assert_eq!(scan().unwrap().added_count, 1);
    let book = store.list_books().unwrap().remove(0);
    assert_eq!(book.title, "The Test Book");
    assert_eq!(
        store
            .setting(METADATA_MAPPING_VERSION_KEY.to_string())
            .unwrap()
            .as_deref(),
        Some(expected_version.as_str())
    );

    // Poison the title the way an old mapping would have left it, pin an
    // old version, and record known added/played markers.
    store
        .upsert_book(BookSummary {
            title: "Stale Title".to_string(),
            added_at: 100,
            last_played_at: Some(200),
            ..book.clone()
        })
        .unwrap();
    store
        .set_setting(METADATA_MAPPING_VERSION_KEY.to_string(), "1".to_string())
        .unwrap();

    // Next scan re-parses despite the file being unchanged: the title is
    // healed while added_at/last_played_at survive via MIN/COALESCE.
    assert_eq!(scan().unwrap().added_count, 1);
    let healed = store.list_books().unwrap().remove(0);
    assert_eq!(healed.book_id, book.book_id);
    assert_eq!(healed.title, "The Test Book");
    assert_eq!(healed.added_at, 100);
    assert_eq!(healed.last_played_at, Some(200));
    assert_eq!(
        store
            .setting(METADATA_MAPPING_VERSION_KEY.to_string())
            .unwrap()
            .as_deref(),
        Some(expected_version.as_str())
    );

    // A further scan with nothing changed parses nothing again.
    assert_eq!(scan().unwrap().added_count, 0);
    std::fs::remove_dir_all(temp_dir).unwrap();
}

#[test]
fn store_lists_chapters_for_book() {
    let store = LibraryStore::open_in_memory().unwrap();
    let book = sample_book();
    store.upsert_book(book.clone()).unwrap();

    let chapters = store.list_chapters("book-1".to_string()).unwrap();
    assert!(chapters.is_empty());
}

#[test]
fn store_round_trips_bookmarks_with_notes() {
    let store = LibraryStore::open_in_memory().unwrap();
    let book = sample_book();
    store.upsert_book(book.clone()).unwrap();

    let first = store
        .add_bookmark(book.book_id.clone(), 10_000, Some("Intro".to_string()))
        .unwrap();
    let second = store
        .add_bookmark(book.book_id.clone(), 25_000, None)
        .unwrap();

    let bookmarks = store.list_bookmarks(book.book_id.clone()).unwrap();
    assert_eq!(bookmarks.len(), 2);
    assert_eq!(bookmarks[0].position_ms, 10_000);
    assert_eq!(bookmarks[0].note.as_deref(), Some("Intro"));
    assert_eq!(bookmarks[1].position_ms, 25_000);

    store
        .update_bookmark_note(first, Some("Chapter one".to_string()))
        .unwrap();
    assert_eq!(
        store.list_bookmarks(book.book_id.clone()).unwrap()[0]
            .note
            .as_deref(),
        Some("Chapter one")
    );

    store.delete_bookmark(second).unwrap();
    assert_eq!(store.list_bookmarks(book.book_id).unwrap().len(), 1);
}

#[test]
fn store_round_trips_playback_speed_and_settings() {
    let store = LibraryStore::open_in_memory().unwrap();
    let book = sample_book();
    store.upsert_book(book.clone()).unwrap();

    assert_eq!(store.playback_speed(book.book_id.clone()).unwrap(), 1.0);
    store
        .save_playback_state(PlaybackState {
            book_id: book.book_id.clone(),
            position_ms: 1_000,
            duration_ms: book.duration_ms,
            updated_at: 1,
        })
        .unwrap();
    store
        .save_playback_speed(book.book_id.clone(), 1.5)
        .unwrap();
    assert_eq!(store.playback_speed(book.book_id).unwrap(), 1.5);

    assert_eq!(store.setting("sleep_timer".to_string()).unwrap(), None);
    store
        .set_setting("sleep_timer".to_string(), "15".to_string())
        .unwrap();
    assert_eq!(
        store.setting("sleep_timer".to_string()).unwrap().as_deref(),
        Some("15")
    );
}

#[test]
fn store_toggles_favorite_without_touching_playback_state() {
    let store = LibraryStore::open_in_memory().unwrap();
    let book = sample_book();
    store.upsert_book(book.clone()).unwrap();
    store
        .save_playback_state(PlaybackState {
            book_id: book.book_id.clone(),
            position_ms: 90_000,
            duration_ms: book.duration_ms,
            updated_at: 456,
        })
        .unwrap();

    assert!(!store.list_books().unwrap()[0].is_favorite);
    store.set_favorite(book.book_id.clone(), true).unwrap();
    let marked = store.list_books().unwrap().remove(0);
    assert!(marked.is_favorite);
    // Progress join rides along on the same listing.
    assert_eq!(marked.resume_position_ms, Some(90_000));

    store.set_favorite(book.book_id.clone(), false).unwrap();
    assert!(!store.list_books().unwrap()[0].is_favorite);
    // Playback position is untouched by favorite toggles.
    assert_eq!(
        store
            .playback_state(book.book_id)
            .unwrap()
            .unwrap()
            .position_ms,
        90_000
    );
}

#[test]
fn prepare_resume_clamps_position_exceeding_duration() {
    let store = LibraryStore::open_in_memory().unwrap();
    let book = sample_book();
    store.upsert_book(book.clone()).unwrap();
    store
        .save_playback_state(PlaybackState {
            book_id: book.book_id.clone(),
            position_ms: book.duration_ms + 500_000,
            duration_ms: book.duration_ms,
            updated_at: 789,
        })
        .unwrap();

    let prepared = store
        .prepare_resume(book.book_id, "smart_rewind".to_string(), 15_000)
        .unwrap();
    assert_eq!(prepared.saved_position_ms, Some(book.duration_ms));
    assert_eq!(prepared.resume_position_ms, Some(book.duration_ms - 15_000));
}

#[test]
fn cancelled_scan_persists_nothing_and_returns_none() {
    let database = Mutex::new(Database::open_in_memory().unwrap());
    let scan_lock = Mutex::new(());
    let cancelled = AtomicBool::new(true);
    let nonce = SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .unwrap()
        .as_nanos();
    let temp_dir = std::env::temp_dir().join(format!("shrovia-core-cancel-test-{nonce}"));
    std::fs::create_dir_all(&temp_dir).unwrap();

    let result = scan_and_persist_cancellable(
        &database,
        &scan_lock,
        temp_dir.to_string_lossy().into_owned(),
        temp_dir.to_string_lossy().into_owned(),
        &cancelled,
    )
    .unwrap();

    assert!(result.is_none());
    let database = database.lock().unwrap();
    assert!(database.list_books().unwrap().is_empty());
    assert!(database.scan_state().unwrap().is_none());
    drop(database);
    std::fs::remove_dir_all(temp_dir).unwrap();
}
