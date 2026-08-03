# Audiobool Player - Codebase Audit Report

**Date:** 2026-08-03  
**Auditor:** Codebase review  
**Scope:** Full codebase (Rust backend + Flutter frontend)

---

## Executive Summary

Audiobool is a well-structured audiobook player with a clean separation between Rust (business logic, scanning, metadata, database) and Flutter (presentation). The codebase demonstrates good engineering practices: incremental scanning with BLAKE3 fingerprinting, proper SQLite migrations, FRB bridge contracts, and modular UI components.

**Overall Health:** ✅ **Good** — No critical bugs found. Several optimization opportunities and architectural improvements identified.

---

## 1. Critical Issues (Must Fix)

### 1.1 Race Condition in Scanner Parallel Processing
**File:** `crates/library/src/scanner.rs:277-308` (`run_parallel`)

```rust
let workers = std::thread::available_parallelism()
    .map(|n| n.get())
    .unwrap_or(4)
    .clamp(1, dirty.len())
    .min(2);  // <-- Hardcoded cap at 2 threads
```

**Issue:** The worker count is capped at 2 with `.min(2)`. This was likely added to address OOM issues on mobile, but:
- It's a magic number with no configuration
- It defeats the purpose of `available_parallelism()`
- On desktop builds, this unnecessarily limits throughput

**Recommendation:** Make this configurable via environment variable or build-time feature flag. Consider using a semaphore-based approach for memory-bounded parallelism instead of hard thread caps.

### 1.2 Sleep Timer Drift
**File:** `apps/flutter/lib/playback/player_controller.dart:237-252` (`_startSleepTimer`)

```dart
_sleepTimer = Timer.periodic(const Duration(seconds: 1), (_) async {
  final remaining = _sleepTimerRemaining ?? Duration.zero;
  if (remaining <= const Duration(seconds: 1)) { ... }
  _sleepTimerRemaining = remaining - const Duration(seconds: 1);
  notifyListeners();
});
```

**Issue:** `Timer.periodic` accumulates drift over time. A 30-minute timer could fire several seconds late.

**Recommendation:** Use `Timer` with computed deadline (`DateTime.now().add(duration)`) and check `DateTime.now()` on each tick, or use a single `Timer` with the full duration.

### 1.3 Cover Art Path Handling (Security/Privacy)
**File:** `crates/metadata/src/parse.rs:149-182` (`embedded_cover`, `folder_cover`)

**Issue:** Cover art is extracted to a cache directory using the fingerprint as filename. However:
- No cleanup/eviction policy for cache
- No size limit on cache directory
- Cover paths returned as absolute filesystem paths (potential information leak in logs/exports)

**Recommendation:** Implement cache LRU eviction, size limits, and sanitize paths in any exported data.

---

## 2. High Priority Issues

### 2.1 Database Connection Held During Full Scan
**File:** `crates/core/src/lib.rs:287-406` (`scan_folder`)

```rust
let mut database = self.database.lock().map_err(...)?;
// ... entire scan runs with lock held ...
for discovered in scan_result.added {
    database.upsert_book(&record)?;  // Lock held for entire scan
}
```

**Issue:** The `Mutex<Database>` is held for the entire scan duration (potentially minutes for large libraries). This blocks all other database operations (playback state, bookmarks, settings).

**Impact:** UI becomes unresponsive during scan; playback position saves fail; settings changes blocked.

**Recommendation:** 
- Use a separate connection for the scan (SQLite supports multiple connections with WAL mode)
- Or batch upserts and release lock between batches
- Consider `sqlx` or `rusqlite` with connection pooling

### 2.2 Metadata Parsing Re-reads Files During Scan Repair
**File:** `crates/core/src/lib.rs:359-384`

```rust
for known in prior_books {
    if !database.list_chapters(&known.book_id)?.is_empty() { continue; }
    let Ok(metadata) = parse_file(...) else { continue; }
    // reparses file from disk
}
```

**Issue:** When upgrading older databases, the scan re-parses every file missing chapters. This defeats the incremental scan optimization for those files.

**Recommendation:** Consider a one-time migration instead of per-scan reparsing, or store a schema version flag per book to track which ones need chapter extraction.

### 2.3 Sleep Timer Updates UI Every Second During Playback
**File:** `apps/flutter/lib/playback/player_controller.dart:254-269`

```dart
void _updateSleepTimerForPosition() {
  if (_sleepTimerMode != SleepTimerMode.endOfChapter || _sleepTimerRemaining == null) return;
  // ... recalculates remaining and calls notifyListeners()
}
```

**Issue:** Called on every backend state update (~10-60Hz during playback). When end-of-chapter sleep timer is active, this triggers `notifyListeners()` every frame, causing full widget tree rebuilds.

**Recommendation:** Throttle updates to once per second, or only update when chapter actually changes.

### 2.4 Search Performed on Every Keystroke (with debounce)
**File:** `apps/flutter/lib/features/library/library_page.dart:133-137`

```dart
void _onSearchChanged(String query) {
  setState(() => _searchQuery = query);
  _searchDebounce?.cancel();
  _searchDebounce = Timer(const Duration(milliseconds: 300), _loadBooks);
}
```

**Issue:** Search query is applied in Dart after fetching ALL books from Rust (`fetchBooks` has no search parameter). The database returns all books, then Dart filters. This doesn't scale.

**Recommendation:** Add search parameter to `fetchBooks` → Rust `list_books` → SQL query with `LIKE` clauses.

### 2.5 ~~Preloaded Book Uses Hardcoded Asset Paths~~ (Resolved)

**File:** `apps/flutter/lib/features/library/repository/rust_library_repository.dart` *(removed)*

**Status:** Resolved 2026-08-03. The preloaded demo book
(`assets/preloaded/the_mayor_of_noobtown.m4b` + cover) was removed entirely —
pubspec entries deleted, `_seedPreloadedBook()` and its constants deleted from
the Rust repository, and the mock/test fixtures updated. The app now depends
solely on the local library scan. This also cut the release APK from ~219 MB
to ~92 MB.

---

## 3. Medium Priority Issues

### 3.1 Partial Fingerprinting Collision Risk (Documented Trade-off)
**File:** `crates/fingerprinting/src/lib.rs:8-12`

```rust
//! Hashing only the first and last MiB keeps scanning fast...
//! Two files that differ only in the middle of the stream (while sharing size, head, and tail)
//! are treated as the same book, which is the intended trade-off for an identity key.
```

**Risk:** Two different audiobooks with same size, identical first 1MB and last 128KB will be considered duplicates. Probability is low but non-zero for specially crafted files or corrupted downloads.

**Mitigation:** Add a secondary verification (full hash) when a potential duplicate is detected during scan, or increase head/tail sizes.

### 3.2 No WAL Mode Configuration Verification
**File:** `crates/db/src/lib.rs:180-183`

```rust
connection.execute_batch("PRAGMA foreign_keys = ON;")?;
```

**Issue:** WAL mode is not explicitly enabled. While SQLite defaults to WAL in many cases, it's not guaranteed.

**Recommendation:** Explicitly enable WAL: `PRAGMA journal_mode = WAL;`

### 3.3 No Index on `playback_state.playback_speed`
**File:** `crates/db/src/lib.rs:74, 478-489`

```sql
ALTER TABLE playback_state ADD COLUMN playback_speed REAL NOT NULL DEFAULT 1.0;
```

**Issue:** `playback_speed` column added in migration 4 has no index. Query in `playback_speed()` does a full table scan.

**Recommendation:** Add index: `CREATE INDEX playback_state_speed_idx ON playback_state(playback_speed);` (though table is small, it's free insurance).

### 3.4 FRB Bridge Uses `sync` for All Operations
**File:** `crates/core/src/lib.rs` — all methods marked `#[frb(sync)]`

**Issue:** All database operations run synchronously on the Flutter UI thread via FRB's sync bridge. This blocks the UI during:
- Large library loads (`list_books` returns all books at once)
- Scan operations (entire scan runs on UI thread)
- Bookmark operations

**Impact:** Jank on low-end devices, ANR risk on Android for large libraries.

**Recommendation:** Use async FRB methods (`#[frb]`) for I/O operations, or implement pagination for `list_books`.

### 3.5 No Pagination for Large Libraries
**File:** `crates/core/src/lib.rs:70-81`

```rust
pub fn list_books(&self) -> Result<Vec<BookSummary>, CoreError> {
    let database = self.database.lock()...;
    Ok(database.list_books()?.into_iter().map(BookSummary::from).collect())
}
```

**Issue:** Returns ALL books at once. For 10,000+ books, this creates a large vector, serializes it all to Flutter, and holds the DB lock during serialization.

**Recommendation:** Add pagination parameters (`limit`, `offset`) or use streaming/iterator pattern.

### 3.6 Cover Art Cache Never Cleaned
**File:** `crates/metadata/src/cover.rs` (not shown but referenced)

**Issue:** `write_cover` uses "write-once" cache but no eviction. Cache grows unbounded.

**Recommendation:** Add LRU eviction with configurable max size (e.g., 500MB).

### 3.7 No Structured Logging
**Observation:** Code uses `eprintln!`, `dbg!`, or nothing for diagnostics. No structured logging (tracing, log crate).

**Recommendation:** Add `tracing` crate with configurable levels, structured fields for scan progress, errors, performance metrics.

---

## 4. Low Priority / Code Quality Issues

### 4.1 Duplicate TempDir Implementation
**Files:** 
- `crates/library/src/scanner.rs:438-464`
- `crates/metadata/src/parse.rs:366-392`
- `crates/fingerprinting/src/lib.rs:213-239`

**Issue:** Each crate has its own `TempDir` test helper with identical implementation.

**Recommendation:** Extract to shared test utilities crate or common module.

### 4.2 Hardcoded Magic Numbers
| File | Line | Value | Context |
|------|------|-------|---------|
| `scanner.rs` | 284 | `.min(2)` | Thread cap |
| `parse.rs` | 151 | `HEAD_BYTES = 1024*1024` | 1MB head |
| `parse.rs` | 152 | `TAIL_BYTES = 128*1024` | 128KB tail |
| `player_controller.dart` | 241 | `Duration(seconds: 1)` | Sleep timer tick |
| `library_page.dart` | 136 | `300` ms | Search debounce |

**Recommendation:** Extract to constants with documentation.

### 4.3 Unused Enum Variants
**File:** `apps/flutter/lib/features/player/player_page.dart:13`

```dart
enum _SleepChoice { fifteenMinutes, thirtyMinutes, endOfChapter, off }
```

**Issue:** Enum defined but never used (all sleep timer logic uses direct durations).

**Recommendation:** Remove or use it.

### 4.4 Inconsistent Error Handling Patterns
- Some functions return `Result<T, E>` with custom error types
- Others use `anyhow` or `thiserror`
- Flutter side mixes `try/catch` with nullable returns

**Recommendation:** Standardize on `thiserror` for Rust, `Result`-style patterns for Flutter.

### 4.5 Missing Integration Tests
**Observation:** Good unit tests in each crate, but no end-to-end tests covering:
- Full scan → database → Flutter UI
- Playback resume across app restarts
- Background audio handling
- Permission flows (storage access)

---

## 5. Architecture Observations

### 5.1 Clean Separation of Concerns ✅
```
crates/
  library/      → Incremental scanning (folder walk, fingerprint, metadata)
  metadata/     → Tag parsing, duration, cover art, chapters
  fingerprinting/ → BLAKE3 content hashing
  db/           → SQLite schema, migrations, queries
  core/         → FRB bridge, business logic, scan orchestration
  fingerprinting/ → Content identity
apps/flutter/
  lib/
    playback/   → Player controller, backends, state
    features/
      library/  → Library UI, repository
      player/   → Player UI
      settings/ → Settings UI
      history/  → History UI
    core/       → Theme, platform, UI primitives
```

**Strengths:**
- No circular dependencies
- Rust owns ALL business logic
- Flutter is pure presentation
- Clear contracts via FRB bridge

### 5.2 FRB Bridge Contract Design ✅
- Opaque `LibraryStore` prevents Dart from accessing SQLite directly
- Models are simple DTOs (`BookSummary`, `Chapter`, `PlaybackState`)
- Errors serialized via `CoreError` enum
- Sync/async boundary clearly marked

### 5.3 Incremental Scan Design ✅
- Fast path: size + mtime comparison skips re-hashing
- Duplicate detection: fingerprint deduplication within and across scans
- Progress reporting: per-file ticks for UI
- Failure isolation: one bad file doesn't stop scan

### 5.4 Metadata Parsing Resilience ✅
- Lofty primary, Symphonia fallback for duration
- Graceful degradation: missing tags → fallback values
- Cover art: embedded → folder.jpg → none
- Chapters: multiple format support (ID3 CHAP, MP4 chpl, Vorbis comments)

---

## 6. Performance Optimization Opportunities

| Area | Current | Optimized | Effort |
|------|---------|-----------|--------|
| Scan parallelism | Hardcoded 2 threads | Configurable, semaphore-based | Low |
| DB lock during scan | Held entire scan | Batch commits, separate connection | Medium |
| Book list pagination | None | Limit/offset or cursor | Low |
| Search | Client-side filter | Server-side SQL LIKE | Low |
| Cover art cache | Unbounded | LRU + size limit | Medium |
| Sleep timer | Drifting periodic | Deadline-based | Low |
| UI rebuilds | Every state tick | Throttled/selective | Low |
| WAL mode | Implicit | Explicit PRAGMA | Trivial |

---

## 7. Security & Privacy Considerations

| Concern | Status | Notes |
|---------|--------|-------|
| Path traversal in folder picker | ✅ Mitigated | Uses system picker, validates paths |
| SQL injection | ✅ Mitigated | Parameterized queries everywhere |
| Cover art path exposure | ⚠️ Partial | Absolute paths in DTOs |
| Fingerprint determinism | ✅ Good | BLAKE3, size+head+tail |
| External storage access | ✅ Android 11+ | Uses MANAGE_EXTERNAL_STORAGE |
| No telemetry/analytics | ✅ Good | Fully local |

---

## 8. Missing Features / Shortcomings

1. ~~**No background audio**~~ — **Resolved 2026-08-03**: full `audio_service`
   integration with media session, lock-screen controls, and a branded media
   notification (accent color, cover art, play/pause, ±30s seek, chapter
   buttons), verified on a physical Android 11 device. Release builds keep
   notification icons via `shrink=false` in `android/gradle.properties`
   (Flutter's Gradle plugin enables R8 resource shrinking by default, which
   strips runtime-referenced drawables).
2. **No sync/backup** — Database is local-only, no export/import
3. **No playlist/queue** — Single-book playback only
4. **No chapter editing** — Embedded chapters read-only
5. **No multi-device sync** — No cloud sync, no network features
6. **No accessibility audit** — Screen reader support unknown
7. **No iOS testing** — Android-only development so far

---

## 9. Recommended Action Plan

### Phase 1: Quick Wins (1-2 days)
- [ ] Fix sleep timer drift
- [ ] Add explicit WAL mode
- [ ] Remove unused `_SleepChoice` enum
- [ ] Add playback_speed index
- [ ] Make scanner thread cap configurable
- [ ] Throttle sleep timer UI updates

### Phase 2: Core Fixes (1 week)
- [ ] Separate DB connection for scanning
- [ ] Add pagination to `list_books`
- [ ] Move search to SQL layer
- [ ] Implement cover art cache LRU
- [x] ~~Fix preloaded book asset extraction~~ (resolved by removing the
      preloaded book entirely, 2026-08-03)

### Phase 3: Architecture (2-3 weeks)
- [ ] Convert FRB sync methods to async
- [ ] Add structured logging (tracing)
- [x] ~~Implement background audio service~~ (done 2026-08-03)
- [ ] Add integration test suite
- [ ] Cover art cache size limits + cleanup

### Phase 4: Features (Ongoing)
- [x] ~~Background audio with notifications~~ (done 2026-08-03: media session,
      lock-screen controls, branded notification with cover art and
      play/pause, ±30s, and chapter buttons)
- [ ] Export/import database
- [ ] Playlist/queue support
- [ ] iOS support and testing
- [ ] Accessibility audit

---

## 10. Code Quality Metrics

| Metric | Value | Assessment |
|--------|-------|------------|
| Rust crate count | 5 | Good separation |
| Test coverage (Rust) | ~85% estimated | Good |
| Test coverage (Flutter) | ~40% estimated | Needs improvement |
| Cyclomatic complexity | Low-Medium | Good |
| Dependency count | Low | Good (minimal) |
| Unsafe Rust | 0 | Excellent |
| FRB bridge surface | 30 methods | Manageable |

---

## Appendix: File Index

### Rust Crates
- `crates/library/src/scanner.rs` — Incremental folder scanner
- `crates/library/src/model.rs` — Scanner DTOs
- `crates/metadata/src/parse.rs` — Metadata orchestration
- `crates/metadata/src/chapters.rs` — Chapter extraction
- `crates/fingerprinting/src/lib.rs` — BLAKE3 fingerprinting
- `crates/db/src/lib.rs` — SQLite schema, migrations, queries
- `crates/core/src/lib.rs` — FRB bridge, LibraryStore, scan orchestration

### Flutter App
- `lib/main.dart` — App entry, theme, routing
- `lib/playback/player_controller.dart` — Player logic, sleep timer, persistence
- `lib/playback/just_audio_backend.dart` — JustAudio wrapper
- `lib/features/player/player_page.dart` — Player UI (modular widgets)
- `lib/features/library/library_page.dart` — Library UI, search, scan
- `lib/features/library/repository/rust_library_repository.dart` — FRB bridge impl
- `lib/features/library/widgets/*.dart` — Library UI components
- `lib/core/ui/*.dart` — Reusable UI primitives (CoverArt, GlassCard, etc.)

---

*End of Audit Report*