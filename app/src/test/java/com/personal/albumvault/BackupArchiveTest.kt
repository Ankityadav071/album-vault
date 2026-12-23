package com.personal.albumvault

import com.personal.albumvault.core.crypto.KeyDerivation
import com.personal.albumvault.core.crypto.VaultCipher
import com.personal.albumvault.core.crypto.WrappedKey
import com.personal.albumvault.core.model.MediaType
import com.personal.albumvault.core.model.PendingDeleteEntry
import com.personal.albumvault.core.model.VaultAlbum
import com.personal.albumvault.core.model.VaultHeader
import com.personal.albumvault.core.model.VaultIndex
import com.personal.albumvault.core.model.VaultMediaItem
import com.personal.albumvault.core.storage.BackupArchive
import com.personal.albumvault.core.storage.HeaderStore
import com.personal.albumvault.core.storage.IndexStore
import com.personal.albumvault.core.storage.VaultFileStore
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.Base64

class BackupArchiveTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testKdfIterations = 1_000

    private data class SeededVault(
        val rootDir: File,
        val vaultDir: File,
        val fileStore: VaultFileStore,
        val headerStore: HeaderStore,
        val indexStore: IndexStore,
        val dek: ByteArray,
        val index: VaultIndex,
        val blobBytes: Map<String, ByteArray>,
        val thumbBytes: Map<String, ByteArray>,
    )

    private fun seedVault(
        name: String,
        pin: CharArray = "123456".toCharArray(),
        mediaIds: List<String> = listOf("media-1", "media-2"),
    ): SeededVault {
        val rootDir = tempFolder.newFolder(name)
        val vaultDir = File(rootDir, "vault")
        val fileStore = VaultFileStore(vaultDir).apply { ensureDirectories() }
        val headerStore = HeaderStore(vaultDir)
        val indexStore = IndexStore(vaultDir)

        val dek = VaultCipher.generateDek()
        val salt = KeyDerivation.generateRandomBytes(KeyDerivation.SALT_LENGTH_BYTES)
        val kek = KeyDerivation.deriveKek(pin, salt, testKdfIterations)
        val wrapped = VaultCipher.wrapKey(dek, kek, VaultCipher.HEADER_WRAP_AAD)
        KeyDerivation.zeroize(kek)

        val header = VaultHeader(
            version = 1,
            kdfIterations = testKdfIterations,
            saltB64 = Base64.getEncoder().encodeToString(salt),
            pinWrapIvB64 = Base64.getEncoder().encodeToString(wrapped.iv),
            pinWrapCiphertextB64 = Base64.getEncoder().encodeToString(wrapped.ciphertext),
        )
        headerStore.saveAtomic(header)

        val album = VaultAlbum(id = "album-1", name = "Private", createdAtMs = 1_700_000_000_000L)
        val items = mediaIds.mapIndexed { idx, id ->
            VaultMediaItem(
                id = id,
                albumId = album.id,
                type = if (idx % 2 == 0) MediaType.PHOTO else MediaType.VIDEO,
                mimeType = if (idx % 2 == 0) "image/jpeg" else "video/mp4",
                originalDisplayName = "file-$idx.bin",
                originalRelativePath = "DCIM/",
                originalDateTakenMs = 1_700_000_000_000L + idx,
                originalDateModifiedSec = 1_700_000_000L + idx,
                width = 1080,
                height = 1920,
                durationMs = idx * 1000L,
                plaintextSizeBytes = 128L + idx,
                isChunked = false,
                createdAtMs = 1_700_000_001_000L + idx,
                importedAtMs = 1_700_000_002_000L + idx,
            )
        }
        val index = VaultIndex(version = 1, albums = listOf(album), items = items)
        // Save twice so index.bin.prev exists (must be skipped on export)
        indexStore.saveAtomic(index.copy(albums = emptyList()), dek)
        indexStore.saveAtomic(index, dek)

        val blobBytes = mutableMapOf<String, ByteArray>()
        val thumbBytes = mutableMapOf<String, ByteArray>()
        for ((idx, id) in mediaIds.withIndex()) {
            val b = ByteArray(256 + idx * 37) { ((it * 13 + idx) and 0xFF).toByte() }
            val t = ByteArray(64 + idx * 11) { ((it * 7 + idx) and 0xFF).toByte() }
            fileStore.blobFile(id).writeBytes(b)
            fileStore.thumbFile(id).writeBytes(t)
            blobBytes[id] = b
            thumbBytes[id] = t
        }
        // Stray temp files must be ignored during export
        File(vaultDir, "index.bin.tmp").writeBytes(byteArrayOf(1, 2, 3))
        File(fileStore.blobsDir, "stray.bin.tmp").writeBytes(byteArrayOf(4, 5, 6))
        File(fileStore.thumbsDir, "stray.bin.tmp").writeBytes(byteArrayOf(7, 8, 9))

        return SeededVault(
            rootDir = rootDir,
            vaultDir = vaultDir,
            fileStore = fileStore,
            headerStore = headerStore,
            indexStore = indexStore,
            dek = dek,
            index = index,
            blobBytes = blobBytes,
            thumbBytes = thumbBytes,
        )
    }

    private fun snapshotDir(dir: File): Map<String, ByteArray> {
        if (!dir.exists()) return emptyMap()
        return dir.walkTopDown()
            .filter { it.isFile }
            .associate { it.relativeTo(dir).path to it.readBytes() }
    }

    private fun assertNoTempDirs(rootDir: File) {
        assertFalse(
            "vault_restore_tmp should not linger",
            File(rootDir, "vault_restore_tmp").exists(),
        )
        assertFalse(
            "vault_old_tmp should not linger",
            File(rootDir, "vault_old_tmp").exists(),
        )
    }

    private fun buildCustomArchive(
        passphrase: CharArray,
        dek: ByteArray,
        entries: List<Triple<Byte, String, ByteArray>>,
        includeEnd: Boolean = true,
    ): ByteArray {
        val baos = ByteArrayOutputStream()
        val dos = DataOutputStream(baos)
        val salt = KeyDerivation.generateRandomBytes(KeyDerivation.SALT_LENGTH_BYTES)
        val kek = KeyDerivation.deriveKek(passphrase, salt, testKdfIterations)
        val wrapped = VaultCipher.wrapKey(dek, kek, VaultCipher.BACKUP_WRAP_AAD)
        KeyDerivation.zeroize(kek)

        dos.write(BackupArchive.MAGIC.toByteArray(Charsets.UTF_8))
        dos.writeByte(1)
        dos.writeInt(testKdfIterations)
        dos.write(salt)
        dos.write(wrapped.iv)
        dos.writeInt(wrapped.ciphertext.size)
        dos.write(wrapped.ciphertext)

        val sha = MessageDigest.getInstance("SHA-256")
        for ((type, name, bytes) in entries) {
            val nameBytes = name.toByteArray(Charsets.UTF_8)
            dos.writeByte(type.toInt())
            dos.writeShort(nameBytes.size)
            dos.write(nameBytes)
            dos.writeLong(bytes.size.toLong())
            sha.reset()
            dos.write(sha.digest(bytes))
            dos.write(bytes)
        }
        if (includeEnd) {
            dos.writeByte(0)
            dos.writeShort(0)
            dos.writeLong(0L)
            sha.reset()
            dos.write(sha.digest(ByteArray(0)))
        }
        dos.flush()
        return baos.toByteArray()
    }

    @Test
    fun exportRejectsShortPassphrase() {
        val seeded = seedVault("short-pass")
        val output = ByteArrayOutputStream()
        try {
            BackupArchive.exportBackup(
                fileStore = seeded.fileStore,
                dek = seeded.dek,
                backupPassphrase = "123456789".toCharArray(), // 9 chars < 10
                output = output,
                kdfIterations = testKdfIterations,
            )
            fail("Expected BackupException for passphrase shorter than ${BackupArchive.MIN_PASSPHRASE_LENGTH}")
        } catch (_: BackupArchive.BackupException) {
            // expected
        }
    }

    @Test
    fun exportAndOverwriteRestoreRoundTrip() {
        val source = seedVault("roundtrip-src", pin = "112233".toCharArray())
        val target = seedVault("roundtrip-dst", pin = "445566".toCharArray(), mediaIds = listOf("old-1"))

        val backupPassphrase = "StrongBackup!Passphrase#2026".toCharArray()
        val newPin = "98765432".toCharArray()
        val exportOut = ByteArrayOutputStream()
        var lastExportWritten = -1L
        var lastExportTotal = -1L

        BackupArchive.exportBackup(
            fileStore = source.fileStore,
            dek = source.dek,
            backupPassphrase = backupPassphrase,
            output = exportOut,
            kdfIterations = testKdfIterations,
            onProgress = { written, total ->
                lastExportWritten = written
                lastExportTotal = total
            },
        )
        val archiveBytes = exportOut.toByteArray()
        assertTrue(archiveBytes.isNotEmpty())
        assertTrue(lastExportTotal > 0L)
        assertEquals(lastExportTotal, lastExportWritten)

        var lastRestoreRead = -1L
        val result = BackupArchive.restoreBackupOverwrite(
            vaultRootDir = target.rootDir,
            backupPassphrase = backupPassphrase,
            newDevicePin = newPin,
            input = ByteArrayInputStream(archiveBytes),
            freeSpaceBytesProvider = { Long.MAX_VALUE },
            kdfIterations = testKdfIterations,
            onProgress = { read -> lastRestoreRead = read },
        )

        assertEquals(lastExportTotal, lastRestoreRead)
        assertArrayEquals(source.dek, result.restoredDek)
        assertEquals(source.index.items.size, result.itemCount)
        assertEquals(source.index.albums.size, result.albumCount)
        assertNoTempDirs(target.rootDir)

        // Restored vault must open with newDevicePin (and NOT the old pin or backup passphrase)
        val restoredHeader = target.headerStore.load()
        assertEquals(restoredHeader, result.newHeader)
        val salt = Base64.getDecoder().decode(restoredHeader.saltB64)
        val pinKek = KeyDerivation.deriveKek(newPin, salt, restoredHeader.kdfIterations)
        val unwrappedDek = VaultCipher.unwrapKey(
            WrappedKey(
                iv = Base64.getDecoder().decode(restoredHeader.pinWrapIvB64),
                ciphertext = Base64.getDecoder().decode(restoredHeader.pinWrapCiphertextB64),
            ),
            pinKek,
            VaultCipher.HEADER_WRAP_AAD,
        )
        KeyDerivation.zeroize(pinKek)
        assertArrayEquals(source.dek, unwrappedDek)

        // Index matches
        assertEquals(source.index, target.indexStore.load(unwrappedDek))

        // Blobs and thumbs match byte-for-byte, and old vault files are gone
        assertEquals(source.blobBytes.keys, target.fileStore.listBlobIds().toSet())
        assertEquals(source.thumbBytes.keys, target.fileStore.listThumbIds().toSet())
        for ((id, bytes) in source.blobBytes) {
            assertArrayEquals(bytes, target.fileStore.blobFile(id).readBytes())
        }
        for ((id, bytes) in source.thumbBytes) {
            assertArrayEquals(bytes, target.fileStore.thumbFile(id).readBytes())
        }
        assertFalse(target.fileStore.blobFile("old-1").exists())

        // index.bin.prev and .tmp files from source must NOT have been exported/restored
        assertFalse(File(target.vaultDir, "index.bin.prev").exists())
        assertFalse(File(target.vaultDir, "index.bin.tmp").exists())
        assertFalse(File(target.fileStore.blobsDir, "stray.bin.tmp").exists())
        assertFalse(File(target.fileStore.thumbsDir, "stray.bin.tmp").exists())
    }

    @Test
    fun restoreRejectsBadPassphraseAndTruncationWithoutTouchingExistingVault() {
        val source = seedVault("badpass-src")
        val target = seedVault("badpass-dst", mediaIds = listOf("keep-me"))
        val targetSnapshot = snapshotDir(target.vaultDir)

        val goodPass = "CorrectHorseBatteryStaple".toCharArray()
        val wrongPass = "WrongHorseBatteryStaple!!".toCharArray()
        val exportOut = ByteArrayOutputStream()
        BackupArchive.exportBackup(
            fileStore = source.fileStore,
            dek = source.dek,
            backupPassphrase = goodPass,
            output = exportOut,
            kdfIterations = testKdfIterations,
        )
        val archiveBytes = exportOut.toByteArray()

        // 1. Bad passphrase
        try {
            BackupArchive.restoreBackupOverwrite(
                vaultRootDir = target.rootDir,
                backupPassphrase = wrongPass,
                newDevicePin = "654321".toCharArray(),
                input = ByteArrayInputStream(archiveBytes),
                freeSpaceBytesProvider = { Long.MAX_VALUE },
                kdfIterations = testKdfIterations,
            )
            fail("Expected BackupException for wrong passphrase")
        } catch (_: BackupArchive.BackupException) {
            // expected
        }
        assertNoTempDirs(target.rootDir)
        assertEquals(targetSnapshot.keys, snapshotDir(target.vaultDir).keys)
        for ((k, v) in targetSnapshot) {
            assertArrayEquals(v, snapshotDir(target.vaultDir)[k])
        }

        // 2. Truncated archive (missing END_OF_ARCHIVE and partial entry bytes)
        val truncated = archiveBytes.copyOf(archiveBytes.size - 10)
        try {
            BackupArchive.restoreBackupOverwrite(
                vaultRootDir = target.rootDir,
                backupPassphrase = goodPass,
                newDevicePin = "654321".toCharArray(),
                input = ByteArrayInputStream(truncated),
                freeSpaceBytesProvider = { Long.MAX_VALUE },
                kdfIterations = testKdfIterations,
            )
            fail("Expected BackupException for truncated archive")
        } catch (_: BackupArchive.BackupException) {
            // expected
        }
        assertNoTempDirs(target.rootDir)
        val afterTruncSnapshot = snapshotDir(target.vaultDir)
        assertEquals(targetSnapshot.keys, afterTruncSnapshot.keys)
        for ((k, v) in targetSnapshot) {
            assertArrayEquals(v, afterTruncSnapshot[k])
        }
    }

    @Test
    fun restoreRejectsCorruptedEntryChecksum() {
        val source = seedVault("corrupt-src")
        val target = seedVault("corrupt-dst", mediaIds = listOf("keep-me"))
        val targetSnapshot = snapshotDir(target.vaultDir)

        val pass = "SuperSecretBackupPassphrase".toCharArray()
        val exportOut = ByteArrayOutputStream()
        BackupArchive.exportBackup(
            fileStore = source.fileStore,
            dek = source.dek,
            backupPassphrase = pass,
            output = exportOut,
            kdfIterations = testKdfIterations,
        )
        val corrupted = exportOut.toByteArray()
        // Flip a byte inside the last entry payload (before the 43-byte END_OF_ARCHIVE marker)
        val flipIndex = corrupted.size - 50
        corrupted[flipIndex] = (corrupted[flipIndex].toInt() xor 0xFF).toByte()

        try {
            BackupArchive.restoreBackupOverwrite(
                vaultRootDir = target.rootDir,
                backupPassphrase = pass,
                newDevicePin = "654321".toCharArray(),
                input = ByteArrayInputStream(corrupted),
                freeSpaceBytesProvider = { Long.MAX_VALUE },
                kdfIterations = testKdfIterations,
            )
            fail("Expected BackupException for corrupted entry checksum")
        } catch (_: BackupArchive.BackupException) {
            // expected
        }
        assertNoTempDirs(target.rootDir)
        val afterSnapshot = snapshotDir(target.vaultDir)
        assertEquals(targetSnapshot.keys, afterSnapshot.keys)
        for ((k, v) in targetSnapshot) {
            assertArrayEquals(v, afterSnapshot[k])
        }
    }

    @Test
    fun restoreRejectsPathTraversalEntryName() {
        val source = seedVault("trav-src", mediaIds = listOf("media-1"))
        val target = seedVault("trav-dst", mediaIds = listOf("keep-me"))
        val targetSnapshot = snapshotDir(target.vaultDir)

        val pass = "TraversalTestPassphrase".toCharArray()
        val indexBytes = File(source.vaultDir, "index.bin").readBytes()
        val crafted = buildCustomArchive(
            passphrase = pass,
            dek = source.dek,
            entries = listOf(
                Triple(1.toByte(), "index.bin", indexBytes),
                Triple(2.toByte(), "../evil.bin", byteArrayOf(1, 2, 3, 4)),
            ),
        )

        try {
            BackupArchive.restoreBackupOverwrite(
                vaultRootDir = target.rootDir,
                backupPassphrase = pass,
                newDevicePin = "123456".toCharArray(),
                input = ByteArrayInputStream(crafted),
                freeSpaceBytesProvider = { Long.MAX_VALUE },
                kdfIterations = testKdfIterations,
            )
            fail("Expected BackupException for path traversal entry name")
        } catch (_: BackupArchive.BackupException) {
            // expected
        }
        assertNoTempDirs(target.rootDir)
        assertFalse(File(target.rootDir, "evil.bin").exists())
        assertEquals(targetSnapshot.keys, snapshotDir(target.vaultDir).keys)
    }

    @Test
    fun restoreRejectsTrailingBytesAfterEndOfArchive() {
        val source = seedVault("trailing-src")
        val target = seedVault("trailing-dst", mediaIds = listOf("keep-me"))
        val targetSnapshot = snapshotDir(target.vaultDir)

        val pass = "TrailingBytesPassphrase".toCharArray()
        val exportOut = ByteArrayOutputStream()
        BackupArchive.exportBackup(
            fileStore = source.fileStore,
            dek = source.dek,
            backupPassphrase = pass,
            output = exportOut,
            kdfIterations = testKdfIterations,
        )
        val withTrailing = exportOut.toByteArray() + byteArrayOf(0x42)

        try {
            BackupArchive.restoreBackupOverwrite(
                vaultRootDir = target.rootDir,
                backupPassphrase = pass,
                newDevicePin = "123456".toCharArray(),
                input = ByteArrayInputStream(withTrailing),
                freeSpaceBytesProvider = { Long.MAX_VALUE },
                kdfIterations = testKdfIterations,
            )
            fail("Expected BackupException for trailing bytes after END_OF_ARCHIVE")
        } catch (_: BackupArchive.BackupException) {
            // expected
        }
        assertNoTempDirs(target.rootDir)
        assertEquals(targetSnapshot.keys, snapshotDir(target.vaultDir).keys)
    }

    @Test
    fun restoreRejectsInsufficientFreeSpace() {
        val source = seedVault("space-src")
        val target = seedVault("space-dst", mediaIds = listOf("keep-me"))
        val targetSnapshot = snapshotDir(target.vaultDir)

        val pass = "FreeSpaceTestPassphrase".toCharArray()
        val exportOut = ByteArrayOutputStream()
        BackupArchive.exportBackup(
            fileStore = source.fileStore,
            dek = source.dek,
            backupPassphrase = pass,
            output = exportOut,
            kdfIterations = testKdfIterations,
        )

        try {
            BackupArchive.restoreBackupOverwrite(
                vaultRootDir = target.rootDir,
                backupPassphrase = pass,
                newDevicePin = "123456".toCharArray(),
                input = ByteArrayInputStream(exportOut.toByteArray()),
                freeSpaceBytesProvider = { 10L },
                kdfIterations = testKdfIterations,
            )
            fail("Expected BackupException when free space is insufficient")
        } catch (_: BackupArchive.BackupException) {
            // expected
        }
        assertNoTempDirs(target.rootDir)
        assertEquals(targetSnapshot.keys, snapshotDir(target.vaultDir).keys)
    }

    @Test
    fun restoreRejectsMissingBlobReferencedByIndex() {
        val source = seedVault("missing-blob-src", mediaIds = listOf("media-1", "media-2"))
        val target = seedVault("missing-blob-dst", mediaIds = listOf("keep-me"))
        val targetSnapshot = snapshotDir(target.vaultDir)

        val pass = "MissingBlobTestPassphrase".toCharArray()
        val crafted = buildCustomArchive(
            passphrase = pass,
            dek = source.dek,
            entries = listOf(
                Triple(1.toByte(), "index.bin", File(source.vaultDir, "index.bin").readBytes()),
                Triple(2.toByte(), "media-1.bin", source.blobBytes.getValue("media-1")),
                // media-2.bin intentionally omitted
            ),
        )

        try {
            BackupArchive.restoreBackupOverwrite(
                vaultRootDir = target.rootDir,
                backupPassphrase = pass,
                newDevicePin = "123456".toCharArray(),
                input = ByteArrayInputStream(crafted),
                freeSpaceBytesProvider = { Long.MAX_VALUE },
                kdfIterations = testKdfIterations,
            )
            fail("Expected BackupException when index references a missing blob")
        } catch (_: BackupArchive.BackupException) {
            // expected
        }
        assertNoTempDirs(target.rootDir)
        assertEquals(targetSnapshot.keys, snapshotDir(target.vaultDir).keys)
    }

    @Test
    fun restoreRejectsInvalidNewDevicePin() {
        val source = seedVault("badpin-src")
        val target = seedVault("badpin-dst", mediaIds = listOf("keep-me"))
        val targetSnapshot = snapshotDir(target.vaultDir)

        val pass = "InvalidPinTestPassphrase".toCharArray()
        val exportOut = ByteArrayOutputStream()
        BackupArchive.exportBackup(
            fileStore = source.fileStore,
            dek = source.dek,
            backupPassphrase = pass,
            output = exportOut,
            kdfIterations = testKdfIterations,
        )
        val archiveBytes = exportOut.toByteArray()

        for (badPin in listOf("123", "12345678901234567", "12ab56")) {
            try {
                BackupArchive.restoreBackupOverwrite(
                    vaultRootDir = target.rootDir,
                    backupPassphrase = pass,
                    newDevicePin = badPin.toCharArray(),
                    input = ByteArrayInputStream(archiveBytes),
                    freeSpaceBytesProvider = { Long.MAX_VALUE },
                    kdfIterations = testKdfIterations,
                )
                fail("Expected BackupException for invalid newDevicePin: $badPin")
            } catch (_: BackupArchive.BackupException) {
                // expected
            }
        }
        assertNoTempDirs(target.rootDir)
        assertEquals(targetSnapshot.keys, snapshotDir(target.vaultDir).keys)
    }

    @Test
    fun restoreRejectsIndexEncryptedWithDifferentDek() {
        val source = seedVault("wrongdek-src", mediaIds = listOf("media-1"))
        val target = seedVault("wrongdek-dst", mediaIds = listOf("keep-me"))
        val targetSnapshot = snapshotDir(target.vaultDir)

        val pass = "WrongDekIndexPassphrase".toCharArray()
        val differentDek = VaultCipher.generateDek()
        // Header wraps differentDek, but index.bin was encrypted with source.dek
        val crafted = buildCustomArchive(
            passphrase = pass,
            dek = differentDek,
            entries = listOf(
                Triple(1.toByte(), "index.bin", File(source.vaultDir, "index.bin").readBytes()),
                Triple(2.toByte(), "media-1.bin", source.blobBytes.getValue("media-1")),
            ),
        )

        try {
            BackupArchive.restoreBackupOverwrite(
                vaultRootDir = target.rootDir,
                backupPassphrase = pass,
                newDevicePin = "123456".toCharArray(),
                input = ByteArrayInputStream(crafted),
                freeSpaceBytesProvider = { Long.MAX_VALUE },
                kdfIterations = testKdfIterations,
            )
            fail("Expected BackupException when index.bin fails decryption with unwrapped DEK")
        } catch (_: BackupArchive.BackupException) {
            // expected
        }
        assertNoTempDirs(target.rootDir)
        assertEquals(targetSnapshot.keys, snapshotDir(target.vaultDir).keys)
    }

    @Test
    fun restoreClearsStalePendingDeletesWhileKeepingAlbumsAndItems() {
        val source = seedVault("pending-src", mediaIds = listOf("media-1", "media-2"))
        val indexWithPending = source.index.copy(
            pendingDeletes = listOf(
                PendingDeleteEntry(
                    mediaId = "media-1",
                    contentUri = "content://media/external/images/media/42",
                    displayName = "file-0.bin",
                ),
                PendingDeleteEntry(
                    mediaId = "media-2",
                    contentUri = "content://media/external/video/media/99",
                    displayName = "file-1.bin",
                ),
            ),
        )
        source.indexStore.saveAtomic(indexWithPending, source.dek)

        val target = seedVault("pending-dst", mediaIds = listOf("old-1"))
        val backupPassphrase = "PendingDeleteTestPassphrase".toCharArray()
        val newPin = "567890".toCharArray()

        val exportOut = ByteArrayOutputStream()
        BackupArchive.exportBackup(
            fileStore = source.fileStore,
            dek = source.dek,
            backupPassphrase = backupPassphrase,
            output = exportOut,
            kdfIterations = testKdfIterations,
        )

        val result = BackupArchive.restoreBackupOverwrite(
            vaultRootDir = target.rootDir,
            backupPassphrase = backupPassphrase,
            newDevicePin = newPin,
            input = ByteArrayInputStream(exportOut.toByteArray()),
            freeSpaceBytesProvider = { Long.MAX_VALUE },
            kdfIterations = testKdfIterations,
        )

        assertNoTempDirs(target.rootDir)
        assertEquals(source.index.items.size, result.itemCount)
        assertEquals(source.index.albums.size, result.albumCount)

        val restoredIndex = target.indexStore.load(result.restoredDek)
        assertTrue(
            "Expected restored pendingDeletes to be empty, got ${restoredIndex.pendingDeletes}",
            restoredIndex.pendingDeletes.isEmpty(),
        )
        assertEquals(source.index.albums, restoredIndex.albums)
        assertEquals(source.index.items, restoredIndex.items)
        assertFalse(
            "index.bin.prev containing stale pendingDeletes must not remain after restore",
            File(target.vaultDir, "index.bin.prev").exists(),
        )
        for ((id, bytes) in source.blobBytes) {
            assertArrayEquals(bytes, target.fileStore.blobFile(id).readBytes())
        }
    }
}
