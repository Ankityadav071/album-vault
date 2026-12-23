package com.personal.albumvault.core.crypto

import java.security.SecureRandom
import java.util.Arrays
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

object KeyDerivation {
    const val DEFAULT_KDF_ITERATIONS = 210_000
    const val KEY_LENGTH_BYTES = 32
    const val SALT_LENGTH_BYTES = 16

    private const val PBKDF2_ALGORITHM = "PBKDF2WithHmacSHA256"
    private const val HMAC_SHA256_ALGORITHM = "HmacSHA256"
    private const val HASH_LENGTH_BYTES = 32
    private const val MAX_HKDF_BLOCKS = 255

    private val secureRandom = SecureRandom()

    fun generateRandomBytes(length: Int): ByteArray {
        require(length >= 0) { "length must be non-negative: $length" }
        return ByteArray(length).also { secureRandom.nextBytes(it) }
    }

    fun deriveKek(
        secret: CharArray,
        salt: ByteArray,
        iterations: Int = DEFAULT_KDF_ITERATIONS,
    ): ByteArray {
        require(salt.isNotEmpty()) { "salt must not be empty" }
        require(iterations > 0) { "iterations must be positive: $iterations" }

        val spec = PBEKeySpec(secret, salt, iterations, KEY_LENGTH_BYTES * 8)
        return try {
            val factory = SecretKeyFactory.getInstance(PBKDF2_ALGORITHM)
            factory.generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    /**
     * RFC 5869 HKDF-SHA256 (Extract-and-Expand).
     */
    fun hkdfSha256(
        ikm: ByteArray,
        salt: ByteArray,
        info: ByteArray,
        length: Int = KEY_LENGTH_BYTES,
    ): ByteArray {
        require(length in 1..(MAX_HKDF_BLOCKS * HASH_LENGTH_BYTES)) {
            "HKDF output length must be in 1..${MAX_HKDF_BLOCKS * HASH_LENGTH_BYTES}: $length"
        }

        val actualSalt = if (salt.isEmpty()) ByteArray(HASH_LENGTH_BYTES) else salt
        var prk: ByteArray? = null
        var previous: ByteArray = ByteArray(0)
        val okm = ByteArray(length)

        return try {
            prk = hmacSha256(actualSalt, ikm)
            val blocks = (length + HASH_LENGTH_BYTES - 1) / HASH_LENGTH_BYTES
            var offset = 0
            val mac = Mac.getInstance(HMAC_SHA256_ALGORITHM).apply {
                init(SecretKeySpec(prk, HMAC_SHA256_ALGORITHM))
            }

            for (counter in 1..blocks) {
                mac.reset()
                if (previous.isNotEmpty()) {
                    mac.update(previous)
                }
                if (info.isNotEmpty()) {
                    mac.update(info)
                }
                mac.update(counter.toByte())
                val block = mac.doFinal()
                try {
                    val toCopy = minOf(block.size, length - offset)
                    System.arraycopy(block, 0, okm, offset, toCopy)
                    offset += toCopy
                    zeroize(previous)
                    previous = block.copyOf()
                } finally {
                    zeroize(block)
                }
            }

            okm
        } finally {
            zeroize(prk)
            zeroize(previous)
        }
    }

    fun zeroize(bytes: ByteArray?) {
        if (bytes != null) {
            Arrays.fill(bytes, 0.toByte())
        }
    }

    fun zeroize(chars: CharArray?) {
        if (chars != null) {
            Arrays.fill(chars, '\u0000')
        }
    }

    private fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray {
        val mac = Mac.getInstance(HMAC_SHA256_ALGORITHM)
        mac.init(SecretKeySpec(key, HMAC_SHA256_ALGORITHM))
        return mac.doFinal(data)
    }
}
