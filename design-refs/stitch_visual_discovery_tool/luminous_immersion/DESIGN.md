---
name: Luminous Immersion
colors:
  surface: '#111318'
  surface-dim: '#111318'
  surface-bright: '#37393e'
  surface-container-lowest: '#0c0e12'
  surface-container-low: '#1a1c20'
  surface-container: '#1e2024'
  surface-container-high: '#282a2e'
  surface-container-highest: '#333539'
  on-surface: '#e2e2e8'
  on-surface-variant: '#c5c5d9'
  inverse-surface: '#e2e2e8'
  inverse-on-surface: '#2f3035'
  outline: '#8f8fa2'
  outline-variant: '#454556'
  surface-tint: '#bec2ff'
  primary: '#bec2ff'
  on-primary: '#000ca5'
  primary-container: '#4d5bff'
  on-primary-container: '#f7f4ff'
  inverse-primary: '#3846ec'
  secondary: '#d6baff'
  on-secondary: '#420089'
  secondary-container: '#6207c3'
  on-secondary-container: '#caa9ff'
  tertiary: '#4cd6ff'
  on-tertiary: '#003543'
  tertiary-container: '#007b97'
  on-tertiary-container: '#ebf8ff'
  error: '#ffb4ab'
  on-error: '#690005'
  error-container: '#93000a'
  on-error-container: '#ffdad6'
  primary-fixed: '#e0e0ff'
  primary-fixed-dim: '#bec2ff'
  on-primary-fixed: '#000569'
  on-primary-fixed-variant: '#1523d6'
  secondary-fixed: '#ecdcff'
  secondary-fixed-dim: '#d6baff'
  on-secondary-fixed: '#280057'
  on-secondary-fixed-variant: '#5f00c0'
  tertiary-fixed: '#b7eaff'
  tertiary-fixed-dim: '#4cd6ff'
  on-tertiary-fixed: '#001f28'
  on-tertiary-fixed-variant: '#004e60'
  background: '#111318'
  on-background: '#e2e2e8'
  surface-variant: '#333539'
typography:
  display-lg:
    fontFamily: Plus Jakarta Sans
    fontSize: 32px
    fontWeight: '700'
    lineHeight: 40px
    letterSpacing: -0.02em
  headline-md:
    fontFamily: Plus Jakarta Sans
    fontSize: 24px
    fontWeight: '600'
    lineHeight: 32px
  title-lg:
    fontFamily: Plus Jakarta Sans
    fontSize: 20px
    fontWeight: '600'
    lineHeight: 28px
  body-lg:
    fontFamily: Plus Jakarta Sans
    fontSize: 16px
    fontWeight: '400'
    lineHeight: 24px
  body-md:
    fontFamily: Plus Jakarta Sans
    fontSize: 14px
    fontWeight: '400'
    lineHeight: 20px
  label-md:
    fontFamily: Plus Jakarta Sans
    fontSize: 12px
    fontWeight: '500'
    lineHeight: 16px
    letterSpacing: 0.05em
  display-lg-mobile:
    fontFamily: Plus Jakarta Sans
    fontSize: 28px
    fontWeight: '700'
    lineHeight: 36px
rounded:
  sm: 0.25rem
  DEFAULT: 0.5rem
  md: 0.75rem
  lg: 1rem
  xl: 1.5rem
  full: 9999px
spacing:
  base: 4px
  xs: 8px
  sm: 12px
  md: 16px
  lg: 24px
  xl: 32px
  container-margin: 20px
  gutter: 12px
---

## Brand & Style
The design system is centered on a "Luminous Immersion" narrative, designed to evoke the feeling of a late-night reading session. It targets a premium audience that values focus, high-fidelity audio, and a sophisticated aesthetic. 

The style is a hybrid of **Minimalism** and **Glassmorphism**, set against a deep, dark canvas. The UI utilizes depth to separate functional layers, using translucent "glass" panels for interactive overlays and persistent controls. Vibrant accents are used sparingly to guide the eye toward progress and action, creating a rhythmic, "fluid" experience that feels alive yet non-intrusive.

## Colors
The palette is dominated by deep, ink-like tones to ensure the book cover art remains the visual centerpiece. 

- **Primary & Secondary:** A gradient bridge between Indigo and Violet is used for primary actions and active states.
- **Accents:** Cyan is used for data-driven highlights, such as chapter completion percentages.
- **Neutrals:** The background is near-black to minimize eye strain and maximize the "glow" effect of interactive elements.
- **Interactive Glow:** Primary buttons and active progress bars should emit a subtle outer glow (0-4px blur) using the primary color at 30% opacity.

## Typography
This design system utilizes **Plus Jakarta Sans** for its modern, geometric clarity and friendly curves, which balance the dark, technical nature of the UI.

- **Contrast:** Use white (`#F8F9FA`) for headings and primary content to ensure high legibility against dark backgrounds.
- **Hierarchy:** Use font weight and color (Secondary Text) to differentiate between metadata (author names, durations) and primary titles.
- **Uppercase:** Use `label-md` with 5% letter spacing and uppercase styling for small category headers and status indicators.

## Layout & Spacing
The layout follows a **Fluid Grid** model with a 12-column structure on desktop and a 4-column structure on mobile.

- **Rhythm:** A 4px baseline shift ensures all components align vertically.
- **Margins:** Standard mobile screen margins are set to 20px to prevent content from feeling cramped against the device edges.
- **Immersion:** Utilize "Edge-to-Edge" scrolling for horizontal carousels (like "Recently Played") to emphasize the endless nature of the library.
- **Safe Areas:** Ensure the Mini-Player and Navigation Bar respect the device's bottom safe area, floating slightly above it with a backdrop blur.

## Elevation & Depth
Depth is created through transparency and blur rather than traditional shadows.

- **Layer 0 (Background):** Solid `#05070A`.
- **Layer 1 (Cards/Items):** Subtle surface container (`#0F1218`) with a 1px border of `rgba(255, 255, 255, 0.05)`.
- **Layer 2 (Overlays/Modals):** Glassmorphism surfaces with a `20px` backdrop blur and `rgba(255, 255, 255, 0.08)` top-border highlight to simulate light hitting the edge.
- **Shadows:** Avoid drop shadows on cards. Use a soft, colored "ambient glow" behind primary action buttons (e.g., the Play button) to make them appear as light sources.

## Shapes
The shape language is consistently "Soft-Rounded."

- **Cards & Containers:** Use `1rem` (16px) for book covers and main container panels.
- **Buttons & Chips:** Use `rounded-xl` or full pill shapes for interaction points to make them feel touch-friendly and organic.
- **Inputs:** Maintain a `0.75rem` (12px) radius to distinguish them from more rounded action buttons.
- **Icons:** Use thin-stroke (1.5px) icons with rounded terminal ends to match the soft UI corners.

## Components
- **Buttons:** Primary buttons use a linear gradient (Primary to Secondary). Secondary buttons are "ghost" style with a thin border and translucent background.
- **Progress Bars:** Active progress should be a vibrant gradient. The "unfilled" portion should be high-contrast dark grey (`#1E293B`) to remain visible.
- **Glass Sheets:** Bottom sheets for chapters or settings must use the `glass_surface` token with a drag handle at the top.
- **Waveforms:** The audio player uses dynamic, varying-height bars. The "played" side of the waveform should glow in the primary color.
- **Chips:** Small, rounded-pill containers for categories (e.g., "Fantasy", "4.8") use a dark translucent background to keep the UI clean.
- **Mini-Player:** A persistent floating component with a distinct glass background and a thin progress line at the very bottom edge.