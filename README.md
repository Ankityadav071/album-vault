# Album Vault — Prebuilt APKs

This orphan branch stores prebuilt APKs separately so `main` stays pure source code.

## Latest Build
- **File:** `AlbumVault-v0.1.0-debug.apk` (21 MB)
- **Built from:** `main` commit `4b59f96`
- **SHA-256:** `018afdc17c6d28ef8f4d8b8412cd00e6dd89299d87b41afbf53b29c80889f877`
- **Variant:** Debug (signed with a temporary debug keystore for testing)

### Verified Permissions (`aapt2 dump permissions`)
- **Zero** `INTERNET`, `ACCESS_NETWORK_STATE`, `AD_ID`, `MANAGE_EXTERNAL_STORAGE`, `FOREGROUND_SERVICE`, or `POST_NOTIFICATIONS`
- `android:allowBackup="false"`
- `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_MEDIA_VISUAL_USER_SELECTED`
- `READ_EXTERNAL_STORAGE` (`maxSdkVersion=32`), `WRITE_EXTERNAL_STORAGE` (`maxSdkVersion=28`)
- `USE_BIOMETRIC`, `USE_FINGERPRINT`

### Important Note
This is a **debug/test APK**. Before hiding irreplaceable albums, either export regular `.vaultbackup` backups or build & sign a release APK with your own `.jks` keystore (see `main/README.md`).
