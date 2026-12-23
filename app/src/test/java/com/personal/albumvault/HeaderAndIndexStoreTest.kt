package com.personal.albumvault

import com.personal.albumvault.core.crypto.VaultCipher
import com.personal.albumvault.core.model.AutoLockTimeout
import com.personal.albumvault.core.model.BiometricWrap
import com.personal.albumvault.core.model.MediaType
import com.personal.albumvault.core.model.PendingDeleteEntry
import com.personal.albumvault.core.model.VaultAlbum
import com.personal.albumvault.core.model.VaultHeader
import com.personal.albumvault.core.model.VaultIndex
import com.personal.albumvault.core.model.VaultMediaItem
import com.personal.albumvault.core.storage.HeaderStore
import com.personal.albumvault.core.storage.IndexStore
import com.personal.albumvault.core.storage.VaultFileStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.GeneralSecurityException
import javax.crypto.AEADBadTagException

class HeaderAndIndexStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun headerSaveAndLoadRoundTrip() {
        val vaultDir = tempFolder.newFolder("vault-header")
        val store = HeaderStore(vaultDir)
        assertFalse(store.exists())
        assertEquals(File(vaultDir, "header.json"), store.headerFile)

        val header = VaultHeader(
            version = 1,
            kdfIterations = 210_000,
            saltB64 = "c2FsdC1ieXRlcw==",
            pinWrapIvB64 = "aXYtYnl0ZXM=",
            pinWrapCiphertextB64 = "Y2lwaGVydGV4dA==",
            biometricWrap = BiometricWrap(ivB64 = "YmlvLWl2", ciphertextB64 = "YmlvLWN0"),
            failedAttempts = 3,
            lockoutUntilWallMs = 1_700_000_030_000L,
            lockoutRemainingMsAtStart = 30_000L,
            lockoutStartElapsedMs = 123_456L,
            autoLockTimeout = AutoLockTimeout.MINUTE_1,
            seenCloudTip = true,
        )

        store.saveAtomic(header)
        assertTrue(store.exists())
        assertFalse(File(vaultDir, "header.json.tmp").exists())
        assertEquals(header, store.load())

        // Verify defaults are preserved on overwrite
        val updated = header.copy(
            biometricWrap = null,
            failedAttempts = 0,
            lockoutUntilWallMs = 0L,
            lockoutRemainingMsAtStart = 0L,
            lockoutStartElapsedMs = null,
            autoLockTimeout = AutoLockTimeout.IMMEDIATE,
            seenCloudTip = false,
        )
        store.saveAtomic(updated)
        assertEquals(updated, store.load())
    }

    @Test
    fun indexSaveLoadPreservesAlbumsItemsAndPendingDeletes() {
        val vaultDir = tempFolder.newFolder("vault-index")
        val store = IndexStore(vaultDir)
        val dek = VaultCipher.generateDek()
        assertFalse(store.exists())

        val index = VaultIndex(
            version = 1,
            albums = listOf(
                VaultAlbum(
                    id = "album-1",
                    name = "Trips",
                    createdAtMs = 1_700_000_000_000L,
                    coverMediaId = "media-1",
                ),
            ),
            items = listOf(
                VaultMediaItem(
                    id = "media-1",
                    albumId = "album-1",
                    type = MediaType.PHOTO,
                    mimeType = "image/jpeg",
                    originalDisplayName = "sunset.jpg",
                    originalRelativePath = "DCIM/Camera/",
                    originalDateTakenMs = 1_699_999_000_000L,
                    originalDateModifiedSec = 1_699_999_100L,
                    width = 4032,
                    height = 3024,
                    durationMs = 0L,
                    plaintextSizeBytes = 2_345_678L,
                    isChunked = false,
                    createdAtMs = 1_700_000_001_000L,
                    importedAtMs = 1_700_000_002_000L,
                ),
                VaultMediaItem(
                    id = "media-2",
                    albumId = "album-1",
                    type = MediaType.VIDEO,
                    mimeType = "video/mp4",
                    originalDisplayName = "beach.mp4",
                    originalRelativePath = null,
                    originalDateTakenMs = null,
                    originalDateModifiedSec = null,
                    width = 1920,
                    height = 1080,
                    durationMs = 45_200L,
                    plaintextSizeBytes = 25_000_000L,
                    isChunked = true,
                    createdAtMs = 1_700_000_003_000L,
                    importedAtMs = 1_700_000_004_000L,
                ),
            ),
            pendingDeletes = listOf(
                PendingDeleteEntry(
                    mediaId = "media-1",
                    contentUri = "content://media/external/images/media/42",
                    displayName = "sunset.jpg",
                ),
            ),
        )

        store.saveAtomic(index, dek)
        assertTrue(store.exists())
        assertTrue(File(vaultDir, "index.bin").isFile)
        assertFalse(File(vaultDir, "index.bin.tmp").exists())

        // Verify stored file is encrypted with VLTG format and doesn't leak plaintext names
        val raw = File(vaultDir, "index.bin").readBytes()
        assertEquals('V'.code.toByte(), raw[0])
        assertEquals('L'.code.toByte(), raw[1])
        assertEquals('T'.code.toByte(), raw[2])
        assertEquals('G'.code.toByte(), raw[3])
        assertFalse(raw.toString(Charsets.ISO_8859_1).contains("sunset.jpg"))

        assertEquals(index, store.load(dek))
    }

    @Test
    fun indexLoadFallsBackToPrevWhenPrimaryCorrupt() {
        val vaultDir = tempFolder.newFolder("vault-fallback")
        val store = IndexStore(vaultDir)
        val dek = VaultCipher.generateDek()

        val v1 = VaultIndex(
            albums = listOf(VaultAlbum(id = "a1", name = "First", createdAtMs = 100L)),
        )
        val v2 = VaultIndex(
            albums = listOf(
                VaultAlbum(id = "a1", name = "First", createdAtMs = 100L),
                VaultAlbum(id = "a2", name = "Second", createdAtMs = 200L),
            ),
        )

        store.saveAtomic(v1, dek)
        store.saveAtomic(v2, dek)

        val primaryFile = File(vaultDir, "index.bin")
        val prevFile = File(vaultDir, "index.bin.prev")
        assertTrue(primaryFile.isFile)
        assertTrue(prevFile.isFile)

        // Corrupt the primary file by truncating and flipping bytes
        val corrupted = primaryFile.readBytes().also { bytes ->
            bytes[bytes.lastIndex] = (bytes[bytes.lastIndex].toInt() xor 0xFF).toByte()
        }
        primaryFile.writeBytes(corrupted)

        // Load should fall back to index.bin.prev (v1) and restore index.bin
        val recovered = store.load(dek)
        assertEquals(v1, recovered)
        assertTrue(primaryFile.readBytes().contentEquals(prevFile.readBytes()))

        // Deleting prev proves primary itself was restored and is now valid
        assertTrue(prevFile.delete())
        assertEquals(v1, store.load(dek))
    }

    @Test
    fun indexLoadRejectsWrongDek() {
        val vaultDir = tempFolder.newFolder("vault-wrong-dek")
        val store = IndexStore(vaultDir)
        val rightDek = VaultCipher.generateDek()
        val wrongDek = VaultCipher.generateDek()

        val v1 = VaultIndex(albums = listOf(VaultAlbum(id = "a1", name = "V1", createdAtMs = 1L)))
        val v2 = VaultIndex(albums = listOf(VaultAlbum(id = "a1", name = "V2", createdAtMs = 2L)))
        store.saveAtomic(v1, rightDek)
        store.saveAtomic(v2, rightDek)

        val primaryBefore = File(vaultDir, "index.bin").readBytes()
        try {
            store.load(wrongDek)
            fail("Expected GeneralSecurityException when loading with wrong DEK")
        } catch (_: AEADBadTagException) {
            // expected
        } catch (_: GeneralSecurityException) {
            // expected
        }

        // Primary must NOT be overwritten when prev also fails decryption
        assertTrue(File(vaultDir, "index.bin").readBytes().contentEquals(primaryBefore))
    }

    @Test
    fun vaultFileStoreManagesDirectoriesFilesAndSpace() {
        val vaultDir = tempFolder.newFolder("vault-files")
        val fileStore = VaultFileStore(vaultDir)
        fileStore.ensureDirectories()

        assertTrue(fileStore.blobsDir.isDirectory)
        assertTrue(fileStore.thumbsDir.isDirectory)
        assertEquals(File(fileStore.blobsDir, "m-1.bin"), fileStore.blobFile("m-1"))
        assertEquals(File(fileStore.thumbsDir, "m-1.bin"), fileStore.thumbFile("m-1"))

        fileStore.blobFile("m-1").writeBytes(ByteArray(100))
        fileStore.blobFile("m-2").writeBytes(ByteArray(250))
        fileStore.thumbFile("m-1").writeBytes(ByteArray(40))
        File(fileStore.blobsDir, "m-3.bin.tmp").writeBytes(ByteArray(10))

        assertEquals(listOf("m-1", "m-2"), fileStore.listBlobIds())
        assertEquals(listOf("m-1"), fileStore.listThumbIds())
        assertEquals(400L, fileStore.totalVaultBytes())
        assertTrue(fileStore.freeSpaceBytes() > 0L)

        fileStore.deleteMediaFiles("m-1")
        assertFalse(fileStore.blobFile("m-1").exists())
        assertFalse(fileStore.thumbFile("m-1").exists())
        assertEquals(listOf("m-2"), fileStore.listBlobIds())
        assertTrue(fileStore.listThumbIds().isEmpty())
    }
}
