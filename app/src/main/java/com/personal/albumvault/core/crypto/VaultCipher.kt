package com.personal.albumvault.core.crypto

import java.security.GeneralSecurityException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class WrappedKey(
    val iv: ByteArray,
    val ciphertext: ByteArray,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is WrappedKey) return false
        return iv.contentEquals(other.iv) && ciphertext.contentEquals(other.ciphertext)
    }

    override fun hashCode(): Int {
        var result = iv.contentHashCode()
        result = 31 * result + ciphertext.contentHashCode()
        return result
    }
}

object VaultCipher {
    val HEADER_WRAP_AAD: ByteArray
        get() = "VLT-HEADER-V1".toByteArray(Charsets.UTF_8)

    val BACKUP_WRAP_AAD: ByteArray
        get() = "VLT-BACKUP-V1".toByteArray(Charsets.UTF_8)

    const val LARGE_FILE_STREAM_THRESHOLD_BYTES = 10L * 1024L * 1024L

    private const val CIPHER_TRANSFORMATION = "AES/GCM/NoPadding"
    private const val KEY_ALGORITHM = "AES"
    private const val GCM_TAG_BITS = 128
    private const val GCM_TAG_BYTES = 16
    private const val IV_LENGTH_BYTES = 12
    private const val FORMAT_VERSION: Byte = 1

    private val MAGIC = byteArrayOf(
        'V'.code.toByte(),
        'L'.code.toByte(),
        'T'.code.toByte(),
        'G'.code.toByte(),
    )

    private const val OBJECT_HEADER_SIZE =
        4 + 1 + KeyDerivation.SALT_LENGTH_BYTES + IV_LENGTH_BYTES // 33 bytes

    fun generateDek(): ByteArray = KeyDerivation.generateRandomBytes(KeyDerivation.KEY_LENGTH_BYTES)

    fun wrapKey(dek: ByteArray, kek: ByteArray, aad: ByteArray): WrappedKey {
        require(dek.isNotEmpty()) { "dek must not be empty" }
        require(kek.size == KeyDerivation.KEY_LENGTH_BYTES) {
            "kek must be ${KeyDerivation.KEY_LENGTH_BYTES} bytes, got ${kek.size}"
        }

        val iv = KeyDerivation.generateRandomBytes(IV_LENGTH_BYTES)
        val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(kek, KEY_ALGORITHM),
            GCMParameterSpec(GCM_TAG_BITS, iv),
        )
        if (aad.isNotEmpty()) {
            cipher.updateAAD(aad)
        }
        val ciphertext = cipher.doFinal(dek)
        return WrappedKey(iv = iv, ciphertext = ciphertext)
    }

    fun unwrapKey(wrapped: WrappedKey, kek: ByteArray, aad: ByteArray): ByteArray {
        require(kek.size == KeyDerivation.KEY_LENGTH_BYTES) {
            "kek must be ${KeyDerivation.KEY_LENGTH_BYTES} bytes, got ${kek.size}"
        }
        require(wrapped.iv.size == IV_LENGTH_BYTES) {
            "iv must be $IV_LENGTH_BYTES bytes, got ${wrapped.iv.size}"
        }

        val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
        cipher.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(kek, KEY_ALGORITHM),
            GCMParameterSpec(GCM_TAG_BITS, wrapped.iv),
        )
        if (aad.isNotEmpty()) {
            cipher.updateAAD(aad)
        }
        return cipher.doFinal(wrapped.ciphertext)
    }

    /**
     * Encrypts a single object in VLTG format:
     * "VLTG"(4) | version=1(1) | salt(16) | iv(12) | ciphertext + gcmTag(16).
     * Per-object key is derived via HKDF-SHA256(dek, salt, "$fileId:$purpose").
     * GCM AAD binds header(33) || "$fileId:$purpose".
     */
    fun encryptObject(
        plaintext: ByteArray,
        dek: ByteArray,
        fileId: String,
        purpose: String,
    ): ByteArray {
        require(dek.size == KeyDerivation.KEY_LENGTH_BYTES) {
            "dek must be ${KeyDerivation.KEY_LENGTH_BYTES} bytes, got ${dek.size}"
        }

        val salt = KeyDerivation.generateRandomBytes(KeyDerivation.SALT_LENGTH_BYTES)
        val iv = KeyDerivation.generateRandomBytes(IV_LENGTH_BYTES)
        val info = "$fileId:$purpose".toByteArray(Charsets.UTF_8)

        val header = ByteArray(OBJECT_HEADER_SIZE)
        System.arraycopy(MAGIC, 0, header, 0, MAGIC.size)
        header[4] = FORMAT_VERSION
        System.arraycopy(salt, 0, header, 5, salt.size)
        System.arraycopy(iv, 0, header, 5 + salt.size, iv.size)

        val aad = buildObjectAad(header, info)
        var fileKey: ByteArray? = null
        return try {
            fileKey = KeyDerivation.hkdfSha256(ikm = dek, salt = salt, info = info)
            val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
            cipher.init(
                Cipher.ENCRYPT_MODE,
                SecretKeySpec(fileKey, KEY_ALGORITHM),
                GCMParameterSpec(GCM_TAG_BITS, iv),
            )
            cipher.updateAAD(aad)
            val ciphertext = cipher.doFinal(plaintext)

            val out = ByteArray(header.size + ciphertext.size)
            System.arraycopy(header, 0, out, 0, header.size)
            System.arraycopy(ciphertext, 0, out, header.size, ciphertext.size)
            out
        } finally {
            KeyDerivation.zeroize(fileKey)
            KeyDerivation.zeroize(info)
            KeyDerivation.zeroize(aad)
        }
    }

    fun decryptObject(
        blob: ByteArray,
        dek: ByteArray,
        fileId: String,
        purpose: String,
    ): ByteArray {
        require(dek.size == KeyDerivation.KEY_LENGTH_BYTES) {
            "dek must be ${KeyDerivation.KEY_LENGTH_BYTES} bytes, got ${dek.size}"
        }
        if (blob.size < OBJECT_HEADER_SIZE + GCM_TAG_BYTES) {
            throw GeneralSecurityException("VLTG blob too short: ${blob.size} bytes")
        }
        for (i in MAGIC.indices) {
            if (blob[i] != MAGIC[i]) {
                throw GeneralSecurityException("Invalid VLTG magic header")
            }
        }
        if (blob[4] != FORMAT_VERSION) {
            throw GeneralSecurityException("Unsupported VLTG format version: ${blob[4]}")
        }

        val header = blob.copyOfRange(0, OBJECT_HEADER_SIZE)
        val salt = blob.copyOfRange(5, 5 + KeyDerivation.SALT_LENGTH_BYTES)
        val iv = blob.copyOfRange(5 + KeyDerivation.SALT_LENGTH_BYTES, OBJECT_HEADER_SIZE)
        val info = "$fileId:$purpose".toByteArray(Charsets.UTF_8)
        val aad = buildObjectAad(header, info)

        var fileKey: ByteArray? = null
        return try {
            fileKey = KeyDerivation.hkdfSha256(ikm = dek, salt = salt, info = info)
            val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(fileKey, KEY_ALGORITHM),
                GCMParameterSpec(GCM_TAG_BITS, iv),
            )
            cipher.updateAAD(aad)
            cipher.doFinal(blob, OBJECT_HEADER_SIZE, blob.size - OBJECT_HEADER_SIZE)
        } finally {
            KeyDerivation.zeroize(fileKey)
            KeyDerivation.zeroize(info)
            KeyDerivation.zeroize(aad)
        }
    }

    fun verifyObjectHeaderAndDecrypt(
        blob: ByteArray,
        dek: ByteArray,
        fileId: String,
        purpose: String,
    ): Boolean {
        var plaintext: ByteArray? = null
        return try {
            plaintext = decryptObject(blob, dek, fileId, purpose)
            true
        } catch (_: GeneralSecurityException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        } finally {
            KeyDerivation.zeroize(plaintext)
        }
    }

    private fun buildObjectAad(header: ByteArray, info: ByteArray): ByteArray {
        val aad = ByteArray(header.size + info.size)
        System.arraycopy(header, 0, aad, 0, header.size)
        System.arraycopy(info, 0, aad, header.size, info.size)
        return aad
    }
}
