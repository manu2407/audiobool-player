/** Product-language formatters. Controls name their action; numbers
 *  name their unit. Tabular numerals are applied in CSS. */

export function formatTime(ms: number): string {
  const total = Math.max(0, Math.floor(ms / 1000));
  const h = Math.floor(total / 3600);
  const m = Math.floor((total % 3600) / 60);
  const s = total % 60;
  const mm = h > 0 ? String(m).padStart(2, "0") : String(m);
  return h > 0
    ? `${h}:${mm}:${String(s).padStart(2, "0")}`
    : `${mm}:${String(s).padStart(2, "0")}`;
}

export function formatSize(bytes: number): string {
  if (bytes >= 1_073_741_824) return `${(bytes / 1_073_741_824).toFixed(1)} GB`;
  if (bytes >= 1_048_576) return `${Math.round(bytes / 1_048_576)} MB`;
  return `${Math.round(bytes / 1024)} KB`;
}

/** Clock time when the book ends at current speed, e.g. "21:47". */
export function formatEta(remainingMs: number, speed: number): string {
  const wallMs = remainingMs / Math.max(0.25, speed);
  const end = new Date(Date.now() + wallMs);
  return end.toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" });
}

export function formatScanDate(epochMs: number): string {
  return new Date(epochMs).toLocaleDateString([], {
    month: "short",
    day: "numeric",
  });
}

import { convertFileSrc, isTauri } from "@tauri-apps/api/core";
import { api } from "./api";

// Cache for base64 data URLs to avoid re-invoking IPC on re-renders
const coverDataCache = new Map<string, string>();

export function resolveCoverSrc(path: string | null): string | null {
  if (!path) return null;
  if (coverDataCache.has(path)) {
    return coverDataCache.get(path)!;
  }
  // Static web assets, relative covers, data URIs, or external URLs
  if (
    path.startsWith("http://") ||
    path.startsWith("https://") ||
    path.startsWith("data:") ||
    path.startsWith("/covers/") ||
    path.startsWith("./covers/") ||
    path.startsWith("covers/")
  ) {
    return path;
  }
  // If running inside Tauri desktop app
  if (isTauri()) {
    try {
      return convertFileSrc(path);
    } catch {
      return path;
    }
  }
  // In web preview / test mode, map known paths to the static test covers
  const lower = path.toLowerCase();
  if (lower.includes("noobtown")) return "/covers/noobtown.jpg";
  if (lower.includes("shadow")) return "/covers/shadow-slave.jpg";
  if (lower.includes("mysteries")) return "/covers/lord-of-mysteries.jpg";
  if (lower.includes("insanity")) return "/covers/reverend-insanity.jpg";
  if (lower.includes("wandering") || lower.includes("inn")) return "/covers/wandering-inn.jpg";
  if (lower.includes("learning")) return "/covers/mother-of-learning.jpg";
  if (lower.includes("dungeon") || lower.includes("carl") || lower.includes("dcc")) return "/covers/dungeon-crawler-carl.jpg";
  if (lower.includes("evil") || lower.includes("practical")) return "/covers/practical-guide-evil.jpg";
  if (lower.includes("bastion")) return "/covers/bastion.jpg";
  if (lower.includes("stormlight")) return "/covers/stormlight.jpg";
  if (lower.includes("hail") || lower.includes("mary") || lower.includes("hailmary")) return "/covers/project-hail-mary.jpg";
  if (lower.includes("fantasy")) return "/covers/fantasy.jpg";
  if (lower.includes("favorite")) return "/covers/favorites.jpg";
  if (lower.includes("completed")) return "/covers/completed.jpg";
  if (lower.includes("children") || lower.includes("time")) return "/covers/children-of-time.jpg";
  if (lower.includes("first law") || lower.includes("abercrombie")) return "/covers/first-law.jpg";
  if (lower.includes("foundation") || lower.includes("asimov")) return "/covers/foundation.jpg";
  if (lower.includes("mistborn")) return "/covers/mistborn.jpg";
  if (lower.includes("expanse")) return "/covers/the-expanse.jpg";
  if (lower.includes("dune") || lower.includes("herbert")) return "/covers/dune.png";
  if (lower.includes("habits") || lower.includes("atomic")) return "/covers/atomic-habits.png";
  if (lower.includes("library-bg")) return "/covers/library-bg.jpg";
  return path;
}

/**
 * Robust error fallback handler for cover art img tags.
 * If convertFileSrc fails or asset protocol gets blocked in WebKitGTK, it immediately
 * invokes get_cover_data to read the image bytes and set img.src to a base64 data URI.
 */
export async function handleCoverError(event: Event, path: string | null) {
  const el = event.currentTarget as HTMLImageElement;
  if (path && isTauri() && !el.dataset.fallbackAttempted) {
    el.dataset.fallbackAttempted = "true";
    try {
      const data = await api.getCoverData(path);
      if (data) {
        coverDataCache.set(path, data);
        el.src = data;
        el.style.display = "";
        if (el.nextElementSibling) {
          (el.nextElementSibling as HTMLElement).style.display = "none";
        }
        return;
      }
    } catch {
      // ignore
    }
  }
  el.style.display = "none";
  if (el.nextElementSibling) {
    (el.nextElementSibling as HTMLElement).style.display = "flex";
  }
}

/**
 * Proactively fetches cover art via direct IPC if in Tauri and caches the data URI.
 * This guarantees instantaneous rendering without depending on the asset protocol.
 */
export async function preloadCover(path: string | null): Promise<string | null> {
  if (!path) return null;
  if (coverDataCache.has(path)) return coverDataCache.get(path)!;
  if (
    isTauri() &&
    !path.startsWith("data:") &&
    !path.startsWith("http://") &&
    !path.startsWith("https://")
  ) {
    try {
      const data = await api.getCoverData(path);
      if (data) {
        coverDataCache.set(path, data);
        return data;
      }
    } catch {
      // ignore
    }
  }
  return resolveCoverSrc(path);
}
