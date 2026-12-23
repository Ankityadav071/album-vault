# Album Vault — Prebuilt APKs

This orphan branch stores prebuilt APKs separately so `main` stays pure source code.

## Latest Build — v0.2.0 (Apple Liquid Glass × Vercel UI + Signed R8 Release)
- **File:** `AlbumVault-v0.2.0-release.apk` (2.9 MB, R8-shrunk & signed release!)
- **Built from:** `main` commit `835512b`
- **APK SHA-256:** `21d8c087e16c632ac3c6d6198c352ddfeb9d999c6bf311b269245d234c4821f0`
- **Signer Cert SHA-256:** `46021c5ac71be94e2430c1e6ae6f0346da2f06c0cc3fe672f872e65a610f30af`
- **Tests:** 48/48 unit tests passing (0 failed, 0 skipped)

### Verified Permissions (`aapt2 dump permissions`)
- **Zero** `INTERNET`, `ACCESS_NETWORK_STATE`, `AD_ID`, `MANAGE_EXTERNAL_STORAGE`, `FOREGROUND_SERVICE`, or `POST_NOTIFICATIONS`
- `android:allowBackup="false"`
- `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_MEDIA_VISUAL_USER_SELECTED`
- `READ_EXTERNAL_STORAGE` (`maxSdkVersion=32`), `WRITE_EXTERNAL_STORAGE` (`maxSdkVersion=28`)
- `USE_BIOMETRIC`, `USE_FINGERPRINT`

## Previous Build — v0.1.0 (Debug)
- **File:** `AlbumVault-v0.1.0-debug.apk` (21 MB, built from `4b59f96`)
