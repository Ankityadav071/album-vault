package com.personal.albumvault

import com.personal.albumvault.core.crypto.ChunkedStreamCipher
import com.personal.albumvault.core.crypto.VaultCipher
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import javax.crypto.AEADBadTagException

class ChunkedStreamCipherTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun deterministicBytes(length: Int): ByteArray =
        ByteArray(length) { i -> ((i * 31 + 17) and 0xFF).toByte() }

    private fun encryptToFile(
        plaintext: ByteArray,
        dek: ByteArray,
        fileId: String,
        purpose: String = "video",
        name: String = "clip.bin",
    ): File {
        val outFile = tempFolder.newFile(name)
        var lastProgress = 0L
        val written = outFile.outputStream().use { out ->
            ChunkedStreamCipher.encryptStream(
                input = ByteArrayInputStream(plaintext),
                output = out,
                dek = dek,
                fileId = fileId,
                purpose = purpose,
                onProgress = { progress ->
                    assertTrue(progress >= lastProgress)
                    lastProgress = progress
                },
            )
        }
        assertEquals(plaintext.size.toLong(), written)
        return outFile
    }

    private fun readAll(reader: ChunkedStreamCipher.ChunkReader): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16_384)
        var offset = 0L
        while (true) {
            val n = reader.readAt(offset, buf, 0, buf.size)
            if (n == -1) break
            out.write(buf, 0, n)
            offset += n
        }
        return out.toByteArray()
    }

    @Test
    fun roundTripEmptySingleByteExactBoundaryAndMultiChunk() {
        val dek = VaultCipher.generateDek()
        val lengths = listOf(0, 1, 65_536, 65_537, 65_536 * 3 + 123)

        for ((idx, len) in lengths.withIndex()) {
            val plaintext = deterministicBytes(len)
            val file = encryptToFile(plaintext, dek, fileId = "vid-$idx", name = "clip-$len.bin")

            val expectedSize = ChunkedStreamCipher.expectedCiphertextSize(len.toLong())
            assertEquals("Unexpected ciphertext size for len=$len", expectedSize, file.length())

            // Verify 44-byte VLTV header layout
            val header = file.inputStream().use { it.readNBytes(ChunkedStreamCipher.HEADER_SIZE) }
            assertEquals(44, header.size)
            assertEquals("VLTV", String(header, 0, 4, Charsets.US_ASCII))
            assertEquals(1.toByte(), header[4])
            val bb = ByteBuffer.wrap(header)
            assertEquals(ChunkedStreamCipher.DEFAULT_CHUNK_SIZE, bb.getInt(29))
            assertEquals(len.toLong(), bb.getLong(33))
            assertEquals(0.toByte(), header[41])
            assertEquals(0.toByte(), header[42])
            assertEquals(0.toByte(), header[43])

            assertTrue(
                "verifyFile failed for len=$len",
                ChunkedStreamCipher.verifyFile(file, dek, fileId = "vid-$idx", expectedPlaintextLength = len.toLong()),
            )

            ChunkedStreamCipher.ChunkReader(file, dek, fileId = "vid-$idx").use { reader ->
                assertEquals(len.toLong(), reader.plaintextLength)
                assertEquals(ChunkedStreamCipher.DEFAULT_CHUNK_SIZE, reader.chunkSize)
                if (len == 0) {
                    val buf = ByteArray(16)
                    assertEquals(-1, reader.readAt(0L, buf, 0, buf.size))
                } else {
                    assertArrayEquals(plaintext, readAll(reader))
                    val buf = ByteArray(8)
                    assertEquals(-1, reader.readAt(len.toLong(), buf, 0, buf.size))
                }
            }
        }
    }

    @Test
    fun randomAccessReadHitsChunkBoundariesAndSpansThreeChunks() {
        val dek = VaultCipher.generateDek()
        val plaintext = deterministicBytes(65_536 * 3 + 500)
        val file = encryptToFile(plaintext, dek, fileId = "seek-vid", name = "seek.bin")

        ChunkedStreamCipher.ChunkReader(file, dek, fileId = "seek-vid").use { reader ->
            // Read straddling chunk 0 -> chunk 1 boundary starting at 65535
            val boundaryBuf = ByteArray(10)
            val n1 = reader.readAt(65_535L, boundaryBuf, 0, boundaryBuf.size)
            assertEquals(10, n1)
            assertArrayEquals(plaintext.copyOfRange(65_535, 65_545), boundaryBuf)

            // Read starting exactly at chunk 1 boundary (65536)
            val chunk1StartBuf = ByteArray(32)
            val n2 = reader.readAt(65_536L, chunk1StartBuf, 0, chunk1StartBuf.size)
            assertEquals(32, n2)
            assertArrayEquals(plaintext.copyOfRange(65_536, 65_568), chunk1StartBuf)

            // Read spanning 3 full chunks from offset 0 with length 65536 * 3
            val spanBuf = ByteArray(65_536 * 3 + 16)
            val n3 = reader.readAt(0L, spanBuf, 8, 65_536 * 3)
            assertEquals(65_536 * 3, n3)
            assertArrayEquals(plaintext.copyOfRange(0, 65_536 * 3), spanBuf.copyOfRange(8, 8 + 65_536 * 3))

            // Read past EOF is clamped
            val tailBuf = ByteArray(1024)
            val n4 = reader.readAt(plaintext.size.toLong() - 100L, tailBuf, 0, tailBuf.size)
            assertEquals(100, n4)
            assertArrayEquals(plaintext.copyOfRange(plaintext.size - 100, plaintext.size), tailBuf.copyOfRange(0, 100))

            // At and past EOF returns -1
            assertEquals(-1, reader.readAt(plaintext.size.toLong(), tailBuf, 0, tailBuf.size))
            assertEquals(-1, reader.readAt(plaintext.size.toLong() + 1000L, tailBuf, 0, tailBuf.size))
        }
    }

    @Test
    fun detectsBitFlipTruncationAndSwappedChunks() {
        val dek = VaultCipher.generateDek()
        val plaintext = deterministicBytes(65_536 * 2 + 256)
        val original = encryptToFile(plaintext, dek, fileId = "tamper-vid", name = "orig.bin")
        val originalBytes = original.readBytes()

        // 1. Bit flip inside chunk 1 ciphertext
        val bitFlipFile = tempFolder.newFile("bitflip.bin")
        val bitFlipBytes = originalBytes.copyOf()
        val chunkStride = ChunkedStreamCipher.DEFAULT_CHUNK_SIZE + ChunkedStreamCipher.TAG_SIZE
        val chunk1Start = ChunkedStreamCipher.HEADER_SIZE + chunkStride
        bitFlipBytes[chunk1Start + 42] = (bitFlipBytes[chunk1Start + 42].toInt() xor 0x80).toByte()
        bitFlipFile.writeBytes(bitFlipBytes)

        ChunkedStreamCipher.ChunkReader(bitFlipFile, dek, fileId = "tamper-vid").use { reader ->
            val buf = ByteArray(16)
            try {
                reader.readAt(65_536L, buf, 0, buf.size)
                fail("Expected AEADBadTagException on flipped chunk 1 byte")
            } catch (_: AEADBadTagException) {
                // expected
            }
        }

        // 2. Truncation
        val truncatedFile = tempFolder.newFile("truncated.bin")
        truncatedFile.writeBytes(originalBytes.copyOf(originalBytes.size - 10))
        assertFalse(ChunkedStreamCipher.verifyFile(truncatedFile, dek, fileId = "tamper-vid"))
        try {
            ChunkedStreamCipher.ChunkReader(truncatedFile, dek, fileId = "tamper-vid")
            fail("Expected GeneralSecurityException on truncated file")
        } catch (_: GeneralSecurityException) {
            // expected
        }

        // 3. Swapped chunks 0 and 1
        val swappedFile = tempFolder.newFile("swapped.bin")
        val swappedBytes = originalBytes.copyOf()
        val c0 = originalBytes.copyOfRange(ChunkedStreamCipher.HEADER_SIZE, ChunkedStreamCipher.HEADER_SIZE + chunkStride)
        val c1 = originalBytes.copyOfRange(chunk1Start, chunk1Start + chunkStride)
        System.arraycopy(c1, 0, swappedBytes, ChunkedStreamCipher.HEADER_SIZE, chunkStride)
        System.arraycopy(c0, 0, swappedBytes, chunk1Start, chunkStride)
        swappedFile.writeBytes(swappedBytes)

        assertFalse(ChunkedStreamCipher.verifyFile(swappedFile, dek, fileId = "tamper-vid"))
        ChunkedStreamCipher.ChunkReader(swappedFile, dek, fileId = "tamper-vid").use { reader ->
            val buf = ByteArray(16)
            try {
                reader.readAt(0L, buf, 0, buf.size)
                fail("Expected AEADBadTagException on swapped chunk 0")
            } catch (_: AEADBadTagException) {
                // expected
            }
            try {
                reader.readAt(65_536L, buf, 0, buf.size)
                fail("Expected AEADBadTagException on swapped chunk 1")
            } catch (_: AEADBadTagException) {
                // expected
            }
        }
    }

    @Test
    fun detectsWrongFileIdAndTamperedHeader() {
        val dek = VaultCipher.generateDek()
        val plaintext = deterministicBytes(70_000)
        val original = encryptToFile(plaintext, dek, fileId = "owner-id", name = "owner.bin")
        val originalBytes = original.readBytes()

        // Wrong fileId
        assertFalse(ChunkedStreamCipher.verifyFile(original, dek, fileId = "other-id"))
        ChunkedStreamCipher.ChunkReader(original, dek, fileId = "other-id").use { reader ->
            try {
                reader.readAt(0L, ByteArray(16), 0, 16)
                fail("Expected AEADBadTagException for wrong fileId")
            } catch (_: AEADBadTagException) {
                // expected
            }
        }

        // Wrong purpose
        assertFalse(ChunkedStreamCipher.verifyFile(original, dek, fileId = "owner-id", purpose = "photo"))

        // Tamper reserved, salt, noncePrefix, plaintextLength, magic, version
        val headerPositions = listOf(0, 4, 10, 24, 38, 42)
        for (pos in headerPositions) {
            val tamperedFile = tempFolder.newFile("tampered-hdr-$pos.bin")
            val tampered = originalBytes.copyOf()
            tampered[pos] = (tampered[pos].toInt() xor 0x01).toByte()
            tamperedFile.writeBytes(tampered)

            assertFalse(
                "verifyFile must reject header flip at byte $pos",
                ChunkedStreamCipher.verifyFile(tamperedFile, dek, fileId = "owner-id"),
            )
            try {
                ChunkedStreamCipher.ChunkReader(tamperedFile, dek, fileId = "owner-id").use { reader ->
                    reader.readAt(0L, ByteArray(16), 0, 16)
                }
                fail("Expected GeneralSecurityException for header flip at byte $pos")
            } catch (_: GeneralSecurityException) {
                // expected
            }
        }
    }

    @Test
    fun verifyFileRejectsSizeMismatchAndCorruptLastChunk() {
        val dek = VaultCipher.generateDek()
        val plaintext = deterministicBytes(65_536 * 2 + 50)
        val file = encryptToFile(plaintext, dek, fileId = "verify-vid", name = "verify.bin")

        assertTrue(
            ChunkedStreamCipher.verifyFile(
                file,
                dek,
                fileId = "verify-vid",
                expectedPlaintextLength = plaintext.size.toLong(),
            ),
        )
        assertFalse(
            ChunkedStreamCipher.verifyFile(
                file,
                dek,
                fileId = "verify-vid",
                expectedPlaintextLength = plaintext.size.toLong() + 1L,
            ),
        )

        // Corrupt last byte (inside final chunk's GCM tag)
        val corruptLastFile = tempFolder.newFile("corrupt-last.bin")
        val bytes = file.readBytes()
        bytes[bytes.size - 1] = (bytes[bytes.size - 1].toInt() xor 0x01).toByte()
        corruptLastFile.writeBytes(bytes)

        assertFalse(ChunkedStreamCipher.verifyFile(corruptLastFile, dek, fileId = "verify-vid"))

        // Empty file with extra trailing byte must fail verifyFile
        val emptyBad = tempFolder.newFile("empty-bad.bin")
        val emptyFile = encryptToFile(ByteArray(0), dek, fileId = "empty-vid", name = "empty-good.bin")
        assertTrue(ChunkedStreamCipher.verifyFile(emptyFile, dek, fileId = "empty-vid", expectedPlaintextLength = 0L))
        emptyBad.writeBytes(emptyFile.readBytes() + byteArrayOf(0))
        assertFalse(ChunkedStreamCipher.verifyFile(emptyBad, dek, fileId = "empty-vid", expectedPlaintextLength = 0L))
    }

    @Test
    fun roundTripUnknownLengthAndFileInputStream() {
        val dek = VaultCipher.generateDek()
        val plaintext = deterministicBytes(65_536 * 2 + 77)

        // FileInputStream single-pass path
        val srcFile = tempFolder.newFile("source.bin").apply { writeBytes(plaintext) }
        val outFromFile = tempFolder.newFile("from-file.bin")
        val fileLen = srcFile.inputStream().use { input ->
            outFromFile.outputStream().use { output ->
                ChunkedStreamCipher.encryptStream(input, output, dek, fileId = "fis-vid")
            }
        }
        assertEquals(plaintext.size.toLong(), fileLen)
        ChunkedStreamCipher.ChunkReader(outFromFile, dek, fileId = "fis-vid").use { reader ->
            assertArrayEquals(plaintext, readAll(reader))
        }

        // Unknown-length FilterInputStream fallback path
        val outFromUnknown = tempFolder.newFile("from-unknown.bin")
        val unknownStream = object : java.io.FilterInputStream(ByteArrayInputStream(plaintext)) {}
        val unknownLen = outFromUnknown.outputStream().use { output ->
            ChunkedStreamCipher.encryptStream(unknownStream, output, dek, fileId = "unk-vid")
        }
        assertEquals(plaintext.size.toLong(), unknownLen)
        ChunkedStreamCipher.ChunkReader(outFromUnknown, dek, fileId = "unk-vid").use { reader ->
            assertArrayEquals(plaintext, readAll(reader))
        }

        // Unknown-length stream exceeding 4 MB with stagingDir == null throws without touching java.io.tmpdir
        val largePlaintext = deterministicBytes(4 * 1024 * 1024 + 12_345)
        val tmpDir = File(checkNotNull(System.getProperty("java.io.tmpdir")))
        val stageFilesBefore = tmpDir.listFiles { _, name -> name.startsWith("vlt-stage-") }?.toSet().orEmpty()
        val outLargeFail = tempFolder.newFile("from-large-fail.bin")
        val largeUnknownStreamFail = object : java.io.FilterInputStream(ByteArrayInputStream(largePlaintext)) {}
        try {
            outLargeFail.outputStream().use { output ->
                ChunkedStreamCipher.encryptStream(largeUnknownStreamFail, output, dek, fileId = "unk-large-fail")
            }
            fail("Expected IllegalArgumentException when stagingDir is null for unknown-length stream > 4 MB")
        } catch (_: IllegalArgumentException) {
            // expected
        }
        val stageFilesAfter = tmpDir.listFiles { _, name -> name.startsWith("vlt-stage-") }?.toSet().orEmpty()
        assertEquals(stageFilesBefore, stageFilesAfter)

        // Unknown-length stream exceeding 4 MB with explicit stagingDir succeeds and leaves zero stage files
        val stagingDir = tempFolder.newFolder("staging")
        val outLarge = tempFolder.newFile("from-large-unknown.bin")
        val largeUnknownStream = object : java.io.FilterInputStream(ByteArrayInputStream(largePlaintext)) {}
        val largeLen = outLarge.outputStream().use { output ->
            ChunkedStreamCipher.encryptStream(
                largeUnknownStream,
                output,
                dek,
                fileId = "unk-large-vid",
                stagingDir = stagingDir,
            )
        }
        assertEquals(largePlaintext.size.toLong(), largeLen)
        assertTrue(stagingDir.listFiles().orEmpty().isEmpty())
        assertTrue(
            ChunkedStreamCipher.verifyFile(
                outLarge,
                dek,
                fileId = "unk-large-vid",
                expectedPlaintextLength = largePlaintext.size.toLong(),
            ),
        )
        ChunkedStreamCipher.ChunkReader(outLarge, dek, fileId = "unk-large-vid").use { reader ->
            assertArrayEquals(largePlaintext, readAll(reader))
        }
    }

    @Test
    fun slicedFileInputStreamSubclassAndKnownPlaintextLength() {
        val dek = VaultCipher.generateDek()
        val backing = deterministicBytes(100_000)
        val sliceLen = 20_000
        val backingFile = tempFolder.newFile("backing.bin").apply { writeBytes(backing) }

        // Simulates AssetFileDescriptor.AutoCloseInputStream: subclass of FileInputStream
        // whose channel.size() is larger than the readable slice.
        class SlicedFileInputStream(file: File, private val limit: Long) : java.io.FileInputStream(file) {
            private var remaining = limit
            override fun read(): Int {
                if (remaining <= 0L) return -1
                val b = super.read()
                if (b != -1) remaining--
                return b
            }
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (remaining <= 0L) return -1
                val n = super.read(b, off, minOf(len.toLong(), remaining).toInt())
                if (n > 0) remaining -= n
                return n
            }
        }

        // Without knownPlaintextLength: subclass must NOT trust channel.size() (must fall back & succeed)
        val outAuto = tempFolder.newFile("slice-auto.bin")
        val autoLen = SlicedFileInputStream(backingFile, sliceLen.toLong()).use { input ->
            outAuto.outputStream().use { output ->
                ChunkedStreamCipher.encryptStream(input, output, dek, fileId = "slice-auto")
            }
        }
        assertEquals(sliceLen.toLong(), autoLen)
        ChunkedStreamCipher.ChunkReader(outAuto, dek, fileId = "slice-auto").use { reader ->
            assertArrayEquals(backing.copyOfRange(0, sliceLen), readAll(reader))
        }

        // With explicit knownPlaintextLength: single-pass path works directly
        val outExplicit = tempFolder.newFile("slice-explicit.bin")
        val explicitLen = SlicedFileInputStream(backingFile, sliceLen.toLong()).use { input ->
            outExplicit.outputStream().use { output ->
                ChunkedStreamCipher.encryptStream(
                    input,
                    output,
                    dek,
                    fileId = "slice-explicit",
                    knownPlaintextLength = sliceLen.toLong(),
                )
            }
        }
        assertEquals(sliceLen.toLong(), explicitLen)
        ChunkedStreamCipher.ChunkReader(outExplicit, dek, fileId = "slice-explicit").use { reader ->
            assertArrayEquals(backing.copyOfRange(0, sliceLen), readAll(reader))
        }

        // Negative knownPlaintextLength is rejected
        try {
            ChunkedStreamCipher.encryptStream(
                ByteArrayInputStream(ByteArray(0)),
                ByteArrayOutputStream(),
                dek,
                fileId = "neg-len",
                knownPlaintextLength = -1L,
            )
            fail("Expected IllegalArgumentException for negative knownPlaintextLength")
        } catch (_: IllegalArgumentException) {
            // expected
        }
    }
}
