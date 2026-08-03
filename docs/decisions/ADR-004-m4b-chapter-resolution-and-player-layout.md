# ADR-004: Resolve M4B chapters once and surface the active chapter inline

## Status

Accepted

## Date

2026-08-02

## Context

The M4B parser already reads Nero `chpl` atoms and returns the correct
boundaries, but the preloaded Android book was bypassing that result with
three demo rows. Existing books with no chapter rows were also treated as
unchanged forever during incremental scans. The player then exposed chapter
selection only as a separate action, leaving the listener without context for
the chapter currently playing.

Separately, chapter sources multiplied without a documented precedence:
embedded tags, three sidecar formats, and a synthetic fallback. Two
container layouts for embedded chapters appear in real files (FFmpeg and
spec variants of the `chpl` box), and FFmpeg writes a non-obvious ID3
`CHAP` layout, so the parsing rules needed a written decision.

## Decision

- Preserve every embedded M4B boundary in the Rust-owned `chapters` table.
- During a normal scan, backfill chapters for older indexed books whose
  chapter table is empty.
- Resolve the active chapter from the current playback position in
  `PlayerController` and render it between the book identity and progress
  slider.
- Keep the chapter drawer as the selection surface and highlight the active
  row there.

### Chapter resolution precedence

`resolve_chapters` in `crates/metadata/src/chapters.rs` follows one fixed
order:

1. **Embedded container chapters** — ID3v2 `CHAP`/`CTOC` frames (MP3) or the
   Nero `chpl` box (M4B/MP4). This is the primary source for real audiobooks.
2. **Sidecars** — `.cue`, `openbook.json`, `libby.txt`, in that order.
3. **Fallback** — a single "Full Audiobook" chapter spanning the duration.

Embedded chapters win over sidecars because they travel with the file and
cannot drift out of sync with it.

### Embedded container formats

`crates/metadata/src/embedded.rs` parses two layouts:

- **ID3v2 CHAP/CTOC:** the top-level `CTOC` children define listening order
  when a top-level table exists; otherwise `CHAP` frames are used in file
  order. Titles come from each `CHAP`'s `TIT2` subframe, falling back to the
  element id. FFmpeg writes two extra `u32 0xFFFFFFFF` offset fields after
  the start/end times (a v2.3 draft leftover); these are skipped when
  present.
- **MP4 `chpl`:** two on-disk variants are accepted. FFmpeg writes
  `u32 0x01000000` version+flags, `u32 0`, then a `u8` count; the spec
  layout writes version+flags and a `u32` count. Timestamps are `u64` 100 ns
  units converted to milliseconds. The box is searched recursively because
  FFmpeg nests it as `moov/udta/chpl`.

Chapter end times are derived from the next chapter's start; the final
chapter's end is filled from the total duration by `resolve_chapters`.

## Alternatives considered

### Keep the three demo chapters

Rejected because it hides the real M4B chapter count and makes chapter seek
behavior look correct only for a fabricated subset.

### Parse chapter state only when the drawer opens

Rejected because the player needs the active chapter continuously for the
inline label and end-of-chapter sleep timer.

### Add a second chapter source in Flutter

Rejected because chapter extraction and repair belong with the Rust scanner
and SQLite store; Flutter should consume the stored DTOs.

### Prefer sidecars over embedded tags

Rejected. Sidecars are user-maintained and useful for files without embedded
markers, but an embedded chapter table is always in sync with the audio it
was written into.

### Support only one `chpl` header variant

Rejected because both the FFmpeg muxer and spec-compliant writers exist in
real libraries; the parser detects the variant from the bytes instead of
requiring a probe.

## Consequences

- Scanned M4B files display all their embedded chapter boundaries.
- Incremental scans repair old chapterless records without rereading healthy
  indexed books.
- The player communicates both current context and chapter navigation without
  opening a modal.
- There is no bundled audiobook anymore (removed 2026-08-03); every chapter row
  comes from the Rust metadata parser and sidecar resolution on user-scanned
  files.
- Generated chaptered fixtures (`chaptered_book.mp3` with ID3 `CHAP`/`CTOC`
  and `chaptered_book.m4b` with a `chpl` box) exercise the embedded parsers in
  `cargo test` end to end.
- FFmpeg's non-spec `chpl` and `CHAP` quirks are handled without forking the
  parser per file.
