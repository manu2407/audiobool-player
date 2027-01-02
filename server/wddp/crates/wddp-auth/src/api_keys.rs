use chrono::Utc;
use rusqlite::params;
use sha2::{Digest, Sha256};
use subtle::ConstantTimeEq;
use uuid::Uuid;
use wddp_protocol::ApiKeyRecord;
use wddp_storage::Database;

#[derive(Clone)]
pub struct ApiKeyManager {
    db: Database,
}

impl ApiKeyManager {
    pub fn new(db: Database) -> Self {
        Self { db }
    }

    pub fn hash_key(key: &str) -> String {
        let mut hasher = Sha256::new();
        hasher.update(key.trim().as_bytes());
        hex::encode(hasher.finalize())
    }

    /// Generates a new API key, stores its SHA-256 hash in SQLite, and returns the raw key.
    pub fn create_key(&self, user_id: &str, label: &str) -> Result<String, rusqlite::Error> {
        let (_id, raw_key) = self.create_key_record(user_id, label)?;
        Ok(raw_key)
    }

    /// Generates a new API key, stores its SHA-256 hash, and returns (key_id, raw_key).
    pub fn create_key_record(&self, user_id: &str, label: &str) -> Result<(String, String), rusqlite::Error> {
        let raw_key = format!("wddp_key_{}", Uuid::new_v4().simple());
        let hash = Self::hash_key(&raw_key);
        let id = format!("key_{}", Uuid::new_v4().simple());
        let now = Utc::now().to_rfc3339();

        let conn = self.db.conn();
        conn.execute(
            "INSERT INTO wddp_api_keys (id, key_hash, user_id, label, created_at)
             VALUES (?1, ?2, ?3, ?4, ?5)",
            params![id, hash, user_id, label, now],
        )?;

        Ok((id, raw_key))
    }

    /// Lists all registered API key records (without revealing key hashes).
    pub fn list_keys(&self) -> Result<Vec<ApiKeyRecord>, rusqlite::Error> {
        let conn = self.db.conn();
        let mut stmt = conn.prepare(
            "SELECT id, user_id, label, created_at FROM wddp_api_keys ORDER BY created_at DESC",
        )?;
        let rows = stmt.query_map([], |row| {
            Ok(ApiKeyRecord {
                id: row.get(0)?,
                user_id: row.get(1)?,
                label: row.get(2)?,
                created_at: row.get(3)?,
            })
        })?;
        let mut list = Vec::new();
        for r in rows {
            list.push(r?);
        }
        Ok(list)
    }

    /// Revokes (deletes) an API key by its record ID.
    pub fn revoke_key(&self, id: &str) -> Result<bool, rusqlite::Error> {
        let conn = self.db.conn();
        let affected = conn.execute("DELETE FROM wddp_api_keys WHERE id = ?1", params![id])?;
        Ok(affected > 0)
    }

    /// Validates an inbound API key against stored hashes using constant-time comparison.
    pub fn validate_key(&self, provided_key: &str) -> Option<String> {
        let provided_hash = Self::hash_key(provided_key);
        let conn = self.db.conn();
        let mut stmt = conn
            .prepare("SELECT key_hash, user_id FROM wddp_api_keys")
            .ok()?;

        let mut rows = stmt.query([]).ok()?;
        while let Ok(Some(row)) = rows.next() {
            let stored_hash: String = row.get(0).ok()?;
            let user_id: String = row.get(1).ok()?;

            let p_bytes = hex::decode(&provided_hash).ok()?;
            let s_bytes = hex::decode(&stored_hash).ok()?;

            if p_bytes.ct_eq(&s_bytes).into() {
                return Some(user_id);
            }
        }

        None
    }
}
