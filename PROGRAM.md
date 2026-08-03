# PROGRAM.md

## 1. Product goal

Build a fast, polished, cross-platform audiobook application that focuses on:
- local playback
- library management
- resume state
- bookmarks and notes
- seamless device continuity

Version 1 is a personal listening app, not a community platform.

---

## 2. Design principles

- Local first: the app should work well without developer servers.
- Fast startup: library loading should feel instant after the first scan.
- Cross-platform: one product experience across Android, iOS, Windows, macOS, and Linux.
- Low friction: users should not need to manage technical details.
- Private by default: data stays on device unless the user explicitly syncs or backs up.
- Polished over crowded: fewer features, done well, beats many half-finished features.

---

## 3. Recommended technical direction

### UI
- Flutter
- Native-feeling, Material-inspired interface on Android
- Consistent design across platforms

### Engine
- Rust
- Core logic stays in Rust for performance, reuse, and safety

### Bridge
- flutter_rust_bridge
- Use this exact bridge between Flutter and Rust

### Storage
- SQLite
- Store library metadata, playback state, bookmarks, and settings locally

### Media handling
- Android / iOS / macOS: `just_audio` + `audio_service`
- Windows / Linux: `media_kit`
- Rust for indexing, metadata parsing, sync state, backup policy, and conversion helpers

---

## 4. Version-one scope

### 4.1 Core playback
- Play audiobook files locally
- Support common formats:
  - M4B
  - MP3
  - Opus
  - other standard audio formats where practical
- Background playback
- Pause and resume
- Seek bar
- Chapter navigation
- Playback speed control
- Sleep timer
- Smart resume behavior:
  - resume from last position
  - optional rewind on resume, such as 30 seconds before the last stop point
- Remember playback per book

### 4.2 Library management
- Scan a user-selected audiobook folder
- Detect new files in the background
- Load the library from local database cache instead of re-parsing everything every launch
- Show:
  - all books
  - in progress
  - finished
  - favorites
  - recently added
- Search by:
  - title
  - author
  - narrator
  - series
- Sort by:
  - recently added
  - last listened
  - title
  - duration
- Handle large libraries without making the user wait on startup

### 4.3 Book detail view
Each audiobook page should show:
- cover art
- title
- author
- narrator
- duration
- chapters
- file info
- last played position
- progress bar
- bookmarks
- notes
- playback settings for that book

### 4.4 Bookmarks and notes
- Add, edit, and delete bookmarks
- Store bookmark timestamps
- Attach optional notes to bookmarks
- Keep bookmark data local and synced only when the user enables sync

### 4.5 Resume and playback memory
Remember:
- last position
- playback speed
- sleep timer preference
- last device used
- last opened book

Restore the user exactly where they left off.

### 4.6 Smart rewind
When resuming after pause or app close, optionally rewind by a small amount.

Default suggestion:
- 30 seconds

This should be configurable per user and per book if needed.

### 4.7 Background library detection
- Detect audiobooks dropped into the configured folder
- Update the database incrementally
- Avoid rescanning the entire library every time
- Keep indexing in the background so the UI stays responsive

### 4.8 Device continuity
Version 1 should support syncing a user’s own devices.

Examples:
- phone to laptop
- phone to tablet
- Android to Windows
- Android to iOS
- macOS to iPad

Sync should carry:
- last position
- bookmarks
- notes
- collections
- playback speed
- sleep timer state
- simple listening state

Sync should not depend on:
- developer-hosted cloud infrastructure
- server-hosted audiobook storage

---

## 5. Transfer and sync model

### 5.1 Metadata sync
Sync only small data by default:
- current book
- current timestamp
- chapter progress
- bookmarks
- notes
- collections
- settings
- listening state

This keeps sync lightweight and fast.

### 5.2 Device-to-device audiobook transfer
If an audiobook is missing on a second device:
- prompt the user to transfer it from another owned device
- support local network transfer on the same Wi-Fi
- let the user choose:
  - current book only
  - selected books
  - all books
  - metadata only
  - audio files plus metadata

### 5.3 User-controlled backup
Allow backup to the user’s own storage:
- local backup
- optional cloud backup to the user’s own account where the platform supports it

Backup should be user-owned and user-initiated.

---

## 6. Platform and sync structure

### 6.1 Core architecture
Flutter UI → Rust core engine → playback, indexing, metadata, sync, conversion helpers → SQLite, filesystem, audio backend

### 6.2 Logical modules
- Playback engine
- Library scanner
- Metadata parser
- Bookmark manager
- Resume manager
- Sync manager
- Backup manager
- Settings manager
- Converter helper
- Search index

---

## 7. Database model

### Core tables
- `books`
- `book_files`
- `chapters`
- `playback_state`
- `bookmarks`
- `notes`
- `collections`
- `collection_items`
- `settings`
- `device_profiles`
- `sync_history`
- `library_scan_state`

### Important fields
- book identifier
- file path
- content hash or fingerprint
- title
- author
- narrator
- duration
- last position
- last played timestamp
- playback speed
- bookmark timestamp
- sync flags
- user-selected folder

---

## 8. User experience rules

- Opening the app should be quick.
- Playback should begin quickly.
- Library browsing must remain possible while audio is playing.
- Sync should happen quietly in the background.
- The app should never feel blocked by scans or conversions.
- The interface should feel modern, clean, and simple.
- Old Android-style UI is not acceptable for version 1.

---

## 9. Premium vs free direction for version 1

### Free
Keep the app genuinely useful:
- playback
- resume
- chapter navigation
- bookmarks
- library browsing
- search
- local file import
- basic settings
- smart rewind

### Pro
Reserve paid value for convenience and power:
- multi-device sync
- local network transfer
- advanced device continuity
- batch metadata tools
- advanced organization tools
- optional backup tools
- format conversion helpers
- advanced import/export

Do **not** make the basic player feel broken in free mode.

---

## 10. Features explicitly out of scope for version 1

- community chat
- community ratings
- social feed
- public reviews
- public content hosting
- server-hosted audiobook storage
- moderation-heavy social features

---

## 11. Optional future ideas, not version 1

These are intentionally excluded from the first release:
- community review pages
- audiobook discovery network
- social profiles
- public lists
- community rankings
- recommendation graph
- chat
- web-based social pages

---

## 12. Version 1 success criteria

Version 1 is successful if:
- users can import their audiobook library easily
- playback is stable and fast
- resume works reliably
- bookmarks and notes persist correctly
- the app can handle a large library without feeling slow
- moving between devices feels effortless
- the interface feels modern and trustworthy

---

## 13. Product summary

Version 1 should be:
- a high-performance audiobook player
- with local-first storage
- with strong resume and bookmark behavior
- with reliable library scanning
- with device continuity and user-owned backup
- with a clean modern UI
- without community or social complexity
