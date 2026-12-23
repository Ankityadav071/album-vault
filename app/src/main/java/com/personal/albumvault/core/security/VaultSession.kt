package com.personal.albumvault.core.security

import com.personal.albumvault.core.crypto.KeyDerivation
import com.personal.albumvault.core.model.AutoLockTimeout

class VaultSession(
    private val nowElapsedMs: () -> Long,
) {
    private val lock = Any()
    private var dek: ByteArray? = null
    private var backgroundedAtElapsedMs: Long? = null
    private var externalIntentActive: Boolean = false
    private var suppressNextBackgroundLock: Boolean = false
    private var currentBackgroundSuppressed: Boolean = false
    private val listeners = mutableListOf<() -> Unit>()

    val isUnlocked: Boolean
        get() = synchronized(lock) { dek != null }

    fun unlock(dek: ByteArray) {
        require(dek.isNotEmpty()) { "dek must not be empty" }
        synchronized(lock) {
            KeyDerivation.zeroize(this.dek)
            this.dek = dek.copyOf()
            backgroundedAtElapsedMs = null
            externalIntentActive = false
            suppressNextBackgroundLock = false
            currentBackgroundSuppressed = false
        }
    }

    fun lock() {
        val listenersSnapshot: List<() -> Unit>
        synchronized(lock) {
            KeyDerivation.zeroize(dek)
            dek = null
            backgroundedAtElapsedMs = null
            externalIntentActive = false
            suppressNextBackgroundLock = false
            currentBackgroundSuppressed = false
            listenersSnapshot = listeners.toList()
        }
        for (listener in listenersSnapshot) {
            listener()
        }
    }

    fun <T> withDekCopy(block: (ByteArray) -> T): T {
        val copy = synchronized(lock) {
            val current = dek ?: throw IllegalStateException("Vault is locked")
            current.copyOf()
        }
        return try {
            block(copy)
        } finally {
            KeyDerivation.zeroize(copy)
        }
    }

    fun addOnLockListener(listener: () -> Unit) {
        synchronized(lock) {
            listeners += listener
        }
    }

    fun beginExternalIntent() {
        synchronized(lock) {
            externalIntentActive = true
            suppressNextBackgroundLock = true
        }
    }

    fun endExternalIntent() {
        synchronized(lock) {
            externalIntentActive = false
            suppressNextBackgroundLock = false
        }
    }

    fun onBackgrounded() {
        synchronized(lock) {
            if (dek == null) {
                backgroundedAtElapsedMs = null
                currentBackgroundSuppressed = false
                suppressNextBackgroundLock = false
                return
            }
            if (backgroundedAtElapsedMs == null) {
                backgroundedAtElapsedMs = nowElapsedMs()
            }
            if (externalIntentActive || suppressNextBackgroundLock) {
                currentBackgroundSuppressed = true
                suppressNextBackgroundLock = false
            }
        }
    }

    fun onForegrounded(timeout: AutoLockTimeout) {
        val shouldLock = synchronized(lock) {
            if (dek == null) {
                backgroundedAtElapsedMs = null
                currentBackgroundSuppressed = false
                return
            }
            val backgroundedAt = backgroundedAtElapsedMs
            val suppressed = currentBackgroundSuppressed
            backgroundedAtElapsedMs = null
            currentBackgroundSuppressed = false

            if (suppressed) {
                // Consume the one-shot suppression even if endExternalIntent() was not called yet.
                externalIntentActive = false
                suppressNextBackgroundLock = false
                false
            } else if (backgroundedAt == null) {
                false
            } else if (timeout == AutoLockTimeout.IMMEDIATE) {
                true
            } else {
                val elapsed = (nowElapsedMs() - backgroundedAt).coerceAtLeast(0L)
                elapsed >= timeout.seconds * 1_000L
            }
        }
        if (shouldLock) {
            lock()
        }
    }
}
