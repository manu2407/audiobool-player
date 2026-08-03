# ADR-002: Establish a Rust-owned SQLite and bridge foundation

## Status

Accepted

## Date

2026-08-02

## Context

The first Flutter slice can render the player, but the application has no
durable library store or Rust core yet. The project specification assigns
database orchestration and library state to Rust, with `flutter_rust_bridge`
as the only Flutter/Rust boundary.

## Decision

- Use a Cargo workspace with `crates/db` and `crates/core`.
- Keep SQLite connection and migration mechanics inside `audiobool-db`.
- Expose Flutter-facing `BookSummary` and `LibraryFolder` DTOs from
  `audiobool-core`.
- Expose the opaque `LibraryStore` through `flutter_rust_bridge`.
- Start with schema version 1 containing `books`, `book_files`, and
  `library_scan_state`.
- Use bundled SQLite through `rusqlite` so platform builds do not depend on a
  preinstalled system SQLite version.

The scanner, metadata parser, and Flutter library UI remain separate work
packages. They consume the DTO contract without owning database migrations.

## Alternatives considered

### SQLite directly from Flutter

Rejected because the architecture assigns database orchestration to Rust and
the same store must be reusable across all supported Flutter platforms.

### One crate containing database, scanner, and metadata parsing

Rejected because it would create a multi-responsibility Rust module and make
scanner changes harder to test independently.

### Unbundled system SQLite

Rejected for the first release because Android, iOS, Windows, macOS, and Linux
should not depend on matching system SQLite installations.

## Consequences

- Rust tests can verify persistence without Flutter or a device.
- Flutter gets a stable typed contract before the library UI is wired.
- The first schema intentionally excludes playback, bookmarks, sync, and
  settings tables; those belong to their own modules and migrations.
- Bridge code generation is configured but remains a separate integration step
  once the Flutter Rust host is added.
