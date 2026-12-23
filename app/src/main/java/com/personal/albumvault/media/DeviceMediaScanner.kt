package com.personal.albumvault.media

import android.content.ContentUris
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.personal.albumvault.core.model.MediaType

data class DeviceMediaItem(
    val contentUri: Uri,
    val bucketId: String,
    val bucketName: String,
    val displayName: String,
    val relativePath: String?,
    val mimeType: String,
    val type: MediaType,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val durationMs: Long,
    val dateTakenMs: Long?,
    val dateModifiedSec: Long?,
)

data class DeviceAlbum(
    val bucketId: String,
    val name: String,
    val items: List<DeviceMediaItem>,
    val coverUri: Uri,
)

class DeviceMediaScanner(
    private val context: Context,
) {
    fun loadDeviceMedia(): List<DeviceMediaItem> {
        val items = mutableListOf<DeviceMediaItem>()
        items += queryCollection(
            collectionUri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            type = MediaType.PHOTO,
        )
        items += queryCollection(
            collectionUri = MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            type = MediaType.VIDEO,
        )
        return items.sortedByDescending(::sortTimestampMs)
    }

    fun groupIntoAlbums(items: List<DeviceMediaItem>): List<DeviceAlbum> {
        if (items.isEmpty()) return emptyList()
        return items
            .groupBy { it.bucketId }
            .entries
            .map { (bucketId, bucketItems) ->
                val sorted = bucketItems.sortedByDescending(::sortTimestampMs)
                val first = sorted.first()
                DeviceAlbum(
                    bucketId = bucketId,
                    name = first.bucketName.ifBlank { DEFAULT_BUCKET_NAME },
                    items = sorted,
                    coverUri = first.contentUri,
                )
            }
            .sortedWith(
                compareByDescending<DeviceAlbum> { it.items.size }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name },
            )
    }

    private fun queryCollection(
        collectionUri: Uri,
        type: MediaType,
    ): List<DeviceMediaItem> {
        val projection = buildList {
            add(MediaStore.MediaColumns._ID)
            add(MediaStore.MediaColumns.BUCKET_ID)
            add(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
            add(MediaStore.MediaColumns.DISPLAY_NAME)
            add(MediaStore.MediaColumns.MIME_TYPE)
            add(MediaStore.MediaColumns.SIZE)
            add(MediaStore.MediaColumns.WIDTH)
            add(MediaStore.MediaColumns.HEIGHT)
            add(dateTakenColumn(type))
            add(MediaStore.MediaColumns.DATE_MODIFIED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.MediaColumns.RELATIVE_PATH)
            }
            if (type == MediaType.VIDEO) {
                add(MediaStore.Video.VideoColumns.DURATION)
            }
        }.toTypedArray()

        val selectionParts = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add("${MediaStore.MediaColumns.IS_PENDING} = 0")
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                add("${MediaStore.MediaColumns.IS_TRASHED} = 0")
            }
        }
        val selection = selectionParts.takeIf { it.isNotEmpty() }?.joinToString(" AND ")
        val sortOrder = "${MediaStore.MediaColumns.DATE_MODIFIED} DESC"
        val results = mutableListOf<DeviceMediaItem>()
        val cursor = try {
            context.contentResolver.query(
                collectionUri,
                projection,
                selection,
                null,
                sortOrder,
            )
        } catch (_: SecurityException) {
            return emptyList()
        } catch (_: IllegalArgumentException) {
            // Some older OEM providers reject IS_TRASHED/IS_PENDING in selection; retry unfiltered.
            try {
                context.contentResolver.query(collectionUri, projection, null, null, sortOrder)
            } catch (_: SecurityException) {
                return emptyList()
            }
        }

        cursor?.use { c ->
            val idIdx = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val bucketIdIdx = c.getColumnIndex(MediaStore.MediaColumns.BUCKET_ID)
            val bucketNameIdx = c.getColumnIndex(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
            val displayNameIdx = c.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
            val mimeTypeIdx = c.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
            val sizeIdx = c.getColumnIndex(MediaStore.MediaColumns.SIZE)
            val widthIdx = c.getColumnIndex(MediaStore.MediaColumns.WIDTH)
            val heightIdx = c.getColumnIndex(MediaStore.MediaColumns.HEIGHT)
            val dateTakenIdx = c.getColumnIndex(dateTakenColumn(type))
            val dateModifiedIdx = c.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
            val relativePathIdx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                c.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
            } else {
                -1
            }
            val durationIdx = if (type == MediaType.VIDEO) {
                c.getColumnIndex(MediaStore.Video.VideoColumns.DURATION)
            } else {
                -1
            }

            while (c.moveToNext()) {
                val id = c.getLong(idIdx)
                val uri = ContentUris.withAppendedId(collectionUri, id)
                val bucketId = c.getStringOrNull(bucketIdIdx)?.takeIf { it.isNotBlank() }
                    ?: DEFAULT_BUCKET_ID
                val bucketName = c.getStringOrNull(bucketNameIdx)?.takeIf { it.isNotBlank() }
                    ?: DEFAULT_BUCKET_NAME
                val displayName = c.getStringOrNull(displayNameIdx)?.takeIf { it.isNotBlank() }
                    ?: "media_$id"
                val mimeType = c.getStringOrNull(mimeTypeIdx)?.takeIf { it.isNotBlank() }
                    ?: if (type == MediaType.VIDEO) DEFAULT_VIDEO_MIME else DEFAULT_IMAGE_MIME
                val sizeBytes = c.getLongOrZero(sizeIdx).coerceAtLeast(0L)
                val width = c.getIntOrZero(widthIdx).coerceAtLeast(0)
                val height = c.getIntOrZero(heightIdx).coerceAtLeast(0)
                val durationMs = if (durationIdx >= 0) c.getLongOrZero(durationIdx).coerceAtLeast(0L) else 0L
                val dateTakenMs = c.getPositiveLongOrNull(dateTakenIdx)
                val dateModifiedSec = c.getPositiveLongOrNull(dateModifiedIdx)
                val relativePath = c.getStringOrNull(relativePathIdx)?.takeIf { it.isNotBlank() }

                results += DeviceMediaItem(
                    contentUri = uri,
                    bucketId = bucketId,
                    bucketName = bucketName,
                    displayName = displayName,
                    relativePath = relativePath,
                    mimeType = mimeType,
                    type = type,
                    sizeBytes = sizeBytes,
                    width = width,
                    height = height,
                    durationMs = durationMs,
                    dateTakenMs = dateTakenMs,
                    dateModifiedSec = dateModifiedSec,
                )
            }
        }
        return results
    }

    private fun dateTakenColumn(type: MediaType): String =
        if (type == MediaType.VIDEO) {
            MediaStore.Video.VideoColumns.DATE_TAKEN
        } else {
            MediaStore.Images.ImageColumns.DATE_TAKEN
        }

    private fun sortTimestampMs(item: DeviceMediaItem): Long =
        item.dateTakenMs ?: item.dateModifiedSec?.times(1_000L) ?: 0L

    private fun Cursor.getStringOrNull(columnIndex: Int): String? =
        if (columnIndex >= 0 && !isNull(columnIndex)) getString(columnIndex) else null

    private fun Cursor.getLongOrZero(columnIndex: Int): Long =
        if (columnIndex >= 0 && !isNull(columnIndex)) getLong(columnIndex) else 0L

    private fun Cursor.getIntOrZero(columnIndex: Int): Int =
        if (columnIndex >= 0 && !isNull(columnIndex)) getInt(columnIndex) else 0

    private fun Cursor.getPositiveLongOrNull(columnIndex: Int): Long? {
        if (columnIndex < 0 || isNull(columnIndex)) return null
        val value = getLong(columnIndex)
        return if (value > 0L) value else null
    }

    private companion object {
        const val DEFAULT_BUCKET_ID = "unknown"
        const val DEFAULT_BUCKET_NAME = "Unnamed"
        const val DEFAULT_IMAGE_MIME = "image/jpeg"
        const val DEFAULT_VIDEO_MIME = "video/mp4"
    }
}
