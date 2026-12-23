package com.personal.albumvault.core.crypto

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.GeneralSecurityException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Chunked AES-256-GCM streaming format ("VLTV") for random-access video/large-file decryption.
 *
 * 44-byte Header:
 *   magic("VLTV", 4) | version=1(1) | salt(16) | noncePrefix(8) |
 *   chunkSize(4, BE) | plaintextLength(8, BE) | reserved(3, zeros)
 *
 * Chunk i (0-based uint32):
 *   nonce(12) = noncePrefix(8) || bigEndianUint32(i)
 *   AAD(53)   = header(44) || bigEndianUint64(i) || isFinal(1)
 *   output    = ciphertext(len) || gcmTag(16)
 */
object ChunkedStreamCipher {
    const val HEADER_SIZE = 44
    const val DEFAULT_CHUNK_SIZE = 65_536
    const val TAG_SIZE = 16

    private const val CIPHER_TRANSFORMATION = "AES/GCM/NoPadding"
    private const val KEY_ALGORITHM = "AES"
    private const val GCM_TAG_BITS = 128
    private const val FORMAT_VERSION: Byte = 1
    private const val NONCE_PREFIX_SIZE = 8
    private const val NONCE_SIZE = 12
    private const val RESERVED_SIZE = 3
    private const val AAD_SIZE = HEADER_SIZE + 8 + 1 // 53 bytes
    private const val MAX_CHUNK_SIZE = 16 * 1024 * 1024
    private const val MAX_CHUNK_COUNT = 0x1_0000_0000L // 2^32 chunks (uint32 index 0..2^32-1)
    private const val IN_MEMORY_STAGE_LIMIT_BYTES = 4 * 1024 * 1024

    private const val OFFSET_VERSION = 4
    private const val OFFSET_SALT = 5
    private const val OFFSET_NONCE_PREFIX = OFFSET_SALT + KeyDerivation.SALT_LENGTH_BYTES // 21
    private const val OFFSET_CHUNK_SIZE = OFFSET_NONCE_PREFIX + NONCE_PREFIX_SIZE // 29
    private const val OFFSET_PLAINTEXT_LENGTH = OFFSET_CHUNK_SIZE + 4 // 33
    private const val OFFSET_RESERVED = OFFSET_PLAINTEXT_LENGTH + 8 // 41

    private val MAGIC = byteArrayOf(
        'V'.code.toByte(),
        'L'.code.toByte(),
        'T'.code.toByte(),
        'V'.code.toByte(),
    )

    fun expectedCiphertextSize(
        plaintextLength: Long,
        chunkSize: Int = DEFAULT_CHUNK_SIZE,
    ): Long {
        require(plaintextLength >= 0L) { "plaintextLength must be non-negative: $plaintextLength" }
        require(chunkSize in 1..MAX_CHUNK_SIZE) {
            "chunkSize must be in 1..$MAX_CHUNK_SIZE: $chunkSize"
        }
        if (plaintextLength == 0L) {
            return HEADER_SIZE.toLong()
        }
        val chunkCount = computeChunkCount(plaintextLength, chunkSize)
        try {
            val tagBytes = Math.multiplyExact(chunkCount, TAG_SIZE.toLong())
            val bodyBytes = Math.addExact(plaintextLength, tagBytes)
            return Math.addExact(HEADER_SIZE.toLong(), bodyBytes)
        } catch (e: ArithmeticException) {
            throw IllegalArgumentException("Ciphertext size overflows Long", e)
        }
    }

    fun encryptStream(
        input: InputStream,
        output: OutputStream,
        dek: ByteArray,
        fileId: String,
        purpose: String = "video",
        chunkSize: Int = DEFAULT_CHUNK_SIZE,
        onProgress: (Long) -> Unit = {},
        knownPlaintextLength: Long? = null,
        stagingDir: File? = null,
    ): Long {
        require(dek.size == KeyDerivation.KEY_LENGTH_BYTES) {
            "dek must be ${KeyDerivation.KEY_LENGTH_BYTES} bytes, got ${dek.size}"
        }
        require(chunkSize in 1..MAX_CHUNK_SIZE) {
            "chunkSize must be in 1..$MAX_CHUNK_SIZE: $chunkSize"
        }
        if (knownPlaintextLength != null) {
            require(knownPlaintextLength >= 0L) {
                "knownPlaintextLength must be non-negative: $knownPlaintextLength"
            }
        }

        val resolvedLength = knownPlaintextLength ?: resolveRemainingLength(input)
        return if (resolvedLength != null) {
            encryptWithKnownLength(
                input = input,
                output = output,
                dek = dek,
                fileId = fileId,
                purpose = purpose,
                chunkSize = chunkSize,
                plaintextLength = resolvedLength,
                onProgress = onProgress,
            )
        } else {
            encryptUnknownLengthStream(
                input = input,
                output = output,
                dek = dek,
                fileId = fileId,
                purpose = purpose,
                chunkSize = chunkSize,
                stagingDir = stagingDir,
                onProgress = onProgress,
            )
        }
    }

    fun verifyFile(
        file: File,
        dek: ByteArray,
        fileId: String,
        purpose: String = "video",
        expectedPlaintextLength: Long? = null,
    ): Boolean {
        if (!file.isFile || file.length() < HEADER_SIZE.toLong()) {
            return false
        }
        val probe = ByteArray(1)
        return try {
            ChunkReader(file, dek, fileId, purpose).use { reader ->
                if (expectedPlaintextLength != null && reader.plaintextLength != expectedPlaintextLength) {
                    return false
                }
                if (reader.plaintextLength == 0L) {
                    return true
                }
                if (reader.readAt(0L, probe, 0, 1) != 1) {
                    return false
                }
                val lastChunkStart =
                    ((reader.plaintextLength - 1L) / reader.chunkSize.toLong()) * reader.chunkSize.toLong()
                if (lastChunkStart > 0L) {
                    if (reader.readAt(lastChunkStart, probe, 0, 1) != 1) {
                        return false
                    }
                }
                true
            }
        } catch (_: GeneralSecurityException) {
            false
        } catch (_: IOException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        } finally {
            KeyDerivation.zeroize(probe)
        }
    }

    class ChunkReader(
        file: File,
        dek: ByteArray,
        fileId: String,
        purpose: String = "video",
    ) : Closeable {
        val plaintextLength: Long
        val chunkSize: Int

        private val lock = Any()
        private val raf: RandomAccessFile
        private val header: ByteArray
        private val noncePrefix: ByteArray
        private val fileKey: ByteArray
        private val fileKeySpec: SecretKeySpec
        private val chunkCount: Long
        private val chunkStride: Long
        private val cipher: Cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
        private val nonceScratch = ByteArray(NONCE_SIZE)
        private val aadScratch = ByteArray(AAD_SIZE)

        private var cachedChunkIndex: Long = -1L
        private var cachedChunk: ByteArray? = null
        private var closed: Boolean = false

        init {
            require(dek.size == KeyDerivation.KEY_LENGTH_BYTES) {
                "dek must be ${KeyDerivation.KEY_LENGTH_BYTES} bytes, got ${dek.size}"
            }
            if (!file.isFile) {
                throw IOException("Encrypted file does not exist: ${file.absolutePath}")
            }

            val openedRaf = RandomAccessFile(file, "r")
            var initialized = false
            val info = "$fileId:$purpose".toByteArray(Charsets.UTF_8)
            var salt: ByteArray? = null
            try {
                val fileLength = openedRaf.length()
                if (fileLength < HEADER_SIZE.toLong()) {
                    throw GeneralSecurityException("VLTV file too short: $fileLength bytes")
                }
                val parsedHeader = ByteArray(HEADER_SIZE)
                openedRaf.readFully(parsedHeader)

                for (i in MAGIC.indices) {
                    if (parsedHeader[i] != MAGIC[i]) {
                        throw GeneralSecurityException("Invalid VLTV magic header")
                    }
                }
                if (parsedHeader[OFFSET_VERSION] != FORMAT_VERSION) {
                    throw GeneralSecurityException(
                        "Unsupported VLTV format version: ${parsedHeader[OFFSET_VERSION]}",
                    )
                }
                for (i in OFFSET_RESERVED until HEADER_SIZE) {
                    if (parsedHeader[i] != 0.toByte()) {
                        throw GeneralSecurityException("Non-zero reserved byte in VLTV header")
                    }
                }

                val bb = ByteBuffer.wrap(parsedHeader).order(ByteOrder.BIG_ENDIAN)
                val parsedChunkSize = bb.getInt(OFFSET_CHUNK_SIZE)
                val parsedPlaintextLength = bb.getLong(OFFSET_PLAINTEXT_LENGTH)

                if (parsedChunkSize !in 1..MAX_CHUNK_SIZE) {
                    throw GeneralSecurityException("Invalid VLTV chunkSize: $parsedChunkSize")
                }
                if (parsedPlaintextLength < 0L) {
                    throw GeneralSecurityException("Invalid VLTV plaintextLength: $parsedPlaintextLength")
                }

                val expectedSize = try {
                    expectedCiphertextSize(parsedPlaintextLength, parsedChunkSize)
                } catch (e: IllegalArgumentException) {
                    throw GeneralSecurityException("Invalid VLTV size metadata", e)
                }
                if (fileLength != expectedSize) {
                    throw GeneralSecurityException(
                        "VLTV file size mismatch: expected $expectedSize, actual $fileLength",
                    )
                }

                salt = parsedHeader.copyOfRange(OFFSET_SALT, OFFSET_NONCE_PREFIX)
                val parsedNoncePrefix = parsedHeader.copyOfRange(OFFSET_NONCE_PREFIX, OFFSET_CHUNK_SIZE)
                val derivedKey = KeyDerivation.hkdfSha256(ikm = dek, salt = salt, info = info)

                this.raf = openedRaf
                this.header = parsedHeader
                this.noncePrefix = parsedNoncePrefix
                this.fileKey = derivedKey
                this.fileKeySpec = SecretKeySpec(derivedKey, KEY_ALGORITHM)
                this.chunkSize = parsedChunkSize
                this.plaintextLength = parsedPlaintextLength
                this.chunkCount = if (parsedPlaintextLength == 0L) {
                    0L
                } else {
                    computeChunkCount(parsedPlaintextLength, parsedChunkSize)
                }
                this.chunkStride = parsedChunkSize.toLong() + TAG_SIZE.toLong()
                initialized = true
            } finally {
                KeyDerivation.zeroize(salt)
                KeyDerivation.zeroize(info)
                if (!initialized) {
                    try {
                        openedRaf.close()
                    } catch (_: IOException) {
                        // ignore close error on failed init
                    }
                }
            }
        }

        fun readAt(offset: Long, dest: ByteArray, destOffset: Int, length: Int): Int {
            synchronized(lock) {
                check(!closed) { "ChunkReader is closed" }
                require(offset >= 0L) { "offset must be non-negative: $offset" }
                require(destOffset >= 0) { "destOffset must be non-negative: $destOffset" }
                require(length >= 0) { "length must be non-negative: $length" }
                require(destOffset <= dest.size && length <= dest.size - destOffset) {
                    "dest range [$destOffset, ${destOffset.toLong() + length}) out of bounds for size ${dest.size}"
                }

                if (length == 0) {
                    return 0
                }
                if (offset >= plaintextLength) {
                    return -1
                }

                val toRead = minOf(length.toLong(), plaintextLength - offset).toInt()
                var totalRead = 0

                while (totalRead < toRead) {
                    val currentOffset = offset + totalRead
                    val chunkIndex = currentOffset / chunkSize.toLong()
                    val inChunkOffset = (currentOffset % chunkSize.toLong()).toInt()

                    val chunkPlaintext = if (cachedChunkIndex == chunkIndex && cachedChunk != null) {
                        cachedChunk!!
                    } else {
                        clearCachedChunk()
                        val decrypted = decryptChunk(chunkIndex)
                        cachedChunk = decrypted
                        cachedChunkIndex = chunkIndex
                        decrypted
                    }

                    val available = chunkPlaintext.size - inChunkOffset
                    val copyLen = minOf(toRead - totalRead, available)
                    System.arraycopy(chunkPlaintext, inChunkOffset, dest, destOffset + totalRead, copyLen)
                    totalRead += copyLen
                }

                return totalRead
            }
        }

        override fun close() {
            synchronized(lock) {
                if (closed) return
                closed = true
                clearCachedChunk()
                KeyDerivation.zeroize(fileKey)
                KeyDerivation.zeroize(header)
                KeyDerivation.zeroize(noncePrefix)
                KeyDerivation.zeroize(nonceScratch)
                KeyDerivation.zeroize(aadScratch)
                raf.close()
            }
        }

        private fun decryptChunk(chunkIndex: Long): ByteArray {
            if (chunkIndex !in 0L until chunkCount) {
                throw GeneralSecurityException("Chunk index out of bounds: $chunkIndex")
            }
            val isFinal = chunkIndex == chunkCount - 1L
            val expectedPlainLen = if (isFinal) {
                (plaintextLength - chunkIndex * chunkSize.toLong()).toInt()
            } else {
                chunkSize
            }
            val ciphertextLen = expectedPlainLen + TAG_SIZE
            val fileOffset = HEADER_SIZE.toLong() + chunkIndex * chunkStride

            val ciphertext = ByteArray(ciphertextLen)
            raf.seek(fileOffset)
            raf.readFully(ciphertext)

            fillNonce(nonceScratch, noncePrefix, chunkIndex)
            fillAad(aadScratch, header, chunkIndex, isFinal)

            cipher.init(
                Cipher.DECRYPT_MODE,
                fileKeySpec,
                GCMParameterSpec(GCM_TAG_BITS, nonceScratch),
            )
            cipher.updateAAD(aadScratch)
            val plaintext = cipher.doFinal(ciphertext)
            if (plaintext.size != expectedPlainLen) {
                KeyDerivation.zeroize(plaintext)
                throw GeneralSecurityException(
                    "Decrypted chunk size mismatch: expected $expectedPlainLen, got ${plaintext.size}",
                )
            }
            return plaintext
        }

        private fun clearCachedChunk() {
            KeyDerivation.zeroize(cachedChunk)
            cachedChunk = null
            cachedChunkIndex = -1L
        }
    }

    private fun encryptWithKnownLength(
        input: InputStream,
        output: OutputStream,
        dek: ByteArray,
        fileId: String,
        purpose: String,
        chunkSize: Int,
        plaintextLength: Long,
        onProgress: (Long) -> Unit,
    ): Long {
        val chunkCount = if (plaintextLength == 0L) 0L else computeChunkCount(plaintextLength, chunkSize)
        val salt = KeyDerivation.generateRandomBytes(KeyDerivation.SALT_LENGTH_BYTES)
        val noncePrefix = KeyDerivation.generateRandomBytes(NONCE_PREFIX_SIZE)
        val header = buildHeader(salt, noncePrefix, chunkSize, plaintextLength)
        val info = "$fileId:$purpose".toByteArray(Charsets.UTF_8)

        val nonceScratch = ByteArray(NONCE_SIZE)
        val aadScratch = ByteArray(AAD_SIZE)
        val plainBuf = ByteArray(chunkSize)
        var fileKey: ByteArray? = null

        return try {
            fileKey = KeyDerivation.hkdfSha256(ikm = dek, salt = salt, info = info)
            val keySpec = SecretKeySpec(fileKey, KEY_ALGORITHM)
            val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)

            output.write(header)

            if (plaintextLength == 0L) {
                if (input.read() != -1) {
                    throw IOException("Stream contained unexpected bytes beyond reported length 0")
                }
                output.flush()
                return 0L
            }

            var totalWritten = 0L
            for (chunkIndex in 0L until chunkCount) {
                val isFinal = chunkIndex == chunkCount - 1L
                val expectedChunkLen = if (isFinal) {
                    (plaintextLength - totalWritten).toInt()
                } else {
                    chunkSize
                }
                val readLen = readExactlyUpTo(input, plainBuf, expectedChunkLen)
                if (readLen != expectedChunkLen) {
                    throw IOException(
                        "Stream ended prematurely: expected $plaintextLength bytes, got ${totalWritten + readLen}",
                    )
                }

                fillNonce(nonceScratch, noncePrefix, chunkIndex)
                fillAad(aadScratch, header, chunkIndex, isFinal)

                cipher.init(
                    Cipher.ENCRYPT_MODE,
                    keySpec,
                    GCMParameterSpec(GCM_TAG_BITS, nonceScratch),
                )
                cipher.updateAAD(aadScratch)
                val ciphertext = cipher.doFinal(plainBuf, 0, readLen)
                output.write(ciphertext)

                totalWritten += readLen
                onProgress(totalWritten)
            }

            if (input.read() != -1) {
                throw IOException("Stream contained unexpected bytes beyond reported length $plaintextLength")
            }

            output.flush()
            totalWritten
        } finally {
            KeyDerivation.zeroize(fileKey)
            KeyDerivation.zeroize(info)
            KeyDerivation.zeroize(noncePrefix)
            KeyDerivation.zeroize(nonceScratch)
            KeyDerivation.zeroize(aadScratch)
            KeyDerivation.zeroize(plainBuf)
        }
    }

    /**
     * Fallback for non-seekable streams with unknown length.
     * Buffers plaintext in memory up to [IN_MEMORY_STAGE_LIMIT_BYTES]; beyond that, stages
     * chunks encrypted under a fresh ephemeral key (never plaintext) to a temporary file
     * deleted in finally, then re-encrypts chunk-by-chunk with the final 44-byte header AAD.
     */
    private fun encryptUnknownLengthStream(
        input: InputStream,
        output: OutputStream,
        dek: ByteArray,
        fileId: String,
        purpose: String,
        chunkSize: Int,
        stagingDir: File?,
        onProgress: (Long) -> Unit,
    ): Long {
        val readBuf = ByteArray(chunkSize)
        val memStage = object : ByteArrayOutputStream() {
            fun zeroizeAndReset() {
                KeyDerivation.zeroize(buf)
                reset()
            }
        }
        var stagedLength = 0L

        var tempFile: File? = null
        var tempKey: ByteArray? = null
        var tempNoncePrefix: ByteArray? = null
        var tempChunkCount = 0L

        return try {
            val tempCipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
            val tempNonce = ByteArray(NONCE_SIZE)
            var tempKeySpec: SecretKeySpec? = null
            var tempOut: OutputStream? = null

            try {
                while (true) {
                    val n = readExactlyUpTo(input, readBuf, chunkSize)
                    if (n == 0) break

                    if (tempOut == null && stagedLength + n <= IN_MEMORY_STAGE_LIMIT_BYTES) {
                        memStage.write(readBuf, 0, n)
                        stagedLength += n
                    } else {
                        if (tempOut == null) {
                            if (stagingDir == null) {
                                throw IllegalArgumentException(
                                    "Unknown-length stream exceeds in-memory limit; " +
                                        "pass knownPlaintextLength or a private stagingDir",
                                )
                            }
                            require(stagingDir.isDirectory) {
                                "stagingDir must be an existing directory: ${stagingDir.absolutePath}"
                            }
                            tempFile = File.createTempFile("vlt-stage-", ".tmp", stagingDir)
                            tempKey = KeyDerivation.generateRandomBytes(KeyDerivation.KEY_LENGTH_BYTES)
                            tempNoncePrefix = KeyDerivation.generateRandomBytes(NONCE_PREFIX_SIZE)
                            tempKeySpec = SecretKeySpec(tempKey, KEY_ALGORITHM)
                            tempOut = tempFile!!.outputStream().buffered()

                            val existing = memStage.toByteArray()
                            memStage.zeroizeAndReset()
                            try {
                                var off = 0
                                while (off < existing.size) {
                                    require(tempChunkCount < MAX_CHUNK_COUNT) {
                                        "Stream exceeds maximum addressable VLTV chunk count ($MAX_CHUNK_COUNT)"
                                    }
                                    val len = minOf(chunkSize, existing.size - off)
                                    writeEphemeralChunk(
                                        tempOut,
                                        tempCipher,
                                        tempKeySpec,
                                        tempNonce,
                                        tempNoncePrefix!!,
                                        tempChunkCount++,
                                        existing,
                                        off,
                                        len,
                                    )
                                    off += len
                                }
                            } finally {
                                KeyDerivation.zeroize(existing)
                            }
                        }

                        require(tempChunkCount < MAX_CHUNK_COUNT) {
                            "Stream exceeds maximum addressable VLTV chunk count ($MAX_CHUNK_COUNT)"
                        }
                        writeEphemeralChunk(
                            tempOut,
                            tempCipher,
                            tempKeySpec!!,
                            tempNonce,
                            tempNoncePrefix!!,
                            tempChunkCount++,
                            readBuf,
                            0,
                            n,
                        )
                        stagedLength += n
                    }
                }
            } finally {
                KeyDerivation.zeroize(tempNonce)
                try {
                    tempOut?.flush()
                } finally {
                    tempOut?.close()
                }
            }

            val stageFile = tempFile
            if (stageFile == null) {
                val buffered = memStage.toByteArray()
                memStage.zeroizeAndReset()
                try {
                    encryptWithKnownLength(
                        input = ByteArrayInputStream(buffered),
                        output = output,
                        dek = dek,
                        fileId = fileId,
                        purpose = purpose,
                        chunkSize = chunkSize,
                        plaintextLength = buffered.size.toLong(),
                        onProgress = onProgress,
                    )
                } finally {
                    KeyDerivation.zeroize(buffered)
                }
            } else {
                reencryptFromEphemeralStage(
                    stageFile = stageFile,
                    tempKey = tempKey!!,
                    tempNoncePrefix = tempNoncePrefix!!,
                    tempChunkCount = tempChunkCount,
                    plaintextLength = stagedLength,
                    output = output,
                    dek = dek,
                    fileId = fileId,
                    purpose = purpose,
                    chunkSize = chunkSize,
                    onProgress = onProgress,
                )
            }
        } finally {
            KeyDerivation.zeroize(readBuf)
            memStage.zeroizeAndReset()
            KeyDerivation.zeroize(tempKey)
            KeyDerivation.zeroize(tempNoncePrefix)
            tempFile?.delete()
        }
    }

    private fun writeEphemeralChunk(
        out: OutputStream,
        cipher: Cipher,
        keySpec: SecretKeySpec,
        nonceScratch: ByteArray,
        noncePrefix: ByteArray,
        chunkIndex: Long,
        data: ByteArray,
        offset: Int,
        length: Int,
    ) {
        fillNonce(nonceScratch, noncePrefix, chunkIndex)
        cipher.init(Cipher.ENCRYPT_MODE, keySpec, GCMParameterSpec(GCM_TAG_BITS, nonceScratch))
        val encrypted = cipher.doFinal(data, offset, length)
        val lenBytes = ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(encrypted.size).array()
        out.write(lenBytes)
        out.write(encrypted)
    }

    private fun reencryptFromEphemeralStage(
        stageFile: File,
        tempKey: ByteArray,
        tempNoncePrefix: ByteArray,
        tempChunkCount: Long,
        plaintextLength: Long,
        output: OutputStream,
        dek: ByteArray,
        fileId: String,
        purpose: String,
        chunkSize: Int,
        onProgress: (Long) -> Unit,
    ): Long {
        val salt = KeyDerivation.generateRandomBytes(KeyDerivation.SALT_LENGTH_BYTES)
        val noncePrefix = KeyDerivation.generateRandomBytes(NONCE_PREFIX_SIZE)
        val header = buildHeader(salt, noncePrefix, chunkSize, plaintextLength)
        val info = "$fileId:$purpose".toByteArray(Charsets.UTF_8)

        val tempNonce = ByteArray(NONCE_SIZE)
        val outNonce = ByteArray(NONCE_SIZE)
        val aadScratch = ByteArray(AAD_SIZE)
        val lenHeader = ByteArray(4)
        var fileKey: ByteArray? = null

        return try {
            fileKey = KeyDerivation.hkdfSha256(ikm = dek, salt = salt, info = info)
            val tempSpec = SecretKeySpec(tempKey, KEY_ALGORITHM)
            val outSpec = SecretKeySpec(fileKey, KEY_ALGORITHM)
            val tempCipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
            val outCipher = Cipher.getInstance(CIPHER_TRANSFORMATION)

            output.write(header)
            var totalWritten = 0L

            stageFile.inputStream().buffered().use { stageIn ->
                for (chunkIndex in 0L until tempChunkCount) {
                    if (readExactlyUpTo(stageIn, lenHeader, 4) != 4) {
                        throw IOException("Corrupt staged chunk length header")
                    }
                    val encLen = ByteBuffer.wrap(lenHeader).order(ByteOrder.BIG_ENDIAN).int
                    if (encLen !in TAG_SIZE..(chunkSize + TAG_SIZE)) {
                        throw IOException("Invalid staged encrypted chunk length: $encLen")
                    }
                    val encBuf = ByteArray(encLen)
                    if (readExactlyUpTo(stageIn, encBuf, encLen) != encLen) {
                        throw IOException("Truncated staged encrypted chunk")
                    }

                    fillNonce(tempNonce, tempNoncePrefix, chunkIndex)
                    tempCipher.init(
                        Cipher.DECRYPT_MODE,
                        tempSpec,
                        GCMParameterSpec(GCM_TAG_BITS, tempNonce),
                    )
                    val plain = tempCipher.doFinal(encBuf)
                    try {
                        val isFinal = chunkIndex == tempChunkCount - 1L
                        fillNonce(outNonce, noncePrefix, chunkIndex)
                        fillAad(aadScratch, header, chunkIndex, isFinal)

                        outCipher.init(
                            Cipher.ENCRYPT_MODE,
                            outSpec,
                            GCMParameterSpec(GCM_TAG_BITS, outNonce),
                        )
                        outCipher.updateAAD(aadScratch)
                        output.write(outCipher.doFinal(plain))
                        totalWritten += plain.size
                        onProgress(totalWritten)
                    } finally {
                        KeyDerivation.zeroize(plain)
                    }
                }
            }

            if (totalWritten != plaintextLength) {
                throw IOException(
                    "Staged plaintext length mismatch: expected $plaintextLength, got $totalWritten",
                )
            }

            output.flush()
            totalWritten
        } finally {
            KeyDerivation.zeroize(fileKey)
            KeyDerivation.zeroize(info)
            KeyDerivation.zeroize(noncePrefix)
            KeyDerivation.zeroize(tempNonce)
            KeyDerivation.zeroize(outNonce)
            KeyDerivation.zeroize(aadScratch)
        }
    }

    private fun resolveRemainingLength(input: InputStream): Long? {
        return when {
            input is ByteArrayInputStream -> input.available().toLong()
            input.javaClass == FileInputStream::class.java -> try {
                val ch = (input as FileInputStream).channel
                val remaining = ch.size() - ch.position()
                if (remaining >= 0L) remaining else null
            } catch (_: IOException) {
                null
            }
            else -> null
        }
    }

    private fun readExactlyUpTo(input: InputStream, buffer: ByteArray, maxBytes: Int): Int {
        var total = 0
        while (total < maxBytes) {
            val read = input.read(buffer, total, maxBytes - total)
            if (read == -1) break
            total += read
        }
        return total
    }

    private fun computeChunkCount(plaintextLength: Long, chunkSize: Int): Long {
        if (plaintextLength == 0L) return 0L
        val count = ((plaintextLength - 1L) / chunkSize.toLong()) + 1L
        require(count <= MAX_CHUNK_COUNT) {
            "Stream exceeds maximum addressable VLTV chunk count ($MAX_CHUNK_COUNT): $count"
        }
        return count
    }

    private fun buildHeader(
        salt: ByteArray,
        noncePrefix: ByteArray,
        chunkSize: Int,
        plaintextLength: Long,
    ): ByteArray {
        val header = ByteArray(HEADER_SIZE)
        System.arraycopy(MAGIC, 0, header, 0, MAGIC.size)
        header[OFFSET_VERSION] = FORMAT_VERSION
        System.arraycopy(salt, 0, header, OFFSET_SALT, KeyDerivation.SALT_LENGTH_BYTES)
        System.arraycopy(noncePrefix, 0, header, OFFSET_NONCE_PREFIX, NONCE_PREFIX_SIZE)
        val bb = ByteBuffer.wrap(header).order(ByteOrder.BIG_ENDIAN)
        bb.putInt(OFFSET_CHUNK_SIZE, chunkSize)
        bb.putLong(OFFSET_PLAINTEXT_LENGTH, plaintextLength)
        // bytes 41..43 reserved remain 0
        return header
    }

    private fun fillNonce(dest: ByteArray, noncePrefix: ByteArray, chunkIndex: Long) {
        System.arraycopy(noncePrefix, 0, dest, 0, NONCE_PREFIX_SIZE)
        val idx = chunkIndex.toInt()
        dest[8] = (idx ushr 24).toByte()
        dest[9] = (idx ushr 16).toByte()
        dest[10] = (idx ushr 8).toByte()
        dest[11] = idx.toByte()
    }

    private fun fillAad(dest: ByteArray, header: ByteArray, chunkIndex: Long, isFinal: Boolean) {
        System.arraycopy(header, 0, dest, 0, HEADER_SIZE)
        dest[HEADER_SIZE] = (chunkIndex ushr 56).toByte()
        dest[HEADER_SIZE + 1] = (chunkIndex ushr 48).toByte()
        dest[HEADER_SIZE + 2] = (chunkIndex ushr 40).toByte()
        dest[HEADER_SIZE + 3] = (chunkIndex ushr 32).toByte()
        dest[HEADER_SIZE + 4] = (chunkIndex ushr 24).toByte()
        dest[HEADER_SIZE + 5] = (chunkIndex ushr 16).toByte()
        dest[HEADER_SIZE + 6] = (chunkIndex ushr 8).toByte()
        dest[HEADER_SIZE + 7] = chunkIndex.toByte()
        dest[HEADER_SIZE + 8] = if (isFinal) 1.toByte() else 0.toByte()
    }
}
