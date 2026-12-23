# Album Vault Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build Album Vault — an offline-only, zero-internet-permission native Android app (Kotlin + Jetpack Compose + Media3) that encrypts photo and video albums in private storage behind a numeric PIN, streams encrypted videos with zero temp files, safely removes device originals after verification, restores originals to their original folders, and exports/restores `.vaultbackup` archives protected by a separate strong passphrase.

**Architecture:** Clean layered Kotlin architecture inside a single `:app` module: pure-JVM crypto/model/storage/backup core (`com.personal.albumvault.core`) thoroughly unit-tested with JUnit without an emulator, Android media & Media3 streaming layer (`com.personal.albumvault.media`), and dark-first Material 3 Jetpack Compose UI (`com.personal.albumvault.ui`). No network libraries, no database ORM, no image-loading SDK, and no third-party crypto dependencies.

**Tech Stack:** Kotlin 2.0.21, Gradle 8.8, AGP 8.6.1, Jetpack Compose (BOM 2024.10.01, Material 3), Navigation Compose 2.8.3, Lifecycle Runtime/ViewModel/Process 2.8.6, Media3 ExoPlayer/UI 1.4.1 (no network datasource), AndroidX Biometric 1.1.0, `kotlinx-serialization-json` 1.7.3, standard JCA (`javax.crypto`, `java.security`) + Android Keystore, JUnit 4.13.2, `kotlinx-coroutines-test` 1.9.0.

**Spec:** [docs/superpowers/specs/2026-12-23-album-vault-design.md](file:///home/antigravity/Ankityadav071/album-vault/docs/superpowers/specs/2026-12-23-album-vault-design.md)

## Global Constraints

- Repository: `Ankityadav071/album-vault` (private GitHub repo at `/home/antigravity/Ankityadav071/album-vault`). Never touch `ReviewMyX`.
- App display name: `Album Vault`; `applicationId` / namespace: `com.personal.albumvault`.
- SDK levels: `compileSdk = 36`, `targetSdk = 35`, `minSdk = 26` (Android 8.0).
- Strictly **no** `INTERNET`, `ACCESS_NETWORK_STATE`, `AD_ID`, `MANAGE_EXTERNAL_STORAGE`, `FOREGROUND_SERVICE`, or `POST_NOTIFICATIONS` in the merged `AndroidManifest.xml` (verified by a Gradle check and `aapt2 dump permissions`).
- `android:allowBackup="false"`, `android:fullBackupContent="false"`, and `android:dataExtractionRules` excluding all files and shared preferences.
- `WindowManager.LayoutParams.FLAG_SECURE` enabled on `MainActivity`.
- Zero writes to `context.cacheDir`, external storage, or logs for decrypted media, thumbnails, or filenames.
- Daily app passcode: variable numeric PIN (4–12 digits; UI recommends 6+ digits).
- Backup `.vaultbackup` passphrase: separate text/alphanumeric passphrase (minimum 10 characters, confirmed twice), never required to match the daily PIN.
- KDF: `PBKDF2WithHmacSHA256`, 16-byte random salt, `210_000` iterations (stored in header).
- Header wrap AAD: `VLT-HEADER-V1`; Backup wrap AAD: `VLT-BACKUP-V1`.
- Single-object format `VLTG` (4-byte magic `"VLTG"`, version `1`, salt `16`, iv `12`, ciphertext + 16-byte GCM tag).
- Chunked video/large-photo format `VLTV` (44-byte header: `"VLTV"`(4) | version `1`(1) | salt(16) | noncePrefix(8) | chunkSize `65536`(4) | plaintextLength(8) | reserved(3)); chunk nonce = `noncePrefix(8) || bigEndianUint32(i)`; chunk AAD = `header(44) || bigEndianUint64(i) || isFinal(1)`.
- Brute-force cooldown: after 5 consecutive failures, escalating lockout `30s -> 60s -> 120s -> 300s -> 900s` (15m cap).
- Auto-lock default: `Immediate` on `ON_STOP` (options: Immediate / 30s / 1m / 5m), suppressed only while a vault-initiated system intent (`createDeleteRequest` / SAF picker) is in flight.
- Release signing loaded from untracked `keystore.properties` or env vars (`KEYSTORE_PATH`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`). Never commit keystores or secrets.
- Per-file UUID filenames inside `context.filesDir/vault/` (`header.json`, `index.bin`, `index.bin.prev`, `blobs/<uuid>.bin`, `thumbs/<uuid>.bin`).
- Backup restore is **overwrite-only** (verify staged temp copy before atomic swap).
- Unhide restores to `originalRelativePath` (fallback `Pictures/Restored` or `Movies/Restored`) with `IS_PENDING`, default action **Move back**.

## Review Focus

1. **Clock rollback during lockout cooldown:** User sets device clock backward after 5 wrong PINs → `LockoutManager` must still enforce the remaining wait using monotonic uptime when available and never unlock early on a negative elapsed delta. (Pinned by Task 3 test `lockoutResistsBackwardClockJump`.)
2. **Crash mid-write corrupting `index.bin`:** Truncated or bit-flipped `index.bin` on disk while `index.bin.prev` is valid → `IndexStore.load()` must fall back cleanly to `index.bin.prev` instead of losing the album catalog. (Pinned by Task 3 test `loadFallsBackToPrevWhenPrimaryCorrupt`.)
3. **Auto-lock firing during `MediaStore.createDeleteRequest` or SAF picker:** Launching Android's delete prompt or backup picker triggers `ON_STOP` → `VaultSession.onBackgrounded()` must keep the vault unlocked while an external intent is flagged in flight, and reset that flag once `onExternalIntentReturned()` runs. (Pinned by Task 5 test `externalIntentSuppressesAutoLockOnce`.)
4. **Corrupt or wrong-passphrase `.vaultbackup` during restore:** Restoring onto a non-empty vault with a wrong passphrase or truncated archive must throw and leave the existing `vault/` directory completely untouched (no partial overwrite or orphan temp files). (Pinned by Task 4 test `restoreRejectsBadPassphraseAndTruncationWithoutTouchingExistingVault`.)
5. **Chunk boundary & multi-chunk reads during video seeking:** ExoPlayer reading at offset `65535`, `65536`, across 3+ consecutive chunks in one call, or past EOF → `ChunkedStreamCipher` and `ChunkRangeReader` must return exact plaintext bytes and clean EOF with no off-by-one corruption. (Pinned by Task 2 & Task 6 tests.)

---

## File Structure

- Root build/config: `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `.gitignore`, `keystore.properties.example`, `README.md`
- App config & hardening: `app/build.gradle.kts`, `app/proguard-rules.pro`, `app/src/main/AndroidManifest.xml`, `app/src/main/res/xml/backup_rules.xml`, `app/src/main/res/xml/data_extraction_rules.xml`, `app/src/main/res/values/strings.xml`, `app/src/main/res/values/themes.xml`
- Core crypto (`core/crypto/`): `KeyDerivation.kt`, `VaultCipher.kt`, `ChunkedStreamCipher.kt`
- Core models (`core/model/`): `VaultModels.kt`
- Core security (`core/security/`): `LockoutManager.kt`, `VaultSession.kt`, `BiometricKeyManager.kt`
- Core storage (`core/storage/`): `HeaderStore.kt`, `IndexStore.kt`, `VaultFileStore.kt`, `BackupArchive.kt`, `VaultRepository.kt`
- Media layer (`media/`): `DeviceMediaScanner.kt`, `ThumbnailDecoder.kt`, `MemoryThumbnailCache.kt`, `ImportBatchPlanner.kt`, `MediaImporter.kt`, `MediaRestorer.kt`, `ChunkRangeReader.kt`, `EncryptedChunkDataSource.kt`
- App wiring: `VaultApp.kt`, `MainActivity.kt`
- UI (`ui/`): `theme/VaultTheme.kt`, `VaultViewModel.kt`, `navigation/VaultNavHost.kt`, `components/PinPad.kt`, `components/ConfirmDialogs.kt`, `screens/SetupScreen.kt`, `screens/LockScreen.kt`, `screens/AlbumsHomeScreen.kt`, `screens/AlbumDetailScreen.kt`, `screens/ImporterScreen.kt`, `screens/ViewerScreen.kt`, `screens/SettingsScreen.kt`
- Unit tests (`app/src/test/java/com/personal/albumvault/`): `KeyDerivationAndVaultCipherTest.kt`, `ChunkedStreamCipherTest.kt`, `LockoutManagerTest.kt`, `HeaderAndIndexStoreTest.kt`, `BackupArchiveTest.kt`, `VaultSessionTest.kt`, `VaultRepositoryTest.kt`, `MediaHelpersTest.kt`

---

### Task 1: Gradle Scaffold, Manifest Hardening & Release Signing

**Files:**
- Create: `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `.gitignore`, `keystore.properties.example`, `README.md`
- Create: `app/build.gradle.kts`, `app/proguard-rules.pro`
- Create: `app/src/main/AndroidManifest.xml`
- Create: `app/src/main/res/xml/backup_rules.xml`, `app/src/main/res/xml/data_extraction_rules.xml`
- Create: `app/src/main/res/values/strings.xml`, `app/src/main/res/values/themes.xml`
- Create: `app/src/main/res/drawable/ic_launcher_foreground.xml`, `app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml`
- Create: `app/src/main/java/com/personal/albumvault/MainActivity.kt` (minimal stub compiling to an empty dark Compose screen with `FLAG_SECURE` so `assembleDebug` passes in Task 1)

**Interfaces:**
- Produces: Buildable `:app` Gradle module with `auditMergedManifest` verification task failing if any forbidden permission appears (`INTERNET`, `ACCESS_NETWORK_STATE`, `AD_ID`, `MANAGE_EXTERNAL_STORAGE`, `FOREGROUND_SERVICE`, `POST_NOTIFICATIONS`) or if `android:allowBackup` is not `false`.

- [ ] **Step 1: Create root Gradle files, `.gitignore`, `keystore.properties.example`, and `README.md`**
  - Set `android.suppressUnsupportedCompileSdk=36`, `org.gradle.jvmargs=-Xmx2g`, `android.useAndroidX=true` in `gradle.properties`.
  - Ignore `keystore.properties`, `*.jks`, `*.keystore`, `build/`, `.gradle/`, `local.properties` in `.gitignore`.
  - Document in `README.md`: zero-internet design, how to generate & back up a personal release keystore with `keytool`, how to build release APK, and how to run `auditMergedManifest` / `aapt2 dump permissions`.

- [ ] **Step 2: Create `app/build.gradle.kts`, `app/proguard-rules.pro`, manifest, backup exclusion XMLs, minimal resources, and stub `MainActivity.kt`**
  - Pin exact deps from Tech Stack (explicitly avoid `media3-datasource-okhttp`).
  - Configure `signingConfigs.release` reading from `keystore.properties` or env vars only when present (so debug builds work cleanly without a keystore).
  - Add `tasks.register("auditMergedManifest")` depending on `processDebugManifest` that parses `app/build/intermediates/merged_manifests/debug/processDebugManifest/AndroidManifest.xml` and throws `GradleException` if any forbidden permission or `android:allowBackup="true"` is present.
  - Declare only scoped media permissions in `AndroidManifest.xml`: `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_MEDIA_VISUAL_USER_SELECTED`, and `READ_EXTERNAL_STORAGE` with `android:maxSdkVersion="32"`. Set `android:allowBackup="false"`, `android:fullBackupContent="@xml/backup_rules"`, `android:dataExtractionRules="@xml/data_extraction_rules"`.

- [ ] **Step 3: Create `local.properties` pointing to `/opt/android-sdk` (ignored by git) and run build + manifest audit**
  - Run: `gradle :app:assembleDebug :app:auditMergedManifest`
  - Expected: `BUILD SUCCESSFUL`, APK produced under `app/build/outputs/apk/debug/app-debug.apk`, and `auditMergedManifest` passes.

- [ ] **Step 4: Commit**
  - `git add -A && git commit -m "chore: scaffold hardened Android app and manifest audit"`

---

### Task 2: Cryptographic Core (`KeyDerivation`, `VaultCipher`, `ChunkedStreamCipher`)

**Files:**
- Create: `app/src/main/java/com/personal/albumvault/core/crypto/KeyDerivation.kt`
- Create: `app/src/main/java/com/personal/albumvault/core/crypto/VaultCipher.kt`
- Create: `app/src/main/java/com/personal/albumvault/core/crypto/ChunkedStreamCipher.kt`
- Test: `app/src/test/java/com/personal/albumvault/KeyDerivationAndVaultCipherTest.kt`
- Test: `app/src/test/java/com/personal/albumvault/ChunkedStreamCipherTest.kt`

**Interfaces:**
- Produces:
  - `object KeyDerivation`:
    - `const val DEFAULT_KDF_ITERATIONS = 210_000`
    - `const val KEY_LENGTH_BYTES = 32`
    - `const val SALT_LENGTH_BYTES = 16`
    - `fun generateRandomBytes(length: Int): ByteArray`
    - `fun deriveKek(secret: CharArray, salt: ByteArray, iterations: Int = DEFAULT_KDF_ITERATIONS): ByteArray`
    - `fun hkdfSha256(ikm: ByteArray, salt: ByteArray, info: ByteArray, length: Int = KEY_LENGTH_BYTES): ByteArray`
    - `fun zeroize(bytes: ByteArray?)`
    - `fun zeroize(chars: CharArray?)`
  - `data class WrappedKey(val iv: ByteArray, val ciphertext: ByteArray)`
  - `object VaultCipher`:
    - `val HEADER_WRAP_AAD: ByteArray` (`"VLT-HEADER-V1"`)
    - `val BACKUP_WRAP_AAD: ByteArray` (`"VLT-BACKUP-V1"`)
    - `const val LARGE_FILE_STREAM_THRESHOLD_BYTES = 10L * 1024L * 1024L`
    - `fun generateDek(): ByteArray`
    - `fun wrapKey(dek: ByteArray, kek: ByteArray, aad: ByteArray): WrappedKey`
    - `fun unwrapKey(wrapped: WrappedKey, kek: ByteArray, aad: ByteArray): ByteArray` (throws `AEADBadTagException` on wrong key/AAD)
    - `fun encryptObject(plaintext: ByteArray, dek: ByteArray, fileId: String, purpose: String): ByteArray` (`VLTG` format)
    - `fun decryptObject(blob: ByteArray, dek: ByteArray, fileId: String, purpose: String): ByteArray`
    - `fun verifyObjectHeaderAndDecrypt(blob: ByteArray, dek: ByteArray, fileId: String, purpose: String): Boolean`
  - `object ChunkedStreamCipher`:
    - `const val HEADER_SIZE = 44`
    - `const val DEFAULT_CHUNK_SIZE = 65_536`
    - `const val TAG_SIZE = 16`
    - `fun expectedCiphertextSize(plaintextLength: Long, chunkSize: Int = DEFAULT_CHUNK_SIZE): Long`
    - `fun encryptStream(input: InputStream, output: OutputStream, dek: ByteArray, fileId: String, purpose: String = "video", chunkSize: Int = DEFAULT_CHUNK_SIZE, onProgress: (Long) -> Unit = {}): Long` (returns plaintext length)
    - `fun verifyFile(file: File, dek: ByteArray, fileId: String, purpose: String = "video", expectedPlaintextLength: Long? = null): Boolean` (validates magic/version/size and decrypts chunk 0 + last chunk)
    - `class ChunkReader(file: File, dek: ByteArray, fileId: String, purpose: String = "video") : Closeable`:
      - `val plaintextLength: Long`
      - `val chunkSize: Int`
      - `fun readAt(offset: Long, dest: ByteArray, destOffset: Int, length: Int): Int` (returns `-1` on EOF, caches only 1 decrypted chunk in RAM, zeroes buffer on `close()`)

- [ ] **Step 1: Write failing tests**
  - In `KeyDerivationAndVaultCipherTest.kt`:
    - `pbkdf2DiffersBySaltAndMatchesSameInputs`
    - `hkdfSeparatesByInfoAndSalt`
    - `wrapAndUnwrapKeyRoundTrip`
    - `unwrapRejectsWrongPasscodeAndWrongAad`
    - `objectRoundTripAndBitFlipDetection`
    - `objectRejectsWrongFileIdOrPurpose`
    - `zeroizeClearsArray`
  - In `ChunkedStreamCipherTest.kt`:
    - `roundTripEmptySingleByteExactBoundaryAndMultiChunk` (lengths `0`, `1`, `65536`, `65537`, `65536 * 3 + 123`)
    - `randomAccessReadHitsChunkBoundariesAndSpansThreeChunks` (offsets `65535`, `65536`, `0` with length `65536 * 3`, EOF returns `-1`)
    - `detectsBitFlipTruncationAndSwappedChunks`
    - `detectsWrongFileIdAndTamperedHeader`
    - `verifyFileRejectsSizeMismatchAndCorruptLastChunk`

- [ ] **Step 2: Run tests to verify they fail**
  - Run: `gradle :app:testDebugUnitTest --tests "com.personal.albumvault.KeyDerivationAndVaultCipherTest" --tests "com.personal.albumvault.ChunkedStreamCipherTest"`
  - Expected: FAIL (unresolved references).

- [ ] **Step 3: Implement `KeyDerivation.kt`, `VaultCipher.kt`, and `ChunkedStreamCipher.kt`**
  - Use `PBKDF2WithHmacSHA256`, RFC 5869 HKDF-SHA256 via `HmacSHA256`, and `AES/GCM/NoPadding` with 128-bit tag.
  - Zero transient key arrays in `finally` blocks.
  - In `ChunkedStreamCipher`, strictly follow the 44-byte `VLTV` header layout, deterministic 12-byte nonce `noncePrefix(8) || bigEndianUint32(i)`, and AAD `header(44) || bigEndianUint64(i) || isFinal(1)`. Handle `plaintextLength == 0L` cleanly (header only, `readAt` returns `-1`).

- [ ] **Step 4: Run tests to verify they pass**
  - Run: `gradle :app:testDebugUnitTest --tests "com.personal.albumvault.KeyDerivationAndVaultCipherTest" --tests "com.personal.albumvault.ChunkedStreamCipherTest"`
  - Expected: PASS.

- [ ] **Step 5: Commit**
  - `git add app/src/main/java/com/personal/albumvault/core/crypto app/src/test/java/com/personal/albumvault/KeyDerivationAndVaultCipherTest.kt app/src/test/java/com/personal/albumvault/ChunkedStreamCipherTest.kt && git commit -m "feat: add AES-256-GCM and chunked streaming crypto core"`

---

### Task 3: Models, Lockout Manager & Atomic Encrypted Storage

**Files:**
- Create: `app/src/main/java/com/personal/albumvault/core/model/VaultModels.kt`
- Create: `app/src/main/java/com/personal/albumvault/core/security/LockoutManager.kt`
- Create: `app/src/main/java/com/personal/albumvault/core/storage/HeaderStore.kt`
- Create: `app/src/main/java/com/personal/albumvault/core/storage/IndexStore.kt`
- Create: `app/src/main/java/com/personal/albumvault/core/storage/VaultFileStore.kt`
- Test: `app/src/test/java/com/personal/albumvault/LockoutManagerTest.kt`
- Test: `app/src/test/java/com/personal/albumvault/HeaderAndIndexStoreTest.kt`

**Interfaces:**
- Produces:
  - `@Serializable` models in `VaultModels.kt`:
    - `enum class MediaType { PHOTO, VIDEO }`
    - `enum class AutoLockTimeout(val seconds: Long) { IMMEDIATE(0), SECONDS_30(30), MINUTE_1(60), MINUTES_5(300) }`
    - `data class BiometricWrap(val ivB64: String, val ciphertextB64: String)`
    - `data class VaultHeader(val version: Int = 1, val kdfIterations: Int, val saltB64: String, val pinWrapIvB64: String, val pinWrapCiphertextB64: String, val biometricWrap: BiometricWrap? = null, val failedAttempts: Int = 0, val lockoutUntilWallMs: Long = 0L, val lockoutRemainingMsAtStart: Long = 0L, val lockoutStartElapsedMs: Long? = null, val autoLockTimeout: AutoLockTimeout = AutoLockTimeout.IMMEDIATE, val seenCloudTip: Boolean = false)`
    - `data class VaultAlbum(val id: String, val name: String, val createdAtMs: Long, val coverMediaId: String? = null)`
    - `data class VaultMediaItem(val id: String, val albumId: String, val type: MediaType, val mimeType: String, val originalDisplayName: String, val originalRelativePath: String?, val originalDateTakenMs: Long?, val originalDateModifiedSec: Long?, val width: Int, val height: Int, val durationMs: Long, val plaintextSizeBytes: Long, val isChunked: Boolean, val createdAtMs: Long, val importedAtMs: Long)`
    - `data class PendingDeleteEntry(val mediaId: String, val contentUri: String, val displayName: String)`
    - `data class VaultIndex(val version: Int = 1, val albums: List<VaultAlbum> = emptyList(), val items: List<VaultMediaItem> = emptyList(), val pendingDeletes: List<PendingDeleteEntry> = emptyList())`
  - `object LockoutManager`:
    - `fun cooldownDurationMs(consecutiveFailures: Int): Long` (`<5` -> `0`, `5` -> `30_000`, `6` -> `60_000`, `7` -> `120_000`, `8` -> `300_000`, `>=9` -> `900_000`)
    - `fun recordFailure(header: VaultHeader, nowWallMs: Long, nowElapsedMs: Long?): VaultHeader`
    - `fun recordSuccess(header: VaultHeader): VaultHeader`
    - `fun remainingCooldownMs(header: VaultHeader, nowWallMs: Long, nowElapsedMs: Long?): Long`
  - `class HeaderStore(private val vaultDir: File)`:
    - `val headerFile: File`
    - `fun exists(): Boolean`
    - `fun load(): VaultHeader`
    - `fun saveAtomic(header: VaultHeader)` (writes `.tmp`, `fd.sync()`, atomic rename)
  - `class IndexStore(private val vaultDir: File)`:
    - `fun exists(): Boolean`
    - `fun load(dek: ByteArray): VaultIndex` (tries `index.bin`; if missing/corrupt/auth-fail, falls back to `index.bin.prev` and restores if valid; throws if both invalid)
    - `fun saveAtomic(index: VaultIndex, dek: ByteArray)` (encrypts with `VaultCipher.encryptObject`, `fileId="index"`, `purpose="catalog"`, writes `.tmp`, `fd.sync()`, rotates previous `index.bin` -> `index.bin.prev`, renames `.tmp` -> `index.bin`)
  - `class VaultFileStore(val vaultDir: File)`:
    - `val blobsDir: File`, `val thumbsDir: File`
    - `fun ensureDirectories()`
    - `fun blobFile(mediaId: String): File` (`blobs/<id>.bin`)
    - `fun thumbFile(mediaId: String): File` (`thumbs/<id>.bin`)
    - `fun deleteMediaFiles(mediaId: String)`
    - `fun freeSpaceBytes(): Long` (`StatFs` on `vaultDir` or parent)
    - `fun totalVaultBytes(): Long`
    - `fun listBlobIds(): List<String>`, `fun listThumbIds(): List<String>`

- [ ] **Step 1: Write failing tests**
  - In `LockoutManagerTest.kt`:
    - `escalatesCooldownAfterFiveFailuresAndCapsAtFifteenMinutes`
    - `recordSuccessClearsFailuresAndCooldown`
    - `lockoutResistsBackwardClockJump` (simulate `nowWallMs` jumping back by 1 hour both with monotonic `nowElapsedMs` and without it — must still report full remaining cooldown)
  - In `HeaderAndIndexStoreTest.kt`:
    - `headerSaveAndLoadRoundTrip`
    - `indexSaveLoadPreservesAlbumsItemsAndPendingDeletes`
    - `indexLoadFallsBackToPrevWhenPrimaryCorrupt`
    - `indexLoadRejectsWrongDek`

- [ ] **Step 2: Run tests to verify they fail**
  - Run: `gradle :app:testDebugUnitTest --tests "com.personal.albumvault.LockoutManagerTest" --tests "com.personal.albumvault.HeaderAndIndexStoreTest"`
  - Expected: FAIL.

- [ ] **Step 3: Implement models, `LockoutManager`, `HeaderStore`, `IndexStore`, and `VaultFileStore`**
  - Keep JSON serialization with `kotlinx.serialization.json.Json { ignoreUnknownKeys = true; encodeDefaults = true }`.
  - Use a shared `writeFileAtomic(target: File, bytes: ByteArray, keepBackupPrev: Boolean)` helper with `FileOutputStream.fd.sync()` and `Files.move(..., REPLACE_EXISTING, ATOMIC_MOVE)` with fallback to `renameTo`.
  - In `LockoutManager.remainingCooldownMs`: when `lockoutStartElapsedMs != null && nowElapsedMs != null && nowElapsedMs >= lockoutStartElapsedMs`, compute remaining from monotonic elapsed; otherwise compute from `lockoutUntilWallMs - nowWallMs` clamped up to `lockoutRemainingMsAtStart` if wall clock went backward relative to lockout start (`nowWallMs < lockoutUntilWallMs - lockoutRemainingMsAtStart`).

- [ ] **Step 4: Run tests to verify they pass**
  - Run: `gradle :app:testDebugUnitTest --tests "com.personal.albumvault.LockoutManagerTest" --tests "com.personal.albumvault.HeaderAndIndexStoreTest"`
  - Expected: PASS.

- [ ] **Step 5: Commit**
  - `git add app/src/main/java/com/personal/albumvault/core/model app/src/main/java/com/personal/albumvault/core/security/LockoutManager.kt app/src/main/java/com/personal/albumvault/core/storage/HeaderStore.kt app/src/main/java/com/personal/albumvault/core/storage/IndexStore.kt app/src/main/java/com/personal/albumvault/core/storage/VaultFileStore.kt app/src/test/java/com/personal/albumvault/LockoutManagerTest.kt app/src/test/java/com/personal/albumvault/HeaderAndIndexStoreTest.kt && git commit -m "feat: add vault models, lockout manager, and atomic encrypted stores"`

---

### Task 4: Offline `.vaultbackup` Archive (Export, Verify & Atomic Overwrite Restore)

**Files:**
- Create: `app/src/main/java/com/personal/albumvault/core/storage/BackupArchive.kt`
- Test: `app/src/test/java/com/personal/albumvault/BackupArchiveTest.kt`

**Interfaces:**
- Consumes: `KeyDerivation`, `VaultCipher`, `VaultHeader`, `VaultIndex`, `HeaderStore`, `IndexStore`, `VaultFileStore`
- Produces:
  - `object BackupArchive`:
    - `const val MIN_PASSPHRASE_LENGTH = 10`
    - `const val MAGIC = "VLTB"`
    - `class BackupException(message: String, cause: Throwable? = null) : Exception(message, cause)`
    - `data class RestoreResult(val restoredDek: ByteArray, val newHeader: VaultHeader, val itemCount: Int, val albumCount: Int)`
    - `fun exportBackup(fileStore: VaultFileStore, dek: ByteArray, backupPassphrase: CharArray, output: OutputStream, kdfIterations: Int = KeyDerivation.DEFAULT_KDF_ITERATIONS, onProgress: (Long, Long) -> Unit = { _, _ -> })`
    - `fun restoreBackupOverwrite(vaultRootDir: File, backupPassphrase: CharArray, newDevicePin: CharArray, input: InputStream, freeSpaceBytesProvider: () -> Long, kdfIterations: Int = KeyDerivation.DEFAULT_KDF_ITERATIONS, onProgress: (Long) -> Unit = {}): RestoreResult`

**Binary framing (sequential, streamable, no large RAM buffer):**
- Header: `MAGIC("VLTB", 4)` | `version(1)` | `kdfIterations(4)` | `salt(16)` | `wrapIv(12)` | `wrappedDekLen(4)` | `wrappedDek`
- Repeated entries: `entryType(1: 1=INDEX, 2=BLOB, 3=THUMB, 0=END_OF_ARCHIVE)` | `nameLen(2)` | `nameUtf8` | `size(8)` | `sha256(32)` | `rawEncryptedBytes`
- Validate SHA-256 of every entry while reading into `vault_restore_tmp`; verify `INDEX` decrypts cleanly with unwrapped DEK; verify every `item.id` in index has a staged blob file. Only after `END_OF_ARCHIVE` succeeds, swap `vault_restore_tmp` into `vault/` (moving old `vault/` to `vault_old_tmp`, renaming `vault_restore_tmp` -> `vault/`, deleting `vault_old_tmp`). Always clean up `vault_restore_tmp` on failure.

- [ ] **Step 1: Write failing tests in `BackupArchiveTest.kt`**
  - `exportRejectsShortPassphrase` (`< 10` chars throws `BackupException`)
  - `exportAndOverwriteRestoreRoundTrip` (uses different backup passphrase vs original PIN; verifies restored vault opens with `newDevicePin`, index/blobs/thumbs match byte-for-byte)
  - `restoreRejectsBadPassphraseAndTruncationWithoutTouchingExistingVault` (verifies original `vault/` files remain intact and no temp directory lingers)
  - `restoreRejectsCorruptedEntryChecksum`

- [ ] **Step 2: Run tests to verify they fail**
  - Run: `gradle :app:testDebugUnitTest --tests "com.personal.albumvault.BackupArchiveTest"`
  - Expected: FAIL.

- [ ] **Step 3: Implement `BackupArchive.kt`**
  - Use `DigestInputStream`/`DigestOutputStream` or incremental `MessageDigest.getInstance("SHA-256")` with 64 KB copy buffers.
  - Check `freeSpaceBytesProvider()` before writing staged files (compare against entry sizes incrementally so even missing upfront total doesn't fill disk silently).
  - Validate entry names (must be safe single-segment UUIDs / `index.bin`, no `..` or `/` path traversal!).

- [ ] **Step 4: Run tests to verify they pass**
  - Run: `gradle :app:testDebugUnitTest --tests "com.personal.albumvault.BackupArchiveTest"`
  - Expected: PASS.

- [ ] **Step 5: Commit**
  - `git add app/src/main/java/com/personal/albumvault/core/storage/BackupArchive.kt app/src/test/java/com/personal/albumvault/BackupArchiveTest.kt && git commit -m "feat: add offline encrypted backup archive export and atomic restore"`

---

### Task 5: Vault Session, Biometric Key Manager & `VaultRepository`

**Files:**
- Create: `app/src/main/java/com/personal/albumvault/core/security/VaultSession.kt`
- Create: `app/src/main/java/com/personal/albumvault/core/security/BiometricKeyManager.kt`
- Create: `app/src/main/java/com/personal/albumvault/core/storage/VaultRepository.kt`
- Test: `app/src/test/java/com/personal/albumvault/VaultSessionTest.kt`
- Test: `app/src/test/java/com/personal/albumvault/VaultRepositoryTest.kt`

**Interfaces:**
- Consumes: `KeyDerivation`, `VaultCipher`, `LockoutManager`, `HeaderStore`, `IndexStore`, `VaultFileStore`, `BackupArchive`, `VaultModels`
- Produces:
  - `class VaultSession(private val nowElapsedMs: () -> Long)`:
    - `val isUnlocked: Boolean`
    - `fun unlock(dek: ByteArray)`
    - `fun lock()` (zeroizes internal DEK copy and runs lock listeners, e.g. clears `MemoryThumbnailCache`)
    - `fun withDekCopy<T>(block: (ByteArray) -> T): T` (throws `IllegalStateException` if locked; zeroes temporary copy in `finally`)
    - `fun addOnLockListener(listener: () -> Unit)`
    - `fun beginExternalIntent()` / `fun endExternalIntent()`
    - `fun onBackgrounded()`
    - `fun onForegrounded(timeout: AutoLockTimeout)` (locks if elapsed since `onBackgrounded()` >= `timeout.seconds * 1000`, or immediately for `IMMEDIATE`, unless external intent was active)
  - `class BiometricKeyManager(context: Context)`:
    - `fun isStrongBiometricAvailable(): Boolean`
    - `fun createEncryptCipher(): Cipher`
    - `fun createDecryptCipher(iv: ByteArray): Cipher`
    - `fun deleteKey()`
    - (Handles `KeyPermanentlyInvalidatedException` cleanly so callers clear stale `biometricWrap`.)
  - `sealed interface UnlockResult`: `Success`, `WrongPin(remainingBeforeLockout: Int, cooldownMs: Long)`, `LockedOut(remainingMs: Long)`
  - `class VaultRepository(val fileStore: VaultFileStore, val headerStore: HeaderStore, val indexStore: IndexStore, val session: VaultSession, private val kdfIterations: Int = KeyDerivation.DEFAULT_KDF_ITERATIONS, private val nowWallMs: () -> Long = System::currentTimeMillis, private val nowElapsedMs: () -> Long? = { null })`:
    - `fun isInitialized(): Boolean`
    - `fun readHeader(): VaultHeader`
    - `fun setupVault(pin: CharArray)` (validates 4–12 digits, generates DEK, saves header + empty index, unlocks session)
    - `fun unlockWithPin(pin: CharArray): UnlockResult`
    - `fun unlockWithBiometricCipher(cipher: Cipher): Boolean`
    - `fun enableBiometric(cipher: Cipher)` / `fun disableBiometric()`
    - `fun changePin(currentPin: CharArray, newPin: CharArray): Boolean` (re-wraps same DEK without re-encrypting media!)
    - `fun updateAutoLockTimeout(timeout: AutoLockTimeout)` / `fun markCloudTipSeen()`
    - `fun loadIndex(): VaultIndex`
    - `fun createAlbum(name: String): VaultAlbum`
    - `fun renameAlbum(albumId: String, newName: String)`
    - `fun deleteAlbum(albumId: String, moveItemsToAlbumId: String?)`
    - `fun addImportedItems(items: List<VaultMediaItem>, pendingDeletes: List<PendingDeleteEntry>)`
    - `fun moveItems(mediaIds: Set<String>, targetAlbumId: String)`
    - `fun deleteItems(mediaIds: Set<String>)` (removes blob/thumb files and updates album covers)
    - `fun clearPendingDeletes(contentUris: Set<String>)` / `fun dismissAllPendingDeletes()`
    - `fun exportBackup(backupPassphrase: CharArray, output: OutputStream, onProgress: (Long, Long) -> Unit = { _, _ -> })`
    - `fun restoreBackup(backupPassphrase: CharArray, newDevicePin: CharArray, input: InputStream, onProgress: (Long) -> Unit = {})`

- [ ] **Step 1: Write failing tests**
  - In `VaultSessionTest.kt`:
    - `lockZeroizesDekAndNotifiesListeners`
    - `immediateTimeoutLocksOnForegroundReturn`
    - `gracePeriodPreservesUnlockWithinWindowAndLocksAfter`
    - `externalIntentSuppressesAutoLockOnce` (second normal backgrounding MUST lock)
  - In `VaultRepositoryTest.kt`:
    - `setupUnlockWrongPinLockoutAndChangePinPreservesData`
    - `albumAndItemCrudAndMoveAndDeleteCleanFiles`
    - `pendingDeletesPersistAcrossLockAndUnlock`
    - `rejectsInvalidPinLengthsOrNonDigits`

- [ ] **Step 2: Run tests to verify they fail**
  - Run: `gradle :app:testDebugUnitTest --tests "com.personal.albumvault.VaultSessionTest" --tests "com.personal.albumvault.VaultRepositoryTest"`
  - Expected: FAIL.

- [ ] **Step 3: Implement `VaultSession.kt`, `BiometricKeyManager.kt`, and `VaultRepository.kt`**
  - Keep `VaultRepository` thread-safe around index/header mutations (`synchronized(lock)`).
  - Run fast KDF iteration override only in unit tests via constructor param; production default stays `KeyDerivation.DEFAULT_KDF_ITERATIONS` (`210_000`).

- [ ] **Step 4: Run tests to verify they pass**
  - Run: `gradle :app:testDebugUnitTest --tests "com.personal.albumvault.VaultSessionTest" --tests "com.personal.albumvault.VaultRepositoryTest"`
  - Expected: PASS.

- [ ] **Step 5: Commit**
  - `git add app/src/main/java/com/personal/albumvault/core/security app/src/main/java/com/personal/albumvault/core/storage/VaultRepository.kt app/src/test/java/com/personal/albumvault/VaultSessionTest.kt app/src/test/java/com/personal/albumvault/VaultRepositoryTest.kt && git commit -m "feat: add vault session, biometric key wrapper, and repository"`

---

### Task 6: Media Pipeline (`DeviceMediaScanner`, `MediaImporter`, `MediaRestorer`, `EncryptedChunkDataSource`)

**Files:**
- Create: `app/src/main/java/com/personal/albumvault/media/DeviceMediaScanner.kt`
- Create: `app/src/main/java/com/personal/albumvault/media/ThumbnailDecoder.kt`
- Create: `app/src/main/java/com/personal/albumvault/media/MemoryThumbnailCache.kt`
- Create: `app/src/main/java/com/personal/albumvault/media/ImportBatchPlanner.kt`
- Create: `app/src/main/java/com/personal/albumvault/media/MediaImporter.kt`
- Create: `app/src/main/java/com/personal/albumvault/media/MediaRestorer.kt`
- Create: `app/src/main/java/com/personal/albumvault/media/ChunkRangeReader.kt`
- Create: `app/src/main/java/com/personal/albumvault/media/EncryptedChunkDataSource.kt`
- Test: `app/src/test/java/com/personal/albumvault/MediaHelpersTest.kt`

**Interfaces:**
- Consumes: `VaultCipher`, `ChunkedStreamCipher`, `VaultRepository`, `VaultFileStore`, `VaultModels`
- Produces:
  - `data class DeviceMediaItem(val contentUri: Uri, val bucketId: String, val bucketName: String, val displayName: String, val relativePath: String?, val mimeType: String, val type: MediaType, val sizeBytes: Long, val width: Int, val height: Int, val durationMs: Long, val dateTakenMs: Long?, val dateModifiedSec: Long?)`
  - `data class DeviceAlbum(val bucketId: String, val name: String, val items: List<DeviceMediaItem>, val coverUri: Uri)`
  - `class DeviceMediaScanner(private val context: Context)`:
    - `fun loadDeviceMedia(): List<DeviceMediaItem>`
    - `fun groupIntoAlbums(items: List<DeviceMediaItem>): List<DeviceAlbum>`
  - `object ImportBatchPlanner`:
    - `fun splitIntoBatches(sizesBytes: List<Long>, freeBytes: Long, reserveBytes: Long = 200L * 1024L * 1024L): List<List<Int>>` (returns index batches fitting within usable free space; throws if single item > usable space)
  - `class MediaImporter(private val context: Context, private val repository: VaultRepository)`:
    - `data class ImportProgress(val current: Int, val total: Int, val currentName: String)`
    - `data class ImportBatchResult(val imported: List<VaultMediaItem>, val pendingDeletes: List<PendingDeleteEntry>, val failedNames: List<String>, val pausedEarly: Boolean)`
    - `suspend fun importBatch(albumId: String, items: List<DeviceMediaItem>, shouldStop: () -> Boolean, onProgress: (ImportProgress) -> Unit): ImportBatchResult`
      - Uses `ChunkedStreamCipher` (`VLTV`) for all videos and any photo `> 10 MB`; `VaultCipher` (`VLTG`) for smaller photos.
      - Generates JPEG thumbnail (~360px max edge, quality 80) before original deletion, encrypts to `thumbs/<id>.bin`.
      - Verifies written encrypted file size and decrypts chunk 0 / object header before adding to index & `pendingDeletes`.
      - Cleans up partial blob/thumb files on error or cancellation.
  - `class MediaRestorer(private val context: Context, private val repository: VaultRepository)`:
    - `data class RestoreItemResult(val succeededIds: List<String>, val failedIds: List<String>)`
    - `suspend fun unhideItems(items: List<VaultMediaItem>, removeFromVault: Boolean, onProgress: (Int, Int) -> Unit): RestoreItemResult` (restores to `originalRelativePath` or `Pictures/Restored` / `Movies/Restored` via `MediaStore` `IS_PENDING`; only removes from vault after verified flush)
  - `class MemoryThumbnailCache(maxEntries: Int = 180)` with `get(id)`, `put(id, bitmap)`, `remove(id)`, `clear()` (wired into `VaultSession.addOnLockListener`)
  - `object ThumbnailDecoder`:
    - `fun decodeBoundedSampled(bytes: ByteArray, maxWidth: Int, maxHeight: Int): Bitmap?`
    - `fun decodeVaultPhoto(fileStore: VaultFileStore, item: VaultMediaItem, dek: ByteArray, maxWidth: Int, maxHeight: Int): Bitmap?`
    - `fun decodeVaultThumb(fileStore: VaultFileStore, mediaId: String, dek: ByteArray): Bitmap?`
    - `fun createImageThumbnailJpeg(context: Context, uri: Uri, maxEdgePx: Int = 360, quality: Int = 80): ByteArray?`
    - `fun createVideoThumbnailJpeg(context: Context, uri: Uri, maxEdgePx: Int = 360, quality: Int = 80): ByteArray?`
  - `class ChunkRangeReader(file: File, dek: ByteArray, fileId: String, purpose: String = "video") : Closeable`:
    - `fun open(position: Long, length: Long): Long` (returns bytes remaining)
    - `fun read(buffer: ByteArray, offset: Int, length: Int): Int` (returns `RESULT_END_OF_INPUT` = `-1` at EOF or range end)
  - `class EncryptedChunkDataSource(private val file: File, private val dekProvider: () -> ByteArray, private val fileId: String) : BaseDataSource(false)` (Media3 `DataSource` delegating to `ChunkRangeReader`, with `Factory`)

- [ ] **Step 1: Write failing tests in `MediaHelpersTest.kt`**
  - `importBatchPlannerSplitsOversizedAlbumsAndReservesHeadroom`
  - `importBatchPlannerThrowsWhenSingleItemExceedsUsableSpace`
  - `chunkRangeReaderHonorsSubrangeOffsetLengthAndEof`
  - `chunkRangeReaderReadsAcrossChunkBoundaries`

- [ ] **Step 2: Run tests to verify they fail**
  - Run: `gradle :app:testDebugUnitTest --tests "com.personal.albumvault.MediaHelpersTest"`
  - Expected: FAIL.

- [ ] **Step 3: Implement all 8 files in `media/`**
  - Note: in `EncryptedChunkDataSource.open()`, copy DEK via `dekProvider()` and zero it in `close()`. Zero temp files written anywhere.
  - Note: `MediaRestorer` handles API 29+ `IS_PENDING` + `RELATIVE_PATH`, and API 26–28 fallback to `DATA` / `Pictures/Restored` safely without crashing.

- [ ] **Step 4: Run tests to verify they pass**
  - Run: `gradle :app:testDebugUnitTest --tests "com.personal.albumvault.MediaHelpersTest"`
  - Expected: PASS.

- [ ] **Step 5: Commit**
  - `git add app/src/main/java/com/personal/albumvault/media app/src/test/java/com/personal/albumvault/MediaHelpersTest.kt && git commit -m "feat: add MediaStore importer/restorer and encrypted video DataSource"`

---

### Task 7: App Wiring, Theme, Setup, Lock, Albums Home, Album Detail & Settings UI

**Files:**
- Create: `app/src/main/java/com/personal/albumvault/VaultApp.kt`
- Modify: `app/src/main/java/com/personal/albumvault/MainActivity.kt`
- Modify: `app/src/main/AndroidManifest.xml` (register `android:name=".VaultApp"`)
- Create: `app/src/main/java/com/personal/albumvault/ui/theme/VaultTheme.kt`
- Create: `app/src/main/java/com/personal/albumvault/ui/VaultViewModel.kt`
- Create: `app/src/main/java/com/personal/albumvault/ui/navigation/VaultNavHost.kt`
- Create: `app/src/main/java/com/personal/albumvault/ui/components/PinPad.kt`
- Create: `app/src/main/java/com/personal/albumvault/ui/components/ConfirmDialogs.kt`
- Create: `app/src/main/java/com/personal/albumvault/ui/screens/SetupScreen.kt`
- Create: `app/src/main/java/com/personal/albumvault/ui/screens/LockScreen.kt`
- Create: `app/src/main/java/com/personal/albumvault/ui/screens/AlbumsHomeScreen.kt`
- Create: `app/src/main/java/com/personal/albumvault/ui/screens/AlbumDetailScreen.kt`
- Create: `app/src/main/java/com/personal/albumvault/ui/screens/SettingsScreen.kt`
- Create: stub `app/src/main/java/com/personal/albumvault/ui/screens/ImporterScreen.kt` & `ViewerScreen.kt` (fleshed out in Task 8)

**Interfaces:**
- Consumes: `VaultRepository`, `VaultSession`, `BiometricKeyManager`, `MediaImporter`, `MediaRestorer`, `MemoryThumbnailCache`, `DeviceMediaScanner`, `ThumbnailDecoder`
- Produces: Complete working Setup → Lock → Albums → Album Detail → Settings navigation flow, `FLAG_SECURE`, `FLAG_KEEP_SCREEN_ON` tied to `uiState.isBusy`, `ProcessLifecycleOwner` `ON_STOP`/`ON_START` auto-lock, pending-delete banner + `MediaStore.createDeleteRequest` launcher wired through `MainActivity` / `VaultNavHost`.

- [ ] **Step 1: Implement `VaultApp.kt`, `VaultTheme.kt`, `PinPad.kt`, `ConfirmDialogs.kt`, and `VaultViewModel.kt`**
  - `VaultViewModel` exposes immutable `StateFlow<VaultUiState>` covering: `screenState` (`LOADING`, `SETUP`, `LOCKED`, `UNLOCKED`), `header`, `index`, `pendingDeletes`, `cooldownRemainingMs`, `isBusy`, `importProgress`, `backupStatus`, `toastMessage`, `showCloudTip`.
  - Runs all KDF, file I/O, import, unhide, and backup work on `Dispatchers.IO`.
  - Ticks cooldown countdown once per second while locked out.

- [ ] **Step 2: Implement `SetupScreen.kt`, `LockScreen.kt`, `AlbumsHomeScreen.kt`, `AlbumDetailScreen.kt`, `SettingsScreen.kt`, `VaultNavHost.kt`, and wire `MainActivity.kt`**
  - `SetupScreen`: offline badge ("100% offline • Zero internet permission"), create PIN (4–12 digits, recommends 6+), confirm PIN, explicit uninstall & forgotten-passcode acknowledgment checkbox, optional Class 3 fingerprint prompt if available.
  - `LockScreen`: clean dark keypad, PIN dots, error message + live cooldown timer, fingerprint icon button when enabled.
  - `AlbumsHomeScreen`: 2-col encrypted cover grid, item counts, top bar Lock & Settings, pending-delete banner (*"Hidden copies saved. X originals are still in your Gallery."* + **Remove originals now** / **Dismiss**), `+` FAB (New Album / Hide from Device).
  - `AlbumDetailScreen`: 3-col thumbnail grid with video duration badges, multi-select mode (Move / Unhide [Move back or Save copy] / Delete), rename/delete album menu, `+` button to import into this album.
  - `SettingsScreen`: Change PIN, Biometric Unlock toggle (checks `isStrongBiometricAvailable()`), Auto-Lock Timing selector, Backup & Restore (SAF `CreateDocument` / `OpenDocument` with separate min-10-char passphrase dialog and overwrite warning), Security Audit panel showing live manifest/runtime checks (`No INTERNET permission`, `allowBackup=false`, `FLAG_SECURE active`, `AES-256-GCM + 64KB chunked streaming`).
  - `MainActivity` extends `FragmentActivity` (required for `BiometricPrompt`!), sets `FLAG_SECURE`, toggles `FLAG_KEEP_SCREEN_ON` when `isBusy`, and observes `ProcessLifecycleOwner` for auto-lock.

- [ ] **Step 3: Build and audit manifest**
  - Run: `gradle :app:assembleDebug :app:auditMergedManifest`
  - Expected: `BUILD SUCCESSFUL` and `auditMergedManifest` passes.

- [ ] **Step 4: Commit**
  - `git add -A && git commit -m "feat: add vault UI, setup/lock screens, albums, and settings"`

---

### Task 8: Importer Screen, Full-Screen Viewer (Zoom + ExoPlayer), Full Verification & Push

**Files:**
- Modify: `app/src/main/java/com/personal/albumvault/ui/screens/ImporterScreen.kt`
- Modify: `app/src/main/java/com/personal/albumvault/ui/screens/ViewerScreen.kt`
- Modify: `app/src/main/java/com/personal/albumvault/ui/VaultViewModel.kt` (wire any remaining importer/viewer actions if needed)

**Interfaces:**
- Consumes: `DeviceMediaScanner`, `MediaImporter`, `MediaRestorer`, `EncryptedChunkDataSource`, `ThumbnailDecoder`, `ImportBatchPlanner`, `VaultRepository`
- Produces: Complete end-to-end Album Vault APK ready to install.

- [ ] **Step 1: Implement `ImporterScreen.kt`**
  - Handles runtime scoped permissions (`READ_MEDIA_IMAGES` + `READ_MEDIA_VIDEO` on API 33+, `READ_MEDIA_VISUAL_USER_SELECTED` partial-access banner with button to adjust access on API 34+, `READ_EXTERNAL_STORAGE` on API 26–32).
  - Tabs: **Device Albums** (tap album → preview & select all) and **All Media** (multi-select grid with video badges).
  - Target vault album chooser (existing or inline "+ New album").
  - Checks `StatFs` free space via `ImportBatchPlanner.splitIntoBatches`, shows clear warning if tight, runs safe import transaction with progress sheet and `shouldStop` flag when backgrounded.
  - After verified encryption, calls `repository.session.beginExternalIntent()` and launches `MediaStore.createDeleteRequest` (API 30+) — or API 29 `RecoverableSecurityException` / API 26–28 delete — and clears confirmed-deleted URIs. Calls `endExternalIntent()` on result!
  - Shows one-time gentle tip about Google Photos / cloud backups holding already-uploaded copies.

- [ ] **Step 2: Implement `ViewerScreen.kt`**
  - `HorizontalPager` swiping cleanly across all items in the album.
  - **Photo page:** Decoded via `ThumbnailDecoder.decodeVaultPhoto` (bounded `inSampleSize`), pinch-to-zoom & double-tap zoom + pan (`pointerInput` gestures), zero temp files.
  - **Video page:** Media3 `ExoPlayer` backed by `ProgressiveMediaSource.Factory(EncryptedChunkDataSource.Factory(...))` + `PlayerView` inside `AndroidView`, play/pause, seek bar, mute toggle, proper `DisposableEffect` release when swiping away or leaving/locking the screen!
  - Bottom action bar: **Unhide** (Move back / Save copy), **Move** (to another album), **Info** (original filename, original folder, date, dimensions, size, encryption format), **Delete**.

- [ ] **Step 3: Run full test suite, build debug APK, audit merged manifest & `aapt2` permissions**
  - Run: `gradle :app:testDebugUnitTest :app:assembleDebug :app:auditMergedManifest`
  - Run: `/opt/android-sdk/build-tools/35.0.0/aapt2 dump permissions app/build/outputs/apk/debug/app-debug.apk`
  - Run: `/opt/android-sdk/build-tools/35.0.0/aapt2 dump badging app/build/outputs/apk/debug/app-debug.apk | head -n 5`
  - Expected: All unit tests PASS, APK builds cleanly, zero forbidden permissions in `aapt2 dump permissions`, `allowBackup=false`.

- [ ] **Step 4: Commit and push to `Ankityadav071/album-vault`**
  - `git add -A && git commit -m "feat: add device album importer and encrypted photo/video viewer"`
  - `git push -u origin main`
