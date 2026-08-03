# Continuity Manifest

**Snapshot date:** 2026-08-03  
**Project:** Audiobool audiobook player  
**Workspace:** `/home/manu/my self coded programs/Audiobool-player`

This is the short handoff for the next coding model. Read the documents below
in this order before changing code.

## Required reading

1. `AGENT.md` — agent behavior, review gates, testing, and safety rules.
2. `ARCHITECTURE.md` — pinned Flutter/Rust/SQLite/bridge boundaries.
3. `PROGRAM.md` — product scope and version-one requirements.
4. `CODING_STANDARDS.md` — module, dependency, Rust, Flutter, and testing rules.
5. `BENCHMARKS.md` — performance budgets and measurement expectations.
6. `DESIGN_TOKENS.md` + `UI_AGENT.md` — the design language governing the
   current immersive UI (and the next UI/UX upgrade mission).
7. `docs/decisions/ADR-001-player-backend-boundary.md` — playback boundary.
8. `docs/decisions/ADR-002-rust-database-and-bridge-foundation.md` — Rust and SQLite foundation.
9. `docs/decisions/ADR-003-playback-memory-and-smart-resume.md` — resume persistence.
10. `docs/decisions/ADR-004-m4b-chapter-resolution-and-player-layout.md` — chapter resolution and player layout.
11. `docs/CONTINUITY_HANDOFF.md` — exact current state and next actions.

## Give these files to the next model

If the next model can access this repository, give it the repository path and
tell it to read `docs/CONTINUITY_MANIFEST.md` first. If files must be copied or
attached manually, provide:

- all documents listed under Required reading;
- the source tree under `apps/flutter/lib/`;
- the Rust crates under `crates/`, including the fixture generator
  `crates/fixtures/generate.sh` and its outputs (chaptered MP3/M4B fixtures
  are needed for the embedded-chapter tests);
- `apps/flutter/pubspec.yaml`, `flutter_rust_bridge.yaml`, and
  `apps/flutter/rust_builder/`;
- `apps/flutter/android/app/src/main/res/` (the custom notification icon
  `drawable/ic_notification.xml` is app source, not generated).

There is no preloaded audiobook fixture anymore — the app is local-library
only. Build outputs, `/tmp` screenshots, and the temporary Rust toolchain do
not need to be transferred.

## One-sentence continuation prompt

> Continue Audiobool from `docs/CONTINUITY_HANDOFF.md`. Preserve the Flutter →
> Rust → SQLite boundaries, inspect the existing worktree first, and continue
> with the UI/UX upgrade mission described under "Next work order".
