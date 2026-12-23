package com.personal.albumvault.core.storage

import android.os.StatFs
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

internal val VaultJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

internal fun writeFileAtomic(
    target: File,
    bytes: ByteArray,
    keepBackupPrev: Boolean = false,
) {
    val parent = target.parentFile
        ?: throw IOException("Target file has no parent directory: ${target.path}")
    if (!parent.exists() && !parent.mkdirs()) {
        throw IOException("Failed to create directory: ${parent.absolutePath}")
    }

    val tmpFile = File(parent, "${target.name}.tmp")
    val prevTmpFile = File(parent, "${target.name}.prev.tmp")
    val prevFile = File(parent, "${target.name}.prev")

    try {
        FileOutputStream(tmpFile).use { fos ->
            fos.write(bytes)
            fos.flush()
            fos.fd.sync()
        }

        if (keepBackupPrev && target.exists()) {
            // Copy to a synced temp file and atomically replace .prev so the primary
            // file never disappears between steps if power is lost mid-save.
            FileInputStream(target).use { fis ->
                FileOutputStream(prevTmpFile).use { fos ->
                    fis.copyTo(fos)
                    fos.flush()
                    fos.fd.sync()
                }
            }
            moveAtomicOrReplace(source = prevTmpFile, destination = prevFile)
        }

        moveAtomicOrReplace(source = tmpFile, destination = target)
    } catch (e: Exception) {
        if (prevTmpFile.exists()) {
            prevTmpFile.delete()
        }
        if (tmpFile.exists()) {
            tmpFile.delete()
        }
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
    if (source.renameTo(destination)) {
        return
    }
    if (destination.exists() && !destination.delete()) {
        throw IOException("Failed to replace existing file: ${destination.absolutePath}")
    }
    if (!source.renameTo(destination)) {
        throw IOException("Failed to move ${source.absolutePath} to ${destination.absolutePath}")
    }
}

class VaultFileStore(val vaultDir: File) {
    val blobsDir: File = File(vaultDir, "blobs")
    val thumbsDir: File = File(vaultDir, "thumbs")

    fun ensureDirectories() {
        for (dir in listOf(vaultDir, blobsDir, thumbsDir)) {
            if (!dir.exists() && !dir.mkdirs()) {
                throw IOException("Failed to create vault directory: ${dir.absolutePath}")
            }
            if (!dir.isDirectory) {
                throw IOException("Vault path is not a directory: ${dir.absolutePath}")
            }
        }
    }

    fun blobFile(mediaId: String): File = File(blobsDir, "${requireValidMediaId(mediaId)}$BIN_SUFFIX")

    fun thumbFile(mediaId: String): File = File(thumbsDir, "${requireValidMediaId(mediaId)}$BIN_SUFFIX")

    fun deleteMediaFiles(mediaId: String) {
        val safeId = requireValidMediaId(mediaId)
        val targets = listOf(
            File(blobsDir, "$safeId$BIN_SUFFIX"),
            File(blobsDir, "$safeId$BIN_SUFFIX.tmp"),
            File(thumbsDir, "$safeId$BIN_SUFFIX"),
            File(thumbsDir, "$safeId$BIN_SUFFIX.tmp"),
        )
        for (file in targets) {
            if (file.exists()) {
                file.delete()
            }
        }
    }

    fun freeSpaceBytes(): Long {
        val anchor = existingAnchor()
        val statFsBytes = try {
            StatFs(anchor.absolutePath).availableBytes
        } catch (_: RuntimeException) {
            // Android StatFs is stubbed in local JVM unit tests.
            -1L
        }
        return if (statFsBytes > 0L) statFsBytes else anchor.usableSpace
    }

    fun totalVaultBytes(): Long {
        if (!vaultDir.exists()) return 0L
        return vaultDir.walkTopDown()
            .filter { it.isFile }
            .sumOf { it.length() }
    }

    fun listBlobIds(): List<String> = listIdsIn(blobsDir)

    fun listThumbIds(): List<String> = listIdsIn(thumbsDir)

    private fun existingAnchor(): File {
        var current: File? = vaultDir
        while (current != null && !current.exists()) {
            current = current.parentFile
        }
        return current ?: vaultDir
    }

    private fun listIdsIn(dir: File): List<String> {
        if (!dir.isDirectory) return emptyList()
        return dir.listFiles()
            ?.asSequence()
            ?.filter { it.isFile && it.name.endsWith(BIN_SUFFIX) }
            ?.map { it.name.removeSuffix(BIN_SUFFIX) }
            ?.filter { it.isNotEmpty() }
            ?.sorted()
            ?.toList()
            ?: emptyList()
    }

    private fun requireValidMediaId(mediaId: String): String {
        require(mediaId.isNotBlank()) { "mediaId must not be blank" }
        require(
            '/' !in mediaId &&
                '\\' !in mediaId &&
                ".." !in mediaId &&
                '\u0000' !in mediaId &&
                mediaId != ".",
        ) {
            "Invalid mediaId: disallowed path characters"
        }
        return mediaId
    }

    private companion object {
        const val BIN_SUFFIX = ".bin"
    }
}
