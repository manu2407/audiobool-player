# Book Player — Feature Map & Roadmap

> **Philosophy:** Your files. Your device. Your rules. No account. No cloud.
> No tracking. Buy once, own forever.
>
> Every feature either deepens user control over the listening experience, or
> it gets rejected.

**Legend:** `- [x]` shipped · `- [ ]` planned · **P0** = do now ·
**P1** = next · **P2** = later · 💰 = Pro-gated

---

## P0 — Critical path

- [x] Tap → sound latency: playback no longer waits on waveform generation
  (`loadBook` starts audio immediately; chapters/bookmarks/waveform stream in)
- [x] Waveform extraction cost: seek-sampled windows (~450× less CPU; was a
  full-book decode on every first open)
- [x] JNI panic-safety: bad inputs return error JSON instead of crashing
- [x] Playback auto-retry: one transparent recovery before error banner
- [x] Ambient fluid freezes when paused (was animating at 60–120 Hz forever)
- [x] Position ticker throttled to 5 s when screen-off/backgrounded
- [x] R8 minify + resource shrinking for release builds
- [x] Tap → sound latency measured on device: cold ~1.7 s, warm ~1.0 s,
  with prefetch cache **~0.9 s** (metadata phase now 2 ms from
  PlaybackPrepCache; remaining time is ExoPlayer prepare)
- [ ] Cold app start budget (< 2 s to interactive library) — needs device run

## Core playback (shipped)

- [x] Media3/ExoPlayer + MediaSessionService (notification, Bluetooth, audio focus)
- [x] Resume position with smart rewind (configurable)
- [x] Resume survives file rename/move (fingerprint-based relocation)
- [x] Tombstoned books survive unmounts; state restored when file reappears
- [x] Per-book playback speed, persisted
- [x] Skip silence toggle
- [x] Sleep timer: countdown + end-of-chapter
- [x] Bookmarks with notes
- [x] Chapters (embedded metadata) with jump UI
- [x] Waveform-cached peaks feeding ambient engine
- [x] Incremental folder scan (unchanged files never re-hashed)
- [x] Debounced watcher: add/remove files updates library live

## Library & folders

- [x] Folder picker via SAF tree URI
- [x] SD-card volume resolution through StorageManager (API 30+) + legacy fallback
- [x] Virtual providers (cloud/Downloads) rejected with clear messaging
- [x] Cover-art healing from embedded art + durable cache backup
- [ ] **P1** Multi-folder libraries (add several roots) 💰
- [ ] **P2** SAF bridge for cloud/virtual providers (DocumentFile walk → cache copy)
- [ ] **P2** Exclude-folder patterns per library root

## Storage management (user workflow: listen → finish → delete)

Users in this product group delete books as soon as they finish them;
storage is the scarce resource (~20 books ≈ 25 GB), so surface it.

- [ ] **P1** File size per book + total library size shown in Library
  (`BookSummary.file_size` already flows from the Rust scan) + sort by size
- [ ] **P1** Delete book from inside the app (SAF document delete + confirm)
- [ ] **P1** Completion detection (`position ≥ duration − 2 s`, one-shot):
  fires the "Finished — free 940 MB?" prompt instead of writing a badge
- [ ] **P2** Completed-book archive: visible `BookPlayer/DataStatics/`
  folder inside the library root (app-branded, not hidden). On completion
  ONLY, snapshot cover + metadata keyed by fingerprint into
  `covers/<fp>.jpg` + `archive.jsonl`. Deleted finished books remain in
  History tagged `deleted` (cover + hours listened); unfinished deletions
  leave no trace. Same folder doubles as future auto-backup home.

## Player UI polish

- [x] Ambient cover-hue fluid backdrop, palette extracted per cover
- [x] Self-collecting leaves: position ticks don't recompose the screen tree
- [ ] **P0** SlimSeekBar drag UX review (seek while dragging vs on release)
- [ ] **P1** Bookmark preview scrub (play ±3 s around bookmark before jumping)
- [ ] **P1** Sleep-timer fade-out volume + shake-to-snooze
- [ ] **P1** Finished-book shelf + "continue series" suggestion
- [ ] **P2** Custom cover override (pick any image for a book)

## Power-user controls (love-triggers)

- [ ] **P0** Headset/Bluetooth button remapping (single/double/triple click actions)
- [ ] **P1** Speed steps ±0.05 with per-book memory already in place
- [ ] **P1** Trim silence at chapter start/end (configurable ms)
- [ ] **P1** Statistics: hours listened, day streak, books finished
- [ ] **P2** Widget + quick-tile for play/pause
- [ ] **P2** OPML export of library

## Audio engine (Pro showcase) 💰

- [x] Equalizer with presets + custom bands (persisted)
- [x] Loudness boost, Bass boost
- [ ] **P1** Per-book EQ preset memory ("this narrator needs +4 dB @ 3 kHz")
- [ ] **P2** Ambient fluid themes beyond cover-palette (Pro cosmetics)

## Data ownership

- [ ] **P1** Backup/restore to single file: positions + bookmarks + settings + EQ
- [ ] **P1** "Zero network" audit & statement in README (only storage permission)
- [ ] **P2** Auto-backup on app exit to library folder

## Monetization (decided)

- Model: freemium + 15-day all-features trial + lifetime Pro ($4.99, early-bird ~$2.99)
- No ads (screen-off usage = zero inventory; category leader is ad-free too)
- Free forever: playback, library, speed, sleep timer, ≤10 bookmarks/book, 1 folder
- Pro: unlimited bookmarks, multi-folder, EQ/enhancements, ambient themes,
  waveform seekbar, M4B Repair tool
- [ ] **P0** EntitlementRepository: trial clock (`first_launch_at`) + purchase
  state in Rust settings store; gating helpers for ViewModels/UI
- [ ] **P0** Paywall screen (perpetual-license promise front and center)
- [ ] **P1** Play Billing integration: one-time non-consumable SKU,
  queryPurchasesAsync on start/resume, acknowledge within 3 days
- [ ] **P1** License-key channel: Ed25519-signed keys verified in-app (no server),
  for direct/GitHub/F-Droid buyers
- [ ] **P2** Usage-gated fallback option (Repair: 3 free uses) if trial feels wrong

## Distribution & promise

- [ ] **P0** Play Console listing (prerequisite for billing) + internal testing track
- [ ] **P1** Direct channel: GitHub Releases as the "forever page"
- [ ] **P1** Public wording: perpetual license, v1.x updates included, v2 may be
  separate; builds downloadable as long as GitHub exists
- [ ] **P2** F-Droid / Obtainium metadata

## Desktop/iOS (Flutter shell)

- [x] Shared Rust core across platforms
- [x] Pluggable backends (media_kit desktop, just_audio, audio_service, fake-for-tests)
- [ ] **P2** EQ parity with Android AudioEngine
- [ ] **P2** License-key unlock shared across platforms

## Performance budgets (from BENCHMARKS.md culture)

| Path | Budget | Status |
|---|---|---|
| Tap book → sound | < 800 ms warm | ✅ measured ~0.9 s (2 ms metadata via cache + ExoPlayer prepare) |
| Chapterless probe per scan event | O(1) queries | ✅ 34–29× faster |
| File-path lookup (waveform) | O(1) indexed | ✅ 164–494× faster |
| Waveform extraction (742 MiB) | seconds | ✅ 101 s → 0.23 s |
| Watcher detection (1000 files) | ≤ 150 ms batch | ✅ 108 ms |
| Cold start to library | < 2 s | ⏳ needs device run |
