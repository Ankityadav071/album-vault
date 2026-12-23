package com.personal.albumvault.core.storage

import com.personal.albumvault.core.crypto.KeyDerivation
import com.personal.albumvault.core.crypto.VaultCipher
import com.personal.albumvault.core.crypto.WrappedKey
import com.personal.albumvault.core.model.VaultHeader
import com.personal.albumvault.core.model.VaultIndex
import kotlinx.serialization.SerializationException
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.util.Base64

object BackupArchive {
    const val MIN_PASSPHRASE_LENGTH = 10
    const val MAGIC = "VLTB"

    class BackupException(message: String, cause: Throwable? = null) : Exception(message, cause)

    data class RestoreResult(
        val restoredDek: ByteArray,
        val newHeader: VaultHeader,
        val itemCount: Int,
        val albumCount: Int,
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is RestoreResult) return false
            return restoredDek.contentEquals(other.restoredDek) &&
                newHeader == other.newHeader &&
                itemCount == other.itemCount &&
                albumCount == other.albumCount
        }

        override fun hashCode(): Int {
            var result = restoredDek.contentHashCode()
            result = 31 * result + newHeader.hashCode()
            result = 31 * result + itemCount
            result = 31 * result + albumCount
            return result
        }
    }

    private const val FORMAT_VERSION = 1
    private const val ENTRY_END_OF_ARCHIVE: Byte = 0
    private const val ENTRY_INDEX: Byte = 1
    private const val ENTRY_BLOB: Byte = 2
    private const val ENTRY_THUMB: Byte = 3

    private const val INDEX_FILE_NAME = "index.bin"
    private const val BIN_SUFFIX = ".bin"
    private const val LIVE_VAULT_DIR_NAME = "vault"
    private const val STAGING_DIR_NAME = "vault_restore_tmp"
    private const val OLD_VAULT_DIR_NAME = "vault_old_tmp"

    private const val STREAM_BUFFER_SIZE = 64 * 1024
    private const val SPACE_RECHECK_INTERVAL_BYTES = 4L * 1024L * 1024L
    private const val SHA256_BYTES = 32
    private const val WRAP_IV_BYTES = 12
    private const val MIN_WRAPPED_DEK_BYTES = 17 // 16-byte GCM tag + >=1 byte payload
    private const val MAX_WRAPPED_DEK_BYTES = 1024
    private const val MAX_ENTRY_NAME_BYTES = 512
    private const val MAX_KDF_ITERATIONS = 5_000_000
    private const val MIN_PIN_LENGTH = 4
    private const val MAX_PIN_LENGTH = 16

    private val MAGIC_BYTES: ByteArray
        get() = MAGIC.toByteArray(Charsets.UTF_8)

    private val EMPTY_SHA256: ByteArray by lazy {
        MessageDigest.getInstance("SHA-256").digest()
    }

    private data class ExportEntry(
        val type: Byte,
        val name: String,
        val file: File,
        val size: Long,
    )

    fun exportBackup(
        fileStore: VaultFileStore,
        dek: ByteArray,
        backupPassphrase: CharArray,
        output: OutputStream,
        kdfIterations: Int = KeyDerivation.DEFAULT_KDF_ITERATIONS,
        onProgress: (Long, Long) -> Unit = { _, _ -> },
    ) {
        validateBackupPassphrase(backupPassphrase)
        if (dek.size != KeyDerivation.KEY_LENGTH_BYTES) {
            throw BackupException("Invalid DEK length: ${dek.size}")
        }
        validateKdfIterations(kdfIterations)

        val entries = collectExportEntries(fileStore)
        val totalBytes = entries.sumOf { it.size }

        val passphraseCopy = backupPassphrase.copyOf()
        var kek: ByteArray? = null
        try {
            val salt = KeyDerivation.generateRandomBytes(KeyDerivation.SALT_LENGTH_BYTES)
            kek = KeyDerivation.deriveKek(passphraseCopy, salt, kdfIterations)
            val wrapped = VaultCipher.wrapKey(dek, kek, VaultCipher.BACKUP_WRAP_AAD)

            val dos = DataOutputStream(BufferedOutputStream(output, STREAM_BUFFER_SIZE))
            // Header: MAGIC(4) | version(1) | kdfIterations(4) | salt(16) | wrapIv(12) | wrappedDekLen(4) | wrappedDek
            dos.write(MAGIC_BYTES)
            dos.writeByte(FORMAT_VERSION)
            dos.writeInt(kdfIterations)
            dos.write(salt)
            dos.write(wrapped.iv)
            dos.writeInt(wrapped.ciphertext.size)
            dos.write(wrapped.ciphertext)

            val buffer = ByteArray(STREAM_BUFFER_SIZE)
            var bytesWritten = 0L

            for (entry in entries) {
                val nameBytes = entry.name.toByteArray(Charsets.UTF_8)
                if (nameBytes.size > MAX_ENTRY_NAME_BYTES) {
                    throw BackupException("Entry name exceeds maximum length: ${entry.name}")
                }
                val (pass1Size, expectedSha256) = computeFileSha256(entry.file, buffer)
                if (pass1Size != entry.size) {
                    throw BackupException("File size changed during export: ${entry.name}")
                }

                dos.writeByte(entry.type.toInt())
                dos.writeShort(nameBytes.size)
                dos.write(nameBytes)
                dos.writeLong(pass1Size)
                dos.write(expectedSha256)

                val digest = MessageDigest.getInstance("SHA-256")
                var entryWritten = 0L
                FileInputStream(entry.file).use { fis ->
                    while (true) {
                        val read = fis.read(buffer)
                        if (read == -1) break
                        digest.update(buffer, 0, read)
                        dos.write(buffer, 0, read)
                        entryWritten += read
                        bytesWritten += read
                        onProgress(bytesWritten, totalBytes)
                    }
                }
                if (entryWritten != pass1Size || !MessageDigest.isEqual(digest.digest(), expectedSha256)) {
                    throw BackupException("File changed while streaming backup entry: ${entry.name}")
                }
            }

            if (totalBytes == 0L) {
                onProgress(0L, 0L)
            }

            // END_OF_ARCHIVE entry
            dos.writeByte(ENTRY_END_OF_ARCHIVE.toInt())
            dos.writeShort(0)
            dos.writeLong(0L)
            dos.write(EMPTY_SHA256)
            dos.flush()
        } catch (e: BackupException) {
            throw e
        } catch (e: GeneralSecurityException) {
            throw BackupException("Failed to encrypt backup header", e)
        } catch (e: IOException) {
            throw BackupException("I/O error while exporting backup", e)
        } finally {
            KeyDerivation.zeroize(kek)
            KeyDerivation.zeroize(passphraseCopy)
        }
    }

    fun restoreBackupOverwrite(
        vaultRootDir: File,
        backupPassphrase: CharArray,
        newDevicePin: CharArray,
        input: InputStream,
        freeSpaceBytesProvider: () -> Long,
        kdfIterations: Int = KeyDerivation.DEFAULT_KDF_ITERATIONS,
        onProgress: (Long) -> Unit = {},
    ): RestoreResult {
        validateBackupPassphrase(backupPassphrase)
        validateDevicePin(newDevicePin)
        validateKdfIterations(kdfIterations)

        val liveVaultDir = File(vaultRootDir, LIVE_VAULT_DIR_NAME)
        val stagingDir = File(vaultRootDir, STAGING_DIR_NAME)
        val oldVaultDir = File(vaultRootDir, OLD_VAULT_DIR_NAME)

        val passphraseCopy = backupPassphrase.copyOf()
        val pinCopy = newDevicePin.copyOf()
        var backupKek: ByteArray? = null
        var pinKek: ByteArray? = null
        var restoredDek: ByteArray? = null
        var succeeded = false

        try {
            if (!vaultRootDir.exists() && !vaultRootDir.mkdirs()) {
                throw BackupException("Failed to create vault root directory: ${vaultRootDir.absolutePath}")
            }
            if (!vaultRootDir.isDirectory) {
                throw BackupException("Vault root path is not a directory: ${vaultRootDir.absolutePath}")
            }

            if (stagingDir.exists() && !stagingDir.deleteRecursively()) {
                throw BackupException("Failed to clear stale staging directory: ${stagingDir.absolutePath}")
            }
            val stagingStore = VaultFileStore(stagingDir)
            stagingStore.ensureDirectories()

            val dis = DataInputStream(BufferedInputStream(input, STREAM_BUFFER_SIZE))

            // Parse & authenticate header
            val magicBuf = ByteArray(MAGIC_BYTES.size)
            readFullyOrThrow(dis, magicBuf, "Truncated backup header magic")
            if (!magicBuf.contentEquals(MAGIC_BYTES)) {
                throw BackupException("Invalid backup archive magic")
            }

            val version = readUnsignedByteOrThrow(dis, "Truncated backup header version")
            if (version != FORMAT_VERSION) {
                throw BackupException("Unsupported backup archive version: $version")
            }

            val archiveKdfIterations = readIntOrThrow(dis, "Truncated backup KDF iterations")
            if (archiveKdfIterations !in 1..MAX_KDF_ITERATIONS) {
                throw BackupException("Invalid backup KDF iterations: $archiveKdfIterations")
            }

            val salt = ByteArray(KeyDerivation.SALT_LENGTH_BYTES)
            readFullyOrThrow(dis, salt, "Truncated backup KDF salt")

            val wrapIv = ByteArray(WRAP_IV_BYTES)
            readFullyOrThrow(dis, wrapIv, "Truncated backup wrap IV")

            val wrappedDekLen = readIntOrThrow(dis, "Truncated wrapped DEK length")
            if (wrappedDekLen !in MIN_WRAPPED_DEK_BYTES..MAX_WRAPPED_DEK_BYTES) {
                throw BackupException("Invalid wrapped DEK length: $wrappedDekLen")
            }

            val wrappedDek = ByteArray(wrappedDekLen)
            readFullyOrThrow(dis, wrappedDek, "Truncated wrapped DEK")

            backupKek = KeyDerivation.deriveKek(passphraseCopy, salt, archiveKdfIterations)
            restoredDek = try {
                VaultCipher.unwrapKey(
                    wrapped = WrappedKey(iv = wrapIv, ciphertext = wrappedDek),
                    kek = backupKek,
                    aad = VaultCipher.BACKUP_WRAP_AAD,
                )
            } catch (e: GeneralSecurityException) {
                throw BackupException("Invalid backup passphrase or corrupted backup header", e)
            } finally {
                KeyDerivation.zeroize(backupKek)
                backupKek = null
                KeyDerivation.zeroize(passphraseCopy)
            }

            if (restoredDek.size != KeyDerivation.KEY_LENGTH_BYTES) {
                throw BackupException("Unwrapped DEK has invalid length: ${restoredDek.size}")
            }

            // Stream entries into stagingDir
            val buffer = ByteArray(STREAM_BUFFER_SIZE)
            val stagedBlobIds = mutableSetOf<String>()
            val stagedThumbIds = mutableSetOf<String>()
            var seenIndex = false
            var seenEnd = false
            var totalBytesRead = 0L

            val canonicalBlobsDir = stagingStore.blobsDir.canonicalFile
            val canonicalThumbsDir = stagingStore.thumbsDir.canonicalFile

            while (true) {
                val entryTypeRaw = dis.read()
                if (entryTypeRaw == -1) {
                    throw BackupException("Unexpected end of archive before END_OF_ARCHIVE")
                }
                val entryType = entryTypeRaw.toByte()

                val nameLen = readUnsignedShortOrThrow(dis, "Truncated entry name length")
                if (nameLen > MAX_ENTRY_NAME_BYTES) {
                    throw BackupException("Entry name length exceeds limit: $nameLen")
                }
                val nameBytes = ByteArray(nameLen)
                if (nameLen > 0) {
                    readFullyOrThrow(dis, nameBytes, "Truncated entry name")
                }
                val entryName = decodeStrictUtf8(nameBytes)

                val entrySize = readLongOrThrow(dis, "Truncated entry size for '$entryName'")
                if (entrySize < 0L) {
                    throw BackupException("Negative entry size for '$entryName': $entrySize")
                }

                val expectedSha256 = ByteArray(SHA256_BYTES)
                readFullyOrThrow(dis, expectedSha256, "Truncated entry checksum for '$entryName'")

                if (entryType == ENTRY_END_OF_ARCHIVE) {
                    if (nameLen != 0 || entrySize != 0L) {
                        throw BackupException("Malformed END_OF_ARCHIVE entry")
                    }
                    if (!MessageDigest.isEqual(expectedSha256, EMPTY_SHA256)) {
                        throw BackupException("Invalid END_OF_ARCHIVE checksum")
                    }
                    if (dis.read() != -1) {
                        throw BackupException("Unexpected trailing bytes after END_OF_ARCHIVE")
                    }
                    seenEnd = true
                    break
                }

                val targetFile = when (entryType) {
                    ENTRY_INDEX -> {
                        if (entryName != INDEX_FILE_NAME) {
                            throw BackupException("Invalid INDEX entry name: '$entryName'")
                        }
                        if (seenIndex) {
                            throw BackupException("Duplicate INDEX entry in backup archive")
                        }
                        seenIndex = true
                        File(stagingDir, INDEX_FILE_NAME)
                    }

                    ENTRY_BLOB -> {
                        val mediaId = validateBinEntryName(entryName)
                        if (!stagedBlobIds.add(mediaId)) {
                            throw BackupException("Duplicate BLOB entry in backup archive: '$entryName'")
                        }
                        resolveAndVerifyChild(stagingStore.blobFile(mediaId), canonicalBlobsDir, entryName)
                    }

                    ENTRY_THUMB -> {
                        val mediaId = validateBinEntryName(entryName)
                        if (!stagedThumbIds.add(mediaId)) {
                            throw BackupException("Duplicate THUMB entry in backup archive: '$entryName'")
                        }
                        resolveAndVerifyChild(stagingStore.thumbFile(mediaId), canonicalThumbsDir, entryName)
                    }

                    else -> throw BackupException("Unknown backup entry type: $entryTypeRaw")
                }

                checkFreeSpace(freeSpaceBytesProvider, entrySize, entryName)

                val digest = MessageDigest.getInstance("SHA-256")
                var remaining = entrySize
                var sinceLastSpaceCheck = 0L

                FileOutputStream(targetFile).use { fos ->
                    while (remaining > 0L) {
                        if (sinceLastSpaceCheck >= SPACE_RECHECK_INTERVAL_BYTES) {
                            checkFreeSpace(freeSpaceBytesProvider, remaining, entryName)
                            sinceLastSpaceCheck = 0L
                        }
                        val toRead = minOf(buffer.size.toLong(), remaining).toInt()
                        val read = dis.read(buffer, 0, toRead)
                        if (read == -1) {
                            throw BackupException("Truncated backup entry: '$entryName'")
                        }
                        digest.update(buffer, 0, read)
                        fos.write(buffer, 0, read)
                        remaining -= read
                        sinceLastSpaceCheck += read
                        totalBytesRead += read
                        onProgress(totalBytesRead)
                    }
                    fos.flush()
                    fos.fd.sync()
                }

                val actualSha256 = digest.digest()
                if (!MessageDigest.isEqual(actualSha256, expectedSha256)) {
                    throw BackupException("Checksum mismatch for backup entry: '$entryName'")
                }
            }

            if (!seenEnd) {
                throw BackupException("Missing END_OF_ARCHIVE marker")
            }
            if (!seenIndex) {
                throw BackupException("Backup archive is missing $INDEX_FILE_NAME")
            }

            // Verify staged index decrypts cleanly with the unwrapped DEK
            val index: VaultIndex = try {
                IndexStore(stagingDir).load(restoredDek)
            } catch (e: Exception) {
                throw BackupException("Failed to decrypt or parse restored index.bin", e)
            }

            // Verify every media item in the index has a staged blob file
            for (item in index.items) {
                val blobFile = try {
                    stagingStore.blobFile(item.id)
                } catch (e: IllegalArgumentException) {
                    throw BackupException("Invalid media item id in restored index: '${item.id}'", e)
                }
                if (item.id !in stagedBlobIds || !blobFile.isFile) {
                    throw BackupException("Backup archive is missing blob for media item: '${item.id}'")
                }
            }

            // Strip source-device pendingDeletes so MediaStore row IDs cannot collide on a restored device.
            if (index.pendingDeletes.isNotEmpty()) {
                IndexStore(stagingDir).saveAtomic(index.copy(pendingDeletes = emptyList()), restoredDek)
                val prevIndexFile = File(stagingDir, "$INDEX_FILE_NAME.prev")
                if (prevIndexFile.exists() && !prevIndexFile.delete()) {
                    throw BackupException("Failed to remove staged backup index containing stale pending deletes")
                }
            }

            // Wrap restored DEK with the new device PIN and write header.json into stagingDir
            val pinSalt = KeyDerivation.generateRandomBytes(KeyDerivation.SALT_LENGTH_BYTES)
            pinKek = KeyDerivation.deriveKek(pinCopy, pinSalt, kdfIterations)
            val pinWrapped = VaultCipher.wrapKey(restoredDek, pinKek, VaultCipher.HEADER_WRAP_AAD)
            KeyDerivation.zeroize(pinKek)
            pinKek = null
            KeyDerivation.zeroize(pinCopy)

            val newHeader = VaultHeader(
                version = FORMAT_VERSION,
                kdfIterations = kdfIterations,
                saltB64 = Base64.getEncoder().encodeToString(pinSalt),
                pinWrapIvB64 = Base64.getEncoder().encodeToString(pinWrapped.iv),
                pinWrapCiphertextB64 = Base64.getEncoder().encodeToString(pinWrapped.ciphertext),
            )
            HeaderStore(stagingDir).saveAtomic(newHeader)

            // Atomically swap vault_restore_tmp into vault/
            swapVaultDirectories(
                liveVaultDir = liveVaultDir,
                stagingDir = stagingDir,
                oldVaultDir = oldVaultDir,
            )

            succeeded = true
            return RestoreResult(
                restoredDek = restoredDek,
                newHeader = newHeader,
                itemCount = index.items.size,
                albumCount = index.albums.size,
            )
        } catch (e: BackupException) {
            throw e
        } catch (e: GeneralSecurityException) {
            throw BackupException("Cryptographic failure during restore", e)
        } catch (e: IOException) {
            throw BackupException("I/O error during restore", e)
        } finally {
            KeyDerivation.zeroize(backupKek)
            KeyDerivation.zeroize(pinKek)
            KeyDerivation.zeroize(passphraseCopy)
            KeyDerivation.zeroize(pinCopy)
            if (!succeeded) {
                KeyDerivation.zeroize(restoredDek)
            }
            if (stagingDir.exists()) {
                stagingDir.deleteRecursively()
            }
        }
    }

    private fun collectExportEntries(fileStore: VaultFileStore): List<ExportEntry> {
        val indexFile = File(fileStore.vaultDir, INDEX_FILE_NAME)
        if (!indexFile.isFile) {
            throw BackupException("Canonical $INDEX_FILE_NAME not found in ${fileStore.vaultDir.absolutePath}")
        }

        val entries = mutableListOf<ExportEntry>()
        entries += ExportEntry(
            type = ENTRY_INDEX,
            name = INDEX_FILE_NAME,
            file = indexFile,
            size = indexFile.length(),
        )

        for (blobId in fileStore.listBlobIds()) {
            val file = fileStore.blobFile(blobId)
            if (file.isFile) {
                entries += ExportEntry(
                    type = ENTRY_BLOB,
                    name = "$blobId$BIN_SUFFIX",
                    file = file,
                    size = file.length(),
                )
            }
        }

        for (thumbId in fileStore.listThumbIds()) {
            val file = fileStore.thumbFile(thumbId)
            if (file.isFile) {
                entries += ExportEntry(
                    type = ENTRY_THUMB,
                    name = "$thumbId$BIN_SUFFIX",
                    file = file,
                    size = file.length(),
                )
            }
        }

        return entries
    }

    private fun computeFileSha256(file: File, buffer: ByteArray): Pair<Long, ByteArray> {
        val digest = MessageDigest.getInstance("SHA-256")
        var total = 0L
        FileInputStream(file).use { fis ->
            while (true) {
                val read = fis.read(buffer)
                if (read == -1) break
                digest.update(buffer, 0, read)
                total += read
            }
        }
        return total to digest.digest()
    }

    private fun validateBackupPassphrase(passphrase: CharArray) {
        if (passphrase.size < MIN_PASSPHRASE_LENGTH) {
            throw BackupException(
                "Backup passphrase must be at least $MIN_PASSPHRASE_LENGTH characters",
            )
        }
    }

    private fun validateDevicePin(pin: CharArray) {
        if (pin.size !in MIN_PIN_LENGTH..MAX_PIN_LENGTH || pin.any { it !in '0'..'9' }) {
            throw BackupException(
                "New device PIN must be $MIN_PIN_LENGTH to $MAX_PIN_LENGTH numeric digits",
            )
        }
    }

    private fun validateKdfIterations(kdfIterations: Int) {
        if (kdfIterations !in 1..MAX_KDF_ITERATIONS) {
            throw BackupException("Invalid KDF iterations: $kdfIterations")
        }
    }

    private fun validateBinEntryName(entryName: String): String {
        if (
            entryName.isBlank() ||
            !entryName.endsWith(BIN_SUFFIX) ||
            '/' in entryName ||
            '\\' in entryName ||
            ".." in entryName ||
            '\u0000' in entryName
        ) {
            throw BackupException("Invalid backup entry name: '$entryName'")
        }
        val mediaId = entryName.removeSuffix(BIN_SUFFIX)
        if (mediaId.isBlank() || mediaId == ".") {
            throw BackupException("Invalid backup entry media ID in: '$entryName'")
        }
        return mediaId
    }

    private fun resolveAndVerifyChild(candidate: File, canonicalParent: File, entryName: String): File {
        val canonicalCandidate = candidate.canonicalFile
        if (canonicalCandidate.parentFile != canonicalParent) {
            throw BackupException("Backup entry escapes target directory: '$entryName'")
        }
        return candidate
    }

    private fun decodeStrictUtf8(bytes: ByteArray): String {
        return try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        } catch (e: CharacterCodingException) {
            throw BackupException("Invalid UTF-8 in backup entry name", e)
        }
    }

    private fun checkFreeSpace(
        freeSpaceBytesProvider: () -> Long,
        requiredBytes: Long,
        entryName: String,
    ) {
        val available = freeSpaceBytesProvider()
        if (available < requiredBytes) {
            throw BackupException(
                "Insufficient free space to restore '$entryName': need $requiredBytes bytes, have $available bytes",
            )
        }
    }

    private fun swapVaultDirectories(
        liveVaultDir: File,
        stagingDir: File,
        oldVaultDir: File,
    ) {
        if (oldVaultDir.exists() && !oldVaultDir.deleteRecursively()) {
            throw BackupException("Failed to clean stale backup directory: ${oldVaultDir.absolutePath}")
        }

        var movedLiveToOld = false
        try {
            if (liveVaultDir.exists()) {
                moveDirectory(liveVaultDir, oldVaultDir)
                movedLiveToOld = true
            }
            moveDirectory(stagingDir, liveVaultDir)
        } catch (e: Exception) {
            if (movedLiveToOld && !liveVaultDir.exists() && oldVaultDir.exists()) {
                try {
                    moveDirectory(oldVaultDir, liveVaultDir)
                } catch (_: Exception) {
                    // Preserve original failure as primary error.
                }
            }
            throw BackupException("Failed to atomically swap restored vault into place", e)
        }

        if (oldVaultDir.exists()) {
            oldVaultDir.deleteRecursively()
        }
    }

    private fun moveDirectory(source: File, destination: File) {
        try {
            Files.move(
                source.toPath(),
                destination.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            if (!source.renameTo(destination)) {
                throw IOException("Failed to move directory ${source.absolutePath} to ${destination.absolutePath}")
            }
        } catch (_: UnsupportedOperationException) {
            if (!source.renameTo(destination)) {
                throw IOException("Failed to move directory ${source.absolutePath} to ${destination.absolutePath}")
            }
        }
    }

    private fun readFullyOrThrow(dis: DataInputStream, target: ByteArray, message: String) {
        try {
            dis.readFully(target)
        } catch (e: EOFException) {
            throw BackupException(message, e)
        }
    }

    private fun readUnsignedByteOrThrow(dis: DataInputStream, message: String): Int {
        return try {
            dis.readUnsignedByte()
        } catch (e: EOFException) {
            throw BackupException(message, e)
        }
    }

    private fun readUnsignedShortOrThrow(dis: DataInputStream, message: String): Int {
        return try {
            dis.readUnsignedShort()
        } catch (e: EOFException) {
            throw BackupException(message, e)
        }
    }

    private fun readIntOrThrow(dis: DataInputStream, message: String): Int {
        return try {
            dis.readInt()
        } catch (e: EOFException) {
            throw BackupException(message, e)
        }
    }

    private fun readLongOrThrow(dis: DataInputStream, message: String): Long {
        return try {
            dis.readLong()
        } catch (e: EOFException) {
            throw BackupException(message, e)
        }
    }
}
