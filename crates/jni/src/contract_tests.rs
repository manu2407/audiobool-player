//! Golden envelope tests: `JsonResponse` is private to this cdylib
//! crate, so its serialization is pinned here against the same
//! contracts/jni/ fixtures the Kotlin tests decode (docs/JNI_BRIDGE.md).

use crate::envelope::{JsonResponse, ALLOC_ERROR_JSON, SERIALIZE_ERROR_JSON};

fn fixture_value(name: &str) -> serde_json::Value {
    // crates/jni -> repo root is two levels up.
    let path = std::path::PathBuf::from(env!("CARGO_MANIFEST_DIR"))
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
fn json_response_success_matches_golden_fixture() {
    let actual = serde_json::to_value(JsonResponse::success(golden_book())).expect("serializes");
    assert_eq!(actual, fixture_value("json_response_success.json"));
    assert!(
        !actual
            .as_object()
            .expect("envelope is an object")
            .contains_key("error"),
        "success envelope must omit the error key"
    );
}

#[test]
fn json_response_error_matches_golden_fixture_and_omits_data() {
    let actual = serde_json::to_value(JsonResponse::<shrovia_core::BookSummary>::error(
        "library folder does not exist: /library".to_string(),
    ))
    .expect("serializes");
    assert_eq!(actual, fixture_value("json_response_error.json"));
    assert!(
        !actual
            .as_object()
            .expect("envelope is an object")
            .contains_key("data"),
        "error envelope must omit the data key (skip_serializing_if)"
    );
}

#[test]
fn static_error_envelopes_are_valid_error_json() {
    for raw in [SERIALIZE_ERROR_JSON, ALLOC_ERROR_JSON] {
        let value: serde_json::Value =
            serde_json::from_str(raw).expect("static envelope is valid JSON");
        assert_eq!(value["ok"], serde_json::Value::Bool(false));
        assert!(
            value["error"].is_string(),
            "static envelope carries an error string"
        );
        assert!(
            !value
                .as_object()
                .expect("envelope is an object")
                .contains_key("data"),
            "static error envelope must omit the data key"
        );
    }
}
