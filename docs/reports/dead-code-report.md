# Dead Code Report — Audiobool-player (apps/android)

Date: 2026-08-22
Scope: `apps/android/app/src/main` (Kotlin sources only)

## Method

1. Extracted every top-level declaration (`class/object/interface/enum`, top-level `fun`) from all Kotlin files.
2. Cross-referenced each symbol against the full source tree (excluding and then including the declaring file) using ripgrep.
3. Manually verified candidates for framework entry points (manifest, JNI symbol tables, Compose `@Preview` tooling) before cutting.
4. Recompiled (`compileDebugKotlin`) after every removal.

## Removed

| Item | File | Lines | Why it's dead |
|---|---|---|---|
| `WaveformProgressBar` + preview | `ui/player/components/WaveformProgressBar.kt`, `WaveformProgressBarPreview.kt` | 242 + 87 | Only reference was its own `@Preview`. Player renders `SlimSeekBar` instead. |
| `LibraryTopBar`, `CategoryFilters`, `SortMenu`, `ViewModeToggle`, `ViewModeIcon` | `ui/library/components/LibraryTopBar.kt` | 219 | Whole file unreferenced; LibraryScreen implements its own header/chips/sort UI. |
| `FluidShader` object | `ui/player/fluid/FluidShader.kt` | 81 | Never referenced; AmbientFluidBackdrop uses gradient Boxes, not an AGSL shader. |
| `BookCard`, `GridBookCard`, `ListBookCard`, `CompactBookCard`, duplicate `formatDuration` | `ui/library/components/BookCard.kt` | ~261 | Card variants superseded by LibraryScreen's own `GridBookItem`/`ListBookItem`. File trimmed to just the live `BookCover` composable (318 → 57 lines). |

**Total: ~890 lines deleted.** Build verified green after removal.

## Reviewed and kept (intentionally "unused")

| Item | File | Reason kept |
|---|---|---|
| `dev.m4btool.M4bTool` | `dev/m4btool/M4bTool.kt` | **Important** (user-confirmed): JNI wrapper — package/class names must match the native symbol table. Backs the Repair feature via `M4bToolBridge`. |
| `NativeBridge`, `JsonResponse`, `LibraryWatchCallback` | `bridge/NativeBridge.kt` | Live JNI surface used by repository layer. |
| Theme previews (`ObsidianPreview`, etc.) | `ui/theme/ThemePreview.kt` | Compose `@Preview` tooling — unused at runtime by design. |
| `MainActivity`, `Screen` | `MainActivity.kt` | Manifest entry point (false positive). |
| Private helpers in History/Repair/Settings/PlayerSheets/PlayerScreen | various | Used within their own files (initial scan false positives). |

## Related duplicates worth consolidating later (not removed)

- `formatDuration()` is now private in `LibraryScreen.kt`; PlayerScreen has near-identical `formatTotal()`. Candidate for a shared `util/TimeFormat.kt`.
- Two parallel card systems existed (BookCard.kt vs LibraryScreen items); only one survived — if a Compact view mode returns, rebuild it from the live list item.

## Tooling note

Scan scripts live in `/tmp/opencode/deadscan.sh` + `deadscan2.sh` (ephemeral). Rerun idea for CI:

```bash
rg -o "\bSymbol\b" apps/android/app/src/main --type-add 'kt:*.kt' -t kt | wc -l   # <= 1 means dead
```
