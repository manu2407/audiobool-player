use crate::sqlite::{Database, StorageError};
use chrono::Utc;
use rusqlite::params;
use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct WddpSettings {
    pub access_mode: String, // "private", "family", "public"
    pub user_agent_mode: String, // "wddp" or "browser"
    pub enabled_sources: Vec<String>,
    pub disabled_sources: Vec<String>,
    pub slum_enabled: bool,
    pub search_view: String, // "shelf" or "list"
}

impl Default for WddpSettings {
    fn default() -> Self {
        Self {
            access_mode: "private".to_string(),
            user_agent_mode: "wddp".to_string(),
            enabled_sources: vec![
                "libgen".to_string(),
                "annas".to_string(),
                "archive".to_string(),
                "gutenberg".to_string(),
                "audiobookbay".to_string(),
                "librivox".to_string(),
                "audiobooksbee".to_string(),
                "openstax".to_string(),
                "libretexts".to_string(),
                "royallib".to_string(),
                "memoryoftheworld".to_string(),
            ],
            disabled_sources: vec![
                "zlibrary".to_string(),
                "mobilism".to_string(),
            ],
            slum_enabled: true,
            search_view: "shelf".to_string(),
        }
    }
}

#[derive(Clone)]
pub struct SettingsStore {
    db: Database,
}

impl SettingsStore {
    pub fn new(db: Database) -> Self {
        Self { db }
    }

    pub fn get_settings(&self) -> Result<WddpSettings, StorageError> {
        let json_opt = {
            let conn = self.db.conn();
            let mut stmt = conn.prepare("SELECT value_json FROM wddp_settings WHERE key = 'app_settings'")?;
            let mut rows = stmt.query_map([], |row| row.get::<_, String>(0))?;
            match rows.next() {
                Some(res) => Some(res?),
                None => None,
            }
        };

        if let Some(json_str) = json_opt {
            let settings: WddpSettings = serde_json::from_str(&json_str)?;
            Ok(settings)
        } else {
            let defaults = WddpSettings::default();
            self.save_settings(&defaults)?;
            Ok(defaults)
        }
    }

    pub fn save_settings(&self, settings: &WddpSettings) -> Result<(), StorageError> {
        let json_str = serde_json::to_string(settings)?;
        let now = Utc::now().to_rfc3339();
        let conn = self.db.conn();
        conn.execute(
            "INSERT INTO wddp_settings (key, value_json, updated_at)
             VALUES ('app_settings', ?1, ?2)
             ON CONFLICT(key) DO UPDATE SET value_json = excluded.value_json, updated_at = excluded.updated_at",
            params![json_str, now],
        )?;
        Ok(())
    }
}
