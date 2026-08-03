# ADR-003: Persist playback memory in Rust-owned SQLite

## Status

Accepted

## Date

2026-08-02

## Context

The player can load and control an audiobook, but closing the app loses the
current position. Resume behavior must work across Flutter launches and across
all supported platforms, so playback memory belongs beside the library store
in Rust rather than in widget-local state.

## Decision

- Add schema migration 3 with one `playback_state` row per `book_id`.
- Store `position_ms`, `duration_ms`, and `updated_at`; progress is derived as
  `position_ms / duration_ms` to avoid duplicated state.
- Save playback state transactionally and update `books.last_played_at` in the
  same transaction.
- Delete playback state automatically when its book is removed through the
  foreign-key cascade.
- Expose raw state plus a resume operation through `LibraryStore`.
- Apply caller-provided smart rewind during resume, clamped to a maximum of
  30 seconds. The product default can use 15 seconds.

## Alternatives considered

### Flutter-only preferences

Rejected because positions would be disconnected from the Rust-owned library
database and would need a second persistence format on every platform.

### Store a floating-point progress value

Rejected because duration and timestamp already produce an exact enough ratio;
storing both would allow them to disagree.

### Always rewind by a fixed hard-coded amount

Rejected because the resume API should allow product settings to choose a
rewind value while protecting against excessive rewinds.

## Consequences

- The raw saved position can be restored exactly.
- Resume callers can request smart rewind without mutating the saved position.
- Flutter bridge bindings must be regenerated when the workspace is buildable
  under `flutter_rust_bridge_codegen`; normal Rust workspace tests cover the
  implementation independently.
