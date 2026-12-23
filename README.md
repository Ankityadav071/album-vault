# Album Vault — Prebuilt APKs

This orphan branch stores prebuilt APKs separately so `main` stays pure source code.

## Latest Build — v1.2.0 (`versionCode = 3`, Signed R8 Release)
- **File:** `AlbumVault-v1.2.0-release.apk` (3.0 MB, R8-shrunk & signed release!)
- **Built from:** `main` commit `144bf59`
- **APK SHA-256:** `a5e9166d0446153c93e02552a018fc0bcf6c573960a219b60648178b4489bd73`
- **Signer Cert SHA-256:** `46021c5ac71be94e2430c1e6ae6f0346da2f06c0cc3fe672f872e65a610f30af` (same key as v0.2.0 & v1.1.0 — updates cleanly in place!)
- **Tests:** 48/48 unit tests passing (0 failed, 0 skipped)

### What's New in v1.2.0
- Filtered `IS_PENDING = 0` (API 29+) and `IS_TRASHED = 0` (API 30+) in `DeviceMediaScanner` (with fallback for older OEM providers).
- Hardened `EncryptedChunkDataSource.open()` to close/zero any previous reader/DEK on re-open.
- Fixed `ThumbnailDecoder.calculateInSampleSize` so extreme aspect-ratio panoramas downsample cleanly without heap spikes.
- Added **custom album covers** (`Set as cover` / `ALBUM COVER` badge in Viewer Info dialog).
- Added subtle tabular `N / 16` counter pill under `PinDots` when typing 9–16 digits.
- Updated `README.md` for v1.2.0.

### Verified Permissions (`aapt2 dump permissions`)
- **Zero** `INTERNET`, `ACCESS_NETWORK_STATE`, `AD_ID`, `MANAGE_EXTERNAL_STORAGE`, `FOREGROUND_SERVICE`, or `POST_NOTIFICATIONS`
- `android:allowBackup="false"`
- `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_MEDIA_VISUAL_USER_SELECTED`
- `READ_EXTERNAL_STORAGE` (`maxSdkVersion=32`), `WRITE_EXTERNAL_STORAGE` (`maxSdkVersion=28`)
- `USE_BIOMETRIC`, `USE_FINGERPRINT`

## Previous Builds
- `AlbumVault-v1.1.0-release.apk` (3.0 MB, built from `420a3fc`, same signer key)
- `AlbumVault-v0.2.0-release.apk` (2.9 MB, built from `835512b`, same signer key)
- `AlbumVault-v0.1.0-debug.apk` (21 MB, built from `4b59f96`, debug key)
