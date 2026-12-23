package com.personal.albumvault.core.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import androidx.biometric.BiometricManager
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class BiometricKeyManager(context: Context) {
    private val appContext: Context = context.applicationContext ?: context

    fun isStrongBiometricAvailable(): Boolean {
        return BiometricManager.from(appContext)
            .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) ==
            BiometricManager.BIOMETRIC_SUCCESS
    }

    fun createEncryptCipher(): Cipher {
        val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
        return try {
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            cipher
        } catch (_: KeyPermanentlyInvalidatedException) {
            deleteKey()
            val freshCipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
            freshCipher.init(Cipher.ENCRYPT_MODE, generateKey())
            freshCipher
        }
    }

    @Throws(KeyPermanentlyInvalidatedException::class)
    fun createDecryptCipher(iv: ByteArray): Cipher {
        require(iv.size == GCM_IV_LENGTH_BYTES) {
            "IV must be $GCM_IV_LENGTH_BYTES bytes, got ${iv.size}"
        }
        val key = loadExistingKey()
            ?: throw KeyPermanentlyInvalidatedException("Biometric key is missing from Android Keystore")
        val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
        return try {
            cipher.init(
                Cipher.DECRYPT_MODE,
                key,
                GCMParameterSpec(GCM_TAG_BITS, iv),
            )
            cipher
        } catch (e: KeyPermanentlyInvalidatedException) {
            deleteKey()
            throw e
        }
    }

    fun deleteKey() {
        val keyStore = loadKeyStore()
        if (keyStore.containsAlias(KEY_ALIAS)) {
            keyStore.deleteEntry(KEY_ALIAS)
        }
    }

    private fun getOrCreateKey(): SecretKey = loadExistingKey() ?: generateKey()

    private fun loadExistingKey(): SecretKey? {
        val keyStore = loadKeyStore()
        if (!keyStore.containsAlias(KEY_ALIAS)) {
            return null
        }
        return keyStore.getKey(KEY_ALIAS, null) as? SecretKey
    }

    private fun generateKey(): SecretKey {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(KEY_SIZE_BITS)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private fun loadKeyStore(): KeyStore {
        return KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "album_vault_biometric_dek_key"
        const val CIPHER_TRANSFORMATION = "AES/GCM/NoPadding"
        const val KEY_SIZE_BITS = 256
        const val GCM_TAG_BITS = 128
        const val GCM_IV_LENGTH_BYTES = 12
    }
}
