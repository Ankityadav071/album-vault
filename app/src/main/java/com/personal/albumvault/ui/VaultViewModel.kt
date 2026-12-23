package com.personal.albumvault.ui

import android.content.ContentResolver
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import android.security.keystore.KeyPermanentlyInvalidatedException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.personal.albumvault.VaultApp
import com.personal.albumvault.core.crypto.KeyDerivation
import com.personal.albumvault.core.model.AutoLockTimeout
import com.personal.albumvault.core.model.PendingDeleteEntry
import com.personal.albumvault.core.model.VaultAlbum
import com.personal.albumvault.core.model.VaultHeader
import com.personal.albumvault.core.model.VaultIndex
import com.personal.albumvault.core.model.VaultIntegrityReport
import com.personal.albumvault.core.model.VaultMediaItem
import com.personal.albumvault.core.security.BiometricKeyManager
import com.personal.albumvault.core.security.LockoutManager
import com.personal.albumvault.core.security.VaultSession
import com.personal.albumvault.core.storage.BackupArchive
import com.personal.albumvault.core.storage.UnlockResult
import com.personal.albumvault.core.storage.VaultRepository
import com.personal.albumvault.media.DeviceMediaItem
import com.personal.albumvault.media.DeviceMediaScanner
import com.personal.albumvault.media.MediaImporter
import com.personal.albumvault.media.MediaRestorer
import com.personal.albumvault.media.MemoryThumbnailCache
import com.personal.albumvault.media.ThumbnailDecoder
import com.personal.albumvault.ui.components.formatCooldown
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.Base64
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.Cipher

enum class ScreenState {
    LOADING,
    SETUP,
    LOCKED,
    UNLOCKED,
}

data class BackupStatus(
    val message: String,
    val isError: Boolean = false,
    val inProgress: Boolean = false,
)

data class VaultUiState(
    val screenState: ScreenState = ScreenState.LOADING,
    val header: VaultHeader? = null,
    val index: VaultIndex = VaultIndex(),
    val pendingDeletes: List<PendingDeleteEntry> = emptyList(),
    val cooldownRemainingMs: Long = 0L,
    val lockError: String? = null,
    val isBusy: Boolean = false,
    val busyLabel: String? = null,
    val importProgress: MediaImporter.ImportProgress? = null,
    val backupStatus: BackupStatus? = null,
    val toastMessage: String? = null,
    val showCloudTip: Boolean = false,
    val biometricAvailable: Boolean = false,
    val biometricInvalidatedNote: String? = null,
    val changePinError: String? = null,
    val setupError: String? = null,
    val integrityReport: VaultIntegrityReport? = null,
    val freeSpaceBytes: Long = 0L,
)

class VaultViewModel(
    val repository: VaultRepository,
    val session: VaultSession,
    val biometricKeyManager: BiometricKeyManager,
    val thumbnailCache: MemoryThumbnailCache,
    val deviceMediaScanner: DeviceMediaScanner,
    val mediaImporter: MediaImporter,
    val mediaRestorer: MediaRestorer,
) : ViewModel() {

    private val _uiState = MutableStateFlow(VaultUiState())
    val uiState: StateFlow<VaultUiState> = _uiState.asStateFlow()

    private val lockEpoch = AtomicLong(0L)
    private var cooldownTickerJob: Job? = null

    init {
        initialize()
    }

    fun initialize() {
        viewModelScope.launch {
            val bioAvailable = withContext(Dispatchers.IO) {
                biometricKeyManager.isStrongBiometricAvailable()
            }
            val initialized = withContext(Dispatchers.IO) {
                repository.isInitialized()
            }
            if (!initialized) {
                cooldownTickerJob?.cancel()
                _uiState.update {
                    it.copy(
                        screenState = ScreenState.SETUP,
                        header = null,
                        index = VaultIndex(),
                        pendingDeletes = emptyList(),
                        cooldownRemainingMs = 0L,
                        biometricAvailable = bioAvailable,
                        showCloudTip = false,
                    )
                }
                return@launch
            }

            val header = withContext(Dispatchers.IO) {
                runCatching { repository.readHeader() }.getOrNull()
            }
            if (header == null) {
                _uiState.update {
                    it.copy(
                        screenState = ScreenState.SETUP,
                        biometricAvailable = bioAvailable,
                        toastMessage = "Vault header could not be read.",
                    )
                }
                return@launch
            }

            if (session.isUnlocked) {
                val index = withContext(Dispatchers.IO) {
                    runCatching { repository.loadIndex() }.getOrNull()
                }
                if (index != null) {
                    _uiState.update {
                        it.copy(
                            screenState = ScreenState.UNLOCKED,
                            header = header,
                            index = index,
                            pendingDeletes = index.pendingDeletes,
                            cooldownRemainingMs = 0L,
                            biometricAvailable = bioAvailable,
                            showCloudTip = !header.seenCloudTip,
                        )
                    }
                    return@launch
                } else {
                    session.lock()
                }
            }

            val remainingMs = LockoutManager.remainingCooldownMs(
                header = header,
                nowWallMs = System.currentTimeMillis(),
                nowElapsedMs = SystemClock.elapsedRealtime(),
            )
            _uiState.update {
                it.copy(
                    screenState = ScreenState.LOCKED,
                    header = header,
                    index = VaultIndex(),
                    pendingDeletes = emptyList(),
                    cooldownRemainingMs = remainingMs,
                    biometricAvailable = bioAvailable,
                    showCloudTip = !header.seenCloudTip,
                )
            }
            if (remainingMs > 0L) {
                startCooldownTicker(header)
            }
        }
    }

    fun refreshBiometricAvailability() {
        viewModelScope.launch(Dispatchers.IO) {
            val available = biometricKeyManager.isStrongBiometricAvailable()
            _uiState.update { it.copy(biometricAvailable = available) }
        }
    }

    fun autoLockTimeout(): AutoLockTimeout =
        _uiState.value.header?.autoLockTimeout ?: AutoLockTimeout.IMMEDIATE

    fun syncLockStateFromSession() {
        val current = _uiState.value
        if (current.screenState == ScreenState.UNLOCKED && !session.isUnlocked) {
            transitionToLocked()
        }
    }

    fun lockVault() {
        session.lock()
        transitionToLocked()
    }

    private fun transitionToLocked() {
        val epoch = lockEpoch.incrementAndGet()
        cooldownTickerJob?.cancel()
        _uiState.update {
            it.copy(
                screenState = ScreenState.LOCKED,
                index = VaultIndex(),
                pendingDeletes = emptyList(),
                toastMessage = null,
                importProgress = null,
                lockError = null,
                changePinError = null,
                backupStatus = null,
                setupError = null,
                integrityReport = null,
                freeSpaceBytes = 0L,
                isBusy = false,
                busyLabel = null,
            )
        }
        viewModelScope.launch {
            val header = withContext(Dispatchers.IO) {
                runCatching { repository.readHeader() }.getOrNull()
            } ?: _uiState.value.header
            val bioAvailable = withContext(Dispatchers.IO) {
                biometricKeyManager.isStrongBiometricAvailable()
            }
            if (session.isUnlocked || lockEpoch.get() != epoch) {
                return@launch
            }
            val remainingMs = header?.let {
                LockoutManager.remainingCooldownMs(
                    header = it,
                    nowWallMs = System.currentTimeMillis(),
                    nowElapsedMs = SystemClock.elapsedRealtime(),
                )
            } ?: 0L
            _uiState.update {
                if (session.isUnlocked || lockEpoch.get() != epoch) {
                    it
                } else {
                    it.copy(
                        header = header,
                        cooldownRemainingMs = remainingMs,
                        biometricAvailable = bioAvailable,
                    )
                }
            }
            if (!session.isUnlocked && lockEpoch.get() == epoch && header != null && remainingMs > 0L) {
                startCooldownTicker(header)
            }
        }
    }

    fun clearSetupError() {
        _uiState.update { it.copy(setupError = null) }
    }

    fun setupVault(
        pin: CharArray,
        enableBiometricAfterSetup: Boolean,
        onReadyForBiometricEnroll: () -> Unit,
    ) {
        val startEpoch = lockEpoch.get()
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    busyLabel = "Creating encrypted vault…",
                    setupError = null,
                )
            }
            try {
                val (header, index) = withContext(Dispatchers.IO) {
                    repository.setupVault(pin)
                    if (lockEpoch.get() != startEpoch) {
                        session.lock()
                        return@withContext null
                    }
                    repository.readHeader() to repository.loadIndex()
                } ?: run {
                    session.lock()
                    transitionToLocked()
                    return@launch
                }
                if (lockEpoch.get() != startEpoch) {
                    session.lock()
                    transitionToLocked()
                    return@launch
                }
                cooldownTickerJob?.cancel()
                _uiState.update {
                    it.copy(
                        screenState = ScreenState.UNLOCKED,
                        header = header,
                        index = index,
                        pendingDeletes = index.pendingDeletes,
                        cooldownRemainingMs = 0L,
                        isBusy = false,
                        busyLabel = null,
                        setupError = null,
                        showCloudTip = !header.seenCloudTip,
                        toastMessage = "Vault created.",
                    )
                }
                if (enableBiometricAfterSetup && _uiState.value.biometricAvailable) {
                    onReadyForBiometricEnroll()
                }
            } catch (e: CancellationException) {
                if (lockEpoch.get() == startEpoch) {
                    _uiState.update { it.copy(isBusy = false, busyLabel = null) }
                }
                throw e
            } catch (e: Exception) {
                if (lockEpoch.get() == startEpoch) {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            busyLabel = null,
                            setupError = e.message ?: "Failed to create vault. Please try again.",
                        )
                    }
                }
            } finally {
                KeyDerivation.zeroize(pin)
            }
        }
    }

    fun unlockWithPin(pin: CharArray) {
        val startEpoch = lockEpoch.get()
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, busyLabel = "Unlocking…", lockError = null) }
            try {
                val result = withContext(Dispatchers.IO) {
                    repository.unlockWithPin(pin)
                }
                if (lockEpoch.get() != startEpoch) {
                    if (result is UnlockResult.Success) {
                        session.lock()
                    }
                    return@launch
                }
                val header = withContext(Dispatchers.IO) {
                    runCatching { repository.readHeader() }.getOrNull()
                }
                if (lockEpoch.get() != startEpoch) {
                    if (result is UnlockResult.Success) {
                        session.lock()
                    }
                    return@launch
                }
                when (result) {
                    is UnlockResult.Success -> {
                        val index = withContext(Dispatchers.IO) {
                            if (lockEpoch.get() != startEpoch) null else repository.loadIndex()
                        }
                        if (index == null || lockEpoch.get() != startEpoch) {
                            session.lock()
                            return@launch
                        }
                        cooldownTickerJob?.cancel()
                        _uiState.update {
                            it.copy(
                                screenState = ScreenState.UNLOCKED,
                                header = header,
                                index = index,
                                pendingDeletes = index.pendingDeletes,
                                cooldownRemainingMs = 0L,
                                lockError = null,
                                isBusy = false,
                                busyLabel = null,
                                biometricInvalidatedNote = null,
                                showCloudTip = header?.seenCloudTip == false,
                            )
                        }
                    }

                    is UnlockResult.WrongPin -> {
                        val message = if (result.cooldownMs > 0L) {
                            "Too many attempts. Locked for ${formatCooldown(result.cooldownMs)}."
                        } else {
                            val left = result.remainingBeforeLockout
                            "Incorrect PIN. $left ${if (left == 1) "attempt" else "attempts"} before cooldown."
                        }
                        _uiState.update {
                            it.copy(
                                header = header,
                                lockError = message,
                                cooldownRemainingMs = result.cooldownMs,
                                isBusy = false,
                                busyLabel = null,
                            )
                        }
                        if (header != null && result.cooldownMs > 0L) {
                            startCooldownTicker(header)
                        }
                    }

                    is UnlockResult.LockedOut -> {
                        _uiState.update {
                            it.copy(
                                header = header,
                                lockError = "Too many attempts. Try again in ${formatCooldown(result.remainingMs)}.",
                                cooldownRemainingMs = result.remainingMs,
                                isBusy = false,
                                busyLabel = null,
                            )
                        }
                        if (header != null) {
                            startCooldownTicker(header)
                        }
                    }
                }
            } catch (e: CancellationException) {
                if (lockEpoch.get() == startEpoch) {
                    _uiState.update { it.copy(isBusy = false, busyLabel = null) }
                }
                throw e
            } catch (e: Exception) {
                if (lockEpoch.get() == startEpoch) {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            busyLabel = null,
                            lockError = e.message ?: "Unable to unlock vault.",
                        )
                    }
                }
            } finally {
                KeyDerivation.zeroize(pin)
            }
        }
    }

    fun prepareBiometricDecryptCipher(): Cipher? {
        val header = _uiState.value.header ?: return null
        val wrap = header.biometricWrap ?: return null
        if (_uiState.value.cooldownRemainingMs > 0L) {
            _uiState.update {
                it.copy(
                    lockError = "Too many attempts. Try again in ${formatCooldown(it.cooldownRemainingMs)}.",
                )
            }
            return null
        }
        return try {
            val iv = Base64.getDecoder().decode(wrap.ivB64)
            biometricKeyManager.createDecryptCipher(iv)
        } catch (_: KeyPermanentlyInvalidatedException) {
            handleBiometricKeyInvalidated(
                "Fingerprint data changed on this device. Unlock with your PIN and re-enable fingerprint unlock in Settings.",
            )
            null
        } catch (_: Exception) {
            _uiState.update {
                it.copy(lockError = "Fingerprint unlock is temporarily unavailable. Use your PIN.")
            }
            null
        }
    }

    fun handleBiometricKeyInvalidated(message: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                runCatching { biometricKeyManager.deleteKey() }
                runCatching { repository.disableBiometric() }
            }
            val updatedHeader = withContext(Dispatchers.IO) {
                runCatching { repository.readHeader() }.getOrNull()
            }
            _uiState.update {
                it.copy(
                    header = updatedHeader ?: it.header?.copy(biometricWrap = null),
                    biometricInvalidatedNote = message,
                    lockError = null,
                )
            }
        }
    }

    fun prepareBiometricEncryptCipher(): Cipher? {
        if (!biometricKeyManager.isStrongBiometricAvailable()) {
            _uiState.update {
                it.copy(
                    biometricAvailable = false,
                    toastMessage = "Class 3 (strong) fingerprint is not enrolled on this device.",
                )
            }
            return null
        }
        return try {
            biometricKeyManager.createEncryptCipher()
        } catch (_: Exception) {
            _uiState.update {
                it.copy(toastMessage = "Could not initialize fingerprint key in Android Keystore.")
            }
            null
        }
    }

    fun unlockWithBiometricCipher(cipher: Cipher) {
        val startEpoch = lockEpoch.get()
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, busyLabel = "Unlocking…", lockError = null) }
            try {
                val ok = withContext(Dispatchers.IO) {
                    repository.unlockWithBiometricCipher(cipher)
                }
                if (lockEpoch.get() != startEpoch) {
                    if (ok) {
                        session.lock()
                    }
                    return@launch
                }
                if (ok) {
                    val headerAndIndex = withContext(Dispatchers.IO) {
                        if (lockEpoch.get() != startEpoch) null
                        else repository.readHeader() to repository.loadIndex()
                    }
                    if (headerAndIndex == null || lockEpoch.get() != startEpoch) {
                        session.lock()
                        return@launch
                    }
                    val (header, index) = headerAndIndex
                    cooldownTickerJob?.cancel()
                    _uiState.update {
                        it.copy(
                            screenState = ScreenState.UNLOCKED,
                            header = header,
                            index = index,
                            pendingDeletes = index.pendingDeletes,
                            cooldownRemainingMs = 0L,
                            lockError = null,
                            biometricInvalidatedNote = null,
                            isBusy = false,
                            busyLabel = null,
                            showCloudTip = !header.seenCloudTip,
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            busyLabel = null,
                            lockError = "Fingerprint unlock failed. Please enter your PIN.",
                        )
                    }
                }
            } catch (e: CancellationException) {
                if (lockEpoch.get() == startEpoch) {
                    _uiState.update { it.copy(isBusy = false, busyLabel = null) }
                }
                throw e
            } catch (_: Exception) {
                if (lockEpoch.get() == startEpoch) {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            busyLabel = null,
                            lockError = "Fingerprint unlock failed. Please enter your PIN.",
                        )
                    }
                }
            }
        }
    }

    fun enableBiometric(cipher: Cipher) {
        viewModelScope.launch {
            try {
                val updatedHeader = withContext(Dispatchers.IO) {
                    repository.enableBiometric(cipher)
                    repository.readHeader()
                }
                _uiState.update {
                    it.copy(
                        header = updatedHeader,
                        biometricInvalidatedNote = null,
                        toastMessage = "Fingerprint unlock enabled.",
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(toastMessage = "Could not enable fingerprint unlock.")
                }
            }
        }
    }

    fun disableBiometric() {
        viewModelScope.launch {
            val updatedHeader = withContext(Dispatchers.IO) {
                runCatching { biometricKeyManager.deleteKey() }
                repository.disableBiometric()
                repository.readHeader()
            }
            _uiState.update {
                it.copy(
                    header = updatedHeader,
                    biometricInvalidatedNote = null,
                    toastMessage = "Fingerprint unlock disabled.",
                )
            }
        }
    }

    fun refreshIndex() {
        if (!session.isUnlocked) return
        viewModelScope.launch {
            runWithIndexReload { repository.loadIndex() }
        }
    }

    fun createAlbum(name: String, onCreated: ((VaultAlbum) -> Unit)? = null) {
        val startEpoch = lockEpoch.get()
        viewModelScope.launch {
            try {
                val (album, index) = withContext(Dispatchers.IO) {
                    val created = repository.createAlbum(name)
                    created to repository.loadIndex()
                }
                if (lockEpoch.get() == startEpoch && session.isUnlocked) {
                    updateIndexIfUnlocked(index)
                    _uiState.update { it.copy(toastMessage = "Album \"${album.name}\" created.") }
                    onCreated?.invoke(album)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (lockEpoch.get() == startEpoch && session.isUnlocked) {
                    _uiState.update { it.copy(toastMessage = e.message ?: "Failed to create album.") }
                }
            }
        }
    }

    fun renameAlbum(albumId: String, newName: String) {
        val startEpoch = lockEpoch.get()
        viewModelScope.launch {
            try {
                val index = withContext(Dispatchers.IO) {
                    repository.renameAlbum(albumId, newName)
                    repository.loadIndex()
                }
                if (lockEpoch.get() == startEpoch && session.isUnlocked) {
                    updateIndexIfUnlocked(index)
                    _uiState.update { it.copy(toastMessage = "Album renamed.") }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (lockEpoch.get() == startEpoch && session.isUnlocked) {
                    _uiState.update { it.copy(toastMessage = e.message ?: "Failed to rename album.") }
                }
            }
        }
    }

    fun deleteAlbum(albumId: String, moveItemsToAlbumId: String?, onDeleted: () -> Unit = {}) {
        val startEpoch = lockEpoch.get()
        viewModelScope.launch {
            try {
                val deletedIds = _uiState.value.index.items
                    .filter { it.albumId == albumId }
                    .map { it.id }
                val index = withContext(Dispatchers.IO) {
                    repository.deleteAlbum(albumId, moveItemsToAlbumId)
                    if (moveItemsToAlbumId == null) {
                        deletedIds.forEach(thumbnailCache::remove)
                    }
                    repository.loadIndex()
                }
                if (lockEpoch.get() == startEpoch && session.isUnlocked) {
                    updateIndexIfUnlocked(index)
                    _uiState.update { it.copy(toastMessage = "Album deleted.") }
                    onDeleted()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (lockEpoch.get() == startEpoch && session.isUnlocked) {
                    _uiState.update { it.copy(toastMessage = e.message ?: "Failed to delete album.") }
                }
            }
        }
    }

    fun moveItems(mediaIds: Set<String>, targetAlbumId: String, onDone: () -> Unit = {}) {
        if (mediaIds.isEmpty()) return
        val startEpoch = lockEpoch.get()
        viewModelScope.launch {
            try {
                val index = withContext(Dispatchers.IO) {
                    repository.moveItems(mediaIds, targetAlbumId)
                    repository.loadIndex()
                }
                if (lockEpoch.get() == startEpoch && session.isUnlocked) {
                    updateIndexIfUnlocked(index)
                    _uiState.update {
                        it.copy(
                            toastMessage = "Moved ${mediaIds.size} ${if (mediaIds.size == 1) "item" else "items"}.",
                        )
                    }
                    onDone()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (lockEpoch.get() == startEpoch && session.isUnlocked) {
                    _uiState.update { it.copy(toastMessage = e.message ?: "Failed to move items.") }
                }
            }
        }
    }

    fun deleteItems(mediaIds: Set<String>, onDone: () -> Unit = {}) {
        if (mediaIds.isEmpty()) return
        val startEpoch = lockEpoch.get()
        viewModelScope.launch {
            try {
                val index = withContext(Dispatchers.IO) {
                    repository.deleteItems(mediaIds)
                    mediaIds.forEach(thumbnailCache::remove)
                    repository.loadIndex()
                }
                if (lockEpoch.get() == startEpoch && session.isUnlocked) {
                    updateIndexIfUnlocked(index)
                    _uiState.update {
                        it.copy(
                            toastMessage = "Deleted ${mediaIds.size} ${if (mediaIds.size == 1) "item" else "items"}.",
                        )
                    }
                    onDone()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (lockEpoch.get() == startEpoch && session.isUnlocked) {
                    _uiState.update { it.copy(toastMessage = e.message ?: "Failed to delete items.") }
                }
            }
        }
    }

    fun unhideItems(
        items: List<VaultMediaItem>,
        removeFromVault: Boolean,
        onDone: () -> Unit = {},
    ) {
        if (items.isEmpty()) return
        val startEpoch = lockEpoch.get()
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    busyLabel = "Restoring 1 of ${items.size}…",
                )
            }
            try {
                val result = mediaRestorer.unhideItems(
                    items = items,
                    removeFromVault = removeFromVault,
                    onProgress = { current, total ->
                        _uiState.update { state ->
                            if (lockEpoch.get() == startEpoch && session.isUnlocked && state.isBusy) {
                                state.copy(busyLabel = "Restoring $current of $total…")
                            } else {
                                state
                            }
                        }
                    },
                )
                if (removeFromVault) {
                    result.succeededIds.forEach(thumbnailCache::remove)
                }
                val index = if (lockEpoch.get() == startEpoch && session.isUnlocked) {
                    withContext(Dispatchers.IO) { repository.loadIndex() }
                } else {
                    null
                }
                val message = buildString {
                    val verb = if (removeFromVault) "Moved back" else "Saved copy of"
                    append("$verb ${result.succeededIds.size}")
                    if (result.succeededIds.size == 1) append(" item") else append(" items")
                    if (result.failedIds.isNotEmpty()) {
                        append(" (${result.failedIds.size} failed)")
                    }
                    append(".")
                }
                if (lockEpoch.get() == startEpoch && session.isUnlocked) {
                    if (index != null) {
                        updateIndexIfUnlocked(index)
                    }
                    _uiState.update {
                        it.copy(isBusy = false, busyLabel = null, toastMessage = message)
                    }
                    onDone()
                } else {
                    if (lockEpoch.get() == startEpoch) {
                        _uiState.update { it.copy(isBusy = false, busyLabel = null) }
                    }
                    syncLockStateFromSession()
                }
            } catch (e: CancellationException) {
                if (lockEpoch.get() == startEpoch) {
                    _uiState.update { it.copy(isBusy = false, busyLabel = null) }
                }
                throw e
            } catch (e: Exception) {
                if (lockEpoch.get() == startEpoch && session.isUnlocked) {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            busyLabel = null,
                            toastMessage = e.message ?: "Restore failed.",
                        )
                    }
                } else if (lockEpoch.get() == startEpoch) {
                    _uiState.update { it.copy(isBusy = false, busyLabel = null) }
                }
            }
        }
    }

    fun clearPendingDeletes(contentUris: Set<String>) {
        if (contentUris.isEmpty() || !session.isUnlocked) return
        viewModelScope.launch {
            try {
                val index = withContext(Dispatchers.IO) {
                    repository.clearPendingDeletes(contentUris)
                    repository.loadIndex()
                }
                updateIndexIfUnlocked(index)
            } catch (_: Exception) {
                // Keep UI responsive; entries remain until successfully cleared.
            }
        }
    }

    fun dismissAllPendingDeletes() {
        if (!session.isUnlocked) return
        val startEpoch = lockEpoch.get()
        viewModelScope.launch {
            try {
                val index = withContext(Dispatchers.IO) {
                    repository.dismissAllPendingDeletes()
                    repository.loadIndex()
                }
                if (lockEpoch.get() == startEpoch && session.isUnlocked) {
                    updateIndexIfUnlocked(index)
                    _uiState.update { it.copy(toastMessage = "Reminder dismissed.") }
                }
            } catch (_: Exception) {
                if (lockEpoch.get() == startEpoch && session.isUnlocked) {
                    _uiState.update { it.copy(toastMessage = "Could not dismiss reminder.") }
                }
            }
        }
    }

    fun changePin(currentPin: CharArray, newPin: CharArray, onSuccess: () -> Unit) {
        val startEpoch = lockEpoch.get()
        viewModelScope.launch {
            if (lockEpoch.get() != startEpoch || !session.isUnlocked) {
                KeyDerivation.zeroize(currentPin)
                KeyDerivation.zeroize(newPin)
                return@launch
            }
            _uiState.update { it.copy(changePinError = null) }
            val preHeader = withContext(Dispatchers.IO) {
                runCatching { repository.readHeader() }.getOrNull()
            }
            if (lockEpoch.get() != startEpoch || !session.isUnlocked) {
                KeyDerivation.zeroize(currentPin)
                KeyDerivation.zeroize(newPin)
                return@launch
            }
            if (preHeader != null) {
                val remaining = LockoutManager.remainingCooldownMs(
                    header = preHeader,
                    nowWallMs = System.currentTimeMillis(),
                    nowElapsedMs = SystemClock.elapsedRealtime(),
                )
                if (remaining > 0L) {
                    KeyDerivation.zeroize(currentPin)
                    KeyDerivation.zeroize(newPin)
                    _uiState.update {
                        it.copy(
                            header = preHeader,
                            cooldownRemainingMs = remaining,
                            changePinError = "Too many attempts. Try again in ${formatCooldown(remaining)}.",
                        )
                    }
                    startCooldownTicker(preHeader)
                    return@launch
                }
            }

            _uiState.update { it.copy(isBusy = true, busyLabel = "Updating PIN…") }
            try {
                val changed = withContext(Dispatchers.IO) {
                    repository.changePin(currentPin, newPin)
                }
                val updatedHeader = withContext(Dispatchers.IO) {
                    runCatching { repository.readHeader() }.getOrNull()
                }
                if (lockEpoch.get() != startEpoch || !session.isUnlocked) {
                    if (lockEpoch.get() == startEpoch) {
                        _uiState.update { it.copy(isBusy = false, busyLabel = null) }
                    }
                    return@launch
                }
                if (changed) {
                    cooldownTickerJob?.cancel()
                    _uiState.update {
                        it.copy(
                            header = updatedHeader,
                            cooldownRemainingMs = 0L,
                            changePinError = null,
                            isBusy = false,
                            busyLabel = null,
                            toastMessage = "PIN updated.",
                        )
                    }
                    onSuccess()
                } else {
                    val remaining = updatedHeader?.let {
                        LockoutManager.remainingCooldownMs(
                            header = it,
                            nowWallMs = System.currentTimeMillis(),
                            nowElapsedMs = SystemClock.elapsedRealtime(),
                        )
                    } ?: 0L
                    val errorMsg = if (remaining > 0L) {
                        "Incorrect current PIN. Locked for ${formatCooldown(remaining)}."
                    } else {
                        "Current PIN is incorrect."
                    }
                    _uiState.update {
                        it.copy(
                            header = updatedHeader,
                            cooldownRemainingMs = remaining,
                            changePinError = errorMsg,
                            isBusy = false,
                            busyLabel = null,
                        )
                    }
                    if (updatedHeader != null && remaining > 0L) {
                        startCooldownTicker(updatedHeader)
                    }
                }
            } catch (e: CancellationException) {
                if (lockEpoch.get() == startEpoch) {
                    _uiState.update { it.copy(isBusy = false, busyLabel = null) }
                }
                throw e
            } catch (e: Exception) {
                if (lockEpoch.get() == startEpoch && session.isUnlocked) {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            busyLabel = null,
                            changePinError = e.message ?: "Failed to update PIN.",
                        )
                    }
                } else if (lockEpoch.get() == startEpoch) {
                    _uiState.update { it.copy(isBusy = false, busyLabel = null) }
                }
            } finally {
                KeyDerivation.zeroize(currentPin)
                KeyDerivation.zeroize(newPin)
            }
        }
    }

    fun clearChangePinError() {
        _uiState.update { it.copy(changePinError = null) }
    }

    fun updateAutoLockTimeout(timeout: AutoLockTimeout) {
        val startEpoch = lockEpoch.get()
        viewModelScope.launch {
            val header = withContext(Dispatchers.IO) {
                repository.updateAutoLockTimeout(timeout)
                repository.readHeader()
            }
            if (lockEpoch.get() == startEpoch && session.isUnlocked) {
                _uiState.update { it.copy(header = header) }
            }
        }
    }

    fun markCloudTipSeen() {
        val startEpoch = lockEpoch.get()
        viewModelScope.launch {
            val header = withContext(Dispatchers.IO) {
                repository.markCloudTipSeen()
                repository.readHeader()
            }
            if (lockEpoch.get() == startEpoch && session.isUnlocked) {
                _uiState.update { it.copy(header = header, showCloudTip = false) }
            }
        }
    }

    fun setFavorite(mediaIds: Set<String>, favorite: Boolean) {
        if (mediaIds.isEmpty()) return
        val startEpoch = lockEpoch.get()
        viewModelScope.launch {
            try {
                val updated = withContext(Dispatchers.IO) {
                    repository.setFavorite(mediaIds, favorite)
                    repository.loadIndex()
                }
                if (lockEpoch.get() == startEpoch && session.isUnlocked) {
                    val label = if (favorite) {
                        if (mediaIds.size == 1) "Added to favorites." else "Added ${mediaIds.size} to favorites."
                    } else {
                        if (mediaIds.size == 1) "Removed from favorites." else "Removed ${mediaIds.size} from favorites."
                    }
                    _uiState.update { it.copy(index = updated, toastMessage = label) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (lockEpoch.get() == startEpoch && session.isUnlocked) {
                    _uiState.update { it.copy(toastMessage = e.message ?: "Could not update favorite.") }
                }
            }
        }
    }

    fun setAlbumCover(albumId: String, mediaId: String) {
        val startEpoch = lockEpoch.get()
        viewModelScope.launch {
            try {
                val updated = withContext(Dispatchers.IO) {
                    repository.setAlbumCover(albumId, mediaId)
                    repository.loadIndex()
                }
                if (lockEpoch.get() == startEpoch && session.isUnlocked) {
                    _uiState.update { it.copy(index = updated, toastMessage = "Album cover updated.") }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (lockEpoch.get() == startEpoch && session.isUnlocked) {
                    _uiState.update { it.copy(toastMessage = e.message ?: "Could not update album cover.") }
                }
            }
        }
    }

    fun refreshStorageMetrics() {
        val startEpoch = lockEpoch.get()
        viewModelScope.launch {
            val free = withContext(Dispatchers.IO) {
                runCatching { repository.fileStore.freeSpaceBytes() }.getOrDefault(0L)
            }
            if (lockEpoch.get() == startEpoch && session.isUnlocked) {
                _uiState.update { it.copy(freeSpaceBytes = free) }
            }
        }
    }

    fun verifyVaultIntegrity() {
        val startEpoch = lockEpoch.get()
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    busyLabel = "Verifying encrypted vault…",
                )
            }
            try {
                val (report, freeBytes) = withContext(Dispatchers.IO) {
                    val res = repository.verifyIntegrity { current, total ->
                        _uiState.update { state ->
                            if (lockEpoch.get() == startEpoch && session.isUnlocked && state.isBusy) {
                                state.copy(busyLabel = "Verifying $current / $total…")
                            } else {
                                state
                            }
                        }
                    }
                    res to runCatching { repository.fileStore.freeSpaceBytes() }.getOrDefault(0L)
                }
                if (lockEpoch.get() == startEpoch && session.isUnlocked) {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            busyLabel = null,
                            integrityReport = report,
                            freeSpaceBytes = freeBytes,
                            toastMessage = if (report.isHealthy && report.orphanCount == 0) {
                                "All ${report.totalItems} encrypted items verified."
                            } else {
                                "Integrity scan finished."
                            },
                        )
                    }
                } else if (lockEpoch.get() == startEpoch) {
                    _uiState.update { it.copy(isBusy = false, busyLabel = null) }
                }
            } catch (e: CancellationException) {
                if (lockEpoch.get() == startEpoch) {
                    _uiState.update { it.copy(isBusy = false, busyLabel = null) }
                }
                throw e
            } catch (e: Exception) {
                if (lockEpoch.get() == startEpoch && session.isUnlocked) {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            busyLabel = null,
                            toastMessage = e.message ?: "Integrity check failed.",
                        )
                    }
                } else if (lockEpoch.get() == startEpoch) {
                    _uiState.update { it.copy(isBusy = false, busyLabel = null) }
                }
            }
        }
    }

    fun cleanupOrphans() {
        val currentReport = _uiState.value.integrityReport ?: return
        if (currentReport.orphanCount == 0) return
        val startEpoch = lockEpoch.get()
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, busyLabel = "Cleaning orphaned files…") }
            try {
                val removed = withContext(Dispatchers.IO) {
                    repository.cleanupOrphans(currentReport.orphanBlobIds, currentReport.orphanThumbIds)
                }
                val refreshedReport = withContext(Dispatchers.IO) {
                    repository.verifyIntegrity()
                }
                val free = withContext(Dispatchers.IO) {
                    runCatching { repository.fileStore.freeSpaceBytes() }.getOrDefault(0L)
                }
                if (lockEpoch.get() == startEpoch && session.isUnlocked) {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            busyLabel = null,
                            integrityReport = refreshedReport,
                            freeSpaceBytes = free,
                            toastMessage = "Removed $removed orphaned file(s).",
                        )
                    }
                } else if (lockEpoch.get() == startEpoch) {
                    _uiState.update { it.copy(isBusy = false, busyLabel = null) }
                }
            } catch (e: CancellationException) {
                if (lockEpoch.get() == startEpoch) {
                    _uiState.update { it.copy(isBusy = false, busyLabel = null) }
                }
                throw e
            } catch (e: Exception) {
                if (lockEpoch.get() == startEpoch && session.isUnlocked) {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            busyLabel = null,
                            toastMessage = e.message ?: "Cleanup failed.",
                        )
                    }
                } else if (lockEpoch.get() == startEpoch) {
                    _uiState.update { it.copy(isBusy = false, busyLabel = null) }
                }
            }
        }
    }

    fun exportBackup(contentResolver: ContentResolver, uri: Uri, passphrase: CharArray) {
        val startEpoch = lockEpoch.get()
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    busyLabel = "Exporting encrypted backup…",
                    backupStatus = BackupStatus("Exporting encrypted backup…", inProgress = true),
                )
            }
            try {
                withContext(Dispatchers.IO) {
                    val out = contentResolver.openOutputStream(uri)
                        ?: throw IOException("Unable to open destination file.")
                    out.use { stream ->
                        repository.exportBackup(
                            backupPassphrase = passphrase,
                            output = stream,
                            onProgress = { written, total ->
                                val pct = if (total > 0L) ((written * 100L) / total).toInt().coerceIn(0, 100) else 0
                                _uiState.update { state ->
                                    if (lockEpoch.get() == startEpoch && session.isUnlocked && state.isBusy) {
                                        state.copy(busyLabel = "Exporting backup… $pct%")
                                    } else {
                                        state
                                    }
                                }
                            },
                        )
                    }
                }
                if (lockEpoch.get() == startEpoch && session.isUnlocked) {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            busyLabel = null,
                            backupStatus = BackupStatus("Backup exported successfully."),
                            toastMessage = "Encrypted backup exported.",
                        )
                    }
                } else if (lockEpoch.get() == startEpoch) {
                    _uiState.update { it.copy(isBusy = false, busyLabel = null) }
                }
            } catch (e: CancellationException) {
                if (lockEpoch.get() == startEpoch) {
                    _uiState.update { it.copy(isBusy = false, busyLabel = null) }
                }
                throw e
            } catch (e: Exception) {
                if (lockEpoch.get() == startEpoch && session.isUnlocked) {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            busyLabel = null,
                            backupStatus = BackupStatus("Export failed: ${e.message ?: "unknown error"}", isError = true),
                            toastMessage = "Backup export failed.",
                        )
                    }
                } else if (lockEpoch.get() == startEpoch) {
                    _uiState.update { it.copy(isBusy = false, busyLabel = null) }
                }
            } finally {
                KeyDerivation.zeroize(passphrase)
            }
        }
    }

    fun restoreBackup(
        contentResolver: ContentResolver,
        uri: Uri,
        passphrase: CharArray,
        newDevicePin: CharArray,
    ) {
        val startEpoch = lockEpoch.get()
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    busyLabel = "Verifying & restoring backup…",
                    backupStatus = BackupStatus("Verifying & restoring backup…", inProgress = true),
                )
            }
            try {
                val restored = withContext(Dispatchers.IO) {
                    val input = contentResolver.openInputStream(uri)
                        ?: throw IOException("Unable to open backup file.")
                    input.use { stream ->
                        repository.restoreBackup(
                            backupPassphrase = passphrase,
                            newDevicePin = newDevicePin,
                            input = stream,
                            onProgress = { bytes ->
                                val mb = bytes / (1024L * 1024L)
                                _uiState.update { state ->
                                    if (lockEpoch.get() == startEpoch && state.isBusy) {
                                        state.copy(busyLabel = "Restoring backup… ${mb} MB")
                                    } else {
                                        state
                                    }
                                }
                            },
                        )
                    }
                    // Restored header has biometricWrap = null and a fresh DEK; drop old keystore key.
                    runCatching { biometricKeyManager.deleteKey() }
                    thumbnailCache.clear()
                    if (lockEpoch.get() != startEpoch) {
                        session.lock()
                        return@withContext null
                    }
                    repository.readHeader() to repository.loadIndex()
                }
                if (restored == null || lockEpoch.get() != startEpoch) {
                    session.lock()
                    transitionToLocked()
                    return@launch
                }
                val (header, index) = restored
                cooldownTickerJob?.cancel()
                _uiState.update {
                    it.copy(
                        screenState = ScreenState.UNLOCKED,
                        header = header,
                        index = index,
                        pendingDeletes = index.pendingDeletes,
                        cooldownRemainingMs = 0L,
                        isBusy = false,
                        busyLabel = null,
                        integrityReport = null,
                        biometricInvalidatedNote = null,
                        backupStatus = BackupStatus("Restored ${index.items.size} items across ${index.albums.size} albums."),
                        toastMessage = "Backup restored.",
                    )
                }
            } catch (e: CancellationException) {
                if (lockEpoch.get() == startEpoch) {
                    _uiState.update { it.copy(isBusy = false, busyLabel = null) }
                }
                throw e
            } catch (e: BackupArchive.BackupException) {
                if (lockEpoch.get() == startEpoch) {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            busyLabel = null,
                            backupStatus = BackupStatus("Restore failed: ${e.message}", isError = true),
                            toastMessage = e.message ?: "Restore failed.",
                        )
                    }
                }
            } catch (e: Exception) {
                if (lockEpoch.get() == startEpoch) {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            busyLabel = null,
                            backupStatus = BackupStatus("Restore failed: ${e.message ?: "unknown error"}", isError = true),
                            toastMessage = "Backup restore failed.",
                        )
                    }
                }
            } finally {
                KeyDerivation.zeroize(passphrase)
                KeyDerivation.zeroize(newDevicePin)
            }
        }
    }

    suspend fun loadThumbnail(mediaId: String): Bitmap? {
        if (!session.isUnlocked) return null
        thumbnailCache.get(mediaId)?.let { return it }
        return withContext(Dispatchers.IO) {
            if (!session.isUnlocked) return@withContext null
            val decoded = runCatching {
                session.withDekCopy { dek ->
                    ThumbnailDecoder.decodeVaultThumb(repository.fileStore, mediaId, dek)
                }
            }.getOrNull() ?: return@withContext null

            if (session.isUnlocked) {
                thumbnailCache.put(mediaId, decoded)
                // Close any race where lock happened concurrently with put().
                if (!session.isUnlocked) {
                    thumbnailCache.clear()
                    return@withContext null
                }
                decoded
            } else {
                null
            }
        }
    }

    fun freeSpaceBytes(): Long = repository.fileStore.freeSpaceBytes()

    suspend fun loadVaultPhoto(
        item: VaultMediaItem,
        maxWidth: Int,
        maxHeight: Int,
    ): Bitmap? {
        if (!session.isUnlocked || maxWidth <= 0 || maxHeight <= 0) return null
        val startEpoch = lockEpoch.get()
        return withContext(Dispatchers.IO) {
            if (!session.isUnlocked || lockEpoch.get() != startEpoch) return@withContext null
            val decoded = runCatching {
                session.withDekCopy { dek ->
                    ThumbnailDecoder.decodeVaultPhoto(
                        fileStore = repository.fileStore,
                        item = item,
                        dek = dek,
                        maxWidth = maxWidth,
                        maxHeight = maxHeight,
                    )
                }
            }.getOrNull() ?: return@withContext null
            if (!session.isUnlocked || lockEpoch.get() != startEpoch) {
                decoded.recycle()
                null
            } else {
                decoded
            }
        }
    }

    suspend fun runImportBatch(
        albumId: String,
        items: List<DeviceMediaItem>,
        shouldStop: () -> Boolean,
    ): MediaImporter.ImportBatchResult {
        val startEpoch = lockEpoch.get()
        setImportProgress(
            MediaImporter.ImportProgress(
                current = 0,
                total = items.size,
                currentName = items.firstOrNull()?.displayName.orEmpty(),
            ),
        )
        return try {
            val result = mediaImporter.importBatch(
                albumId = albumId,
                items = items,
                shouldStop = {
                    shouldStop() || !session.isUnlocked || lockEpoch.get() != startEpoch
                },
                onProgress = { progress ->
                    _uiState.update { state ->
                        if (lockEpoch.get() == startEpoch && state.isBusy) {
                            state.copy(
                                importProgress = progress,
                                isBusy = true,
                                busyLabel = "Hiding ${progress.current} of ${progress.total}…",
                            )
                        } else {
                            state
                        }
                    }
                },
            )
            if (session.isUnlocked && lockEpoch.get() == startEpoch) {
                runWithIndexReload { repository.loadIndex() }
            }
            result
        } finally {
            _uiState.update { state ->
                if (lockEpoch.get() == startEpoch) {
                    state.copy(
                        importProgress = null,
                        isBusy = false,
                        busyLabel = null,
                    )
                } else {
                    state
                }
            }
        }
    }

    fun setImportProgress(progress: MediaImporter.ImportProgress?) {
        _uiState.update {
            it.copy(
                importProgress = progress,
                isBusy = progress != null,
                busyLabel = progress?.let { p -> "Hiding ${p.current} of ${p.total}…" },
            )
        }
    }

    fun showMessage(message: String) {
        _uiState.update { it.copy(toastMessage = message) }
    }

    fun consumeToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    fun clearBackupStatus() {
        _uiState.update { it.copy(backupStatus = null) }
    }

    private fun startCooldownTicker(header: VaultHeader) {
        cooldownTickerJob?.cancel()
        cooldownTickerJob = viewModelScope.launch {
            while (isActive) {
                val remaining = LockoutManager.remainingCooldownMs(
                    header = header,
                    nowWallMs = System.currentTimeMillis(),
                    nowElapsedMs = SystemClock.elapsedRealtime(),
                )
                _uiState.update { state ->
                    if (remaining <= 0L) {
                        state.copy(
                            cooldownRemainingMs = 0L,
                            lockError = if (state.screenState == ScreenState.LOCKED) null else state.lockError,
                            changePinError = if (state.changePinError?.contains("Try again") == true) null else state.changePinError,
                        )
                    } else {
                        state.copy(cooldownRemainingMs = remaining)
                    }
                }
                if (remaining <= 0L) break
                delay(1_000L)
            }
        }
    }

    private suspend fun runWithIndexReload(loader: () -> VaultIndex) {
        val loaded = withContext(Dispatchers.IO) {
            runCatching(loader).getOrNull()
        }
        if (loaded != null) {
            updateIndexIfUnlocked(loaded)
        }
    }

    private fun updateIndexIfUnlocked(index: VaultIndex) {
        if (!session.isUnlocked) return
        _uiState.update {
            it.copy(
                index = index,
                pendingDeletes = index.pendingDeletes,
            )
        }
    }

    override fun onCleared() {
        cooldownTickerJob?.cancel()
        super.onCleared()
    }
}

class VaultViewModelFactory(
    private val app: VaultApp,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(VaultViewModel::class.java)) {
            return VaultViewModel(
                repository = app.repository,
                session = app.session,
                biometricKeyManager = app.biometricKeyManager,
                thumbnailCache = app.thumbnailCache,
                deviceMediaScanner = app.deviceMediaScanner,
                mediaImporter = app.mediaImporter,
                mediaRestorer = app.mediaRestorer,
            ) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
