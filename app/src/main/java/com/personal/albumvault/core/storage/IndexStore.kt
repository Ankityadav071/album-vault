package com.personal.albumvault.core.storage

import com.personal.albumvault.core.crypto.KeyDerivation
import com.personal.albumvault.core.crypto.VaultCipher
import com.personal.albumvault.core.model.VaultIndex
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.security.GeneralSecurityException

class IndexStore(private val vaultDir: File) {
    private val indexFile: File = File(vaultDir, "index.bin")
    private val prevIndexFile: File = File(vaultDir, "index.bin.prev")

    fun exists(): Boolean = indexFile.isFile || prevIndexFile.isFile

    fun load(dek: ByteArray): VaultIndex {
        var primaryError: Exception? = null

        if (indexFile.isFile) {
            try {
                return decryptAndDecode(indexFile.readBytes(), dek)
            } catch (e: GeneralSecurityException) {
                primaryError = e
            } catch (e: IOException) {
                primaryError = e
            } catch (e: SerializationException) {
                primaryError = e
            } catch (e: IllegalArgumentException) {
                primaryError = e
            }
        }

        if (prevIndexFile.isFile) {
            val prevBytes = prevIndexFile.readBytes()
            val recovered = try {
                decryptAndDecode(prevBytes, dek)
            } catch (e: Exception) {
                throw primaryError ?: e
            }
            // Restore primary only after backup passes both GCM auth and deserialization.
            writeFileAtomic(target = indexFile, bytes = prevBytes, keepBackupPrev = false)
            return recovered
        }

        throw primaryError ?: FileNotFoundException("Vault index not found: ${indexFile.absolutePath}")
    }

    fun saveAtomic(index: VaultIndex, dek: ByteArray) {
        val plaintext = VaultJson.encodeToString(index).toByteArray(Charsets.UTF_8)
        try {
            val encrypted = VaultCipher.encryptObject(
                plaintext = plaintext,
                dek = dek,
                fileId = INDEX_FILE_ID,
                purpose = INDEX_PURPOSE,
            )
            writeFileAtomic(target = indexFile, bytes = encrypted, keepBackupPrev = true)
        } finally {
            KeyDerivation.zeroize(plaintext)
        }
    }

    private fun decryptAndDecode(blob: ByteArray, dek: ByteArray): VaultIndex {
        var plaintext: ByteArray? = null
        return try {
            plaintext = VaultCipher.decryptObject(
                blob = blob,
                dek = dek,
                fileId = INDEX_FILE_ID,
                purpose = INDEX_PURPOSE,
            )
            VaultJson.decodeFromString<VaultIndex>(plaintext.toString(Charsets.UTF_8))
        } finally {
            KeyDerivation.zeroize(plaintext)
        }
    }

    private companion object {
        const val INDEX_FILE_ID = "index"
        const val INDEX_PURPOSE = "catalog"
    }
}
