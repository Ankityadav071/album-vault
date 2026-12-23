# Album Vault — Prebuilt APKs

This orphan branch stores prebuilt APKs separately so `main` stays pure source code.

## Latest Build — v1.1.0 (`versionCode = 2`, Signed R8 Release)
- **File:** `AlbumVault-v1.1.0-release.apk` (3.0 MB, R8-shrunk & signed release!)
- **Built from:** `main` commit `420a3fc`
- **APK SHA-256:** `536893785d0620b0510c96175e5cc3077eebd4b8b45b87bfa760469a3e37e7d3`
- **Signer Cert SHA-256:** `46021c5ac71be94e2430c1e6ae6f0346da2f06c0cc3fe672f872e65a610f30af` (same key as v0.2.0 — updates cleanly in place!)
- **Tests:** 48/48 unit tests passing (0 failed, 0 skipped)

### What's New in v1.1.0
- Fixed storage/media permission flow: permanent-denial detection, 3-step App Settings guide, Android 14+ `PARTIAL` rescan on resume, refresh button on empty state, SDK-accurate copy.
- Bumped PIN limit from 12 → **16 digits** with adaptive `PinDots` sizing for narrow screens.
- Live 4-segment backup passphrase strength meter (`16+` chars recommended).
- New crystalline Liquid Glass adaptive launcher icon & pure OLED obsidian launch background.
- **Recently Hidden** horizontal preview strip & long-press album quick actions (`Open` / `Rename` / `Delete`) on Home.
- **Diagnostics & App** card in Settings: app version, photo/video counts, **Copy security audit report**, **Clear thumbnail RAM cache**, and 1-tap **Lock vault now**.

### Verified Permissions (`aapt2 dump permissions`)
- **Zero** `INTERNET`, `ACCESS_NETWORK_STATE`, `AD_ID`, `MANAGE_EXTERNAL_STORAGE`, `FOREGROUND_SERVICE`, or `POST_NOTIFICATIONS`
- `android:allowBackup="false"`
- `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_MEDIA_VISUAL_USER_SELECTED`
- `READ_EXTERNAL_STORAGE` (`maxSdkVersion=32`), `WRITE_EXTERNAL_STORAGE` (`maxSdkVersion=28`)
- `USE_BIOMETRIC`, `USE_FINGERPRINT`

## Previous Builds
- `AlbumVault-v0.2.0-release.apk` (2.9 MB, built from `835512b`, same signer key)
- `AlbumVault-v0.1.0-debug.apk` (21 MB, built from `4b59f96`, debug key)
