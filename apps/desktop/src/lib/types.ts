/** DTO mirrors of the Rust core models (crates/core/src/models.rs)
 *  and the Tauri command shapes in src-tauri/src/library.rs + mpv.rs.
 *  Field names match the Rust structs exactly (snake_case). */

export interface BookSummary {
  book_id: string;
  file_path: string;
  fingerprint: string;
  title: string;
  author: string | null;
  album: string | null;
  narrator: string | null;
  series: string | null;
  publisher: string | null;
  genre: string | null;
  year: string | null;
  description: string | null;
  duration_ms: number;
  format: string;
  bitrate_kbps: number | null;
  sample_rate_hz: number | null;
  cover_art_path: string | null;
  file_size: number;
  modified_at: number;
  added_at: number;
  last_played_at: number | null;
  resume_position_ms: number | null;
  is_favorite: boolean;
}

export interface Chapter {
  chapter_id: string;
  book_id: string;
  title: string;
  start_ms: number;
  end_ms: number;
  chapter_index: number;
}

export interface PrepareResume {
  resume_position_ms: number | null;
  saved_position_ms: number | null;
  playback_speed: number | null;
}

export interface BookDetail {
  book: BookSummary;
  chapters: Chapter[];
  resume: PrepareResume;
}

export interface ScanSummary {
  added_count: number;
  removed_count: number;
  duplicate_count: number;
  failure_count: number;
}

export interface LibraryFolder {
  path: string;
  last_scan_at: number;
}

export interface Bookmark {
  id: number;
  book_id: string;
  position_ms: number;
  note: string | null;
  created_at: number;
  updated_at: number;
}

export interface MpvStatus {
  alive: boolean;
  playing: boolean;
  position_ms: number;
  duration_ms: number;
  speed: number;
  path: string | null;
}

export type ThemePreset = "midnight" | "sepia" | "obsidian" | "nord" | "paper";
/** What the user picked in a theme control: a concrete preset, or "system" (resolves midnight/paper from prefers-color-scheme). */
export type ThemeSelection = ThemePreset | "system";

export type SleepMode =
  | { kind: "off" }
  | { kind: "minutes"; endsAt: number; label: string }
  | { kind: "chapter"; armedEndMs: number };

export interface DiscoveryBook {
  source_id: "librivox" | "archive_org" | "gutendex" | "open_library";
  remote_id: string;
  title: string;
  author: string;
  description: string;
  cover_url: string | null;
  detail_url: string | null;
  stream_url?: string | null;
  download_url?: string | null;
  duration_label?: string | null;
}

export interface DiscoveryPlugin {
  id: "librivox" | "archive_org" | "gutendex" | "open_library";
  name: string;
  description: string;
  enabled: boolean;
}

/** User-created collection: named grouping of book ids (persisted via settings). */
export interface CustomCollection {
  id: string;
  name: string;
  bookIds: string[];
}
