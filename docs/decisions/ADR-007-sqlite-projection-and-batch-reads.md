# ADR-007: Split SQLite repository modules, project list queries, and batch settings reads

## Status

Accepted

## Date

2026-11-27

## Context

`crates/db/src/lib.rs` had grown into a single 1,866-line file mixing schema migrations, book queries, playback state, settings, and download tracking. In addition, list queries pulled full long-text fields (`publisher`, `genre`, `year`, `description`) on every library load, `SettingsViewModel` issued sequential single-key SQLite lookups on screen open, and common `list_books` / `book_files` lookups lacked covering composite indexes.

## Decision

- Split `crates/db/src/lib.rs` into focused domain modules (`schema.rs`, `models.rs`, `books.rs`, `playback.rs`, `settings.rs`, `downloads.rs`, and `tests.rs`).
- Advance the SQLite schema to v12 by adding `book_files_book_id_path_idx` and `books_added_at_idx`.
- Project `BOOK_LIST_SELECT` in list queries (omitting `publisher`, `genre`, `year`, `description`) and add `book_details()` across `shrovia-db`, `shrovia_core`, `shrovia_jni`, and `NativeBridge` for lazy hydration when `BookDetailsSheet` opens.
- Add `all_settings()` to load all key/value settings in one SQLite round trip for `SettingsViewModel.loadSettings()`.

## Consequences

- Library list scans read smaller rows and use the v12 indexes without temporary B-tree sorting (`EXPLAIN QUERY PLAN` verified).
- Database maintenance is isolated by domain module without changing external behavior or SQLite data compatibility.
