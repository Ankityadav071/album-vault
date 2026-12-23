package com.personal.albumvault

import com.personal.albumvault.core.crypto.KeyDerivation
import com.personal.albumvault.core.crypto.VaultCipher
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.security.GeneralSecurityException
import javax.crypto.AEADBadTagException

class KeyDerivationAndVaultCipherTest {

    @Test
    fun pbkdf2DiffersBySaltAndMatchesSameInputs() {
        assertEquals(210_000, KeyDerivation.DEFAULT_KDF_ITERATIONS)
        assertEquals(32, KeyDerivation.KEY_LENGTH_BYTES)
        assertEquals(16, KeyDerivation.SALT_LENGTH_BYTES)

        val saltA = KeyDerivation.generateRandomBytes(KeyDerivation.SALT_LENGTH_BYTES)
        val saltB = KeyDerivation.generateRandomBytes(KeyDerivation.SALT_LENGTH_BYTES)
        assertFalse(saltA.contentEquals(saltB))

        val kekA1 = KeyDerivation.deriveKek("123456".toCharArray(), saltA, iterations = 1_000)
        val kekA2 = KeyDerivation.deriveKek("123456".toCharArray(), saltA, iterations = 1_000)
        val kekB = KeyDerivation.deriveKek("123456".toCharArray(), saltB, iterations = 1_000)

        assertEquals(32, kekA1.size)
        assertArrayEquals(kekA1, kekA2)
        assertFalse(kekA1.contentEquals(kekB))

        // Verify default iteration overload works end-to-end
        val defaultKek = KeyDerivation.deriveKek("654321".toCharArray(), saltA)
        assertEquals(32, defaultKek.size)
        KeyDerivation.zeroize(defaultKek)
    }

    @Test
    fun hkdfSeparatesByInfoAndSalt() {
        val ikm = ByteArray(32) { it.toByte() }
        val salt1 = ByteArray(16) { (it + 1).toByte() }
        val salt2 = ByteArray(16) { (it + 2).toByte() }
        val info1 = "file-1:photo".toByteArray(Charsets.UTF_8)
        val info2 = "file-2:photo".toByteArray(Charsets.UTF_8)

        val k1 = KeyDerivation.hkdfSha256(ikm, salt1, info1)
        val k1Repeat = KeyDerivation.hkdfSha256(ikm, salt1, info1)
        val kDiffInfo = KeyDerivation.hkdfSha256(ikm, salt1, info2)
        val kDiffSalt = KeyDerivation.hkdfSha256(ikm, salt2, info1)

        assertEquals(32, k1.size)
        assertArrayEquals(k1, k1Repeat)
        assertFalse(k1.contentEquals(kDiffInfo))
        assertFalse(k1.contentEquals(kDiffSalt))

        // RFC 5869 Test Case 1 (SHA-256)
        val rfcIkm = ByteArray(22) { 0x0b.toByte() }
        val rfcSalt = byteArrayOf(
            0x00, 0x01, 0x02, 0x03, 0x04, 0x05, 0x06, 0x07,
            0x08, 0x09, 0x0a, 0x0b, 0x0c,
        )
        val rfcInfo = byteArrayOf(
            0xf0.toByte(), 0xf1.toByte(), 0xf2.toByte(), 0xf3.toByte(), 0xf4.toByte(),
            0xf5.toByte(), 0xf6.toByte(), 0xf7.toByte(), 0xf8.toByte(), 0xf9.toByte(),
        )
        val expectedOkm = byteArrayOf(
            0x3c, 0xb2.toByte(), 0x5f, 0x25, 0xfa.toByte(), 0xac.toByte(), 0xd5.toByte(), 0x7a,
            0x90.toByte(), 0x43, 0x4f, 0x64, 0xd0.toByte(), 0x36, 0x2f, 0x2a,
            0x2d, 0x2d, 0x0a, 0x90.toByte(), 0xcf.toByte(), 0x1a, 0x5a, 0x4c,
            0x5d, 0xb0.toByte(), 0x2d, 0x56, 0xec.toByte(), 0xc4.toByte(), 0xc5.toByte(), 0xbf.toByte(),
            0x34, 0x00, 0x72, 0x08, 0xd5.toByte(), 0xb8.toByte(), 0x87.toByte(), 0x18,
            0x58, 0x65,
        )
        assertArrayEquals(expectedOkm, KeyDerivation.hkdfSha256(rfcIkm, rfcSalt, rfcInfo, length = 42))
    }

    @Test
    fun wrapAndUnwrapKeyRoundTrip() {
        assertArrayEquals("VLT-HEADER-V1".toByteArray(Charsets.UTF_8), VaultCipher.HEADER_WRAP_AAD)
        assertArrayEquals("VLT-BACKUP-V1".toByteArray(Charsets.UTF_8), VaultCipher.BACKUP_WRAP_AAD)
        assertEquals(10L * 1024L * 1024L, VaultCipher.LARGE_FILE_STREAM_THRESHOLD_BYTES)

        val salt = KeyDerivation.generateRandomBytes(KeyDerivation.SALT_LENGTH_BYTES)
        val kek = KeyDerivation.deriveKek("246810".toCharArray(), salt, iterations = 1_000)
        val dek = VaultCipher.generateDek()
        assertEquals(32, dek.size)

        val wrappedHeader = VaultCipher.wrapKey(dek, kek, VaultCipher.HEADER_WRAP_AAD)
        assertEquals(12, wrappedHeader.iv.size)
        assertEquals(dek.size + 16, wrappedHeader.ciphertext.size)
        val unwrappedHeader = VaultCipher.unwrapKey(wrappedHeader, kek, VaultCipher.HEADER_WRAP_AAD)
        assertArrayEquals(dek, unwrappedHeader)

        val wrappedBackup = VaultCipher.wrapKey(dek, kek, VaultCipher.BACKUP_WRAP_AAD)
        val unwrappedBackup = VaultCipher.unwrapKey(wrappedBackup, kek, VaultCipher.BACKUP_WRAP_AAD)
        assertArrayEquals(dek, unwrappedBackup)
    }

    @Test
    fun unwrapRejectsWrongPasscodeAndWrongAad() {
        val salt = KeyDerivation.generateRandomBytes(KeyDerivation.SALT_LENGTH_BYTES)
        val rightKek = KeyDerivation.deriveKek("112233".toCharArray(), salt, iterations = 1_000)
        val wrongKek = KeyDerivation.deriveKek("112234".toCharArray(), salt, iterations = 1_000)
        val dek = VaultCipher.generateDek()

        val wrapped = VaultCipher.wrapKey(dek, rightKek, VaultCipher.HEADER_WRAP_AAD)

        try {
            VaultCipher.unwrapKey(wrapped, wrongKek, VaultCipher.HEADER_WRAP_AAD)
            fail("Expected AEADBadTagException for wrong passcode")
        } catch (_: AEADBadTagException) {
            // expected
        }

        try {
            VaultCipher.unwrapKey(wrapped, rightKek, VaultCipher.BACKUP_WRAP_AAD)
            fail("Expected AEADBadTagException for wrong AAD")
        } catch (_: AEADBadTagException) {
            // expected
        }
    }

    @Test
    fun objectRoundTripAndBitFlipDetection() {
        val dek = VaultCipher.generateDek()
        val plaintext = "secret photo bytes \u0000\u0001\u00FF".toByteArray(Charsets.UTF_8)

        val blob = VaultCipher.encryptObject(plaintext, dek, fileId = "uuid-1", purpose = "photo")
        assertEquals('V'.code.toByte(), blob[0])
        assertEquals('L'.code.toByte(), blob[1])
        assertEquals('T'.code.toByte(), blob[2])
        assertEquals('G'.code.toByte(), blob[3])
        assertEquals(1.toByte(), blob[4])
        assertEquals(4 + 1 + 16 + 12 + plaintext.size + 16, blob.size)

        assertTrue(VaultCipher.verifyObjectHeaderAndDecrypt(blob, dek, fileId = "uuid-1", purpose = "photo"))
        val decrypted = VaultCipher.decryptObject(blob, dek, fileId = "uuid-1", purpose = "photo")
        assertArrayEquals(plaintext, decrypted)

        // Flip every section: magic/header, salt, iv, ciphertext, tag
        val flipPositions = listOf(0, 4, 5, 21, blob.size - 17, blob.size - 1)
        for (pos in flipPositions) {
            val tampered = blob.copyOf()
            tampered[pos] = (tampered[pos].toInt() xor 0x01).toByte()
            assertFalse(
                "Tampered byte at index $pos should fail verification",
                VaultCipher.verifyObjectHeaderAndDecrypt(tampered, dek, fileId = "uuid-1", purpose = "photo"),
            )
            try {
                VaultCipher.decryptObject(tampered, dek, fileId = "uuid-1", purpose = "photo")
                fail("Expected GeneralSecurityException for tampered byte at index $pos")
            } catch (_: GeneralSecurityException) {
                // expected
            }
        }
    }

    @Test
    fun objectRejectsWrongFileIdOrPurpose() {
        val dek = VaultCipher.generateDek()
        val plaintext = ByteArray(128) { (it * 3).toByte() }
        val blob = VaultCipher.encryptObject(plaintext, dek, fileId = "item-abc", purpose = "thumb")

        assertFalse(VaultCipher.verifyObjectHeaderAndDecrypt(blob, dek, fileId = "item-xyz", purpose = "thumb"))
        assertFalse(VaultCipher.verifyObjectHeaderAndDecrypt(blob, dek, fileId = "item-abc", purpose = "photo"))

        try {
            VaultCipher.decryptObject(blob, dek, fileId = "item-xyz", purpose = "thumb")
            fail("Expected AEADBadTagException for wrong fileId")
        } catch (_: AEADBadTagException) {
            // expected
        }

        try {
            VaultCipher.decryptObject(blob, dek, fileId = "item-abc", purpose = "photo")
            fail("Expected AEADBadTagException for wrong purpose")
        } catch (_: AEADBadTagException) {
            // expected
        }

        // Wrong DEK also rejected
        val otherDek = VaultCipher.generateDek()
        try {
            VaultCipher.decryptObject(blob, otherDek, fileId = "item-abc", purpose = "thumb")
            fail("Expected AEADBadTagException for wrong DEK")
        } catch (_: AEADBadTagException) {
            // expected
        }
    }

    @Test
    fun zeroizeClearsArray() {
        val bytes = byteArrayOf(1, 2, 3, 4, 5)
        val chars = charArrayOf('9', '8', '7', '6')

        KeyDerivation.zeroize(bytes)
        KeyDerivation.zeroize(chars)
        KeyDerivation.zeroize(null as ByteArray?)
        KeyDerivation.zeroize(null as CharArray?)

        assertTrue(bytes.all { it == 0.toByte() })
        assertTrue(chars.all { it == '\u0000' })
    }
}
