package com.personal.albumvault.core.storage

import com.personal.albumvault.core.crypto.ChunkedStreamCipher
import com.personal.albumvault.core.crypto.KeyDerivation
import com.personal.albumvault.core.crypto.VaultCipher
import com.personal.albumvault.core.crypto.WrappedKey
import com.personal.albumvault.core.model.AutoLockTimeout
import com.personal.albumvault.core.model.BiometricWrap
import com.personal.albumvault.core.model.MediaType
import com.personal.albumvault.core.model.PendingDeleteEntry
import com.personal.albumvault.core.model.VaultAlbum
import com.personal.albumvault.core.model.VaultHeader
import com.personal.albumvault.core.model.VaultIndex
import com.personal.albumvault.core.model.VaultIntegrityReport
import com.personal.albumvault.core.model.VaultMediaItem
import com.personal.albumvault.core.security.LockoutManager
import com.personal.albumvault.core.security.VaultSession
import java.io.InputStream
import java.io.OutputStream
import java.security.GeneralSecurityException
import java.util.Base64
import java.util.UUID
import javax.crypto.Cipher

sealed interface UnlockResult {
    data object Success : UnlockResult
    data class WrongPin(val remainingBeforeLockout: Int, val cooldownMs: Long) : UnlockResult
    data class LockedOut(val remainingMs: Long) : UnlockResult
}

class VaultRepository(
    val fileStore: VaultFileStore,
    val headerStore: HeaderStore,
    val indexStore: IndexStore,
    val session: VaultSession,
    private val kdfIterations: Int = KeyDerivation.DEFAULT_KDF_ITERATIONS,
    private val nowWallMs: () -> Long = System::currentTimeMillis,
    private val nowElapsedMs: () -> Long? = { null },
) {
    private val lock = Any()

    fun isInitialized(): Boolean = synchronized(lock) {
        headerStore.exists() && indexStore.exists()
    }

    fun readHeader(): VaultHeader = synchronized(lock) {
        headerStore.load()
    }

    fun setupVault(pin: CharArray) {
        synchronized(lock) {
            validatePin(pin)
            check(!isInitializedInternal()) { "Vault is already initialized" }

            val pinCopy = pin.copyOf()
            var dek: ByteArray? = null
            var kek: ByteArray? = null
            try {
                fileStore.ensureDirectories()
                dek = VaultCipher.generateDek()
                val salt = KeyDerivation.generateRandomBytes(KeyDerivation.SALT_LENGTH_BYTES)
                kek = KeyDerivation.deriveKek(pinCopy, salt, kdfIterations)
                val wrapped = VaultCipher.wrapKey(dek, kek, VaultCipher.HEADER_WRAP_AAD)
                val header = VaultHeader(
                    version = HEADER_VERSION,
                    kdfIterations = kdfIterations,
                    saltB64 = Base64.getEncoder().encodeToString(salt),
                    pinWrapIvB64 = Base64.getEncoder().encodeToString(wrapped.iv),
                    pinWrapCiphertextB64 = Base64.getEncoder().encodeToString(wrapped.ciphertext),
                )
                // Save index before header so isInitialized() only flips once both exist.
                indexStore.saveAtomic(VaultIndex(), dek)
                headerStore.saveAtomic(header)
                session.unlock(dek)
            } finally {
                KeyDerivation.zeroize(pinCopy)
                KeyDerivation.zeroize(kek)
                KeyDerivation.zeroize(dek)
            }
        }
    }

    fun unlockWithPin(pin: CharArray): UnlockResult = synchronized(lock) {
        val header = headerStore.load()
        val nowWall = nowWallMs()
        val nowElapsed = nowElapsedMs()
        val remaining = LockoutManager.remainingCooldownMs(header, nowWall, nowElapsed)
        if (remaining > 0L) {
            return@synchronized UnlockResult.LockedOut(remainingMs = remaining)
        }

        val pinCopy = pin.copyOf()
        var kek: ByteArray? = null
        var dek: ByteArray? = null
        try {
            val decoder = Base64.getDecoder()
            val salt = decoder.decode(header.saltB64)
            val iv = decoder.decode(header.pinWrapIvB64)
            val ciphertext = decoder.decode(header.pinWrapCiphertextB64)
            kek = KeyDerivation.deriveKek(pinCopy, salt, header.kdfIterations)
            dek = VaultCipher.unwrapKey(
                wrapped = WrappedKey(iv = iv, ciphertext = ciphertext),
                kek = kek,
                aad = VaultCipher.HEADER_WRAP_AAD,
            )
            val updatedHeader = LockoutManager.recordSuccess(header)
            if (updatedHeader != header) {
                headerStore.saveAtomic(updatedHeader)
            }
            session.unlock(dek)
            UnlockResult.Success
        } catch (_: GeneralSecurityException) {
            val updatedHeader = LockoutManager.recordFailure(header, nowWall, nowElapsed)
            headerStore.saveAtomic(updatedHeader)
            val cooldownMs = LockoutManager.cooldownDurationMs(updatedHeader.failedAttempts)
            val remainingBeforeLockout = (LOCKOUT_THRESHOLD - updatedHeader.failedAttempts).coerceAtLeast(0)
            UnlockResult.WrongPin(
                remainingBeforeLockout = remainingBeforeLockout,
                cooldownMs = cooldownMs,
            )
        } finally {
            KeyDerivation.zeroize(pinCopy)
            KeyDerivation.zeroize(kek)
            KeyDerivation.zeroize(dek)
        }
    }

    fun unlockWithBiometricCipher(cipher: Cipher): Boolean = synchronized(lock) {
        val header = headerStore.load()
        val wrap = header.biometricWrap ?: return@synchronized false
        val remaining = LockoutManager.remainingCooldownMs(header, nowWallMs(), nowElapsedMs())
        if (remaining > 0L) {
            return@synchronized false
        }

        val ciphertext = Base64.getDecoder().decode(wrap.ciphertextB64)
        var dek: ByteArray? = null
        try {
            cipher.updateAAD(VaultCipher.HEADER_WRAP_AAD)
            dek = cipher.doFinal(ciphertext)
            if (dek.size != KeyDerivation.KEY_LENGTH_BYTES) {
                return@synchronized false
            }
            val updatedHeader = LockoutManager.recordSuccess(header)
            if (updatedHeader != header) {
                headerStore.saveAtomic(updatedHeader)
            }
            session.unlock(dek)
            true
        } catch (_: GeneralSecurityException) {
            false
        } finally {
            KeyDerivation.zeroize(dek)
        }
    }

    fun enableBiometric(cipher: Cipher) {
        synchronized(lock) {
            session.withDekCopy { dek ->
                cipher.updateAAD(VaultCipher.HEADER_WRAP_AAD)
                val ciphertext = cipher.doFinal(dek)
                val iv = cipher.iv
                val encoder = Base64.getEncoder()
                val header = headerStore.load()
                headerStore.saveAtomic(
                    header.copy(
                        biometricWrap = BiometricWrap(
                            ivB64 = encoder.encodeToString(iv),
                            ciphertextB64 = encoder.encodeToString(ciphertext),
                        ),
                    ),
                )
            }
        }
    }

    fun disableBiometric() {
        synchronized(lock) {
            val header = headerStore.load()
            if (header.biometricWrap != null) {
                headerStore.saveAtomic(header.copy(biometricWrap = null))
            }
        }
    }

    fun changePin(currentPin: CharArray, newPin: CharArray): Boolean = synchronized(lock) {
        check(session.isUnlocked) { "Vault must be unlocked to change PIN" }
        validatePin(newPin)
        val header = headerStore.load()
        val nowWall = nowWallMs()
        val nowElapsed = nowElapsedMs()
        if (LockoutManager.remainingCooldownMs(header, nowWall, nowElapsed) > 0L) {
            return@synchronized false
        }

        val currentPinCopy = currentPin.copyOf()
        val newPinCopy = newPin.copyOf()
        var currentKek: ByteArray? = null
        var newKek: ByteArray? = null
        var dek: ByteArray? = null
        try {
            val decoder = Base64.getDecoder()
            val salt = decoder.decode(header.saltB64)
            val iv = decoder.decode(header.pinWrapIvB64)
            val ciphertext = decoder.decode(header.pinWrapCiphertextB64)
            currentKek = KeyDerivation.deriveKek(currentPinCopy, salt, header.kdfIterations)
            dek = try {
                VaultCipher.unwrapKey(
                    wrapped = WrappedKey(iv = iv, ciphertext = ciphertext),
                    kek = currentKek,
                    aad = VaultCipher.HEADER_WRAP_AAD,
                )
            } catch (_: GeneralSecurityException) {
                val updatedHeader = LockoutManager.recordFailure(header, nowWall, nowElapsed)
                headerStore.saveAtomic(updatedHeader)
                return@synchronized false
            }

            // Re-wrap the existing DEK with a fresh salt; never re-encrypt media blobs.
            val newSalt = KeyDerivation.generateRandomBytes(KeyDerivation.SALT_LENGTH_BYTES)
            newKek = KeyDerivation.deriveKek(newPinCopy, newSalt, kdfIterations)
            val newWrapped = VaultCipher.wrapKey(dek, newKek, VaultCipher.HEADER_WRAP_AAD)
            val encoder = Base64.getEncoder()
            val updatedHeader = LockoutManager.recordSuccess(header).copy(
                kdfIterations = kdfIterations,
                saltB64 = encoder.encodeToString(newSalt),
                pinWrapIvB64 = encoder.encodeToString(newWrapped.iv),
                pinWrapCiphertextB64 = encoder.encodeToString(newWrapped.ciphertext),
            )
            headerStore.saveAtomic(updatedHeader)
            true
        } finally {
            KeyDerivation.zeroize(currentPinCopy)
            KeyDerivation.zeroize(newPinCopy)
            KeyDerivation.zeroize(currentKek)
            KeyDerivation.zeroize(newKek)
            KeyDerivation.zeroize(dek)
        }
    }

    fun updateAutoLockTimeout(timeout: AutoLockTimeout) {
        synchronized(lock) {
            val header = headerStore.load()
            if (header.autoLockTimeout != timeout) {
                headerStore.saveAtomic(header.copy(autoLockTimeout = timeout))
            }
        }
    }

    fun markCloudTipSeen() {
        synchronized(lock) {
            val header = headerStore.load()
            if (!header.seenCloudTip) {
                headerStore.saveAtomic(header.copy(seenCloudTip = true))
            }
        }
    }

    fun loadIndex(): VaultIndex = synchronized(lock) {
        session.withDekCopy { dek -> indexStore.load(dek) }
    }

    fun createAlbum(name: String): VaultAlbum = synchronized(lock) {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "Album name must not be blank" }
        session.withDekCopy { dek ->
            val index = indexStore.load(dek)
            val album = VaultAlbum(
                id = UUID.randomUUID().toString(),
                name = trimmed,
                createdAtMs = nowWallMs(),
                coverMediaId = null,
            )
            indexStore.saveAtomic(index.copy(albums = index.albums + album), dek)
            album
        }
    }

    fun renameAlbum(albumId: String, newName: String) {
        synchronized(lock) {
            val trimmed = newName.trim()
            require(trimmed.isNotEmpty()) { "Album name must not be blank" }
            session.withDekCopy { dek ->
                val index = indexStore.load(dek)
                require(index.albums.any { it.id == albumId }) { "Album not found: $albumId" }
                val updatedAlbums = index.albums.map { album ->
                    if (album.id == albumId) album.copy(name = trimmed) else album
                }
                indexStore.saveAtomic(index.copy(albums = updatedAlbums), dek)
            }
        }
    }

    fun deleteAlbum(albumId: String, moveItemsToAlbumId: String?) {
        synchronized(lock) {
            session.withDekCopy { dek ->
                val index = indexStore.load(dek)
                require(index.albums.any { it.id == albumId }) { "Album not found: $albumId" }

                if (moveItemsToAlbumId != null) {
                    require(moveItemsToAlbumId != albumId) {
                        "Cannot move items to the album being deleted"
                    }
                    require(index.albums.any { it.id == moveItemsToAlbumId }) {
                        "Target album not found: $moveItemsToAlbumId"
                    }
                    val updatedItems = index.items.map { item ->
                        if (item.albumId == albumId) item.copy(albumId = moveItemsToAlbumId) else item
                    }
                    val remainingAlbums = index.albums
                        .filterNot { it.id == albumId }
                        .map { album -> refreshCover(album, updatedItems) }
                    indexStore.saveAtomic(
                        index.copy(albums = remainingAlbums, items = updatedItems),
                        dek,
                    )
                } else {
                    val deletedIds = index.items.asSequence()
                        .filter { it.albumId == albumId }
                        .map { it.id }
                        .toSet()
                    val remainingAlbums = index.albums.filterNot { it.id == albumId }
                    val remainingItems = index.items.filterNot { it.id in deletedIds }
                    val remainingPending = index.pendingDeletes.filterNot { it.mediaId in deletedIds }
                    // Persist updated index before removing media files to avoid dangling references.
                    indexStore.saveAtomic(
                        index.copy(
                            albums = remainingAlbums,
                            items = remainingItems,
                            pendingDeletes = remainingPending,
                        ),
                        dek,
                    )
                    for (mediaId in deletedIds) {
                        fileStore.deleteMediaFiles(mediaId)
                    }
                }
            }
        }
    }

    fun setAlbumCover(albumId: String, mediaId: String) {
        synchronized(lock) {
            session.withDekCopy { dek ->
                val index = indexStore.load(dek)
                val albumExists = index.albums.any { it.id == albumId }
                require(albumExists) { "Album not found: $albumId" }
                val itemInAlbum = index.items.any { it.id == mediaId && it.albumId == albumId }
                require(itemInAlbum) { "Media item $mediaId does not belong to album $albumId" }
                val updatedAlbums = index.albums.map { album ->
                    if (album.id == albumId) album.copy(coverMediaId = mediaId) else album
                }
                indexStore.saveAtomic(index.copy(albums = updatedAlbums), dek)
            }
        }
    }

    fun addImportedItems(
        items: List<VaultMediaItem>,
        pendingDeletes: List<PendingDeleteEntry>,
    ) {
        synchronized(lock) {
            if (items.isEmpty() && pendingDeletes.isEmpty()) {
                return
            }
            session.withDekCopy { dek ->
                val index = indexStore.load(dek)
                val albumIds = index.albums.mapTo(mutableSetOf()) { it.id }
                for (item in items) {
                    require(item.albumId in albumIds) {
                        "Album not found for imported item: ${item.albumId}"
                    }
                }
                val mergedItems = index.items + items
                val mergedPending = index.pendingDeletes + pendingDeletes
                val firstImportedByAlbum = mutableMapOf<String, String>()
                for (item in items) {
                    firstImportedByAlbum.putIfAbsent(item.albumId, item.id)
                }
                val updatedAlbums = index.albums.map { album ->
                    if (album.coverMediaId == null) {
                        album.copy(coverMediaId = firstImportedByAlbum[album.id])
                    } else {
                        album
                    }
                }
                indexStore.saveAtomic(
                    index.copy(
                        albums = updatedAlbums,
                        items = mergedItems,
                        pendingDeletes = mergedPending,
                    ),
                    dek,
                )
            }
        }
    }

    fun moveItems(mediaIds: Set<String>, targetAlbumId: String) {
        synchronized(lock) {
            if (mediaIds.isEmpty()) {
                return
            }
            session.withDekCopy { dek ->
                val index = indexStore.load(dek)
                require(index.albums.any { it.id == targetAlbumId }) {
                    "Target album not found: $targetAlbumId"
                }
                val updatedItems = index.items.map { item ->
                    if (item.id in mediaIds) item.copy(albumId = targetAlbumId) else item
                }
                val updatedAlbums = index.albums.map { album -> refreshCover(album, updatedItems) }
                indexStore.saveAtomic(
                    index.copy(albums = updatedAlbums, items = updatedItems),
                    dek,
                )
            }
        }
    }

    fun deleteItems(mediaIds: Set<String>) {
        synchronized(lock) {
            if (mediaIds.isEmpty()) {
                return
            }
            session.withDekCopy { dek ->
                val index = indexStore.load(dek)
                val remainingItems = index.items.filterNot { it.id in mediaIds }
                val remainingPending = index.pendingDeletes.filterNot { it.mediaId in mediaIds }
                val updatedAlbums = index.albums.map { album -> refreshCover(album, remainingItems) }
                indexStore.saveAtomic(
                    index.copy(
                        albums = updatedAlbums,
                        items = remainingItems,
                        pendingDeletes = remainingPending,
                    ),
                    dek,
                )
                for (mediaId in mediaIds) {
                    fileStore.deleteMediaFiles(mediaId)
                }
            }
        }
    }

    fun clearPendingDeletes(contentUris: Set<String>) {
        synchronized(lock) {
            if (contentUris.isEmpty()) {
                return
            }
            session.withDekCopy { dek ->
                val index = indexStore.load(dek)
                val remaining = index.pendingDeletes.filterNot { it.contentUri in contentUris }
                if (remaining.size != index.pendingDeletes.size) {
                    indexStore.saveAtomic(index.copy(pendingDeletes = remaining), dek)
                }
            }
        }
    }

    fun dismissAllPendingDeletes() {
        synchronized(lock) {
            session.withDekCopy { dek ->
                val index = indexStore.load(dek)
                if (index.pendingDeletes.isNotEmpty()) {
                    indexStore.saveAtomic(index.copy(pendingDeletes = emptyList()), dek)
                }
            }
        }
    }

    fun setFavorite(mediaIds: Set<String>, favorite: Boolean) {
        synchronized(lock) {
            if (mediaIds.isEmpty()) {
                return
            }
            session.withDekCopy { dek ->
                val index = indexStore.load(dek)
                var changed = false
                val updatedItems = index.items.map { item ->
                    if (item.id in mediaIds && item.isFavorite != favorite) {
                        changed = true
                        item.copy(isFavorite = favorite)
                    } else {
                        item
                    }
                }
                if (changed) {
                    indexStore.saveAtomic(index.copy(items = updatedItems), dek)
                }
            }
        }
    }

    fun verifyIntegrity(onProgress: (Int, Int) -> Unit = { _, _ -> }): VaultIntegrityReport {
        synchronized(lock) {
            return session.withDekCopy { dek ->
                val index = indexStore.load(dek)
                val missingBlobs = mutableListOf<String>()
                val corruptBlobs = mutableListOf<String>()
                val missingThumbs = mutableListOf<String>()
                var validCount = 0
                var totalPhotoBytes = 0L
                var totalVideoBytes = 0L

                val total = index.items.size
                index.items.forEachIndexed { idx, item ->
                    onProgress(idx + 1, total)
                    val blob = fileStore.blobFile(item.id)
                    if (item.type == MediaType.PHOTO) {
                        totalPhotoBytes += item.plaintextSizeBytes
                    } else {
                        totalVideoBytes += item.plaintextSizeBytes
                    }
                    val purpose = if (item.type == MediaType.VIDEO) "video" else "photo"
                    if (!blob.isFile) {
                        missingBlobs.add(item.id)
                    } else {
                        val ok = if (item.isChunked) {
                            ChunkedStreamCipher.verifyFile(
                                file = blob,
                                dek = dek,
                                fileId = item.id,
                                purpose = purpose,
                                expectedPlaintextLength = item.plaintextSizeBytes,
                            )
                        } else {
                            try {
                                val bytes = blob.readBytes()
                                VaultCipher.verifyObjectHeaderAndDecrypt(bytes, dek, item.id, purpose)
                            } catch (_: Exception) {
                                false
                            }
                        }
                        if (ok) {
                            validCount++
                        } else {
                            corruptBlobs.add(item.id)
                        }
                    }

                    val thumb = fileStore.thumbFile(item.id)
                    if (!thumb.isFile) {
                        missingThumbs.add(item.id)
                    }
                }

                val indexedIds = index.items.map { it.id }.toSet()
                val orphanBlobs = fileStore.listBlobIds().filterNot { it in indexedIds }
                val orphanThumbs = fileStore.listThumbIds().filterNot { it in indexedIds }

                VaultIntegrityReport(
                    totalItems = total,
                    validItems = validCount,
                    missingBlobIds = missingBlobs,
                    corruptBlobIds = corruptBlobs,
                    missingThumbIds = missingThumbs,
                    orphanBlobIds = orphanBlobs,
                    orphanThumbIds = orphanThumbs,
                    totalPhotoBytes = totalPhotoBytes,
                    totalVideoBytes = totalVideoBytes,
                )
            }
        }
    }

    fun cleanupOrphans(orphanBlobIds: List<String>, orphanThumbIds: List<String>): Int {
        synchronized(lock) {
            return session.withDekCopy { dek ->
                val indexedIds = indexStore.load(dek).items.map { it.id }.toSet()
                var removed = 0
                for (id in orphanBlobIds) {
                    if (id !in indexedIds && fileStore.blobFile(id).delete()) {
                        removed++
                    }
                }
                for (id in orphanThumbIds) {
                    if (id !in indexedIds && fileStore.thumbFile(id).delete()) {
                        removed++
                    }
                }
                removed
            }
        }
    }

    fun exportBackup(
        backupPassphrase: CharArray,
        output: OutputStream,
        onProgress: (Long, Long) -> Unit = { _, _ -> },
    ) {
        synchronized(lock) {
            session.withDekCopy { dek ->
                BackupArchive.exportBackup(
                    fileStore = fileStore,
                    dek = dek,
                    backupPassphrase = backupPassphrase,
                    output = output,
                    kdfIterations = kdfIterations,
                    onProgress = onProgress,
                )
            }
        }
    }

    fun restoreBackup(
        backupPassphrase: CharArray,
        newDevicePin: CharArray,
        input: InputStream,
        onProgress: (Long) -> Unit = {},
    ) {
        synchronized(lock) {
            require(fileStore.vaultDir.name == "vault") {
                "Vault directory must be named 'vault', got '${fileStore.vaultDir.name}'"
            }
            validatePin(newDevicePin)
            val vaultRootDir = fileStore.vaultDir.parentFile
                ?: throw IllegalStateException("Vault directory has no parent directory: ${fileStore.vaultDir.path}")
            val result = BackupArchive.restoreBackupOverwrite(
                vaultRootDir = vaultRootDir,
                backupPassphrase = backupPassphrase,
                newDevicePin = newDevicePin,
                input = input,
                freeSpaceBytesProvider = { fileStore.freeSpaceBytes() },
                kdfIterations = kdfIterations,
                onProgress = onProgress,
            )
            try {
                session.unlock(result.restoredDek)
            } finally {
                KeyDerivation.zeroize(result.restoredDek)
            }
        }
    }

    private fun isInitializedInternal(): Boolean = headerStore.exists() && indexStore.exists()

    private fun refreshCover(album: VaultAlbum, items: List<VaultMediaItem>): VaultAlbum {
        val currentCoverValid = album.coverMediaId != null &&
            items.any { it.id == album.coverMediaId && it.albumId == album.id }
        return if (currentCoverValid) {
            album
        } else {
            album.copy(coverMediaId = items.firstOrNull { it.albumId == album.id }?.id)
        }
    }

    private fun validatePin(pin: CharArray) {
        require(pin.size in MIN_PIN_LENGTH..MAX_PIN_LENGTH && pin.all { it in '0'..'9' }) {
            "PIN must be $MIN_PIN_LENGTH to $MAX_PIN_LENGTH numeric digits"
        }
    }

    private companion object {
        const val HEADER_VERSION = 1
        const val MIN_PIN_LENGTH = 4
        const val MAX_PIN_LENGTH = 16
        const val LOCKOUT_THRESHOLD = 5
    }
}
