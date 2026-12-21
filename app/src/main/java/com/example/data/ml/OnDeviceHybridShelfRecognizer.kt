package com.example.data.ml

import android.graphics.Bitmap
import android.util.Log
import com.example.data.ImageUtils
import com.example.data.OcrTextHint
import com.example.data.ShelfOcrHints
import com.example.data.local.LocalRakLensRepository
import com.example.data.local.VisualProductEmbeddingRow
import com.example.domain.IndonesianProductCatalog
import com.example.domain.ShelfProductPostProcessor
import com.example.model.BoundingBox
import com.example.model.DetectionConfidence
import com.example.model.NetUnit
import com.example.model.NutritionSource
import com.example.model.ProductCategory
import com.example.model.RawShelfProduct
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

    suspend fun recognizeShelfOnDevice(
        bitmap: Bitmap,
        ocrHints: ShelfOcrHints,
        localRepository: LocalRakLensRepository?,
        cloudProfiles: List<IndonesianProductCatalog.NutritionProfile> = emptyList()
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

        val indexedRows = localRepository?.getActiveEmbeddingsForModel(modelName).orEmpty()
        val decodedIndex = indexedRows.mapNotNull { row ->
            val vec = OnDeviceVisualEmbedder.fromByteArray(row.embeddingBytes)
            if (vec.isEmpty()) null else row to vec
        }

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
                        findVerifiedLocalMatch(
                            queryVec = queryVec.values,
                            box2d = region.box2d,
                            ocrHints = ocrHints,
                            decodedIndex = decodedIndex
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
                val livePrice = findAlignedPriceBelowBox(region.box2d, ocrHints.priceHints)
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
                    promoLabelSeen = null,
                    sugarGPerPack = row.sugarGPerPack,
                    proteinGPerPack = row.proteinGPerPack,
                    caloriesKcalPerPack = row.caloriesKcalPerPack,
                    isNutritionEstimated = !row.isNutritionVerified && category.supportsNutrition,
                    isNutritionVerified = row.isNutritionVerified,
                    nutritionSource = runCatching { NutritionSource.valueOf(row.nutritionSource) }
                        .getOrDefault(if (row.isNutritionVerified) NutritionSource.CLOUD_CATALOG else NutritionSource.AI_ESTIMATE),
                    box2d = region.box2d,
                    shortInsight = "Dikenali ML lokal (${(similarity * 100).toInt()}%).",
                    confidence = if (similarity >= HIGH_CONFIDENCE_THRESHOLD) DetectionConfidence.HIGH else DetectionConfidence.MEDIUM,
                    category = category
                )
                val calibrated = if (category.supportsNutrition) {
                    IndonesianProductCatalog.calibrate(baseProduct, cloudProfiles)
                } else {
                    baseProduct
                }
                matchedProducts.add(calibrated)
            } else {
                val ocrCatalogProduct = tryMatchBoxViaOcrCatalog(
                    box2d = region.box2d,
                    index = index,
                    ocrHints = ocrHints,
                    cloudProfiles = cloudProfiles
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

        Log.d(
            TAG,
            "On-device hybrid pass: detectorBoxes=${detection.regions.size}, matchedUnique=${processed.products.size}, ocrCatalog=${ocrCatalogLearned.size}, nano=$nanoResolved, stillUnknown=${stillUnknown.size}"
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
     * Scan #1 Zero-LLM Matcher: matches a crisp packaging box directly against the official
     * Indonesian BPOM catalog when ML Kit OCR clearly reads both specific multi-token brand/variant
     * AND explicit net content (e.g. "Ultra Milk Full Cream 250ml") plus an aligned price tag below.
     */
    internal fun tryMatchBoxViaOcrCatalog(
        box2d: BoundingBox,
        index: Int,
        ocrHints: ShelfOcrHints,
        cloudProfiles: List<IndonesianProductCatalog.NutritionProfile>
    ): RawShelfProduct? {
        val boxText = collectOcrTextInsideBox(box2d, ocrHints.productHints)
        if (boxText.length < 6) return null
        val (netValue, netUnit) = parseNetContentFromOcr(boxText) ?: return null

        val profile = IndonesianProductCatalog.findMatch(
            brand = "",
            name = boxText,
            unit = netUnit,
            cloudEntries = cloudProfiles
        ) ?: return null

        val isSpecificMatch = profile.requiredTokens.size >= 2 ||
            (profile.requiredTokens.size == 1 && profile.anyOfTokens.isNotEmpty())
        if (!isSpecificMatch) return null

        val livePrice = findAlignedPriceBelowBox(box2d, ocrHints.priceHints) ?: return null
        val cleanSize = if (netValue % 1.0 == 0.0) netValue.toInt().toString() else netValue.toString()
        val displayName = "${profile.canonicalName} ${cleanSize}${netUnit.symbol}"
        val brandGuess = profile.canonicalName.split(Regex("\\s+")).take(2).joinToString(" ")

        val draft = RawShelfProduct(
            id = "ocr_cat_${index + 1}",
            name = displayName,
            brand = brandGuess,
            priceIdr = livePrice.first,
            isPriceEstimated = false,
            priceEvidence = livePrice.second,
            netContentValue = netValue,
            netContentUnit = netUnit,
            promoLabelSeen = null,
            sugarGPerPack = 0.0,
            proteinGPerPack = 0.0,
            caloriesKcalPerPack = 0.0,
            isNutritionEstimated = false,
            box2d = box2d,
            shortInsight = "OCR + BPOM lokal (0 kuota).",
            confidence = DetectionConfidence.HIGH,
            category = ProductCategory.FOOD_BEVERAGE
        )
        return IndonesianProductCatalog.applyProfile(draft, profile)
    }

    suspend fun learnSingleProduct(
        bitmap: Bitmap,
        product: RawShelfProduct,
        localRepository: LocalRakLensRepository?
    ): Boolean {
        val boosted = product.copy(confidence = DetectionConfidence.HIGH)
        return learnFromResolvedShelf(bitmap, listOf(boosted), localRepository) > 0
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

            val (crop, _) = ImageUtils.cropNormalizedRegion(bitmap, product.box2d)
            try {
                val vec = embedder.embed(crop) ?: continue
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
                        embeddingBytes = OnDeviceVisualEmbedder.toByteArray(mergedVec),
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
                        embeddingBytes = OnDeviceVisualEmbedder.toByteArray(vec.values),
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
            } finally {
                if (crop !== bitmap && !crop.isRecycled) crop.recycle()
            }
        }
        if (indexedCount > 0) {
            Log.d(TAG, "Self-learning visual index updated with $indexedCount products")
        }
        return indexedCount
    }

    internal fun findVerifiedLocalMatch(
        queryVec: FloatArray,
        box2d: BoundingBox,
        ocrHints: ShelfOcrHints,
        decodedIndex: List<Pair<VisualProductEmbeddingRow, FloatArray>>
    ): Pair<VisualProductEmbeddingRow, Double>? {
        var bestRow: VisualProductEmbeddingRow? = null
        var bestSim = -1.0
        for ((row, candidateVec) in decodedIndex) {
            val sim = OnDeviceVisualEmbedder.cosineSimilarity(queryVec, candidateVec)
            if (sim > bestSim) {
                bestSim = sim
                bestRow = row
            }
        }
        val winner = bestRow ?: return null
        // Step 2.2: Adaptive visual similarity threshold per product family.
        // Brands with multiple visually similar sibling flavors/variants in the local index require
        // a stricter similarity threshold (0.90 instead of 0.85) to prevent variant confusion.
        val normalizedWinnerBrand = winner.brand.trim().lowercase(Locale.ROOT)
        val siblingSkuCount = if (normalizedWinnerBrand.length >= 3) {
            decodedIndex
                .map { it.first }
                .filter { it.brand.trim().lowercase(Locale.ROOT) == normalizedWinnerBrand }
                .map { it.productKey }
                .distinct()
                .size
        } else {
            1
        }
        val effectiveThreshold = if (siblingSkuCount >= 2) {
            MULTI_VARIANT_VISUAL_THRESHOLD
        } else {
            VISUAL_OCR_CONFIRM_THRESHOLD
        }
        if (bestSim < effectiveThreshold) return null

        val ocrTextInBox = collectOcrTextInsideBox(box2d, ocrHints.productHints)
        val ocrTokens = wordRegex.findAll(ocrTextInBox.lowercase(Locale.ROOT)).map { it.value }.toSet()
        val skuTokens = wordRegex.findAll("${winner.brand} ${winner.canonicalName}".lowercase(Locale.ROOT))
            .map { it.value }
            .toSet()

        if (hasConflictingFlavorToken(ocrTokens, skuTokens)) {
            return null
        }

        val ocrConfirmsSku = ocrTokens.isNotEmpty() && ocrTokens.any { token ->
            skuTokens.any { st -> st == token || (token.length >= 4 && (st.contains(token) || token.contains(st))) }
        }

        return when {
            ocrConfirmsSku && bestSim >= effectiveThreshold -> winner to bestSim
            ocrTokens.isEmpty() && siblingSkuCount == 1 && bestSim >= ULTRA_HIGH_VISUAL_THRESHOLD -> winner to bestSim
            else -> null
        }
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
        const val VISUAL_OCR_CONFIRM_THRESHOLD = 0.85
        const val MULTI_VARIANT_VISUAL_THRESHOLD = 0.90
        const val ULTRA_HIGH_VISUAL_THRESHOLD = 0.93
        const val HIGH_CONFIDENCE_THRESHOLD = 0.91
        private const val MAX_VIEWS_PER_SKU = 3

        private val priceDigitsRegex = Regex("""(?:rp\.?\s*)?(\d{1,3}(?:[.,]\d{3})+|\d{4,6})""", RegexOption.IGNORE_CASE)
        private val netContentRegex = Regex("""\b(\d+(?:[.,]\d+)?)\s*(ml|l|liter|g|gr|gram|kg)\b""", RegexOption.IGNORE_CASE)

        internal fun parseNetContentFromOcr(text: String): Pair<Double, NetUnit>? {
            val match = netContentRegex.find(text) ?: return null
            val rawVal = match.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
            if (!rawVal.isFinite() || rawVal <= 0.0) return null
            val unitRaw = match.groupValues[2].lowercase(Locale.ROOT)
            return when (unitRaw) {
                "l", "liter" -> (if (rawVal < 25.0) rawVal * 1000.0 else rawVal) to NetUnit.ML
                "ml" -> rawVal to NetUnit.ML
                "kg" -> (if (rawVal < 25.0) rawVal * 1000.0 else rawVal) to NetUnit.G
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

            val candidate = priceHints
                .filter { hint ->
                    val hCx = (hint.box2d.safeXmin + hint.box2d.safeXmax) / 2
                    val dy = hint.box2d.safeYmin - box2d.safeYmax
                    dy in -35..140 && abs(hCx - boxCx) <= max(boxW * 0.85, 80.0)
                }
                .minByOrNull { hint ->
                    val hCx = (hint.box2d.safeXmin + hint.box2d.safeXmax) / 2
                    abs(hCx - boxCx) + abs(hint.box2d.safeYmin - hint.box2d.safeYmax)
                } ?: return null

            val matches = priceDigitsRegex.findAll(candidate.text)
                .mapNotNull { m ->
                    val clean = m.groupValues[1].replace(".", "").replace(",", "")
                    clean.toDoubleOrNull()?.takeIf { it in 500.0..2_000_000.0 }
                }
                .toList()
            val priceVal = matches.lastOrNull() ?: return null
            return priceVal to candidate.text
        }

        private val flavorGuardMarkers = setOf(
            "cokelat", "coklat", "chocolate", "choco",
            "stroberi", "strawberry", "vanila", "vanilla",
            "original", "plain", "keju", "cheese",
            "sapi", "beef", "bbq", "ayam", "chicken",
            "pedas", "spicy", "balado", "seaweed", "nori",
            "matcha", "taro", "moka", "mocha", "kopi", "coffee",
            "lemon", "jeruk", "orange", "leci", "lychee", "mangga", "mango",
            "apel", "apple", "melati", "jasmine", "madu", "honey",
            "lowfat", "less", "zero", "tawar", "lavender", "sereh", "mint"
        )

        internal fun hasConflictingFlavorToken(ocrTokens: Set<String>, skuTokens: Set<String>): Boolean {
            if (ocrTokens.isEmpty()) return false
            val ocrFlavors = ocrTokens.filter { it in flavorGuardMarkers }.toSet()
            if (ocrFlavors.isEmpty()) return false
            return ocrFlavors.any { flv -> flv !in skuTokens }
        }
    }
}
