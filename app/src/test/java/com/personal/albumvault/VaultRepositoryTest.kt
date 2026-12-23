package com.personal.albumvault

import com.personal.albumvault.core.crypto.KeyDerivation
import com.personal.albumvault.core.model.AutoLockTimeout
import com.personal.albumvault.core.model.MediaType
import com.personal.albumvault.core.model.PendingDeleteEntry
import com.personal.albumvault.core.model.VaultMediaItem
import com.personal.albumvault.core.security.VaultSession
import com.personal.albumvault.core.storage.HeaderStore
import com.personal.albumvault.core.storage.IndexStore
import com.personal.albumvault.core.storage.VaultFileStore
import com.personal.albumvault.core.storage.VaultRepository
import com.personal.albumvault.core.storage.UnlockResult
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec

class VaultRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testKdfIterations = 1_000

    private class TestClock(
        var wallMs: Long = 1_700_000_000_000L,
        var elapsedMs: Long = 10_000L,
    )

    private fun createRepository(
        rootName: String = "vault-root",
        clock: TestClock = TestClock(),
    ): VaultRepository {
        val rootDir = tempFolder.newFolder(rootName)
        val vaultDir = File(rootDir, "vault")
        val fileStore = VaultFileStore(vaultDir)
        val headerStore = HeaderStore(vaultDir)
        val indexStore = IndexStore(vaultDir)
        val session = VaultSession(nowElapsedMs = { clock.elapsedMs })
        return VaultRepository(
            fileStore = fileStore,
            headerStore = headerStore,
            indexStore = indexStore,
            session = session,
            kdfIterations = testKdfIterations,
            nowWallMs = { clock.wallMs },
            nowElapsedMs = { clock.elapsedMs },
        )
    }

    private fun sampleItem(
        id: String,
        albumId: String,
        type: MediaType = MediaType.PHOTO,
    ) = VaultMediaItem(
        id = id,
        albumId = albumId,
        type = type,
        mimeType = if (type == MediaType.PHOTO) "image/jpeg" else "video/mp4",
        originalDisplayName = "$id.jpg",
        originalRelativePath = "DCIM/Camera",
        originalDateTakenMs = 1_700_000_000_000L,
        originalDateModifiedSec = 1_700_000_000L,
        width = 1080,
        height = 1920,
        durationMs = 0L,
        plaintextSizeBytes = 1234L,
        isChunked = false,
        createdAtMs = 1_700_000_001_000L,
        importedAtMs = 1_700_000_002_000L,
    )

    @Test
    fun setupUnlockWrongPinLockoutAndChangePinPreservesData() {
        val clock = TestClock()
        val repo = createRepository(clock = clock)

        assertFalse(repo.isInitialized())
        repo.setupVault("123456".toCharArray())
        assertTrue(repo.isInitialized())
        assertTrue(repo.session.isUnlocked)

        // Record original DEK, settings, and biometric wrap to ensure changePin preserves all of them.
        val originalDek = repo.session.withDekCopy { it.copyOf() }
        val bioKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val bioEncryptCipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, bioKey)
        }
        repo.enableBiometric(bioEncryptCipher)
        repo.updateAutoLockTimeout(AutoLockTimeout.MINUTE_1)
        repo.markCloudTipSeen()
        val headerBeforePinChange = repo.readHeader()

        // Seed an album + item with encrypted-looking blob/thumb files.
        val album = repo.createAlbum("Trips")
        val item = sampleItem("item-1", album.id)
        val blobContent = ByteArray(128) { (it * 5).toByte() }
        val thumbContent = ByteArray(32) { (it * 3).toByte() }
        repo.fileStore.blobFile(item.id).writeBytes(blobContent)
        repo.fileStore.thumbFile(item.id).writeBytes(thumbContent)
        repo.addImportedItems(listOf(item), emptyList())

        repo.session.lock()
        assertFalse(repo.session.isUnlocked)

        // 4 wrong attempts -> remaining 4..1, no cooldown yet
        for (expectedRemaining in listOf(4, 3, 2, 1)) {
            val result = repo.unlockWithPin("000000".toCharArray())
            assertEquals(UnlockResult.WrongPin(expectedRemaining, 0L), result)
            assertFalse(repo.session.isUnlocked)
        }

        // 5th wrong attempt triggers 30s lockout
        val fifth = repo.unlockWithPin("000000".toCharArray())
        assertEquals(UnlockResult.WrongPin(0, 30_000L), fifth)

        // During lockout, even correct PIN is rejected with LockedOut
        clock.wallMs += 5_000L
        clock.elapsedMs += 5_000L
        val locked = repo.unlockWithPin("123456".toCharArray())
        assertEquals(UnlockResult.LockedOut(25_000L), locked)
        assertFalse(repo.session.isUnlocked)

        // After cooldown expires, correct PIN unlocks and resets failedAttempts
        clock.wallMs += 25_000L
        clock.elapsedMs += 25_000L
        assertEquals(UnlockResult.Success, repo.unlockWithPin("123456".toCharArray()))
        assertTrue(repo.session.isUnlocked)
        assertEquals(0, repo.readHeader().failedAttempts)

        // Wrong current PIN on changePin returns false without altering header
        assertFalse(repo.changePin("999999".toCharArray(), "654321".toCharArray()))

        // Valid changePin re-wraps the same DEK with a fresh salt, preserving biometricWrap & prefs & blobs
        assertTrue(repo.changePin("123456".toCharArray(), "654321".toCharArray()))
        val headerAfterPinChange = repo.readHeader()
        assertNotEquals(headerBeforePinChange.saltB64, headerAfterPinChange.saltB64)
        assertEquals(headerBeforePinChange.biometricWrap, headerAfterPinChange.biometricWrap)
        assertEquals(AutoLockTimeout.MINUTE_1, headerAfterPinChange.autoLockTimeout)
        assertTrue(headerAfterPinChange.seenCloudTip)
        assertArrayEquals(blobContent, repo.fileStore.blobFile(item.id).readBytes())
        assertArrayEquals(thumbContent, repo.fileStore.thumbFile(item.id).readBytes())

        // Old PIN no longer unlocks; new PIN unlocks with the exact same DEK
        repo.session.lock()
        assertTrue(repo.unlockWithPin("123456".toCharArray()) is UnlockResult.WrongPin)
        assertEquals(UnlockResult.Success, repo.unlockWithPin("654321".toCharArray()))
        repo.session.withDekCopy { restored ->
            assertArrayEquals(originalDek, restored)
        }
        assertEquals(listOf("item-1"), repo.loadIndex().items.map { it.id })

        // Biometric wrap still unlocks with the same hardware key after PIN change
        repo.session.lock()
        val iv = java.util.Base64.getDecoder().decode(headerAfterPinChange.biometricWrap!!.ivB64)
        val bioDecryptCipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, bioKey, GCMParameterSpec(128, iv))
        }
        assertTrue(repo.unlockWithBiometricCipher(bioDecryptCipher))
        assertTrue(repo.session.isUnlocked)

        // disableBiometric clears biometricWrap
        repo.disableBiometric()
        assertNull(repo.readHeader().biometricWrap)

        // Export and restore backup round-trip through repository
        val backupStream = ByteArrayOutputStream()
        repo.exportBackup("correct-horse-battery".toCharArray(), backupStream)
        repo.session.lock()

        val restoreRepo = createRepository(rootName = "restore-root", clock = clock)
        restoreRepo.restoreBackup(
            backupPassphrase = "correct-horse-battery".toCharArray(),
            newDevicePin = "246810".toCharArray(),
            input = ByteArrayInputStream(backupStream.toByteArray()),
        )
        assertTrue(restoreRepo.session.isUnlocked)
        assertEquals(listOf("item-1"), restoreRepo.loadIndex().items.map { it.id })
        assertArrayEquals(blobContent, restoreRepo.fileStore.blobFile(item.id).readBytes())
        assertArrayEquals(thumbContent, restoreRepo.fileStore.thumbFile(item.id).readBytes())

        restoreRepo.session.lock()
        assertEquals(UnlockResult.Success, restoreRepo.unlockWithPin("246810".toCharArray()))

        KeyDerivation.zeroize(originalDek)
    }

    @Test
    fun albumAndItemCrudAndMoveAndDeleteCleanFiles() {
        val repo = createRepository()
        repo.setupVault("1234".toCharArray())

        val albumA = repo.createAlbum("Album A")
        val albumB = repo.createAlbum("Album B")
        repo.renameAlbum(albumA.id, "Vacations")
        assertEquals("Vacations", repo.loadIndex().albums.first { it.id == albumA.id }.name)

        val item1 = sampleItem("m1", albumA.id)
        val item2 = sampleItem("m2", albumA.id)
        val item3 = sampleItem("m3", albumA.id)
        for (item in listOf(item1, item2, item3)) {
            repo.fileStore.blobFile(item.id).writeBytes(byteArrayOf(1, 2, 3))
            repo.fileStore.thumbFile(item.id).writeBytes(byteArrayOf(4, 5))
        }

        repo.addImportedItems(listOf(item1, item2, item3), emptyList())
        assertEquals("m1", repo.loadIndex().albums.first { it.id == albumA.id }.coverMediaId)

        // Deleting cover item updates album cover and deletes blob/thumb files.
        repo.deleteItems(setOf("m1"))
        assertFalse(repo.fileStore.blobFile("m1").exists())
        assertFalse(repo.fileStore.thumbFile("m1").exists())
        assertEquals("m2", repo.loadIndex().albums.first { it.id == albumA.id }.coverMediaId)

        // Moving m2 to albumB sets albumB cover and updates albumA cover to m3.
        repo.moveItems(setOf("m2"), albumB.id)
        val afterMove = repo.loadIndex()
        assertEquals("m3", afterMove.albums.first { it.id == albumA.id }.coverMediaId)
        assertEquals("m2", afterMove.albums.first { it.id == albumB.id }.coverMediaId)
        assertEquals(albumB.id, afterMove.items.first { it.id == "m2" }.albumId)

        // Deleting albumA while moving items to albumB preserves m3.
        repo.deleteAlbum(albumA.id, moveItemsToAlbumId = albumB.id)
        val afterDeleteMove = repo.loadIndex()
        assertEquals(listOf(albumB.id), afterDeleteMove.albums.map { it.id })
        assertEquals(setOf("m2", "m3"), afterDeleteMove.items.map { it.id }.toSet())
        assertTrue(afterDeleteMove.items.all { it.albumId == albumB.id })
        assertTrue(repo.fileStore.blobFile("m3").exists())

        // Deleting albumB with moveItemsToAlbumId = null deletes all items and cleans their files.
        repo.deleteAlbum(albumB.id, moveItemsToAlbumId = null)
        val afterDeleteAll = repo.loadIndex()
        assertTrue(afterDeleteAll.albums.isEmpty())
        assertTrue(afterDeleteAll.items.isEmpty())
        assertFalse(repo.fileStore.blobFile("m2").exists())
        assertFalse(repo.fileStore.thumbFile("m2").exists())
        assertFalse(repo.fileStore.blobFile("m3").exists())
        assertFalse(repo.fileStore.thumbFile("m3").exists())
    }

    @Test
    fun pendingDeletesPersistAcrossLockAndUnlock() {
        val repo = createRepository()
        repo.setupVault("4321".toCharArray())

        val album = repo.createAlbum("Inbox")
        val item1 = sampleItem("p1", album.id)
        val item2 = sampleItem("p2", album.id)
        val entry1 = PendingDeleteEntry("p1", "content://media/external/images/media/1", "one.jpg")
        val entry2 = PendingDeleteEntry("p2", "content://media/external/images/media/2", "two.jpg")
        repo.addImportedItems(listOf(item1, item2), listOf(entry1, entry2))

        repo.session.lock()
        assertEquals(UnlockResult.Success, repo.unlockWithPin("4321".toCharArray()))

        assertEquals(listOf(entry1, entry2), repo.loadIndex().pendingDeletes)

        repo.clearPendingDeletes(setOf(entry1.contentUri))
        repo.session.lock()
        assertEquals(UnlockResult.Success, repo.unlockWithPin("4321".toCharArray()))
        assertEquals(listOf(entry2), repo.loadIndex().pendingDeletes)

        repo.dismissAllPendingDeletes()
        assertTrue(repo.loadIndex().pendingDeletes.isEmpty())
    }

    @Test
    fun rejectsInvalidPinLengthsOrNonDigits() {
        val invalidPins = listOf(
            "",
            "123",
            "12345678901234567",
            "12a4",
            "12 4",
            "١٢٣٤", // Arabic-Indic digits (must accept ASCII '0'..'9' only)
        )

        for (bad in invalidPins) {
            val repo = createRepository(rootName = "bad-setup-${bad.hashCode()}")
            try {
                repo.setupVault(bad.toCharArray())
                fail("Expected IllegalArgumentException for setup PIN: '$bad'")
            } catch (_: IllegalArgumentException) {
                assertFalse(repo.isInitialized())
            }
        }

        val validRepo = createRepository(rootName = "bad-change-pin")
        validRepo.setupVault("1234".toCharArray())
        for (bad in invalidPins) {
            try {
                validRepo.changePin("1234".toCharArray(), bad.toCharArray())
                fail("Expected IllegalArgumentException for changePin new PIN: '$bad'")
            } catch (_: IllegalArgumentException) {
                // Expected
            }
        }
        // Existing PIN remains usable
        validRepo.session.lock()
        assertEquals(UnlockResult.Success, validRepo.unlockWithPin("1234".toCharArray()))
        // Max 16-digit PIN must be accepted for changePin and unlock.
        assertTrue(validRepo.changePin("1234".toCharArray(), "1234567890123456".toCharArray()))
        validRepo.session.lock()
        assertEquals(UnlockResult.Success, validRepo.unlockWithPin("1234567890123456".toCharArray()))
    }

    @Test
    fun changePinEnforcesUnlockedSessionAndLockout() {
        val clock = TestClock()
        val repo = createRepository(rootName = "change-pin-lockout", clock = clock)
        repo.setupVault("123456".toCharArray())

        // Locked session must reject changePin without recording a failure.
        repo.session.lock()
        try {
            repo.changePin("123456".toCharArray(), "654321".toCharArray())
            fail("Expected IllegalStateException when calling changePin while locked")
        } catch (_: IllegalStateException) {
            assertEquals(0, repo.readHeader().failedAttempts)
        }

        // Unlock and exhaust 5 wrong currentPin attempts via changePin.
        assertEquals(UnlockResult.Success, repo.unlockWithPin("123456".toCharArray()))
        for (attempt in 1..4) {
            assertFalse(repo.changePin("000000".toCharArray(), "654321".toCharArray()))
            assertEquals(attempt, repo.readHeader().failedAttempts)
            assertEquals(0L, repo.readHeader().lockoutRemainingMsAtStart)
        }

        // 5th wrong attempt triggers 30s lockout cooldown.
        assertFalse(repo.changePin("000000".toCharArray(), "654321".toCharArray()))
        assertEquals(5, repo.readHeader().failedAttempts)
        assertEquals(30_000L, repo.readHeader().lockoutRemainingMsAtStart)

        // During cooldown, even the correct currentPin is rejected without modifying header.
        clock.wallMs += 5_000L
        clock.elapsedMs += 5_000L
        assertFalse(repo.changePin("123456".toCharArray(), "654321".toCharArray()))
        assertEquals(5, repo.readHeader().failedAttempts)

        // Existing PIN remains unchanged and unlocks after cooldown expires.
        clock.wallMs += 25_000L
        clock.elapsedMs += 25_000L
        repo.session.lock()
        assertEquals(UnlockResult.Success, repo.unlockWithPin("123456".toCharArray()))
        assertEquals(0, repo.readHeader().failedAttempts)

        // Also confirm changePin succeeds after unlocking and resets nothing unexpectedly.
        assertTrue(repo.changePin("123456".toCharArray(), "654321".toCharArray()))
        repo.session.lock()
        assertTrue(repo.unlockWithPin("123456".toCharArray()) is UnlockResult.WrongPin)
        assertEquals(UnlockResult.Success, repo.unlockWithPin("654321".toCharArray()))
    }

    @Test
    fun restoreBackupRequiresVaultDirectoryName() {
        val clock = TestClock()
        val rootDir = tempFolder.newFolder("bad-vault-name-root")
        val wrongDir = File(rootDir, "not-vault")
        val repo = VaultRepository(
            fileStore = VaultFileStore(wrongDir),
            headerStore = HeaderStore(wrongDir),
            indexStore = IndexStore(wrongDir),
            session = VaultSession(nowElapsedMs = { clock.elapsedMs }),
            kdfIterations = testKdfIterations,
            nowWallMs = { clock.wallMs },
            nowElapsedMs = { clock.elapsedMs },
        )

        try {
            repo.restoreBackup(
                backupPassphrase = "correct-horse-battery".toCharArray(),
                newDevicePin = "123456".toCharArray(),
                input = ByteArrayInputStream(ByteArray(0)),
            )
            fail("Expected IllegalArgumentException when vaultDir.name != 'vault'")
        } catch (_: IllegalArgumentException) {
            // Expected
        }
    }

    @Test
    fun favoriteAndIntegrityCheckDetectMissingOrphanAndCorruptFiles() {
        val clock = TestClock()
        val vaultDir = tempFolder.newFolder("integrity-vault")
        val repo = VaultRepository(
            fileStore = VaultFileStore(vaultDir),
            headerStore = HeaderStore(vaultDir),
            indexStore = IndexStore(vaultDir),
            session = VaultSession(nowElapsedMs = { clock.elapsedMs }),
            kdfIterations = testKdfIterations,
            nowWallMs = { clock.wallMs },
            nowElapsedMs = { clock.elapsedMs },
        )
        repo.setupVault("123456".toCharArray())
        val album = repo.createAlbum("Private")
        val goodId = "good-photo-1"
        val corruptId = "corrupt-photo-2"
        val goodPlain = "hello-encrypted-photo".toByteArray()
        val corruptPlain = "will-be-corrupted".toByteArray()

        repo.session.withDekCopy { dek ->
            repo.fileStore.blobFile(goodId).writeBytes(
                com.personal.albumvault.core.crypto.VaultCipher.encryptObject(goodPlain, dek, goodId, "photo"),
            )
            repo.fileStore.thumbFile(goodId).writeBytes(
                com.personal.albumvault.core.crypto.VaultCipher.encryptObject("thumb".toByteArray(), dek, goodId, "thumb"),
            )
            val badBytes = com.personal.albumvault.core.crypto.VaultCipher.encryptObject(corruptPlain, dek, corruptId, "photo")
            badBytes[badBytes.lastIndex] = (badBytes[badBytes.lastIndex].toInt() xor 0xFF).toByte()
            repo.fileStore.blobFile(corruptId).writeBytes(badBytes)
            // Orphan blob + thumb not listed in index
            repo.fileStore.blobFile("orphan-blob-1").writeBytes(byteArrayOf(1, 2, 3))
            repo.fileStore.thumbFile("orphan-thumb-1").writeBytes(byteArrayOf(4, 5, 6))
        }

        val items = listOf(
            VaultMediaItem(
                id = goodId,
                albumId = album.id,
                type = MediaType.PHOTO,
                mimeType = "image/jpeg",
                originalDisplayName = "good.jpg",
                originalRelativePath = "DCIM/Camera",
                originalDateTakenMs = 1L,
                originalDateModifiedSec = 1L,
                width = 100,
                height = 100,
                durationMs = 0L,
                plaintextSizeBytes = goodPlain.size.toLong(),
                isChunked = false,
                createdAtMs = 1L,
                importedAtMs = 2L,
            ),
            VaultMediaItem(
                id = corruptId,
                albumId = album.id,
                type = MediaType.PHOTO,
                mimeType = "image/jpeg",
                originalDisplayName = "bad.jpg",
                originalRelativePath = "DCIM/Camera",
                originalDateTakenMs = 2L,
                originalDateModifiedSec = 2L,
                width = 100,
                height = 100,
                durationMs = 0L,
                plaintextSizeBytes = corruptPlain.size.toLong(),
                isChunked = false,
                createdAtMs = 2L,
                importedAtMs = 3L,
            ),
        )
        repo.addImportedItems(items, emptyList())

        repo.setFavorite(setOf(goodId), true)
        assertTrue(repo.loadIndex().items.first { it.id == goodId }.isFavorite)
        assertFalse(repo.loadIndex().items.first { it.id == corruptId }.isFavorite)
        repo.setFavorite(setOf(goodId), false)
        assertFalse(repo.loadIndex().items.first { it.id == goodId }.isFavorite)

        val report = repo.verifyIntegrity()
        assertEquals(2, report.totalItems)
        assertEquals(1, report.validItems)
        assertEquals(listOf(corruptId), report.corruptBlobIds)
        assertEquals(listOf(corruptId), report.missingThumbIds)
        assertEquals(listOf("orphan-blob-1"), report.orphanBlobIds)
        assertEquals(listOf("orphan-thumb-1"), report.orphanThumbIds)
        assertFalse(report.isHealthy)
        assertEquals(2, report.orphanCount)

        val removed = repo.cleanupOrphans(report.orphanBlobIds, report.orphanThumbIds)
        assertEquals(2, removed)
        val afterCleanup = repo.verifyIntegrity()
        assertEquals(0, afterCleanup.orphanCount)

        repo.setAlbumCover(album.id, corruptId)
        assertEquals(corruptId, repo.loadIndex().albums.first { it.id == album.id }.coverMediaId)
    }
}
