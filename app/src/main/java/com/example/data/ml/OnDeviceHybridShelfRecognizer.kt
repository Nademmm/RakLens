package com.example.data.ml

import android.graphics.Bitmap
import android.util.Log
import com.example.data.ImageUtils
import com.example.data.OcrTextHint
import com.example.data.ShelfOcrHints
import com.example.data.local.LocalRakLensRepository
import com.example.data.local.VisualProductEmbeddingRow
import com.example.domain.IndonesianProductCatalog
import com.example.domain.NonFoodIndonesianCatalog
import com.example.domain.ShelfMathEngine
import com.example.domain.ShelfProductPostProcessor
import com.example.model.BoundingBox
import com.example.model.DetectionConfidence
import com.example.model.NetUnit
import com.example.model.NutritionSource
import com.example.model.ProductCategory
import com.example.model.RawShelfProduct
import com.example.model.RetailCurrency
import kotlinx.coroutines.CancellationException
import org.json.JSONObject
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max

private const val TAG = "HybridShelfRecognizer"

data class HybridRecognitionResult(
    val detectorBoxes: List<DetectedShelfRegion>,
    val onDeviceProducts: List<RawShelfProduct>,
    val unknownRegions: List<DetectedShelfRegion>,
    val nanoResolvedCount: Int,
    val detectorEngineName: String,
    val embedderModelName: String
) {
    /**
     * True when on-device ML (visual embeddings + OCR-to-BPOM + optional Gemini Nano) cleanly
     * recognized the entire shelf with zero remaining unknown regions (0 Cloud LLM calls).
     */
    val isCompleteZeroCloudHit: Boolean
        get() = onDeviceProducts.isNotEmpty() && unknownRegions.isEmpty()
}

enum class HybridRouteStrategy {
    /** 0 Cloud LLM calls: ML cleanly recognized all boxes with verified prices, nutrition, and no complex promos. */
    PURE_ON_DEVICE_ML,
    /** 1 ultra-light Cloud LLM Price/Promo/Verification Audit call: ML knows the products, LLM solves tricky promos/prices & verifies seasonal wrappers. */
    ML_PRIMARY_LLM_AUDIT,
    /** 1 focused Cloud LLM Collage call (1..6 unknown crops): ML solved part of the shelf, LLM fills remaining unknown boxes in 1 call. */
    HYBRID_COLLAGE_BATCH,
    /** Full-frame Cloud LLM scan anchored by ML detector boxes & OCR, followed by LLM-as-Teacher auto-healing & self-training. */
    CLOUD_LLM_FULL_WITH_ML_ANCHORS
}

data class HybridRouteDecision(
    val strategy: HybridRouteStrategy,
    val reason: String,
    val hasComplexPromoSignal: Boolean,
    val estimatedPriceCount: Int,
    val unverifiedFoodCount: Int
)

/**
 * Phase 1, 2, 3, 4 Orchestrator:
 * - Detects product regions on-device (custom EfficientDet-Lite or tiled ML Kit Object Detection + OCR).
 * - Matches each cropped product against local Room visual embeddings (MediaPipe MobileNetV3)
 *   gated by strict 2-factor verification (visual cosine similarity + OCR variant consistency).
 * - On Scan #1 (even before visual embeddings exist), performs strict OCR-to-BPOM catalog matching
 *   when multi-token brand/variant + net size + live price tag are clearly read on-device!
 * - Optionally invokes on-device Gemini Nano for 1..3 remaining unknown crops on supported flagships.
 * - Learns automatically from every verified Cloud/Nano scan and user correction.
 */
class OnDeviceHybridShelfRecognizer(
    private val embedder: OnDeviceVisualEmbedder,
    private val detector: OnDeviceShelfDetector,
    private val geminiNanoClient: OnDeviceGeminiNanoClient = OnDeviceGeminiNanoClient()
) {
    private val wordRegex = Regex("[a-z0-9]{3,}")

    private data class DecodedIndexSnapshot(
        val modelName: String,
        val rowCount: Int,
        val maxUpdatedAt: Long,
        val entries: List<Pair<VisualProductEmbeddingRow, FloatArray>>,
        val brandSiblingCounts: Map<String, Int>
    )

    @Volatile
    private var cachedIndex: DecodedIndexSnapshot? = null

    fun invalidateCache() {
        cachedIndex = null
    }

    private suspend fun loadDecodedIndex(
        localRepository: LocalRakLensRepository?,
        modelName: String
    ): DecodedIndexSnapshot {
        val indexedRows = localRepository?.getActiveEmbeddingsForModel(modelName).orEmpty()
        val maxUpdated = indexedRows.maxOfOrNull { it.updatedAtMillis } ?: 0L
        val current = cachedIndex
        if (current != null &&
            current.modelName == modelName &&
            current.rowCount == indexedRows.size &&
            current.maxUpdatedAt == maxUpdated
        ) {
            return current
        }
        val entries = indexedRows.mapNotNull { row ->
            val vec = OnDeviceVisualEmbedder.fromByteArray(row.embeddingBytes)
            if (vec.isEmpty()) null else row to vec
        }
        val brandSiblings = entries
            .map { it.first }
            .filter { it.brand.trim().length >= 3 }
            .groupBy { it.brand.trim().lowercase(Locale.ROOT) }
            .mapValues { (_, rows) -> rows.map { it.productKey }.distinct().size }
        val snapshot = DecodedIndexSnapshot(
            modelName = modelName,
            rowCount = indexedRows.size,
            maxUpdatedAt = maxUpdated,
            entries = entries,
            brandSiblingCounts = brandSiblings
        )
        cachedIndex = snapshot
        return snapshot
    }

    suspend fun recognizeShelfOnDevice(
        bitmap: Bitmap,
        ocrHints: ShelfOcrHints,
        localRepository: LocalRakLensRepository?,
        cloudProfiles: List<IndonesianProductCatalog.NutritionProfile> = emptyList(),
        defaultCurrency: RetailCurrency = RetailCurrency.IDR
    ): HybridRecognitionResult {
        val detection = detector.detectProductRegions(bitmap, ocrHints)
        val modelName = embedder.activeModelName

        if (detection.regions.isEmpty()) {
            return HybridRecognitionResult(
                detectorBoxes = emptyList(),
                onDeviceProducts = emptyList(),
                unknownRegions = emptyList(),
                nanoResolvedCount = 0,
                detectorEngineName = detection.engineName,
                embedderModelName = modelName
            )
        }

        val indexSnapshot = loadDecodedIndex(localRepository, modelName)
        val decodedIndex = indexSnapshot.entries

        val matchedProducts = mutableListOf<RawShelfProduct>()
        val ocrCatalogLearned = mutableListOf<RawShelfProduct>()
        val unknownRegions = mutableListOf<DetectedShelfRegion>()

        for ((index, region) in detection.regions.withIndex()) {
            val visualMatch = if (decodedIndex.isNotEmpty()) {
                val (crop, _) = ImageUtils.cropNormalizedRegion(bitmap, region.box2d)
                try {
                    val queryVec = embedder.embed(crop)
                    if (queryVec == null || queryVec.modelName != modelName) {
                        null
                    } else {
                        val cropHsv12 = OnDeviceVisualEmbedder.computeHsv12Signature(crop)
                        findVerifiedLocalMatch(
                            queryVec = queryVec.values,
                            box2d = region.box2d,
                            ocrHints = ocrHints,
                            decodedIndex = decodedIndex,
                            brandSiblingCounts = indexSnapshot.brandSiblingCounts,
                            relaxedOfflineMode = false,
                            cropHsv12 = cropHsv12
                        ) ?: run {
                            // Fast 2-View Query TTA rescue: if outer shelf-rail clutter lowered similarity,
                            // average the full crop vector with an 82% tight center crop vector and re-verify.
                            val centerVec = embedInnerCenterCrop(crop, modelName)
                            if (centerVec != null) {
                                val averaged = averageAndNormalize(queryVec.values, centerVec)
                                findVerifiedLocalMatch(
                                    queryVec = averaged,
                                    box2d = region.box2d,
                                    ocrHints = ocrHints,
                                    decodedIndex = decodedIndex,
                                    brandSiblingCounts = indexSnapshot.brandSiblingCounts,
                                    relaxedOfflineMode = false,
                                    cropHsv12 = cropHsv12
                                )
                            } else {
                                null
                            }
                        }
                    }
                } finally {
                    if (crop !== bitmap && !crop.isRecycled) crop.recycle()
                }
            } else {
                null
            }

            if (visualMatch != null) {
                val (row, similarity) = visualMatch
                matchedProducts.add(
                    buildProductFromVisualRow(
                        row = row,
                        similarity = similarity,
                        box2d = region.box2d,
                        index = index,
                        ocrHints = ocrHints,
                        cloudProfiles = cloudProfiles
                    )
                )
            } else {
                val ocrCatalogProduct = tryMatchBoxViaOcrCatalog(
                    box2d = region.box2d,
                    index = index,
                    ocrHints = ocrHints,
                    cloudProfiles = cloudProfiles,
                    indexedRows = decodedIndex.map { it.first },
                    allowEstimatedPrice = false,
                    defaultCurrency = defaultCurrency
                )
                if (ocrCatalogProduct != null) {
                    matchedProducts.add(ocrCatalogProduct)
                    ocrCatalogLearned.add(ocrCatalogProduct)
                } else {
                    unknownRegions.add(region)
                }
            }
        }

        if (ocrCatalogLearned.isNotEmpty() && localRepository != null) {
            learnFromResolvedShelf(bitmap, ocrCatalogLearned, localRepository)
        }

        var nanoResolved = 0
        val stillUnknown = mutableListOf<DetectedShelfRegion>()
        if (matchedProducts.isNotEmpty() && unknownRegions.size in 1..3) {
            val nanoStatus = geminiNanoClient.checkAvailability()
            if (nanoStatus == GeminiNanoAvailability.AVAILABLE) {
                for ((idx, region) in unknownRegions.withIndex()) {
                    val (crop, _) = ImageUtils.cropNormalizedRegion(bitmap, region.box2d)
                    val parsedNano = try {
                        val boxText = collectOcrTextInsideBox(region.box2d, ocrHints.productHints)
                        val rawJson = geminiNanoClient.identifySingleProductCrop(crop, boxText)
                        rawJson?.let { parseSingleNanoProduct(it, region.box2d, idx, ocrHints.priceHints, cloudProfiles) }
                    } finally {
                        if (crop !== bitmap && !crop.isRecycled) crop.recycle()
                    }
                    if (parsedNano != null) {
                        matchedProducts.add(parsedNano)
                        nanoResolved++
                    } else {
                        stillUnknown.add(region)
                    }
                }
            } else {
                stillUnknown.addAll(unknownRegions)
            }
        } else {
            stillUnknown.addAll(unknownRegions)
        }

        val processed = ShelfProductPostProcessor.process(
            rawProducts = matchedProducts,
            reportedSkippedObscured = 0,
            cloudProfiles = cloudProfiles
        )

        Log.i(
            TAG,
            "On-device hybrid pass: indexed=${decodedIndex.size}, detectorBoxes=${detection.regions.size}, matchedUnique=${processed.products.size}, ocrCatalog=${ocrCatalogLearned.size}, nano=$nanoResolved, stillUnknown=${stillUnknown.size}"
        )

        return HybridRecognitionResult(
            detectorBoxes = detection.regions,
            onDeviceProducts = processed.products,
            unknownRegions = stillUnknown,
            nanoResolvedCount = nanoResolved,
            detectorEngineName = detection.engineName,
            embedderModelName = modelName
        )
    }

    /**
     * Zero-Crash Offline / Cloud-Overloaded ML Fallback:
     * Invoked automatically if Cloud Gemini returns 503 Overloaded, 429 Quota, Timeout, or Offline.
     * Reuses already-matched on-device products and expands recall across remaining boxes using
     * relaxed high-margin MobileNetV3 visual matching + Food/Non-Food OCR catalog matching (even
     * when a live shelf price tag is not directly readable beneath the product).
     */
    suspend fun recognizeShelfOfflineFallback(
        bitmap: Bitmap,
        ocrHints: ShelfOcrHints,
        localRepository: LocalRakLensRepository?,
        cloudProfiles: List<IndonesianProductCatalog.NutritionProfile> = emptyList(),
        existingPass: HybridRecognitionResult? = null,
        defaultCurrency: RetailCurrency = RetailCurrency.IDR
    ): List<RawShelfProduct> {
        val modelName = embedder.activeModelName
        val indexSnapshot = loadDecodedIndex(localRepository, modelName)
        val decodedIndex = indexSnapshot.entries

        val baseProducts = existingPass?.onDeviceProducts.orEmpty().toMutableList()
        val candidateRegions = existingPass?.unknownRegions
            ?: detector.detectProductRegions(bitmap, ocrHints).regions

        for ((idx, region) in candidateRegions.withIndex()) {
            val visualMatch = if (decodedIndex.isNotEmpty()) {
                val (crop, _) = ImageUtils.cropNormalizedRegion(bitmap, region.box2d)
                try {
                    val queryVec = embedder.embed(crop)
                    if (queryVec == null || queryVec.modelName != modelName) {
                        null
                    } else {
                        val cropHsv12 = OnDeviceVisualEmbedder.computeHsv12Signature(crop)
                        findVerifiedLocalMatch(
                            queryVec = queryVec.values,
                            box2d = region.box2d,
                            ocrHints = ocrHints,
                            decodedIndex = decodedIndex,
                            brandSiblingCounts = indexSnapshot.brandSiblingCounts,
                            relaxedOfflineMode = true,
                            cropHsv12 = cropHsv12
                        )
                    }
                } finally {
                    if (crop !== bitmap && !crop.isRecycled) crop.recycle()
                }
            } else {
                null
            }

            if (visualMatch != null) {
                val (row, similarity) = visualMatch
                baseProducts.add(
                    buildProductFromVisualRow(
                        row = row,
                        similarity = similarity,
                        box2d = region.box2d,
                        index = baseProducts.size + idx,
                        ocrHints = ocrHints,
                        cloudProfiles = cloudProfiles
                    )
                )
            } else {
                val ocrProduct = tryMatchBoxViaOcrCatalog(
                    box2d = region.box2d,
                    index = baseProducts.size + idx,
                    ocrHints = ocrHints,
                    cloudProfiles = cloudProfiles,
                    indexedRows = decodedIndex.map { it.first },
                    allowEstimatedPrice = true,
                    defaultCurrency = defaultCurrency
                )
                if (ocrProduct != null) {
                    baseProducts.add(ocrProduct)
                }
            }
        }

        if (baseProducts.isEmpty()) return emptyList()
        val processed = ShelfProductPostProcessor.process(
            rawProducts = baseProducts,
            reportedSkippedObscured = 0,
            cloudProfiles = cloudProfiles
        )
        Log.i(
            TAG,
            "Offline ML fallback recovered ${processed.products.size} unique products (candidates=${candidateRegions.size}, indexed=${decodedIndex.size})"
        )
        return processed.products
    }

    private fun buildProductFromVisualRow(
        row: VisualProductEmbeddingRow,
        similarity: Double,
        box2d: BoundingBox,
        index: Int,
        ocrHints: ShelfOcrHints,
        cloudProfiles: List<IndonesianProductCatalog.NutritionProfile>
    ): RawShelfProduct {
        val livePrice = findAlignedPriceBelowBox(box2d, ocrHints.priceHints)
        val nearbyPromo = findNearbyPromoBanner(box2d, ocrHints.priceHints)
        val resolvedPrice = livePrice?.first ?: row.lastPriceIdr.takeIf { it > 0.0 } ?: 10000.0
        val isPriceEstimated = livePrice == null
        val unit = NetUnit.fromRaw(row.netContentUnit)
        val category = ProductCategory.fromRaw(row.category)
        val baseProduct = RawShelfProduct(
            id = "ml_${index + 1}_${row.productKey.take(16)}",
            name = row.canonicalName,
            brand = row.brand,
            priceIdr = resolvedPrice,
            isPriceEstimated = isPriceEstimated,
            priceEvidence = livePrice?.second,
            netContentValue = row.netContentValue,
            netContentUnit = unit,
            promoLabelSeen = nearbyPromo,
            sugarGPerPack = row.sugarGPerPack,
            proteinGPerPack = row.proteinGPerPack,
            caloriesKcalPerPack = row.caloriesKcalPerPack,
            isNutritionEstimated = !row.isNutritionVerified && category.supportsNutrition,
            isNutritionVerified = row.isNutritionVerified && category.supportsNutrition,
            nutritionSource = if (!category.supportsNutrition) {
                NutritionSource.NOT_APPLICABLE
            } else {
                runCatching { NutritionSource.valueOf(row.nutritionSource) }
                    .getOrDefault(if (row.isNutritionVerified) NutritionSource.CLOUD_CATALOG else NutritionSource.AI_ESTIMATE)
            },
            box2d = box2d,
            shortInsight = "Dikenali ML lokal (${(similarity * 100).toInt()}%).",
            confidence = if (similarity >= HIGH_CONFIDENCE_THRESHOLD) DetectionConfidence.HIGH else DetectionConfidence.MEDIUM,
            category = category
        )
        return if (category.supportsNutrition) {
            IndonesianProductCatalog.calibrate(baseProduct, cloudProfiles)
        } else {
            baseProduct
        }
    }

    /**
     * Scan #1 Zero-LLM Matcher: matches a crisp packaging box directly against BOTH:
     * 1. Indonesian Food & Beverage BPOM + Bundled 899* Open Food Facts Catalog, and
     * 2. Indonesian Non-Food Minimarket Catalog (toiletries, detergent, tissue, diapers, skincare).
     */
    private fun defaultEstimatedPriceForCurrency(currency: RetailCurrency, isNonFood: Boolean): Double = when (currency) {
        RetailCurrency.IDR -> if (isNonFood) 15000.0 else 10000.0
        RetailCurrency.JPY -> if (isNonFood) 550.0 else 300.0
        RetailCurrency.SGD, RetailCurrency.USD, RetailCurrency.EUR, RetailCurrency.GBP ->
            if (isNonFood) 4.99 else 3.49
    }

    internal fun tryMatchBoxViaOcrCatalog(
        box2d: BoundingBox,
        index: Int,
        ocrHints: ShelfOcrHints,
        cloudProfiles: List<IndonesianProductCatalog.NutritionProfile>,
        indexedRows: List<VisualProductEmbeddingRow> = emptyList(),
        allowEstimatedPrice: Boolean = false,
        defaultCurrency: RetailCurrency = RetailCurrency.IDR
    ): RawShelfProduct? {
        val boxText = collectOcrTextInsideBox(box2d, ocrHints.productHints)
        if (boxText.length < 5) return null
        val parsedNet = parseNetContentFromOcr(boxText)
        val livePrice = findAlignedPriceBelowBox(box2d, ocrHints.priceHints)

        // 1. Check curated Non-Food Indonesian catalog first (shampoo, detergent, tissue, diapers, skincare)
        val nonFoodProfile = NonFoodIndonesianCatalog.findMatch(boxText)
        if (nonFoodProfile != null) {
            val cachedPrice = indexedRows.firstOrNull { row ->
                row.lastPriceIdr > 0.0 && row.brand.equals(nonFoodProfile.brand, ignoreCase = true)
            }?.lastPriceIdr
            if (livePrice != null || parsedNet != null || cachedPrice != null || allowEstimatedPrice) {
                val netValue = parsedNet?.first ?: nonFoodProfile.defaultNetValue
                val netUnit = parsedNet?.second ?: nonFoodProfile.defaultUnit
                val cleanSize = if (netValue % 1.0 == 0.0) netValue.toInt().toString() else netValue.toString()
                val displayName = if (netContentRegex.containsMatchIn(nonFoodProfile.canonicalName)) {
                    nonFoodProfile.canonicalName
                } else {
                    "${nonFoodProfile.canonicalName} ${cleanSize}${netUnit.symbol}"
                }
                val resolvedPrice = livePrice?.first ?: cachedPrice
                    ?: defaultEstimatedPriceForCurrency(defaultCurrency, isNonFood = true)
                return RawShelfProduct(
                    id = "ocr_nf_${index + 1}",
                    name = displayName,
                    brand = nonFoodProfile.brand,
                    priceIdr = resolvedPrice,
                    isPriceEstimated = livePrice == null,
                    priceEvidence = livePrice?.second,
                    netContentValue = netValue,
                    netContentUnit = netUnit,
                    promoLabelSeen = null,
                    sugarGPerPack = 0.0,
                    proteinGPerPack = 0.0,
                    caloriesKcalPerPack = 0.0,
                    isNutritionEstimated = false,
                    isNutritionVerified = false,
                    nutritionSource = NutritionSource.NOT_APPLICABLE,
                    box2d = box2d,
                    shortInsight = "OCR non-makanan lokal (0 kuota).",
                    confidence = if (livePrice != null && parsedNet != null) DetectionConfidence.HIGH else DetectionConfidence.MEDIUM,
                    category = ProductCategory.NON_FOOD
                )
            }
        }

        // 2. Check Food & Beverage BPOM + Bundled 899* Open Food Facts catalog
        val targetUnit = parsedNet?.second ?: NetUnit.ML
        val profile = IndonesianProductCatalog.findMatch(
            brand = "",
            name = boxText,
            unit = targetUnit,
            cloudEntries = cloudProfiles
        ) ?: if (parsedNet == null) {
            IndonesianProductCatalog.findMatch(
                brand = "",
                name = boxText,
                unit = NetUnit.G,
                cloudEntries = cloudProfiles
            )
        } else {
            null
        } ?: return null

        val isSpecificMatch = profile.requiredTokens.size >= 2 ||
            (profile.requiredTokens.size == 1 && profile.anyOfTokens.isNotEmpty())
        if (!isSpecificMatch) return null

        val resolvedNetValue = parsedNet?.first
            ?: profile.servingSizeMlOrG?.takeIf { it > 0.0 }
            ?: return null
        val resolvedNetUnit = parsedNet?.second ?: profile.unit

        val cachedPrice = indexedRows.firstOrNull { row ->
            row.lastPriceIdr > 0.0 &&
                row.canonicalName.lowercase(Locale.ROOT).contains(profile.canonicalName.lowercase(Locale.ROOT))
        }?.lastPriceIdr

        if (livePrice == null && cachedPrice == null && !allowEstimatedPrice) {
            return null
        }

        val cleanSize = if (resolvedNetValue % 1.0 == 0.0) resolvedNetValue.toInt().toString() else resolvedNetValue.toString()
        val displayName = if (netContentRegex.containsMatchIn(profile.canonicalName)) {
            profile.canonicalName
        } else {
            "${profile.canonicalName} ${cleanSize}${resolvedNetUnit.symbol}"
        }
        val brandGuess = profile.canonicalName.split(Regex("\\s+")).take(2).joinToString(" ")

        val draft = RawShelfProduct(
            id = "ocr_cat_${index + 1}",
            name = displayName,
            brand = brandGuess,
            priceIdr = livePrice?.first ?: cachedPrice
                ?: defaultEstimatedPriceForCurrency(defaultCurrency, isNonFood = false),
            isPriceEstimated = livePrice == null,
            priceEvidence = livePrice?.second,
            netContentValue = resolvedNetValue,
            netContentUnit = resolvedNetUnit,
            promoLabelSeen = null,
            sugarGPerPack = 0.0,
            proteinGPerPack = 0.0,
            caloriesKcalPerPack = 0.0,
            isNutritionEstimated = false,
            box2d = box2d,
            shortInsight = "OCR + BPOM lokal (0 kuota).",
            confidence = if (livePrice != null && parsedNet != null) DetectionConfidence.HIGH else DetectionConfidence.MEDIUM,
            category = ProductCategory.FOOD_BEVERAGE
        )
        return IndonesianProductCatalog.applyProfile(draft, profile)
    }

    suspend fun learnSingleProduct(
        bitmap: Bitmap,
        product: RawShelfProduct,
        localRepository: LocalRakLensRepository?
    ): Boolean {
        invalidateCache()
        val boosted = product.copy(confidence = DetectionConfidence.HIGH)
        return learnFromResolvedShelf(bitmap, listOf(boosted), localRepository) > 0
    }

    /**
     * LLM-as-Teacher Self-Distillation & Auto-Healing Loop:
     * 1. Auto-Healing: if Cloud LLM disagrees with an earlier ML prediction at the exact same bounding box
     *    (e.g. packaging redesigned, seasonal edition, or sibling flavor confusion), immediately invalidates
     *    the outdated local embedding in Room so ML never repeats the same mistake.
     * 2. Multi-Facing Self-Training: learns from confirmed unique SKUs PLUS up to 2 extra visible duplicate
     *    facings from `rawPreDedupProducts` so ML gets multiple real camera angles from a single shelf photo!
     */
    suspend fun healAndLearnFromCloudTeacher(
        bitmap: Bitmap,
        mlBeforeProducts: List<RawShelfProduct>,
        cloudTeacherProducts: List<RawShelfProduct>,
        localRepository: LocalRakLensRepository?,
        rawPreDedupProducts: List<RawShelfProduct> = emptyList()
    ): Int {
        if (localRepository == null || bitmap.isRecycled) return 0
        var healedCount = 0

        if (mlBeforeProducts.isNotEmpty() && cloudTeacherProducts.isNotEmpty()) {
            for (mlProd in mlBeforeProducts) {
                val overlappingCloud = cloudTeacherProducts.maxByOrNull { cp ->
                    OnDeviceShelfDetector.computeIoU(mlProd.box2d, cp.box2d)
                } ?: continue
                val iou = OnDeviceShelfDetector.computeIoU(mlProd.box2d, overlappingCloud.box2d)
                if (iou < 0.45 || overlappingCloud.confidence == DetectionConfidence.LOW) continue

                val mlKey = LocalRakLensRepository.buildProductKey(
                    mlProd.brand, mlProd.name, mlProd.netContentValue, mlProd.netContentUnit.symbol
                )
                val cloudKey = LocalRakLensRepository.buildProductKey(
                    overlappingCloud.brand, overlappingCloud.name, overlappingCloud.netContentValue, overlappingCloud.netContentUnit.symbol
                )
                if (mlKey != cloudKey) {
                    runCatching {
                        localRepository.invalidateVisualEmbeddingsForProduct(
                            brand = mlProd.brand,
                            name = mlProd.name,
                            netValue = mlProd.netContentValue,
                            unit = mlProd.netContentUnit.symbol
                        )
                        healedCount++
                        Log.i(
                            TAG,
                            "LLM teacher auto-healed stale ML embedding: '${mlProd.name}' -> '${overlappingCloud.name}' (IoU=${"%.2f".format(iou)})"
                        )
                    }
                }
            }
            if (healedCount > 0) {
                invalidateCache()
            }
        }

        // Collect unique SKUs plus up to 2 extra spatial angles from pre-dedup duplicate facings
        val trainingTargets = mutableListOf<RawShelfProduct>()
        trainingTargets.addAll(cloudTeacherProducts)
        if (rawPreDedupProducts.size > cloudTeacherProducts.size) {
            val extraCountByKey = mutableMapOf<String, Int>()
            val existingBoxes = cloudTeacherProducts.map { it.box2d }.toMutableList()
            for (raw in rawPreDedupProducts) {
                if (raw.confidence == DetectionConfidence.LOW) continue
                val alreadyUsed = existingBoxes.any { OnDeviceShelfDetector.computeIoU(it, raw.box2d) >= 0.40 }
                if (alreadyUsed) continue
                val key = LocalRakLensRepository.buildProductKey(
                    raw.brand, raw.name, raw.netContentValue, raw.netContentUnit.symbol
                )
                val usedExtra = extraCountByKey[key] ?: 0
                if (usedExtra < 2) {
                    val canonical = cloudTeacherProducts.firstOrNull { cp ->
                        LocalRakLensRepository.buildProductKey(
                            cp.brand, cp.name, cp.netContentValue, cp.netContentUnit.symbol
                        ) == key
                    }
                    if (canonical != null) {
                        trainingTargets.add(canonical.copy(box2d = raw.box2d))
                        existingBoxes.add(raw.box2d)
                        extraCountByKey[key] = usedExtra + 1
                    }
                }
            }
        }

        val learned = learnFromResolvedShelf(bitmap, trainingTargets, localRepository)
        if (healedCount > 0 || trainingTargets.size > cloudTeacherProducts.size) {
            Log.i(
                TAG,
                "Symbiotic teacher loop: autoHealed=$healedCount, learnedCrops=$learned (extraMultiFacingViews=${trainingTargets.size - cloudTeacherProducts.size})"
            )
        }
        return learned
    }

    /**
     * Syncs newly verified nutrition (from Scan Nutrition Label, Barcode, or background Open Food Facts)
     * directly into matching Room visual embeddings so future 0-LLM ML scans inherit verified nutrition.
     */
    suspend fun updateVerifiedNutritionInVisualIndex(
        product: RawShelfProduct,
        localRepository: LocalRakLensRepository?
    ): Int {
        if (localRepository == null || !product.isNutritionVerified) return 0
        val key = LocalRakLensRepository.buildProductKey(
            brand = product.brand,
            name = product.name,
            netValue = product.netContentValue,
            unit = product.netContentUnit.symbol
        )
        val rows = localRepository.getEmbeddingsForProductKey(key, embedder.activeModelName)
        if (rows.isEmpty()) return 0
        val now = System.currentTimeMillis()
        val updated = rows.map { row ->
            row.copy(
                sugarGPerPack = product.sugarGPerPack,
                proteinGPerPack = product.proteinGPerPack,
                caloriesKcalPerPack = product.caloriesKcalPerPack,
                isNutritionVerified = true,
                nutritionSource = product.nutritionSource.name,
                lastPriceIdr = if (!product.isPriceEstimated && product.priceIdr > 0.0) product.priceIdr else row.lastPriceIdr,
                updatedAtMillis = now
            )
        }
        localRepository.upsertVisualEmbeddings(updated)
        invalidateCache()
        Log.i(TAG, "Synced verified nutrition (${product.nutritionSource}) into ${updated.size} local ML embeddings for '${product.name}'")
        return updated.size
    }

    private suspend fun embedMultiViewPrototype(bitmap: Bitmap, box2d: BoundingBox): VisualEmbeddingVector? {
        val (stdCrop, _) = ImageUtils.cropNormalizedRegion(bitmap, box2d, paddingFraction = 0.04f)
        val stdVec = try {
            embedder.embed(stdCrop)
        } finally {
            if (stdCrop !== bitmap && !stdCrop.isRecycled) stdCrop.recycle()
        } ?: return null

        val boxW = box2d.safeXmax - box2d.safeXmin
        val boxH = box2d.safeYmax - box2d.safeYmin
        if (boxW < 70 || boxH < 70) return stdVec

        // Compute a tighter inner crop (padding = 0.0f) and average with standard crop for box-jitter robustness
        val (tightCrop, _) = ImageUtils.cropNormalizedRegion(bitmap, box2d, paddingFraction = 0.0f)
        val tightVec = try {
            embedder.embed(tightCrop)
        } finally {
            if (tightCrop !== bitmap && !tightCrop.isRecycled) tightCrop.recycle()
        }
        if (tightVec == null || tightVec.modelName != stdVec.modelName || tightVec.values.size != stdVec.values.size) {
            return stdVec
        }
        return VisualEmbeddingVector(
            modelName = stdVec.modelName,
            values = OnDeviceVisualEmbedder.mergeRunningAverage(stdVec.values, 1, tightVec.values)
        )
    }

    suspend fun learnFromResolvedShelf(
        bitmap: Bitmap,
        products: List<RawShelfProduct>,
        localRepository: LocalRakLensRepository?
    ): Int {
        if (localRepository == null || products.isEmpty() || bitmap.isRecycled) return 0
        var indexedCount = 0
        val now = System.currentTimeMillis()

        for (product in products) {
            if (product.confidence == DetectionConfidence.LOW) continue
            if (product.name.trim().length < 3) continue
            val boxW = product.box2d.safeXmax - product.box2d.safeXmin
            val boxH = product.box2d.safeYmax - product.box2d.safeYmin
            if (boxW < 30 || boxH < 30) continue

            try {
                val vec = embedMultiViewPrototype(bitmap, product.box2d) ?: continue
                val key = LocalRakLensRepository.buildProductKey(
                    brand = product.brand,
                    name = product.name,
                    netValue = product.netContentValue,
                    unit = product.netContentUnit.symbol
                )
                val existingRows = localRepository.getEmbeddingsForProductKey(key, vec.modelName)
                val closestExisting = existingRows
                    .map { row -> row to OnDeviceVisualEmbedder.fromByteArray(row.embeddingBytes) }
                    .maxByOrNull { (_, existingVec) -> OnDeviceVisualEmbedder.cosineSimilarity(existingVec, vec.values) }

                val simToExisting = closestExisting?.let { (_, existingVec) ->
                    OnDeviceVisualEmbedder.cosineSimilarity(existingVec, vec.values)
                } ?: 0.0

                val rowToSave = if (closestExisting != null && (simToExisting >= 0.80 || existingRows.size >= MAX_VIEWS_PER_SKU)) {
                    val (existingRow, existingVec) = closestExisting
                    val mergedVec = OnDeviceVisualEmbedder.mergeRunningAverage(
                        existing = existingVec,
                        existingCount = existingRow.sampleCount,
                        incoming = vec.values
                    )
                    existingRow.copy(
                        brand = product.brand.ifBlank { existingRow.brand },
                        canonicalName = product.name.trim(),
                        sugarGPerPack = product.sugarGPerPack,
                        proteinGPerPack = product.proteinGPerPack,
                        caloriesKcalPerPack = product.caloriesKcalPerPack,
                        isNutritionVerified = product.isNutritionVerified || existingRow.isNutritionVerified,
                        nutritionSource = if (product.isNutritionVerified) product.nutritionSource.name else existingRow.nutritionSource,
                        embeddingBytes = OnDeviceVisualEmbedder.toInt8ByteArray(mergedVec),
                        sampleCount = (existingRow.sampleCount + 1).coerceAtMost(500),
                        lastPriceIdr = if (!product.isPriceEstimated && product.priceIdr > 0.0) product.priceIdr else existingRow.lastPriceIdr,
                        updatedAtMillis = now,
                        isSyncedToCloud = false
                    )
                } else {
                    VisualProductEmbeddingRow(
                        id = "emb_${UUID.randomUUID().toString().take(12)}",
                        productKey = key,
                        brand = product.brand.trim(),
                        canonicalName = product.name.trim(),
                        netContentValue = product.netContentValue,
                        netContentUnit = product.netContentUnit.symbol,
                        category = product.category.name,
                        sugarGPerPack = product.sugarGPerPack,
                        proteinGPerPack = product.proteinGPerPack,
                        caloriesKcalPerPack = product.caloriesKcalPerPack,
                        isNutritionVerified = product.isNutritionVerified,
                        nutritionSource = product.nutritionSource.name,
                        embeddingModel = vec.modelName,
                        embeddingBytes = OnDeviceVisualEmbedder.toInt8ByteArray(vec.values),
                        sampleCount = 1,
                        lastPriceIdr = if (!product.isPriceEstimated && product.priceIdr > 0.0) product.priceIdr else 0.0,
                        updatedAtMillis = now,
                        isSyncedToCloud = false,
                        isFlaggedWrong = false
                    )
                }

                localRepository.upsertVisualEmbedding(rowToSave)
                indexedCount++
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.w(TAG, "Skipped indexing embedding for ${product.name}: ${t.message}")
            }
        }
        if (indexedCount > 0) {
            cachedIndex = null
            Log.i(TAG, "Self-learning visual index updated with $indexedCount multi-view Int8 fingerprints")
        }
        return indexedCount
    }

    /**
     * Benchmark-calibrated Lowe's Margin + Multi-Modal Visual-OCR Fusion matcher.
     * Calibrated on 120 real Indonesian retail products under handheld dim/tilted/shifted shelf crops
     * (mean true-match cosine similarity = 0.766 on MobileNetV3-Small Int8):
     * - Tracks top-1 vs top-2 (different productKey) margin to prevent false positives in dense families.
     * - Applies fuzzy OCR token confirmation + strict flavor-conflict and net-size-conflict vetoes.
     */
    internal fun findVerifiedLocalMatch(
        queryVec: FloatArray,
        box2d: BoundingBox,
        ocrHints: ShelfOcrHints,
        decodedIndex: List<Pair<VisualProductEmbeddingRow, FloatArray>>,
        brandSiblingCounts: Map<String, Int>? = null,
        relaxedOfflineMode: Boolean = false,
        cropHsv12: FloatArray? = null
    ): Pair<VisualProductEmbeddingRow, Double>? {
        var bestRow: VisualProductEmbeddingRow? = null
        var bestSim = -1.0
        var secondBestSim = -1.0

        for ((row, candidateVec) in decodedIndex) {
            val sim = OnDeviceVisualEmbedder.cosineSimilarity(queryVec, candidateVec)
            if (sim > bestSim) {
                if (bestRow != null && bestRow.productKey != row.productKey) {
                    secondBestSim = max(secondBestSim, bestSim)
                }
                bestSim = sim
                bestRow = row
            } else if (bestRow == null || row.productKey != bestRow.productKey) {
                if (sim > secondBestSim) {
                    secondBestSim = sim
                }
            }
        }
        val winner = bestRow ?: return null
        val margin = if (secondBestSim > -0.5) (bestSim - secondBestSim).coerceAtLeast(0.0) else 1.0

        val normalizedWinnerBrand = winner.brand.trim().lowercase(Locale.ROOT)
        val siblingSkuCount = if (normalizedWinnerBrand.length >= 3) {
            brandSiblingCounts?.get(normalizedWinnerBrand) ?: decodedIndex
                .map { it.first }
                .filter { it.brand.trim().lowercase(Locale.ROOT) == normalizedWinnerBrand }
                .map { it.productKey }
                .distinct()
                .size
        } else {
            1
        }

        val ocrTextInBox = collectOcrTextInsideBox(box2d, ocrHints.productHints)
        val ocrTokens = wordRegex.findAll(ocrTextInBox.lowercase(Locale.ROOT)).map { it.value }.toSet()
        val skuTokens = wordRegex.findAll("${winner.brand} ${winner.canonicalName}".lowercase(Locale.ROOT))
            .map { it.value }
            .toSet()

        // Hard safety gate #1: never match when OCR sees an explicit conflicting flavor!
        if (hasConflictingFlavorToken(ocrTokens, skuTokens)) {
            return null
        }

        // Hard safety gate #2: never match when OCR explicitly reads a drastically different pack size (same unit)
        val ocrNet = parseNetContentFromOcr(ocrTextInBox)
        if (ocrNet != null && winner.netContentValue > 0.0) {
            val winnerUnit = NetUnit.fromRaw(winner.netContentUnit)
            if (ocrNet.second == winnerUnit) {
                val sizeDiffRatio = abs(ocrNet.first - winner.netContentValue) / max(ocrNet.first, winner.netContentValue)
                if (sizeDiffRatio > 0.35) {
                    return null
                }
            }
        }

        val ocrMatchCount = if (ocrTokens.isEmpty()) {
            0
        } else {
            ocrTokens.count { token ->
                IndonesianProductCatalog.tokenMatchesFuzzy(token, skuTokens) ||
                    (token.length >= 4 && skuTokens.any { st -> st.contains(token) || token.contains(st) })
            }
        }

        // Safety gate #3: Bundled Confusion & Color Guard (All-Pairs strict margin + 12-bin HSV packaging color)
        val visualGuard = BundledMlSeedLoader.getVisualGuard(winner.productKey)
        if (visualGuard != null) {
            if (visualGuard.strictMargin && ocrMatchCount == 0 && margin < 0.12) {
                return null
            }
            if (visualGuard.hsv12 != null && cropHsv12 != null && ocrMatchCount == 0 && bestSim < 0.78) {
                val colorSim = OnDeviceVisualEmbedder.cosineSimilarity(cropHsv12, visualGuard.hsv12)
                if (colorSim < 0.55) {
                    return null
                }
            }
        }

        val isMetric256 = winner.embeddingModel == OnDeviceVisualEmbedder.MODEL_MOBILENET_V3_M256
        if (relaxedOfflineMode) {
            return if (isMetric256) {
                when {
                    ocrMatchCount >= 2 && bestSim >= 0.46 -> winner to bestSim
                    ocrMatchCount >= 1 && bestSim >= 0.52 -> winner to bestSim
                    bestSim >= 0.58 && margin >= 0.08 -> winner to bestSim
                    else -> null
                }
            } else {
                when {
                    ocrMatchCount >= 2 && bestSim >= 0.56 -> winner to bestSim
                    ocrMatchCount >= 1 && bestSim >= 0.62 -> winner to bestSim
                    bestSim >= 0.68 && margin >= 0.045 -> winner to bestSim
                    else -> null
                }
            }
        }

        if (isMetric256) {
            return when {
                ocrMatchCount >= 2 && bestSim >= METRIC256_STRONG_OCR_THRESHOLD -> winner to bestSim
                ocrMatchCount >= 1 && siblingSkuCount <= 1 && bestSim >= METRIC256_OCR_CONFIRM_THRESHOLD -> winner to bestSim
                ocrMatchCount >= 1 && siblingSkuCount >= 2 && bestSim >= METRIC256_MULTI_VARIANT_THRESHOLD && margin >= 0.06 -> winner to bestSim
                ocrMatchCount == 0 && siblingSkuCount <= 1 && (
                    (bestSim >= METRIC256_PURE_VISUAL_THRESHOLD && margin >= 0.12) ||
                        (bestSim >= 0.62 && margin >= 0.16)
                    ) -> winner to bestSim
                ocrMatchCount == 0 && (
                    (bestSim >= METRIC256_PURE_MULTI_SIBLING_THRESHOLD && margin >= 0.10) ||
                        (bestSim >= 0.66 && margin >= 0.15)
                    ) -> winner to bestSim
                else -> null
            }
        }

        return when {
            // Dual-modality strong agreement (2+ fuzzy brand/variant tokens + solid visual similarity)
            ocrMatchCount >= 2 && bestSim >= MULTI_MODAL_STRONG_OCR_THRESHOLD -> winner to bestSim
            // Single OCR token confirmation calibrated for single vs multi-variant brand families
            ocrMatchCount >= 1 && siblingSkuCount <= 1 && bestSim >= VISUAL_OCR_CONFIRM_THRESHOLD -> winner to bestSim
            ocrMatchCount >= 1 && siblingSkuCount >= 2 && bestSim >= MULTI_VARIANT_VISUAL_THRESHOLD && margin >= MIN_MULTI_VARIANT_MARGIN -> winner to bestSim
            // Pure visual match when OCR did not read the stylized brand logo (still strictly protected
            // by conflicting-flavor & pack-size safety gates above + high Lowe's margin!)
            ocrMatchCount == 0 && siblingSkuCount <= 1 && (
                (bestSim >= ULTRA_HIGH_VISUAL_THRESHOLD && margin >= MIN_PURE_VISUAL_MARGIN) ||
                    (bestSim >= 0.74 && margin >= 0.14)
                ) -> winner to bestSim
            ocrMatchCount == 0 && (
                (bestSim >= ULTRA_HIGH_MULTI_SIBLING_THRESHOLD && margin >= 0.08) ||
                    (bestSim >= 0.79 && margin >= 0.14)
                ) -> winner to bestSim
            else -> null
        }
    }

    private suspend fun embedInnerCenterCrop(crop: Bitmap, expectedModel: String): FloatArray? {
        if (crop.width < 48 || crop.height < 48 || crop.isRecycled) return null
        val dx = (crop.width * 0.09f).toInt().coerceAtLeast(1)
        val dy = (crop.height * 0.09f).toInt().coerceAtLeast(1)
        val innerW = crop.width - 2 * dx
        val innerH = crop.height - 2 * dy
        if (innerW < 24 || innerH < 24) return null
        val inner = runCatching { Bitmap.createBitmap(crop, dx, dy, innerW, innerH) }.getOrNull() ?: return null
        return try {
            val res = embedder.embed(inner)
            if (res != null && res.modelName == expectedModel) res.values else null
        } finally {
            if (!inner.isRecycled) inner.recycle()
        }
    }

    private fun averageAndNormalize(a: FloatArray, b: FloatArray): FloatArray {
        if (a.size != b.size) return a
        val out = FloatArray(a.size)
        var sumSq = 0.0
        for (i in a.indices) {
            val v = (a[i] + b[i]) * 0.5f
            out[i] = v
            sumSq += v.toDouble() * v.toDouble()
        }
        val norm = kotlin.math.sqrt(sumSq).toFloat()
        if (norm > 1e-6f) {
            for (i in out.indices) out[i] = out[i] / norm
        }
        return out
    }

    internal fun findAlignedPriceBelowBox(
        box2d: BoundingBox,
        priceHints: List<OcrTextHint>
    ): Pair<Double, String>? = Companion.findAlignedPriceBelowBox(box2d, priceHints)

    private fun collectOcrTextInsideBox(box2d: BoundingBox, productHints: List<OcrTextHint>): String {
        if (productHints.isEmpty()) return ""
        return productHints.filter { hint ->
            val hCy = (hint.box2d.safeYmin + hint.box2d.safeYmax) / 2
            val hCx = (hint.box2d.safeXmin + hint.box2d.safeXmax) / 2
            hCy in (box2d.safeYmin - 18)..(box2d.safeYmax + 18) &&
                hCx in (box2d.safeXmin - 18)..(box2d.safeXmax + 18)
        }.joinToString(" ") { it.text }
    }

    private fun parseSingleNanoProduct(
        rawJson: String,
        box2d: BoundingBox,
        index: Int,
        priceHints: List<OcrTextHint>,
        cloudProfiles: List<IndonesianProductCatalog.NutritionProfile>
    ): RawShelfProduct? {
        val start = rawJson.indexOf('{')
        val end = rawJson.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val obj = runCatching { JSONObject(rawJson.substring(start, end + 1)) }.getOrNull() ?: return null
        val name = obj.optString("name").trim()
        val brand = obj.optString("brand").trim()
        if (name.length < 3) return null

        val livePrice = findAlignedPriceBelowBox(box2d, priceHints)
        val unit = NetUnit.fromRaw(obj.optString("net_content_unit", "ml"))
        val netValue = obj.optDouble("net_content_value", 250.0).takeIf { it.isFinite() && it > 0.0 } ?: 250.0
        val category = ProductCategory.fromRaw(obj.optString("product_category", "food_beverage"))

        val base = RawShelfProduct(
            id = "nano_${index + 1}",
            name = name,
            brand = brand,
            priceIdr = livePrice?.first ?: 10000.0,
            isPriceEstimated = livePrice == null,
            priceEvidence = livePrice?.second,
            netContentValue = netValue,
            netContentUnit = unit,
            promoLabelSeen = null,
            sugarGPerPack = obj.optDouble("sugar_g_per_pack", 0.0).coerceAtLeast(0.0),
            proteinGPerPack = obj.optDouble("protein_g_per_pack", 0.0).coerceAtLeast(0.0),
            caloriesKcalPerPack = obj.optDouble("calories_kcal_per_pack", 0.0).coerceAtLeast(0.0),
            isNutritionEstimated = category.supportsNutrition,
            box2d = box2d,
            shortInsight = obj.optString("short_insight").trim().ifBlank { "Dikenali Gemini Nano di perangkat." },
            confidence = DetectionConfidence.MEDIUM,
            category = category
        )
        return if (category.supportsNutrition) {
            IndonesianProductCatalog.calibrate(base, cloudProfiles)
        } else {
            base
        }
    }

    companion object {
        const val MULTI_MODAL_STRONG_OCR_THRESHOLD = 0.62
        const val VISUAL_OCR_CONFIRM_THRESHOLD = 0.72
        const val MULTI_VARIANT_VISUAL_THRESHOLD = 0.76
        const val ULTRA_HIGH_VISUAL_THRESHOLD = 0.78
        const val ULTRA_HIGH_MULTI_SIBLING_THRESHOLD = 0.83
        const val METRIC256_STRONG_OCR_THRESHOLD = 0.52
        const val METRIC256_OCR_CONFIRM_THRESHOLD = 0.58
        const val METRIC256_MULTI_VARIANT_THRESHOLD = 0.63
        const val METRIC256_PURE_VISUAL_THRESHOLD = 0.68
        const val METRIC256_PURE_MULTI_SIBLING_THRESHOLD = 0.72
        const val HIGH_CONFIDENCE_THRESHOLD = 0.80
        const val MIN_MULTI_VARIANT_MARGIN = 0.035
        const val MIN_PURE_VISUAL_MARGIN = 0.10
        private const val MAX_VIEWS_PER_SKU = 5

        private val priceDigitsRegex = Regex("""(?:rp\.?\s*|us\$\s*|s\$\s*|[\$€£¥]\s*)?(\d{1,3}(?:[.,]\d{3})+|\d{1,6}(?:[.,]\d{1,2})?)""", RegexOption.IGNORE_CASE)
        private val intlCurrencySignalRegex = Regex("""us\$|s\$|[\$€£¥]|\b(?:usd|eur|gbp|sgd|jpy)\b""", RegexOption.IGNORE_CASE)
        private val netContentRegex = Regex("""\b(\d+(?:[.,]\d+)?)\s*(fl\s*\.?\s*oz|oz|lb|lbs|ml|l|liter|g|gr|gram|kg|lembar|lbr|sheets?|roll|rol|rolls?|gulung)\b""", RegexOption.IGNORE_CASE)
        private val complexPromoKeywordRegex = Regex(
            """\b(member|tebus|gratis|free|beli\s*[234]|tambah\s*rp|hemat|diskon|potongan|khusus|special|coret|promo|paket|bundling|buy\s*[123])\b""",
            RegexOption.IGNORE_CASE
        )

        /**
         * Detects complex retail price/promo situations where local OCR regex is weak and Cloud LLM
         * visual reasoning shines (Member vs Non-Member dual tags, Beli X Gratis Y, Tambah Rp K Dapat 2,
         * stacked strikethrough prices on a single label).
         */
        fun detectComplexPromoSignals(ocrHints: ShelfOcrHints): Boolean {
            val allHints = ocrHints.priceHints + ocrHints.productHints
            if (allHints.isEmpty()) return false
            for (hint in allHints) {
                if (complexPromoKeywordRegex.containsMatchIn(hint.text)) return true
            }
            for (priceHint in ocrHints.priceHints) {
                val distinctPrices = priceDigitsRegex.findAll(priceHint.text)
                    .mapNotNull { m ->
                        m.groupValues[1].replace(".", "").replace(",", "").toDoubleOrNull()
                            ?.takeIf { it in 500.0..2_000_000.0 }
                    }
                    .distinct()
                    .toList()
                if (distinctPrices.size >= 2) return true
            }
            return false
        }

        /**
         * Symbiotic ML + LLM Routing Engine:
         * Combines on-device ML speed & zero-quota efficiency with Cloud LLM's open-world visual reasoning
         * strictly where ML has real blind spots (complex promos, missing offset prices, unverified food
         * nutrition, or newly encountered SKUs).
         */
        fun decideHybridRoute(
            hybridPass: HybridRecognitionResult?,
            ocrHints: ShelfOcrHints
        ): HybridRouteDecision {
            if (hybridPass == null || hybridPass.onDeviceProducts.isEmpty()) {
                return HybridRouteDecision(
                    strategy = HybridRouteStrategy.CLOUD_LLM_FULL_WITH_ML_ANCHORS,
                    reason = "Belum ada kecocokan ML lokal, jalankan Cloud LLM penuh + latih indeks ML.",
                    hasComplexPromoSignal = detectComplexPromoSignals(ocrHints),
                    estimatedPriceCount = 0,
                    unverifiedFoodCount = 0
                )
            }

            val matched = hybridPass.onDeviceProducts
            val unknownCount = hybridPass.unknownRegions.size
            val estimatedPriceCount = matched.count { it.isPriceEstimated }
            val unverifiedFoodCount = matched.count { it.category.supportsNutrition && !it.isNutritionVerified }
            val hasComplexPromo = detectComplexPromoSignals(ocrHints)

            // Critical Recall Guard: check whether any real Rp shelf price tag has NO ML/unknown box above it.
            // If so, ML Kit's 5-object-per-tile detector missed visible products and we MUST NOT shortcut
            // without letting Cloud LLM inspect the full shelf photo!
            val allCandidateBoxes = matched.map { it.box2d } + hybridPass.unknownRegions.map { it.box2d }
            val uncoveredPriceTagCount = ocrHints.priceHints.count { priceHint ->
                if (!OnDeviceShelfDetector.hasValidIdrPriceText(priceHint.text)) return@count false
                val pb = priceHint.box2d
                val pCx = (pb.safeXmin + pb.safeXmax) / 2
                val pW = (pb.safeXmax - pb.safeXmin).coerceAtLeast(45)
                allCandidateBoxes.none { box ->
                    val bCx = (box.safeXmin + box.safeXmax) / 2
                    val bW = (box.safeXmax - box.safeXmin).coerceAtLeast(40)
                    val dy = pb.safeYmin - box.safeYmax
                    dy in -40..175 && abs(bCx - pCx) <= max(bW * 0.85, pW * 1.1)
                }
            }

            if (unknownCount == 0) {
                val pricesMostlyVerified = estimatedPriceCount == 0 || (matched.size >= 4 && estimatedPriceCount * 4 <= matched.size)
                if (!hasComplexPromo && pricesMostlyVerified && unverifiedFoodCount == 0 && uncoveredPriceTagCount == 0) {
                    return HybridRouteDecision(
                        strategy = HybridRouteStrategy.PURE_ON_DEVICE_ML,
                        reason = "Seluruh ${matched.size} produk, harga tag, dan gizi terverifikasi lokal (0 kuota cloud).",
                        hasComplexPromoSignal = false,
                        estimatedPriceCount = estimatedPriceCount,
                        unverifiedFoodCount = 0
                    )
                }
                val auditTrigger = buildList {
                    if (uncoveredPriceTagCount > 0) add("$uncoveredPriceTagCount tag harga belum punya produk di atasnya")
                    if (hasComplexPromo) add("promo/harga bertingkat")
                    if (!pricesMostlyVerified) add("$estimatedPriceCount harga belum terbaca OCR")
                    if (unverifiedFoodCount > 0) add("$unverifiedFoodCount gizi belum terverifikasi")
                }.joinToString(", ")
                return HybridRouteDecision(
                    strategy = HybridRouteStrategy.ML_PRIMARY_LLM_AUDIT,
                    reason = "ML mengenali ${matched.size} SKU, aktifkan 1 panggilan Audit LLM penuh untuk $auditTrigger.",
                    hasComplexPromoSignal = hasComplexPromo,
                    estimatedPriceCount = estimatedPriceCount,
                    unverifiedFoodCount = unverifiedFoodCount
                )
            }

            if (uncoveredPriceTagCount == 0 && unknownCount in 1..6 && (matched.size >= 2 || matched.size >= unknownCount)) {
                return HybridRouteDecision(
                    strategy = HybridRouteStrategy.HYBRID_COLLAGE_BATCH,
                    reason = "ML mengenali ${matched.size} produk, kirim $unknownCount kotak baru dalam 1 kolase ke LLM.",
                    hasComplexPromoSignal = hasComplexPromo,
                    estimatedPriceCount = estimatedPriceCount,
                    unverifiedFoodCount = unverifiedFoodCount
                )
            }

            return HybridRouteDecision(
                strategy = HybridRouteStrategy.CLOUD_LLM_FULL_WITH_ML_ANCHORS,
                reason = "Rak berisi $unknownCount kotak baru & $uncoveredPriceTagCount tag harga tanpa produk (ML cocok ${matched.size}), jalankan LLM penuh dengan jangkar ML.",
                hasComplexPromoSignal = hasComplexPromo,
                estimatedPriceCount = estimatedPriceCount,
                unverifiedFoodCount = unverifiedFoodCount
            )
        }

        internal fun parseNetContentFromOcr(text: String): Pair<Double, NetUnit>? {
            ShelfMathEngine.parseMultipackNetContent(text)?.let { return it }
            val match = netContentRegex.find(text) ?: return null
            val rawVal = match.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
            if (!rawVal.isFinite() || rawVal <= 0.0) return null
            val unitRaw = match.groupValues[2].lowercase(Locale.ROOT).replace(Regex("\\s+"), " ").trim()
            return when {
                unitRaw == "l" || unitRaw == "liter" -> (if (rawVal < 25.0) rawVal * 1000.0 else rawVal) to NetUnit.ML
                unitRaw == "ml" -> rawVal to NetUnit.ML
                unitRaw == "kg" -> (if (rawVal < 25.0) rawVal * 1000.0 else rawVal) to NetUnit.G
                unitRaw.startsWith("fl") -> rawVal to NetUnit.FL_OZ
                unitRaw == "oz" -> rawVal to NetUnit.OZ
                unitRaw == "lb" || unitRaw == "lbs" -> rawVal to NetUnit.LB
                unitRaw in setOf("lembar", "lbr", "sheet", "sheets") -> rawVal to NetUnit.SHEET
                unitRaw in setOf("roll", "rol", "rolls", "gulung") -> rawVal to NetUnit.ROLL
                else -> rawVal to NetUnit.G
            }
        }

        fun findAlignedPriceBelowBox(
            box2d: BoundingBox,
            priceHints: List<OcrTextHint>
        ): Pair<Double, String>? {
            if (priceHints.isEmpty()) return null
            val boxCx = (box2d.safeXmin + box2d.safeXmax) / 2
            val boxW = (box2d.safeXmax - box2d.safeXmin).coerceAtLeast(40)

            // Filter to hints that ACTUALLY contain a valid IDR price FIRST so a non-price promo banner
            // ("Hemat 15%", "Promo!") sitting slightly closer never masks the real "Rp X.XXX" tag below it!
            val candidateWithPrices = priceHints
                .mapNotNull { hint ->
                    val hCx = (hint.box2d.safeXmin + hint.box2d.safeXmax) / 2
                    val dy = hint.box2d.safeYmin - box2d.safeYmax
                    if (dy !in -35..175 || abs(hCx - boxCx) > max(boxW * 0.85, 80.0)) return@mapNotNull null
                    val cleaned = hint.text.replace(Regex("""\d+(?:[.,]\d+)?\s*%"""), " ")
                    val isIntl = intlCurrencySignalRegex.containsMatchIn(hint.text)
                    val validPrices = priceDigitsRegex.findAll(cleaned)
                        .mapNotNull { m ->
                            val rawDigits = m.groupValues[1]
                            val normalized = when {
                                rawDigits.matches(Regex("""^\d{1,3}(?:\.\d{3})+$""")) && !isIntl -> rawDigits.replace(".", "")
                                rawDigits.matches(Regex("""^\d{1,3}(?:,\d{3})+$""")) -> rawDigits.replace(",", "")
                                rawDigits.matches(Regex("""^\d+,\d{1,2}$""")) && isIntl -> rawDigits.replace(",", ".")
                                else -> rawDigits
                            }
                            val v = normalized.toDoubleOrNull()
                            when {
                                v == null -> null
                                isIntl && v in 0.10..50_000.0 -> v
                                !isIntl && v in 500.0..2_000_000.0 -> v
                                else -> null
                            }
                        }
                        .toList()
                    val priceVal = validPrices.lastOrNull() ?: return@mapNotNull null
                    val dist = abs(hCx - boxCx) + abs(dy)
                    Triple(dist, priceVal, hint.text)
                }
                .minByOrNull { it.first } ?: return null

            return candidateWithPrices.second to candidateWithPrices.third
        }

        fun findNearbyPromoBanner(
            box2d: BoundingBox,
            priceHints: List<OcrTextHint>
        ): String? {
            if (priceHints.isEmpty()) return null
            val boxCx = (box2d.safeXmin + box2d.safeXmax) / 2
            val boxW = (box2d.safeXmax - box2d.safeXmin).coerceAtLeast(40)
            return priceHints
                .filter { hint ->
                    val hCx = (hint.box2d.safeXmin + hint.box2d.safeXmax) / 2
                    val dy = hint.box2d.safeYmin - box2d.safeYmax
                    dy in -50..185 && abs(hCx - boxCx) <= max(boxW * 0.9, 85.0) &&
                        complexPromoKeywordRegex.containsMatchIn(hint.text)
                }
                .minByOrNull { hint ->
                    val hCx = (hint.box2d.safeXmin + hint.box2d.safeXmax) / 2
                    abs(hCx - boxCx) + abs(hint.box2d.safeYmin - box2d.safeYmax)
                }
                ?.text
        }

        private val flavorGuardMarkers = setOf(
            "cokelat", "coklat", "chocolate", "choco", "dark",
            "stroberi", "strawberry", "vanila", "vanilla", "karamel", "caramel",
            "original", "plain", "keju", "cheese", "velvet", "butter", "creamy",
            "sapi", "beef", "bbq", "barbeque", "ayam", "chicken", "goreng", "kuah", "rebus",
            "rendang", "soto", "kari", "curry", "seafood", "jagung", "corn",
            "pedas", "spicy", "balado", "sambal", "geprek", "seaweed", "nori", "rumput",
            "matcha", "taro", "moka", "mocha", "kopi", "coffee", "hazelnut", "aren", "gulaaren",
            "almond", "cashew", "mede", "peanut", "kacang",
            "lemon", "jeruk", "orange", "nipis", "lime", "leci", "lychee", "mangga", "mango",
            "apel", "apple", "anggur", "grape", "blackcurrant", "blueberry", "jambu", "guava", "markisa",
            "pisang", "banana", "melon", "kelapa", "coconut", "pandan",
            "melati", "jasmine", "madu", "honey",
            "fullcream", "lowfat", "skim", "less", "zero", "tawar", "lavender", "sereh", "mint", "menthol"
        )

        internal fun hasConflictingFlavorToken(ocrTokens: Set<String>, skuTokens: Set<String>): Boolean {
            if (ocrTokens.isEmpty()) return false
            val ocrFlavors = ocrTokens.filter { it in flavorGuardMarkers }.toSet()
            if (ocrFlavors.isEmpty()) return false
            return ocrFlavors.any { flv -> flv !in skuTokens }
        }
    }
}
