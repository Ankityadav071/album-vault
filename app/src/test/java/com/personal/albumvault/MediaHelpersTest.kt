package com.personal.albumvault

import com.personal.albumvault.core.crypto.ChunkedStreamCipher
import com.personal.albumvault.core.crypto.VaultCipher
import com.personal.albumvault.media.ChunkRangeReader
import com.personal.albumvault.media.ImportBatchPlanner
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

class MediaHelpersTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun deterministicBytes(length: Int): ByteArray =
        ByteArray(length) { i -> ((i * 37 + 13) and 0xFF).toByte() }

    private fun encryptChunkedFile(
        plaintext: ByteArray,
        dek: ByteArray,
        fileId: String,
        purpose: String = "video",
        chunkSize: Int = 1024,
        name: String = "video.bin",
    ): File {
        val outFile = tempFolder.newFile(name)
        val written = outFile.outputStream().use { out ->
            ChunkedStreamCipher.encryptStream(
                input = ByteArrayInputStream(plaintext),
                output = out,
                dek = dek,
                fileId = fileId,
                purpose = purpose,
                chunkSize = chunkSize,
                knownPlaintextLength = plaintext.size.toLong(),
            )
        }
        assertEquals(plaintext.size.toLong(), written)
        return outFile
    }

    @Test
    fun importBatchPlannerSplitsOversizedAlbumsAndReservesHeadroom() {
        val mb = 1024L * 1024L
        val sizes = listOf(120L * mb, 100L * mb, 90L * mb, 150L * mb, 40L * mb, 200L * mb)
        // freeBytes = 400 MB, reserve = 200 MB -> usable = 200 MB per batch
        val batches = ImportBatchPlanner.splitIntoBatches(
            sizesBytes = sizes,
            freeBytes = 400L * mb,
            reserveBytes = 200L * mb,
        )

        assertEquals(
            listOf(
                listOf(0),       // 120 MB (next 100 MB would exceed 200 MB)
                listOf(1, 2),    // 100 + 90 = 190 MB
                listOf(3, 4),    // 150 + 40 = 190 MB
                listOf(5),       // 200 MB (fits exactly in usable space)
            ),
            batches,
        )

        // Default reserve headroom is 200 MB
        val defaultReserveBatches = ImportBatchPlanner.splitIntoBatches(
            sizesBytes = listOf(150L * mb, 100L * mb),
            freeBytes = 400L * mb,
        )
        assertEquals(listOf(listOf(0), listOf(1)), defaultReserveBatches)

        // Empty input produces no batches
        assertEquals(emptyList<List<Int>>(), ImportBatchPlanner.splitIntoBatches(emptyList(), 500L * mb))
    }

    @Test
    fun importBatchPlannerThrowsWhenSingleItemExceedsUsableSpace() {
        val mb = 1024L * 1024L
        // 201 MB exceeds usable space of (400 - 200) = 200 MB
        assertThrows(IllegalArgumentException::class.java) {
            ImportBatchPlanner.splitIntoBatches(
                sizesBytes = listOf(50L * mb, 201L * mb),
                freeBytes = 400L * mb,
                reserveBytes = 200L * mb,
            )
        }

        // freeBytes below reserveBytes also throws even for small item
        assertThrows(IllegalArgumentException::class.java) {
            ImportBatchPlanner.splitIntoBatches(
                sizesBytes = listOf(1L),
                freeBytes = 100L * mb,
                reserveBytes = 200L * mb,
            )
        }
    }

    @Test
    fun chunkRangeReaderHonorsSubrangeOffsetLengthAndEof() {
        val dek = VaultCipher.generateDek()
        val plaintext = deterministicBytes(5_000)
        val file = encryptChunkedFile(plaintext, dek, fileId = "vid-subrange", chunkSize = 1_024)

        ChunkRangeReader(file, dek, fileId = "vid-subrange", purpose = "video").use { reader ->
            // Explicit subrange inside the file
            assertEquals(700L, reader.open(position = 250L, length = 700L))
            val subBuf = ByteArray(1_000)
            val subRead = reader.read(subBuf, 0, subBuf.size)
            assertEquals(700, subRead)
            assertArrayEquals(plaintext.copyOfRange(250, 950), subBuf.copyOfRange(0, 700))
            assertEquals(-1, reader.read(subBuf, 0, subBuf.size))

            // Requesting length beyond EOF clamps to available bytes
            assertEquals(400L, reader.open(position = 4_600L, length = 1_000L))
            val tailOut = ByteArrayOutputStream()
            val smallBuf = ByteArray(150)
            while (true) {
                val n = reader.read(smallBuf, 0, smallBuf.size)
                if (n == -1) break
                tailOut.write(smallBuf, 0, n)
            }
            assertArrayEquals(plaintext.copyOfRange(4_600, 5_000), tailOut.toByteArray())
            assertEquals(-1, reader.read(smallBuf, 0, smallBuf.size))

            // C.LENGTH_UNSET (-1L) reads through EOF
            assertEquals(300L, reader.open(position = 4_700L, length = -1L))
            val unsetOut = ByteArray(512)
            val unsetRead = reader.read(unsetOut, 0, unsetOut.size)
            assertEquals(300, unsetRead)
            assertArrayEquals(plaintext.copyOfRange(4_700, 5_000), unsetOut.copyOfRange(0, 300))
            assertEquals(-1, reader.read(unsetOut, 0, unsetOut.size))

            // Opening exactly at EOF returns 0 remaining and reads -1
            assertEquals(0L, reader.open(position = 5_000L, length = -1L))
            assertEquals(-1, reader.read(unsetOut, 0, unsetOut.size))

            // Out-of-bounds positions are rejected
            assertThrows(IllegalArgumentException::class.java) {
                reader.open(position = -1L, length = 10L)
            }
            assertThrows(IllegalArgumentException::class.java) {
                reader.open(position = 5_001L, length = 10L)
            }
            assertThrows(IllegalArgumentException::class.java) {
                reader.open(position = 0L, length = -2L)
            }
        }
    }

    @Test
    fun chunkRangeReaderReadsAcrossChunkBoundaries() {
        val dek = VaultCipher.generateDek()
        val chunkSize = 1_024
        val plaintext = deterministicBytes(chunkSize * 4 + 333)
        val file = encryptChunkedFile(plaintext, dek, fileId = "vid-cross", chunkSize = chunkSize)

        ChunkRangeReader(file, dek, fileId = "vid-cross", purpose = "video").use { reader ->
            val start = chunkSize - 17L // starts just before chunk 0 -> chunk 1 boundary
            val len = chunkSize * 2L + 200L // spans chunks 0, 1, 2, and into 3
            assertEquals(len, reader.open(position = start, length = len))

            val output = ByteArrayOutputStream()
            // Use an offset & odd buffer size to verify offset handling across boundaries
            val buf = ByteArray(500)
            while (true) {
                val n = reader.read(buf, 10, 317)
                if (n == -1) break
                output.write(buf, 10, n)
            }

            assertArrayEquals(
                plaintext.copyOfRange(start.toInt(), (start + len).toInt()),
                output.toByteArray(),
            )
            assertEquals(-1, reader.read(buf, 0, buf.size))
        }
    }
}
