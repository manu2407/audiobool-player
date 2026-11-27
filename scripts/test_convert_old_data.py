#!/usr/bin/env python3
"""Unit tests for scripts/convert_old_data.py."""

import json
import sqlite3
import tempfile
import unittest
from pathlib import Path

from convert_old_data import (
    TARGET_SCHEMA_VERSION,
    convert,
)


class ConvertOldDataTest(unittest.TestCase):
    def test_converts_legacy_backup_json_and_strips_removed_keys(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            tmp_path = Path(tmp)
            legacy_json = tmp_path / "bookplayer_backup.json"
            legacy_json.write_text(
                json.dumps(
                    {
                        "version": 1,
                        "exported_at": 1700000000000,
                        "positions": [
                            {"book_id": "b1", "position_ms": 120000, "duration_ms": 600000},
                            {"book_id": "b0", "position_ms": 0, "duration_ms": 500000},
                        ],
                        "bookmarks": [
                            {"id": 1, "book_id": "b1", "position_ms": 5000, "note": "Intro", "created_at": 10, "updated_at": 10},
                            {"id": 2, "book_id": "b1", "position_ms": 5000, "note": "Dup", "created_at": 11, "updated_at": 11},
                        ],
                        "settings": {
                            "playback_speed": "1.25",
                            "theme_preset": "UnknownOldTheme",
                            "book_speed_b1": "1.5",
                            "discovery_enabled_master": "true",
                            "plugin_enabled_librivox": "true",
                            "bridge_endpoint": "http://127.0.0.1:9000",
                            "entitlement_trial_start": "999",
                        },
                    }
                ),
                encoding="utf-8",
            )

            out_dir = tmp_path / "out"
            summary = convert([legacy_json], out_dir)
            result = json.loads((out_dir / "shrovia_v0.5_backup.json").read_text(encoding="utf-8"))

            self.assertEqual(summary["positions_out"], 1)
            self.assertEqual(summary["bookmarks_out"], 1)
            self.assertGreaterEqual(summary["settings_stripped"], 4)
            self.assertEqual(summary["theme_fallbacks"], 1)
            self.assertEqual(result["settings"]["playback_speed"], "1.25")
            self.assertEqual(result["settings"]["book_speed_b1"], "1.5")
            self.assertEqual(result["settings"]["theme_preset"], "MoonlitKingdom")
            self.assertNotIn("discovery_enabled_master", result["settings"])
            self.assertNotIn("entitlement_trial_start", result["settings"])

    def test_upgrades_v7_sqlite_and_merges_archive_jsonl(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            tmp_path = Path(tmp)
            db_path = tmp_path / "bookplayer.sqlite"
            conn = sqlite3.connect(str(db_path))
            conn.executescript(
                """
                CREATE TABLE schema_migrations (version INTEGER PRIMARY KEY NOT NULL, applied_at INTEGER NOT NULL);
                INSERT INTO schema_migrations VALUES (7, 100);
                CREATE TABLE books (
                    book_id TEXT PRIMARY KEY NOT NULL,
                    title TEXT NOT NULL,
                    author TEXT,
                    narrator TEXT,
                    series TEXT,
                    duration_ms INTEGER NOT NULL DEFAULT 0,
                    cover_art_path TEXT,
                    added_at INTEGER NOT NULL,
                    last_played_at INTEGER,
                    album TEXT,
                    publisher TEXT,
                    genre TEXT,
                    year TEXT,
                    description TEXT,
                    is_favorite INTEGER NOT NULL DEFAULT 0
                );
                CREATE TABLE book_files (
                    file_path TEXT PRIMARY KEY NOT NULL,
                    book_id TEXT NOT NULL,
                    fingerprint TEXT NOT NULL,
                    format TEXT NOT NULL,
                    file_size INTEGER NOT NULL DEFAULT 0,
                    modified_at INTEGER NOT NULL DEFAULT 0,
                    bitrate INTEGER,
                    sample_rate INTEGER
                );
                CREATE TABLE chapters (
                    chapter_id TEXT PRIMARY KEY NOT NULL,
                    book_id TEXT NOT NULL,
                    title TEXT NOT NULL,
                    start_ms INTEGER NOT NULL,
                    end_ms INTEGER NOT NULL,
                    chapter_index INTEGER NOT NULL
                );
                CREATE TABLE playback_state (
                    book_id TEXT PRIMARY KEY NOT NULL,
                    position_ms INTEGER NOT NULL DEFAULT 0,
                    duration_ms INTEGER NOT NULL DEFAULT 0,
                    updated_at INTEGER NOT NULL,
                    playback_speed REAL NOT NULL DEFAULT 1.0
                );
                CREATE TABLE bookmarks (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    book_id TEXT NOT NULL,
                    position_ms INTEGER NOT NULL,
                    note TEXT,
                    created_at INTEGER NOT NULL,
                    updated_at INTEGER NOT NULL
                );
                CREATE TABLE settings (
                    key TEXT PRIMARY KEY NOT NULL,
                    value TEXT NOT NULL,
                    updated_at INTEGER NOT NULL
                );
                INSERT INTO books (book_id, title, duration_ms, cover_art_path, added_at)
                    VALUES ('book-1', 'Book One', 900000, '/data/user/0/com.book.player/files/covers/a.jpg', 1000);
                INSERT INTO playback_state VALUES ('book-1', 42000, 900000, 1001, 1.35);
                INSERT INTO bookmarks (book_id, position_ms, note, created_at, updated_at)
                    VALUES ('book-1', 15000, 'Chapter 2', 1002, 1002);
                INSERT INTO settings VALUES ('theme_preset', 'Obsidian', 1000);
                INSERT INTO settings VALUES ('bridge_endpoint', 'http://old', 1000);
                """
            )
            conn.commit()
            conn.close()

            archive_path = tmp_path / "archive.jsonl"
            archive_path.write_text(
                json.dumps(
                    {
                        "book_id": "book-finished",
                        "fingerprint": "fp-fin",
                        "title": "Finished Saga",
                        "duration_ms": 1200000,
                        "completed_at": 1700000000,
                    }
                )
                + "\n",
                encoding="utf-8",
            )

            out_dir = tmp_path / "out"
            summary = convert([tmp_path], out_dir)

            self.assertEqual(summary["sqlite_original_version"], 7)
            self.assertEqual(summary["sqlite_final_version"], TARGET_SCHEMA_VERSION)
            self.assertEqual(summary["sqlite_paths_rewritten"], 1)

            # Verify migrated SQLite schema & indexes
            out_conn = sqlite3.connect(str(out_dir / "shrovia.sqlite"))
            ver = out_conn.execute("SELECT MAX(version) FROM schema_migrations").fetchone()[0]
            self.assertEqual(ver, TARGET_SCHEMA_VERSION)
            cover = out_conn.execute("SELECT cover_art_path FROM books WHERE book_id = 'book-1'").fetchone()[0]
            self.assertEqual(cover, "/data/user/0/com.SHROVIA.player/files/covers/a.jpg")
            indexes = {
                r[0]
                for r in out_conn.execute("SELECT name FROM sqlite_master WHERE type='index'").fetchall()
            }
            self.assertIn("book_files_book_id_path_idx", indexes)
            self.assertIn("books_added_at_idx", indexes)
            stripped_setting = out_conn.execute("SELECT value FROM settings WHERE key = 'bridge_endpoint'").fetchone()
            self.assertIsNone(stripped_setting)
            out_conn.close()

            # Verify JSON backup contains both active playback speed & finished book
            backup = json.loads((out_dir / "shrovia_v0.5_backup.json").read_text(encoding="utf-8"))
            pos_map = {p["book_id"]: p["position_ms"] for p in backup["positions"]}
            self.assertEqual(pos_map["book-1"], 42000)
            self.assertEqual(pos_map["book-finished"], 1200000)
            self.assertEqual(backup["settings"]["book_speed_book-1"], "1.35")
            self.assertEqual(backup["settings"]["theme_preset"], "Obsidian")


if __name__ == "__main__":
    unittest.main()
