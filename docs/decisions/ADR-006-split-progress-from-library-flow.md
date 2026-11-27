# ADR-006: Split live playback progress from the library state flow

## Status

Accepted

## Date

2026-11-27

## Context

`ShroviaRepository` previously exposed playback state inside the `books: StateFlow<List<BookListing>>` stream. Every 2-second playback position save cloned and remapped the entire library list inside `savePlaybackState()`, triggering full library UI recomposition, search query re-evaluation, and warmup cache work on every tick while audio played.

## Decision

- Introduce a lightweight `PlaybackProgress` state map (`playbackProgress: StateFlow<Map<String, PlaybackProgress>>`) in `ShroviaRepository` keyed by `bookId`.
- Stop mutating `_books` inside `savePlaybackState()`. Record progress updates in `playbackProgress` and mark an internal dirty flag (`syncProgressIntoBooksIfDirty()`).
- Expose `libraryRevision: StateFlow<Long>` so `LibraryViewModel` search queries and `PlaybackPrepCache` warmup only re-run when library membership or book metadata changes, rather than every 2 seconds.
- Sync pending progress back into `books` via `mergeProgressIntoBooks()` on lifecycle `ON_RESUME` and tab switches, and remove root-level `books` collection from `MainActivity`.

## Consequences

- Steady-state playback no longer triggers library list allocations, SQL searches, or full-screen recompositions every 2 seconds.
- UI rows reading active playback position subscribe directly to the lightweight progress map or reflect synced positions upon returning to the library.
