package com.example.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.util.Log
import androidx.annotation.DrawableRes
import com.example.R
import com.example.model.BoundingBox
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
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

    /** Saves a shelf photo inside internal app files for the Offline Scan Queue so OS cache eviction keeps it safe. */
    suspend fun saveBitmapToOfflineQueueFile(context: Context, bitmap: Bitmap): File = withContext(Dispatchers.IO) {
        val dir = File(context.filesDir, "offline_queue").apply { mkdirs() }
        val file = File(dir, "queued_shelf_${System.currentTimeMillis()}.jpg")
        file.outputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
        }
        file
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

    /**
     * Encodes a shelf bitmap to a base64 JPEG payload safely bounded under external Vision API limits
     * (e.g. Groq 4 MB base64 cap) while keeping brand labels and shelf tags crisp.
     */
    fun encodeJpegBase64ForVision(
        bitmap: Bitmap,
        maxDimensionPx: Int = 1280,
        maxRawBytes: Int = 1_400_000,
        initialQuality: Int = 82
    ): String {
        val scaled = downscaleIfNeeded(bitmap, maxDimensionPx)
        try {
            val out = ByteArrayOutputStream()
            val qualities = listOf(initialQuality, 72, 62, 52, 42)
            var bytes = ByteArray(0)
            for (q in qualities) {
                out.reset()
                scaled.compress(Bitmap.CompressFormat.JPEG, q, out)
                bytes = out.toByteArray()
                if (bytes.size <= maxRawBytes) break
            }
            return Base64.encodeToString(bytes, Base64.NO_WRAP)
        } finally {
            if (scaled !== bitmap && !scaled.isRecycled) {
                scaled.recycle()
            }
        }
    }

    /**
     * Crops a normalized 0..1000 bounding box from the full-resolution shelf bitmap with optional
     * edge padding so small missed products become high-resolution crops for targeted rescanning.
     * Returns both the cropped bitmap and the exact clamped crop box used for coordinate remapping.
     */
    fun cropNormalizedRegion(
        bitmap: Bitmap,
        region: BoundingBox,
        paddingFraction: Float = 0.04f
    ): Pair<Bitmap, BoundingBox> {
        val pad = (paddingFraction * 1000f).toInt().coerceIn(0, 120)
        val clamped = BoundingBox(
            ymin = (region.safeYmin - pad).coerceIn(0, 960),
            xmin = (region.safeXmin - pad).coerceIn(0, 960),
            ymax = (region.safeYmax + pad).coerceIn(40, 1000),
            xmax = (region.safeXmax + pad).coerceIn(40, 1000)
        )
        val w = bitmap.width.coerceAtLeast(1)
        val h = bitmap.height.coerceAtLeast(1)
        val left = ((clamped.safeXmin / 1000f) * w).toInt().coerceIn(0, w - 1)
        val top = ((clamped.safeYmin / 1000f) * h).toInt().coerceIn(0, h - 1)
        val right = ((clamped.safeXmax / 1000f) * w).toInt().coerceIn(left + 1, w)
        val bottom = ((clamped.safeYmax / 1000f) * h).toInt().coerceIn(top + 1, h)
        val cropW = (right - left).coerceAtLeast(1)
        val cropH = (bottom - top).coerceAtLeast(1)
        val cropped = Bitmap.createBitmap(bitmap, left, top, cropW, cropH)
        return cropped to clamped
    }

    /** Maps a bounding box from crop-local 0..1000 coordinates back to full-image 0..1000 coordinates. */
    fun remapBoxToFullImage(localBox: BoundingBox, cropRegion: BoundingBox): BoundingBox {
        val regionW = (cropRegion.safeXmax - cropRegion.safeXmin).coerceAtLeast(1)
        val regionH = (cropRegion.safeYmax - cropRegion.safeYmin).coerceAtLeast(1)
        return BoundingBox(
            ymin = (cropRegion.safeYmin + (localBox.safeYmin * regionH) / 1000).coerceIn(0, 1000),
            xmin = (cropRegion.safeXmin + (localBox.safeXmin * regionW) / 1000).coerceIn(0, 1000),
            ymax = (cropRegion.safeYmin + (localBox.safeYmax * regionH) / 1000).coerceIn(0, 1000),
            xmax = (cropRegion.safeXmin + (localBox.safeXmax * regionW) / 1000).coerceIn(0, 1000)
        )
    }

    data class CollageBatch(
        val bitmap: Bitmap,
        val slotOriginalBoxes: List<BoundingBox>,
        val slotCollageBounds: List<BoundingBox>
    )

    /**
     * Stitches 1..6 unknown cropped shelf regions into a single numbered high-contrast grid collage
     * so Hybrid ML mode can resolve all remaining unknown items in ONE single Cloud LLM call instead of N calls.
     */
    fun buildUnknownCropsCollage(
        fullBitmap: Bitmap,
        regions: List<BoundingBox>
    ): CollageBatch {
        val limited = regions.take(6)
        require(limited.isNotEmpty())
        val cols = when (limited.size) {
            1 -> 1
            in 2..4 -> 2
            else -> 3
        }
        val rows = (limited.size + cols - 1) / cols
        val cellW = if (cols == 3) 400 else 440
        val headerH = 44
        val imgH = if (cols == 3) 400 else 420
        val cellH = headerH + imgH
        val totalW = cols * cellW
        val totalH = rows * cellH

        val out = Bitmap.createBitmap(totalW, totalH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.rgb(241, 245, 249))

        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(15, 23, 42) }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 24f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(148, 163, 184)
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }

        val slotCollageBounds = mutableListOf<BoundingBox>()
        limited.forEachIndexed { idx, region ->
            val col = idx % cols
            val row = idx / cols
            val left = col * cellW
            val top = row * cellH

            canvas.drawRect(left.toFloat(), top.toFloat(), (left + cellW).toFloat(), (top + headerH).toFloat(), headerPaint)
            canvas.drawText("SLOT #${idx + 1}", left + 16f, top + 30f, textPaint)

            val (crop, _) = cropNormalizedRegion(fullBitmap, region, paddingFraction = 0.05f)
            try {
                val pad = 8
                val availW = (cellW - pad * 2).toFloat()
                val availH = (imgH - pad * 2).toFloat()
                val scale = minOf(availW / crop.width.coerceAtLeast(1), availH / crop.height.coerceAtLeast(1))
                val drawW = crop.width * scale
                val drawH = crop.height * scale
                val dx = left + pad + (availW - drawW) / 2f
                val dy = top + headerH + pad + (availH - drawH) / 2f
                val destRect = RectF(dx, dy, dx + drawW, dy + drawH)
                canvas.drawBitmap(crop, Rect(0, 0, crop.width, crop.height), destRect, null)
            } finally {
                if (crop !== fullBitmap && !crop.isRecycled) crop.recycle()
            }

            canvas.drawRect(left.toFloat(), top.toFloat(), (left + cellW).toFloat(), (top + cellH).toFloat(), borderPaint)
            slotCollageBounds.add(
                BoundingBox(
                    ymin = ((top.toFloat() / totalH) * 1000f).toInt().coerceIn(0, 1000),
                    xmin = ((left.toFloat() / totalW) * 1000f).toInt().coerceIn(0, 1000),
                    ymax = (((top + cellH).toFloat() / totalH) * 1000f).toInt().coerceIn(0, 1000),
                    xmax = (((left + cellW).toFloat() / totalW) * 1000f).toInt().coerceIn(0, 1000)
                )
            )
        }

        return CollageBatch(
            bitmap = out,
            slotOriginalBoxes = limited,
            slotCollageBounds = slotCollageBounds
        )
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
