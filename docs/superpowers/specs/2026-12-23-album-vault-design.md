# Album Vault — Design Document

**Status:** Approved
**Date:** 2026-12-23
**Repository:** `Ankityadav071/album-vault` (private GitHub repo; `ReviewMyX` has been detached and will not be touched)
**Local Path:** `/home/antigravity/Ankityadav071/album-vault`

---

## 1. Intent & Why

Build a personal Android app that **completely hides photo and video albums from the device** (Gallery, Google Photos, file managers, and other apps) and stores them encrypted inside the app behind a passcode.

The user wants to build their own app because they **do not trust existing hiding apps** (ads, telemetry, hidden network access, unclear encryption, cloud syncing). Trustworthiness and inspectability are first-class requirements: minimal dependencies, zero network access, verifiable manifest permissions, and straightforward standard cryptography.

---

## 2. Goals, Non-Goals & Anti-Goals

### Goals
- Import individual photos/videos **or entire device albums** into named vault albums.
- Encrypt all media files, thumbnails, and album metadata on disk inside the app's private internal storage (`context.filesDir`) using random UUID filenames so names, extensions, types, and contents are never exposed (note: exact file counts and approximate sizes remain visible to someone with root/forensic access to `filesDir`; a padded virtual container is a non-goal for v1).
- Play and scrub large videos smoothly directly from encrypted storage **without ever writing unencrypted copies or temp files to disk**.
- Remove originals from the device gallery *only after* encrypted copies are written and verified, using Android's system deletion confirmation prompt.
- Protect access behind a plain **passcode lock screen** (with optional hardware-backed biometric unlock).
- Provide **Unhide / Restore to Gallery** so items can always be taken back out cleanly — restoring back to their original device folder and timestamps whenever saved.
- Provide **offline encrypted backup & restore** (single `.vaultbackup` file saved wherever the user chooses via Android's Storage Access Framework) so uninstalling or switching phones doesn't have to mean data loss.
- Guarantee **zero network access** (no `INTERNET` permission in the merged APK manifest) and **no cloud auto-backup** (`android:allowBackup="false"`).

### Non-Goals
- No cloud sync, accounts, login, sharing links, or web companion.
- No iOS or desktop version.
- No stealth/disguise mode (no fake calculator icon, decoy vault, or hidden dialer code) — the user chose a plain locked vault.
- No photo/video editing, filters, face recognition, or AI tagging.
- No recovery backdoor or "forgot passcode" reset service.

### Anti-Goals (failures even if the app technically works)
- Any `INTERNET`, `ACCESS_NETWORK_STATE`, or ad/analytics permission sneaking into the merged `AndroidManifest.xml` (including via transitive dependencies).
- Any decrypted photo, thumbnail, video segment, or filename ever written to shared storage, app `cacheDir`, or logs.
- Deleting an original photo/video before its encrypted copy is fully flushed and verified.
- Locking the user out mid-import or during Android's own picker/delete system dialog.
- Silently uploading vault data via Android Auto Backup / device-to-device transfer.
- Homegrown crypto primitives or unauthenticated encryption (e.g., raw AES-ECB or unauthenticated CTR).

---

## 3. Constraints

- **Device / Platform:** Android only. Preinstalled build environment on this VM has Java 21, Gradle, Android SDK platforms 34/35/36, and build-tools 33.0.2/34.0.0/35.0.0.
- **Target / Min SDK (our call):** `compileSdk = 36`, `targetSdk = 35`, `minSdk = 26` (Android 8.0). Delete confirmation uses `MediaStore.createDeleteRequest` on API 30+, `RecoverableSecurityException` fallback on API 29, and legacy delete after storage permission on API 26–28.
- **Uninstall behavior:** Because files live in app-private storage (`filesDir`), uninstalling the app or clearing app storage permanently deletes all vault contents. The app must warn about this during setup and offer encrypted backup export.
- **Passcode loss:** With zero-knowledge encryption, forgetting the passcode means vault contents cannot be recovered.
- **Cloud copies outside the device:** Removing local originals via `MediaStore` removes them from the phone's gallery/storage, not from third-party clouds (e.g., Google Photos cloud backup) if they were already uploaded before hiding. The UI should gently note this once during import.

---

## 4. Approaches Considered

| Approach | Summary | Tradeoffs |
|---|---|---|
| **1. Native Android (Kotlin + Jetpack Compose + Media3/ExoPlayer)** *(Chosen)* | Direct Kotlin app using Android's `javax.crypto` (AES-256-GCM), Android Keystore (for optional biometrics), and Media3 ExoPlayer with a custom seekable `DataSource` reading directly from chunked encrypted files. | Tiny dependency tree, small APK, easiest to audit for zero network/tracking, best control over `MediaStore` deletion and zero-temp-file video playback. Tradeoff: Android-only. |
| **2. Flutter (Dart + native plugins)** | Cross-platform UI with third-party Flutter packages for crypto, media picking, and video playback. | Easier to port to iOS later, but large dependency tree to trust, much bigger APK, and still requires custom native Kotlin for true zero-temp-file encrypted video streaming and `MediaStore` deletion requests. |

**Why chosen:** The user selected Approach 1 because the whole motivation is trust and personal use on Android — fewer dependencies, verifiable permissions, and clean native control over storage and video streaming.

---

## 5. Architecture & Design Decisions

Decisions explicitly made by the user are marked **[User]**. Sensible defaults proposed by us are marked **[Our call]** so the user can review and override them.

### 5.1 App Basics
- **[User]** Android app, personal use, plain passcode lock screen (no disguise).
- **[User]** Supports both photos and videos, grouped into albums.
- **[User]** New private GitHub repo (`Ankityadav071/album-vault` **[Our call]**).
- **[Our call]** App display name: **Album Vault**; package name: `com.personal.albumvault`.
- **[Our call]** Clean dark-first Material 3 theme (minimal, calm, no clutter).

### 5.2 Privacy & Hardening
- **[Our call]** **Zero network permissions:** Explicitly do not declare `INTERNET`, `ACCESS_NETWORK_STATE`, `AD_ID`, `MANAGE_EXTERNAL_STORAGE`, `FOREGROUND_SERVICE`, or `POST_NOTIFICATIONS`. Add a build/verification check inspecting the merged manifest so transitive deps cannot introduce them.
- **[Our call]** **No system backups:** `android:allowBackup="false"`, `android:fullBackupContent="false"`, and `android:dataExtractionRules` excluding all files and shared preferences from cloud backup and device transfer.
- **[Our call]** **Screen capture protection:** `WindowManager.LayoutParams.FLAG_SECURE` enabled on `MainActivity` to block screenshots, screen recordings, and blank out the recent-apps preview thumbnail.
- **[Our call]** **Auto-lock & long operations:** Immediately locks (clears in-memory DEK and returns to lock screen) when the app moves to the background (`ON_STOP`), **except** when a vault-initiated system intent (like `MediaStore.createDeleteRequest` or SAF backup picker) is in flight. During active import/export/unhide, set `FLAG_KEEP_SCREEN_ON` so the screen stays awake until completion; if the user manually backgrounds the app mid-batch, pause safely after the current file finishes (no background foreground-service permission bloat needed). Configurable grace period in Settings: *Immediate* (default), *30s*, *1m*, *5m*.
- **[Our call]** **Release signing & updates:** Because Android ties `filesDir` to the APK signing key, switching signing keys later forces an uninstall (wiping the vault). Configure Gradle release signing via an untracked local `keystore.properties` file (or env vars), add a short guide in `README.md` for creating/backing up a personal release keystore, and keep R8/ProGuard rules ready for smooth Compose release builds alongside `assembleDebug` for testing.

### 5.3 Storage Layout (App-Private Internal Storage)
```text
context.filesDir/
└── vault/
    ├── header.json         # Unencrypted metadata only: version, KDF salt/iterations,
    │                       #   passcode-wrapped DEK, optional biometric-wrapped DEK,
    │                       #   failed-attempt counter & lockout timestamp
    ├── index.bin           # AES-256-GCM encrypted JSON: albums[], mediaItems[],
    │                       #   and pendingDeleteUris[] (persisted until deleted/dismissed)
    ├── blobs/
    │   └── <uuid>.bin      # Encrypted photo or chunked-encrypted video bytes
    └── thumbs/
        └── <uuid>.bin      # AES-256-GCM encrypted JPEG thumbnail bytes
```
- Random UUIDs for every blob and thumbnail file; no original extensions or names on disk (counts and approximate sizes are not hidden from root/forensic access).
- Atomic index updates: serialize → encrypt → write to `index.bin.tmp` → `fd.sync()` → atomic rename over `index.bin` (keeping `index.bin.prev` as a crash-recovery fallback encrypted with the same DEK).
- Zero writes to `context.cacheDir` or external/shared storage during viewing or playback.

### 5.4 Cryptography Design
Uses only standard JVM/Android JCA (`javax.crypto`, `java.security`) + Android Keystore — **no third-party crypto dependency needed**.

- **Vault Master Key (DEK):** Random 256-bit AES key created once at setup via `SecureRandom`.
- **Passcode Lock [User — Option A]:**
  - Variable **numeric PIN** (4 to 12 digits; UI recommends 6+ digits) for fast everyday unlocking on the device.
  - Key derivation: `PBKDF2WithHmacSHA256` with random 16-byte salt and **210,000 iterations** (stored in `header.json` so it can be tuned/verified cleanly; benchmarks well within ~200–500 ms on modern Android phones without hurting UX).
  - Derived 256-bit KEK wraps the DEK using `AES/GCM/NoPadding` (12-byte random IV, 128-bit auth tag, AAD = `VLT-HEADER-V1`). Valid passcode = GCM decryption succeeds; wrong passcode = `AEADBadTagException`.
  - **Brute-force cooldown:** After 5 consecutive failed attempts, enforce escalating lockout: 30s → 1m → 2m → 5m → 15m cap. Persisted across app restarts (using monotonic + wall-clock guard so simple restarts don't reset it).
  - **Change passcode:** Verify current passcode → derive new KEK with new salt → re-wrap the *same* DEK → atomic header rewrite. Instant (does not re-encrypt media).
- **Optional Biometric Unlock [Our call]:**
  - Disabled by default until user opts in from Setup or Settings.
  - Check `BiometricManager.canAuthenticate(BIOMETRIC_STRONG)`; if the device lacks Class 3 biometrics, show the option as unavailable with a brief note instead of silently failing.
  - Uses `androidx.biometric.BiometricPrompt` paired with an Android Keystore `AES/GCM/NoPadding` key (`setUserAuthenticationRequired(true)`, `setInvalidatedByBiometricEnrollment(true)`).
  - Stores a separate biometric-wrapped copy of the DEK in `header.json`. If biometrics change on the device, the Keystore key invalidates gracefully and the app falls back to passcode (and clears the stale biometric wrapper).
- **Single-Object File Encryption (Small Photos, Thumbnails, Index):**
  - Per-file 256-bit key derived via `HKDF-SHA256(ikm = DEK, salt = fileRandomSalt16, info = fileUuid + purpose)` (no reused keys across files).
  - Format: `magic("VLTG", 4)` | `version(1)` | `salt(16)` | `iv(12)` | `ciphertext + gcmTag(16)`.
  - Photos decrypt via bounded decoding (`BitmapFactory.Options.inJustDecodeBounds` + `inSampleSize` matching screen dimensions) so high-MP photos don't trigger OOM; very large photos (> 10 MB) can transparently use the chunked `VLTV` format below **[Our call]**.
- **Chunked AEAD Streaming Encryption (Videos & Very Large Photos):**
  - Per-file 256-bit key derived via `HKDF-SHA256(ikm = DEK, salt = fileRandomSalt16, info = fileUuid + "video")`.
  - Plaintext split into fixed **64 KB (`65536` byte)** chunks.
  - Header (44 bytes): `magic("VLTV", 4)` | `version(1)` | `salt(16)` | `noncePrefix(8)` | `chunkSize(4)` | `plaintextLength(8)` | `reserved(3)`.
  - Each chunk `i` (0-based `uint32`):
    - Nonce (12 bytes) = `noncePrefix(8) || bigEndianUint32(i)` (guaranteed unique per chunk).
    - AAD = `header(44) || bigEndianUint64(i) || isFinal(1)`.
    - Stored ciphertext = `encryptedChunk + gcmTag(16)` (fixed stride `65552` bytes for all non-final chunks).
  - **Random-access playback:** Custom Media3 `DataSource` (`EncryptedChunkDataSource`) opens the underlying `RandomAccessFile` / `FileChannel`, maps any requested byte offset/length to chunk indices in O(1), caches only the current decrypted chunk in RAM (tiny 64 KB buffer), verifies the GCM tag on read, and hands bytes straight to ExoPlayer.
  - **Memory hygiene:** Zero out DEK byte array and transient key buffers when locking the vault.

### 5.5 Importing & Totally Hiding Device Albums
- **Why an in-app `MediaStore` picker instead of Android's Photo Picker alone:**
  - Android's Photo Picker returns non-deletable URIs on many versions and cannot easily select an entire album folder to hide in one action.
  - Reading `MediaStore` directly lets the user see **Device Albums** (e.g., Camera, Screenshots, WhatsApp Images, Download), pick a whole album or individual photos/videos, encrypt them, and send **one single** `MediaStore.createDeleteRequest` system prompt for the whole batch.
- **Permissions (minimal & scoped):**
  - API 33+: `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO` (and graceful support for `READ_MEDIA_VISUAL_USER_SELECTED` on API 34+ with a clear button to grant full album browsing).
  - API 26–32: `READ_EXTERNAL_STORAGE`.
  - No `WRITE_EXTERNAL_STORAGE` needed on API 29+ (use `MediaStore` pending inserts for unhide).
  - **No `MANAGE_EXTERNAL_STORAGE`**.
- **Free-Space Guard & Metadata Capture [Our call]:**
  - Before starting a batch, check `StatFs` free space on `filesDir`. Warn clearly if free space is tight and process oversized multi-GB albums in manageable sub-batches if needed (so originals can be deleted after each verified batch instead of needing 2× the whole album size free at once).
  - Capture `originalRelativePath`, `originalDisplayName`, `originalDateTakenMs`, and `originalDateModifiedSec` into encrypted `index.bin` during import so Unhide can restore them accurately later.
- **Safe Import Transaction:**
  1. Encrypt each selected item from its `ContentResolver` stream to `blobs/<uuid>.bin`.
  2. Generate thumbnail (from scaled in-memory image, or `MediaMetadataRetriever` on the source URI during import before deletion) and encrypt to `thumbs/<uuid>.bin`.
  3. Verify the encrypted file exists, size matches expected ciphertext length, and decrypting chunk 0 / header succeeds.
  4. Record any newly imported original URIs in `pendingDeleteUris[]` inside encrypted `index.bin` and commit atomically.
  5. **Only for successfully verified items**, launch `MediaStore.createDeleteRequest` (API 30+) so Android asks the user once to delete the originals from the device.
  6. Remove confirmed-deleted URIs from `pendingDeleteUris[]`. If the user cancels the delete prompt (or auto-locks before deleting), keep items in the vault and show a clear banner on next unlock: *"Hidden copies saved. X originals are still in your Gallery."* with one-tap **Remove originals now** / **Dismiss**.
  7. Show a one-time subtle tip reminding the user that cloud apps like Google Photos keep already-uploaded cloud copies until removed there.
- **Unhide / Restore to Gallery [Our call]:**
  - Decrypts selected item(s) directly to a new `MediaStore` entry using the saved **`originalRelativePath`** (e.g., `DCIM/Camera`, avoiding a telltale `AlbumVault` folder name!) and original filename / MIME type / timestamps when available. Falls back to `Pictures/Restored` or `Movies/Restored` if the original path is missing. Uses `IS_PENDING` flag cleared once flushed.
  - Offers choice: **Move back to Gallery** (removes from vault after verified export) or **Save a copy to Gallery** (keeps in vault). Default: **Move back**.

### 5.6 Offline Encrypted Backup & Restore [User — Option A + Our call]
- Triggered from Settings using SAF (`ACTION_CREATE_DOCUMENT` / `ACTION_OPEN_DOCUMENT`), so no extra permissions are needed.
- **Separate strong backup passphrase [User — Option A]:** On export, prompt the user for a separate text/alphanumeric backup passphrase (minimum 10 characters, confirmed twice) that never needs to match the daily PIN. Derive a fresh backup KEK via `PBKDF2WithHmacSHA256` (fresh 16-byte salt, 210,000 iterations) to wrap the DEK inside the `.vaultbackup` header (`AAD = VLT-BACKUP-V1`).
- Backup file (`.vaultbackup`) is a simple sequential binary archive containing: backup header (version, KDF salt/iterations, backup-passphrase-wrapped DEK) + encrypted `index.bin` + all encrypted `blobs/` + all encrypted `thumbs/`.
- **Restore behavior: Overwrite-only [Our call]** (intended for restoring onto a new phone or after a reinstall). Prompts for the backup passphrase (and then lets the user set a new daily numeric PIN for this device), checks free space, stages into a temp directory (`filesDir/vault_restore_tmp`), verifies backup header/passphrase and entry framing/integrity, and only then atomically swaps into `filesDir/vault/`. Existing non-empty vaults require an explicit confirmation warning before replacement.

### 5.7 Screens & Flows

```text
[Setup (first launch)]
  "100% offline • Zero internet access"
  Create passcode (4–12 digits) -> Confirm
  Uninstall & forgotten-passcode warning (acknowledge)
  Optional: Enable fingerprint unlock

[Passcode Lock]
  ┌─────────────────────────┐
  │        (lock)           │
  │      Album Vault        │
  │      ● ● ● ○ ○ ○        │
  │    1      2      3      │
  │    4      5      6      │
  │    7      8      9      │
  │   [fp]    0     [⌫]     │
  │       [ Unlock ]        │
  └─────────────────────────┘

[Albums Home]
  Top bar: "Album Vault"  [Lock] [Settings]
  2-column album grid:
    [Cover thumb]   [Cover thumb]
    Trips (42)      Private (18)
  FAB: "+" (New Album / Hide from Device)

[Album Detail]
  Top bar: < Album Name   [Select] [+]
  3-column media grid (videos show duration badge)
  Multi-select bar: [Move] [Unhide] [Delete]

[Hide from Device (In-App Importer)]
  Tabs: [ Device Albums ] [ All Media ]
  Tap album -> preview & select all -> "Hide 24 items"
  Progress sheet -> Android system delete prompt

[Full-Screen Viewer]
  Swipe left/right through album items
  Photo: pinch/double-tap zoom
  Video: ExoPlayer controls (play/pause, seek, mute)
  Bottom bar: [Unhide] [Move] [Info] [Delete]

[Settings]
  - Change passcode
  - Fingerprint unlock (toggle)
  - Auto-lock timing (Immediate / 30s / 1m / 5m)
  - Backup & Restore (Export / Import .vaultbackup)
  - Security Audit (shows: Offline / No INTERNET / No Backup / FLAG_SECURE on)
```

---

## 6. What's Left to the Builder

- Exact Gradle/AGP/Kotlin/Compose/Media3 dependency versions compatible with Java 21 and Android SDK 35/36.
- Detailed Compose visual styling, animations, spacing, and typography tokens within the clean dark-first Material 3 direction.
- Thumbnail resolution/JPEG quality (e.g., ~360px max edge, quality 80) and in-memory LRU cache sizing for smooth grid scrolling (cleared on lock!).
- Exact sequential framing format for `.vaultbackup` export/restore.
- Unit test fixtures and Robolectric/JVM test structure.
- Duplicate-item handling during import (reasonable default: allow or skip matching size+name within the same album).

---

## 7. Verification Plan

1. **Automated unit tests (JVM):**
   - Passcode KDF + wrap/unwrap round-trip, wrong passcode rejection, passcode change preserves DEK.
   - Single-object AES-GCM encryption round-trip, tamper/bit-flip detection, wrong-ID AAD rejection.
   - Chunked video encryption round-trip across empty, single-byte, exact chunk boundary (65536), multi-chunk, and arbitrary random byte-range seeks (`read(offset, length)`), plus chunk reorder/truncation/tamper rejection.
   - Encrypted metadata index CRUD & atomic save/load.
   - Brute-force lockout timer escalation logic.
   - Backup archive export/restore round-trip & corrupt file handling.
2. **Build & manifest audit:**
   - `./gradlew testDebugUnitTest assembleDebug` succeeds cleanly on this VM (with release signing configured via optional `keystore.properties` / env vars).
   - Inspect merged `AndroidManifest.xml` inside the built APK (via `aapt2` / merged manifest file) to confirm:
     - **NO** `android.permission.INTERNET`
     - **NO** `ACCESS_NETWORK_STATE`, `AD_ID`, `MANAGE_EXTERNAL_STORAGE`, `FOREGROUND_SERVICE`, or `POST_NOTIFICATIONS`
     - `android:allowBackup="false"`
3. **Note on runtime device testing:**
   - This headless VM has no physical Android phone attached; automated tests cover crypto, seeking, index persistence, lockout, and backup logic thoroughly, while real-device UI/MediaStore/ExoPlayer playback should be smoke-tested after installing the APK on the user's phone.
