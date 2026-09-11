# RELEASE SIGNING — com.book.player

> **This file is safe to commit (no secrets). Secrets are in `release.jks` + `keystore.properties` which are gitignored. Back those two files up now.**

## What was generated (2026-09-02, Unknown)
- **Keystore:** `apps/android/release.jks` (JKS, 3.9 KB) — **DO NOT LOSE**
- **Alias:** `bookplayer` — RSA 4096, `SHA384withRSA`, valid 10,000 days (until **2054-01-18**)
- **Owner:** `CN=Book Player, OU=Book Player, O=Manu Chaturvedi, L=Unknown, ST=Unknown, C=IN`
- **SHA1:** `14:5E:BE:EC:4F:BC:02:64:F6:D0:93:D4:40:12:5C:CA:F5:FE:2C:B1`
- **SHA256:** `EF:6E:A1:47:31:57:C4:62:B0:7D:FC:A9:49:64:69:86:6A:F2:6C:E5:4C:C0:E7:63:4A:F4:11:D5:C3:86:89:40`
- **Passwords:** in `apps/android/keystore.properties` (`storePassword` / `keyPassword`) — 20-char random each

```
storeFile=release.jks
storePassword=<20-char>   # see keystore.properties / KEYS_TMP.md
keyAlias=bookplayer
keyPassword=<20-char>     # see keystore.properties / KEYS_TMP.md
```

## Why this key is forever
- `packageName + signature` = app identity. New key = Play/phone rejects update → users must uninstall and lose `bookplayer.sqlite`.
- Play App Signing will hold the *app signing key* after you opt in; you only hold the *upload key* (same file). Lose upload key → reset via Play Console in 1-2 days.

## How to safeguard
1. Copy 2 files to Drive `BookPlayer/keys/` (Restricted) + password manager + offline USB.
2. Verify: `keytool -list -v -keystore release.jks -storepass <storePassword>` matches SHA256 above.
3. Never commit `*.jks`/`keystore.properties`/`KEYS_TMP.md` to git.

## How builds use it
- `app/build.gradle.kts:14` reads `keystore.properties` → `signingConfigs.release`. If file exists, `release` build is signed with it.
- Check: `keytool -list -v -keystore apps/android/release.jks -storepass <storePassword>`

## Next — build signed beta
```bash
cd apps/android
./gradlew :app:assembleRelease
ls -lh app/build/outputs/apk/release/app-release.apk
```
