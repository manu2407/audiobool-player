#!/usr/bin/env python3
"""
Shrovia Old Data -> v0.5.0 Converter.

Converts legacy BookPlayer / Audiobool / Shrovia v0.1 data into Shrovia v0.5.0 format:
  - Legacy SQLite DB (bookplayer.sqlite / *.sqlite / *.db, including -wal/-shm sidecars)
      -> upgraded schema v12 `shrovia.sqlite` + `shrovia_v0.5_backup.json`
  - Legacy Backup JSON (`LibraryBackup` exported from v0.1 / BookPlayer / Audiobool)
      -> cleaned `shrovia_v0.5_backup.json` (strips removed discovery/bridge keys,
         dedupes bookmarks, validates ThemePreset & numeric fields)
  - `BookPlayer/DataStatics/archive.jsonl`
      -> marks archived finished books (`position_ms = duration_ms`) in `shrovia_v0.5_backup.json`

Usage:
  python3 scripts/convert_old_data.py <input_path...> [-o OUTPUT_DIR]

Then import `shrovia_v0.5_backup.json` inside Shrovia v0.5:
  Settings -> Library & Storage -> Restore Backup
"""

from __future__ import annotations

import argparse
import json
import os
import shutil
import sqlite3
import sys
import tempfile
import time
from pathlib import Path
from typing import Any

TARGET_SCHEMA_VERSION = 12
TARGET_APP_ID = "com.SHROVIA.player"
LEGACY_APP_IDS = (
    "com.book.player",
    "com.audiobool.player",
    "com.audiobool.app",
)

# Exact allowlist from apps/android/app/src/main/kotlin/com/shrovia/player/ui/settings/BackupRestore.kt
BACKED_UP_SETTING_KEYS = {
    "playback_speed",
    "skip_silence",
    "rewind_ms",
    "show_chapter_marks",
    "audio_eq_preset",
    "audio_eq_bands",
    "audio_loudness_enabled",
    "audio_loudness_gain",
    "audio_bass_boost_enabled",
    "audio_bass_boost_strength",
    "theme_preset",
    "library_view_mode",
    "media_button_action_single",
    "media_button_action_double",
    "media_button_action_triple",
    "plugin_enabled_kestrel",
}

PER_BOOK_SETTING_PREFIXES = (
    "eq_preset_",
    "eq_bands_",
    "skip_silence_",
    "book_speed_",
)

REMOVED_LEGACY_SETTING_KEYS = {
    "discovery_enabled_master",
    "plugin_enabled_librivox",
    "plugin_enabled_gutendex",
    "plugin_enabled_open_library",
    "plugin_enabled_archive_org",
    "plugin_enabled_bridge",
    "bridge_endpoint",
}

VALID_THEME_PRESETS = {
    "MoonlitKingdom",
    "ParchmentSaga",
    "BotanicalSage",
    "Obsidian",
    "OxfordLeather",
    "NordicSlate",
    "SunsetEmber",
    "TokyoCassette",
    "OledBlack",
}

# Migrations matching crates/db/src/schema.rs (v1..v12)
SQLITE_MIGRATIONS: list[tuple[int, str]] = [
    (
        1,
        """
        CREATE TABLE IF NOT EXISTS books (
            book_id TEXT PRIMARY KEY NOT NULL,
            title TEXT NOT NULL,
            author TEXT,
            narrator TEXT,
            series TEXT,
            duration_ms INTEGER NOT NULL DEFAULT 0,
            cover_art_path TEXT,
            added_at INTEGER NOT NULL,
            last_played_at INTEGER
        );
        CREATE TABLE IF NOT EXISTS book_files (
            file_path TEXT PRIMARY KEY NOT NULL,
            book_id TEXT NOT NULL REFERENCES books(book_id) ON DELETE CASCADE,
            fingerprint TEXT NOT NULL,
            format TEXT NOT NULL,
            file_size INTEGER NOT NULL DEFAULT 0,
            modified_at INTEGER NOT NULL DEFAULT 0
        );
        CREATE INDEX IF NOT EXISTS book_files_book_id_idx ON book_files(book_id);
        CREATE INDEX IF NOT EXISTS books_title_idx ON books(title COLLATE NOCASE);
        CREATE TABLE IF NOT EXISTS library_scan_state (
            id INTEGER PRIMARY KEY CHECK (id = 1),
            root_path TEXT NOT NULL,
            last_scan_at INTEGER NOT NULL
        );
        """,
    ),
    (
        2,
        """
        CREATE TABLE IF NOT EXISTS chapters (
            chapter_id TEXT PRIMARY KEY NOT NULL,
            book_id TEXT NOT NULL REFERENCES books(book_id) ON DELETE CASCADE,
            title TEXT NOT NULL,
            start_ms INTEGER NOT NULL,
            end_ms INTEGER NOT NULL,
            chapter_index INTEGER NOT NULL
        );
        CREATE INDEX IF NOT EXISTS chapters_book_id_idx ON chapters(book_id, chapter_index);
        """,
    ),
    (
        3,
        """
        CREATE TABLE IF NOT EXISTS playback_state (
            book_id TEXT PRIMARY KEY NOT NULL REFERENCES books(book_id) ON DELETE CASCADE,
            position_ms INTEGER NOT NULL DEFAULT 0 CHECK (position_ms >= 0),
            duration_ms INTEGER NOT NULL DEFAULT 0 CHECK (duration_ms >= 0),
            updated_at INTEGER NOT NULL
        );
        """,
    ),
    (
        4,
        """
        ALTER TABLE playback_state ADD COLUMN playback_speed REAL NOT NULL DEFAULT 1.0;
        CREATE TABLE IF NOT EXISTS bookmarks (
            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            book_id TEXT NOT NULL REFERENCES books(book_id) ON DELETE CASCADE,
            position_ms INTEGER NOT NULL,
            note TEXT,
            created_at INTEGER NOT NULL,
            updated_at INTEGER NOT NULL
        );
        CREATE INDEX IF NOT EXISTS bookmarks_book_id_idx ON bookmarks(book_id, position_ms);
        CREATE TABLE IF NOT EXISTS settings (
            key TEXT PRIMARY KEY NOT NULL,
            value TEXT NOT NULL,
            updated_at INTEGER NOT NULL
        );
        """,
    ),
    (
        5,
        """
        CREATE TABLE IF NOT EXISTS waveforms (
            book_id TEXT PRIMARY KEY NOT NULL REFERENCES books(book_id) ON DELETE CASCADE,
            bar_count INTEGER NOT NULL,
            peaks BLOB NOT NULL,
            generated_at INTEGER NOT NULL
        );
        """,
    ),
    (
        6,
        """
        ALTER TABLE books ADD COLUMN album TEXT;
        ALTER TABLE books ADD COLUMN publisher TEXT;
        ALTER TABLE books ADD COLUMN genre TEXT;
        ALTER TABLE books ADD COLUMN year TEXT;
        ALTER TABLE books ADD COLUMN description TEXT;
        ALTER TABLE book_files ADD COLUMN bitrate INTEGER;
        ALTER TABLE book_files ADD COLUMN sample_rate INTEGER;
        """,
    ),
    (
        7,
        "ALTER TABLE books ADD COLUMN is_favorite INTEGER NOT NULL DEFAULT 0;",
    ),
    (
        8,
        """
        CREATE TABLE IF NOT EXISTS discovery_saved_books (
            remote_id TEXT PRIMARY KEY NOT NULL,
            title TEXT NOT NULL,
            author TEXT NOT NULL,
            cover_url TEXT,
            format TEXT,
            saved_at INTEGER NOT NULL
        );
        CREATE TABLE IF NOT EXISTS discovery_feed_state (
            id INTEGER PRIMARY KEY CHECK (id = 1),
            feed_json TEXT NOT NULL,
            updated_at INTEGER NOT NULL
        );
        """,
    ),
    (
        9,
        """
        CREATE TABLE IF NOT EXISTS discovery_cache (
            category_key TEXT PRIMARY KEY NOT NULL,
            json_data TEXT NOT NULL,
            updated_at INTEGER NOT NULL
        );
        CREATE INDEX IF NOT EXISTS discovery_cache_updated_at_idx ON discovery_cache(updated_at);
        """,
    ),
    (
        10,
        "ALTER TABLE books ADD COLUMN series_position REAL;",
    ),
    (
        11,
        """
        CREATE TABLE IF NOT EXISTS book_downloads (
            book_id TEXT PRIMARY KEY NOT NULL REFERENCES books(book_id) ON DELETE CASCADE,
            local_dir TEXT NOT NULL,
            tracks_json TEXT NOT NULL,
            total_bytes INTEGER NOT NULL,
            downloaded_at INTEGER NOT NULL
        );
        """,
    ),
    (
        12,
        """
        CREATE INDEX IF NOT EXISTS book_files_book_id_path_idx ON book_files(book_id, file_path);
        CREATE INDEX IF NOT EXISTS books_added_at_idx ON books(added_at DESC, title COLLATE NOCASE ASC);
        """,
    ),
]


def is_restorable_setting_key(key: str) -> bool:
    return key in BACKED_UP_SETTING_KEYS or key.startswith(PER_BOOK_SETTING_PREFIXES)


def rewrite_legacy_paths(value: str | None) -> tuple[str | None, bool]:
    if not value:
        return value, False
    updated = value
    changed = False
    for legacy in LEGACY_APP_IDS:
        if legacy in updated:
            updated = updated.replace(legacy, TARGET_APP_ID)
            changed = True
    if "bookplayer.sqlite" in updated:
        updated = updated.replace("bookplayer.sqlite", "shrovia.sqlite")
        changed = True
    return updated, changed


def table_columns(conn: sqlite3.Connection, table: str) -> set[str]:
    rows = conn.execute(f"PRAGMA table_info({table})").fetchall()
    return {row[1] for row in rows}


def safe_apply_migration(conn: sqlite3.Connection, version: int, sql: str) -> None:
    """Apply migration SQL defensively, skipping duplicate ALTER TABLE columns if present."""
    for raw_stmt in sql.split(";"):
        stmt = raw_stmt.strip()
        if not stmt:
            continue
        if stmt.upper().startswith("ALTER TABLE"):
            # Extract `ALTER TABLE <tbl> ADD COLUMN <col> ...`
            tokens = stmt.split()
            if len(tokens) >= 6 and tokens[3].upper() == "ADD" and tokens[4].upper() == "COLUMN":
                tbl = tokens[2]
                col = tokens[5]
                if col in table_columns(conn, tbl):
                    continue
        conn.execute(stmt)
    conn.execute(
        "INSERT OR REPLACE INTO schema_migrations (version, applied_at) VALUES (?, strftime('%s', 'now'))",
        (version,),
    )


def convert_sqlite_file(db_path: Path, out_sqlite_path: Path, stats: dict[str, Any]) -> dict[str, Any]:
    """Copy old SQLite (+ WAL/SHM if any), migrate to v12, rewrite package paths, and extract backup data."""
    with tempfile.TemporaryDirectory() as tmpdir:
        staged = Path(tmpdir) / db_path.name
        shutil.copy2(db_path, staged)
        for suffix in ("-wal", "-shm"):
            sidecar = Path(str(db_path) + suffix)
            if sidecar.exists():
                shutil.copy2(sidecar, Path(str(staged) + suffix))

        conn = sqlite3.connect(str(staged))
        conn.row_factory = sqlite3.Row
        try:
            conn.execute(
                "CREATE TABLE IF NOT EXISTS schema_migrations ("
                "version INTEGER PRIMARY KEY NOT NULL, applied_at INTEGER NOT NULL)"
            )
            row = conn.execute("SELECT COALESCE(MAX(version), 0) AS v FROM schema_migrations").fetchone()
            orig_version = int(row["v"]) if row else 0
            if orig_version > TARGET_SCHEMA_VERSION:
                raise ValueError(
                    f"Database {db_path} has schema v{orig_version}, newer than supported v{TARGET_SCHEMA_VERSION}"
                )
            stats["sqlite_original_version"] = orig_version

            # Check WAL in & upgrade schema v -> 12
            conn.execute("PRAGMA wal_checkpoint(TRUNCATE)")
            for version, sql in SQLITE_MIGRATIONS:
                if version > orig_version:
                    with conn:
                        safe_apply_migration(conn, version, sql)

            # Rewrite legacy Android package paths in books.cover_art_path and book_downloads.local_dir
            rewritten_paths = 0
            if "cover_art_path" in table_columns(conn, "books"):
                for b in conn.execute("SELECT book_id, cover_art_path FROM books WHERE cover_art_path IS NOT NULL"):
                    new_path, changed = rewrite_legacy_paths(b["cover_art_path"])
                    if changed:
                        conn.execute("UPDATE books SET cover_art_path = ? WHERE book_id = ?", (new_path, b["book_id"]))
                        rewritten_paths += 1

            if "book_downloads" in {
                r[0] for r in conn.execute("SELECT name FROM sqlite_master WHERE type='table'")
            }:
                for d in conn.execute("SELECT book_id, local_dir, tracks_json FROM book_downloads"):
                    new_dir, ch1 = rewrite_legacy_paths(d["local_dir"])
                    new_tracks, ch2 = rewrite_legacy_paths(d["tracks_json"])
                    if ch1 or ch2:
                        conn.execute(
                            "UPDATE book_downloads SET local_dir = ?, tracks_json = ? WHERE book_id = ?",
                            (new_dir, new_tracks, d["book_id"]),
                        )
                        rewritten_paths += 1
            stats["sqlite_paths_rewritten"] += rewritten_paths

            # Strip removed legacy discovery/bridge settings keys from SQLite settings table
            placeholders = ",".join("?" for _ in REMOVED_LEGACY_SETTING_KEYS)
            cur = conn.execute(
                f"DELETE FROM settings WHERE key IN ({placeholders})",
                tuple(sorted(REMOVED_LEGACY_SETTING_KEYS)),
            )
            stats["settings_stripped"] += cur.rowcount

            # Scrub stale discovery cache blobs (tables kept empty for schema compatibility)
            for tbl in ("discovery_feed_state", "discovery_cache"):
                if tbl in {r[0] for r in conn.execute("SELECT name FROM sqlite_master WHERE type='table'")}:
                    conn.execute(f"DELETE FROM {tbl}")
            conn.commit()

            # Extract positions, bookmarks, and settings for JSON backup output
            positions: list[dict[str, Any]] = []
            for p in conn.execute(
                """
                SELECT ps.book_id, ps.position_ms, ps.duration_ms, ps.playback_speed, b.duration_ms AS book_dur
                FROM playback_state ps
                LEFT JOIN books b ON b.book_id = ps.book_id
                """
            ):
                pos = int(p["position_ms"] or 0)
                dur = max(int(p["duration_ms"] or 0), int(p["book_dur"] or 0), 0)
                if pos > 0:
                    positions.append({"book_id": p["book_id"], "position_ms": pos, "duration_ms": dur})

            bookmarks: list[dict[str, Any]] = []
            for bm in conn.execute(
                "SELECT id, book_id, position_ms, note, created_at, updated_at FROM bookmarks ORDER BY created_at"
            ):
                if int(bm["position_ms"] or 0) >= 0:
                    bookmarks.append(
                        {
                            "id": int(bm["id"]),
                            "book_id": bm["book_id"],
                            "position_ms": int(bm["position_ms"]),
                            "note": bm["note"],
                            "created_at": int(bm["created_at"] or 0),
                            "updated_at": int(bm["updated_at"] or 0),
                        }
                    )

            settings: dict[str, str] = {}
            for s in conn.execute("SELECT key, value FROM settings"):
                k, v = s["key"], s["value"]
                if is_restorable_setting_key(k):
                    settings[k] = v

            # Export non-default per-book playback speeds using BACKUP's `book_speed_<id>` key convention
            for p in conn.execute("SELECT book_id, playback_speed FROM playback_state"):
                spd = float(p["playback_speed"] or 1.0)
                if spd > 0.0 and (spd < 0.999 or spd > 1.001):
                    settings[f"book_speed_{p['book_id']}"] = str(spd)

            # Switch out of WAL before copying single clean sqlite file
            conn.execute("PRAGMA wal_checkpoint(TRUNCATE)")
            conn.execute("PRAGMA journal_mode=DELETE")
            conn.commit()
        finally:
            conn.close()

        out_sqlite_path.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(staged, out_sqlite_path)
        stats["sqlite_final_version"] = TARGET_SCHEMA_VERSION
        return {"positions": positions, "bookmarks": bookmarks, "settings": settings}


def parse_legacy_json_backup(path: Path, stats: dict[str, Any]) -> dict[str, Any]:
    raw = json.loads(path.read_text(encoding="utf-8"))
    if not isinstance(raw, dict):
        raise ValueError(f"Expected JSON object in {path}")
    ver = int(raw.get("version", 1))
    if ver > 1:
        raise ValueError(f"Unsupported backup version {ver} in {path}")

    positions = []
    for entry in raw.get("positions", []):
        if not isinstance(entry, dict):
            continue
        bid = str(entry.get("book_id") or "").strip()
        pos = int(entry.get("position_ms") or 0)
        dur = max(0, int(entry.get("duration_ms") or 0))
        if bid and pos > 0:
            positions.append({"book_id": bid, "position_ms": pos, "duration_ms": dur})

    bookmarks = []
    for bm in raw.get("bookmarks", []):
        if not isinstance(bm, dict):
            continue
        bid = str(bm.get("book_id") or "").strip()
        pos = int(bm.get("position_ms") or 0)
        if bid and pos >= 0:
            bookmarks.append(
                {
                    "id": int(bm.get("id") or 0),
                    "book_id": bid,
                    "position_ms": pos,
                    "note": bm.get("note"),
                    "created_at": int(bm.get("created_at") or 0),
                    "updated_at": int(bm.get("updated_at") or 0),
                }
            )

    settings: dict[str, str] = {}
    for k, v in (raw.get("settings") or {}).items():
        ks = str(k)
        vs = str(v)
        if ks in REMOVED_LEGACY_SETTING_KEYS or not is_restorable_setting_key(ks):
            stats["settings_stripped"] += 1
            continue
        if ks == "theme_preset" and vs not in VALID_THEME_PRESETS:
            vs = "MoonlitKingdom"
            stats["theme_fallbacks"] += 1
        settings[ks] = vs

    return {"positions": positions, "bookmarks": bookmarks, "settings": settings}


def parse_archive_jsonl(path: Path) -> list[dict[str, Any]]:
    entries: list[dict[str, Any]] = []
    for line in path.read_text(encoding="utf-8").splitlines():
        line = line.strip()
        if not line:
            continue
        obj = json.loads(line)
        bid = str(obj.get("book_id") or "").strip()
        dur = max(0, int(obj.get("duration_ms") or 0))
        if bid and dur > 0:
            entries.append({"book_id": bid, "position_ms": dur, "duration_ms": dur})
    return entries


def expand_inputs(raw_inputs: list[Path]) -> list[Path]:
    files: list[Path] = []
    for p in raw_inputs:
        if not p.exists():
            raise FileNotFoundError(f"Input path does not exist: {p}")
        if p.is_file():
            files.append(p)
        elif p.is_dir():
            for child in sorted(p.rglob("*")):
                if not child.is_file():
                    continue
                if child.name.endswith(("-wal", "-shm")):
                    continue
                if child.suffix.lower() in (".sqlite", ".db", ".json", ".jsonl"):
                    files.append(child)
    return files


def convert(inputs: list[Path], out_dir: Path) -> dict[str, Any]:
    out_dir.mkdir(parents=True, exist_ok=True)
    files = expand_inputs(inputs)
    if not files:
        raise ValueError("No convertible .sqlite, .db, .json, or .jsonl files found in inputs.")

    stats: dict[str, Any] = {
        "inputs_processed": [],
        "sqlite_original_version": None,
        "sqlite_final_version": None,
        "sqlite_paths_rewritten": 0,
        "settings_stripped": 0,
        "theme_fallbacks": 0,
        "positions_out": 0,
        "bookmarks_out": 0,
        "settings_out": 0,
    }

    merged_positions: dict[str, dict[str, Any]] = {}
    merged_bookmarks: list[dict[str, Any]] = []
    seen_bookmarks: set[tuple[str, int]] = set()
    merged_settings: dict[str, str] = {}

    def merge_payload(payload: dict[str, Any]) -> None:
        for p in payload.get("positions", []):
            bid = p["book_id"]
            prev = merged_positions.get(bid)
            if prev is None or p["position_ms"] >= prev["position_ms"]:
                merged_positions[bid] = p
        for bm in payload.get("bookmarks", []):
            key = (bm["book_id"], int(bm["position_ms"]))
            if key not in seen_bookmarks:
                seen_bookmarks.add(key)
                merged_bookmarks.append(bm)
        for k, v in payload.get("settings", {}).items():
            merged_settings[k] = v

    # Order deterministic: SQLite first, then JSON backups, then archive.jsonl completion fallback
    sqlite_files = [f for f in files if f.suffix.lower() in (".sqlite", ".db")]
    json_files = [f for f in files if f.suffix.lower() == ".json"]
    jsonl_files = [f for f in files if f.suffix.lower() == ".jsonl"]

    for db_file in sqlite_files:
        payload = convert_sqlite_file(db_file, out_dir / "shrovia.sqlite", stats)
        merge_payload(payload)
        stats["inputs_processed"].append(str(db_file))

    for jf in json_files:
        payload = parse_legacy_json_backup(jf, stats)
        merge_payload(payload)
        stats["inputs_processed"].append(str(jf))

    for af in jsonl_files:
        for p in parse_archive_jsonl(af):
            merged_positions.setdefault(p["book_id"], p)
        stats["inputs_processed"].append(str(af))

    backup_obj = {
        "version": 1,
        "exported_at": int(time.time() * 1000),
        "positions": sorted(merged_positions.values(), key=lambda x: x["book_id"]),
        "bookmarks": merged_bookmarks,
        "settings": dict(sorted(merged_settings.items())),
    }

    backup_out = out_dir / "shrovia_v0.5_backup.json"
    backup_out.write_text(json.dumps(backup_obj, indent=2) + "\n", encoding="utf-8")

    stats["positions_out"] = len(backup_obj["positions"])
    stats["bookmarks_out"] = len(backup_obj["bookmarks"])
    stats["settings_out"] = len(backup_obj["settings"])
    stats["backup_json_path"] = str(backup_out)
    if (out_dir / "shrovia.sqlite").exists():
        stats["sqlite_path"] = str(out_dir / "shrovia.sqlite")
    return stats


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(
        description="Convert old BookPlayer / Audiobool / Shrovia v0.1 data to Shrovia v0.5.0 format."
    )
    parser.add_argument(
        "inputs",
        nargs="+",
        type=Path,
        help="Input file(s) or directory (bookplayer.sqlite, backup .json, archive.jsonl)",
    )
    parser.add_argument(
        "-o",
        "--out",
        type=Path,
        default=Path("converted_v0.5"),
        help="Output directory (default: ./converted_v0.5)",
    )
    args = parser.parse_args(argv)

    summary = convert(args.inputs, args.out)
    print(json.dumps(summary, indent=2))
    print(
        f"\nReady for Shrovia v0.5.0! Open Settings -> Library & Storage -> Restore Backup and select:\n"
        f"  {summary['backup_json_path']}",
        file=sys.stderr,
    )
    if "sqlite_path" in summary:
        print(
            f"Upgraded SQLite (schema v{summary['sqlite_final_version']}): {summary['sqlite_path']}",
            file=sys.stderr,
        )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
