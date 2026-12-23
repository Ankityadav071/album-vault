package com.personal.albumvault.media

import android.graphics.Bitmap

/**
 * Thread-safe in-memory LRU cache for decrypted thumbnails.
 * Callers must wire [clear] into `VaultSession.addOnLockListener`.
 */
class MemoryThumbnailCache(
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
) {
    init {
        require(maxEntries > 0) { "maxEntries must be positive: $maxEntries" }
    }

    private val lock = Any()
    private val entries = object : LinkedHashMap<String, Bitmap?>(maxEntries, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap?>?): Boolean {
            return size > maxEntries
        }
    }

    fun get(id: String): Bitmap? = synchronized(lock) { entries[id] }

    fun put(id: String, bitmap: Bitmap) {
        synchronized(lock) {
            entries[id] = bitmap
        }
    }

    fun remove(id: String) {
        synchronized(lock) {
            entries.remove(id)
        }
    }

    fun clear() {
        synchronized(lock) {
            for (entry in entries.entries) {
                entry.setValue(null)
            }
            entries.clear()
        }
    }

    companion object {
        const val DEFAULT_MAX_ENTRIES = 180
    }
}
