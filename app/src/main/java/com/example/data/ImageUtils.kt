package com.example.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import androidx.annotation.DrawableRes
import com.example.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max

private const val TAG = "ImageUtils"

object ImageUtils {

    // 1920px preserves zoomed UI sharpness; 1536px aligns with 2x2 (768px) Gemini Vision tiles for crisp logos & price tags
    private const val MAX_DIMENSION_PX = 1920
    private const val MAX_TRANSPORT_DIMENSION_PX = 1536
    private const val MAX_CACHED_CAMERA_FILES = 5

    fun createCameraOutputFile(context: Context): File {
        val dir = File(context.cacheDir, "camera").apply { mkdirs() }
        pruneOldCameraFiles(dir)
        return File(dir, "shelf_scan_${System.currentTimeMillis()}.jpg")
    }

    private fun pruneOldCameraFiles(dir: File) {
        val files = dir.listFiles()?.filter { it.isFile } ?: return
        if (files.size < MAX_CACHED_CAMERA_FILES) return
        files.sortedByDescending { it.lastModified() }
            .drop(MAX_CACHED_CAMERA_FILES - 1)
            .forEach { old ->
                if (!old.delete()) {
                    Log.w(TAG, "Could not delete old camera cache file: ${old.name}")
                }
            }
    }

    suspend fun loadOrientedBitmap(context: Context, uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
        val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOptions)
        }

        if (boundsOptions.outWidth <= 0 || boundsOptions.outHeight <= 0) {
            return@withContext null
        }

        val sampleSize = calculateInSampleSize(
            boundsOptions.outWidth,
            boundsOptions.outHeight,
            MAX_DIMENSION_PX
        )

        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }

        val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOptions)
        } ?: return@withContext null

        val orientation = context.contentResolver.openInputStream(uri)?.use { stream ->
            ExifInterface(stream).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        } ?: ExifInterface.ORIENTATION_NORMAL

        val rotated = applyExifRotation(decoded, orientation)
        if (rotated !== decoded && !decoded.isRecycled) {
            decoded.recycle()
        }
        val finalBitmap = downscaleIfNeeded(rotated, MAX_DIMENSION_PX)
        if (finalBitmap !== rotated && !rotated.isRecycled) {
            rotated.recycle()
        }
        finalBitmap
    }

    suspend fun loadDrawableBitmap(context: Context, @DrawableRes resId: Int): Bitmap? =
        withContext(Dispatchers.IO) {
            val decoded = BitmapFactory.decodeResource(context.resources, resId) ?: return@withContext null
            downscaleIfNeeded(decoded, MAX_DIMENSION_PX)
        }

    /**
     * Saves the two bundled sample shelf photos to the device MediaStore (Pictures/RakLens)
     * on Android 10+ (zero permissions required) so they appear immediately in the Photo Picker gallery.
     */
    suspend fun ensureSamplePhotosInGallery(context: Context) = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return@withContext

        val samples = listOf(
            "raklens_contoh_minuman.jpg" to R.drawable.img_sample_shelf_drinks,
            "raklens_contoh_snack.jpg" to R.drawable.img_sample_shelf_snacks
        )

        val resolver = context.contentResolver
        for ((fileName, resId) in samples) {
            try {
                val alreadyExists = resolver.query(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    arrayOf(MediaStore.Images.Media._ID),
                    "${MediaStore.Images.Media.DISPLAY_NAME} = ?",
                    arrayOf(fileName),
                    null
                )?.use { cursor -> cursor.count > 0 } ?: false

                if (alreadyExists) continue

                val bitmap = BitmapFactory.decodeResource(context.resources, resId) ?: continue
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(
                        MediaStore.Images.Media.RELATIVE_PATH,
                        "${Environment.DIRECTORY_PICTURES}/RakLens"
                    )
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }

                val itemUri = resolver.insert(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    values
                ) ?: continue

                resolver.openOutputStream(itemUri)?.use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
                }

                val publishValues = ContentValues().apply {
                    put(MediaStore.Images.Media.IS_PENDING, 0)
                }
                resolver.update(itemUri, publishValues, null, null)
            } catch (e: Exception) {
                Log.w(TAG, "Failed to save sample photo $fileName to MediaStore", e)
            }
        }
    }

    fun compressForTransport(bitmap: Bitmap): Bitmap {
        return downscaleIfNeeded(bitmap, MAX_TRANSPORT_DIMENSION_PX)
    }

    private fun calculateInSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var inSampleSize = 1
        val largest = max(width, height)
        while (largest / inSampleSize > maxDim * 2) {
            inSampleSize *= 2
        }
        return inSampleSize
    }

    private fun downscaleIfNeeded(bitmap: Bitmap, maxDim: Int): Bitmap {
        val width = bitmap.width
        val height = bitmap.height
        val largest = max(width, height)
        if (largest <= maxDim) return bitmap

        val scale = maxDim.toFloat() / largest.toFloat()
        val newW = (width * scale).toInt().coerceAtLeast(1)
        val newH = (height * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, newW, newH, true)
    }

    private fun applyExifRotation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }
}
