//! Golden-fixture contract tests for the core DTOs that cross the JNI
//! bridge (see contracts/jni/ at the repo root, docs/JNI_BRIDGE.md).
//!
//! The fixtures are the cross-language source of truth: the Kotlin unit
//! tests decode the same files into the Kotlin models. Field order is
//! irrelevant — comparison is on parsed `serde_json::Value`s.
//!
//! `JsonResponse<T>` envelope serialization is covered by unit tests inside
//! crates/jni/src/lib.rs (`#[cfg(test)]`), because that type is private to
//! the cdylib crate and is not nameable from an integration test; the
//! envelope *fixtures* are additionally shape-checked here.

use std::path::PathBuf;

fn fixture_value(name: &str) -> serde_json::Value {
    // crates/jni -> repo root is two levels up.
    let path = PathBuf::from(env!("CARGO_MANIFEST_DIR"))
        .join("../../contracts/jni")
        .join(name);
    let text = std::fs::read_to_string(&path)
        .unwrap_or_else(|e| panic!("failed to read {}: {e}", path.display()));
    serde_json::from_str(&text)
        .unwrap_or_else(|e| panic!("invalid JSON in {}: {e}", path.display()))
}

fn golden_book() -> shrovia_core::BookSummary {
    shrovia_core::BookSummary {
        book_id: "book-0001".to_string(),
        file_path: "/library/The Left Hand of Darkness.m4b".to_string(),
        fingerprint: "fp-0123456789abcdef".to_string(),
        title: "The Left Hand of Darkness".to_string(),
        author: Some("Ursula K. Le Guin".to_string()),
        album: Some("The Left Hand of Darkness".to_string()),
        narrator: Some("George Guidall".to_string()),
        series: Some("Hainish Cycle".to_string()),
        series_position: Some(4.0),
        publisher: Some("Recorded Books".to_string()),
        genre: Some("Science Fiction".to_string()),
        year: Some("2000".to_string()),
        description: Some("A lone envoy journeys across the frozen planet Gethen.".to_string()),
        duration_ms: 46_800_000,
        format: "m4b".to_string(),
        bitrate_kbps: Some(128),
        sample_rate_hz: Some(44_100),
        cover_art_path: Some("/library/covers/left-hand-of-darkness.jpg".to_string()),
        file_size: 749_000_000,
        modified_at: 1_750_000_000_000,
        added_at: 1_751_000_000_000,
        last_played_at: Some(1_760_000_000_000),
        resume_position_ms: Some(12_345_678),
        is_favorite: true,
    }
}

#[test]
fn book_summary_matches_golden_fixture() {
    let actual = serde_json::to_value(golden_book()).expect("BookSummary serializes");
    assert_eq!(actual, fixture_value("book_summary.json"));
}

#[test]
fn library_watch_event_matches_golden_fixture() {
    // shrovia_core::LibraryWatchEvent is re-exported from crates/core/src/models.rs.
    let event = shrovia_core::LibraryWatchEvent {
        changed_paths: vec![
            "/library/The Left Hand of Darkness.m4b".to_string(),
            "/library/new-book.m4b".to_string(),
        ],
        added_count: 1,
        removed_count: 0,
        duplicate_count: 1,
        failure_count: 0,
        error: None,
    };
    let actual = serde_json::to_value(&event).expect("LibraryWatchEvent serializes");
    assert_eq!(actual, fixture_value("library_watch_event.json"));
}

#[test]
fn json_response_fixtures_have_envelope_shape() {
    let book = fixture_value("book_summary.json");

    let success = fixture_value("json_response_success.json");
    assert_eq!(success["ok"], serde_json::Value::Bool(true));
    assert_eq!(success["data"], book);
    assert!(
        !success
            .as_object()
            .expect("success fixture is an object")
            .contains_key("error"),
        "success envelope must omit the error key"
    );

    let error = fixture_value("json_response_error.json");
    assert_eq!(error["ok"], serde_json::Value::Bool(false));
    assert_eq!(
        error["error"],
        serde_json::Value::String("library folder does not exist: /library".to_string())
    );
    assert!(
        !error
            .as_object()
            .expect("error fixture is an object")
            .contains_key("data"),
        "error envelope must omit the data key (Rust skip_serializing_if)"
    );
}
