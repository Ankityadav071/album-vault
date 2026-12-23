package com.personal.albumvault.media

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import com.personal.albumvault.core.crypto.KeyDerivation
import java.io.File
import java.io.IOException

/**
 * Media3 [DataSource] that decrypts VLTV chunked files on demand in memory.
 * Copies the DEK on [open] and zeroes it on [close]. When [ownsProvidedDek] is true,
 * the array returned by [dekProvider] is also zeroed immediately after copying (including
 * on failure) so no transient DEK copy lingers until GC. Never writes temp files.
 */
@UnstableApi
class EncryptedChunkDataSource(
    private val file: File,
    private val dekProvider: () -> ByteArray,
    private val fileId: String,
    private val purpose: String = "video",
    private val ownsProvidedDek: Boolean = false,
) : BaseDataSource(/* isNetwork = */ false) {

    private var reader: ChunkRangeReader? = null
    private var dekCopy: ByteArray? = null
    private var uri: Uri? = null
    private var bytesRemaining: Long = 0L
    private var opened: Boolean = false

    override fun open(dataSpec: DataSpec): Long {
        if (opened || reader != null || dekCopy != null) {
            close()
        }
        uri = dataSpec.uri
        transferInitializing(dataSpec)

        var localDek: ByteArray? = null
        var localReader: ChunkRangeReader? = null
        try {
            val providedDek = dekProvider()
            localDek = try {
                providedDek.copyOf()
            } finally {
                if (ownsProvidedDek) {
                    KeyDerivation.zeroize(providedDek)
                }
            }
            localReader = ChunkRangeReader(
                file = file,
                dek = localDek,
                fileId = fileId,
                purpose = purpose,
            )
            val remaining = localReader.open(dataSpec.position, dataSpec.length)
            dekCopy = localDek
            reader = localReader
            bytesRemaining = remaining
            opened = true
            transferStarted(dataSpec)
            return remaining
        } catch (e: IOException) {
            cleanupFailedOpen(localReader, localDek)
            throw e
        } catch (e: Exception) {
            cleanupFailedOpen(localReader, localDek)
            throw IOException("Failed to open encrypted media source: $fileId", e)
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT
        val activeReader = reader ?: throw IOException("DataSource is not open")

        val bytesRead = try {
            activeReader.read(buffer, offset, length)
        } catch (e: IOException) {
            throw e
        } catch (e: Exception) {
            throw IOException("Failed to read encrypted media chunk: $fileId", e)
        }

        if (bytesRead == C.RESULT_END_OF_INPUT) {
            bytesRemaining = 0L
            return C.RESULT_END_OF_INPUT
        }

        bytesRemaining -= bytesRead.toLong()
        bytesTransferred(bytesRead)
        return bytesRead
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        uri = null
        bytesRemaining = 0L
        val activeReader = reader
        reader = null
        val activeDek = dekCopy
        dekCopy = null
        try {
            activeReader?.close()
        } finally {
            KeyDerivation.zeroize(activeDek)
            if (opened) {
                opened = false
                transferEnded()
            }
        }
    }

    private fun cleanupFailedOpen(localReader: ChunkRangeReader?, localDek: ByteArray?) {
        try {
            localReader?.close()
        } catch (_: Exception) {
            // Preserve the original failure.
        } finally {
            KeyDerivation.zeroize(localDek)
            uri = null
            bytesRemaining = 0L
            opened = false
        }
    }

    class Factory(
        private val file: File,
        private val dekProvider: () -> ByteArray,
        private val fileId: String,
        private val purpose: String = "video",
        private val ownsProvidedDek: Boolean = false,
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource = EncryptedChunkDataSource(
            file = file,
            dekProvider = dekProvider,
            fileId = fileId,
            purpose = purpose,
            ownsProvidedDek = ownsProvidedDek,
        )
    }
}
