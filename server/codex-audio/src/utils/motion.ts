import type { Transition } from 'motion/react';

/**
 * LibexDB Motion System
 *
 * Perspective weighting:
 * - Primary (Jakub Krehel): Shipped consumer media polish — duration-based zero-bounce springs,
 *   enter with opacity + small translate + subtle blur(3-4px), subtler exit than enter,
 *   contextual icon swaps, and shared layoutId indicators (kept outside AnimatePresence).
 * - Secondary (Emil Kowalski): Restraint & frequency gate — keyboard-driven actions stay
 *   near-instant (< 140ms) with zero bounce, origin-aware popovers, never scale from 0,
 *   tactile press at scale(0.97), GPU-only animated properties (transform, opacity, filter).
 * - Selective (Jhey Tompkins): Editorial hero spotlight crossfade polish.
 */

export const EASE_OUT_EXPO: [number, number, number, number] = [0.16, 1, 0.3, 1];
export const EASE_OUT_QUART: [number, number, number, number] = [0.25, 1, 0.5, 1];

/** Crisp zero-bounce spring for tabs, indicators, and card hover/press */
export const SPRING_SNAPPY: Transition = {
  type: 'spring',
  duration: 0.32,
  bounce: 0,
};

/** Smooth zero-bounce spring for consumer overlays, preview modals, and slide-overs */
export const SPRING_POLISH: Transition = {
  type: 'spring',
  duration: 0.4,
  bounce: 0,
};

/** Calibrated zero-bounce sheet spring for mobile bottom drawers */
export const SPRING_GENTLE: Transition = {
  type: 'spring',
  duration: 0.38,
  bounce: 0,
};

/** Ultra-fast exit curve so dismissals feel lighter and subtler than entrances */
export const SUBTLE_EXIT: Transition = {
  duration: 0.15,
  ease: EASE_OUT_QUART,
};

/** Backdrop fade transition */
export const BACKDROP_ENTER: Transition = {
  duration: 0.2,
  ease: EASE_OUT_QUART,
};

export const BACKDROP_EXIT: Transition = {
  duration: 0.14,
  ease: EASE_OUT_QUART,
};

/** Keyboard-triggered command palette — Emil's frequency gate: fast, zero bounce */
export const COMMAND_ENTER: Transition = {
  duration: 0.13,
  ease: EASE_OUT_EXPO,
};

export const COMMAND_EXIT: Transition = {
  duration: 0.09,
  ease: EASE_OUT_QUART,
};

/** Origin-aware dropdown / popover transitions */
export const POPOVER_ENTER: Transition = {
  duration: 0.16,
  ease: EASE_OUT_EXPO,
};

export const POPOVER_EXIT: Transition = {
  duration: 0.11,
  ease: EASE_OUT_QUART,
};

/** Contextual icon swap (Bookmark <-> BookmarkCheck) */
export const ICON_SWAP_TRANSITION: Transition = {
  duration: 0.16,
  ease: EASE_OUT_EXPO,
};

/** Subtle hero backdrop crossfade */
export const HERO_IMAGE_TRANSITION: Transition = {
  duration: 0.45,
  ease: EASE_OUT_EXPO,
};

export const HERO_COPY_ENTER: Transition = {
  duration: 0.28,
  ease: EASE_OUT_EXPO,
};

export const HERO_COPY_EXIT: Transition = {
  duration: 0.14,
  ease: EASE_OUT_QUART,
};
