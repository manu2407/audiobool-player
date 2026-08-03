# BENCHMARKS.md

## Purpose

This document defines the quality gates for the audiobook app.

A feature is not finished if it feels finished. It is finished only when it meets the budget, passes tests, and behaves well on real devices.

---

## 1. Benchmarking rule

No performance-sensitive change is considered complete until it has:
- a measured baseline
- a measured after-change value
- a clear note explaining the device, OS, build mode, and test size
- a decision about whether the result is acceptable

Use release or profile builds for real measurements.

Do not rely on debug numbers as proof of performance.

---

## 2. Primary measurement tools

### Flutter
Use:
- `flutter run --profile`
- Flutter DevTools
- `integration_test`

### Rust
Use:
- `cargo test`
- `cargo bench`
- `criterion`

### Android
Use:
- Android Studio Profiler
- Perfetto
- `adb shell am start -W`

### iOS / macOS
Use:
- Xcode Instruments
- Time Profiler
- Energy Log

### Windows / Linux
Use:
- release builds
- platform profilers where available
- timing instrumentation around the Rust core and Flutter shell

---

## 3. Performance budgets

Targets to keep in mind:

- Cold launch: under 1.5 seconds
- Warm launch: under 500 ms
- Playback start: under 50 ms
- Pause: under 30 ms
- Resume playback: under 100 ms
- Search: under 100 ms
- Cached library open: under 300 ms
- Background metadata sync: under 500 ms for normal small-state payloads
- Device discovery on same Wi-Fi: under 2 s in normal LAN conditions

If a target cannot be met, the implementation must explain why and record the measured result.

---

## 4. Battery and background-work budgets

The app should:
- avoid unnecessary CPU wakeups
- avoid continuous scans
- use filesystem watching or equivalent event-driven updates where possible
- keep background work limited to when it is actually needed
- keep playback efficient when the screen is off
- avoid holding wakelocks longer than necessary

Never make the battery story depend on constant polling.

---

## 5. Feature-level benchmark checklist

### Library scanning
Measure:
- initial scan time
- incremental scan time
- time to rebuild from cache
- memory growth during large scans
- number of filesystem events handled per second without UI slowdown

### Library browsing
Measure:
- time to open the library
- scroll smoothness on large libraries
- search latency
- sort latency
- time to switch between Started / Finished / New / Favorites views

### Playback
Measure:
- time from tap to audio output
- pause latency
- resume latency
- seek latency
- background playback stability
- lock-screen control latency

### Resume and rewind
Measure:
- accuracy of resume position
- optional rewind behavior
- correctness across app restarts and device restarts
- correctness after device sync

### Chapters and bookmarks
Measure:
- chapter extraction time
- time to jump to a chapter
- bookmark save latency
- bookmark restore accuracy

### Sync and transfer
Measure:
- device discovery time
- metadata sync time
- local transfer time for small and large books
- reconnection behavior
- failure recovery when a device disappears mid-transfer
- duplicate detection when the same book already exists on the target device

### Conversion helpers
Measure:
- throughput
- memory use
- output quality
- failure handling on unsupported files
- transcode-on-import overhead

---

## 6. Practical pass/fail rules

A feature passes only when it is both:
- correct
- within budget

Examples of failure even if the feature "works":
- scanning causes obvious UI stutter
- sync blocks playback
- startup becomes slower after adding a feature
- resume restores the wrong book or wrong timestamp
- battery use rises sharply for no user-visible benefit

---

## 7. Regression policy

Every performance-sensitive change should record:
- what was measured
- on what device or environment
- before and after values
- whether the change improved or worsened the result

Do not allow regressions to accumulate quietly.

Keep a simple benchmark log in the repo so the project can see whether it is getting better or worse over time.

---

## 8. Device realism rule

Benchmarks must include at least one slower or mid-range device.

If a feature is only fast on a powerful development machine, it is not production-ready.

---

## 9. UX-feel checkpoints

Performance is not only about numbers.

The app should feel:
- responsive
- immediate
- non-blocking
- predictable
- stable during background work

If the user has to wait for a spinner, the code should justify why that wait is unavoidable.

---

## 10. Release gate

Before release, re-check:
- startup
- scanning
- playback
- seek
- resume
- sync
- backup
- conversion
- battery

If any release candidate misses a core budget, it is not a release candidate.
