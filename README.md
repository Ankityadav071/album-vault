# Album Vault

**Album Vault** (`com.personal.albumvault`) is an offline-only, zero-internet-permission Android photo and video vault built with Kotlin, Jetpack Compose, and Media3.

## Zero-Internet & Privacy Design

- **No network permissions:** The merged `AndroidManifest.xml` strictly forbids `INTERNET`, `ACCESS_NETWORK_STATE`, `AD_ID`, `MANAGE_EXTERNAL_STORAGE`, `FOREGROUND_SERVICE`, and `POST_NOTIFICATIONS`.
- **No network dependencies:** Media playback uses local `media3-exoplayer` and `media3-ui` only (no `media3-datasource-okhttp`, no HTTP clients, no telemetry or analytics SDKs).
- **Backup disabled:** `android:allowBackup="false"`, with both `backup_rules.xml` and `data_extraction_rules.xml` excluding all app data domains from cloud backup and device-to-device transfer.
- **Screen capture protection:** `MainActivity` sets `WindowManager.LayoutParams.FLAG_SECURE` to prevent screenshots and recents thumbnails.
- **Scoped storage only:** Declares only `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_MEDIA_VISUAL_USER_SELECTED`, and `READ_EXTERNAL_STORAGE` (with `android:maxSdkVersion="32"`).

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

**Back up your keystore and passwords safely** (e.g., encrypted password manager + offline backup). If you lose the keystore, Android will not allow installing future updates signed with a different key over the existing app installation.

Never commit `keystore.properties`, `*.jks`, or `*.keystore` files to version control.

## Configuring Release Signing

Option 1 — Create an untracked `keystore.properties` in the repository root based on `keystore.properties.example`:

```bash
cp keystore.properties.example keystore.properties
```

Option 2 — Provide environment variables at build time:

```bash
export KEYSTORE_PATH="$HOME/keys/album-vault-release.jks"
export KEYSTORE_PASSWORD="..."
export KEY_ALIAS="albumvault"
export KEY_PASSWORD="..."
```

## Building

Debug builds work without a release keystore (requires `local.properties` with `sdk.dir=<path-to-android-sdk>`):

```bash
gradle :app:assembleDebug :app:auditMergedManifest
```

Release build (with `keystore.properties` or signing environment variables configured):

```bash
gradle :app:assembleRelease
```

The APK outputs are written to:
- Debug: `app/build/outputs/apk/debug/app-debug.apk`
- Release: `app/build/outputs/apk/release/app-release.apk`

## Verifying Manifest & APK Permissions

Run the automated Gradle manifest audit task:

```bash
gradle :app:auditMergedManifest
```

This fails the build if any forbidden permission (`INTERNET`, `ACCESS_NETWORK_STATE`, `AD_ID`, `MANAGE_EXTERNAL_STORAGE`, `FOREGROUND_SERVICE`, `POST_NOTIFICATIONS`) appears in the merged manifest or if `android:allowBackup` is not `false`.

Double-check the final packaged APK permissions directly with `aapt2`:

```bash
$ANDROID_HOME/build-tools/35.0.0/aapt2 dump permissions app/build/outputs/apk/debug/app-debug.apk
```
