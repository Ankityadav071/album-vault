package com.personal.albumvault.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import com.personal.albumvault.core.crypto.ChunkedStreamCipher
import com.personal.albumvault.core.crypto.KeyDerivation
import com.personal.albumvault.core.crypto.VaultCipher
import com.personal.albumvault.core.model.VaultMediaItem
import com.personal.albumvault.core.storage.VaultFileStore
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.security.GeneralSecurityException

object ThumbnailDecoder {
    private const val STREAM_BUFFER_SIZE = 65_536
    private const val MAX_PHOTO_DECODE_BYTES = 128L * 1024L * 1024L

    fun decodeBoundedSampled(
        bytes: ByteArray,
        maxWidth: Int,
        maxHeight: Int,
    ): Bitmap? {
        if (bytes.isEmpty() || maxWidth <= 0 || maxHeight <= 0) {
            return null
        }

        val bounds = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val srcW = bounds.outWidth
        val srcH = bounds.outHeight
        if (srcW <= 0 || srcH <= 0) {
            return null
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = calculateInSampleSize(srcW, srcH, maxWidth, maxHeight)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts) ?: return null
        return scaleDownIfNeeded(decoded, maxWidth, maxHeight)
    }

    fun decodeVaultPhoto(
        fileStore: VaultFileStore,
        item: VaultMediaItem,
        dek: ByteArray,
        maxWidth: Int,
        maxHeight: Int,
    ): Bitmap? {
        val blobFile = fileStore.blobFile(item.id)
        if (!blobFile.isFile) {
            return null
        }
        val plaintext: ByteArray = try {
            if (!item.isChunked) {
                val blobBytes = blobFile.readBytes()
                VaultCipher.decryptObject(blobBytes, dek, item.id, purpose = "photo")
            } else {
                readChunkedPhotoPlaintext(blobFile, dek, item.id) ?: return null
            }
        } catch (_: GeneralSecurityException) {
            return null
        } catch (_: IOException) {
            return null
        } catch (_: IllegalArgumentException) {
            return null
        }

        return try {
            decodeBoundedSampled(plaintext, maxWidth, maxHeight)
        } finally {
            KeyDerivation.zeroize(plaintext)
        }
    }

    fun decodeVaultThumb(
        fileStore: VaultFileStore,
        mediaId: String,
        dek: ByteArray,
    ): Bitmap? {
        val thumbFile = fileStore.thumbFile(mediaId)
        if (!thumbFile.isFile) {
            return null
        }
        val plaintext = try {
            val encrypted = thumbFile.readBytes()
            VaultCipher.decryptObject(encrypted, dek, mediaId, purpose = "thumb")
        } catch (_: GeneralSecurityException) {
            return null
        } catch (_: IOException) {
            return null
        } catch (_: IllegalArgumentException) {
            return null
        }

        return try {
            if (plaintext.isEmpty()) null
            else BitmapFactory.decodeByteArray(plaintext, 0, plaintext.size)
        } finally {
            KeyDerivation.zeroize(plaintext)
        }
    }

    fun createImageThumbnailJpeg(
        context: Context,
        uri: Uri,
        maxEdgePx: Int = 360,
        quality: Int = 80,
    ): ByteArray? {
        if (maxEdgePx <= 0) return null
        val clampedQuality = quality.coerceIn(1, 100)

        val bitmap: Bitmap? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            decodeImageWithImageDecoder(context, uri, maxEdgePx)
                ?: decodeImageWithBitmapFactory(context, uri, maxEdgePx)
        } else {
            decodeImageWithBitmapFactory(context, uri, maxEdgePx)
        }

        if (bitmap == null) return null
        val scaled = scaleDownIfNeeded(bitmap, maxEdgePx, maxEdgePx)
        return try {
            compressToJpeg(scaled, clampedQuality)
        } finally {
            if (scaled !== bitmap) {
                bitmap.recycle()
            }
            scaled.recycle()
        }
    }

    fun createVideoThumbnailJpeg(
        context: Context,
        uri: Uri,
        maxEdgePx: Int = 360,
        quality: Int = 80,
    ): ByteArray? {
        if (maxEdgePx <= 0) return null
        val clampedQuality = quality.coerceIn(1, 100)

        val retriever = MediaMetadataRetriever()
        var frame: Bitmap? = null
        var scaled: Bitmap? = null
        return try {
            retriever.setDataSource(context, uri)
            frame = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                retriever.getScaledFrameAtTime(
                    -1L,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    maxEdgePx,
                    maxEdgePx,
                )
            } else {
                retriever.getFrameAtTime(-1L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            } ?: retriever.frameAtTime

            val rawFrame = frame ?: return null
            scaled = scaleDownIfNeeded(rawFrame, maxEdgePx, maxEdgePx)
            compressToJpeg(scaled, clampedQuality)
        } catch (_: RuntimeException) {
            null
        } catch (_: IOException) {
            null
        } finally {
            if (scaled != null && scaled !== frame) {
                scaled.recycle()
            }
            frame?.recycle()
            try {
                retriever.release()
            } catch (_: Exception) {
                // Ignore release errors.
            }
        }
    }

    private fun readChunkedPhotoPlaintext(
        blobFile: java.io.File,
        dek: ByteArray,
        fileId: String,
    ): ByteArray? {
        val out = ZeroizingByteArrayOutputStream()
        val buf = ByteArray(STREAM_BUFFER_SIZE)
        return try {
            ChunkedStreamCipher.ChunkReader(blobFile, dek, fileId, purpose = "photo").use { reader ->
                if (reader.plaintextLength > MAX_PHOTO_DECODE_BYTES) {
                    return null
                }
                var offset = 0L
                while (true) {
                    val n = reader.readAt(offset, buf, 0, buf.size)
                    if (n == -1) break
                    out.write(buf, 0, n)
                    offset += n.toLong()
                }
                out.toByteArray()
            }
        } finally {
            KeyDerivation.zeroize(buf)
            out.zeroizeAndReset()
        }
    }

    private fun decodeImageWithImageDecoder(
        context: Context,
        uri: Uri,
        maxEdgePx: Int,
    ): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
        return try {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                val srcW = info.size.width
                val srcH = info.size.height
                val (targetW, targetH) = fitWithinBounds(srcW, srcH, maxEdgePx, maxEdgePx)
                decoder.setTargetSize(targetW, targetH)
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } catch (_: IOException) {
            null
        } catch (_: RuntimeException) {
            null
        }
    }

    private fun decodeImageWithBitmapFactory(
        context: Context,
        uri: Uri,
        maxEdgePx: Int,
    ): Bitmap? {
        val resolver = context.contentResolver
        return try {
            val bounds = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            resolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(input, null, bounds)
            } ?: return null

            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                return null
            }

            val opts = BitmapFactory.Options().apply {
                inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxEdgePx, maxEdgePx)
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            resolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(input, null, opts)
            }
        } catch (_: IOException) {
            null
        } catch (_: SecurityException) {
            null
        }
    }

    private fun compressToJpeg(bitmap: Bitmap, quality: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val ok = bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
        return if (ok) out.toByteArray() else null
    }

    private fun scaleDownIfNeeded(
        bitmap: Bitmap,
        maxWidth: Int,
        maxHeight: Int,
    ): Bitmap {
        val srcW = bitmap.width
        val srcH = bitmap.height
        if (srcW <= maxWidth && srcH <= maxHeight) {
            return bitmap
        }
        val (targetW, targetH) = fitWithinBounds(srcW, srcH, maxWidth, maxHeight)
        val scaled = Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
        if (scaled !== bitmap) {
            bitmap.recycle()
        }
        return scaled
    }

    private fun fitWithinBounds(
        width: Int,
        height: Int,
        maxWidth: Int,
        maxHeight: Int,
    ): Pair<Int, Int> {
        if (width <= 0 || height <= 0) return 1 to 1
        if (width <= maxWidth && height <= maxHeight) return width to height
        val scale = minOf(maxWidth.toFloat() / width.toFloat(), maxHeight.toFloat() / height.toFloat())
        val targetW = (width * scale).toInt().coerceAtLeast(1)
        val targetH = (height * scale).toInt().coerceAtLeast(1)
        return targetW to targetH
    }

    private fun calculateInSampleSize(
        srcWidth: Int,
        srcHeight: Int,
        reqWidth: Int,
        reqHeight: Int,
    ): Int {
        var inSampleSize = 1
        if (srcHeight > reqHeight || srcWidth > reqWidth) {
            val halfHeight = srcHeight / 2
            val halfWidth = srcWidth / 2
            while (halfHeight / inSampleSize >= reqHeight && halfWidth / inSampleSize >= reqWidth) {
                inSampleSize *= 2
            }
        }
        return inSampleSize
    }

    private class ZeroizingByteArrayOutputStream : ByteArrayOutputStream() {
        fun zeroizeAndReset() {
            KeyDerivation.zeroize(buf)
            reset()
        }
    }
}
