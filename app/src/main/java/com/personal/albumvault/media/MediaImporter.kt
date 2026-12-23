package com.personal.albumvault.media

import android.content.Context
import android.net.Uri
import com.personal.albumvault.core.crypto.ChunkedStreamCipher
import com.personal.albumvault.core.crypto.KeyDerivation
import com.personal.albumvault.core.crypto.VaultCipher
import com.personal.albumvault.core.model.MediaType
import com.personal.albumvault.core.model.PendingDeleteEntry
import com.personal.albumvault.core.model.VaultMediaItem
import com.personal.albumvault.core.storage.VaultRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

class MediaImporter(
    private val context: Context,
    private val repository: VaultRepository,
) {
    data class ImportProgress(
        val current: Int,
        val total: Int,
        val currentName: String,
    )

    data class ImportBatchResult(
        val imported: List<VaultMediaItem>,
        val pendingDeletes: List<PendingDeleteEntry>,
        val failedNames: List<String>,
        val pausedEarly: Boolean,
    )

    suspend fun importBatch(
        albumId: String,
        items: List<DeviceMediaItem>,
        shouldStop: () -> Boolean,
        onProgress: (ImportProgress) -> Unit,
    ): ImportBatchResult = withContext(Dispatchers.IO) {
        val fileStore = repository.fileStore
        fileStore.ensureDirectories()
        val stagingDir = File(fileStore.vaultDir, STAGING_DIR_NAME)
        if (stagingDir.exists()) stagingDir.deleteRecursively()

        val imported = mutableListOf<VaultMediaItem>()
        val pendingDeletes = mutableListOf<PendingDeleteEntry>()
        val failedNames = mutableListOf<String>()
        var pausedEarly = false

        try {
            for ((index, item) in items.withIndex()) {
                currentCoroutineContext().ensureActive()
                if (shouldStop()) {
                    pausedEarly = true
                    break
                }

                onProgress(
                    ImportProgress(
                        current = index + 1,
                        total = items.size,
                        currentName = item.displayName,
                    ),
                )

                val mediaId = UUID.randomUUID().toString()
                try {
                    val vaultItem = repository.session.withDekCopy { dek ->
                        importSingleItem(
                            item = item,
                            albumId = albumId,
                            mediaId = mediaId,
                            dek = dek,
                            stagingDir = stagingDir,
                        )
                    }
                    val pendingEntry = PendingDeleteEntry(
                        mediaId = mediaId,
                        contentUri = item.contentUri.toString(),
                        displayName = item.displayName,
                    )
                    repository.addImportedItems(listOf(vaultItem), listOf(pendingEntry))
                    imported += vaultItem
                    pendingDeletes += pendingEntry
                } catch (e: CancellationException) {
                    fileStore.deleteMediaFiles(mediaId)
                    throw e
                } catch (_: Exception) {
                    fileStore.deleteMediaFiles(mediaId)
                    failedNames += item.displayName
                }
            }
        } finally {
            if (stagingDir.exists()) {
                stagingDir.deleteRecursively()
            }
        }

        ImportBatchResult(
            imported = imported,
            pendingDeletes = pendingDeletes,
            failedNames = failedNames,
            pausedEarly = pausedEarly,
        )
    }

    private fun importSingleItem(
        item: DeviceMediaItem,
        albumId: String,
        mediaId: String,
        dek: ByteArray,
        stagingDir: File,
    ): VaultMediaItem {
        val fileStore = repository.fileStore
        val blobFile = fileStore.blobFile(mediaId)
        val thumbFile = fileStore.thumbFile(mediaId)
        val purpose = if (item.type == MediaType.VIDEO) "video" else "photo"

        val shouldForceChunked = item.type == MediaType.VIDEO ||
            item.sizeBytes > VaultCipher.LARGE_FILE_STREAM_THRESHOLD_BYTES

        val (actualPlaintextSize, usedChunked) = if (shouldForceChunked) {
            val written = encryptAndVerifyChunked(
                uri = item.contentUri,
                blobFile = blobFile,
                dek = dek,
                mediaId = mediaId,
                purpose = purpose,
                stagingDir = stagingDir,
            )
            written to true
        } else {
            encryptPhotoAuto(
                uri = item.contentUri,
                blobFile = blobFile,
                dek = dek,
                mediaId = mediaId,
                stagingDir = stagingDir,
            )
        }

        // Generate and verify encrypted thumbnail before returning so caller never deletes original early.
        val thumbBytes = if (item.type == MediaType.VIDEO) {
            ThumbnailDecoder.createVideoThumbnailJpeg(
                context = context,
                uri = item.contentUri,
                maxEdgePx = THUMB_MAX_EDGE_PX,
                quality = THUMB_JPEG_QUALITY,
            )
        } else {
            ThumbnailDecoder.createImageThumbnailJpeg(
                context = context,
                uri = item.contentUri,
                maxEdgePx = THUMB_MAX_EDGE_PX,
                quality = THUMB_JPEG_QUALITY,
            )
        }
        if (thumbBytes != null && thumbBytes.isNotEmpty()) {
            try {
                val encryptedThumb = VaultCipher.encryptObject(thumbBytes, dek, mediaId, purpose = "thumb")
                writeBytesAtomic(thumbFile, encryptedThumb)
                if (!thumbFile.isFile || thumbFile.length() != encryptedThumb.size.toLong()) {
                    throw IOException("Encrypted thumbnail size mismatch for $mediaId")
                }
                val writtenThumb = thumbFile.readBytes()
                if (!VaultCipher.verifyObjectHeaderAndDecrypt(writtenThumb, dek, mediaId, purpose = "thumb")) {
                    throw IOException("Encrypted thumbnail verification failed for $mediaId")
                }
            } catch (e: Exception) {
                thumbFile.delete()
                File(thumbFile.parentFile, "${thumbFile.name}.tmp").delete()
                throw e
            } finally {
                KeyDerivation.zeroize(thumbBytes)
            }
        }

        val nowMs = System.currentTimeMillis()
        return VaultMediaItem(
            id = mediaId,
            albumId = albumId,
            type = item.type,
            mimeType = item.mimeType,
            originalDisplayName = item.displayName,
            originalRelativePath = item.relativePath,
            originalDateTakenMs = item.dateTakenMs,
            originalDateModifiedSec = item.dateModifiedSec,
            width = item.width,
            height = item.height,
            durationMs = item.durationMs,
            plaintextSizeBytes = actualPlaintextSize,
            isChunked = usedChunked,
            createdAtMs = item.dateTakenMs ?: item.dateModifiedSec?.times(1_000L) ?: nowMs,
            importedAtMs = nowMs,
        )
    }

    private fun encryptPhotoAuto(
        uri: Uri,
        blobFile: File,
        dek: ByteArray,
        mediaId: String,
        stagingDir: File,
    ): Pair<Long, Boolean> {
        val threshold = VaultCipher.LARGE_FILE_STREAM_THRESHOLD_BYTES
        val afd = openAfdOrNull(uri)
        if (afd != null) {
            val afdLen = afd.length
            if (afdLen > threshold) {
                afd.close()
                val written = encryptAndVerifyChunked(
                    uri = uri,
                    blobFile = blobFile,
                    dek = dek,
                    mediaId = mediaId,
                    purpose = "photo",
                    stagingDir = stagingDir,
                )
                return written to true
            }
            val boundedPlaintext = afd.use { descriptor ->
                descriptor.createInputStream().use { input ->
                    readBounded(input, threshold)
                }
            }
            if (boundedPlaintext == null) {
                val written = encryptAndVerifyChunked(
                    uri = uri,
                    blobFile = blobFile,
                    dek = dek,
                    mediaId = mediaId,
                    purpose = "photo",
                    stagingDir = stagingDir,
                )
                return written to true
            }
            return try {
                encryptAndVerifyObject(boundedPlaintext, blobFile, dek, mediaId, purpose = "photo")
                boundedPlaintext.size.toLong() to false
            } finally {
                KeyDerivation.zeroize(boundedPlaintext)
            }
        }

        val inputStream = context.contentResolver.openInputStream(uri)
            ?: throw IOException("Unable to open input stream for $uri")
        val boundedPlaintext = inputStream.use { input ->
            readBounded(input, threshold)
        }

        if (boundedPlaintext == null) {
            val written = encryptAndVerifyChunked(
                uri = uri,
                blobFile = blobFile,
                dek = dek,
                mediaId = mediaId,
                purpose = "photo",
                stagingDir = stagingDir,
            )
            return written to true
        }
        return try {
            encryptAndVerifyObject(boundedPlaintext, blobFile, dek, mediaId, purpose = "photo")
            boundedPlaintext.size.toLong() to false
        } finally {
            KeyDerivation.zeroize(boundedPlaintext)
        }
    }

    private fun encryptAndVerifyObject(
        plaintext: ByteArray,
        blobFile: File,
        dek: ByteArray,
        mediaId: String,
        purpose: String,
    ) {
        val encrypted = VaultCipher.encryptObject(plaintext, dek, mediaId, purpose)
        writeBytesAtomic(blobFile, encrypted)
        if (!blobFile.isFile || blobFile.length() != encrypted.size.toLong()) {
            throw IOException("Encrypted blob size mismatch for $mediaId")
        }
        val writtenBytes = blobFile.readBytes()
        if (!VaultCipher.verifyObjectHeaderAndDecrypt(writtenBytes, dek, mediaId, purpose)) {
            throw IOException("Encrypted object verification failed for $mediaId")
        }
    }

    private fun encryptAndVerifyChunked(
        uri: Uri,
        blobFile: File,
        dek: ByteArray,
        mediaId: String,
        purpose: String,
        stagingDir: File,
    ): Long {
        val tmpBlob = File(blobFile.parentFile, "${blobFile.name}.tmp")
        var plaintextWritten = 0L
        try {
            val afd = openAfdOrNull(uri)
            if (afd != null) {
                afd.use { descriptor ->
                    val afdLength = descriptor.length
                    val knownLength = if (afdLength >= 0L) afdLength else null
                    val stage = if (knownLength == null) ensureDir(stagingDir) else null
                    descriptor.createInputStream().use { input ->
                        plaintextWritten = writeChunkedStreamToTmp(
                            input = input,
                            tmpBlob = tmpBlob,
                            dek = dek,
                            mediaId = mediaId,
                            purpose = purpose,
                            knownPlaintextLength = knownLength,
                            stagingDir = stage,
                        )
                    }
                }
            } else {
                val input = context.contentResolver.openInputStream(uri)
                    ?: throw IOException("Unable to open input stream for $uri")
                input.use { stream ->
                    plaintextWritten = writeChunkedStreamToTmp(
                        input = stream,
                        tmpBlob = tmpBlob,
                        dek = dek,
                        mediaId = mediaId,
                        purpose = purpose,
                        knownPlaintextLength = null,
                        stagingDir = ensureDir(stagingDir),
                    )
                }
            }

            moveAtomicOrReplace(tmpBlob, blobFile)

            val expectedSize = ChunkedStreamCipher.expectedCiphertextSize(plaintextWritten)
            if (!blobFile.isFile || blobFile.length() != expectedSize) {
                throw IOException(
                    "Encrypted VLTV size mismatch for $mediaId: expected $expectedSize, actual ${blobFile.length()}",
                )
            }
            if (!ChunkedStreamCipher.verifyFile(blobFile, dek, mediaId, purpose, expectedPlaintextLength = plaintextWritten)) {
                throw IOException("Encrypted VLTV verification failed for $mediaId")
            }
            return plaintextWritten
        } catch (e: Exception) {
            tmpBlob.delete()
            blobFile.delete()
            throw e
        }
    }

    private fun writeChunkedStreamToTmp(
        input: InputStream,
        tmpBlob: File,
        dek: ByteArray,
        mediaId: String,
        purpose: String,
        knownPlaintextLength: Long?,
        stagingDir: File?,
    ): Long {
        val parent = tmpBlob.parentFile
            ?: throw IOException("Blob target has no parent directory: ${tmpBlob.path}")
        if (!parent.exists() && !parent.mkdirs()) {
            throw IOException("Failed to create blobs directory: ${parent.absolutePath}")
        }
        return FileOutputStream(tmpBlob).use { fos ->
            val buffered = BufferedOutputStream(fos)
            val written = ChunkedStreamCipher.encryptStream(
                input = input,
                output = buffered,
                dek = dek,
                fileId = mediaId,
                purpose = purpose,
                knownPlaintextLength = knownPlaintextLength,
                stagingDir = stagingDir,
            )
            buffered.flush()
            fos.fd.sync()
            written
        }
    }

    private fun writeBytesAtomic(target: File, bytes: ByteArray) {
        val parent = target.parentFile
            ?: throw IOException("Target file has no parent directory: ${target.path}")
        if (!parent.exists() && !parent.mkdirs()) {
            throw IOException("Failed to create directory: ${parent.absolutePath}")
        }
        val tmpFile = File(parent, "${target.name}.tmp")
        try {
            FileOutputStream(tmpFile).use { fos ->
                fos.write(bytes)
                fos.flush()
                fos.fd.sync()
            }
            moveAtomicOrReplace(tmpFile, target)
        } catch (e: Exception) {
            tmpFile.delete()
            throw e
        }
    }

    private fun moveAtomicOrReplace(source: File, destination: File) {
        try {
            Files.move(
                source.toPath(),
                destination.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            fallbackReplace(source, destination)
        } catch (_: UnsupportedOperationException) {
            fallbackReplace(source, destination)
        }
    }

    private fun fallbackReplace(source: File, destination: File) {
        if (source.renameTo(destination)) return
        if (destination.exists() && !destination.delete()) {
            throw IOException("Failed to replace existing file: ${destination.absolutePath}")
        }
        if (!source.renameTo(destination)) {
            throw IOException("Failed to move ${source.absolutePath} to ${destination.absolutePath}")
        }
    }

    private fun openAfdOrNull(uri: Uri) = try {
        context.contentResolver.openAssetFileDescriptor(uri, "r")
    } catch (_: Exception) {
        null
    }

    private fun readBounded(input: InputStream, maxBytes: Long): ByteArray? {
        val out = ZeroizingByteArrayOutputStream()
        val buf = ByteArray(STREAM_BUFFER_SIZE)
        var total = 0L
        return try {
            while (true) {
                val n = input.read(buf)
                if (n == -1) break
                total += n.toLong()
                if (total > maxBytes) {
                    return null
                }
                out.write(buf, 0, n)
            }
            out.toByteArray()
        } finally {
            KeyDerivation.zeroize(buf)
            out.zeroizeAndReset()
        }
    }

    private fun ensureDir(dir: File): File {
        if (!dir.exists() && !dir.mkdirs()) {
            throw IOException("Failed to create staging directory: ${dir.absolutePath}")
        }
        return dir
    }

    private class ZeroizingByteArrayOutputStream : ByteArrayOutputStream() {
        fun zeroizeAndReset() {
            KeyDerivation.zeroize(buf)
            reset()
        }
    }

    private companion object {
        const val STAGING_DIR_NAME = "stage_tmp"
        const val STREAM_BUFFER_SIZE = 65_536
        const val THUMB_MAX_EDGE_PX = 360
        const val THUMB_JPEG_QUALITY = 80
    }
}
