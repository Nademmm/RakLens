package com.example.data.ml

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.example.data.ImageUtils
import com.example.data.ShelfOcrHints
import com.example.model.BoundingBox
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.objectdetector.ObjectDetector
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.objects.ObjectDetection
import com.google.mlkit.vision.objects.defaults.ObjectDetectorOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val TAG = "OnDeviceShelfDetector"

data class DetectedShelfRegion(
    val box2d: BoundingBox,
    val score: Float,
    val source: String
)

data class ShelfDetectionOutput(
    val regions: List<DetectedShelfRegion>,
    val engineName: String
)

/**
 * Phase 2: On-device packaging object detector (100% offline, zero LLM quota).
 *
 * Dual-engine architecture:
 * 1. If a custom trained 1-class shelf detector (`assets/shelf_detector_custom.tflite`, trained via
 *    ml_pipeline/train_shelf_detector_colab.py) is bundled, runs MediaPipe ObjectDetector directly.
 * 2. Otherwise runs Tiled Multi-Scale Google ML Kit Multiple Object Detection across full-frame +
 *    overlapping 2x2 shelf quadrants with Class-Agnostic NMS, supplemented by spatial OCR packaging clusters.
 */
class OnDeviceShelfDetector(
    private val context: Context? = null
) {
    @Volatile
    private var customMediaPipeDetector: ObjectDetector? = null

    @Volatile
    private var customInitAttempted: Boolean = false

    val activeEngineName: String
        get() {
            ensureCustomDetectorInitialized()
            return if (customMediaPipeDetector != null) ENGINE_CUSTOM_TFLITE else ENGINE_MLKIT_TILED
        }

    private fun ensureCustomDetectorInitialized() {
        if (customInitAttempted) return
        synchronized(this) {
            if (customInitAttempted) return
            customInitAttempted = true
            val appContext = context?.applicationContext ?: return
            try {
                val hasCustomModel = appContext.assets.list("")?.contains(CUSTOM_DETECTOR_ASSET) == true
                if (!hasCustomModel) return
                val baseOptions = BaseOptions.builder()
                    .setModelAssetPath(CUSTOM_DETECTOR_ASSET)
                    .build()
                val options = ObjectDetector.ObjectDetectorOptions.builder()
                    .setBaseOptions(baseOptions)
                    .setRunningMode(RunningMode.IMAGE)
                    .setMaxResults(45)
                    .setScoreThreshold(0.32f)
                    .build()
                customMediaPipeDetector = ObjectDetector.createFromOptions(appContext, options)
                Log.d(TAG, "Loaded custom 1-class shelf detector ($CUSTOM_DETECTOR_ASSET)")
            } catch (t: Throwable) {
                Log.w(TAG, "Custom shelf detector could not initialize: ${t.message}")
                customMediaPipeDetector = null
            }
        }
    }

    suspend fun detectProductRegions(
        bitmap: Bitmap,
        ocrHints: ShelfOcrHints = ShelfOcrHints()
    ): ShelfDetectionOutput = withContext(Dispatchers.Default) {
        if (bitmap.width < 32 || bitmap.height < 32 || bitmap.isRecycled) {
            return@withContext ShelfDetectionOutput(emptyList(), ENGINE_MLKIT_TILED)
        }
        ensureCustomDetectorInitialized()

        val customDetector = customMediaPipeDetector
        if (customDetector != null) {
            val customBoxes = runCustomMediaPipeDetector(customDetector, bitmap)
            if (customBoxes.isNotEmpty()) {
                val merged = mergeWithOcrProposals(applyNms(customBoxes), ocrHints)
                return@withContext ShelfDetectionOutput(merged, ENGINE_CUSTOM_TFLITE)
            }
        }

        val tiledMlKitBoxes = runTiledMlKitDetection(bitmap, denseShelf = ocrHints.productHints.size >= 8 || ocrHints.priceHints.size >= 6)
        val nmsBoxes = applyNms(tiledMlKitBoxes)
        val combined = mergeWithOcrProposals(nmsBoxes, ocrHints)
        Log.i(TAG, "On-device detector ($ENGINE_MLKIT_TILED): raw=${tiledMlKitBoxes.size}, nms=${nmsBoxes.size}, final=${combined.size}")
        ShelfDetectionOutput(
            regions = combined.take(50),
            engineName = ENGINE_MLKIT_TILED
        )
    }

    private fun runCustomMediaPipeDetector(
        detector: ObjectDetector,
        bitmap: Bitmap
    ): List<DetectedShelfRegion> {
        val w = bitmap.width.coerceAtLeast(1)
        val h = bitmap.height.coerceAtLeast(1)
        return try {
            val argb = if (bitmap.config == Bitmap.Config.ARGB_8888) bitmap else bitmap.copy(Bitmap.Config.ARGB_8888, false)
            try {
                val result = detector.detect(BitmapImageBuilder(argb).build())
                result.detections().mapNotNull { det ->
                    val rect = det.boundingBox()
                    val ymin = ((rect.top / h) * 1000f).roundToInt().coerceIn(0, 999)
                    val xmin = ((rect.left / w) * 1000f).roundToInt().coerceIn(0, 999)
                    val ymax = ((rect.bottom / h) * 1000f).roundToInt().coerceIn(ymin + 1, 1000)
                    val xmax = ((rect.right / w) * 1000f).roundToInt().coerceIn(xmin + 1, 1000)
                    val box = BoundingBox(ymin, xmin, ymax, xmax)
                    if (!isReasonableProductBox(box)) return@mapNotNull null
                    val score = det.categories().firstOrNull()?.score() ?: 0.5f
                    DetectedShelfRegion(box2d = box, score = score, source = ENGINE_CUSTOM_TFLITE)
                }
            } finally {
                if (argb !== bitmap && !argb.isRecycled) argb.recycle()
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Custom detector inference failed: ${t.message}")
            emptyList()
        }
    }

    /**
     * Runs ML Kit Multiple Object Detection on overlapping 2x2 tiles + full frame (plus extra
     * horizontal middle/bottom row bands on dense multi-row shelves) so on-device detection exceeds
     * ML Kit's 5-objects-per-frame cap and covers upper, middle, and lower rows reliably.
     */
    private suspend fun runTiledMlKitDetection(
        bitmap: Bitmap,
        denseShelf: Boolean = false
    ): List<DetectedShelfRegion> {
        val tiles = buildList {
            add(BoundingBox(0, 0, 1000, 1000))
            add(BoundingBox(0, 0, 560, 560))
            add(BoundingBox(0, 440, 560, 1000))
            add(BoundingBox(440, 0, 1000, 560))
            add(BoundingBox(440, 440, 1000, 1000))
            if (denseShelf) {
                // Overlapping middle horizontal bands + center column tiles so crowded multi-row
                // shelves exceed ML Kit's 5-object-per-tile limit without missing edge/center packs
                add(BoundingBox(240, 0, 740, 560))
                add(BoundingBox(240, 440, 740, 1000))
                add(BoundingBox(0, 260, 560, 760))
                add(BoundingBox(440, 260, 1000, 760))
            }
        }

        val options = ObjectDetectorOptions.Builder()
            .setDetectorMode(ObjectDetectorOptions.SINGLE_IMAGE_MODE)
            .enableMultipleObjects()
            .build()

        return withTimeoutOrNull(3_400L) {
            try {
                val client = ObjectDetection.getClient(options)
                val collected = mutableListOf<DetectedShelfRegion>()
                try {
                    for ((idx, tileBox) in tiles.withIndex()) {
                        val (tileBitmap, actualTileBox) = if (idx == 0) {
                            bitmap to tileBox
                        } else {
                            ImageUtils.cropNormalizedRegion(bitmap, tileBox)
                        }
                        try {
                            val tw = tileBitmap.width.coerceAtLeast(1)
                            val th = tileBitmap.height.coerceAtLeast(1)
                            val detected = client.process(InputImage.fromBitmap(tileBitmap, 0)).await()
                            for (obj in detected) {
                                val r = obj.boundingBox
                                val localBox = BoundingBox(
                                    ymin = ((r.top.toFloat() / th) * 1000f).roundToInt().coerceIn(0, 999),
                                    xmin = ((r.left.toFloat() / tw) * 1000f).roundToInt().coerceIn(0, 999),
                                    ymax = ((r.bottom.toFloat() / th) * 1000f).roundToInt().coerceIn(1, 1000),
                                    xmax = ((r.right.toFloat() / tw) * 1000f).roundToInt().coerceIn(1, 1000)
                                )
                                val globalBox = if (idx == 0) {
                                    localBox
                                } else {
                                    ImageUtils.remapBoxToFullImage(localBox, actualTileBox)
                                }
                                if (isReasonableProductBox(globalBox)) {
                                    val baseScore = if (idx == 0) 0.72f else 0.78f
                                    collected.add(
                                        DetectedShelfRegion(
                                            box2d = globalBox,
                                            score = baseScore,
                                            source = ENGINE_MLKIT_TILED
                                        )
                                    )
                                }
                            }
                        } finally {
                            if (tileBitmap !== bitmap && !tileBitmap.isRecycled) {
                                tileBitmap.recycle()
                            }
                        }
                    }
                } finally {
                    client.close()
                }
                collected
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.w(TAG, "ML Kit tiled object detection unavailable/skipped: ${t.message}")
                emptyList()
            }
        }.orEmpty()
    }

    fun close() {
        synchronized(this) {
            runCatching { customMediaPipeDetector?.close() }
            customMediaPipeDetector = null
        }
    }

    companion object {
        const val CUSTOM_DETECTOR_ASSET = "shelf_detector_custom.tflite"
        const val ENGINE_CUSTOM_TFLITE = "mediapipe_efficientdet_custom"
        const val ENGINE_MLKIT_TILED = "mlkit_tiled_detector"

        internal fun isReasonableProductBox(box: BoundingBox): Boolean {
            val w = box.safeXmax - box.safeXmin
            val h = box.safeYmax - box.safeYmin
            if (w < 35 || h < 45) return false
            // Filter out full-shelf giant background boxes (> 72% width AND > 65% height)
            if (w > 720 && h > 650) return false
            return true
        }

        internal fun computeIoU(a: BoundingBox, b: BoundingBox): Double {
            val interLeft = max(a.safeXmin, b.safeXmin)
            val interTop = max(a.safeYmin, b.safeYmin)
            val interRight = min(a.safeXmax, b.safeXmax)
            val interBottom = min(a.safeYmax, b.safeYmax)
            val interW = (interRight - interLeft).coerceAtLeast(0)
            val interH = (interBottom - interTop).coerceAtLeast(0)
            val interArea = interW.toDouble() * interH.toDouble()
            if (interArea <= 0.0) return 0.0
            val areaA = (a.safeXmax - a.safeXmin).toDouble() * (a.safeYmax - a.safeYmin).toDouble()
            val areaB = (b.safeXmax - b.safeXmin).toDouble() * (b.safeYmax - b.safeYmin).toDouble()
            val union = areaA + areaB - interArea
            return if (union > 0.0) interArea / union else 0.0
        }

        internal fun applyNms(
            regions: List<DetectedShelfRegion>,
            iouThreshold: Double = 0.48
        ): List<DetectedShelfRegion> {
            if (regions.size <= 1) return regions
            val sorted = regions.sortedByDescending { it.score }
            val kept = mutableListOf<DetectedShelfRegion>()
            for (candidate in sorted) {
                val duplicate = kept.any { existing ->
                    computeIoU(existing.box2d, candidate.box2d) >= iouThreshold
                }
                if (!duplicate) {
                    kept.add(candidate)
                }
            }
            return kept.sortedWith(compareBy({ it.box2d.safeYmin / 120 }, { it.box2d.safeXmin }))
        }

        private val realIdrPriceRegex = Regex("""(?:rp\.?\s*)?(\d{1,3}(?:[.,]\d{3})+|\d{4,6})""", RegexOption.IGNORE_CASE)

        internal fun hasValidIdrPriceText(text: String): Boolean {
            val cleaned = text.replace(Regex("""\d+(?:[.,]\d+)?\s*%"""), " ")
            return realIdrPriceRegex.findAll(cleaned).any { m ->
                val v = m.groupValues[1].replace(".", "").replace(",", "").toDoubleOrNull()
                v != null && v in 500.0..2_000_000.0
            }
        }

        /**
         * Supplements object detector regions with:
         * 1. Spatially clustered ML Kit OCR packaging hints outside compact detector boxes, AND
         * 2. Price-Tag-Anchored Product Proposals directly above every real shelf `Rp` price tag
         *    that has no detected product box sitting above it (catches stylized/curved logos!).
         */
        internal fun mergeWithOcrProposals(
            detectorBoxes: List<DetectedShelfRegion>,
            ocrHints: ShelfOcrHints
        ): List<DetectedShelfRegion> {
            if (ocrHints.productHints.isEmpty() && ocrHints.priceHints.isEmpty()) return detectorBoxes
            val result = detectorBoxes.toMutableList()

            // Group nearby OCR product lines into approximate package boxes.
            // Do NOT let an overly wide merged detector box (> 320 wide) swallow distinct adjacent labels!
            val clusters = mutableListOf<MutableList<BoundingBox>>()
            for (hint in ocrHints.productHints) {
                val b = hint.box2d
                val cy = (b.safeYmin + b.safeYmax) / 2
                val cx = (b.safeXmin + b.safeXmax) / 2
                val alreadyInCompactDetector = detectorBoxes.any { det ->
                    val dw = det.box2d.safeXmax - det.box2d.safeXmin
                    dw <= 320 &&
                        cy in (det.box2d.safeYmin - 15)..(det.box2d.safeYmax + 15) &&
                        cx in (det.box2d.safeXmin - 15)..(det.box2d.safeXmax + 15)
                }
                if (alreadyInCompactDetector) continue

                val matchingCluster = clusters.firstOrNull { cluster ->
                    cluster.any { existing ->
                        val eCy = (existing.safeYmin + existing.safeYmax) / 2
                        val eCx = (existing.safeXmin + existing.safeXmax) / 2
                        abs(cx - eCx) <= 90 && abs(cy - eCy) <= 105
                    }
                }
                if (matchingCluster != null) {
                    matchingCluster.add(b)
                } else {
                    clusters.add(mutableListOf(b))
                }
            }

            for (cluster in clusters) {
                val minY = (cluster.minOf { it.safeYmin } - 35).coerceAtLeast(0)
                val minX = (cluster.minOf { it.safeXmin } - 25).coerceAtLeast(0)
                val maxY = (cluster.maxOf { it.safeYmax } + 110).coerceAtMost(1000)
                val maxX = (cluster.maxOf { it.safeXmax } + 25).coerceAtMost(1000)
                val proposal = BoundingBox(minY, minX, maxY, maxX)
                if (isReasonableProductBox(proposal) && result.none { computeIoU(it.box2d, proposal) >= 0.45 }) {
                    result.add(
                        DetectedShelfRegion(
                            box2d = proposal,
                            score = 0.55f,
                            source = "ocr_cluster_proposal"
                        )
                    )
                }
            }

            // Price-Tag-Anchored Product Proposals: every real Rp shelf tag sits directly beneath a product!
            for (priceHint in ocrHints.priceHints) {
                if (!hasValidIdrPriceText(priceHint.text)) continue
                val pb = priceHint.box2d
                val pCx = (pb.safeXmin + pb.safeXmax) / 2
                val pW = (pb.safeXmax - pb.safeXmin).coerceAtLeast(45)
                val hasBoxAboveTag = result.any { reg ->
                    val rb = reg.box2d
                    val rCx = (rb.safeXmin + rb.safeXmax) / 2
                    val rW = (rb.safeXmax - rb.safeXmin).coerceAtLeast(40)
                    val dy = pb.safeYmin - rb.safeYmax
                    dy in -40..175 && abs(rCx - pCx) <= max(rW * 0.85, pW * 1.1)
                }
                if (!hasBoxAboveTag && pb.safeYmin >= 75) {
                    val halfW = max(pW, 85).coerceAtMost(140)
                    val propBox = BoundingBox(
                        ymin = (pb.safeYmin - 220).coerceAtLeast(0),
                        xmin = (pCx - halfW).coerceAtLeast(0),
                        ymax = (pb.safeYmin - 6).coerceAtLeast(46),
                        xmax = (pCx + halfW).coerceAtMost(1000)
                    )
                    if (isReasonableProductBox(propBox) && result.none { computeIoU(it.box2d, propBox) >= 0.40 }) {
                        result.add(
                            DetectedShelfRegion(
                                box2d = propBox,
                                score = 0.50f,
                                source = "price_tag_proposal"
                            )
                        )
                    }
                }
            }

            return result.sortedWith(compareBy({ it.box2d.safeYmin / 120 }, { it.box2d.safeXmin }))
        }
    }
}
