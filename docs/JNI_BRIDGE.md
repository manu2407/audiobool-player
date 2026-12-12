# JNI Bridge Contract (Rust ↔ Kotlin)

`crates/jni` (crate `shrovia_jni`, cdylib `libshrovia_jni.so`) exposes
`shrovia_core::LibraryStore` to Android. Kotlin side:
`apps/android/.../bridge/NativeBridge.kt` (`object NativeBridge`, loads
`shrovia_jni`). Parity is enforced offline by
`crates/jni/tests/parity.rs` (31 = 31, re-verified when written); golden
payloads live in `contracts/jni/` and are pinned by Rust tests in
`crates/jni/tests/golden_contract.rs` + `lib.rs` unit tests and by Kotlin
`JniContractTest`.

## Methods (31)

Rust export for every row is
`Java_com_shrovia_player_bridge_NativeBridge_<KotlinName>`; every method
returns the envelope below as a JSON `jstring` (except `startWatchLibrary`,
same envelope).

| Kotlin (`NativeBridge`) | Purpose |
|---|---|
| `openLibraryStore(path: String): String` | Open/create the SQLite store once; `"ok"` / `"already_open"` |
| `listBooks(): String` | All `BookSummary`s, recency/title order |
| `bookDetails(bookId: String): String` | Full metadata for one book (`data: null` if absent) |
| `searchBooks(query: String?, sort: String, desc: Boolean, limit: Long, offset: Long): String` | SQL search/sort/page; `limit < 0` = no limit, `offset < 0` = error envelope, `limit > u32::MAX` clamped |
| `listChapters(bookId: String): String` | Chapters of a book ordered by index |
| `resumePlayback(bookId: String, smartRewindMs: Long): String` | Saved position with smart rewind (≤30s) applied |
| `preparePlayback(bookId: String, rewindKey: String, fallbackRewindMs: Long): String` | One round trip: resume position + per-book speed |
| `savePlaybackState(bookId, positionMs, durationMs, updatedAt: Long): String` | Persist playback position |
| `savePlaybackSpeed(bookId: String, speed: Double): String` | Persist per-book speed override |
| `playbackSpeed(bookId: String): String` | Saved speed override (`data: null` if unset) |
| `addBookmark(bookId: String, positionMs: Long, note: String?): String` | Add bookmark; `data` = new id |
| `listBookmarks(bookId: String): String` | Bookmarks of a book |
| `deleteBookmark(id: Long): String` | Delete bookmark by id |
| `setFavorite(bookId: String, favorite: Boolean): String` | Toggle favorite (preserved across rescans) |
| `setSetting(key: String, value: String): String` | Write KV setting |
| `setting(key: String): String` | Read KV setting (`data: null` if unset) |
| `allSettings(): String` | All settings as a map |
| `libraryFolder(): String` | Selected folder + last scan (`data: null` if unset) |
| `setLibraryFolder(path: String, lastScanAt: Long): String` | Persist selected folder |
| `waveformForBook(bookId: String): String` | Cached waveform peaks (`List<Float>`) |
| `generateWaveform(bookId: String): String` | Decode + generate peaks (`pollster::block_on`) |
| `startWatchLibrary(folderPath, cacheDir: String, callback): String` | Start folder watcher; events arrive via callback (below) |
| `stopWatchLibrary(): String` | Stop watcher and release the callback |
| `upsertBook(bookJson: String): String` | Insert/update one book from JSON `BookSummary` |
| `removeFile(filePath: String): String` | Remove file + orphaned book row |
| `saveChapters(bookId: String, chaptersJson: String): String` | Replace chapters from JSON |
| `saveBookDownload(bookId, localDir, tracksJson: String, totalBytes, downloadedAt: Long): String` | Record a downloaded book |
| `removeBookDownload(bookId: String): String` | Delete download record |
| `getBookDownload(bookId: String): String` | Download record or `data: null` |
| `listDownloadedBookIds(): String` | Ids of downloaded books |
| `listBookDownloads(): String` | All download records |

## Envelope contract (`JsonResponse<T>`)

Every return value is `{"ok":bool,"data":<T>,"error":"<msg>"}` with
`skip_serializing_if = "Option::is_none"` on both optional fields:

- Success: `{"ok":true,"data":...}` — the `error` key is **omitted**.
  `data` is always present on success, and is JSON `null` for
  `Option`-returning calls with no value (e.g. `bookDetails`).
- Error: `{"ok":false,"error":"..."}` — the `data` key is **omitted**
  (pinned by `contracts/jni/json_response_error.json`).
- **Never-null rule:** `to_json_jstring` never returns a null `jstring` on
  a serialization or allocation failure. A `serde_json` failure substitutes
  the static envelope `{"ok":false,"error":"serialization failed"}`; a
  `new_string` failure for the payload clears any pending exception and
  retries with `{"ok":false,"error":"failed to allocate response string"}`.
  Null is returned only if even that allocation fails — an unreachable OOM
  last resort (see the comment in `to_json_jstring`).
- Error strings are plain messages, e.g. core `Display` errors,
  `"LibraryStore not initialized. Call openLibraryStore first."`,
  `"offset must be >= 0"`, `"null string argument"`,
  `"watch callback must not be null"`.
- Kotlin: `JsonResponse<T>(ok, data = null, error = null)`. Callers must
  check `ok` before using `data` (`ShroviaRepository.parseResponse` returns
  `null` on `ok=false` and logs the Rust error; on malformed JSON it logs a
  distinct parse-failure warning and also returns `null`).

## Thread/lock rules

- `STORE: OnceLock<LibraryStore>` and `VM: OnceLock<JavaVM>` are set once
  (`JNI_OnLoad` / `openLibraryStore`) and never reset. `get_store()` yields
  `&'static LibraryStore`; all calls are safe from any JNI thread.
- `LibraryStore` (crates/core) serializes internally: `Mutex<Database>`,
  a scan lock, and `Mutex<Option<FolderWatcher>>`. JNI code adds no locks
  around core calls except the callback slot below.
- Callback slot `CALLBACK: Mutex<Option<GlobalRef>>` (jni 0.21,
  `GlobalRef: Clone`, Arc-guarded; the underlying global ref is deleted
  when the last clone drops — there is no public `delete_global_ref`):
  1. `startWatchLibrary` validates first (store initialized, callback
     non-null), then retains the callback into the slot *before* starting
     the core watcher — the watcher's startup scan can fire an immediate
     event, and events read the slot at event time, so retaining only
     after start could drop that first event. If the start then fails,
     the slot is cleared so no stale callback is retained.
  2. The event closure clones the stored `GlobalRef` under the lock,
     drops the lock, then calls Kotlin `onEvent(eventJson)` — the lock is
     never held across the call, and the clone keeps the object alive for
     the call. Failures are logged (`[shrovia-jni] ...` via `eprintln!`)
     and pending exceptions cleared (`exception_check` after success,
     `exception_clear` on error).
  3. `stopWatchLibrary` takes the callback out of the slot first, then
     stops the core watcher, then drops the taken ref — no new event can
     be delivered to the old callback after stop begins.
- Watcher events run on the `crates/library` worker thread:
  notify → debounce → core scan → `on_event(LibraryWatchEvent)` →
  `attach_current_thread` → Kotlin `onEvent` (JSON, fields in
  `contracts/jni/library_watch_event.json`).
- Android dispatchers: `ShroviaRepository` calls JNI only on
  `Dispatchers.IO` (`withContext(IO)` / `launch(IO)`); its watch callback
  runs on the Rust watcher thread and hops to the Main `scope` to refresh.
  `ShroviaWidgetProvider` calls `openLibraryStore`/`listBooks` inside
  `withContext(Dispatchers.IO)`.

## `crates/core` as a standalone engine

`shrovia_core` depends only on `shrovia-db`, `shrovia-library`,
`shrovia-metadata`, `serde`, `serde_json`, and `thiserror`
(`crates/core/Cargo.toml`; versions pinned in the root workspace manifest)
— no Android, JNI, Flutter, or Tauri dependencies. `crates/jni` is a thin
FFI shim over it, so the same engine can be reused behind a future iOS FFI
with only a new shim crate.
