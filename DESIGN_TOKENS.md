# DESIGN_TOKENS.md

## Purpose

This document serves as the **Single Source of Truth (SSoT)** for every visual value, spacing rule, color token, typography scale, animation duration, and elevation specification in the Audiobool application.

No magic numbers, raw hex codes, or arbitrary inline dimensions are permitted in Flutter code. All UI implementations must reference these tokens directly via `AppTokens` or the custom `ThemeData` extensions.

---

## 1. Spacing System

All layout dimensions, paddings, margins, and gaps must strictly adhere to this 8dp/4dp baseline grid system.

| Token | Value | Recommended Usage |
| :--- | :--- | :--- |
| `Spacing.xxxSmall` | `2dp` | Micro-gaps between badge icon and text |
| `Spacing.xxSmall` | `4dp` | Tight internal element padding, icon-text gap |
| `Spacing.xSmall` | `8dp` | Standard internal component padding, chip spacing |
| `Spacing.small` | `12dp` | Sub-card padding, list item vertical gaps |
| `Spacing.medium` | `16dp` | Standard screen edge margin, card content padding |
| `Spacing.large` | `24dp` | Section spacing, card-to-card separation |
| `Spacing.xLarge` | `32dp` | Major visual group separation, artwork-to-controls gap |
| `Spacing.xxLarge` | `48dp` | Screen header top margin, Hero section separation |
| `Spacing.xxxLarge` | `64dp` | Player artwork top offset, bottom dock margin |

---

## 2. Color System (Dark-First Palette)

Audiobool uses a dark-first color philosophy designed for low-light listening, high contrast readability, and zero eye fatigue.

### 2.1 Background & Neutral Surfaces
| Token | Hex Code | Purpose |
| :--- | :--- | :--- |
| `Colors.bgBase` | `#0F1115` | Absolute background canvas color |
| `Colors.bgSurface` | `#161920` | Secondary surface (scaffold body background) |
| `Colors.bgCard` | `#1E222D` | Primary card background, list item container |
| `Colors.bgCardHover` | `#262B39` | Card active / pressed / hover surface state |
| `Colors.bgElevated` | `#2A2F3E` | Popups, modal sheets, floating menus |
| `Colors.bgGlass` | `rgba(30, 34, 45, 0.75)` | Backdrop blur glassmorphism background |

### 2.2 Accent & Interaction Colors
| Token | Hex Code | Purpose |
| :--- | :--- | :--- |
| `Colors.accentPrimary` | `#6E85B7` | Primary active accent (Play button, selected tab) |
| `Colors.accentPrimaryLight`| `#8A9ECC` | Highlighted accent state, focus ring |
| `Colors.accentSecondary` | `#4C5D8A` | Subdued accent state, active slider track |
| `Colors.accentMuted` | `rgba(110, 133, 183, 0.15)` | Selected item background tint |

### 2.3 Text & Content Colors
| Token | Hex Code / Opacity | Purpose |
| :--- | :--- | :--- |
| `Colors.textPrimary` | `#F0F2F5` (94% White) | Primary titles, book names, active times |
| `Colors.textSecondary` | `#A0A7B5` (65% White) | Authors, narrators, elapsed time, subtitles |
| `Colors.textMuted` | `#6C7485` (40% White) | Inactive labels, total duration, subtle hints |
| `Colors.textDisabled` | `#454B57` (25% White) | Disabled buttons and non-interactive items |

### 2.4 Functional & Status Colors
| Token | Hex Code | Purpose |
| :--- | :--- | :--- |
| `Colors.statusSuccess` | `#4EAE87` | Sync completed, backup saved |
| `Colors.statusWarning` | `#E0A25D` | Low battery alert, sync warning |
| `Colors.statusError` | `#D95D5D` | Download failure, playback error |
| `Colors.borderSubtle` | `rgba(255, 255, 255, 0.08)` | Standard card/divider subtle stroke |
| `Colors.borderFocused` | `rgba(110, 133, 183, 0.40)` | Active focus outline |

---

## 3. Typography System

The typography hierarchy uses a modern, clean font family (`Inter` or system default fallback) with precise line-heights and letter-spacing for maximum readability.

> **Rule**: Maximum **3 text styles** per screen hierarchy level.

| Style Token | Size (sp) | Weight | Line Height | Letter Spacing | Purpose |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `Typography.displayHero` | `28sp` | Bold (700) | 1.2 | -0.5 | Player Book Title (Main Player) |
| `Typography.titleLarge` | `20sp` | SemiBold (600) | 1.3 | -0.2 | Section Headers, Book Detail Title |
| `Typography.titleMedium` | `16sp` | Medium (500) | 1.35 | 0.0 | Card Titles, Sheet Headers, List Title |
| `Typography.bodyLarge` | `14sp` | Regular (400) | 1.45 | 0.1 | Primary body text, Chapter names |
| `Typography.bodyMedium` | `13sp` | Regular (400) | 1.4 | 0.1 | Secondary metadata, Author/Narrator |
| `Typography.caption` | `12sp` | Medium (500) | 1.3 | 0.2 | Timestamps, Badges, Small indicators |
| `Typography.labelMicro` | `10sp` | SemiBold (600) | 1.2 | 0.5 | Uppercase category tags, Speed chips |

---

## 4. Border Radius System

All visual containers use consistent corner rounding. Sharp 0dp corners are forbidden unless explicitly required for edge-to-edge full-bleed containers.

| Token | Radius Value | Component Target |
| :--- | :--- | :--- |
| `BorderRadius.small` | `8dp` | Small chips, dropdown items, tooltip pills |
| `BorderRadius.medium` | `12dp` | Artwork thumbnails, chapter tiles, input fields |
| `BorderRadius.button` | `18dp` | Primary & secondary action buttons |
| `BorderRadius.card` | `24dp` | Standard cards, GlassCard containers, BookCard |
| `BorderRadius.dialog` | `28dp` | Modal bottom sheets, central confirmation dialogs |
| `BorderRadius.miniPlayer` | `16dp` | Floating MiniPlayer container dock |
| `BorderRadius.pill` | `100dp` | Capsule badges, seek pill indicators, tag filters |

---

## 5. Motion & Animation Tokens

Animations are stateful, calm, and functional. Decorative bounce or elastic effects are strictly forbidden.

| Token | Duration | Curve | Purpose |
| :--- | :--- | :--- | :--- |
| `Motion.fast` | `150ms` | `Curves.easeOut` | Button press state, active toggle switch |
| `Motion.normal` | `250ms` | `Curves.easeOut` | Card tap transition, list fade-in, sheet slide |
| `Motion.slow` | `350ms` | `Curves.easeInOut` | Full Player expansion / collapse, page route |
| `Motion.progress` | `200ms` | `Curves.linear` | Smooth scrubbing and audio time updates |

---

## 6. Elevation & Glassmorphism Tokens

Elevations in dark mode use subtle shadow offsets combined with light surface tint overlays.

| Token | Shadow Elevation | Surface Tint Overlay | Backdrop Blur | Usage |
| :--- | :--- | :--- | :--- | :--- |
| `Elevation.none` | `0dp` | `0%` | None | Base page background |
| `Elevation.low` | `2dp` | `2%` | None | Standard library card |
| `Elevation.medium` | `8dp` | `5%` | `blur(10px)` | Floating MiniPlayer dock, dropdowns |
| `Elevation.high` | `16dp` | `8%` | `blur(20px)` | Modal Bottom Sheets, Central Dialogs |

---

## 7. Touch Target & Icon Sizing Tokens

All interactive elements must maintain comfortable touch targets for effortless one-handed operation.

| Token | Dimension | Purpose |
| :--- | :--- | :--- |
| `TouchTarget.min` | `48 x 48 dp` | **Absolute minimum touch target** for any button/icon |
| `TouchTarget.playMain` | `64 x 64 dp` | Main Play/Pause hero button on Player screen |
| `IconSize.small` | `16 dp` | Inline timestamp icon, subtitle metadata bullet |
| `IconSize.regular` | `24 dp` | Standard app bar icon, list tile trailing action |
| `IconSize.large` | `32 dp` | Skip 30s / rewind 15s player control icons |
| `IconSize.hero` | `48 dp` | Hero state empty icon, player central playback icon |

---

## 8. Component Specific Spec Tokens

| Component | Token Key | Spec Value |
| :--- | :--- | :--- |
| **MiniPlayer** | Height | `68dp` |
| **MiniPlayer** | Bottom Margin | `12dp` (above nav bar/screen edge) |
| **MiniPlayer** | Artwork Size | `48 x 48 dp` (`BorderRadius.medium`) |
| **BookCard** | Aspect Ratio | `1:1` (square) or `2:3` (book cover aspect ratio) |
| **PlaybackSlider** | Track Height | `4dp` (normal) / `8dp` (active touch) |
| **PlaybackSlider** | Thumb Radius | `8dp` |
| **BottomSheet** | Drag Handle | `36 x 4 dp` (`BorderRadius.pill`, color: `Colors.textMuted`) |

---

---

## 10. Canonical Visual Reference Directives

Derived from the visual reference designs (`input_file_0.png` and `input_file_1.png`):

### 10.1 Floating Translucent Navigation Dock
- **Shape**: Pill container (`BorderRadius.pill`, `100dp`).
- **Surface**: Translucent dark glass (`bgGlass` `#1E222D` with `75% opacity` + `16dp backdrop blur`).
- **Active Tab**: Circular highlighted container around active icon (`accentPrimary` or soft light tint).
- **Position**: Floating `12-16dp` above bottom screen edge / safe area inset.

### 10.2 Ambient Radial Glow
- **Effect**: Soft atmospheric radial gradient behind top header or hero artwork.
- **Gradient**: Center `#262F45` (15-25% opacity) fading out to `#0F1115` (0% opacity) over a radius of `250-350dp`.
- **Purpose**: Adds visual depth and emotional warmth to Now Playing screen without distracting contrast.

### 10.3 Hero Playback Progress Arc & Artwork
- **Artwork Container**: Soft rounded artwork (`BorderRadius.card` `24dp` or circular thumbnail).
- **Progress Representation**: Either a circular progress arc surrounding artwork with a glowing indicator dot, or a dynamic audio waveform visualizer.
- **Hero Play/Pause Button**: Prominent `64x64 dp` circular button with vibrant high-contrast accent fill (`#FF6F59` warm coral or `#6E85B7` slate blue) and white play/pause icon.

### 10.4 Tactile Filter Chips
- **Shape**: Pill-shaped capsules (`BorderRadius.pill`).
- **Active State**: High contrast solid pill with crisp text.
- **Inactive State**: Subtle dark fill (`#1E222D`) with muted text (`#A0A7B5`).

---

## 11. Flutter Code Implementation Bridge

The tokens above are implemented in code as **theme palettes**, not a static
tokens class. The single source of truth at runtime is
`apps/flutter/lib/core/theme/theme_controller.dart`:

- `AppThemePalette` holds the palette fields (`bgBase`, `bgSurface`, `bgCard`,
  `bgElevated`, `bgGlass`, `accentPrimary`, `accentHero`, `textPrimary`,
  `textSecondary`, `textMuted`, ...) and ships with presets: `obsidian`,
  `midnightCyber`, `nordicSlate`, `sunsetEmber`, `oledBlack`.
- `ThemeController` is a global singleton that exposes the active palette,
  switches presets, applies a custom hero accent, and builds the Material
  `ThemeData`/`ColorScheme` from the palette.
- All widgets read colors through `ThemeController.instance.palette`; no raw
  hex codes are inlined in widgets.

The older `app_tokens.dart`/`app_theme.dart` static token classes were deleted
(2026-08-02) in favor of this palette system. The token tables in this
document remain the design source of truth — the palettes map onto them
(accent values vary per preset, e.g. `accentHero` is `#FF6F59` coral in the
default `obsidian` palette).
