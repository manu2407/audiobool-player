# CODING_STANDARDS.md

## 1. General standards

- Keep modules small.
- Keep responsibilities narrow.
- Prefer readable code over clever code.
- Prefer explicit behavior over hidden behavior.
- Do not add features to a module just because the module is nearby.
- Do not edit unrelated code.

---

## 2. Required project boundaries

### Rust
Rust owns:
- playback state logic
- library indexing
- metadata parsing
- bookmark logic
- resume logic
- sync logic
- backup logic
- conversion helpers
- search indexing
- database orchestration

Rust should be safe-first.

Allowed Rust foundation for version 1:
- `flutter_rust_bridge`
- `rusqlite`
- `serde`
- `serde_json`
- `tokio`
- `walkdir`
- `notify`
- `blake3`
- `lofty`
- `symphonia`
- `axum`
- `reqwest`
- `rustls`
- `mdns-sd`
- `anyhow`
- `thiserror`

If a new Rust dependency is proposed, justify it before adding it.

### Flutter
Flutter owns:
- screens
- widgets
- routing
- presentation
- UI state
- platform integration
- native playback integration on platforms where that is the correct integration boundary

Allowed Flutter packages for version 1:
- `just_audio`
- `audio_service`
- `media_kit`
- `integration_test`

Flutter should not carry core business logic.

---

## 3. Rust standards

- Use safe Rust whenever possible.
- Avoid unnecessary allocations.
- Avoid unnecessary cloning.
- Make ownership clear.
- Explain every `unsafe` block.
- Keep hot paths simple.
- Prefer small functions.
- Prefer testable pure functions for logic.
- Run formatting and linting before a feature is marked ready.
- Prefer explicit error types over vague failures.

---

## 4. Flutter standards

- Keep widgets small and reusable.
- Use composition over giant widgets.
- Do not put heavy business logic inside UI widgets.
- Build UI that is clean, modern, and fast.
- Keep rendering responsive during background work.
- Separate screen state from business state.
- Do not hide playback, scan, or sync policy inside UI code.

---

## 5. Storage and data standards

- Use SQLite for local metadata and state.
- Treat file paths, fingerprints, and identifiers carefully.
- Avoid rescanning the whole library when only incremental updates are needed.
- Keep sync data small unless the user explicitly starts file transfer.
- Keep the database schema stable and versioned.

---

## 6. Testing standards

Every feature must include:
- unit tests
- edge-case review
- failure-path handling

When relevant, include:
- integration tests
- performance checks
- regression tests

Core code paths should have tests before the feature is declared complete.

---

## 7. Benchmark awareness

If code touches:
- startup
- scanning
- playback
- sync
- search
- conversion
- background processing

then the change must be benchmarked or explicitly justified as not performance-sensitive.

---

## 8. Review standards

Before merging:
- the change must be understandable
- the design must be documented
- the code must match the spec
- the tests must pass
- the benchmarks must be acceptable
- the implementation must not introduce hidden complexity

---

## 9. API and module documentation

Public APIs should explain:
- what the function does
- what it expects
- what it returns
- failure behavior
- performance implications when relevant

---

## 10. Change discipline

If a better design exists:
- propose it first
- do not silently replace the existing design

If the scope is unclear:
- ask a question
- do not guess

---

## 11. Definition of a healthy patch

A patch is healthy when:
- it is small enough to review
- it solves one problem
- it does not create a second hidden problem
- it is tested
- it is benchmarked when appropriate
- it is easy to explain to future maintainers
