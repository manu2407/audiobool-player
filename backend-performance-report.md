# Audiobool Backend Performance and Efficiency Report

Date: 2026-08-17  
Scope: Rust backend (`crates/db`, `core`, `library`, `metadata`, `fingerprinting`, `jni`) and the workspace build configuration.  
Method: source audit, hot-path tracing, schema/query inspection, and `cargo test --workspace`.

This is a standalone engineering report. `issues.md` was not expanded with the findings below.

## Executive summary

The backend is functionally healthy: all workspace tests pass (106 unit tests plus doc-test suites). The incremental scanner already avoids re-hashing unchanged files, SQLite writes use WAL, and the library search has moved into SQL.

The largest remaining performance limits are architectural rather than cosmetic:

1. Every database operation is serialized through one `Arc<Mutex<Database>>` and one SQLite connection. WAL is enabled, but this design still prevents concurrent reads while a write or long query owns the mutex.
2. A scan writes each book, chapter set, relocation, and removal using separate transactions. A large scan therefore pays transaction and lock overhead repeatedly.
3. Book listing/search uses a correlated `MIN(file_path)` subquery, while the schema has no composite `(book_id, file_path)` index.
4. Search uses a leading-wildcard `LIKE` (`%query%`), so normal title indexes cannot make substring searches fast at scale.
5. Waveform generation decodes the entire audio file for every uncached request, starts a new OS thread per request, and blocks the caller until completion.
6. The scanner starts up to one worker per logical CPU and keeps several full-library collections in memory. This is fast on a desktop but can compete with playback and UI on Android.

The recommended target is a small, measured redesign: retain the current APIs and data model, add the missing indexes and bulk database operations, use a bounded background executor for heavy work, and add benchmarks before changing more code.

## Current backend structure

```text
Flutter / Kotlin
        |
FRB API + JNI JSON bridge
        |
LibraryStore
  |-- Arc<Mutex<Database>> ---- one rusqlite Connection
  |-- scan_lock
  |-- FolderWatcher
        |
  +--> library scanner: walk -> fast-path unchanged -> fingerprint -> metadata parse
  +--> metadata: tags, chapters, cover art, waveform decode
  +--> SQLite: books, book_files, chapters, playback, bookmarks, waveforms
```

The boundaries are sensible. The main issue is that the database mutex and synchronous bridge calls make the whole backend behave like one serialized service, even where reads could safely run concurrently.

## Priority plan

| Priority | Change | Expected benefit | Risk |
|---|---|---|---|
| P0 | Batch a scan into one database transaction | Much lower scan latency and lock contention; atomic scan commit | Medium: requires a new DB method and failure semantics |
| P0 | Add `(book_id, file_path)` index and inspect query plans | Removes repeated child-table scans in list/search | Low |
| P0 | Replace waveform request threads with a bounded worker path and direct file lookup | Prevents thread growth and avoids an O(all books) lookup | Medium |
| P1 | Separate read connections from the writer, or use a small read pool | Allows library reads during writes/scans | Medium: connection lifecycle and migrations need care |
| P1 | Replace substring `LIKE` with FTS5 or an explicitly accepted search strategy | Search time scales better for large libraries | Medium: schema migration and ranking behavior |
| P1 | Stream waveform accumulation and cache/deduplicate in-flight work | Lower allocation and repeated decode cost | Medium |
| P1 | Bound scanner/watch queues and cap workers for device QoS | Predictable memory/CPU under event bursts | Low |
| P2 | Keyset pagination and stable indexed sort keys | Fast deep paging and less sort work | Low/medium API change |
| P2 | Prepared/cached statements for repeated chapter writes | Small CPU reduction during scans | Low |
| P2 | Release profile, size/performance measurement, and FFI panic cleanup | Better production binary and reliability | Low/medium |

## Detailed findings

### 1. One mutex hides all database concurrency — P0/P1

Evidence: [`crates/core/src/lib.rs:50-65`](/home/manu/my%20self%20coded%20programs/Audiobool-player/crates/core/src/lib.rs:50), and the lock around every operation such as [`list_books`](/home/manu/my%20self%20coded%20programs/Audiobool-player/crates/core/src/lib.rs:90).

`LibraryStore` owns `Arc<Mutex<Database>>`; `Database` owns one `rusqlite::Connection`. All reads, playback saves, scans, waveform saves, and settings operations wait on the same mutex. SQLite WAL improves reader/writer behavior only when separate connections can actually read concurrently. With one connection behind one mutex, a scan or large result blocks other callers.

Recommended sequence:

1. First reduce lock hold times and batch scan writes. This is the smallest safe improvement.
2. Then introduce a `Database` service with one writer connection and a small number of read-only connections. Keep migrations and writes on the writer.
3. Do not add a general async database abstraction unless profiling shows it is needed; a small read pool is enough.

Acceptance test: while a large scan is running, repeated paged library reads should remain responsive and have bounded p95 latency.

### 2. Scan persistence performs too many transactions — P0

Evidence: [`crates/core/src/lib.rs:601-652`](/home/manu/my%20self%20coded%20programs/Audiobool-player/crates/core/src/lib.rs:601), [`upsert_book`](/home/manu/my%20self%20coded%20programs/Audiobool-player/crates/db/src/lib.rs:287), and [`save_chapters`](/home/manu/my%20self%20coded%20programs/Audiobool-player/crates/db/src/lib.rs:538).

The scanner correctly does expensive filesystem and metadata work outside the database lock. However, the commit phase calls `upsert_book` and `save_chapters` for every discovered book, then separately calls relocation and removal methods. Each method opens and commits its own transaction. On a first scan with hundreds or thousands of books, this creates many journal sync/transaction boundaries and repeatedly acquires the core mutex.

Recommended design:

- Add one method such as `Database::apply_scan(result, repairs, moves, removed, scan_state)`.
- Open one transaction inside that method.
- Prepare the book, file, chapter, move, and removal statements once.
- Apply all changes, then commit once.
- Preserve the current tombstone semantics for removed files.
- Return a failure without partially committing the scan.

Do not hold the transaction while parsing metadata or reading cover art; only the existing commit phase belongs in it.

### 3. Correlated file selection needs a composite index — P0

Evidence: `BOOK_SELECT` at [`crates/db/src/lib.rs:238-249`](/home/manu/my%20self%20coded%20programs/Audiobool-player/crates/db/src/lib.rs:238) and the current indexes at [`crates/db/src/lib.rs:35-37`](/home/manu/my%20self%20coded%20programs/Audiobool-player/crates/db/src/lib.rs:35).

Every book query joins one representative file using:

```sql
f.file_path = (SELECT MIN(file_path) FROM book_files WHERE book_id = b.book_id)
```

The existing `book_files(book_id)` index helps filter by book, but the query also needs the minimum path. Add a migration with:

```sql
CREATE INDEX book_files_book_id_path_idx
ON book_files(book_id, file_path);
```

Then verify with `EXPLAIN QUERY PLAN` on list and search queries. If the query planner still shows repeated work on a large database, replace the correlated form with a pre-aggregated representative-file subquery or a maintained `primary_file_path` column. Do not make that schema change until the query plan and benchmark justify it.

### 4. SQL search is pushed down but is not index-accelerated — P1

Evidence: [`crates/db/src/lib.rs:382-428`](/home/manu/my%20self%20coded%20programs/Audiobool-player/crates/db/src/lib.rs:382).

The current implementation is better than loading every book and filtering in application code. However, the predicate is `LIKE '%escaped_query%'` across title, author, and narrator. A normal B-tree index cannot efficiently seek to a value with a leading wildcard. Sorting by fields other than title also has no corresponding indexes.

Recommended options, in order:

- For small libraries, keep the current query and add a benchmark-based threshold. This is the simplest option.
- For large libraries, add an FTS5 virtual table containing title, author, narrator, and optionally series/album. Maintain it in the same write transaction as book changes.
- Use FTS prefix/token search for interactive typing; keep a clearly documented fallback for literal substring behavior if that behavior is required.
- Add deterministic tie-breakers and indexes for the most-used sort orders.

Also consider keyset pagination (`WHERE (sort_key, book_id) > (...)`) instead of deep `OFFSET`, because `OFFSET` still walks and discards earlier rows.

### 5. Waveform generation is a concurrency and CPU hotspot — P0/P1

Evidence: [`crates/core/src/lib.rs:351-395`](/home/manu/my%20self%20coded%20programs/Audiobool-player/crates/core/src/lib.rs:351) and [`crates/metadata/src/waveform.rs:23-123`](/home/manu/my%20self%20coded%20programs/Audiobool-player/crates/metadata/src/waveform.rs:23).

There are four independent costs:

- The file path is found by loading the complete book list and searching it (`list_books().find(...)`), making one waveform request O(number of books).
- Each request creates a fresh native thread and an unbounded channel, then blocks on `recv()`.
- The decoder reads the entire audio stream to create 4,000 peaks. It does not retain the whole file in one vector, but it allocates an interleaved sample vector for each decoded packet and performs a full decode for every uncached request.
- The cache write error is ignored at [`crates/core/src/lib.rs:385-388`](/home/manu/my%20self%20coded%20programs/Audiobool-player/crates/core/src/lib.rs:385), so a failed cache write is invisible and the work may repeat next time.

Recommended implementation:

1. Add `Database::file_path_for_book(book_id)` with a direct indexed query.
2. Add a bounded waveform executor (even a small two-worker queue is enough).
3. Deduplicate requests by `book_id`; concurrent callers should await the same in-flight result.
4. Keep the existing fixed-size peak output, but accumulate peaks directly from decoded frames where possible instead of allocating an interleaved `Vec<f32>` for every packet.
5. Return/log cache write failures rather than discarding them.
6. Add cancellation when the UI no longer needs a waveform.

### 6. Scanner memory and CPU policy is desktop-oriented — P1

Evidence: candidate collection and prior maps at [`crates/library/src/scanner.rs:74-100`](/home/manu/my%20self%20coded%20programs/Audiobool-player/crates/library/src/scanner.rs:74), and worker creation at [`crates/library/src/scanner.rs:275-307`](/home/manu/my%20self%20coded%20programs/Audiobool-player/crates/library/src/scanner.rs:275).

The scanner intentionally collects candidates first, then creates prior-path and fingerprint maps, a dirty list, an output vector of `Option<ProcessedFile>`, and final result collections. This makes ordering and duplicate detection straightforward, but a large library temporarily holds several full-size representations and metadata strings.

`run_parallel` creates up to `available_parallelism()` scoped threads. That is good for a fast desktop first scan, but on a phone it can consume every core while audio playback, decoding, and UI work are active.

Recommended policy:

- Keep the current path for normal libraries until a memory benchmark shows pressure.
- Use a bounded worker count such as `max(1, available_parallelism - 1)` on Android, with a configurable override for desktop.
- Replace the unbounded result channel with indexed result slots or a bounded `sync_channel` if memory pressure is observed.
- Keep progress callbacks throttled to a time interval as well as a file count, so a large scan does not flood the bridge.

Avoid introducing a dependency only for a worker pool; scoped threads and the standard library are sufficient here.

### 7. Watcher command queue can grow during long scans — P1

Evidence: [`crates/library/src/watcher.rs:98-116`](/home/manu/my%20self%20coded%20programs/Audiobool-player/crates/library/src/watcher.rs:98) and the debounce loop at [`crates/library/src/watcher.rs:125-157`](/home/manu/my%20self%20coded%20programs/Audiobool-player/crates/library/src/watcher.rs:125).

The watcher uses an unbounded channel. Debouncing coalesces events after the worker receives the first event, but filesystem bursts can still accumulate while a scan callback is running. A bounded queue or a coalescing “dirty” flag would make memory use predictable.

Recommended behavior: retain at most one pending “rescan required” marker plus a set of paths for the current debounce window. If a scan is already running, set the marker and perform one follow-up scan after it completes.

### 8. Tombstones need a lifecycle policy — P1/P2

Evidence: [`crates/db/src/lib.rs:452-463`](/home/manu/my%20self%20coded%20programs/Audiobool-player/crates/db/src/lib.rs:452).

Keeping orphaned `books` rows preserves playback, chapters, bookmarks, and waveforms across a transient unmount, which is a useful product behavior. The cost is that permanently removed files leave data behind indefinitely. Over time this makes the database and backup/export operations grow without bound.

Add explicit lifecycle metadata rather than silently changing current behavior:

- `missing_since` on the book or a separate tombstone table;
- a user-visible “remove permanently” action;
- optional automatic garbage collection after a long retention period;
- a database maintenance operation that reports reclaimable rows.

This is mainly a long-term efficiency issue, not a hot-path optimization.

### 9. JNI bridge copies and blocks — P1/P2

Evidence: search argument handling at [`crates/jni/src/lib.rs:94-116`](/home/manu/my%20self%20coded%20programs/Audiobool-player/crates/jni/src/lib.rs:94), waveform blocking at [`crates/jni/src/lib.rs:372-397`](/home/manu/my%20self%20coded%20programs/Audiobool-player/crates/jni/src/lib.rs:372), and watcher callback serialization at [`crates/jni/src/lib.rs:312-351`](/home/manu/my%20self%20coded%20programs/Audiobool-player/crates/jni/src/lib.rs:312).

The JNI API serializes result objects to JSON strings, allocates Java strings, and copies data across the boundary. This is acceptable for small paged results, but expensive for an unpaged `listBooks` result or a 4,000-element waveform. The waveform JNI method blocks the calling Java thread until the decode finishes.

Recommended changes:

- Make all library list operations paged across JNI; avoid using `listBooks` for large libraries.
- Prefer asynchronous callbacks or a request ID for waveform generation.
- Keep JSON for control/error responses, but use a direct primitive-array/buffer path for large numeric data if profiling shows bridge overhead.
- Validate `offset` before converting `i64` to `u32`; the current negative value conversion can wrap to a huge offset.
- Replace JNI-boundary `unwrap()` calls with error conversion. A malformed Java string or failed JNI allocation should become an error response, not a native panic.

### 10. Release build configuration is not tuned — P2

Evidence: workspace [`Cargo.toml:1-34`](/home/manu/my%20self%20coded%20programs/Audiobool-player/Cargo.toml:1).

There is no workspace release profile. Before changing code, measure a production-like build with a profile such as:

```toml
[profile.release]
opt-level = 3
lto = "thin"
codegen-units = 1
strip = "symbols"
```

Thin LTO and one codegen unit can improve hot native code at the cost of build time. Do not add `panic = "abort"` blindly: the JNI/FFI surface currently contains panics from `unwrap()`, so first make boundary error handling explicit and verify the platform unwind policy.

## Recommended implementation phases

### Phase 0: measure before changing behavior

Add repeatable fixtures for 10, 100, 1,000, and 10,000 book records, plus representative MP3/M4B/OGG files. Measure:

- first scan wall time, CPU time, peak RSS, and database size;
- unchanged rescan time;
- scan commit time separately from filesystem/metadata time;
- p50/p95 list/search latency while a scan runs;
- search latency at empty, common, rare, and no-match queries;
- waveform CPU time, peak RSS, and concurrent request behavior;
- JNI round-trip time for 20, 100, and 500 returned books.

Use release builds for performance numbers. Debug test results are correctness evidence, not performance evidence.

### Phase 1: low-risk database and hot-path fixes

1. Add the composite file index.
2. Add direct `file_path_for_book` lookup.
3. Add prepared/cached statements for repeated chapter insertion.
4. Add the scan transaction method.
5. Stop ignoring waveform cache write errors.
6. Validate JNI numeric arguments and remove boundary `unwrap()` calls.

### Phase 2: bounded work and responsive reads

1. Bound waveform workers and deduplicate in-flight requests.
2. Set device-aware scanner worker limits.
3. Bound/coalesce watcher work while a scan is active.
4. If measurements show lock contention, introduce a writer plus read connections.

### Phase 3: scale search and long-term storage

1. Choose FTS5 versus the current literal substring behavior based on product requirements.
2. Add keyset pagination for deep scrolling.
3. Add tombstone retention and maintenance.
4. Tune and validate the release profile.

## Acceptance criteria

The optimization work should be considered complete only when the benchmark fixture demonstrates:

- unchanged rescans do not fingerprint or parse unchanged files;
- one scan commit is atomic and materially faster than the current per-record transaction loop;
- `EXPLAIN QUERY PLAN` uses the composite file index for representative-file selection;
- paged reads remain responsive during a scan;
- waveform requests do not create an unbounded number of threads;
- peak memory remains bounded by output size plus decoder buffers, not library size;
- search and pagination remain deterministic;
- all workspace tests and Android integration tests pass;
- release APK size, startup, scan, playback, and resume behavior are checked on a real device.

## Bottom line

The backend does not need a rewrite. The highest-return cleanup is to make scan persistence transactional as one batch, fix the representative-file query index, remove the O(all-books) waveform lookup, and put waveform/scanner work behind bounded queues. After those changes are measured, the next scale decision is whether the single database connection and `LIKE '%...%'` search are still visible in production traces.
