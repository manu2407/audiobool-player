use std::{path::Path, sync::Mutex};
use rusqlite::{params, Connection, OptionalExtension};
use serde::{Deserialize, Serialize};
use uuid::Uuid;

use crate::libex::LibexBookDetail;

pub struct Database {
    conn: Mutex<Connection>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct BookRow {
    pub id: String,
    pub title: String,
    pub author: String,
    pub narrator: String,
    pub series: Option<String>,
    pub series_position: Option<f64>,
    pub release_year: Option<i64>,
    pub asin: Option<String>,
    pub format: String,
    pub duration_sec: i64,
    pub bitrate_kbps: i64,
    pub sample_rate_hz: i64,
    pub file_size_bytes: i64,
    pub file_path: String,
    pub cover_url: Option<String>,
    pub description: Option<String>,
    pub added_at: String,
    pub is_checked: bool,
    pub track_count: i64,
    pub content_etag: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct BookFileRow {
    pub index: i64,
    pub path: String,
    pub format: String,
    pub size_bytes: i64,
    pub duration_sec: i64,
    pub mtime_sec: i64,
    pub content_etag: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ChapterRow {
    pub index: i64,
    pub title: String,
    pub start_sec: i64,
    pub end_sec: i64,
}

pub struct BookInsert {
    pub title: String,
    pub author: String,
    pub narrator: String,
    pub series: Option<String>,
    pub release_year: Option<i64>,
    pub format: String,
    pub duration_sec: i64,
    pub bitrate_kbps: i64,
    pub sample_rate_hz: i64,
    pub file_size_bytes: i64,
    pub file_path: String,
    pub book_fingerprint: String,
}

pub struct ScannedFile {
    pub path: String,
    pub format: String,
    pub size_bytes: i64,
    pub duration_sec: i64,
    pub mtime_sec: i64,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct BookUpdate {
    pub title: Option<String>,
    pub author: Option<String>,
    pub narrator: Option<String>,
    pub series: Option<String>,
    pub series_position: Option<f64>,
    pub description: Option<String>,
    pub is_checked: Option<bool>,
}

fn default_region() -> String {
    "us".to_string()
}
fn default_priority() -> String {
    "normal".to_string()
}
fn default_shelf() -> String {
    "Up Next".to_string()
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct WishlistInput {
    #[serde(default)]
    pub asin: String,
    #[serde(default = "default_region")]
    pub region: String,
    pub title: String,
    #[serde(default)]
    pub authors: Vec<String>,
    pub series_name: Option<String>,
    pub series_position: Option<f64>,
    #[serde(default = "default_priority")]
    pub priority: String,
    #[serde(default = "default_shelf")]
    pub shelf: String,
    #[serde(default)]
    pub notes: String,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct WishlistPatch {
    pub priority: Option<String>,
    pub shelf: Option<String>,
    pub notes: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DownloadJob {
    pub id: String,
    pub title: String,
    pub author: String,
    pub narrator: String,
    pub asin: Option<String>,
    pub cover_url: Option<String>,
    pub source: String,
    pub source_page: Option<String>,
    pub magnet: Option<String>,
    pub direct_url: Option<String>,
    pub info_hash: Option<String>,
    pub status: String,
    pub progress_bytes: i64,
    pub total_bytes: i64,
    pub speed_bps: i64,
    pub eta_sec: Option<i64>,
    pub error: Option<String>,
    pub incoming_dir: String,
    pub book_id: Option<String>,
    pub created_at: String,
    pub updated_at: String,
    pub completed_at: Option<String>,
}

pub struct NewDownloadJob {
    pub id: String,
    pub title: String,
    pub author: String,
    pub narrator: String,
    pub asin: Option<String>,
    pub cover_url: Option<String>,
    pub source: String,
    pub source_page: Option<String>,
    pub magnet: Option<String>,
    pub direct_url: Option<String>,
    pub info_hash: Option<String>,
    pub incoming_dir: String,
}

impl Database {
    pub fn open(path: &Path, cache_kb: i64, mmap_mb: u64) -> Result<Self, rusqlite::Error> {
        let conn = Connection::open(path)?;
        let mmap_bytes = mmap_mb * 1024 * 1024;
        let pragmas = format!(
            "PRAGMA journal_mode = WAL;
             PRAGMA synchronous = NORMAL;
             PRAGMA cache_size = -{cache_kb};
             PRAGMA mmap_size = {mmap_bytes};
             PRAGMA temp_store = FILE;
             PRAGMA foreign_keys = ON;"
        );
        conn.execute_batch(&pragmas)?;
        conn.execute_batch(
            "CREATE TABLE IF NOT EXISTS books (
               id TEXT PRIMARY KEY,
               title TEXT NOT NULL,
               author TEXT NOT NULL,
               narrator TEXT NOT NULL,
               series TEXT,
               series_position REAL,
               release_year INTEGER,
               asin TEXT,
               format TEXT NOT NULL,
               duration_sec INTEGER NOT NULL,
               bitrate_kbps INTEGER NOT NULL,
               sample_rate_hz INTEGER NOT NULL,
               file_size_bytes INTEGER NOT NULL,
               file_path TEXT UNIQUE NOT NULL,
               cover_url TEXT,
               description TEXT,
               added_at TEXT NOT NULL,
               is_checked INTEGER NOT NULL DEFAULT 0
             );

             CREATE TABLE IF NOT EXISTS book_files (
               book_id TEXT NOT NULL,
               idx INTEGER NOT NULL,
               path TEXT NOT NULL,
               format TEXT NOT NULL,
               size_bytes INTEGER NOT NULL,
               duration_sec INTEGER NOT NULL DEFAULT 0,
               PRIMARY KEY (book_id, idx)
             );
             CREATE INDEX IF NOT EXISTS idx_book_files_path ON book_files(path);

             CREATE TABLE IF NOT EXISTS chapters (
               book_id TEXT NOT NULL,
               idx INTEGER NOT NULL,
               title TEXT NOT NULL,
               start_sec INTEGER NOT NULL,
               end_sec INTEGER NOT NULL,
               PRIMARY KEY (book_id, idx)
             );

             CREATE TABLE IF NOT EXISTS wishlist (
               asin TEXT PRIMARY KEY,
               region TEXT NOT NULL,
               title TEXT NOT NULL,
               authors_json TEXT NOT NULL,
               series_name TEXT,
               series_position REAL,
               priority TEXT NOT NULL DEFAULT 'normal',
               shelf TEXT NOT NULL DEFAULT 'Up Next',
               notes TEXT NOT NULL DEFAULT ''
             );

             CREATE TABLE IF NOT EXISTS download_jobs (
               id TEXT PRIMARY KEY,
               title TEXT NOT NULL,
               author TEXT NOT NULL DEFAULT '',
               narrator TEXT NOT NULL DEFAULT '',
               asin TEXT,
               cover_url TEXT,
               source TEXT NOT NULL DEFAULT 'audiobookbay',
               source_page TEXT,
               magnet TEXT,
               direct_url TEXT,
               info_hash TEXT,
               status TEXT NOT NULL DEFAULT 'queued',
               progress_bytes INTEGER NOT NULL DEFAULT 0,
               total_bytes INTEGER NOT NULL DEFAULT 0,
               speed_bps INTEGER NOT NULL DEFAULT 0,
               eta_sec INTEGER,
               error TEXT,
               incoming_dir TEXT NOT NULL,
               book_id TEXT,
               created_at TEXT NOT NULL,
               updated_at TEXT NOT NULL,
               completed_at TEXT
             );
             CREATE TABLE IF NOT EXISTS meta (
               key TEXT PRIMARY KEY,
               value TEXT NOT NULL
             );

             CREATE INDEX IF NOT EXISTS idx_download_jobs_status ON download_jobs(status);",
        )?;

        // Backfill the track table for libraries created before multi-file support.
        conn.execute(
            "INSERT INTO book_files (book_id, idx, path, format, size_bytes, duration_sec)
             SELECT id, 0, file_path, format, file_size_bytes, duration_sec FROM books
             WHERE NOT EXISTS (SELECT 1 FROM book_files bf WHERE bf.book_id = books.id)",
            [],
        )?;

        // Migrations: add columns cleanly if not already present.
        let _ = conn.execute(
            "ALTER TABLE books ADD COLUMN is_checked INTEGER NOT NULL DEFAULT 0",
            [],
        );
        let _ = conn.execute(
            "ALTER TABLE books ADD COLUMN book_fingerprint TEXT",
            [],
        );
        let _ = conn.execute(
            "CREATE INDEX IF NOT EXISTS idx_books_fingerprint ON books(book_fingerprint)",
            [],
        );
        let _ = conn.execute(
            "ALTER TABLE book_files ADD COLUMN mtime_sec INTEGER NOT NULL DEFAULT 0",
            [],
        );
        let _ = conn.execute(
            "ALTER TABLE book_files ADD COLUMN content_etag TEXT",
            [],
        );

        let sid = Uuid::new_v4().to_string();
        conn.execute(
            "INSERT OR IGNORE INTO meta (key, value) VALUES ('server_id', ?1)",
            params![sid],
        )?;
        conn.execute(
            "INSERT OR IGNORE INTO meta (key, value) VALUES ('library_version', '1')",
            [],
        )?;

        Ok(Self {
            conn: Mutex::new(conn),
        })
    }

    pub fn server_id(&self) -> String {
        let conn = self.conn.lock().unwrap();
        conn.query_row(
            "SELECT value FROM meta WHERE key = 'server_id'",
            [],
            |r| r.get::<_, String>(0),
        )
        .unwrap_or_default()
    }

    pub fn library_version(&self) -> i64 {
        let conn = self.conn.lock().unwrap();
        conn.query_row(
            "SELECT value FROM meta WHERE key = 'library_version'",
            [],
            |r| r.get::<_, String>(0),
        )
        .ok()
        .and_then(|s| s.parse::<i64>().ok())
        .unwrap_or(1)
    }

    pub fn bump_library_version(&self) -> Result<i64, rusqlite::Error> {
        let conn = self.conn.lock().unwrap();
        bump_library_version_conn(&conn)
    }

    pub fn counts(&self) -> Result<(i64, i64), rusqlite::Error> {
        let conn = self.conn.lock().unwrap();
        let b: i64 = conn.query_row("SELECT COUNT(*) FROM books", [], |r| r.get(0))?;
        let w: i64 = conn.query_row("SELECT COUNT(*) FROM wishlist", [], |r| r.get(0))?;
        Ok((b, w))
    }

    pub fn active_download_count(&self) -> Result<i64, rusqlite::Error> {
        let conn = self.conn.lock().unwrap();
        conn.query_row(
            "SELECT COUNT(*) FROM download_jobs WHERE status IN ('queued','resolving','downloading','importing')",
            [],
            |r| r.get(0),
        )
    }

    /// Insert or refresh a scanned book and atomically replace its track list.
    /// Matches by `file_path` first, falling back to an orphaned `book_fingerprint`
    /// match (when a folder/file was renamed or moved) so `book.id` survives moves.
    pub fn upsert_scanned_book_group(
        &self,
        b: &BookInsert,
        files: &[ScannedFile],
    ) -> Result<String, rusqlite::Error> {
        let mut conn = self.conn.lock().unwrap();
        let tx = conn.transaction()?;
        let existing_by_path: Option<(String, i64, i64, Option<String>)> = tx
            .query_row(
                "SELECT id, is_checked, file_size_bytes, book_fingerprint FROM books WHERE file_path = ?1",
                params![b.file_path],
                |r| Ok((r.get(0)?, r.get(1)?, r.get(2)?, r.get(3)?)),
            )
            .optional()?;

        let mut moved_from_path = false;
        let (id, is_checked, prev_size, is_existing) = if let Some((eid, chk, sz, _)) = existing_by_path {
            (eid, chk, Some(sz), true)
        } else if !b.book_fingerprint.is_empty() {
            let mut stmt = tx.prepare(
                "SELECT id, is_checked, file_size_bytes, file_path FROM books WHERE book_fingerprint = ?1",
            )?;
            let candidates = stmt
                .query_map(params![b.book_fingerprint], |r| {
                    Ok((
                        r.get::<_, String>(0)?,
                        r.get::<_, i64>(1)?,
                        r.get::<_, i64>(2)?,
                        r.get::<_, String>(3)?,
                    ))
                })?
                .collect::<Result<Vec<_>, _>>()?;
            drop(stmt);
            if let Some((oid, ochk, osz, _)) = candidates
                .into_iter()
                .find(|(_, _, _, old_path)| !Path::new(old_path).exists())
            {
                moved_from_path = true;
                (oid, ochk, Some(osz), true)
            } else {
                (Uuid::new_v4().to_string(), 0, None, false)
            }
        } else {
            (Uuid::new_v4().to_string(), 0, None, false)
        };

        let existing_track_etags: Vec<String> = {
            let mut stmt = tx.prepare(
                "SELECT COALESCE(content_etag, '') FROM book_files WHERE book_id = ?1 ORDER BY idx ASC",
            )?;
            let v = stmt
                .query_map(params![id], |r| r.get::<_, String>(0))?
                .collect::<Result<Vec<_>, _>>()?;
            v
        };

        let now = chrono::Utc::now().to_rfc3339();
        let fp_opt = if b.book_fingerprint.is_empty() {
            None
        } else {
            Some(b.book_fingerprint.as_str())
        };

        if is_existing {
            if is_checked == 1 {
                // Book is marked as checked / verified by user or authority:
                // NEVER overwrite title, author, narrator, series, series_position, description, etc.
                // Update file_path when moved and refresh technical file properties.
                tx.execute(
                    "UPDATE books SET
                       file_path = ?2,
                       duration_sec = ?3,
                       bitrate_kbps = ?4,
                       sample_rate_hz = ?5,
                       file_size_bytes = ?6,
                       book_fingerprint = COALESCE(?7, book_fingerprint)
                     WHERE id = ?1",
                    params![
                        id,
                        b.file_path,
                        b.duration_sec,
                        b.bitrate_kbps,
                        b.sample_rate_hz,
                        b.file_size_bytes,
                        fp_opt
                    ],
                )?;
            } else {
                // Keep user-edited metadata; refresh technical fields and fix generic/broken titles.
                // IMPORTANT: Never let raw file/folder tags overwrite an existing curated series!
                tx.execute(
                    "UPDATE books SET
                       file_path = ?2,
                       title = CASE 
                         WHEN title IN ('Opening Credits', 'Intro Credits', 'Credits', 'Untitled') OR title LIKE 'Chapter %' OR title LIKE 'Track %' THEN ?3 
                         ELSE title 
                       END,
                       author = CASE 
                         WHEN author = 'Unknown Author' OR author GLOB '[0-9]*' THEN ?4 
                         ELSE author 
                       END,
                       series = CASE
                         WHEN series IS NOT NULL AND length(trim(series)) > 0 THEN series
                         ELSE ?5
                       END,
                       duration_sec = ?6,
                       bitrate_kbps = ?7,
                       sample_rate_hz = ?8,
                       file_size_bytes = ?9,
                       book_fingerprint = COALESCE(?10, book_fingerprint)
                     WHERE id = ?1",
                    params![
                        id,
                        b.file_path,
                        b.title,
                        b.author,
                        b.series,
                        b.duration_sec,
                        b.bitrate_kbps,
                        b.sample_rate_hz,
                        b.file_size_bytes,
                        fp_opt
                    ],
                )?;
            }
        } else {
            tx.execute(
                "INSERT INTO books (id, title, author, narrator, series, release_year, format,
                  duration_sec, bitrate_kbps, sample_rate_hz, file_size_bytes, file_path, added_at, book_fingerprint)
                 VALUES (?1,?2,?3,?4,?5,?6,?7,?8,?9,?10,?11,?12,?13,?14)",
                params![
                    id,
                    b.title,
                    b.author,
                    b.narrator,
                    b.series,
                    b.release_year,
                    b.format,
                    b.duration_sec,
                    b.bitrate_kbps,
                    b.sample_rate_hz,
                    b.file_size_bytes,
                    b.file_path,
                    now,
                    fp_opt
                ],
            )?;
        }

        let mut new_track_etags = Vec::with_capacity(files.len());
        tx.execute("DELETE FROM book_files WHERE book_id = ?1", params![id])?;
        for (idx, f) in files.iter().enumerate() {
            let etag = format!("{}-{}-{}-{}", id, idx, f.size_bytes, f.mtime_sec);
            tx.execute(
                "INSERT INTO book_files (book_id, idx, path, format, size_bytes, duration_sec, mtime_sec, content_etag)
                 VALUES (?1,?2,?3,?4,?5,?6,?7,?8)",
                params![id, idx as i64, f.path, f.format, f.size_bytes, f.duration_sec, f.mtime_sec, etag],
            )?;
            new_track_etags.push(etag);
        }

        let catalog_changed = !is_existing
            || moved_from_path
            || prev_size != Some(b.file_size_bytes)
            || existing_track_etags != new_track_etags;
        if catalog_changed {
            let _ = bump_library_version_conn(&tx);
        }
        tx.commit()?;
        Ok(id)
    }

    pub fn get_book_files(&self, book_id: &str) -> Result<Vec<BookFileRow>, rusqlite::Error> {
        let conn = self.conn.lock().unwrap();
        let mut stmt = conn.prepare(
            "SELECT idx, path, format, size_bytes, duration_sec, mtime_sec, content_etag
             FROM book_files WHERE book_id = ?1 ORDER BY idx ASC",
        )?;
        let rows = stmt.query_map(params![book_id], |r| {
            Ok(BookFileRow {
                index: r.get(0)?,
                path: r.get(1)?,
                format: r.get(2)?,
                size_bytes: r.get(3)?,
                duration_sec: r.get(4)?,
                mtime_sec: r.get(5)?,
                content_etag: r.get(6)?,
            })
        })?;
        rows.collect()
    }

    pub fn list_books(
        &self,
        q: Option<&str>,
        format: Option<&str>,
        sort: Option<&str>,
    ) -> Result<Vec<BookRow>, rusqlite::Error> {
        let conn = self.conn.lock().unwrap();
        let order = match sort {
            Some("author") => "author ASC, title ASC",
            Some("duration") => "duration_sec DESC",
            Some("title") => "title ASC",
            Some("added") => "added_at DESC",
            _ => "COALESCE(series, '~~~') ASC, COALESCE(series_position, 9999) ASC, title ASC",
        };
        let sql = format!(
            "SELECT id, title, author, narrator, series, series_position, release_year, asin,
                    format, duration_sec, bitrate_kbps, sample_rate_hz, file_size_bytes,
                    file_path, cover_url, description, added_at, is_checked,
                    (SELECT COUNT(*) FROM book_files bf WHERE bf.book_id = books.id),
                    (SELECT content_etag FROM book_files bf WHERE bf.book_id = books.id AND bf.idx = 0)
             FROM books
             WHERE (?1 IS NULL OR lower(format) = lower(?1))
               AND (?2 IS NULL OR lower(title || ' ' || author || ' ' || narrator || ' ' || COALESCE(series,'')) LIKE '%' || lower(?2) || '%')
             ORDER BY {order}"
        );
        let mut stmt = conn.prepare(&sql)?;
        let rows = stmt.query_map(params![format, q], map_book_row)?;
        rows.collect()
    }

    pub fn get_book(&self, id: &str) -> Result<Option<BookRow>, rusqlite::Error> {
        let conn = self.conn.lock().unwrap();
        conn.query_row(
            "SELECT id, title, author, narrator, series, series_position, release_year, asin,
                    format, duration_sec, bitrate_kbps, sample_rate_hz, file_size_bytes,
                    file_path, cover_url, description, added_at, is_checked,
                    (SELECT COUNT(*) FROM book_files bf WHERE bf.book_id = books.id),
                    (SELECT content_etag FROM book_files bf WHERE bf.book_id = books.id AND bf.idx = 0)
             FROM books WHERE id = ?1",
            params![id],
            map_book_row,
        )
        .optional()
    }

    pub fn update_book(&self, id: &str, u: &BookUpdate) -> Result<Option<BookRow>, rusqlite::Error> {
        {
            let conn = self.conn.lock().unwrap();
            let mut set_clauses = Vec::new();
            let mut params: Vec<Box<dyn rusqlite::ToSql>> = vec![Box::new(id.to_string())];

            if let Some(ref t) = u.title {
                params.push(Box::new(t.clone()));
                set_clauses.push(format!("title = ?{}", params.len()));
            }
            if let Some(ref a) = u.author {
                params.push(Box::new(a.clone()));
                set_clauses.push(format!("author = ?{}", params.len()));
            }
            if let Some(ref n) = u.narrator {
                params.push(Box::new(n.clone()));
                set_clauses.push(format!("narrator = ?{}", params.len()));
            }
            if let Some(ref s) = u.series {
                if s.trim().is_empty() {
                    set_clauses.push("series = NULL".to_string());
                } else {
                    params.push(Box::new(s.trim().to_string()));
                    set_clauses.push(format!("series = ?{}", params.len()));
                }
            }
            if let Some(pos) = u.series_position {
                if pos < 0.0 {
                    set_clauses.push("series_position = NULL".to_string());
                } else {
                    params.push(Box::new(pos));
                    set_clauses.push(format!("series_position = ?{}", params.len()));
                }
            }
            if let Some(ref d) = u.description {
                params.push(Box::new(d.clone()));
                set_clauses.push(format!("description = ?{}", params.len()));
            }
            if let Some(c) = u.is_checked {
                params.push(Box::new(if c { 1i64 } else { 0i64 }));
                set_clauses.push(format!("is_checked = ?{}", params.len()));
            }

            if !set_clauses.is_empty() {
                let sql = format!("UPDATE books SET {} WHERE id = ?1", set_clauses.join(", "));
                let param_refs: Vec<&dyn rusqlite::ToSql> = params.iter().map(|p| p.as_ref()).collect();
                let updated = conn.execute(&sql, rusqlite::params_from_iter(param_refs))?;
                if updated > 0 {
                    let _ = bump_library_version_conn(&conn);
                }
            }
        }
        self.get_book(id)
    }

    pub fn has_chapters(&self, book_id: &str) -> Result<bool, rusqlite::Error> {
        let conn = self.conn.lock().unwrap();
        let count: i64 = conn.query_row(
            "SELECT COUNT(*) FROM chapters WHERE book_id = ?1",
            params![book_id],
            |r| r.get(0),
        )?;
        Ok(count > 0)
    }

    pub fn is_book_checked(&self, book_id: &str) -> Result<bool, rusqlite::Error> {
        let conn = self.conn.lock().unwrap();
        let checked: Option<i64> = conn
            .query_row(
                "SELECT is_checked FROM books WHERE id = ?1",
                params![book_id],
                |r| r.get(0),
            )
            .optional()?;
        Ok(checked.unwrap_or(0) == 1)
    }

    pub fn check_series(&self, series_name: &str, is_checked: bool) -> Result<usize, rusqlite::Error> {
        let conn = self.conn.lock().unwrap();
        let val = if is_checked { 1i64 } else { 0i64 };
        let updated = conn.execute(
            "UPDATE books SET is_checked = ?1 WHERE lower(series) = lower(?2)",
            params![val, series_name],
        )?;
        if updated > 0 {
            let _ = bump_library_version_conn(&conn);
        }
        Ok(updated)
    }

    pub fn delete_book(&self, id: &str) -> Result<bool, rusqlite::Error> {
        let mut conn = self.conn.lock().unwrap();
        let tx = conn.transaction()?;
        tx.execute("DELETE FROM book_files WHERE book_id = ?1", params![id])?;
        tx.execute("DELETE FROM chapters WHERE book_id = ?1", params![id])?;
        let n = tx.execute("DELETE FROM books WHERE id = ?1", params![id])?;
        if n > 0 {
            let _ = bump_library_version_conn(&tx);
        }
        tx.commit()?;
        Ok(n > 0)
    }

    pub fn get_chapters(&self, book_id: &str) -> Result<Vec<ChapterRow>, rusqlite::Error> {
        let conn = self.conn.lock().unwrap();
        let mut stmt = conn.prepare(
            "SELECT idx, title, start_sec, end_sec FROM chapters WHERE book_id = ?1 ORDER BY idx ASC",
        )?;
        let rows = stmt.query_map(params![book_id], |r| {
            Ok(ChapterRow {
                index: r.get(0)?,
                title: r.get(1)?,
                start_sec: r.get(2)?,
                end_sec: r.get(3)?,
            })
        })?;
        rows.collect()
    }

    pub fn save_chapters(&self, book_id: &str, chapters: &[ChapterRow]) -> Result<(), rusqlite::Error> {
        let mut conn = self.conn.lock().unwrap();
        let tx = conn.transaction()?;
        tx.execute("DELETE FROM chapters WHERE book_id = ?1", params![book_id])?;
        for ch in chapters {
            tx.execute(
                "INSERT INTO chapters (book_id, idx, title, start_sec, end_sec) VALUES (?1, ?2, ?3, ?4, ?5)",
                params![book_id, ch.index, ch.title, ch.start_sec, ch.end_sec],
            )?;
        }
        tx.commit()?;
        Ok(())
    }

    pub fn apply_libex_match(
        &self,
        id: &str,
        detail: &LibexBookDetail,
    ) -> Result<Option<BookRow>, rusqlite::Error> {
        {
            let conn = self.conn.lock().unwrap();
            conn.execute(
                "UPDATE books SET title=?2, author=?3, narrator=?4, asin=?5, cover_url=?6, description=?7, series=COALESCE(?8, series), series_position=COALESCE(?9, series_position), release_year=COALESCE(?10, release_year) WHERE id=?1",
                params![
                    id,
                    detail.title,
                    detail.author,
                    detail.narrator,
                    detail.asin,
                    detail.image_url,
                    detail.description,
                    detail.series,
                    detail.series_position,
                    detail.release_year,
                ],
            )?;
            if !detail.chapters.is_empty() {
                conn.execute("DELETE FROM chapters WHERE book_id = ?1", params![id])?;
                for ch in &detail.chapters {
                    conn.execute(
                        "INSERT INTO chapters (book_id, idx, title, start_sec, end_sec) VALUES (?1,?2,?3,?4,?5)",
                        params![id, ch.index, ch.title, ch.start_sec, ch.end_sec],
                    )?;
                }
            }
            let _ = bump_library_version_conn(&conn);
        }
        self.get_book(id)
    }

    // ---------------------------------------------------------------- wishlist

    pub fn list_wishlist(&self) -> Result<Vec<WishlistInput>, rusqlite::Error> {
        let conn = self.conn.lock().unwrap();
        let mut stmt = conn.prepare(
            "SELECT asin, region, title, authors_json, series_name, series_position, priority, shelf, notes
             FROM wishlist ORDER BY COALESCE(series_name,'~~~') ASC, COALESCE(series_position,9999) ASC",
        )?;
        let rows = stmt.query_map([], |r| {
            let authors_json: String = r.get(3)?;
            Ok(WishlistInput {
                asin: r.get(0)?,
                region: r.get(1)?,
                title: r.get(2)?,
                authors: serde_json::from_str(&authors_json).unwrap_or_default(),
                series_name: r.get(4)?,
                series_position: r.get(5)?,
                priority: r.get(6)?,
                shelf: r.get(7)?,
                notes: r.get(8)?,
            })
        })?;
        rows.collect()
    }

    pub fn upsert_wishlist(&self, w: &WishlistInput) -> Result<(), rusqlite::Error> {
        let conn = self.conn.lock().unwrap();
        let authors_json = serde_json::to_string(&w.authors).unwrap_or_else(|_| "[]".into());
        conn.execute(
            "INSERT INTO wishlist (asin, region, title, authors_json, series_name, series_position, priority, shelf, notes)
             VALUES (?1,?2,?3,?4,?5,?6,?7,?8,?9)
             ON CONFLICT(asin) DO UPDATE SET priority=excluded.priority, shelf=excluded.shelf, notes=excluded.notes",
            params![w.asin, w.region, w.title, authors_json, w.series_name, w.series_position, w.priority, w.shelf, w.notes],
        )?;
        Ok(())
    }

    pub fn update_wishlist(&self, asin: &str, p: &WishlistPatch) -> Result<bool, rusqlite::Error> {
        let conn = self.conn.lock().unwrap();
        let n = conn.execute(
            "UPDATE wishlist SET
              priority = COALESCE(?2, priority),
              shelf = COALESCE(?3, shelf),
              notes = COALESCE(?4, notes)
             WHERE asin = ?1",
            params![asin, p.priority, p.shelf, p.notes],
        )?;
        Ok(n > 0)
    }

    pub fn delete_wishlist(&self, asin: &str) -> Result<bool, rusqlite::Error> {
        let conn = self.conn.lock().unwrap();
        let n = conn.execute("DELETE FROM wishlist WHERE asin = ?1", params![asin])?;
        Ok(n > 0)
    }

    // ----------------------------------------------------------- download jobs

    pub fn insert_download_job(&self, j: &NewDownloadJob) -> Result<DownloadJob, rusqlite::Error> {
        let id = j.id.clone();
        let now = chrono::Utc::now().to_rfc3339();
        {
            let conn = self.conn.lock().unwrap();
            conn.execute(
                "INSERT INTO download_jobs
                 (id, title, author, narrator, asin, cover_url, source, source_page, magnet,
                  direct_url, info_hash, status, incoming_dir, created_at, updated_at)
                 VALUES (?1,?2,?3,?4,?5,?6,?7,?8,?9,?10,?11,'queued',?12,?13,?13)",
                params![
                    id,
                    j.title,
                    j.author,
                    j.narrator,
                    j.asin,
                    j.cover_url,
                    j.source,
                    j.source_page,
                    j.magnet,
                    j.direct_url,
                    j.info_hash,
                    j.incoming_dir,
                    now
                ],
            )?;
        }
        self.get_download_job(&id)?.ok_or(rusqlite::Error::QueryReturnedNoRows)
    }

    pub fn get_download_job(&self, id: &str) -> Result<Option<DownloadJob>, rusqlite::Error> {
        let conn = self.conn.lock().unwrap();
        conn.query_row(
            "SELECT id, title, author, narrator, asin, cover_url, source, source_page, magnet,
                    direct_url, info_hash, status, progress_bytes, total_bytes, speed_bps, eta_sec,
                    error, incoming_dir, book_id, created_at, updated_at, completed_at
             FROM download_jobs WHERE id = ?1",
            params![id],
            map_download_job,
        )
        .optional()
    }

    pub fn list_download_jobs(&self) -> Result<Vec<DownloadJob>, rusqlite::Error> {
        let conn = self.conn.lock().unwrap();
        let mut stmt = conn.prepare(
            "SELECT id, title, author, narrator, asin, cover_url, source, source_page, magnet,
                    direct_url, info_hash, status, progress_bytes, total_bytes, speed_bps, eta_sec,
                    error, incoming_dir, book_id, created_at, updated_at, completed_at
             FROM download_jobs
             ORDER BY CASE status
               WHEN 'downloading' THEN 0 WHEN 'resolving' THEN 1 WHEN 'queued' THEN 2
               WHEN 'importing' THEN 3 WHEN 'paused' THEN 4 WHEN 'failed' THEN 5
               ELSE 6 END, created_at DESC
             LIMIT 200",
        )?;
        let rows = stmt.query_map([], map_download_job)?;
        rows.collect()
    }

    pub fn update_download_progress(
        &self,
        id: &str,
        progress: i64,
        total: i64,
        speed: i64,
        eta: Option<i64>,
    ) -> Result<(), rusqlite::Error> {
        let conn = self.conn.lock().unwrap();
        conn.execute(
            "UPDATE download_jobs SET progress_bytes=?2, total_bytes=?3, speed_bps=?4, eta_sec=?5,
                    updated_at=?6 WHERE id=?1",
            params![id, progress, total, speed, eta, chrono::Utc::now().to_rfc3339()],
        )?;
        Ok(())
    }

    pub fn set_download_status(
        &self,
        id: &str,
        status: &str,
        error: Option<&str>,
    ) -> Result<(), rusqlite::Error> {
        let conn = self.conn.lock().unwrap();
        conn.execute(
            "UPDATE download_jobs SET status=?2, error=?3, speed_bps=0,
                    updated_at=?4 WHERE id=?1",
            params![id, status, error, chrono::Utc::now().to_rfc3339()],
        )?;
        Ok(())
    }

    pub fn finish_download(&self, id: &str, book_id: &str) -> Result<(), rusqlite::Error> {
        let now = chrono::Utc::now().to_rfc3339();
        let conn = self.conn.lock().unwrap();
        conn.execute(
            "UPDATE download_jobs SET status='imported', book_id=?2, speed_bps=0, eta_sec=0,
                    error=NULL, completed_at=?3, updated_at=?3 WHERE id=?1",
            params![id, book_id, now],
        )?;
        Ok(())
    }

    pub fn delete_download_job(&self, id: &str) -> Result<bool, rusqlite::Error> {
        let conn = self.conn.lock().unwrap();
        let n = conn.execute("DELETE FROM download_jobs WHERE id = ?1", params![id])?;
        Ok(n > 0)
    }

    /// Called once at startup. Jobs that were mid-flight are safely re-queued;
    /// librqbit verifies existing pieces and resumes instead of re-downloading.
    pub fn recover_download_jobs(&self) -> Result<Vec<DownloadJob>, rusqlite::Error> {
        {
            let conn = self.conn.lock().unwrap();
            conn.execute(
                "UPDATE download_jobs SET status='queued', speed_bps=0, eta_sec=NULL,
                        error='Recovered after restart'
                 WHERE status IN ('resolving','downloading')",
                [],
            )?;
            conn.execute(
                "UPDATE download_jobs SET status='failed', speed_bps=0,
                        error='Interrupted while importing; retry the download'
                 WHERE status='importing'",
                [],
            )?;
        }
        let conn = self.conn.lock().unwrap();
        let mut stmt = conn.prepare(
            "SELECT id, title, author, narrator, asin, cover_url, source, source_page, magnet,
                    direct_url, info_hash, status, progress_bytes, total_bytes, speed_bps, eta_sec,
                    error, incoming_dir, book_id, created_at, updated_at, completed_at
             FROM download_jobs WHERE status='queued'",
        )?;
        let rows = stmt.query_map([], map_download_job)?;
        rows.collect()
    }
}

fn bump_library_version_conn(conn: &Connection) -> Result<i64, rusqlite::Error> {
    let cur: i64 = conn
        .query_row(
            "SELECT value FROM meta WHERE key = 'library_version'",
            [],
            |r| r.get::<_, String>(0),
        )
        .ok()
        .and_then(|s| s.parse::<i64>().ok())
        .unwrap_or(1);
    let next = cur.saturating_add(1);
    conn.execute(
        "INSERT INTO meta (key, value) VALUES ('library_version', ?1)
         ON CONFLICT(key) DO UPDATE SET value = excluded.value",
        params![next.to_string()],
    )?;
    Ok(next)
}

fn map_book_row(r: &rusqlite::Row<'_>) -> rusqlite::Result<BookRow> {
    Ok(BookRow {
        id: r.get(0)?,
        title: r.get(1)?,
        author: r.get(2)?,
        narrator: r.get(3)?,
        series: r.get(4)?,
        series_position: r.get(5)?,
        release_year: r.get(6)?,
        asin: r.get(7)?,
        format: r.get(8)?,
        duration_sec: r.get(9)?,
        bitrate_kbps: r.get(10)?,
        sample_rate_hz: r.get(11)?,
        file_size_bytes: r.get(12)?,
        file_path: r.get(13)?,
        cover_url: r.get(14)?,
        description: r.get(15)?,
        added_at: r.get(16)?,
        is_checked: r.get::<_, i64>(17).unwrap_or(0) != 0,
        track_count: r.get(18)?,
        content_etag: r.get(19)?,
    })
}

fn map_download_job(r: &rusqlite::Row<'_>) -> rusqlite::Result<DownloadJob> {
    Ok(DownloadJob {
        id: r.get(0)?,
        title: r.get(1)?,
        author: r.get(2)?,
        narrator: r.get(3)?,
        asin: r.get(4)?,
        cover_url: r.get(5)?,
        source: r.get(6)?,
        source_page: r.get(7)?,
        magnet: r.get(8)?,
        direct_url: r.get(9)?,
        info_hash: r.get(10)?,
        status: r.get(11)?,
        progress_bytes: r.get(12)?,
        total_bytes: r.get(13)?,
        speed_bps: r.get(14)?,
        eta_sec: r.get(15)?,
        error: r.get(16)?,
        incoming_dir: r.get(17)?,
        book_id: r.get(18)?,
        created_at: r.get(19)?,
        updated_at: r.get(20)?,
        completed_at: r.get(21)?,
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    fn temp_db_path(name: &str) -> std::path::PathBuf {
        std::env::temp_dir().join(format!("kestrel-test-{name}-{}.sqlite", Uuid::new_v4()))
    }

    fn sample_insert(path: &str, fp: &str, size: i64) -> BookInsert {
        BookInsert {
            title: "Test Book".into(),
            author: "Author".into(),
            narrator: "Narrator".into(),
            series: None,
            release_year: None,
            format: "m4b".into(),
            duration_sec: 3600,
            bitrate_kbps: 128,
            sample_rate_hz: 44100,
            file_size_bytes: size,
            file_path: path.into(),
            book_fingerprint: fp.into(),
        }
    }

    #[test]
    fn server_id_persists_and_library_version_tracks_real_changes() {
        let path = temp_db_path("meta");
        let db = Database::open(&path, 2048, 0).unwrap();
        let sid1 = db.server_id();
        assert!(!sid1.is_empty());
        assert_eq!(db.library_version(), 1);

        let scanned = vec![ScannedFile {
            path: "/tmp/nonexistent-a.m4b".into(),
            format: "m4b".into(),
            size_bytes: 1000,
            duration_sec: 3600,
            mtime_sec: 1700000000,
        }];
        let id = db
            .upsert_scanned_book_group(&sample_insert("/tmp/nonexistent-a.m4b", "fp-1", 1000), &scanned)
            .unwrap();
        assert_eq!(db.library_version(), 2);

        // Identical rescan does not bump library_version
        let id_again = db
            .upsert_scanned_book_group(&sample_insert("/tmp/nonexistent-a.m4b", "fp-1", 1000), &scanned)
            .unwrap();
        assert_eq!(id, id_again);
        assert_eq!(db.library_version(), 2);

        drop(db);
        let db2 = Database::open(&path, 2048, 0).unwrap();
        assert_eq!(db2.server_id(), sid1);
        assert_eq!(db2.library_version(), 2);
        let _ = std::fs::remove_file(path);
    }

    #[test]
    fn fingerprint_reconciles_book_id_across_move_without_stealing_live_copy() {
        let db_path = temp_db_path("move");
        let db = Database::open(&db_path, 2048, 0).unwrap();

        let missing_old = std::env::temp_dir().join(format!("kestrel-missing-{}.m4b", Uuid::new_v4()));
        let moved_new = std::env::temp_dir().join(format!("kestrel-moved-{}.m4b", Uuid::new_v4()));
        std::fs::write(&moved_new, b"moved-audio").unwrap();

        let id1 = db
            .upsert_scanned_book_group(
                &sample_insert(missing_old.to_str().unwrap(), "same-fp", 11),
                &[ScannedFile {
                    path: missing_old.to_str().unwrap().into(),
                    format: "m4b".into(),
                    size_bytes: 11,
                    duration_sec: 60,
                    mtime_sec: 100,
                }],
            )
            .unwrap();

        // Since missing_old no longer exists on disk, moved_new reuses id1.
        let id2 = db
            .upsert_scanned_book_group(
                &sample_insert(moved_new.to_str().unwrap(), "same-fp", 11),
                &[ScannedFile {
                    path: moved_new.to_str().unwrap().into(),
                    format: "m4b".into(),
                    size_bytes: 11,
                    duration_sec: 60,
                    mtime_sec: 100,
                }],
            )
            .unwrap();
        assert_eq!(id1, id2);
        assert_eq!(
            db.get_book(&id1).unwrap().unwrap().content_etag.as_deref(),
            Some(format!("{id1}-0-11-100").as_str())
        );

        // If moved_new STILL exists on disk, a separate copy path gets a fresh UUID.
        let copy_path = std::env::temp_dir().join(format!("kestrel-copy-{}.m4b", Uuid::new_v4()));
        let id3 = db
            .upsert_scanned_book_group(
                &sample_insert(copy_path.to_str().unwrap(), "same-fp", 11),
                &[ScannedFile {
                    path: copy_path.to_str().unwrap().into(),
                    format: "m4b".into(),
                    size_bytes: 11,
                    duration_sec: 60,
                    mtime_sec: 100,
                }],
            )
            .unwrap();
        assert_ne!(id1, id3);

        let _ = std::fs::remove_file(moved_new);
        let _ = std::fs::remove_file(db_path);
    }
}
