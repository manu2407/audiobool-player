# ADR-001: Keep platform playback behind one player boundary

## Status

Accepted

## Date

2026-08-02

## Context

Version one needs one player UI across Android, iOS, macOS, Windows, and Linux,
but the project specification assigns different playback backends to those
platform groups. The first UI slice also needs to be testable without binding
the widgets to a concrete native player.

## Decision

The Flutter player feature talks to a small `PlaybackBackend` boundary.

- Android, iOS, and macOS use `just_audio`.
- Windows and Linux use `media_kit`.
- `PlayerController` owns transient UI-facing state and seek validation only;
  durable playback and resume policy remain reserved for the Rust core.
- Native decoding and audio output remain inside the selected backend.

The first slice does not add background media-session integration. That belongs
in the next player PR using the already-pinned `audio_service` package, once
the platform runners and lifecycle configuration exist.

## Alternatives considered

### One backend on every platform

Rejected because the project architecture explicitly assigns `just_audio` to
mobile/Apple platforms and `media_kit` to Windows/Linux.

### Playback logic inside widgets

Rejected because it would make state, lifecycle, and failure handling harder to
test and would violate the Flutter/Rust module boundary.

### Add background playback now

Deferred because the current repository has no generated Flutter platform
runners yet. Adding service configuration before those runners exist would
create setup without a verified user-visible benefit.

## Consequences

- The player screen is backend-independent and can be tested with a fake.
- Backend-specific packages stay out of widgets.
- The app currently has a real local-file playback path, but no library/import
  flow yet.
- Background playback and lock-screen controls remain incomplete until the
  `audio_service` integration PR.

## Update (2026-08-03): background playback implemented

The deferred `audio_service` integration is now complete:

- `AudioServiceBackend` routes Android/iOS/macOS through `audio_service`
  (`just_audio` player owned by `AudiobookAudioHandler`); Windows/Linux still
  use `media_kit`.
- `MainActivity` extends `AudioServiceActivity`; the manifest declares the
  `AudioService` service, `MediaButtonReceiver`, and media-playback
  foreground-service permissions.
- The media notification shows play/pause, ±30s rewind/fast-forward, chapter
  previous/next, a seek bar, the accent-colored notification icon, and cover
  art; verified on a physical Android 11 device.
- Release builds set `shrink=false` (Flutter's Gradle plugin enables R8
  resource shrinking by default, which otherwise strips the runtime-looked-up
  notification icons from the APK).
