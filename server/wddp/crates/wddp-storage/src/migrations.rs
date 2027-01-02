use rusqlite::Connection;

pub fn run_migrations(conn: &Connection) -> Result<(), rusqlite::Error> {
    conn.execute_batch(
        "CREATE TABLE IF NOT EXISTS wddp_settings (
            key TEXT PRIMARY KEY,
            value_json TEXT NOT NULL,
            updated_at TEXT NOT NULL
        );

        CREATE TABLE IF NOT EXISTS wddp_library (
            id TEXT PRIMARY KEY,
            metadata_json TEXT NOT NULL,
            reading_status TEXT NOT NULL,
            user_notes TEXT NOT NULL DEFAULT '',
            rating INTEGER,
            created_at TEXT NOT NULL,
            updated_at TEXT NOT NULL
        );

        CREATE TABLE IF NOT EXISTS wddp_users (
            id TEXT PRIMARY KEY,
            username TEXT UNIQUE NOT NULL,
            password_hash TEXT NOT NULL,
            salt TEXT NOT NULL,
            role TEXT NOT NULL DEFAULT 'user',
            version INTEGER NOT NULL DEFAULT 1,
            created_at TEXT NOT NULL,
            updated_at TEXT NOT NULL
        );

        CREATE TABLE IF NOT EXISTS wddp_api_keys (
            id TEXT PRIMARY KEY,
            key_hash TEXT UNIQUE NOT NULL,
            user_id TEXT NOT NULL DEFAULT 'admin',
            label TEXT NOT NULL,
            created_at TEXT NOT NULL
        );

        CREATE INDEX IF NOT EXISTS idx_library_status ON wddp_library(reading_status);
        CREATE INDEX IF NOT EXISTS idx_users_username ON wddp_users(username);
        CREATE INDEX IF NOT EXISTS idx_api_keys_hash ON wddp_api_keys(key_hash);

        INSERT OR IGNORE INTO wddp_users (id, username, password_hash, salt, role, version, created_at, updated_at)
        VALUES ('admin', 'admin', '', '', 'admin', 1, datetime('now'), datetime('now'));",
    )?;

    Ok(())
}
