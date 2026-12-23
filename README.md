# Album Vault

**Album Vault** (`com.personal.albumvault`, **v1.2.0**) is an offline-only, zero-internet-permission Android photo and video vault built with Kotlin, Jetpack Compose, and Media3. Designed with an **Apple Liquid Glass × Vercel OLED** interface, minimal dependencies, and standard JCA cryptography you can inspect yourself.

## Prebuilt APK

Prebuilt signed release APKs live on the separate [`apk-builds`](../../tree/apk-builds) orphan branch (keeping `main` pure source code):
- **Latest:** `AlbumVault-v1.2.0-release.apk` (`versionCode = 3`, R8-shrunk & signed release)

## Features

- **Real encryption at rest:**
  - Daily numeric PIN (**4–16 digits**) with `PBKDF2WithHmacSHA256` (210,000 iterations), escalating 5-fail lockout resistant to backward clock jumps, and optional Class 3 `BIOMETRIC_STRONG` unlock.
  - Single-object `AES-256-GCM` (`VLTG`) for photos, thumbnails, and the atomic encrypted index (with `index.bin.prev` crash-recovery fallback).
  - **64 KB chunked AEAD streaming (`VLTV`)** for videos and large photos (> 10 MB) streamed straight through Media3 ExoPlayer with zero temp files or `cacheDir` writes.
- **Hide & restore whole device albums:**
  - Scoped `MediaStore` album picker (filters out `IS_PENDING` and `IS_TRASHED` items on API 29+/30+) with free-space sub-batching, post-write verification before prompting Android deletion, and persisted `pendingDeletes` across auto-lock.
  - Smart permission handling for Android 8–16 (detects permanent denial, shows step-by-step Settings instructions, rescans on Android 14+ limited-access changes).
  - **Unhide** restores items back to their original device folder and timestamps (`IS_PENDING` safe).
- **Offline `.vaultbackup` archives:**
  - Export and overwrite-only restore protected by a **separate strong passphrase** (min 10 chars, 16+ recommended, live strength meter), per-entry SHA-256 verification, atomic staged swap, and automatic stripping of stale source-device `pendingDeletes`.
- **Organization & health:**
  - Apple Liquid Glass × Vercel OLED UI with adaptive launcher icon, **Recently Hidden** preview strip, live search, sort (`Newest` / `Oldest` / `Name` / `Largest`), **Favorites**, custom **Album Covers**, long-press album quick actions, custom floating glass video controls, **Storage & Integrity Check** (with orphan cleanup), and **copyable security audit report**.

## Zero-Internet & Privacy Guarantees

- **Zero network permissions:** Automated Gradle audits (`auditMergedManifest` and `auditMergedReleaseManifest`) fail the build if `INTERNET`, `ACCESS_NETWORK_STATE`, `AD_ID`, `MANAGE_EXTERNAL_STORAGE`, `FOREGROUND_SERVICE`, or `POST_NOTIFICATIONS` appear in either merged manifest or if `android:allowBackup` is not `false`.
- **No network dependencies:** Media playback uses local `media3-exoplayer` and `media3-ui` only (no `media3-datasource-okhttp`, no HTTP clients, no telemetry, no analytics, no ads).
- **Backups disabled:** `android:allowBackup="false"`, with `backup_rules.xml` and `data_extraction_rules.xml` excluding all data domains from cloud backup and device-to-device transfer.
- **Screen protection:** `MainActivity` enables `WindowManager.LayoutParams.FLAG_SECURE` to block screenshots, screen recording, and recents previews.
- **Exact APK permissions:**
  - `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_MEDIA_VISUAL_USER_SELECTED`
  - `READ_EXTERNAL_STORAGE` (`maxSdkVersion="32"`)
  - `WRITE_EXTERNAL_STORAGE` (`maxSdkVersion="28"`, for Android 8–9 Unhide/delete only)
  - `USE_BIOMETRIC`, `USE_FINGERPRINT`

## Generating & Backing Up a Release Keystore

Generate a personal release keystore outside the repository using `keytool`:

```bash
keytool -genkeypair -v \
  -keystore "$HOME/keys/album-vault-release.jks" \
  -storetype JKS \
  -keyalg RSA \
  -keysize 4096 \
  -validity 10000 \
  -alias albumvault
```

**Back up your keystore and passwords safely** — Android only lets you update an installed app when the new APK is signed with the same key. Never commit `keystore.properties`, `*.jks`, or `*.keystore` files.

## Configuring Release Signing & Building

Copy `keystore.properties.example` to untracked `keystore.properties` (or pass `KEYSTORE_PATH`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD` env vars):

```bash
gradle :app:testDebugUnitTest :app:assembleDebug :app:auditMergedManifest
gradle :app:assembleRelease :app:auditMergedReleaseManifest
```

Verify final APK permissions directly with `aapt2`:

```bash
$ANDROID_HOME/build-tools/35.0.0/aapt2 dump permissions app/build/outputs/apk/release/app-release.apk
```
