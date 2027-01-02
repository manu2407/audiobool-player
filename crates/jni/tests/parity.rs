//! JNI parity contract test (offline, no JVM needed).
//!
//! Reads BOTH sides at test time and asserts the set of Kotlin
//! `external fun NAME(` declarations in NativeBridge.kt equals the set of
//! Rust `Java_com_shrovia_player_bridge_NativeBridge_NAME` exports in
//! crates/jni/src (lib.rs + settings.rs + store.rs + callback.rs). Simple
//! line scanning only — no regex dependency.

use std::collections::BTreeSet;
use std::path::PathBuf;

fn manifest_dir() -> PathBuf {
    PathBuf::from(env!("CARGO_MANIFEST_DIR"))
}

fn read(path: &PathBuf) -> String {
    std::fs::read_to_string(path)
        .unwrap_or_else(|e| panic!("failed to read {}: {e}", path.display()))
}

fn kotlin_external_names() -> BTreeSet<String> {
    // crates/jni -> repo root is two levels up.
    let path = manifest_dir()
        .join("../../apps/android/app/src/main/kotlin/com/shrovia/player/bridge/NativeBridge.kt");
    let mut names = BTreeSet::new();
    for line in read(&path).lines() {
        let trimmed = line.trim();
        if let Some(rest) = trimmed.strip_prefix("external fun ") {
            if let Some(paren) = rest.find('(') {
                names.insert(rest[..paren].trim().to_string());
            }
        }
    }
    names
}

fn rust_export_names() -> BTreeSet<String> {
    let src = manifest_dir().join("src");
    const MARKER: &str = "Java_com_shrovia_player_bridge_NativeBridge_";
    let mut names = BTreeSet::new();
    for path in ["callback.rs", "lib.rs", "settings.rs", "store.rs"] {
        for line in read(&src.join(path)).lines() {
            if let Some(start) = line.find(MARKER) {
                let rest = &line[start + MARKER.len()..];
                if let Some(paren) = rest.find('(') {
                    names.insert(rest[..paren].trim().to_string());
                }
            }
        }
    }
    names
}

#[test]
fn jni_method_sets_match_between_kotlin_and_rust() {
    let kotlin = kotlin_external_names();
    let rust = rust_export_names();

    let only_in_kotlin: Vec<&String> = kotlin.difference(&rust).collect();
    let only_in_rust: Vec<&String> = rust.difference(&kotlin).collect();

    assert!(
        only_in_kotlin.is_empty() && only_in_rust.is_empty(),
        "JNI method parity mismatch (kotlin={}, rust={}):\n\
         declared in Kotlin (NativeBridge.kt) but missing Rust export: {only_in_kotlin:?}\n\
         exported in Rust (crates/jni/src) but missing Kotlin declaration: {only_in_rust:?}",
        kotlin.len(),
        rust.len(),
    );
    assert_eq!(
        kotlin.len(),
        31,
        "expected 31 Kotlin external funs, got {kotlin:?}"
    );
    assert_eq!(rust.len(), 31, "expected 31 Rust JNI exports, got {rust:?}");
    assert_eq!(kotlin, rust);
}
