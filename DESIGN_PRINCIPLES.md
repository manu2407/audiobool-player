# Audiobool Design Principles

This document defines how Audiobool thinks, behaves, and presents itself. It is the immutable foundation for all product, architectural, and visual decisions. Every feature, component, and interaction must align with these ten principles.

---

### 1. The Audiobook is Always the Hero
The content—the author, narrator, story, and listener's place within it—takes precedence over player controls, visual decorations, or chrome.

### 2. Reading is a Calm Activity
Audiobook listening is an immersive, focused experience. Every screen, surface, transition, and color palette must reduce stress and minimize cognitive clutter.

### 3. Information Hierarchy Beats Decoration
Visual elements exist to communicate structure and status immediately. Decorative elements that do not aid comprehension or calm are removed.

### 4. Performance is Part of Design
Speed is a primary design attribute. UI response must feel instantaneous (<150ms player open, <50ms play/pause trigger, <120ms drawer slide). Latency breaks immersion.

### 5. Large Libraries Must Feel Effortless
Whether a user has 5 audiobooks or 5,000, browsing, filtering, searching, and sorting must remain instant, fluid, and structured.

### 6. One-Handed Use is Mandatory
Primary actions (Play/Pause, Skip, Scrubber, Drawer triggers) must be comfortably reachable with one thumb on mobile and bound to clean keyboard shortcuts on desktop.

### 7. Every Interaction Should Save Time
Metadata, narrator info, time remaining, and chapter stats are surfaced contextually so the listener never has to dig through nested menus.

### 8. Never Interrupt Listening
Playback, scrubbing, and chapter transitions must be smooth and unbroken. Errors fail gracefully without interrupting active audio output.

### 9. Everything Should Be Understandable in Under Three Seconds
A user looking at any screen must immediately grasp their current position, remaining time, active chapter, and available actions within three seconds.

### 10. A Premium Reading Companion—Not a Streaming Service
Audiobool is a local-first, user-owned reading companion. It contains no store, no ads, no cloud upsells, and no social feeds. It feels like a quiet, high-end physical book nook in digital form.

---

## AI & Architectural Decision Rules

Whenever evaluating a design or code modification, ask:

1. *Does this improve audiobook reading?*
2. *Does this reduce unnecessary taps or clicks?*
3. *Does this reduce cognitive load?*
4. *Does this improve accessibility and visual clarity?*
5. *Can this component be cleanly reused without duplication?*
6. *Will this still look modern and timeless in 5 years?*

> **Rule**: If the answer to any of the above questions is **NO**, do **NOT** implement.
