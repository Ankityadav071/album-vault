package com.personal.albumvault

import android.app.Application
import android.os.SystemClock
import com.personal.albumvault.core.security.BiometricKeyManager
import com.personal.albumvault.core.security.VaultSession
import com.personal.albumvault.core.storage.HeaderStore
import com.personal.albumvault.core.storage.IndexStore
import com.personal.albumvault.core.storage.VaultFileStore
import com.personal.albumvault.core.storage.VaultRepository
import com.personal.albumvault.media.DeviceMediaScanner
import com.personal.albumvault.media.MediaImporter
import com.personal.albumvault.media.MediaRestorer
import com.personal.albumvault.media.MemoryThumbnailCache
import java.io.File

class VaultApp : Application() {
    lateinit var fileStore: VaultFileStore
        private set
    lateinit var headerStore: HeaderStore
        private set
    lateinit var indexStore: IndexStore
        private set
    lateinit var session: VaultSession
        private set
    lateinit var biometricKeyManager: BiometricKeyManager
        private set
    lateinit var repository: VaultRepository
        private set
    lateinit var thumbnailCache: MemoryThumbnailCache
        private set
    lateinit var deviceMediaScanner: DeviceMediaScanner
        private set
    lateinit var mediaImporter: MediaImporter
        private set
    lateinit var mediaRestorer: MediaRestorer
        private set

    override fun onCreate() {
        super.onCreate()
        val vaultDir = File(filesDir, "vault")
        fileStore = VaultFileStore(vaultDir)
        headerStore = HeaderStore(vaultDir)
        indexStore = IndexStore(vaultDir)
        session = VaultSession(nowElapsedMs = { SystemClock.elapsedRealtime() })
        biometricKeyManager = BiometricKeyManager(this)
        repository = VaultRepository(
            fileStore = fileStore,
            headerStore = headerStore,
            indexStore = indexStore,
            session = session,
            nowElapsedMs = { SystemClock.elapsedRealtime() },
        )
        thumbnailCache = MemoryThumbnailCache()
        // Immediately drop all decrypted bitmaps from RAM whenever the vault locks.
        session.addOnLockListener { thumbnailCache.clear() }

        deviceMediaScanner = DeviceMediaScanner(this)
        mediaImporter = MediaImporter(this, repository)
        mediaRestorer = MediaRestorer(this, repository)
    }
}
