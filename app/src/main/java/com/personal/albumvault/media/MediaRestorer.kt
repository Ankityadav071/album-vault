package com.personal.albumvault.media

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.personal.albumvault.core.crypto.ChunkedStreamCipher
import com.personal.albumvault.core.crypto.KeyDerivation
import com.personal.albumvault.core.crypto.VaultCipher
import com.personal.albumvault.core.model.MediaType
import com.personal.albumvault.core.model.VaultMediaItem
import com.personal.albumvault.core.storage.VaultRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

class MediaRestorer(
    private val context: Context,
    private val repository: VaultRepository,
) {
    data class RestoreItemResult(
        val succeededIds: List<String>,
        val failedIds: List<String>,
    )

    /**
     * Exports the requested vault items back to `MediaStore`.
     *
     * Items reported in [RestoreItemResult.succeededIds] have already been flushed and published
     * to `MediaStore`. If [removeFromVault] is `true`, vault deletion is attempted in `finally`,
     * but a vault lock or deletion failure will never mask a [CancellationException] or discard
     * the returned [RestoreItemResult].
     */
    suspend fun unhideItems(
        items: List<VaultMediaItem>,
        removeFromVault: Boolean,
        onProgress: (Int, Int) -> Unit,
    ): RestoreItemResult = withContext(Dispatchers.IO) {
        val succeededIds = mutableListOf<String>()
        val failedIds = mutableListOf<String>()

        try {
            for ((index, item) in items.withIndex()) {
                currentCoroutineContext().ensureActive()
                onProgress(index + 1, items.size)

                val restored = try {
                    restoreSingleItem(item)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    false
                }

                if (restored) {
                    succeededIds += item.id
                } else {
                    failedIds += item.id
                }
            }
        } finally {
            if (removeFromVault && succeededIds.isNotEmpty() && repository.session.isUnlocked) {
                try {
                    repository.deleteItems(succeededIds.toSet())
                } catch (_: Exception) {
                    // Items in succeededIds are already flushed and published to MediaStore;
                    // do not mask an unwinding CancellationException or discard RestoreItemResult.
                }
            }
        }

        RestoreItemResult(
            succeededIds = succeededIds,
            failedIds = failedIds,
        )
    }

    private fun restoreSingleItem(item: VaultMediaItem): Boolean {
        val resolver = context.contentResolver
        val blobFile = repository.fileStore.blobFile(item.id)
        if (!blobFile.isFile) {
            return false
        }

        val collection = collectionUri(item.type)
        val displayName = item.originalDisplayName.ifBlank { defaultDisplayName(item) }
        val mimeType = item.mimeType.ifBlank {
            if (item.type == MediaType.VIDEO) DEFAULT_VIDEO_MIME else DEFAULT_IMAGE_MIME
        }
        val relativePath = item.originalRelativePath
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: defaultRelativePath(item.type)

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            item.originalDateTakenMs?.let { put(dateTakenColumn(item.type), it) }
            item.originalDateModifiedSec?.let { put(MediaStore.MediaColumns.DATE_MODIFIED, it) }
        }

        var legacyTargetFile: File? = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
            values.put(MediaStore.MediaColumns.IS_PENDING, 1)
        } else {
            val targetFile = createLegacyTargetFile(item.type, relativePath, displayName)
            legacyTargetFile = targetFile
            @Suppress("DEPRECATION")
            values.put(MediaStore.MediaColumns.DATA, targetFile.absolutePath)
        }

        val insertedUri: Uri = resolver.insert(collection, values)
            ?: throw IOException("MediaStore insert returned null for ${item.id}")

        try {
            val purpose = if (item.type == MediaType.VIDEO) "video" else "photo"
            val outStream = resolver.openOutputStream(insertedUri)
                ?: throw IOException("Unable to open MediaStore output stream for $insertedUri")

            outStream.use { out ->
                val written = repository.session.withDekCopy { dek ->
                    streamDecryptedToOutput(
                        blobFile = blobFile,
                        item = item,
                        dek = dek,
                        purpose = purpose,
                        out = out,
                    )
                }
                if (written != item.plaintextSizeBytes) {
                    throw IOException(
                        "Restored byte count mismatch for ${item.id}: expected ${item.plaintextSizeBytes}, wrote $written",
                    )
                }
                out.flush()
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val publishValues = ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }
                val updated = resolver.update(insertedUri, publishValues, null, null)
                if (updated <= 0) {
                    throw IOException("Failed to clear IS_PENDING for $insertedUri")
                }
            }
            return true
        } catch (e: Exception) {
            try {
                resolver.delete(insertedUri, null, null)
            } catch (_: Exception) {
                // Best effort cleanup of pending MediaStore row.
            }
            legacyTargetFile?.let { file ->
                if (file.exists()) {
                    file.delete()
                }
            }
            throw e
        }
    }

    private fun streamDecryptedToOutput(
        blobFile: File,
        item: VaultMediaItem,
        dek: ByteArray,
        purpose: String,
        out: java.io.OutputStream,
    ): Long {
        if (!item.isChunked) {
            val encrypted = blobFile.readBytes()
            val plaintext = VaultCipher.decryptObject(encrypted, dek, item.id, purpose)
            return try {
                out.write(plaintext)
                plaintext.size.toLong()
            } finally {
                KeyDerivation.zeroize(plaintext)
            }
        }

        val buffer = ByteArray(STREAM_BUFFER_SIZE)
        var offset = 0L
        return try {
            ChunkedStreamCipher.ChunkReader(blobFile, dek, item.id, purpose).use { reader ->
                while (true) {
                    val n = reader.readAt(offset, buffer, 0, buffer.size)
                    if (n == -1) break
                    out.write(buffer, 0, n)
                    offset += n.toLong()
                }
            }
            offset
        } finally {
            KeyDerivation.zeroize(buffer)
        }
    }

    private fun collectionUri(type: MediaType): Uri =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            if (type == MediaType.VIDEO) {
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            }
        } else {
            if (type == MediaType.VIDEO) {
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            } else {
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            }
        }

    private fun dateTakenColumn(type: MediaType): String =
        if (type == MediaType.VIDEO) {
            MediaStore.Video.VideoColumns.DATE_TAKEN
        } else {
            MediaStore.Images.ImageColumns.DATE_TAKEN
        }

    private fun defaultRelativePath(type: MediaType): String =
        if (type == MediaType.VIDEO) "Movies/Restored" else "Pictures/Restored"

    private fun defaultDisplayName(item: VaultMediaItem): String =
        if (item.type == MediaType.VIDEO) "restored_${item.id}.mp4" else "restored_${item.id}.jpg"

    @Suppress("DEPRECATION")
    private fun createLegacyTargetFile(
        type: MediaType,
        relativePath: String,
        displayName: String,
    ): File {
        val baseDir = Environment.getExternalStoragePublicDirectory(
            if (type == MediaType.VIDEO) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES,
        )
        val sanitizedRel = relativePath
            .replace('\\', '/')
            .split('/')
            .filter { it.isNotBlank() && it != "." && it != ".." }
        val targetDir = if (sanitizedRel.isNotEmpty()) {
            val root = Environment.getExternalStorageDirectory()
            sanitizedRel.fold(root) { acc, segment -> File(acc, segment) }
        } else {
            File(baseDir, "Restored")
        }
        if (!targetDir.exists() && !targetDir.mkdirs()) {
            throw IOException("Failed to create restore directory: ${targetDir.absolutePath}")
        }
        val safeName = displayName.substringAfterLast('/').substringAfterLast('\\')
            .ifBlank { "restored_media" }
        var candidate = File(targetDir, safeName)
        if (!candidate.exists()) return candidate

        val dot = safeName.lastIndexOf('.')
        val stem = if (dot > 0) safeName.substring(0, dot) else safeName
        val ext = if (dot > 0) safeName.substring(dot) else ""
        var counter = 1
        while (candidate.exists()) {
            candidate = File(targetDir, "${stem}_$counter$ext")
            counter++
        }
        return candidate
    }

    private companion object {
        const val STREAM_BUFFER_SIZE = 65_536
        const val DEFAULT_IMAGE_MIME = "image/jpeg"
        const val DEFAULT_VIDEO_MIME = "video/mp4"
    }
}
