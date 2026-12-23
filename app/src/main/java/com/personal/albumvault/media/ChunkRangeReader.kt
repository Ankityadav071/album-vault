package com.personal.albumvault.media

import com.personal.albumvault.core.crypto.ChunkedStreamCipher
import java.io.Closeable
import java.io.File

/**
 * Range-bounded sequential reader over a VLTV chunked encrypted file.
 * Suitable for backing Media3 [EncryptedChunkDataSource] without creating temp files.
 */
class ChunkRangeReader(
    file: File,
    dek: ByteArray,
    fileId: String,
    purpose: String = "video",
) : Closeable {
    private val lock = Any()
    private val reader = ChunkedStreamCipher.ChunkReader(
        file = file,
        dek = dek,
        fileId = fileId,
        purpose = purpose,
    )
    private var position: Long = 0L
    private var bytesRemaining: Long = 0L
    private var closed: Boolean = false

    val plaintextLength: Long
        get() = reader.plaintextLength

    fun open(position: Long, length: Long): Long = synchronized(lock) {
        check(!closed) { "ChunkRangeReader is closed" }
        val totalLength = reader.plaintextLength
        require(position in 0L..totalLength) {
            "position $position out of bounds for plaintextLength $totalLength"
        }
        val available = totalLength - position
        val remaining = when {
            length == LENGTH_UNSET -> available
            length < 0L -> throw IllegalArgumentException(
                "length must be non-negative or LENGTH_UNSET (-1): $length",
            )
            else -> minOf(length, available)
        }
        this.position = position
        this.bytesRemaining = remaining
        remaining
    }

    fun read(buffer: ByteArray, offset: Int, length: Int): Int = synchronized(lock) {
        check(!closed) { "ChunkRangeReader is closed" }
        if (length == 0) return@synchronized 0
        if (bytesRemaining == 0L) return@synchronized RESULT_END_OF_INPUT

        val toRead = minOf(length.toLong(), bytesRemaining).toInt()
        val read = reader.readAt(position, buffer, offset, toRead)
        if (read == RESULT_END_OF_INPUT || read == 0) {
            bytesRemaining = 0L
            return@synchronized RESULT_END_OF_INPUT
        }
        position += read.toLong()
        bytesRemaining -= read.toLong()
        read
    }

    override fun close() {
        synchronized(lock) {
            if (!closed) {
                closed = true
                bytesRemaining = 0L
                reader.close()
            }
        }
    }

    companion object {
        const val LENGTH_UNSET: Long = -1L
        const val RESULT_END_OF_INPUT: Int = -1
    }
}
