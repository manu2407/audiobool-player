use hmac::{Hmac, Mac};
use sha2::Sha256;
use subtle::ConstantTimeEq;
use uuid::Uuid;

type HmacSha256 = Hmac<Sha256>;

#[derive(Clone)]
pub struct SessionManager {
    secret: Vec<u8>,
}

impl SessionManager {
    pub fn new(secret_bytes: Vec<u8>) -> Self {
        Self {
            secret: secret_bytes,
        }
    }

    pub fn generate_random_secret() -> Self {
        let secret = Uuid::new_v4().as_bytes().to_vec();
        Self { secret }
    }

    fn hmac(&self, data: &str) -> String {
        let mut mac = HmacSha256::new_from_slice(&self.secret).expect("HMAC can take key of any size");
        mac.update(data.as_bytes());
        let result = mac.finalize().into_bytes();
        hex::encode(result)
    }

    /// Creates a signed session cookie value: "user_id.version.expiry_timestamp.hmac"
    pub fn create_session_cookie(&self, user_id: &str, version: u32, duration_days: i64) -> String {
        let exp = chrono::Utc::now().timestamp() + (duration_days * 86400);
        let body = format!("{}.{}.{}", user_id, version, exp);
        let sig = self.hmac(&body);
        format!("{}.{}", body, sig)
    }

    /// Verifies session cookie and extracts (user_id, version).
    pub fn verify_session_cookie(&self, cookie: &str) -> Option<(String, u32)> {
        let parts: Vec<&str> = cookie.split('.').collect();
        if parts.len() != 4 {
            return None;
        }

        let user_id = parts[0];
        let version: u32 = parts[1].parse().ok()?;
        let exp: i64 = parts[2].parse().ok()?;
        let sig = parts[3];

        if exp < chrono::Utc::now().timestamp() {
            return None;
        }

        let body = format!("{}.{}.{}", user_id, version, exp);
        let expected_sig = self.hmac(&body);

        let sig_bytes = hex::decode(sig).ok()?;
        let expected_bytes = hex::decode(expected_sig).ok()?;

        if sig_bytes.ct_eq(&expected_bytes).into() {
            Some((user_id.to_string(), version))
        } else {
            None
        }
    }

    /// Creates a signed visitor token: "visitor_id.hmac"
    pub fn create_visitor_token(&self) -> String {
        let id = format!("v_{}", Uuid::new_v4().simple());
        let sig = self.hmac(&id);
        format!("{}.{}", id, sig)
    }

    /// Verifies a visitor token.
    pub fn verify_visitor_token(&self, token: &str) -> Option<String> {
        let parts: Vec<&str> = token.split('.').collect();
        if parts.len() != 2 {
            return None;
        }
        let id = parts[0];
        let sig = parts[1];
        let expected_sig = self.hmac(id);

        let sig_bytes = hex::decode(sig).ok()?;
        let expected_bytes = hex::decode(expected_sig).ok()?;

        if sig_bytes.ct_eq(&expected_bytes).into() {
            Some(id.to_string())
        } else {
            None
        }
    }
}
