package com.personal.albumvault.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class MediaType {
    PHOTO,
    VIDEO,
}

@Serializable
enum class AutoLockTimeout(val seconds: Long) {
    IMMEDIATE(0),
    SECONDS_30(30),
    MINUTE_1(60),
    MINUTES_5(300),
}

@Serializable
data class BiometricWrap(
    val ivB64: String,
    val ciphertextB64: String,
)

@Serializable
data class VaultHeader(
    val version: Int = 1,
    val kdfIterations: Int,
    val saltB64: String,
    val pinWrapIvB64: String,
    val pinWrapCiphertextB64: String,
    val biometricWrap: BiometricWrap? = null,
    val failedAttempts: Int = 0,
    val lockoutUntilWallMs: Long = 0L,
    val lockoutRemainingMsAtStart: Long = 0L,
    val lockoutStartElapsedMs: Long? = null,
    val autoLockTimeout: AutoLockTimeout = AutoLockTimeout.IMMEDIATE,
    val seenCloudTip: Boolean = false,
)

@Serializable
data class VaultAlbum(
    val id: String,
    val name: String,
    val createdAtMs: Long,
    val coverMediaId: String? = null,
)

@Serializable
data class VaultMediaItem(
    val id: String,
    val albumId: String,
    val type: MediaType,
    val mimeType: String,
    val originalDisplayName: String,
    val originalRelativePath: String?,
    val originalDateTakenMs: Long?,
    val originalDateModifiedSec: Long?,
    val width: Int,
    val height: Int,
    val durationMs: Long,
    val plaintextSizeBytes: Long,
    val isChunked: Boolean,
    val createdAtMs: Long,
    val importedAtMs: Long,
    val isFavorite: Boolean = false,
)

@Serializable
data class PendingDeleteEntry(
    val mediaId: String,
    val contentUri: String,
    val displayName: String,
)

@Serializable
data class VaultIndex(
    val version: Int = 1,
    val albums: List<VaultAlbum> = emptyList(),
    val items: List<VaultMediaItem> = emptyList(),
    val pendingDeletes: List<PendingDeleteEntry> = emptyList(),
)

data class VaultIntegrityReport(
    val totalItems: Int,
    val validItems: Int,
    val missingBlobIds: List<String>,
    val corruptBlobIds: List<String>,
    val missingThumbIds: List<String>,
    val orphanBlobIds: List<String>,
    val orphanThumbIds: List<String>,
    val totalPhotoBytes: Long,
    val totalVideoBytes: Long,
) {
    val isHealthy: Boolean
        get() = missingBlobIds.isEmpty() && corruptBlobIds.isEmpty() && missingThumbIds.isEmpty()

    val orphanCount: Int
        get() = orphanBlobIds.size + orphanThumbIds.size
}
