package com.v2ray.ang.util

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import androidx.annotation.RequiresApi
import com.v2ray.ang.AppConfig
import java.io.ByteArrayOutputStream
import java.io.InputStream

/**
 * Turns a picked photo into one small JPEG before it is uploaded.
 *
 * Re-encoding drops EXIF metadata (including GPS coordinates), applies the camera orientation so
 * the owner sees the receipt upright, and keeps the request far below the server's 3 MB cap.
 * Every method here is blocking and must run on [kotlinx.coroutines.Dispatchers.IO].
 *
 * Android 9 and newer decode through [ImageDecoder], which also reads the HEIC/HEIF files some
 * phone cameras produce and that [BitmapFactory] reports as an unreadable image. That decoder
 * already applies the EXIF orientation, so the manual rotation below runs only on the legacy path.
 */
object ReceiptImage {

    private const val MAX_DIMENSION = 1600
    private const val JPEG_QUALITY = 85
    private const val MAX_BYTES = 3 * 1024 * 1024

    class Prepared(val bytes: ByteArray, val mime: String)

    /** Returns null when the URI cannot be decoded or the result would still exceed the cap. */
    fun prepare(context: Context, uri: Uri): Prepared? {
        val resolver = context.contentResolver
        return try {
            val decoded = decodeUpright(resolver, uri)
            if (decoded == null) {
                // A format this device cannot decode is reported on screen; the reason is logged so
                // the failure can be told apart from a rejected upload.
                LogUtil.w(AppConfig.TAG, "Receipt image could not be decoded by either decoder")
                return null
            }
            val bitmap = limitSize(decoded)
            val output = ByteArrayOutputStream()
            val encoded = bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, output)
            bitmap.recycle()
            val bytes = output.toByteArray()
            if (!encoded || bytes.isEmpty()) {
                LogUtil.w(AppConfig.TAG, "Receipt image could not be encoded as JPEG")
                return null
            }
            if (bytes.size > MAX_BYTES) {
                LogUtil.w(
                    AppConfig.TAG,
                    "Receipt image is still ${bytes.size} bytes after re-encoding"
                )
                return null
            }
            Prepared(bytes, "image/jpeg")
        } catch (e: OutOfMemoryError) {
            LogUtil.w(AppConfig.TAG, "Receipt image was too large to decode", e)
            null
        } catch (e: Exception) {
            // The URI is deliberately not logged: it can carry a local path or a cloud id.
            LogUtil.w(AppConfig.TAG, "Receipt image could not be read", e)
            null
        }
    }

    /** Decodes the picked image upright, preferring the platform decoder that handles HEIC/HEIF. */
    private fun decodeUpright(resolver: ContentResolver, uri: Uri): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            decodeWithImageDecoder(resolver, uri)?.let { return it }
        }
        val legacy = decodeWithBitmapFactory(resolver, uri) ?: return null
        return rotateByExif(resolver, uri, legacy)
    }

    /** API 28+ decoder: reads HEIC/HEIF, applies EXIF orientation and samples while decoding. */
    @RequiresApi(Build.VERSION_CODES.P)
    private fun decodeWithImageDecoder(resolver: ContentResolver, uri: Uri): Bitmap? = runCatching {
        val source = ImageDecoder.createSource(resolver, uri)
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.setTargetSampleSize(
                sampleSizeFor(info.size.width, info.size.height, MAX_DIMENSION)
            )
            // A software bitmap can be scaled, compressed and recycled; a hardware one cannot.
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    }.onFailure {
        LogUtil.w(AppConfig.TAG, "ImageDecoder could not read the receipt", it)
    }.getOrNull()

    private fun decodeWithBitmapFactory(resolver: ContentResolver, uri: Uri): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            LogUtil.w(AppConfig.TAG, "Receipt image has no readable bounds (${bounds.outWidth}x${bounds.outHeight})")
            return null
        }
        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSizeFor(bounds.outWidth, bounds.outHeight, MAX_DIMENSION)
        }
        return resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    }

    /** Applies the camera orientation for the legacy decoder, which ignores it. */
    private fun rotateByExif(resolver: ContentResolver, uri: Uri, bitmap: Bitmap): Bitmap {
        val rotation = rotationDegrees(runCatching { resolver.openInputStream(uri) }.getOrNull())
        if (rotation == 0f) return bitmap
        val matrix = Matrix().apply { postRotate(rotation) }
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated !== bitmap) bitmap.recycle()
        return rotated
    }

    private fun limitSize(bitmap: Bitmap): Bitmap {
        if (bitmap.width <= MAX_DIMENSION && bitmap.height <= MAX_DIMENSION) return bitmap
        val ratio = minOf(
            MAX_DIMENSION.toFloat() / bitmap.width,
            MAX_DIMENSION.toFloat() / bitmap.height
        )
        val scaled = Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * ratio).toInt().coerceAtLeast(1),
            (bitmap.height * ratio).toInt().coerceAtLeast(1),
            true
        )
        if (scaled !== bitmap) bitmap.recycle()
        return scaled
    }

    /**
     * Largest power-of-two `inSampleSize` that still leaves one side at or above [maxDimension].
     * A pure function so the bounds arithmetic can be asserted without a Bitmap.
     */
    internal fun sampleSizeFor(width: Int, height: Int, maxDimension: Int): Int {
        if (width <= 0 || height <= 0 || maxDimension <= 0) return 1
        var sample = 1
        while (width / (sample * 2) >= maxDimension || height / (sample * 2) >= maxDimension) {
            sample *= 2
        }
        return sample
    }

    private fun rotationDegrees(stream: InputStream?): Float {
        if (stream == null) return 0f
        return runCatching {
            stream.use {
                when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            }
        }.getOrDefault(0f)
    }
}
