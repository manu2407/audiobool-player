use std::collections::BTreeMap;

use rusqlite::{params, Connection, OptionalExtension};

use crate::models::{DatabaseError, ScanState};
use crate::{now_ms, Database};

impl Database {
    /// Saves the selected library folder and its scan timestamp.
    pub fn set_scan_state(&mut self, state: &ScanState) -> Result<(), DatabaseError> {
        set_scan_state_conn(&self.connection, state)
    }

    /// Returns the selected library folder, if one has been saved.
    pub fn scan_state(&self) -> Result<Option<ScanState>, DatabaseError> {
        self.connection
            .query_row(
                "SELECT root_path, last_scan_at FROM library_scan_state WHERE id = 1",
                [],
                |row| {
                    Ok(ScanState {
                        root_path: row.get(0)?,
                        last_scan_at: row.get(1)?,
                    })
                },
            )
            .optional()
            .map_err(DatabaseError::from)
    }

    /// Sets one global settings value, upserting on conflict.
    pub fn set_setting(&mut self, key: &str, value: &str) -> Result<(), DatabaseError> {
        set_setting_conn(&self.connection, key, value)
    }

    /// Returns one global settings value, if set.
    pub fn setting(&self, key: &str) -> Result<Option<String>, DatabaseError> {
        self.connection
            .query_row(
                "SELECT value FROM settings WHERE key = ?1",
                params![key],
                |row| row.get(0),
            )
            .optional()
            .map_err(DatabaseError::from)
    }

    /// Returns every persisted key/value pair from `settings` in one SQLite query.
    pub fn all_settings(&self) -> Result<BTreeMap<String, String>, DatabaseError> {
        let mut statement = self
            .connection
            .prepare("SELECT key, value FROM settings ORDER BY key ASC")?;
        let mut rows = statement.query([])?;
        let mut map = BTreeMap::new();
        while let Some(row) = rows.next()? {
            map.insert(row.get::<_, String>(0)?, row.get::<_, String>(1)?);
        }
        Ok(map)
    }
}

/// Connection-level variant of [`Database::set_scan_state`].
pub(crate) fn set_scan_state_conn(
    connection: &Connection,
    state: &ScanState,
) -> Result<(), DatabaseError> {
    connection.execute(
        r#"
INSERT INTO library_scan_state (id, root_path, last_scan_at)
VALUES (1, ?1, ?2)
ON CONFLICT(id) DO UPDATE SET
    root_path = excluded.root_path,
    last_scan_at = excluded.last_scan_at
"#,
        params![state.root_path, state.last_scan_at],
    )?;
    Ok(())
}

/// Connection-level variant of [`Database::set_setting`].
pub(crate) fn set_setting_conn(
    connection: &Connection,
    key: &str,
    value: &str,
) -> Result<(), DatabaseError> {
    connection.execute(
        r#"
INSERT INTO settings (key, value, updated_at)
VALUES (?1, ?2, ?3)
ON CONFLICT(key) DO UPDATE SET
    value = excluded.value,
    updated_at = excluded.updated_at
"#,
        params![key, value, now_ms()],
    )?;
    Ok(())
}
