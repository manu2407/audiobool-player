# Design References

Drop your design references here — I (the coding agent) read them and translate
the style into the app (Kotlin/Compose + Flutter).

## What to drop in (any mix is fine)

| Format | What it is | Notes |
| :--- | :--- | :--- |
| **Screenshots (PNG/JPG)** | Phone screenshots of apps you like (Smart Audiobook Player, Spotify, Apple Books, etc.) | Portrait, full-screen, crisp. Dark theme preferred. The single most useful format. |
| **HTML mockups** | One HTML file per screen, hand-written or AI-generated (Claude/ChatGPT artifacts, v0.dev, Penpot export) | Dark style, phone-sized (e.g. 390x844). I parse the HTML/CSS directly. |
| **Design tokens JSON** | Colors / spacing / radii / typography as JSON or CSS variables | Optional but fastest for color changes. |
| **SVG exports** | Icon sets, logos, artwork mockups | Works if exported from Figma/Sketch/XD. |

> Do NOT send raw `.fig` / `.sketch` / `.xd` files — I can't open them.

## The 5 screens the app needs

| # | Screen | File name suggestion | What I need to see |
| :--- | :--- | :--- | :--- |
| 1 | Library | `library.(png|html)` | Search bar, category chips, book grid/list cards, floating dock |
| 2 | Player | `player.(png|html)` | Artwork, progress/waveform, transport controls, chapter card, stats |
| 3 | History | `history.(png|html)` | Stats row, recently-played list |
| 4 | Settings | `settings.(png|html)` | Theme picker, grouped setting rows |
| 5 | Mini player + dock | `nowplaying-bar.(png|html)` | Floating glass bar above the bottom nav dock |

## What I extract from each reference

- **Colors** — mapped onto the app's palette system (`BookPlayerColors` / `AppThemePalette`)
- **Layout** — section order, grouping, spacing rhythm
- **Radii & shadows** — card/pill/dialog corner sizes, elevation feel
- **Typography** — sizes, weights, letter spacing for each text role
- **Component patterns** — how chips, buttons, sheets, and the dock look

## Workflow

1. You drop files here (any name is fine, keep the extension)
2. I read them, extract the design language, and rebuild the matching screen
3. I install the app on your phone so you can check
4. You tell me what's off → iterate

Sample HTML mockup included in this folder: `player-sample.html` (example format).