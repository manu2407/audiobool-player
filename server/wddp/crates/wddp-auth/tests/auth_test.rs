use scrypt::{scrypt, Params as ScryptParams};
use wddp_auth::*;
use wddp_storage::Database;

#[test]
fn test_argon2_hash_and_verify() {
    let password = "supersecretpassword123";
    let hash = AccountManager::hash_password_argon2(password).expect("hash password");
    assert!(hash.starts_with("$argon2"));
    assert!(AccountManager::verify_argon2(password, &hash));
    assert!(!AccountManager::verify_argon2("wrongpassword", &hash));
}

#[test]
fn test_legacy_scrypt_verification_and_upgrade() {
    let db = Database::open_in_memory().expect("open in-memory db");
    let accounts = AccountManager::new(db.clone());

    let password = "legacy_test_password";
    let salt = "a1b2c3d4e5f60718293a4b5c6d7e8f90";
    let salt_bytes = hex::decode(salt).unwrap();

    let params = ScryptParams::new(14, 8, 1, 32).unwrap();
    let mut output = [0u8; 32];
    scrypt(password.as_bytes(), &salt_bytes, &params, &mut output).unwrap();
    let scrypt_hash_hex = hex::encode(output);

    // Verify pure scrypt verification
    assert!(AccountManager::verify_legacy_scrypt(password, salt, &scrypt_hash_hex));
    assert!(!AccountManager::verify_legacy_scrypt("wrong", salt, &scrypt_hash_hex));

    // Manually insert user with scrypt hash directly into db
    let conn = db.conn();
    conn.execute(
        "INSERT INTO wddp_users (id, username, password_hash, salt, role, version, created_at, updated_at)
         VALUES ('u_leg', 'legacy_user', ?1, ?2, 'admin', 1, '2026-01-01T00:00:00Z', '2026-01-01T00:00:00Z')",
        rusqlite::params![scrypt_hash_hex, salt],
    ).unwrap();
    drop(conn);

    // Authenticate through AccountManager -> must succeed and upgrade to Argon2id
    let user = accounts.authenticate("legacy_user", password).expect("authenticate");
    assert_eq!(user.username, "legacy_user");

    // Inspect db: hash should now be Argon2id ($argon2...)
    let conn = db.conn();
    let new_hash: String = conn.query_row(
        "SELECT password_hash FROM wddp_users WHERE username = 'legacy_user'",
        [],
        |row| row.get(0),
    ).unwrap();
    assert!(new_hash.starts_with("$argon2"));
}

#[test]
fn test_session_signing_and_verification() {
    let sessions = SessionManager::generate_random_secret();
    let cookie = sessions.create_session_cookie("usr_123", 1, 30);

    let verified = sessions.verify_session_cookie(&cookie);
    assert_eq!(verified, Some(("usr_123".to_string(), 1)));

    // Tampered cookie fails
    let tampered = format!("{}x", cookie);
    assert_eq!(sessions.verify_session_cookie(&tampered), None);

    // Visitor token
    let visitor_token = sessions.create_visitor_token();
    let v_id = sessions.verify_visitor_token(&visitor_token);
    assert!(v_id.is_some());
    assert!(v_id.unwrap().starts_with("v_"));
}

#[test]
fn test_api_keys() {
    let db = Database::open_in_memory().expect("open db");
    let accounts = AccountManager::new(db.clone());
    let keys = ApiKeyManager::new(db);

    let user = accounts.add_user("testuser", "securepass123", "user").expect("add user");
    let raw_key = keys.create_key(&user.id, "my app").expect("create key");

    assert!(raw_key.starts_with("wddp_key_"));

    let validated_user_id = keys.validate_key(&raw_key);
    assert_eq!(validated_user_id, Some(user.id));

    let invalid = keys.validate_key("wddp_key_wrong");
    assert_eq!(invalid, None);
}
