use argon2::{
    password_hash::{rand_core::OsRng, PasswordHash, PasswordHasher, PasswordVerifier, SaltString},
    Argon2,
};
use chrono::Utc;
use rusqlite::params;
use scrypt::{scrypt, Params as ScryptParams};
use subtle::ConstantTimeEq;
use thiserror::Error;
use uuid::Uuid;
use wddp_storage::Database;

#[derive(Debug, Error)]
pub enum AuthError {
    #[error("Database error: {0}")]
    Database(#[from] rusqlite::Error),
    #[error("User not found")]
    UserNotFound,
    #[error("Invalid password or username")]
    InvalidCredentials,
    #[error("Username already taken")]
    UsernameTaken,
    #[error("Password too short (minimum 8 characters)")]
    PasswordTooShort,
    #[error("Cryptographic error: {0}")]
    Crypto(String),
}

#[derive(Debug, Clone, PartialEq)]
pub struct UserRecord {
    pub id: String,
    pub username: String,
    pub role: String,
    pub version: u32,
    pub created_at: chrono::DateTime<Utc>,
    pub updated_at: chrono::DateTime<Utc>,
}

#[derive(Clone)]
pub struct AccountManager {
    db: Database,
}

impl AccountManager {
    pub fn new(db: Database) -> Self {
        Self { db }
    }

    /// Verifies password against legacy Node scrypt hash:
    /// crypto.scryptSync(password, salt, 32).toString('hex')
    pub fn verify_legacy_scrypt(password: &str, salt_hex: &str, stored_hash_hex: &str) -> bool {
        let salt_bytes = match hex::decode(salt_hex) {
            Ok(b) => b,
            Err(_) => return false,
        };
        let expected_hash = match hex::decode(stored_hash_hex) {
            Ok(b) => b,
            Err(_) => return false,
        };

        // Node.js defaults: N=16384 (1<<14), r=8, p=1, key_len=32
        let params = match ScryptParams::new(14, 8, 1, 32) {
            Ok(p) => p,
            Err(_) => return false,
        };

        let mut output = [0u8; 32];
        if scrypt(password.as_bytes(), &salt_bytes, &params, &mut output).is_err() {
            return false;
        }

        output.ct_eq(&expected_hash).into()
    }

    /// Hashes a password using Argon2id.
    pub fn hash_password_argon2(password: &str) -> Result<String, AuthError> {
        let salt = SaltString::generate(&mut OsRng);
        let argon2 = Argon2::default();
        let password_hash = argon2
            .hash_password(password.as_bytes(), &salt)
            .map_err(|e| AuthError::Crypto(e.to_string()))?
            .to_string();
        Ok(password_hash)
    }

    /// Verifies password using Argon2id.
    pub fn verify_argon2(password: &str, hash_str: &str) -> bool {
        let parsed_hash = match PasswordHash::new(hash_str) {
            Ok(h) => h,
            Err(_) => return false,
        };
        Argon2::default()
            .verify_password(password.as_bytes(), &parsed_hash)
            .is_ok()
    }

    /// Adds a new user with Argon2id hashed password.
    pub fn add_user(&self, username: &str, password: &str, role: &str) -> Result<UserRecord, AuthError> {
        let name = username.trim();
        if name.is_empty() {
            return Err(AuthError::InvalidCredentials);
        }
        if password.len() < 8 {
            return Err(AuthError::PasswordTooShort);
        }

        let hash = Self::hash_password_argon2(password)?;
        let id = format!("wddp_usr_{}", Uuid::new_v4().simple());
        let now = Utc::now();
        let conn = self.db.conn();

        let res = conn.execute(
            "INSERT INTO wddp_users (id, username, password_hash, salt, role, version, created_at, updated_at)
             VALUES (?1, ?2, ?3, '', ?4, 1, ?5, ?6)",
            params![
                id,
                name,
                hash,
                role,
                now.to_rfc3339(),
                now.to_rfc3339(),
            ],
        );

        match res {
            Ok(_) => Ok(UserRecord {
                id,
                username: name.to_string(),
                role: role.to_string(),
                version: 1,
                created_at: now,
                updated_at: now,
            }),
            Err(rusqlite::Error::SqliteFailure(err, _)) if err.code == rusqlite::ErrorCode::ConstraintViolation => {
                Err(AuthError::UsernameTaken)
            }
            Err(e) => Err(AuthError::Database(e)),
        }
    }

    /// Authenticates a user. If password matches legacy scrypt hash, automatically upgrades to Argon2id.
    pub fn authenticate(&self, username: &str, password: &str) -> Result<UserRecord, AuthError> {
        let conn = self.db.conn();
        let mut stmt = conn.prepare(
            "SELECT id, username, password_hash, salt, role, version, created_at, updated_at
             FROM wddp_users WHERE LOWER(username) = LOWER(?1)",
        )?;

        let mut rows = stmt.query(params![username.trim()])?;
        if let Some(row) = rows.next()? {
            let id: String = row.get(0)?;
            let uname: String = row.get(1)?;
            let stored_hash: String = row.get(2)?;
            let salt: String = row.get(3)?;
            let role: String = row.get(4)?;
            let version: u32 = row.get(5)?;
            let created_str: String = row.get(6)?;
            let updated_str: String = row.get(7)?;

            let is_argon2 = stored_hash.starts_with("$argon2");
            let password_valid = if is_argon2 {
                Self::verify_argon2(password, &stored_hash)
            } else {
                Self::verify_legacy_scrypt(password, &salt, &stored_hash)
            };

            if !password_valid {
                return Err(AuthError::InvalidCredentials);
            }

            // Automatic upgrade from legacy scrypt to Argon2id
            if !is_argon2 {
                if let Ok(new_hash) = Self::hash_password_argon2(password) {
                    let _ = conn.execute(
                        "UPDATE wddp_users SET password_hash = ?1, salt = '', updated_at = ?2 WHERE id = ?3",
                        params![new_hash, Utc::now().to_rfc3339(), id],
                    );
                }
            }

            let created_at = chrono::DateTime::parse_from_rfc3339(&created_str)
                .map(|dt| dt.with_timezone(&Utc))
                .unwrap_or_else(|_| Utc::now());
            let updated_at = chrono::DateTime::parse_from_rfc3339(&updated_str)
                .map(|dt| dt.with_timezone(&Utc))
                .unwrap_or_else(|_| Utc::now());

            Ok(UserRecord {
                id,
                username: uname,
                role,
                version,
                created_at,
                updated_at,
            })
        } else {
            Err(AuthError::InvalidCredentials)
        }
    }

    pub fn has_admin(&self) -> bool {
        let conn = self.db.conn();
        let count: i64 = conn
            .query_row(
                "SELECT COUNT(*) FROM wddp_users WHERE role = 'admin'",
                [],
                |row| row.get(0),
            )
            .unwrap_or(0);
        count > 0
    }
}
