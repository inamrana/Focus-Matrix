package com.focusmatrix.app.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

/** Camera temp files and the app's private, upload-ready JPEG copies of photos. */
object ImageFiles {

    private const val CAMERA_DIR = "camera"
    private const val PHOTO_DIR = "photos"
    const val MAX_DIMENSION = 1600
    private const val JPEG_QUALITY = 82

    /** A fresh temp file + content:// URI for ActivityResultContracts.TakePicture. */
    fun newCaptureUri(context: Context): Pair<File, Uri> {
        val dir = File(context.cacheDir, CAMERA_DIR).apply { mkdirs() }
        val file = File(dir, "capture_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return file to uri
    }

    /**
     * Decodes [source] (camera file or gallery URI), fixes its EXIF rotation, scales the long edge
     * down to [MAX_DIMENSION] and saves a JPEG in the app's private storage.
     * Returns the saved file; uploads use this smaller copy (~200–500 KB instead of several MB).
     */
    suspend fun importPhoto(context: Context, source: Uri, prefix: String): File = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        // Bounds-only decoding always returns null; the size lands in [bounds].
        val stream = resolver.openInputStream(source) ?: throw IOException("Can't open the photo")
        stream.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("That file isn't an image")

        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, MAX_DIMENSION)
        }
        val decoded = resolver.openInputStream(source)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?: throw IOException("Can't decode the photo")

        val rotation = resolver.openInputStream(source)?.use {
            when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        } ?: 0f

        val scaled = scaleDown(decoded, MAX_DIMENSION, rotation)
        val dir = File(context.filesDir, PHOTO_DIR).apply { mkdirs() }
        val out = File(dir, "${prefix}_${UUID.randomUUID()}.jpg")
        out.outputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
        if (scaled !== decoded) decoded.recycle()
        scaled.recycle()
        // The full-size camera temp file is no longer needed once the resized copy exists.
        if (source.scheme == "file") source.path?.let(::File)
            ?.takeIf { it.parentFile?.name == CAMERA_DIR }?.delete()
        out
    }

    /** Most recent camera capture that still has data (used after the app was restarted mid-capture). */
    fun latestCapture(context: Context): File? =
        File(context.cacheDir, CAMERA_DIR).listFiles { f -> f.isFile && f.length() > 0 }
            ?.maxByOrNull { it.lastModified() }

    /** Deletes every private photo copy (used on sign-out). */
    fun deleteAll(context: Context) {
        File(context.filesDir, PHOTO_DIR).deleteRecursively()
        File(context.cacheDir, CAMERA_DIR).deleteRecursively()
    }

    fun delete(path: String?) {
        if (path != null) File(path).delete()
    }

    /** Largest power-of-two sample size that keeps the long edge at least [target] pixels. */
    fun sampleSize(width: Int, height: Int, target: Int): Int {
        var sample = 1
        val longEdge = max(width, height)
        while (longEdge / (sample * 2) >= target) sample *= 2
        return sample
    }

    /** Final size after limiting the long edge to [max], keeping the aspect ratio. */
    fun fitWithin(width: Int, height: Int, max: Int): Pair<Int, Int> {
        val longEdge = max(width, height)
        if (longEdge <= max) return width to height
        val scale = max.toFloat() / longEdge
        return (width * scale).roundToInt().coerceAtLeast(1) to (height * scale).roundToInt().coerceAtLeast(1)
    }

    private fun scaleDown(src: Bitmap, max: Int, rotation: Float): Bitmap {
        val (w, h) = fitWithin(src.width, src.height, max)
        if (rotation == 0f && w == src.width && h == src.height) return src
        val matrix = Matrix().apply {
            postScale(w.toFloat() / src.width, h.toFloat() / src.height)
            if (rotation != 0f) postRotate(rotation)
        }
        return Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true)
    }
}
