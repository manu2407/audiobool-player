# Audiobool Continuity Handoff

## Snapshot

- **Snapshot date:** 2026-08-03
- **Time zone:** Asia/Kolkata (IST)
- **Workspace:** `/home/manu/my self coded programs/Audiobool-player`
- **Application:** Flutter audiobook player with a Rust core and SQLite store.
- **Last verified package:** `com.example.audiobool_player`
- **Last verified device:** physical Samsung Galaxy M51 (`SM-M515F`, Android 11,
  API 31), connected over USB as `RZ8N92CA2GE`. The AVD `medium_phone` emulator
  is no longer used for verification — it was too slow on this machine, so the
  user connects their phone for testing.

The app is feature-complete for the current milestone: local-library playback,
background audio with a fully functioning media notification, immersive player
UI, and a settings hub. The next mission is a UI/UX upgrade pass; no new
feature work was requested before that.

## What is complete

### Background audio (audio_service, fully wired)

- `audio_service 0.18.19` + `audio_session` + `rxdart` power background
  playback on Android (iOS/macOS wired the same way through `AudioServiceBackend`).
- `AudiobookAudioHandler` (`apps/flutter/lib/playback/audio_handler.dart`)
  owns the `just_audio` player, chapter-aware `skipToNext`/`skipToPrevious`,
  ±30s `rewind`/`fastForward` (matching the player page), custom `load` and
  `setSpeed` actions, and broadcasts the `mediaItem` (title, author, duration,
  cover art) to the media session.
- `PlaybackBackend.loadFile` takes `{path, title, author, coverArtPath, bookId,
  chapters}`; `PlayerController` forwards `{startMs, endMs}`.
- Android manifest: `AudioService` service (with a `<meta-data>` referencing
  `@drawable/ic_notification` so release resource optimization keeps the icon),
  `MediaButtonReceiver`, `POST_NOTIFICATIONS`, `WAKE_LOCK`,
  `FOREGROUND_SERVICE_MEDIA_PLAYBACK`; `MainActivity` extends
  `com.ryanheise.audioservice.AudioServiceActivity` and exposes an
  `audiobool/notifications` channel (permission state + request, API 33 check).
- `Info.plist` sets `UIBackgroundModes: [audio]`.
- Notification: monochrome headphones icon (`ic_notification.xml`),
  `notificationColor` = the restored custom hero accent, and cover art
  materialized to a temp file for asset covers (`_materializeArt` in the
  handler). `requestNotificationPermission()` is called from `main.dart` after
  `AudioService.init`.
- Verified on the phone: notification shows title/author, accent-colored icon,
  seek bar, and buttons; MEDIA_BUTTON 85 pauses, 87 skips chapters; position
  advances with the screen off.

### Release build icon stripping (fixed)

- Flutter's Gradle plugin enables R8 resource shrinking **by default** for
  release builds. `aapt2 optimize` then removed every drawable not referenced
  from the manifest — including the `audio_service_*` notification icons
  (looked up by name at runtime), which made notification buttons render
  blank on the device.
- Fix: `shrink=false` in `android/gradle.properties` (verified: all 34
  drawables now ship in the APK), plus the manifest `<meta-data>` reference as
  belt-and-suspenders for `ic_notification`.
- A `values/keep.xml` was tried first and does **not** work for this path (the
  `optimizeReleaseResources` step only honors manifest references).

### Notification controls

- `playbackState.controls` now declares `rewind`, `skipToPrevious`,
  play/pause, `skipToNext`, `fastForward` with compact indices `[1,2,3]`.
- `onRewind`/`onFastForward` jump ±30 seconds (clamped by `just_audio`),
  matching the player page's `replay_30`/`forward_30` buttons.

### Immersive player redesign

`apps/flutter/lib/features/player/player_page.dart` was rewritten:

- `AmbientArtworkBackdrop`: cover art (cacheWidth 96) blurred behind a
  full-screen gradient scrim + `accentHero` aurora glow that ignites when
  playing (AnimatedSwitcher crossfade).
- `_PlayingBars`: animated three-bar equalizer next to "Now Playing".
- `PlayerArtworkCard`: circular glowing ring + layered shadow, rounded-square
  252×252 artwork (borderRadius 30).
- Title/author/narrator now displayed under the artwork (previously absent).
- `PlayerStatTile` glass bento tiles: Time Left / Chapters Left / Completed /
  Est. Finish; glass chapter pill; controls row with
  `replay_30/forward_30/skip_prev/skip_next` + circular accentHero play/pause.
- Helpers: `_formatDuration`, `_estFinish`, `_jumpChapter`.

### Settings hub additions

- `apps/flutter/lib/features/settings/changelog.dart`: `appVersion`
  ("0.1.0 (build 1)") and a `changelog` list of `ChangelogEntry` (version, date,
  notes) — the data source for the UI.
- `settings_page.dart` gained two sections:
  - **What's New**: version badges + dated bullet changelog in a GlassCard.
  - **About**: logo, app name, version, local-first/privacy description.
- Existing sections: audio presets, theme presets, custom hero accent,
  playback preferences (smart rewind, default speed) — all persisted through
  the Rust `settings` KV store.

### Preloaded audiobook removed

- `assets/preloaded/` (the 132 MB `the_mayor_of_noobtown.m4b` + cover) is
  deleted; pubspec asset entries removed.
- `RustLibraryRepository` no longer seeds a preloaded book
  (`_seedPreloadedBook` and its constants removed).
- `MockLibraryRepository` defaults no longer include the Noobtown entry;
  `library_page_test.dart` fixture updated.
- The app now depends entirely on the local library scan.
- **APK size: 219 MB → 91.6 MB.**

### Player UI/UX (from previous milestone, still current)

- Current chapter shown below title/author; chapter drawer with full count,
  timestamps, active highlight; numeric M4B markers rendered as
  `Chapter N`.

### Bookmarks, notes, and sleep timer (previous milestone, still current)

- Timestamped bookmarks with optional notes; list, seek-to, delete.
- Sleep timer: 15 min, 30 min, end of current chapter, off.
- Rust schema v4: `playback_state.playback_speed`, `bookmarks`,
  `settings` tables; bridge methods `add_bookmark`, `list_bookmarks`,
  `update_bookmark_note`, `delete_bookmark`, `save_playback_speed`,
  `playback_speed`, `set_setting`, `setting`.

### Embedded chapter parsing (previous milestone, still current)

- `crates/metadata/src/embedded.rs`: ID3v2 `CHAP`/`CTOC` and MP4 `chpl`
  parsers; `resolve_chapters` precedence embedded → sidecars → single
  "Full Audiobook" fallback.

## Verification completed

### Flutter

- `flutter analyze lib/ test/` — **no issues**.
- `flutter test` — **10 passed** (includes the two fakes fixed to the current
  `loadFile` signature and the player-page author text expectation).

### Rust

- `cargo test --workspace`, `cargo fmt --all -- --check`, and
  `cargo clippy --workspace --all-targets` were clean at the previous
  snapshot; no Rust changes since.

### Android release build

- `flutter build apk --release` succeeds (~44 s incremental).
- Verified in the APK via `aapt2 dump resources`: `drawable/ic_notification`
  and all `audio_service_*` button icons present (34 drawables).
- Installed and tested on the physical phone (`SM-M515F`, Android 11).

## Known incomplete work

1. **Bookmark note editing UI** — creation, deletion, and the Rust API exist;
   the UI to edit an existing note is not exposed.
2. **Favorites category** — the Library "Favorites" chip is a no-op filter
   (no favorites data model yet).
3. **Sidecar regression coverage** — parsers are unit-tested, but the
   end-to-end device path for a folder containing `.cue`/`openbook.json`/
   `libby.txt` sidecars still lacks a device-level test.
4. **Speed-preference edge case** — `PlayerController.loadFile` treats a saved
   speed of exactly 1.0 as "not saved". Harmless today (default is 1.0).
5. **Rust audit backlog** (from `audit.md`/`issues.md`, still open): WAL mode
   pragmas, migration v5 (album/publisher/genre/year/description, bitrate,
   sample rate), search/sort pushed to SQL with pagination, scanner thread cap
   `.min(2)`, cover-art cache LRU, sleep-timer drift, FRB sync→async.
6. **"Unknown author" fallback** — books without an author show "Unknown
   author" in the notification. Acceptable for now.

## Next work order

Per the user's direction, feature work is on hold. The next mission is a
**UI/UX upgrade pass** on the existing immersive design. When that starts:

1. Audit the current player page, library page, and settings page against
   `DESIGN_TOKENS.md` and `UI_AGENT.md` (spacing grid, typography scale, motion,
   component reuse).
2. Sweep remaining audit items (bookmark note editing UI, favorites model,
   WAL/v5 migration, SQL search) as a separate, later milestone.

## Build environment notes

- Android SDK tools at `/home/manu/Development/Android/Sdk`; `adb` at
  `.../platform-tools/adb`.
- Release build requires:
  ```sh
  export JAVA_HOME=/usr/lib/jvm/java-17-openjdk
  export PATH="$HOME/.rustup/toolchains/stable-x86_64-unknown-linux-gnu/bin:$PATH"
  cd apps/flutter && flutter build apk --release
  ```
- Install to the phone: `adb install -r build/app/outputs/flutter-apk/app-release.apk`,
  then `adb shell appops set com.example.audiobool_player MANAGE_EXTERNAL_STORAGE allow`.
- The phone is Android 11, so `POST_NOTIFICATIONS` does not exist; notification
  permission is auto-granted. Screen state: if the phone is PIN-locked or
  dozing, ask the user to unlock it before UI verification.
- The persistent shell session's working directory can drift after `cd`
  commands; start each command with an explicit absolute `cd`.

## Handoff rule

The next model should not restart the project from scratch. It should read
`docs/CONTINUITY_MANIFEST.md`, then this document, inspect the current worktree,
and continue from "Next work order". If a requirement appears to conflict with
the existing architecture, ask the user before redesigning the Flutter/Rust/
SQLite boundary.
