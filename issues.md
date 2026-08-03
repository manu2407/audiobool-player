# Audiobool Backend Audit - Issue Tracker

Generated from parallel crate audits. Each issue references `crate/file:line`.

---

## 🔴 Critical (Release Blockers)

### DB: WAL Mode Missing
- **File**: `crates/db/src/lib.rs:182`
- **Issue**: Only `PRAGMA foreign_keys = ON;` set. No `journal_mode = WAL`, `synchronous = NORMAL`, `cache_size`, `temp_store = MEMORY`, `mmap_size`.
- **Impact**: No concurrent readers/writers; poor write performance; crash safety risk.
- **Fix**: Add pragmas in `from_connection()`.

### DB: Migration v5 Missing (Metadata Columns)
- **File**: `crates/db/src/lib.rs:8,10-94`
- **Issue**: `CURRENT_SCHEMA_VERSION = 4` but requirement specifies v5 with new columns:
  - `books`: `album`, `publisher`, `genre`, `year`, `description`
  - `book_files`: `bitrate`, `sample_rate`
- **Impact**: Scanner metadata (album, publisher, etc.) cannot be persisted.
- **Fix**: Add migration v5 with `ALTER TABLE` statements; bump version to 5.

### DB: `save_playback_speed` Overwrites Position/Duration
- **File**: `crates/db/src/lib.rs:478-489`
- **Issue**: When inserting new playback_state row for speed-only update, uses `position_ms=0, duration_ms=0`.
- **Impact**: Resets playback position to 0 when changing speed.
- **Fix**: Upsert preserving existing position/duration, or read-then-upsert.

### DB: `PlaybackRecord` Missing `playback_speed` Field
- **File**: `crates/db/src/lib.rs:134-140`
- **Issue**: Struct doesn't include `playback_speed` added in migration v4.
- **Impact**: Type-safe access to speed field missing.
- **Fix**: Add `pub playback_speed: f64` to `PlaybackRecord`.

### Core: Search/Sort Not Pushed to SQL
- **File**: `crates/core/src/lib.rs:71-81`
- **Issue**: `list_books()` fetches all rows then filters/sorts in Rust.
- **Impact**: O(N) memory + CPU for large libraries; no pagination.
- **Fix**: Add `query`, `sort`, `desc` params; build dynamic SQL with `LIKE` + `ORDER BY`.

### Metadata: "comment" Key Maps to Description (Wrong)
- **File**: `crates/metadata/src/custom.rs:83`
- **Issue**: `matches_description_key("comment")` returns `true` — ID3 COMM frame incorrectly treated as description.
- **Impact**: "comment" tag pollutes description field.
- **Fix**: Remove `"comment"`, `"comments"` from description matchers.

---

## 🟠 High Priority

### Library: Parallelism Artificially Capped at 2 Threads
- **File**: `crates/library/src/scanner.rs:284`
- **Issue**: `.clamp(1, dirty.len()).min(2)` — hard cap regardless of CPU count.
- **Impact**: Underutilizes multi-core devices; slower large-folder scans.
- **Fix**: Remove `.min(2)` or make configurable.

### DB: `now_ms()` Silent Failure
- **File**: `crates/db/src/lib.rs:534-539`
- **Issue**: Returns `0` on `SystemTime` error (pre-1970, clock issues).
- **Impact**: Timestamps of 0 = epoch; breaks ordering.
- **Fix**: Propagate error or panic; use `unwrap_or_else` with monotonic fallback.

### Core: `BookSummary` DTO Missing New Metadata Fields
- **File**: `crates/core/src/models.rs:6-21`
- **Issue**: No `album`, `publisher`, `genre`, `year`, `description`, `bitrate_kbps`, `sample_rate_hz`.
- **Impact**: Flutter can't display enriched metadata.
- **Fix**: Add fields to `BookSummary`; update `From<BookRecord>`.

### Metadata: Cover Art Cache Write-Once (Good) but Flutter Uses `Image.asset`
- **File**: `apps/flutter/lib/core/ui/cover_art.dart:38`
- **Issue**: `Image.asset(path!)` but path is absolute file path from Rust cache.
- **Impact**: Cover art doesn't render.
- **Fix**: Change to `Image.file(File(path!))` — **already fixed in recent commit**.

---

## 🟡 Medium Priority

### Library: No Final Progress Tick (`processed == total`)
- **File**: `crates/library/src/scanner.rs:311-322`
- **Issue**: Last tick has `processed = total - 1`, `current = Some(last_file)`. No tick with `processed == total && current == None`.
- **Impact**: UI can't show "scan complete" deterministically.
- **Fix**: Emit final tick after loop with `current = None`.

### Library: `removed` Count Always 0 in Progress Ticks
- **File**: `crates/library/src/scanner.rs:319`
- **Issue**: `removed` computed after main loop but progress ticks don't reflect it.
- **Impact**: Progress UI shows `removed: 0` until scan finishes.
- **Fix**: Include `removed` in final tick.

### Library: `supported_formats()` Public but Unused
- **File**: `crates/library/src/scanner.rs:388-397`
- **Issue**: Only used in tests; exposes internal format list.
- **Fix**: Add `#[cfg(test)]` or make private.

### Fingerprinting: No `Fingerprint` Newtype
- **File**: `crates/fingerprinting/src/lib.rs:57`
- **Issue**: Returns `String` (hex) directly; no type safety vs other strings.
- **Fix**: `pub struct Fingerprint(String);` with `Deref`, `Hash`, `Eq`.

### Fingerprinting: No Async Variant
- **File**: `crates/fingerprinting/src/lib.rs:66`
- **Issue**: Sync I/O blocks async runtimes (tokio).
- **Fix**: Add `fingerprint_file_async` behind `tokio` feature flag.

### DB: Missing Performance Pragmas
- **File**: `crates/db/src/lib.rs:182`
- **Issue**: No `synchronous = NORMAL`, `cache_size = -32000`, `temp_store = MEMORY`, `mmap_size = 268435456`.
- **Impact**: Suboptimal read/write performance.
- **Fix**: Add to `execute_batch` in `from_connection`.

### DB: `chapter_index` Potential Truncation
- **File**: `crates/db/src/lib.rs:401-408`
- **Issue**: `INTEGER` read into `usize` via `i64` cast; on 32-bit, >2^31 overflows.
- **Fix**: Use `i64` throughout or add `as usize` with debug_assert.

---

## 🟢 Low Priority / Nice to Have

| Issue | File | Fix |
|-------|------|-----|
| Hidden files (`.DS_Store`) walked then discarded | `crates/library/src/scanner.rs:334` | Filter at walker level |
| Case-sensitive extension matching | `crates/library/src/scanner.rs:345` | Verify `format::from_path` handles `.MP3` |
| TOCTOU between walk and fast-path | `crates/library/src/scanner.rs:106-118` | Acceptable for user-initiated scans |
| Channel unbounded in `run_parallel` | `crates/library/src/scanner.rs:287` | Use bounded channel or semaphore |
| `Fingerprint` collision trade-off undocumented | `crates/fingerprinting/src/lib.rs:60-65` | Add doc comment |
| Symlink handling untested | `crates/library/src/scanner.rs:330` | Add test with `follow_links(false)` |
| Unicode paths untested | `crates/library/src/scanner.rs:344` | Add test with unicode dir names |
| Permission errors silently skipped | `crates/library/src/scanner.rs:348-349` | Log or report as `ScanFailure` |
| Empty folder scan untested | — | Add test |
| Migration upgrade path untested | `crates/db/src/lib.rs:626-776` | Add v1→v2→v3→v4→v5 test |
| `save_playback_speed` preserves position | `crates/db/src/lib.rs:478-489` | Test data integrity |
| `list_books` pagination | `crates/db/src/lib.rs:254-269` | Add `LIMIT/OFFSET` params |

---

## ✅ Already Fixed (Recent Commits)

| Issue | Fix Commit |
|-------|------------|
| Cover art: `Image.asset` → `Image.file` | `apps/flutter/lib/core/ui/cover_art.dart` |
| Playback: `_persistNow()` called before `_bookId` set | `apps/flutter/lib/playback/player_controller.dart` |
| Library: Borrow-check in parallel scanner | `crates/library/src/scanner.rs` (thread::scope) |
| Metadata: "comment" → description mapping | `crates/metadata/src/custom.rs:83` |
| Android: MANAGE_EXTERNAL_STORAGE + FOREGROUND_SERVICE | `apps/flutter/android/app/src/main/AndroidManifest.xml` |
| Background audio: `audio_service` full lifecycle | `apps/flutter/lib/playback/*`, `main.dart`, `MainActivity.kt` (2026-08-03) |
| Player header: Chapter button + overflow menu | `apps/flutter/lib/features/player/player_page.dart` |
| Release: notification icons stripped by R8 resource shrinking | `android/gradle.properties` → `shrink=false` (2026-08-03) |
| Preloaded asset book removed (APK 219→92 MB) | `assets/preloaded/` + `rust_library_repository.dart` (2026-08-03) |

---

## ✅ Resolved 2026-08-03 (Notification pipeline)

| Issue | Fix |
|-------|-----|
| Media notification had no visible play/pause or seek buttons | `audio_service` icons were stripped from the release APK by Flutter's default R8 resource shrinking; fixed with `shrink=false` + manifest `<meta-data>` reference for `ic_notification` |
| No ±30s buttons in the notification | `MediaControl.rewind`/`fastForward` added to `playbackState.controls` with `onRewind`/`onFastForward` handlers |
| Notification showed default launcher icon | Custom monochrome headphones drawable `ic_notification.xml` + `notificationColor` from the restored custom accent |

---

## 📋 Test Checklist for Release

### Fingerprinting
- [ ] Empty file (0 bytes)
- [ ] File = 1 MiB (HEAD_BYTES)
- [ ] File = 1152 KiB (HEAD_BYTES + TAIL_BYTES boundary)
- [ ] Permission denied error
- [ ] Concurrent modification during read

### Library
- [ ] Hidden directory (`.git`, `.Trash`) skipped
- [ ] Symlink not followed
- [ ] Unicode path names
- [ ] Permission error on `entry.metadata()`
- [ ] Empty folder
- [ ] Progress tick count = candidate count
- [ ] Final tick has `processed == total`

### DB
- [ ] Migration v1→v2→v3→v4→v5 upgrade
- [ ] `save_playback_speed` preserves position/duration
- [ ] FK cascade on `remove_file` (all 4 child tables)
- [ ] WAL mode enabled + pragmas applied
- [ ] `chapter_index` > 2^31 handled

### Metadata
- [ ] "comment" tag rejected from description
- [ ] Cover cache write-once (second scan no rewrite)
- [ ] Chapter fallback: synthetic when no embedded
- [ ] Custom tags: TXXX, iTunes `----:`, Vorbis

### Core
- [ ] `list_books(query, sort, desc)` uses SQL
- [ ] `scan_folder` streams progress via `StreamSink`
- [ ] `BookSummary` includes all v5 metadata fields
- [x] Background audio notification appears (done 2026-08-03)
- [x] Notification buttons: play/pause, ±30s, chapter skip (done 2026-08-03)
- [ ] Sleep timer notification updates

---

## 🚀 Next Steps

1. **Fix Critical DB issues** (WAL, migration v5, playback_speed bug)
2. **Push search/sort to SQL** in Core
3. **Remove parallelism cap** in Library
4. **Add final progress tick** in Library
5. **Run full test suite** + manual device test
6. **Build release APK** and verify cold start < 1s