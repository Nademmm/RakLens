package com.example.data

import android.graphics.Bitmap
import android.util.Log
import com.example.data.local.LocalRakLensRepository
import com.example.data.ml.DetectedShelfRegion
import com.example.data.ml.HybridRecognitionResult
import com.example.data.ml.HybridRouteStrategy
import com.example.data.ml.OnDeviceHybridShelfRecognizer
import com.example.domain.IndonesianProductCatalog
import com.example.domain.ShelfMathEngine
import com.example.domain.ShelfProductPostProcessor
import com.example.model.BoundingBox
import com.example.model.DetectionConfidence
import com.example.model.GeminiShelfResponse
import com.example.model.AppLanguage
import com.example.model.NetUnit
import com.example.model.NutritionDetails
import com.example.model.NutritionSource
import com.example.model.ProductCategory
import com.example.model.RawShelfProduct
import com.example.model.RetailCurrency
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestOptions
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseStoppedException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.TextPart
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.security.MessageDigest
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val TAG = "ShelfScannerRepo"
private const val PRIMARY_TIMEOUT_MS = 16_000L
private const val SECONDARY_TIMEOUT_MS = 16_000L
private const val DENSE_TIMEOUT_MS = 22_000L
private const val HEDGE_DELAY_NORMAL_MS = 12_000L
private const val HEDGE_DELAY_DENSE_MS = 15_000L
private const val TIMEOUT_SOFT_COOLDOWN_MS = 3 * 60 * 1_000L
private const val TIMEOUT_WINDOW_MS = 5 * 60 * 1_000L
private const val FALLBACK_TIMEOUT_MS = 28_000L
private const val RESCUE_TIMEOUT_MS = 22_000L
private const val PRIMARY_RETRY_BACKOFF_MS = 600L
private const val FALLBACK_RETRY_BACKOFF_MS = 900L
private const val FINAL_OVERLOAD_RETRY_BACKOFF_MS = 1_200L
private const val MODEL_UNAVAILABLE_COOLDOWN_MS = 30 * 60 * 1_000L
private const val MODEL_QUOTA_COOLDOWN_MS = 60 * 1_000L
private const val MODEL_DAILY_QUOTA_COOLDOWN_MS = 60 * 60 * 1_000L
private const val MODEL_MAX_QUOTA_COOLDOWN_MS = 6 * 60 * 60 * 1_000L
private const val MODEL_OVERLOAD_COOLDOWN_MS = 20 * 1_000L
private const val MAX_SCAN_CACHE_ENTRIES = 12
private const val FALLBACK_LOW_RECALL_RESCUE_THRESHOLD = 10
private const val PRIMARY_MAX_OUTPUT_TOKENS = 20_480
private const val DEEP_MAX_OUTPUT_TOKENS = 24_576
private const val FALLBACK_MAX_OUTPUT_TOKENS = 16_384
private const val DENSE_SHELF_DETECTOR_BOX_THRESHOLD = 14
private const val DENSE_SHELF_OCR_HINT_THRESHOLD = 18

private val QUOTA_HTTP_STATUS_REGEX = Regex("\\b429\\b")
private val QUOTA_RETRY_IN_REGEX = Regex(
    """please retry in\s+(?:(\d+)h)?(?:(\d+)m)?([\d.]+)s""",
    RegexOption.IGNORE_CASE
)
private val DAILY_QUOTA_PHRASES = listOf(
    "per day",
    "daily",
    "requests per day"
)
private val QUOTA_ERROR_PHRASES = listOf(
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests"
)
private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|500|502|503|504)\\b")
private val MODEL_UNAVAILABLE_REGEX = Regex("\\b404\\b")
private val MODEL_UNAVAILABLE_PHRASES = listOf("not found", "not supported")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
    "timeout",
    "timed out",
    "connection abort",
    "connection reset",
    "broken pipe",
    "socket",
    "eof",
    "internal error"
)

data class ScannedNutritionLabel(
    val sugarGPerPack: Double,
    val proteinGPerPack: Double,
    val caloriesKcalPerPack: Double,
    val details: NutritionDetails
)

enum class ProviderRuntimeStatus {
    NOT_CONFIGURED,
    ACTIVE,
    COOLDOWN,
    INVALID_KEY
}

class ShelfScannerRepository(
    private val openFoodFactsClient: OpenFoodFactsClient = OpenFoodFactsClient(),
    private val hybridRecognizer: OnDeviceHybridShelfRecognizer? = null,
    private val localRepository: LocalRakLensRepository? = null,
    private val providerConfig: AiProviderConfig? = null,
    private val externalVisionClient: OpenAiCompatibleVisionClient = OpenAiCompatibleVisionClient()
) {
    // LRU cache keyed by lightweight bitmap fingerprint so repeated scans / sample tests never waste API quota.
    private val shelfScanCache = object : LinkedHashMap<String, GeminiShelfResponse>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, GeminiShelfResponse>?): Boolean {
            return size > MAX_SCAN_CACHE_ENTRIES
        }
    }

    // Per-model health cooldown so 404/unavailable or quota-limited tiers (e.g. unavailable helium or 429)
    // skip instantaneously with 0ms delay to the next healthy tier instead of stalling every scan.
    private val modelCooldownUntilMs = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val recentTimeoutAtMs = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val authFailedProviders = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    fun clearProviderAuthFailure(provider: ExternalVisionProvider) {
        authFailedProviders.removeIf { it.startsWith("${provider.id}:") || it == provider.id }
        provider.models.forEach { model ->
            modelCooldownUntilMs.keys.removeIf { it == model.label || it.startsWith("${model.label}#") }
        }
    }

    fun getProviderRuntimeStatus(provider: ExternalVisionProvider): ProviderRuntimeStatus {
        val cfg = providerConfig ?: return ProviderRuntimeStatus.NOT_CONFIGURED
        val keys = cfg.getApiKeys(provider)
        if (keys.isEmpty()) return ProviderRuntimeStatus.NOT_CONFIGURED
        val validKeyIndexes = keys.indices.filter { idx -> "${provider.id}:$idx" !in authFailedProviders }
        if (validKeyIndexes.isEmpty()) return ProviderRuntimeStatus.INVALID_KEY
        val hasHealthySlot = validKeyIndexes.any { idx ->
            provider.models.any { model -> !isModelOnCooldown("${model.label}#${idx + 1}") }
        }
        return if (hasHealthySlot) ProviderRuntimeStatus.ACTIVE else ProviderRuntimeStatus.COOLDOWN
    }

    internal fun recordTimeoutAndMaybeCooldown(modelName: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        val previous = recentTimeoutAtMs[modelName]
        recentTimeoutAtMs[modelName] = nowMs
        if (previous != null && (nowMs - previous) <= TIMEOUT_WINDOW_MS) {
            markModelCooldown(modelName, TIMEOUT_SOFT_COOLDOWN_MS, nowMs)
            return true
        }
        return false
    }

    internal fun isModelOnCooldown(modelName: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        val until = modelCooldownUntilMs[modelName] ?: return false
        if (nowMs >= until) {
            modelCooldownUntilMs.remove(modelName)
            return false
        }
        return true
    }

    internal fun markModelCooldown(modelName: String, durationMs: Long, nowMs: Long = System.currentTimeMillis()) {
        modelCooldownUntilMs[modelName] = nowMs + durationMs
    }

    private val productItemSchema = Schema.obj(
        properties = mapOf(
            "id" to Schema.string(description = "Short ID e.g. prod_1", nullable = true),
            "brand" to Schema.string(description = "Official brand on pack, e.g. Ultra Milk, Pantene"),
            "name" to Schema.string(description = "Exact retail name + variant + size, e.g. Ultra Milk Full Cream 1000ml"),
            "product_category" to Schema.enumeration(
                values = listOf("food_beverage", "non_food"),
                description = "'food_beverage' for food/drinks/supplements; 'non_food' for toiletries, cleaners, tissue, diapers, etc."
            ),
            "price_idr" to Schema.double(
                description = "Final IDR price from aligned shelf tag, or realistic market estimate if tag unseen",
                nullable = true
            ),
            "price_evidence" to Schema.string(
                description = "Exact price text seen on tag (e.g. 'Rp 19.500'), or null if unreadable",
                nullable = true
            ),
            "is_price_estimated" to Schema.boolean(description = "False ONLY if price was read from tag; true if estimated"),
            "net_content_value" to Schema.double(description = "Numeric content per pack (convert L->ml, kg->g)"),
            "net_content_unit" to Schema.enumeration(
                values = listOf("ml", "g", "pcs"),
                description = "Normalized unit"
            ),
            "promo_label_seen" to Schema.string(
                description = "Exact promo text on tag/pack, or null",
                nullable = true
            ),
            "facing_count" to Schema.integer(description = "Identical side-by-side facings of this SKU (>= 1)", nullable = true),
            "visibility_confidence" to Schema.enumeration(
                values = listOf("high", "medium", "low"),
                description = "Identification confidence",
                nullable = true
            ),
            "sugar_g_per_pack" to Schema.double(description = "Total sugar (g) per ENTIRE pack; 0 for non_food"),
            "protein_g_per_pack" to Schema.double(description = "Total protein (g) per ENTIRE pack; 0 for non_food"),
            "calories_kcal_per_pack" to Schema.double(description = "Total kcal per ENTIRE pack; 0 for non_food"),
            "is_nutrition_estimated" to Schema.boolean(description = "True if food nutrition estimated; false for non_food", nullable = true),
            "box_2d" to Schema.array(
                items = Schema.integer(),
                description = "[ymin, xmin, ymax, xmax] 0..1000 around ONE front unit of this SKU"
            ),
            "short_insight" to Schema.string(description = "Factual Bahasa Indonesia note, max 6 words", nullable = true)
        ),
        optionalProperties = listOf(
            "id",
            "price_idr",
            "price_evidence",
            "promo_label_seen",
            "facing_count",
            "visibility_confidence",
            "is_nutrition_estimated",
            "short_insight"
        )
    )

    // Keep "products" FIRST so dense multi-row shelves enumerate every SKU before summarizing
    private val shelfResponseSchema = Schema.obj(
        properties = mapOf(
            "products" to Schema.array(
                items = productItemSchema,
                description = "Exhaustive list of ALL visible UNIQUE retail SKUs (1 to 50 items) across every shelf row from top to bottom and left edge to right edge, including small packs, angled items, and items without visible price tags; merge ONLY 100% identical facings"
            ),
            "skipped_obscured_count" to Schema.integer(
                description = "Count ONLY background items >90% physically blocked behind front products with zero readable brand or identity; NEVER count visible edge, small, angled, or tagless front products here"
            ),
            "shelf_summary" to Schema.string(
                description = "1 punchy Bahasa Indonesia sentence summarizing the smartest buy and any fake promo or high sugar warning"
            )
        )
    )

    private fun buildConfig(
        level: ThinkingLevel,
        maxTokens: Int = PRIMARY_MAX_OUTPUT_TOKENS
    ) = generationConfig {
        temperature = 0.1f
        responseMimeType = "application/json"
        responseSchema = shelfResponseSchema
        maxOutputTokens = maxTokens
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    // 3-tier model chain via Firebase AI Logic (zero raw API keys bundled in APK):
    // Tier #0: gemini-helium (newest fast refresh of Hydrogen)
    // Tier #1: gemini-4-hydrogen (high-intelligence primary/backup, fast on LOW thinking)
    // Tier #2: gemini-3.5-flash-lite (emergency safety net only, kept on LOW thinking for fast fallback)
    private val heliumModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-helium",
            generationConfig = buildConfig(ThinkingLevel.LOW, PRIMARY_MAX_OUTPUT_TOKENS),
            requestOptions = RequestOptions(timeoutInMillis = 40_000L)
        )
    }

    private val heliumDeepModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-helium",
            generationConfig = buildConfig(ThinkingLevel.LOW, DEEP_MAX_OUTPUT_TOKENS),
            requestOptions = RequestOptions(timeoutInMillis = 52_000L)
        )
    }

    private val hydrogenModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(ThinkingLevel.LOW, PRIMARY_MAX_OUTPUT_TOKENS),
            requestOptions = RequestOptions(timeoutInMillis = 40_000L)
        )
    }

    private val hydrogenDeepModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(ThinkingLevel.LOW, DEEP_MAX_OUTPUT_TOKENS),
            requestOptions = RequestOptions(timeoutInMillis = 52_000L)
        )
    }

    private val fallbackLiteModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(ThinkingLevel.LOW, FALLBACK_MAX_OUTPUT_TOKENS),
            requestOptions = RequestOptions(timeoutInMillis = 36_000L)
        )
    }

    private val nutritionLabelSchema = Schema.obj(
        properties = mapOf(
            "label_readable" to Schema.boolean(description = "True ONLY if a real nutrition facts table (Informasi Nilai Gizi) is clearly readable in the photo"),
            "serving_size_text" to Schema.string(description = "Exact serving size text read from label, e.g. '250 ml' or '20 g'", nullable = true),
            "servings_per_pack" to Schema.double(description = "Exact number of servings per pack (Sajian per kemasan) read from label; default 1 if single-serve"),
            "calories_per_serving" to Schema.double(description = "Energy in kcal per serving read from table"),
            "sugar_g_per_serving" to Schema.double(description = "Sugar in grams per serving read from table"),
            "protein_g_per_serving" to Schema.double(description = "Protein in grams per serving read from table"),
            "fat_g_per_serving" to Schema.double(description = "Total fat in grams per serving, or null if not visible", nullable = true),
            "saturated_fat_g_per_serving" to Schema.double(description = "Saturated fat in grams per serving, or null if not visible", nullable = true),
            "carbs_g_per_serving" to Schema.double(description = "Total carbohydrate in grams per serving, or null if not visible", nullable = true),
            "sodium_mg_per_serving" to Schema.double(description = "Sodium/Natrium in mg per serving, or null if not visible", nullable = true),
            "fiber_g_per_serving" to Schema.double(description = "Dietary fiber in grams per serving, or null if not visible", nullable = true),
            "ingredients_text" to Schema.string(description = "Exact Komposisi / Ingredients list text read from packaging, or null if not visible", nullable = true)
        ),
        optionalProperties = listOf(
            "serving_size_text", "fat_g_per_serving", "saturated_fat_g_per_serving",
            "carbs_g_per_serving", "sodium_mg_per_serving", "fiber_g_per_serving", "ingredients_text"
        )
    )

    private fun buildLabelConfig() = generationConfig {
        temperature = 0.0f
        responseMimeType = "application/json"
        responseSchema = nutritionLabelSchema
        maxOutputTokens = 2048
        thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.LOW }
    }

    private val labelHeliumModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-helium",
            generationConfig = buildLabelConfig()
        )
    }

    private val labelHydrogenModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildLabelConfig()
        )
    }

    private val labelFallbackLiteModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildLabelConfig()
        )
    }

    // Ultra-lightweight schema for Route B (ML Primary + LLM Price/Promo/Correction Auditor).
    // Uses ~60% fewer output tokens than a full shelf scan because ML already identified the SKUs.
    private val mlAuditItemSchema = Schema.obj(
        properties = mapOf(
            "id" to Schema.string(description = "Exact ML product id from prompt, e.g. ml_1_..."),
            "price_idr" to Schema.double(description = "Exact final IDR price from aligned tag (promo/member price if applicable), or null if unseen", nullable = true),
            "price_evidence" to Schema.string(description = "Exact tag text read (e.g. 'Rp 11.900'), or null", nullable = true),
            "is_price_estimated" to Schema.boolean(description = "False ONLY if price tag clearly readable"),
            "promo_label_seen" to Schema.string(description = "Exact promo/member/bundle text on tag or pack, or null", nullable = true),
            "is_ml_wrong" to Schema.boolean(description = "True ONLY if ML misidentified the product or variant/seasonal wrapper", nullable = true),
            "corrected_brand" to Schema.string(description = "Corrected brand if is_ml_wrong=true", nullable = true),
            "corrected_name" to Schema.string(description = "Corrected exact name + variant + size if is_ml_wrong=true", nullable = true),
            "corrected_net_value" to Schema.double(description = "Corrected numeric net content if is_ml_wrong=true", nullable = true),
            "corrected_net_unit" to Schema.enumeration(values = listOf("ml", "g", "pcs"), description = "Unit if corrected", nullable = true)
        ),
        optionalProperties = listOf(
            "price_idr", "price_evidence", "promo_label_seen",
            "is_ml_wrong", "corrected_brand", "corrected_name", "corrected_net_value", "corrected_net_unit"
        )
    )

    private val mlAuditResponseSchema = Schema.obj(
        properties = mapOf(
            "audited_items" to Schema.array(
                items = mlAuditItemSchema,
                description = "Price, promo, and identity verification for each ML-detected item listed in the prompt"
            ),
            "missed_products" to Schema.array(
                items = productItemSchema,
                description = "Any additional clearly visible unique SKU that ML missed on the shelf (empty if none)"
            ),
            "shelf_summary" to Schema.string(
                description = "1 punchy Bahasa Indonesia sentence summarizing the smartest buy and promo verdict"
            )
        )
    )

    private fun buildMlAuditConfig() = generationConfig {
        temperature = 0.05f
        responseMimeType = "application/json"
        responseSchema = mlAuditResponseSchema
        maxOutputTokens = 6_144
        thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.LOW }
    }

    private val auditHeliumModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-helium",
            generationConfig = buildMlAuditConfig(),
            requestOptions = RequestOptions(timeoutInMillis = 22_000L)
        )
    }

    private val auditHydrogenModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildMlAuditConfig(),
            requestOptions = RequestOptions(timeoutInMillis = 22_000L)
        )
    }

    private val auditFallbackLiteModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildMlAuditConfig(),
            requestOptions = RequestOptions(timeoutInMillis = 20_000L)
        )
    }

    suspend fun analyzeShelfImage(
        bitmap: Bitmap,
        cloudProfiles: List<IndonesianProductCatalog.NutritionProfile> = emptyList(),
        language: AppLanguage = AppLanguage.EN,
        currencyOverride: RetailCurrency? = null,
        onStageText: (String) -> Unit
    ): GeminiShelfResponse {
        val optimizedBitmap = ImageUtils.compressForTransport(bitmap)
        val fingerprint = "${computeBitmapFingerprint(optimizedBitmap)}_${language.code}"
        val isEn = language == AppLanguage.EN

        getCachedShelfResponse(fingerprint)?.let { cached ->
            Log.d(TAG, "Cache hit for shelf photo ($fingerprint); skipping API call to save quota.")
            onStageText(if (isEn) "Loading verified results from local cache..." else "Memuat hasil terverifikasi dari cache lokal...")
            val trueCachedCurrency = RetailCurrency.inferActualCurrency(
                prices = cached.products.map { it.priceIdr },
                priceEvidences = cached.products.map { it.priceEvidence },
                hintCurrency = cached.detectedCurrency
            )
            return cached.copy(
                llmCallsMade = 0,
                modelUsed = "local-cache",
                detectedCurrency = trueCachedCurrency
            )
        }

        onStageText(if (isEn) "Reading shelf price tags & sizes locally (ML Kit OCR)..." else "Membaca teks harga & kemasan lokal (ML Kit OCR)...")
        val ocrHints = OnDeviceShelfMlAnalyzer.extractShelfOcrHints(bitmap)
        val ocrCurrency = ocrHints.priceHints
            .asSequence()
            .mapNotNull { RetailCurrency.detectFromText(it.text) }
            .firstOrNull()
        // Never treat display currencyOverride as the shelf's actual native currency during OCR/scanning!
        val resolvedCurrency = ocrCurrency ?: RetailCurrency.IDR

        // Phase 1-4: On-Device ML First Pass (Visual Embeddings + Detector + Optional Gemini Nano)
        val hybridPass = hybridRecognizer?.let { recognizer ->
            onStageText(
                if (isEn) "Matching products with on-device ML & visual index..."
                else "Mencocokkan produk dengan ML & indeks visual di perangkat..."
            )
            runCatching {
                recognizer.recognizeShelfOnDevice(
                    bitmap = bitmap,
                    ocrHints = ocrHints,
                    localRepository = localRepository,
                    cloudProfiles = cloudProfiles,
                    defaultCurrency = resolvedCurrency
                )
            }.onFailure { err ->
                if (err is CancellationException) throw err
                Log.w(TAG, "On-device ML pass skipped: ${err.message}")
            }.getOrNull()
        }

        // Symbiotic ML + LLM Routing Decision:
        // Uses ML alone when ML has 100% crisp coverage, or activates Cloud LLM strictly for ML's real blind spots
        // (complex promos/member tags, missing offset prices, unverified food nutrition, or new SKUs).
        val routeDecision = OnDeviceHybridShelfRecognizer.decideHybridRoute(hybridPass, ocrHints)
        Log.i(TAG, "Hybrid route=${routeDecision.strategy}: ${routeDecision.reason}")

        // Route A: Pure On-Device ML (0 Cloud LLM calls)
        if (hybridPass != null && routeDecision.strategy == HybridRouteStrategy.PURE_ON_DEVICE_ML) {
            val nanoUsed = hybridPass.nanoResolvedCount > 0
            val modelLabel = if (nanoUsed) "on-device-ml+gemini-nano" else "on-device-ml"
            val count = hybridPass.onDeviceProducts.size
            val summary = when {
                isEn && nanoUsed -> "Detected $count unique products fully on-device (ML Index + Gemini Nano, 0 cloud quota)."
                isEn -> "Detected $count unique products fully via on-device ML (0 cloud quota)."
                nanoUsed -> "Terdeteksi $count produk unik sepenuhnya di perangkat (Indeks ML + Gemini Nano, 0 kuota cloud)."
                else -> "Terdeteksi $count produk unik sepenuhnya oleh ML di perangkat (0 kuota cloud)."
            }
            val zeroCloudResponse = GeminiShelfResponse(
                products = hybridPass.onDeviceProducts,
                shelfSummary = summary,
                duplicateMergedCount = 0,
                skippedObscuredCount = 0,
                onDeviceMatchedCount = hybridPass.onDeviceProducts.size,
                llmCallsMade = 0,
                modelUsed = modelLabel,
                detectorBoxesFound = hybridPass.detectorBoxes.size,
                detectedCurrency = resolvedCurrency
            )
            putCachedShelfResponse(fingerprint, zeroCloudResponse)
            return zeroCloudResponse
        }

        // Route B: ML Primary + 1 Ultra-Light LLM Price/Promo/Identity Auditor Call
        if (hybridPass != null && routeDecision.strategy == HybridRouteStrategy.ML_PRIMARY_LLM_AUDIT) {
            onStageText(
                if (isEn) "ML matched ${hybridPass.onDeviceProducts.size} items, LLM auditing prices & promos..."
                else "ML mengenali ${hybridPass.onDeviceProducts.size} produk, LLM mengaudit harga & promo rumit..."
            )
            val auditOutcome = runCatching {
                auditMlRecognizedShelfWithLlm(
                    transportBitmap = optimizedBitmap,
                    mlProducts = hybridPass.onDeviceProducts,
                    ocrHints = ocrHints,
                    cloudProfiles = cloudProfiles,
                    hasComplexPromo = routeDecision.hasComplexPromoSignal,
                    language = language,
                    resolvedCurrency = resolvedCurrency
                )
            }.onFailure { err ->
                if (err is CancellationException) throw err
                Log.w(TAG, "ML+LLM Price/Promo Audit fell back to local ML: ${err.message}")
            }.getOrNull()

            if (auditOutcome != null && auditOutcome.products.isNotEmpty()) {
                val crossVerified = crossVerifyProductsWithLocalOcr(auditOutcome.products, ocrHints, cloudProfiles)
                val auditedResponse = GeminiShelfResponse(
                    products = crossVerified,
                    shelfSummary = auditOutcome.summary,
                    duplicateMergedCount = auditOutcome.duplicateMergedCount,
                    skippedObscuredCount = 0,
                    onDeviceMatchedCount = (hybridPass.onDeviceProducts.size - auditOutcome.correctedCount).coerceAtLeast(0),
                    llmCallsMade = 1,
                    modelUsed = "ml-audit+${auditOutcome.modelLabel}",
                    detectorBoxesFound = hybridPass.detectorBoxes.size,
                    detectedCurrency = resolvedCurrency
                )
                putCachedShelfResponse(fingerprint, auditedResponse)
                // LLM-as-Teacher: auto-heal any corrected ML embeddings + learn any missed edge products!
                hybridRecognizer.healAndLearnFromCloudTeacher(
                    bitmap = bitmap,
                    mlBeforeProducts = auditOutcome.correctedOldItems,
                    cloudTeacherProducts = crossVerified,
                    localRepository = localRepository
                )
                return auditedResponse
            } else {
                // Cloud overloaded/offline during audit -> return ML's already-recognized shelf cleanly!
                val count = hybridPass.onDeviceProducts.size
                val offlineAuditFallback = GeminiShelfResponse(
                    products = hybridPass.onDeviceProducts,
                    shelfSummary = if (isEn) {
                        "Cloud AI busy during promo audit. Showing $count products matched by on-device ML (0 cloud quota)."
                    } else {
                        "Server AI cloud sedang padat saat audit promo. Menampilkan $count produk dari ML lokal (0 kuota cloud)."
                    },
                    duplicateMergedCount = 0,
                    skippedObscuredCount = 0,
                    onDeviceMatchedCount = count,
                    llmCallsMade = 0,
                    modelUsed = "on-device-ml-offline",
                    detectorBoxesFound = hybridPass.detectorBoxes.size,
                    detectedCurrency = resolvedCurrency
                )
                return offlineAuditFallback
            }
        }

        // Route C: Hybrid Collage Batch (ML solved part of the shelf; 1..6 unknown crops stitched into ONE LLM call!)
        if (hybridPass != null && routeDecision.strategy == HybridRouteStrategy.HYBRID_COLLAGE_BATCH) {
            onStageText(
                if (isEn) "Local ML matched ${hybridPass.onDeviceProducts.size} items, resolving ${hybridPass.unknownRegions.size} new items in 1 collage..."
                else "ML lokal mengenali ${hybridPass.onDeviceProducts.size} produk, melengkapi ${hybridPass.unknownRegions.size} produk baru dalam 1 kolase..."
            )
            val batchResult = runCatching {
                identifyUnknownCropsCollageBatch(
                    fullBitmap = bitmap,
                    unknownRegions = hybridPass.unknownRegions.map { it.box2d },
                    ocrHints = ocrHints,
                    cloudProfiles = cloudProfiles,
                    language = language,
                    resolvedCurrency = resolvedCurrency,
                    onStageText = onStageText
                )
            }.onFailure { err ->
                if (err is CancellationException) throw err
                Log.w(TAG, "Hybrid collage batch fell back to full scan: ${err.message}")
            }.getOrNull()

            if (batchResult != null && batchResult.first.isNotEmpty()) {
                val newlyResolved = crossVerifyProductsWithLocalOcr(batchResult.first, ocrHints, cloudProfiles)
                val mergedProcessed = ShelfProductPostProcessor.process(
                    rawProducts = hybridPass.onDeviceProducts + newlyResolved,
                    reportedSkippedObscured = 0,
                    cloudProfiles = cloudProfiles
                )
                hybridRecognizer.healAndLearnFromCloudTeacher(
                    bitmap = bitmap,
                    mlBeforeProducts = emptyList(),
                    cloudTeacherProducts = newlyResolved,
                    localRepository = localRepository
                )
                val hybridResponse = GeminiShelfResponse(
                    products = mergedProcessed.products,
                    shelfSummary = if (isEn) {
                        "Hybrid ML+LLM: ${hybridPass.onDeviceProducts.size} items matched on-device and ${newlyResolved.size} new items resolved in 1 collage call."
                    } else {
                        "Mode Hybrid ML+LLM: ${hybridPass.onDeviceProducts.size} produk dikenali lokal dan ${newlyResolved.size} produk baru dilengkapi dalam 1 panggilan kolase."
                    },
                    duplicateMergedCount = mergedProcessed.duplicateMergedCount,
                    skippedObscuredCount = 0,
                    onDeviceMatchedCount = hybridPass.onDeviceProducts.size,
                    llmCallsMade = 1,
                    modelUsed = "hybrid-ml+${batchResult.second}",
                    detectorBoxesFound = hybridPass.detectorBoxes.size,
                    detectedCurrency = resolvedCurrency
                )
                putCachedShelfResponse(fingerprint, hybridResponse)
                return hybridResponse
            }
        }

        val ocrHintSection = ocrHints.buildPromptHintBlock(maxPrices = 48, maxProducts = 64).let { block ->
            if (block.isNotBlank()) "\n\n$block" else ""
        }
        val onDeviceAnchorSection = if (hybridPass != null && hybridPass.onDeviceProducts.isNotEmpty()) {
            val knownLines = hybridPass.onDeviceProducts.take(12).joinToString("; ") { p ->
                "\"${p.name}\"@[${p.box2d.ymin},${p.box2d.xmin},${p.box2d.ymax},${p.box2d.xmax}]"
            }
            "\n\nPETUNJUK ML LOKAL (produk yang sudah dikenali indeks visual, tetap sertakan dan lengkapi sisanya): $knownLines"
        } else {
            ""
        }

        val detectorBoxCount = hybridPass?.detectorBoxes?.size ?: 0
        val useDeepThinking = shouldUseDeepThinking(detectorBoxCount, ocrHints.productHints.size)
        val detectorTargetSection = if (detectorBoxCount >= 3) {
            "\n\nTARGET CAKUPAN DETEKTOR ML LOKAL: Detektor kemasan di perangkat menemukan sekitar $detectorBoxCount kotak kemasan di foto ini. Pastikan seluruh SKU unik di semua baris rak masuk ke 'products' tanpa melewatkan area mana pun!"
        } else {
            ""
        }

        val currencyHintSection = "\nDETECTED_SHELF_CURRENCY: ${resolvedCurrency.code} (${resolvedCurrency.symbol}). Interpret numeric shelf tags according to this currency unless a different symbol is clearly printed."
        val outputLangInstruction = if (isEn) {
            "Write 'shelf_summary' and 'short_insight' in natural, concise English."
        } else {
            "Tulis 'shelf_summary' dan 'short_insight' dalam Bahasa Indonesia yang ringkas."
        }
        val promptText = """
            Global & Indonesian retail shelf auditor and nutritionist. Primary task: DETECT ALL CLEARLY IDENTIFIABLE UNIQUE PRODUCTS WITHOUT HALLUCINATING OR GUESSING UNREADABLE ITEMS!
            Perform a SYSTEMATIC MATRIX SWEEP across the entire photo:
            - Sweep each shelf row one by one: TOP ROW (left -> center -> right), MIDDLE ROW (left -> center -> right), to BOTTOM ROW (left -> center -> right).
            - Extract ALL clearly identifiable unique SKUs (1-50 products) visible in frame, both 'food_beverage' and 'non_food' (shampoo/soap/detergent/cleaner/tissue/diapers/skincare/pet_food/batteries).
            Mandatory 3-Class Visibility & Anti-Bias Rules:
            1. Strict Separation (Identifiable vs Unidentifiable vs Non-Product):
               - CLASS A (Include in 'products'): Front-facing products where the brand or product name/logo is genuinely readable or unmistakably recognizable. If the product is clearly identified but only its price tag is missing/cropped, STILL include it with price_evidence: null, is_price_estimated: true, visibility_confidence: 'medium'.
               - CLASS B (DO NOT GUESS -> increment 'skipped_obscured_count'): Items >50% blocked, severely blurred, cut-off edge slivers, back-row silhouettes, or packs where you would have to guess the brand/variant from color/shape alone. NEVER hallucinate or invent a product name! Count them in 'skipped_obscured_count' instead so ranking stays 100% bias-free.
               - CLASS C (Ignore completely): Empty shelf gaps, price rails, promo wobblers without products, reflections, hands, or store fixtures.
            2. Smart Anti-Duplicate vs Distinct Variants: Merge into 1 entry + 'facing_count' ONLY when brand, flavor/variant/color, AND net size are 100% identical. Neighboring items of the same brand with DIFFERENT COLOR, FLAVOR, or SIZE (e.g. 250ml vs 1L, 12 fl oz vs 20 fl oz, Chocolate vs Strawberry) are DISTINCT SKUs!
            3. Price, Currency & Net Content: Copy the exact shelf price tag into 'price_evidence' (including currency symbol like Rp, $, €, £, S$, ¥; use final promo price if crossed out) + 'is_price_estimated': false; if unreadable, set null + true. Support metric & imperial units (ml, L, fl oz, g, kg, oz, lb, pcs, sheets/lembar, roll) and multipacks (e.g. 6 x 200ml = 1200ml). Convert 1L=1000ml, 1kg=1000g.
            4. Category & Nutrition: 'non_food' must have sugar=0, protein=0, calories=0, is_nutrition_estimated=false. 'food_beverage' must report TOTAL nutrition for 1 whole pack (per serving x servings_per_pack; plain water=0).
            5. Token Efficiency & Box Precision: 'box_2d' [ymin, xmin, ymax, xmax] 0..1000 tightly wraps 1 front-facing unit of each unique SKU. Keep 'short_insight' <= 4 words or null. $outputLangInstruction$currencyHintSection$detectorTargetSection$ocrHintSection$onDeviceAnchorSection
        """.trimIndent()

        val inputContent = content {
            image(optimizedBitmap)
            text(promptText)
        }

        val preDedupRawProducts = mutableListOf<RawShelfProduct>()
        val externalVisionSpec = ExternalVisionSpec(
            bitmap = optimizedBitmap,
            promptText = promptText + buildOpenAiJsonContractSuffix(),
            maxTokens = 8_192,
            parseJson = { jsonText ->
                val parsedRaw = parseRawProductsFromJson(jsonText)
                preDedupRawProducts.clear()
                preDedupRawProducts.addAll(parsedRaw.rawProducts)
                val parsed = parseResponse(jsonText, cloudProfiles)
                repairExternalBoxesWithLocalAnchors(parsed, ocrHints, hybridPass?.detectorBoxes.orEmpty())
            }
        )
        val execution = try {
            executeShelfScanWithFallback(
                onStatus = onStageText,
                useDeepThinking = useDeepThinking,
                externalSpec = externalVisionSpec
            ) { model ->
                onStageText(if (isEn) "Detecting all unique products on shelf..." else "Mendeteksi semua produk unik di rak...")
                val jsonText = coroutineScope {
                    val stageTicker = launch {
                        delay(3_500L)
                        onStageText(if (isEn) "Sweeping every shelf row (top to bottom)..." else "Menyapu seluruh baris rak (atas ke bawah)...")
                        delay(5_500L)
                        onStageText(if (isEn) "Verifying price tags & nutrition facts..." else "Memverifikasi label harga & gizi BPOM...")
                        delay(6_000L)
                        onStageText(if (isEn) "Deduplicating & normalizing unit prices..." else "Menyaring duplikat & menghitung per 100ml/g...")
                    }
                    try {
                        generateJsonRecoveringStopped(model, inputContent)
                    } finally {
                        stageTicker.cancel()
                    }
                }
                if (jsonText.isBlank()) {
                    throw IOException("AI mengembalikan respons kosong.")
                }
                onStageText(if (isEn) "Deduplicating & normalizing unit prices..." else "Menyaring duplikat & menghitung per 100ml/g...")
                val parsedRaw = parseRawProductsFromJson(jsonText)
                preDedupRawProducts.clear()
                preDedupRawProducts.addAll(parsedRaw.rawProducts)
                parseResponse(jsonText, cloudProfiles)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (cloudError: Exception) {
            // Zero-Crash Offline / Cloud-Overloaded Fallback:
            // When Cloud Gemini is overloaded (503), quota-exhausted (429), timed out, or offline,
            // recover a usable shelf analysis directly from our On-Device ML index + OCR catalog!
            val offlineFallback = tryBuildOfflineMlFallbackResponse(
                bitmap = bitmap,
                ocrHints = ocrHints,
                cloudProfiles = cloudProfiles,
                hybridPass = hybridPass,
                cloudError = cloudError,
                language = language,
                resolvedCurrency = resolvedCurrency,
                onStageText = onStageText
            )
            if (offlineFallback != null) {
                return offlineFallback
            }
            throw cloudError
        }

        val baseResponse = execution.value
        val usedFallback = execution.usedWeakFallback
        var totalLlmCalls = 1

        val uncoveredHints = findUncoveredOcrProductClusters(ocrHints, baseResponse.products)
        val uncoveredPriceTags = findUncoveredPriceTagHints(ocrHints, baseResponse.products)
        val uncoveredDetectorRegions = findUncoveredDetectorRegions(
            detectorRegions = hybridPass?.detectorBoxes.orEmpty(),
            detectedProducts = baseResponse.products,
            ocrHints = ocrHints
        )
        // Trigger detector-based gap-fill rescue whenever ML detector found >= 3 uncovered packaging
        // boxes on a sparse primary result (<= 10) OR when the weaker fallback model missed >= 4 boxes.
        val meaningfulDetectorGapCount = when {
            baseResponse.products.size <= 10 && uncoveredDetectorRegions.size >= 3 -> uncoveredDetectorRegions.size
            usedFallback && uncoveredDetectorRegions.size >= 4 -> uncoveredDetectorRegions.size
            else -> 0
        }
        val uncoveredSignalCount = maxOf(
            uncoveredHints.size,
            uncoveredPriceTags.size,
            meaningfulDetectorGapCount
        )

        val rescuedResponse = if (
            shouldTriggerLowRecallRescue(
                baseResponse = baseResponse,
                usedFallback = usedFallback,
                uncoveredOcrClusterCount = uncoveredSignalCount,
                uncoveredPriceTagCount = uncoveredPriceTags.size
            )
        ) {
            onStageText(
                if (isEn) "Rescanning missed shelf gaps (auto-zoom) for 100% recall..."
                else "Menyisir ulang celah rak (zoom otomatis) agar tidak ada produk terlewat..."
            )
            totalLlmCalls++
            attemptLowRecallRescue(
                fullBitmap = bitmap,
                transportBitmap = optimizedBitmap,
                baseResponse = baseResponse,
                useFallbackModel = usedFallback,
                uncoveredOcrHints = uncoveredHints,
                uncoveredPriceTags = uncoveredPriceTags,
                uncoveredDetectorBoxes = uncoveredDetectorRegions.map { it.box2d },
                cloudProfiles = cloudProfiles,
                language = language,
                resolvedCurrency = resolvedCurrency
            )
        } else {
            baseResponse
        }

        // Cross-verify LLM prices & net content against full-resolution 1920px ML Kit OCR (with 10x zero-drop & pack-size auto-correction)
        val crossVerifiedProducts = crossVerifyProductsWithLocalOcr(rescuedResponse.products, ocrHints, cloudProfiles)

        val finalCurrency = RetailCurrency.inferActualCurrency(
            prices = crossVerifiedProducts.map { it.priceIdr },
            priceEvidences = crossVerifiedProducts.map { it.priceEvidence },
            hintCurrency = ocrCurrency
        )

        val finalResponse = rescuedResponse.copy(
            products = crossVerifiedProducts,
            onDeviceMatchedCount = hybridPass?.onDeviceProducts?.size ?: 0,
            llmCallsMade = totalLlmCalls,
            modelUsed = execution.modelLabel,
            detectorBoxesFound = detectorBoxCount,
            detectedCurrency = finalCurrency
        )

        if (finalResponse.products.isNotEmpty()) {
            putCachedShelfResponse(fingerprint, finalResponse)
            // Symbiotic LLM-as-Teacher Loop:
            // Auto-heals any stale/misidentified ML embeddings + trains multi-view & multi-facing Int8 prototypes!
            hybridRecognizer?.let { recognizer ->
                runCatching {
                    recognizer.healAndLearnFromCloudTeacher(
                        bitmap = bitmap,
                        mlBeforeProducts = hybridPass?.onDeviceProducts.orEmpty(),
                        cloudTeacherProducts = finalResponse.products,
                        localRepository = localRepository,
                        rawPreDedupProducts = preDedupRawProducts
                    )
                }.onFailure { err ->
                    if (err is CancellationException) throw err
                    Log.w(TAG, "Self-learning embedding update skipped: ${err.message}")
                }
            }
        }
        return finalResponse
    }

    /**
     * Non-blocking Tier-2 enrichment run after initial shelf results are already visible on screen.
     * Avoids holding the loading spinner for external Open Food Facts HTTP calls.
     */
    suspend fun enrichProductsWithOpenFoodFacts(
        products: List<RawShelfProduct>,
        sourceBitmap: Bitmap? = null
    ): List<RawShelfProduct>? {
        val unverifiedIds = products
            .filter { it.category.supportsNutrition && !it.isNutritionVerified && it.netContentUnit != NetUnit.PCS }
            .take(4)
            .map { it.id }
            .toSet()
        if (unverifiedIds.isEmpty()) return null

        val enrichedProducts = try {
            withTimeoutOrNull(4_000L) {
                supervisorScope {
                    products.map { product ->
                        async {
                            if (product.id in unverifiedIds) {
                                try {
                                    openFoodFactsClient.enrichProduct(product)
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    Log.w(TAG, "Skipping OFF lookup for '${product.name}': ${e.message}")
                                    product
                                }
                            } else {
                                product
                            }
                        }
                    }.awaitAll()
                }
            } ?: return null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Open Food Facts enrichment batch skipped: ${e.message}")
            return null
        }

        val anyUpdated = enrichedProducts.zip(products).any { (newItem, oldItem) ->
            newItem.isNutritionVerified && !oldItem.isNutritionVerified
        }
        if (!anyUpdated) return null

        if (sourceBitmap != null) {
            val optimized = ImageUtils.compressForTransport(sourceBitmap)
            val fp = computeBitmapFingerprint(optimized)
            getCachedShelfResponse(fp)?.let { cached ->
                putCachedShelfResponse(fp, cached.copy(products = enrichedProducts))
            }
        }
        return enrichedProducts
    }

    suspend fun lookupBarcode(code: String): OpenFoodFactsClient.BarcodeOutcome =
        openFoodFactsClient.lookupByBarcode(code)

    internal fun applyOpenFoodFacts(
        product: RawShelfProduct,
        result: OpenFoodFactsClient.OffLookupResult
    ): RawShelfProduct = openFoodFactsClient.applyLookupResult(product, result)

    suspend fun rescanShelfRegion(
        fullBitmap: Bitmap,
        selectedRegion: BoundingBox,
        existingProducts: List<RawShelfProduct>,
        cloudProfiles: List<IndonesianProductCatalog.NutritionProfile> = emptyList(),
        onStageText: (String) -> Unit = {}
    ): List<RawShelfProduct> {
        val (croppedBitmap, actualCropBox) = ImageUtils.cropNormalizedRegion(fullBitmap, selectedRegion)
        try {
            val transportCrop = ImageUtils.compressForTransport(croppedBitmap)
            val ocrHints = OnDeviceShelfMlAnalyzer.extractShelfOcrHints(croppedBitmap)
            val ocrBlock = ocrHints.buildPromptHintBlock(maxPrices = 10, maxProducts = 12).let {
                if (it.isNotBlank()) "\n\n$it" else ""
            }
            val prompt = """
                FOKUS POTONGAN AREA RAK (ZOOM).
                Pengguna menandai area ini karena ada produk yang belum terdeteksi pada scan awal.
                Ekstrak SEMUA produk unik (1-10 SKU) yang terlihat di dalam potongan foto ini, baik 'food_beverage' maupun 'non_food'.
                - Jika tag harga tidak ikut terpotong di area ini, tetap masukkan produk dengan price_evidence: null dan is_price_estimated: true.
                - 'box_2d' [ymin, xmin, ymax, xmax] 0..1000 relatif terhadap potongan gambar ini.
                - Kembalikan JSON sesuai skema.$ocrBlock
            """.trimIndent()

            val input = content {
                image(transportCrop)
                text(prompt)
            }

            val regionExecution = executeShelfScanWithFallback(onStatus = onStageText) { model ->
                val raw = generateJsonRecoveringStopped(model, input)
                if (raw.isBlank()) throw IOException("AI mengembalikan respons kosong untuk area pilihan.")
                raw
            }
            val jsonText = regionExecution.value

            val prefix = "region_${System.currentTimeMillis() % 100000}_"
            val parsed = parseRawProductsFromJson(jsonText, idPrefix = prefix)
            if (parsed.rawProducts.isEmpty()) return emptyList()

            val remapped = parsed.rawProducts.map { item ->
                item.copy(box2d = ImageUtils.remapBoxToFullImage(item.box2d, actualCropBox))
            }

            val existingIds = existingProducts.map { it.id }.toSet()
            val merged = ShelfProductPostProcessor.process(
                rawProducts = existingProducts + remapped,
                reportedSkippedObscured = 0,
                cloudProfiles = cloudProfiles
            ).products
            val newlyAdded = merged.filter { it.id !in existingIds }
            if (newlyAdded.isNotEmpty()) {
                hybridRecognizer?.let { recognizer ->
                    runCatching {
                        recognizer.learnFromResolvedShelf(fullBitmap, newlyAdded, localRepository)
                    }
                }
            }
            return newlyAdded
        } finally {
            if (croppedBitmap !== fullBitmap && !croppedBitmap.isRecycled) {
                croppedBitmap.recycle()
            }
        }
    }

    /**
     * Supervised instant learning: when the user corrects a product's name or metadata in EditProductSheet,
     * immediately learn its MobileNetV3 visual fingerprint under the corrected SKU!
     */
    suspend fun learnSingleProductFromBitmap(bitmap: Bitmap, product: RawShelfProduct) {
        hybridRecognizer?.let { recognizer ->
            runCatching {
                recognizer.learnSingleProduct(bitmap, product, localRepository)
            }.onFailure { err ->
                if (err is CancellationException) throw err
                Log.w(TAG, "Supervised single-product learning skipped: ${err.message}")
            }
        }
    }

    fun invalidateVisualIndexCache() {
        hybridRecognizer?.invalidateCache()
    }

    suspend fun persistVerifiedNutritionToMlIndex(product: RawShelfProduct) {
        hybridRecognizer?.let { recognizer ->
            runCatching {
                recognizer.updateVerifiedNutritionInVisualIndex(product, localRepository)
            }.onFailure { err ->
                if (err is CancellationException) throw err
                Log.w(TAG, "Syncing verified nutrition to ML index skipped: ${err.message}")
            }
        }
    }

    internal data class MlAuditOutcome(
        val products: List<RawShelfProduct>,
        val summary: String,
        val duplicateMergedCount: Int,
        val correctedCount: Int,
        val correctedOldItems: List<RawShelfProduct>,
        val modelLabel: String
    )

    internal fun applyMlAuditJsonToProducts(
        mlProducts: List<RawShelfProduct>,
        auditJson: String,
        cloudProfiles: List<IndonesianProductCatalog.NutritionProfile>,
        modelLabel: String = "gemini-helium"
    ): MlAuditOutcome {
        val cleaned = extractJsonObject(auditJson)
        val root = JSONObject(cleaned)
        val auditedArr = root.optJSONArray("audited_items")
        val auditedById = mutableMapOf<String, JSONObject>()
        if (auditedArr != null) {
            for (i in 0 until auditedArr.length()) {
                val obj = auditedArr.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                if (id.isNotBlank()) auditedById[id] = obj
            }
        }

        val correctedOldItems = mutableListOf<RawShelfProduct>()
        val updatedMl = mlProducts.map { item ->
            val patch = auditedById[item.id] ?: return@map item
            val rawPrice = if (patch.isNull("price_idr")) 0.0 else patch.optDouble("price_idr", 0.0)
            val hasValidPrice = rawPrice.isFinite() && rawPrice > 0.0
            val priceEvidence = if (patch.isNull("price_evidence")) null
            else patch.optString("price_evidence").trim().takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
            val isPriceEstimated = patch.optBoolean("is_price_estimated", !hasValidPrice) || !hasValidPrice
            val promoSeen = if (patch.isNull("promo_label_seen")) null
            else patch.optString("promo_label_seen").trim().takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }

            val isWrong = patch.optBoolean("is_ml_wrong", false)
            val correctedName = if (patch.isNull("corrected_name")) "" else patch.optString("corrected_name").trim()
            val correctedBrand = if (patch.isNull("corrected_brand")) "" else patch.optString("corrected_brand").trim()

            var merged = item.copy(
                priceIdr = if (hasValidPrice) rawPrice else item.priceIdr,
                priceEvidence = priceEvidence ?: item.priceEvidence,
                isPriceEstimated = if (hasValidPrice) isPriceEstimated else item.isPriceEstimated,
                promoLabelSeen = promoSeen ?: item.promoLabelSeen
            )
            if (isWrong && correctedName.length >= 3 && !correctedName.equals(item.name, ignoreCase = true)) {
                correctedOldItems.add(item)
                val corrNetVal = if (patch.isNull("corrected_net_value")) item.netContentValue
                else patch.optDouble("corrected_net_value", item.netContentValue).takeIf { it.isFinite() && it > 0.0 } ?: item.netContentValue
                val corrNetUnit = if (patch.isNull("corrected_net_unit")) item.netContentUnit
                else NetUnit.fromRaw(patch.optString("corrected_net_unit", item.netContentUnit.symbol))
                merged = merged.copy(
                    brand = correctedBrand.ifBlank { item.brand },
                    name = correctedName,
                    netContentValue = corrNetVal,
                    netContentUnit = corrNetUnit,
                    shortInsight = "Dikoreksi & diaudit LLM.",
                    confidence = DetectionConfidence.HIGH
                )
                if (merged.category.supportsNutrition) {
                    merged = IndonesianProductCatalog.calibrate(merged, cloudProfiles)
                }
            }
            merged
        }

        // Parse any missed_products spotted by LLM outside ML boxes
        val missedArr = root.optJSONArray("missed_products")
        val missedProducts = if (missedArr != null && missedArr.length() > 0) {
            val wrapped = JSONObject().put("products", missedArr).toString()
            parseRawProductsFromJson(wrapped, idPrefix = "audit_missed_").rawProducts
        } else {
            emptyList()
        }

        val processed = ShelfProductPostProcessor.process(
            rawProducts = updatedMl + missedProducts,
            reportedSkippedObscured = 0,
            cloudProfiles = cloudProfiles
        )
        val rawSummary = root.optString("shelf_summary").trim()
        val finalSummary = rawSummary.ifBlank {
            "Sinergi ML+LLM: ${mlProducts.size} produk dikenali ML lokal & diaudit harga/promo oleh LLM."
        }
        return MlAuditOutcome(
            products = processed.products,
            summary = finalSummary,
            duplicateMergedCount = processed.duplicateMergedCount,
            correctedCount = correctedOldItems.size,
            correctedOldItems = correctedOldItems,
            modelLabel = modelLabel
        )
    }

    private suspend fun auditMlRecognizedShelfWithLlm(
        transportBitmap: Bitmap,
        mlProducts: List<RawShelfProduct>,
        ocrHints: ShelfOcrHints,
        cloudProfiles: List<IndonesianProductCatalog.NutritionProfile>,
        hasComplexPromo: Boolean,
        language: AppLanguage = AppLanguage.EN,
        resolvedCurrency: RetailCurrency = RetailCurrency.IDR
    ): MlAuditOutcome {
        val isEn = language == AppLanguage.EN
        val mlListing = mlProducts.joinToString("\n") { p ->
            val priceState = if (p.isPriceEstimated) {
                "ESTIMATED(verify tag)"
            } else {
                ShelfMathEngine.formatMoney(p.priceIdr, resolvedCurrency)
            }
            "- id=${p.id} | \"${p.name}\" | box=[${p.box2d.ymin},${p.box2d.xmin},${p.box2d.ymax},${p.box2d.xmax}] | initial_price=$priceState"
        }
        val ocrBlock = ocrHints.buildPromptHintBlock(maxPrices = 24, maxProducts = 16).let {
            if (it.isNotBlank()) "\n\n$it" else ""
        }
        val promoFocus = if (hasComplexPromo) {
            "PROMO ALERT: Complex promo or tiered/member pricing detected. Read the FINAL applicable price carefully and copy the promo text into 'promo_label_seen'."
        } else {
            "Read the exact shelf price tag beneath each product and copy any promo label if present."
        }
        val summaryLang = if (isEn) "English" else "Bahasa Indonesia"
        val prompt = """
            Global & Indonesian Retail Price Auditor & ML Verifier (Currency: ${resolvedCurrency.code} ${resolvedCurrency.symbol}).
            On-device ML already recognized these products:
            $mlListing

            CONCISE TASK (DO NOT redo items that are already correct):
            1. $promoFocus
            2. For EVERY id above, return an entry in 'audited_items' with the accurate final price ('price_idr', 'price_evidence', 'is_price_estimated', 'promo_label_seen').
            3. If ML misidentified the flavor/variant/edition on that box, set 'is_ml_wrong': true and fill 'corrected_brand', 'corrected_name', 'corrected_net_value', 'corrected_net_unit'. Otherwise set 'is_ml_wrong': false.
            4. If any other unique product is clearly visible on the shelf but missed by ML, include it in 'missed_products' (empty [] if none).
            5. Write 1 concise sentence for 'shelf_summary' in $summaryLang.$ocrBlock
        """.trimIndent()

        val input = content {
            image(transportBitmap)
            text(prompt)
        }
        val auditTiers = buildAuditTierOrder(
            hasHelium = !isModelOnCooldown("gemini-helium"),
            hasHydrogen = !isModelOnCooldown("gemini-4-hydrogen")
        )
        var lastErr: Exception? = null
        for (label in auditTiers) {
            val model = when (label) {
                "gemini-helium" -> auditHeliumModel
                "gemini-4-hydrogen" -> auditHydrogenModel
                else -> auditFallbackLiteModel
            }
            try {
                val rawJson = withTimeout(22_000L) {
                    model.generateContent(input).text.orEmpty()
                }
                if (rawJson.isNotBlank()) {
                    return applyMlAuditJsonToProducts(
                        mlProducts = mlProducts,
                        auditJson = rawJson,
                        cloudProfiles = cloudProfiles,
                        modelLabel = label
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastErr = e
                if (isModelUnavailableFailure(e)) {
                    markModelCooldown(label, MODEL_UNAVAILABLE_COOLDOWN_MS)
                } else if (isQuotaLimitFailure(e)) {
                    markModelCooldown(label, MODEL_QUOTA_COOLDOWN_MS)
                }
                Log.w(TAG, "ML Audit tier ($label) failed: ${e.message}")
            }
        }
        throw lastErr ?: IOException("Audit LLM tidak tersedia.")
    }

    internal suspend fun tryBuildOfflineMlFallbackResponse(
        bitmap: Bitmap,
        ocrHints: ShelfOcrHints,
        cloudProfiles: List<IndonesianProductCatalog.NutritionProfile>,
        hybridPass: com.example.data.ml.HybridRecognitionResult?,
        cloudError: Exception,
        language: AppLanguage = AppLanguage.EN,
        resolvedCurrency: RetailCurrency = RetailCurrency.IDR,
        onStageText: (String) -> Unit = {}
    ): GeminiShelfResponse? {
        val isEn = language == AppLanguage.EN
        val recognizer = hybridRecognizer ?: return null
        onStageText(
            if (isEn) "Cloud AI busy/offline, activating on-device ML fallback..."
            else "AI cloud padat/offline, mengaktifkan hasil ML lokal di perangkat..."
        )
        val recovered = runCatching {
            recognizer.recognizeShelfOfflineFallback(
                bitmap = bitmap,
                ocrHints = ocrHints,
                localRepository = localRepository,
                cloudProfiles = cloudProfiles,
                existingPass = hybridPass,
                defaultCurrency = resolvedCurrency
            )
        }.onFailure { err ->
            if (err is CancellationException) throw err
            Log.w(TAG, "Offline ML fallback failed: ${err.message}")
        }.getOrDefault(emptyList())

        if (recovered.isEmpty()) return null
        val verified = reconcilePricesWithLocalOcr(recovered, ocrHints)
        Log.i(
            TAG,
            "Cloud LLM failed (${cloudError.javaClass.simpleName}); recovered ${verified.size} products via On-Device ML offline fallback!"
        )
        return GeminiShelfResponse(
            products = verified,
            shelfSummary = if (isEn) {
                "Cloud AI is busy or offline. Showing ${verified.size} products recognized by on-device ML (0 cloud quota)."
            } else {
                "Server AI cloud sedang padat/offline. Menampilkan ${verified.size} produk yang dikenali oleh ML lokal di perangkat (0 kuota cloud)."
            },
            duplicateMergedCount = 0,
            skippedObscuredCount = 0,
            onDeviceMatchedCount = verified.size,
            llmCallsMade = 0,
            modelUsed = "on-device-ml-offline",
            detectorBoxesFound = hybridPass?.detectorBoxes?.size ?: verified.size,
            detectedCurrency = resolvedCurrency
        )
    }

    /**
     * Step 1.1: Adaptive Thinking Router.
     * Uses fast LOW thinking on normal shelves, and automatically upgrades to MEDIUM thinking + 24,576
     * output tokens when on-device ML detects a dense multi-row shelf (>= 14 boxes or >= 18 OCR hints).
     */
    internal fun shouldUseDeepThinking(
        detectorBoxCount: Int,
        ocrProductHintCount: Int
    ): Boolean = detectorBoxCount >= DENSE_SHELF_DETECTOR_BOX_THRESHOLD ||
        ocrProductHintCount >= DENSE_SHELF_OCR_HINT_THRESHOLD

    /**
     * Step 1.3: Cross-verifies LLM outputs against full-resolution 1920px on-device ML Kit OCR:
     * 1. Upgrades estimated AI prices when a crisp Rp tag sits directly beneath the product box.
     * 2. Auto-corrects obvious 10x / 100x zero-drop price mistakes (e.g. Rp 690 or Rp 69.000 vs centered
     *    1920px OCR tag Rp 6.900), and flags non-zero-drop >35% contradictions honestly as LOW confidence.
     * 3. Auto-aligns clear pack-size contradictions (>35% difference from explicit OCR ml/g text inside
     *    the exact same box) and recalibrates BPOM nutrition so unit prices & sugar/protein stay accurate!
     */
    internal fun crossVerifyProductsWithLocalOcr(
        products: List<RawShelfProduct>,
        ocrHints: ShelfOcrHints,
        cloudProfiles: List<IndonesianProductCatalog.NutritionProfile> = emptyList()
    ): List<RawShelfProduct> {
        if (products.isEmpty() || ocrHints.isEmpty) return products
        val priceUpgraded = reconcilePricesWithLocalOcr(products, ocrHints)
        return priceUpgraded.map { p ->
            var updated = p
            val alignedOcrPrice = OnDeviceHybridShelfRecognizer.findAlignedPriceBelowBox(p.box2d, ocrHints.priceHints)
            if (!p.isPriceEstimated && alignedOcrPrice != null && p.priceIdr > 0.0) {
                val ocrVal = alignedOcrPrice.first
                val ratio = p.priceIdr / ocrVal
                val isTenXZeroMistake = abs(ratio - 10.0) <= 0.15 || abs(ratio - 0.1) <= 0.015 ||
                    abs(ratio - 100.0) <= 1.5 || abs(ratio - 0.01) <= 0.0015
                val ratioDiff = abs(p.priceIdr - ocrVal) / max(p.priceIdr, ocrVal)
                if (isTenXZeroMistake) {
                    // Unambiguous 10x/100x zero-drop/extra-zero typo -> snap directly to crisp 1920px OCR tag!
                    updated = updated.copy(
                        priceIdr = ocrVal,
                        priceEvidence = alignedOcrPrice.second,
                        isPriceEstimated = false
                    )
                } else if (ratioDiff > 0.35) {
                    updated = updated.copy(
                        confidence = DetectionConfidence.LOW,
                        isPriceEstimated = true
                    )
                }
            }

            if (ocrHints.productHints.isNotEmpty() && p.netContentUnit != NetUnit.PCS) {
                val boxOcrText = ocrHints.productHints.filter { h ->
                    val cy = (h.box2d.safeYmin + h.box2d.safeYmax) / 2
                    val cx = (h.box2d.safeXmin + h.box2d.safeXmax) / 2
                    cy in p.box2d.safeYmin..p.box2d.safeYmax && cx in p.box2d.safeXmin..p.box2d.safeXmax
                }.joinToString(" ") { it.text }
                val ocrNet = OnDeviceHybridShelfRecognizer.parseNetContentFromOcr(boxOcrText)
                if (ocrNet != null && ocrNet.second == p.netContentUnit && p.netContentValue > 0.0) {
                    val sizeDiffRatio = abs(p.netContentValue - ocrNet.first) / max(p.netContentValue, ocrNet.first)
                    if (sizeDiffRatio > 0.35) {
                        // Crisp 1920px OCR directly inside the box contradicts LLM pack size -> align net size
                        // and recalibrate BPOM nutrition so Rp/100ml and sugar/pack are accurate!
                        val cleanSize = if (ocrNet.first % 1.0 == 0.0) ocrNet.first.toInt().toString() else ocrNet.first.toString()
                        val sizePattern = Regex("""\b\d+(?:[.,]\d+)?\s*(?:fl\s*\.?\s*oz|oz|lbs?|ml|l|liter|g|gr|gram|kg|lembar|lbr|sheets?|rolls?)\b""", RegexOption.IGNORE_CASE)
                        val alignedName = if (sizePattern.containsMatchIn(updated.name)) {
                            sizePattern.replaceFirst(updated.name, "${cleanSize}${ocrNet.second.symbol}")
                        } else {
                            updated.name
                        }
                        val snapped = updated.copy(
                            name = alignedName,
                            netContentValue = ocrNet.first,
                            confidence = DetectionConfidence.LOW
                        )
                        updated = if (snapped.category.supportsNutrition) {
                            IndonesianProductCatalog.calibrate(snapped, cloudProfiles)
                        } else {
                            snapped
                        }
                    } else if (sizeDiffRatio > 0.25) {
                        updated = updated.copy(confidence = DetectionConfidence.LOW)
                    }
                }
            }
            updated
        }
    }

    /**
     * Upgrades estimated AI prices to verified prices whenever full-resolution 1920px ML Kit OCR
     * clearly read an aligned Rp shelf tag directly beneath the product's bounding box.
     */
    internal fun reconcilePricesWithLocalOcr(
        products: List<RawShelfProduct>,
        ocrHints: ShelfOcrHints
    ): List<RawShelfProduct> {
        if (products.isEmpty() || ocrHints.priceHints.isEmpty()) return products
        return products.map { p ->
            if (!p.isPriceEstimated) {
                p
            } else {
                val aligned = OnDeviceHybridShelfRecognizer.findAlignedPriceBelowBox(p.box2d, ocrHints.priceHints)
                if (aligned != null) {
                    p.copy(
                        priceIdr = aligned.first,
                        priceEvidence = aligned.second,
                        isPriceEstimated = false
                    )
                } else {
                    p
                }
            }
        }
    }

    /**
     * Computes a focused 2x-zoom crop region around spatially concentrated uncovered items (e.g. only
     * bottom row or right edge) so the rescue sweep sees full 1920px optical sharpness on small packs.
     * When uncovered targets span > 68% of the shelf, checks if >= 65% concentrate in a single half-shelf
     * band (top, bottom, left, or right) and zooms into that dense half; otherwise returns null for full sweep.
     */
    internal fun computeFocusedRescueCrop(
        uncoveredOcrHints: List<OcrTextHint>,
        uncoveredDetectorBoxes: List<BoundingBox>,
        uncoveredPriceTags: List<OcrTextHint> = emptyList()
    ): BoundingBox? {
        val priceAboveBoxes = uncoveredPriceTags.map { tag ->
            val b = tag.box2d
            BoundingBox(
                ymin = (b.safeYmin - 220).coerceAtLeast(0),
                xmin = (b.safeXmin - 45).coerceAtLeast(0),
                ymax = b.safeYmax,
                xmax = (b.safeXmax + 45).coerceAtMost(1000)
            )
        }
        val boxes = uncoveredOcrHints.map { it.box2d } + uncoveredDetectorBoxes + priceAboveBoxes
        if (boxes.isEmpty()) return null
        val minY = (boxes.minOf { it.safeYmin } - 90).coerceIn(0, 920)
        val minX = (boxes.minOf { it.safeXmin } - 70).coerceIn(0, 920)
        val maxY = (boxes.maxOf { it.safeYmax } + 110).coerceIn(minY + 180, 1000)
        val maxX = (boxes.maxOf { it.safeXmax } + 70).coerceIn(minX + 180, 1000)
        val areaFraction = ((maxY - minY) / 1000.0) * ((maxX - minX) / 1000.0)
        if (areaFraction in 0.06..0.68) return BoundingBox(minY, minX, maxY, maxX)

        // Wide spread (> 68%): if >= 3 targets exist and >= 65% sit in one half-shelf, zoom into that half!
        if (boxes.size >= 3) {
            val centers = boxes.map { b -> ((b.safeYmin + b.safeYmax) / 2) to ((b.safeXmin + b.safeXmax) / 2) }
            val topRatio = centers.count { it.first < 520 }.toDouble() / centers.size
            val bottomRatio = centers.count { it.first >= 480 }.toDouble() / centers.size
            val leftRatio = centers.count { it.second < 520 }.toDouble() / centers.size
            val rightRatio = centers.count { it.second >= 480 }.toDouble() / centers.size
            val best = listOf(
                topRatio to BoundingBox(0, 0, 560, 1000),
                bottomRatio to BoundingBox(440, 0, 1000, 1000),
                leftRatio to BoundingBox(0, 0, 1000, 560),
                rightRatio to BoundingBox(0, 440, 1000, 1000)
            ).maxBy { it.first }
            if (best.first >= 0.65) return best.second
        }
        return null
    }

    private suspend fun identifyUnknownCropsCollageBatch(
        fullBitmap: Bitmap,
        unknownRegions: List<BoundingBox>,
        ocrHints: ShelfOcrHints,
        cloudProfiles: List<IndonesianProductCatalog.NutritionProfile>,
        language: AppLanguage = AppLanguage.EN,
        resolvedCurrency: RetailCurrency = RetailCurrency.IDR,
        onStageText: (String) -> Unit
    ): Pair<List<RawShelfProduct>, String> {
        val isEn = language == AppLanguage.EN
        val collage = ImageUtils.buildUnknownCropsCollage(fullBitmap, unknownRegions)
        try {
            val slotSummary = unknownRegions.take(6).mapIndexed { idx, region ->
                val textInBox = ocrHints.productHints.filter { h ->
                    val cy = (h.box2d.safeYmin + h.box2d.safeYmax) / 2
                    val cx = (h.box2d.safeXmin + h.box2d.safeXmax) / 2
                    cy in (region.safeYmin - 20)..(region.safeYmax + 20) &&
                        cx in (region.safeXmin - 20)..(region.safeXmax + 20)
                }.joinToString(" ") { it.text }.take(50)
                val priceTag = OnDeviceHybridShelfRecognizer.findAlignedPriceBelowBox(region, ocrHints.priceHints)?.second
                val priceInfo = if (priceTag != null) " | OCR Price Tag: $priceTag" else ""
                "- SLOT #${idx + 1} (required id: slot_${idx + 1}): ${textInBox.ifBlank { "(read directly from crop)" }}$priceInfo"
            }.joinToString("\n")

            val insightLang = if (isEn) "English" else "Bahasa Indonesia"
            val prompt = """
                Identify ${collage.slotOriginalBoxes.size} numbered product crops (SLOT #1 through SLOT #${collage.slotOriginalBoxes.size}) in this collage (Currency: ${resolvedCurrency.code} ${resolvedCurrency.symbol}).
                $slotSummary
                Mandatory Rules:
                1. Return 1 product entry per slot with exact 'id' values 'slot_1', 'slot_2', etc.
                2. Fill brand, full name + variant + size, product_category ('food_beverage'/'non_food'), net content (metric or imperial), whole-pack nutrition, and collage box_2d.
                3. If an OCR Price Tag is given above, copy it verbatim into 'price_evidence' and set 'is_price_estimated': false.
                4. Write 'short_insight' (<= 4 words in $insightLang) or null. Return JSON matching the schema.
            """.trimIndent()

            val input = content {
                image(collage.bitmap)
                text(prompt)
            }
            val execution = executeShelfScanWithFallback(
                onStatus = onStageText,
                externalSpec = ExternalVisionSpec(
                    bitmap = collage.bitmap,
                    promptText = prompt + buildOpenAiJsonContractSuffix(),
                    maxTokens = 4_096,
                    parseJson = { raw ->
                        if (raw.isBlank()) throw IOException("Respons kosong untuk kolase produk baru.")
                        raw
                    }
                )
            ) { model ->
                val raw = generateJsonRecoveringStopped(model, input)
                if (raw.isBlank()) throw IOException("Respons kosong untuk kolase produk baru.")
                raw
            }
            val parsed = parseRawProductsFromJson(execution.value, idPrefix = "")
            val remapped = parsed.rawProducts.mapIndexed { idx, item ->
                val slotById = Regex("slot_(\\d+)", RegexOption.IGNORE_CASE)
                    .find(item.id)
                    ?.groupValues?.get(1)?.toIntOrNull()?.minus(1)
                val slotByCenter = collage.slotCollageBounds.indexOfFirst { sb ->
                    val cy = (item.box2d.safeYmin + item.box2d.safeYmax) / 2
                    val cx = (item.box2d.safeXmin + item.box2d.safeXmax) / 2
                    cy in sb.safeYmin..sb.safeYmax && cx in sb.safeXmin..sb.safeXmax
                }.takeIf { it >= 0 }
                val resolvedSlot = (slotById ?: slotByCenter ?: idx)
                    .coerceIn(0, collage.slotOriginalBoxes.lastIndex)
                val originalBox = collage.slotOriginalBoxes[resolvedSlot]
                item.copy(
                    id = "hybrid_${resolvedSlot + 1}_${System.currentTimeMillis() % 10000}",
                    box2d = originalBox
                )
            }
            val processed = ShelfProductPostProcessor.process(
                rawProducts = remapped,
                reportedSkippedObscured = 0,
                cloudProfiles = cloudProfiles
            ).products
            return processed to execution.modelLabel
        } finally {
            if (!collage.bitmap.isRecycled) collage.bitmap.recycle()
        }
    }

    suspend fun analyzeNutritionLabelImage(
        bitmap: Bitmap,
        productName: String
    ): ScannedNutritionLabel {
        val optimized = ImageUtils.compressForTransport(bitmap)
        val prompt = """
            Kamu adalah pembaca OCR label Informasi Nilai Gizi (BPOM Indonesia) yang sangat teliti.
            Baca tabel Informasi Nilai Gizi dan daftar Komposisi (jika terlihat) dari foto kemasan produk "$productName".

            ATURAN KETAT:
            1. Jika TIDAK ada tabel Informasi Nilai Gizi yang terbaca jelas pada foto ini, wajib set 'label_readable': false dan JANGAN mengarang angka.
            2. Baca angka PERSIS seperti yang tertulis per 1 sajian ('Takaran Saji'), lalu baca 'Sajian per Kemasan' ke 'servings_per_pack' (isi 1 jika kemasan sekali minum/makan).
            3. Untuk field yang tidak tercantum di tabel (mis. serat atau lemak jenuh), isi null.
            4. Salin daftar 'Komposisi' apa adanya dalam Bahasa Indonesia jika terlihat di foto, jika tidak terlihat isi null.
            5. Kembalikan JSON sesuai skema tanpa teks tambahan.
        """.trimIndent()

        val input = content {
            image(optimized)
            text(prompt)
        }

        val jsonText = try {
            runWithModelChain(
                models = listOf(labelHeliumModel, labelHydrogenModel, labelFallbackLiteModel)
            ) { model ->
                val response = model.generateContent(input)
                response.text.orEmpty()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Zero-quota on-device ML Kit OCR fallback when Gemini is overloaded/offline
            val offlineResult = OnDeviceShelfMlAnalyzer.scanNutritionLabelOnDevice(bitmap)
            if (offlineResult != null) {
                Log.d(TAG, "Recovered nutrition label via on-device ML Kit OCR fallback")
                return offlineResult
            }
            throw e
        }

        if (jsonText.isBlank()) {
            throw IllegalStateException("Gagal membaca foto tabel gizi. Pastikan pencahayaan cukup terang dan teks tidak buram.")
        }

        val root = JSONObject(extractJsonObject(jsonText))
        if (!root.optBoolean("label_readable", false)) {
            throw IllegalStateException("Tabel Informasi Nilai Gizi tidak terbaca jelas di foto. Arahkan kamera lebih dekat dan fokus ke tabel gizi di belakang kemasan.")
        }

        val servings = root.optDouble("servings_per_pack", 1.0).let {
            if (it.isFinite() && it > 0.0) it.coerceIn(0.5, 50.0) else 1.0
        }
        fun scale1(key: String): Double? {
            if (!root.has(key) || root.isNull(key)) return null
            val v = root.optDouble(key, Double.NaN)
            if (!v.isFinite() || v < 0.0) return null
            return ((v * servings) * 10.0).roundToInt() / 10.0
        }
        fun scale0(key: String): Double? {
            if (!root.has(key) || root.isNull(key)) return null
            val v = root.optDouble(key, Double.NaN)
            if (!v.isFinite() || v < 0.0) return null
            return (v * servings).roundToInt().toDouble()
        }

        val sugarPack = scale1("sugar_g_per_serving") ?: 0.0
        val proteinPack = scale1("protein_g_per_serving") ?: 0.0
        val kcalPack = scale0("calories_per_serving") ?: 0.0

        val servingSizeText = if (root.isNull("serving_size_text")) null
            else root.optString("serving_size_text").trim().takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
        val ingredientsText = if (root.isNull("ingredients_text")) null
            else root.optString("ingredients_text").trim().takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }?.take(1200)

        return ScannedNutritionLabel(
            sugarGPerPack = sugarPack,
            proteinGPerPack = proteinPack,
            caloriesKcalPerPack = kcalPack,
            details = NutritionDetails(
                fatGPerPack = scale1("fat_g_per_serving"),
                saturatedFatGPerPack = scale1("saturated_fat_g_per_serving"),
                carbsGPerPack = scale1("carbs_g_per_serving"),
                sodiumMgPerPack = scale0("sodium_mg_per_serving"),
                fiberGPerPack = scale1("fiber_g_per_serving"),
                servingSizeText = servingSizeText,
                servingsPerPack = ((servings * 10.0).roundToInt() / 10.0),
                ingredientsText = ingredientsText,
                sourceNote = "Diverifikasi langsung dari foto tabel Informasi Nilai Gizi kemasan"
            )
        )
    }

    internal data class ParsedRawShelf(
        val rawProducts: List<RawShelfProduct>,
        val summary: String,
        val reportedSkipped: Int
    )

    internal fun parseRawProductsFromJson(
        jsonString: String,
        idPrefix: String = ""
    ): ParsedRawShelf {
        Log.d(TAG, "Gemini JSON response (${jsonString.length} chars)")
        val cleaned = extractJsonObject(jsonString)
        val root = try {
            JSONObject(cleaned)
        } catch (e: JSONException) {
            val repaired = repairTruncatedShelfJson(cleaned)
                ?: throw e
            Log.w(TAG, "Recovered truncated shelf JSON (${cleaned.length} -> ${repaired.length} chars)")
            JSONObject(repaired)
        }
        val rawSummary = root.optString("shelf_summary", "").trim()
        val reportedSkipped = root.optInt("skipped_obscured_count", 0).coerceAtLeast(0)

        val arr = root.optJSONArray("products")
        if (arr == null || arr.length() == 0) {
            return ParsedRawShelf(
                rawProducts = emptyList(),
                summary = rawSummary,
                reportedSkipped = reportedSkipped
            )
        }

        val rawItems = mutableListOf<RawShelfProduct>()
        val seenIds = mutableSetOf<String>()

        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val fallbackId = if (idPrefix.isNotBlank()) "${idPrefix}${i + 1}" else "prod_${i + 1}"
            val rawId = obj.optString("id").trim().ifBlank { fallbackId }.let {
                if (idPrefix.isNotBlank() && !it.startsWith(idPrefix)) "${idPrefix}$it" else it
            }
            val uniqueId = deduplicateId(rawId, seenIds)
            val brand = obj.optString("brand").trim()
            val name = obj.optString("name").trim().ifBlank { "Produk ${i + 1}" }

            val rawPrice = if (obj.isNull("price_idr")) 0.0 else obj.optDouble("price_idr", 0.0)
            val validPrice = rawPrice.isFinite() && rawPrice > 0.0
            val priceEvidence = if (obj.isNull("price_evidence")) {
                null
            } else {
                obj.optString("price_evidence").trim().takeIf {
                    it.isNotBlank() && !it.equals("null", ignoreCase = true)
                }
            }
            val isPriceEstimated = obj.optBoolean("is_price_estimated", !validPrice) || !validPrice
            val safePrice = if (validPrice) rawPrice else 10000.0

            val rawUnitStr = obj.optString("net_content_unit", "ml").trim().lowercase()
            val netUnit = NetUnit.fromRaw(rawUnitStr)
            val rawNetValue = obj.optDouble("net_content_value", 250.0).let {
                if (it.isFinite() && it > 0.0) it else 250.0
            }
            val netValue = when {
                (rawUnitStr == "l" || rawUnitStr == "liter") && rawNetValue < 25.0 -> rawNetValue * 1000.0
                rawUnitStr == "kg" && rawNetValue < 25.0 -> rawNetValue * 1000.0
                else -> rawNetValue
            }

            val promoSeen = if (obj.isNull("promo_label_seen")) {
                null
            } else {
                obj.optString("promo_label_seen").trim().takeIf {
                    it.isNotBlank() && !it.equals("null", ignoreCase = true)
                }
            }

            val facingCount = obj.optInt("facing_count", 1).coerceIn(1, 50)
            val confidence = DetectionConfidence.fromRaw(obj.optString("visibility_confidence", "high"))
            val category = ProductCategory.fromRaw(obj.optString("product_category", "food_beverage"))

            val sugar = obj.optDouble("sugar_g_per_pack", 0.0).let {
                if (it.isFinite()) it.coerceAtLeast(0.0) else 0.0
            }
            val protein = obj.optDouble("protein_g_per_pack", 0.0).let {
                if (it.isFinite()) it.coerceAtLeast(0.0) else 0.0
            }
            val calories = obj.optDouble("calories_kcal_per_pack", 0.0).let {
                if (it.isFinite()) it.coerceAtLeast(0.0) else 0.0
            }
            val defaultEst = category.supportsNutrition
            val isNutritionEstimated = if (obj.has("is_nutrition_estimated") && !obj.isNull("is_nutrition_estimated")) {
                obj.optBoolean("is_nutrition_estimated", defaultEst)
            } else {
                defaultEst
            }

            val boxArr = obj.optJSONArray("box_2d")
            val box = if (boxArr != null && boxArr.length() >= 4) {
                val rawY1 = boxArr.optDouble(0, 100.0)
                val rawX1 = boxArr.optDouble(1, 100.0)
                val rawY2 = boxArr.optDouble(2, 400.0)
                val rawX2 = boxArr.optDouble(3, 400.0)
                val maxCoord = maxOf(rawY1, rawX1, rawY2, rawX2)
                val scale = if (maxCoord in 0.001..1.0) 1000.0 else 1.0
                val y1 = (rawY1 * scale).roundToInt().coerceIn(0, 1000)
                val x1 = (rawX1 * scale).roundToInt().coerceIn(0, 1000)
                val y2 = (rawY2 * scale).roundToInt().coerceIn(0, 1000)
                val x2 = (rawX2 * scale).roundToInt().coerceIn(0, 1000)
                BoundingBox(
                    ymin = minOf(y1, y2),
                    xmin = minOf(x1, x2),
                    ymax = maxOf(y1, y2),
                    xmax = maxOf(x1, x2)
                )
            } else {
                val col = i % 3
                val row = i / 3
                BoundingBox(
                    ymin = (100 + row * 300).coerceAtMost(700),
                    xmin = (80 + col * 300).coerceAtMost(700),
                    ymax = (380 + row * 300).coerceAtMost(950),
                    xmax = (340 + col * 300).coerceAtMost(950)
                )
            }

            val shortInsight = obj.optString("short_insight").trim().ifBlank {
                when {
                    category == ProductCategory.NON_FOOD -> "Produk non-makanan; cek harga per unit."
                    sugar == 0.0 -> "Tanpa gula tambahan."
                    else -> "Perbandingan harga & gizi dihitung otomatis."
                }
            }

            rawItems.add(
                RawShelfProduct(
                    id = uniqueId,
                    name = name,
                    priceIdr = safePrice,
                    isPriceEstimated = isPriceEstimated,
                    netContentValue = netValue,
                    netContentUnit = netUnit,
                    promoLabelSeen = promoSeen,
                    sugarGPerPack = sugar,
                    proteinGPerPack = protein,
                    caloriesKcalPerPack = calories,
                    isNutritionEstimated = isNutritionEstimated,
                    box2d = box,
                    shortInsight = shortInsight,
                    brand = brand,
                    priceEvidence = priceEvidence,
                    facingCount = facingCount,
                    confidence = confidence,
                    category = category
                )
            )
        }

        return ParsedRawShelf(
            rawProducts = rawItems,
            summary = rawSummary,
            reportedSkipped = reportedSkipped
        )
    }

    internal fun parseResponse(
        jsonString: String,
        cloudProfiles: List<IndonesianProductCatalog.NutritionProfile> = emptyList()
    ): GeminiShelfResponse {
        val parsed = parseRawProductsFromJson(jsonString)
        if (parsed.rawProducts.isEmpty()) {
            val emptySummary = parsed.summary.ifBlank {
                "Tidak ada produk kemasan yang terdeteksi secara jelas pada foto ini."
            }
            return GeminiShelfResponse(
                products = emptyList(),
                shelfSummary = emptySummary,
                duplicateMergedCount = 0,
                skippedObscuredCount = parsed.reportedSkipped
            )
        }

        // Run deterministic anti-hallucination, OCR price verification, BPOM nutrition calibration,
        // and duplicate-facing deduplication before returning to ViewModel.
        val processed = ShelfProductPostProcessor.process(
            rawProducts = parsed.rawProducts,
            reportedSkippedObscured = parsed.reportedSkipped,
            cloudProfiles = cloudProfiles
        )

        val finalSummary = parsed.summary.ifBlank {
            "Terdeteksi ${processed.products.size} produk unik di rak."
        }

        Log.d(
            TAG,
            "Post-processed shelf: raw=${parsed.rawProducts.size}, unique=${processed.products.size}, mergedDuplicates=${processed.duplicateMergedCount}, skippedObscured=${processed.skippedObscuredCount}"
        )

        return GeminiShelfResponse(
            products = processed.products,
            shelfSummary = finalSummary,
            duplicateMergedCount = processed.duplicateMergedCount,
            skippedObscuredCount = processed.skippedObscuredCount
        )
    }

    internal fun extractPartialTextFromStoppedResponse(e: ResponseStoppedException): String {
        val direct = runCatching { e.response.text }.getOrNull().orEmpty()
        if (direct.isNotBlank()) return direct
        return e.response.candidates
            .firstOrNull()
            ?.content
            ?.parts
            ?.filterIsInstance<TextPart>()
            ?.filterNot { it.isThought }
            ?.joinToString("") { it.text }
            .orEmpty()
    }

    private suspend fun generateJsonRecoveringStopped(
        model: GenerativeModel,
        input: Content
    ): String {
        return try {
            model.generateContent(input).text.orEmpty()
        } catch (e: ResponseStoppedException) {
            val partial = extractPartialTextFromStoppedResponse(e)
            val repaired = repairTruncatedShelfJson(extractJsonObject(partial))
            if (repaired != null) {
                Log.w(
                    TAG,
                    "Recovered partial shelf JSON from ResponseStoppedException (${partial.length} -> ${repaired.length} chars)"
                )
                repaired
            } else {
                throw e
            }
        }
    }

    /**
     * Identifies on-device ML Kit OCR packaging text regions that do not overlap any already-detected
     * product box (and are not merely adjacent identical facings of a multi-facing SKU), clustered by
     * package proximity so multi-line labels on one missed item count once.
     */
    internal fun findUncoveredOcrProductClusters(
        ocrHints: ShelfOcrHints,
        detectedProducts: List<RawShelfProduct>
    ): List<OcrTextHint> {
        if (ocrHints.productHints.isEmpty() || detectedProducts.isEmpty()) return emptyList()
        val wordRegex = Regex("""[a-zA-Z]{3,}""")
        val ignoredBannerWords = setOf(
            "promo", "diskon", "hemat", "baru", "new", "gratis", "free", "beli",
            "harga", "spesial", "special", "murah", "netto", "isi", "rasa", "variant"
        )

        val uncoveredRaw = ocrHints.productHints.filter { hint ->
            val hBox = hint.box2d
            val hCy = (hBox.safeYmin + hBox.safeYmax) / 2
            val hCx = (hBox.safeXmin + hBox.safeXmax) / 2
            val hArea = ((hBox.safeXmax - hBox.safeXmin) * (hBox.safeYmax - hBox.safeYmin)).coerceAtLeast(1)

            val hintWords = wordRegex.findAll(hint.text.lowercase())
                .map { it.value }
                .filterNot { it in ignoredBannerWords }
                .toSet()
            if (hintWords.isEmpty()) return@filter false

            val coveredSpatially = detectedProducts.any { p ->
                val b = p.box2d
                val insideExpanded = hCy in (b.safeYmin - 24)..(b.safeYmax + 24) &&
                    hCx in (b.safeXmin - 24)..(b.safeXmax + 24)
                if (insideExpanded) return@any true

                val interW = (min(hBox.safeXmax, b.safeXmax) - max(hBox.safeXmin, b.safeXmin)).coerceAtLeast(0)
                val interH = (min(hBox.safeYmax, b.safeYmax) - max(hBox.safeYmin, b.safeYmin)).coerceAtLeast(0)
                val overlapOverHint = (interW * interH).toDouble() / hArea.toDouble()
                overlapOverHint >= 0.35
            }
            if (coveredSpatially) return@filter false

            // Ignore OCR text coming from adjacent identical facings of a multi-facing SKU on the same shelf row
            val coveredByMultiFacingSpan = detectedProducts.any { p ->
                if (p.facingCount <= 1) return@any false
                val b = p.box2d
                val pH = (b.safeYmax - b.safeYmin).coerceAtLeast(1)
                val pW = (b.safeXmax - b.safeXmin).coerceAtLeast(1)
                val sameRow = hCy in (b.safeYmin - pH / 4)..(b.safeYmax + pH / 4)
                if (!sameRow) return@any false
                val pCx = (b.safeXmin + b.safeXmax) / 2
                val maxSpanDx = ((p.facingCount + 0.6) * pW).roundToInt()
                if (abs(hCx - pCx) > maxSpanDx) return@any false

                val skuTokens = wordRegex.findAll("${p.brand} ${p.name}".lowercase())
                    .map { it.value }
                    .toSet()
                hintWords.all { hw -> skuTokens.any { st -> st == hw || st.contains(hw) || hw.contains(st) } }
            }
            !coveredByMultiFacingSpan
        }

        if (uncoveredRaw.isEmpty()) return emptyList()

        // Cluster nearby text lines belonging to the same physical package
        val representatives = mutableListOf<OcrTextHint>()
        for (candidate in uncoveredRaw) {
            val cy = (candidate.box2d.safeYmin + candidate.box2d.safeYmax) / 2
            val cx = (candidate.box2d.safeXmin + candidate.box2d.safeXmax) / 2
            val nearExisting = representatives.any { rep ->
                val rCy = (rep.box2d.safeYmin + rep.box2d.safeYmax) / 2
                val rCx = (rep.box2d.safeXmin + rep.box2d.safeXmax) / 2
                abs(cx - rCx) <= 115 && abs(cy - rCy) <= 135
            }
            if (!nearExisting) {
                representatives.add(candidate)
            }
        }
        return representatives
    }

    /**
     * Identifies every real IDR shelf price tag (`Rp X.XXX`) that has NO detected product sitting
     * directly above it (catches stylized/curved brand logos that OCR could not read as text!).
     */
    internal fun findUncoveredPriceTagHints(
        ocrHints: ShelfOcrHints,
        detectedProducts: List<RawShelfProduct>
    ): List<OcrTextHint> {
        if (ocrHints.priceHints.isEmpty() || detectedProducts.isEmpty()) return emptyList()
        return ocrHints.priceHints.filter { hint ->
            if (!com.example.data.ml.OnDeviceShelfDetector.hasValidIdrPriceText(hint.text)) return@filter false
            val pb = hint.box2d
            val pCx = (pb.safeXmin + pb.safeXmax) / 2
            val pW = (pb.safeXmax - pb.safeXmin).coerceAtLeast(45)
            detectedProducts.none { prod ->
                val b = prod.box2d
                val bCx = (b.safeXmin + b.safeXmax) / 2
                val bW = (b.safeXmax - b.safeXmin).coerceAtLeast(40)
                val dy = pb.safeYmin - b.safeYmax
                val directlyAbove = dy in -40..185 && abs(bCx - pCx) <= max(bW * 0.9, pW * 1.15)
                if (directlyAbove) return@none true
                // Allow modest multi-facing span ONLY when tag price matches the product's price closely
                if (prod.facingCount > 1 && dy in -40..185) {
                    val span = (prod.facingCount.coerceAtMost(3) * bW)
                    val tagPrice = OnDeviceHybridShelfRecognizer.findAlignedPriceBelowBox(
                        BoundingBox((pb.safeYmin - 120).coerceAtLeast(0), pb.safeXmin, pb.safeYmin, pb.safeXmax),
                        listOf(hint)
                    )?.first
                    if (abs(bCx - pCx) <= span && tagPrice != null && abs(tagPrice - prod.priceIdr) <= 100.0) {
                        return@none true
                    }
                }
                false
            }
        }
    }

    internal fun shouldTriggerLowRecallRescue(
        baseResponse: GeminiShelfResponse,
        usedFallback: Boolean,
        uncoveredOcrClusterCount: Int = 0,
        uncoveredPriceTagCount: Int = 0
    ): Boolean {
        val count = baseResponse.products.size
        if (count == 0) return false
        if (uncoveredPriceTagCount >= 1) return true
        if (baseResponse.skippedObscuredCount >= 2) return true
        if (usedFallback && count <= FALLBACK_LOW_RECALL_RESCUE_THRESHOLD) return true
        if (uncoveredOcrClusterCount >= 1) return true
        return false
    }

    internal fun mergeRescueProducts(
        baseResponse: GeminiShelfResponse,
        rescueJson: String,
        cloudProfiles: List<IndonesianProductCatalog.NutritionProfile> = emptyList()
    ): GeminiShelfResponse {
        val rescueParsed = parseRawProductsFromJson(rescueJson, idPrefix = "rescue_")
        if (rescueParsed.rawProducts.isEmpty()) return baseResponse

        val combinedRaw = baseResponse.products + rescueParsed.rawProducts
        val processed = ShelfProductPostProcessor.process(
            rawProducts = combinedRaw,
            reportedSkippedObscured = 0,
            cloudProfiles = cloudProfiles
        )

        val mergedList = processed.products
        if (mergedList.size <= baseResponse.products.size) {
            return baseResponse
        }

        val newlyAddedCount = (mergedList.size - baseResponse.products.size).coerceAtLeast(0)
        val remainingSkipped = (baseResponse.skippedObscuredCount - newlyAddedCount).coerceAtLeast(0)

        val updatedSummary = rescueParsed.summary
            .takeIf { it.isNotBlank() && mergedList.size > baseResponse.products.size }
            ?: "Terdeteksi ${mergedList.size} produk unik di rak setelah pemindaian menyeluruh."

        Log.d(
            TAG,
            "Gap-fill rescue expanded shelf: ${baseResponse.products.size} -> ${mergedList.size} unique products (+$newlyAddedCount)"
        )

        return GeminiShelfResponse(
            products = mergedList,
            shelfSummary = updatedSummary,
            duplicateMergedCount = baseResponse.duplicateMergedCount + processed.duplicateMergedCount,
            skippedObscuredCount = remainingSkipped
        )
    }

    internal fun findUncoveredDetectorRegions(
        detectorRegions: List<DetectedShelfRegion>,
        detectedProducts: List<RawShelfProduct>,
        ocrHints: ShelfOcrHints = ShelfOcrHints()
    ): List<DetectedShelfRegion> {
        if (detectorRegions.isEmpty() || detectedProducts.isEmpty()) return emptyList()
        val wordRegex = Regex("""[a-zA-Z]{3,}""")
        return detectorRegions.filter { region ->
            val rb = region.box2d
            val rCy = (rb.safeYmin + rb.safeYmax) / 2
            val rCx = (rb.safeXmin + rb.safeXmax) / 2
            val regionOcrTokens = ocrHints.productHints.filter { h ->
                val hCy = (h.box2d.safeYmin + h.box2d.safeYmax) / 2
                val hCx = (h.box2d.safeXmin + h.box2d.safeXmax) / 2
                hCy in rb.safeYmin..rb.safeYmax && hCx in rb.safeXmin..rb.safeXmax
            }.flatMap { wordRegex.findAll(it.text.lowercase()).map { m -> m.value }.toList() }.toSet()

            detectedProducts.none { p ->
                val pb = p.box2d
                val pW = (pb.safeXmax - pb.safeXmin).coerceAtLeast(1)
                val pH = (pb.safeYmax - pb.safeYmin).coerceAtLeast(1)
                val inBox = rCy in (pb.safeYmin - 20)..(pb.safeYmax + 20) &&
                    rCx in (pb.safeXmin - 20)..(pb.safeXmax + 20)
                if (inBox) return@none true
                // Conservative multi-facing horizontal span (capped at 3 facings) AND never skip
                // if the detector box clearly contains OCR tokens of a different brand/variant!
                if (p.facingCount > 1) {
                    val sameRow = rCy in (pb.safeYmin - pH / 4)..(pb.safeYmax + pH / 4)
                    val pCx = (pb.safeXmin + pb.safeXmax) / 2
                    val maxSpan = ((p.facingCount.coerceAtMost(3) * 0.75 + 0.5) * pW).roundToInt()
                    if (sameRow && abs(rCx - pCx) <= maxSpan) {
                        val skuTokens = wordRegex.findAll("${p.brand} ${p.name}".lowercase()).map { it.value }.toSet()
                        val ocrContradicts = regionOcrTokens.isNotEmpty() && regionOcrTokens.none { it in skuTokens }
                        if (!ocrContradicts) return@none true
                    }
                }
                false
            }
        }
    }

    private suspend fun attemptLowRecallRescue(
        fullBitmap: Bitmap,
        transportBitmap: Bitmap,
        baseResponse: GeminiShelfResponse,
        useFallbackModel: Boolean,
        uncoveredOcrHints: List<OcrTextHint>,
        uncoveredPriceTags: List<OcrTextHint> = emptyList(),
        uncoveredDetectorBoxes: List<BoundingBox> = emptyList(),
        cloudProfiles: List<IndonesianProductCatalog.NutritionProfile>,
        language: AppLanguage = AppLanguage.EN,
        resolvedCurrency: RetailCurrency = RetailCurrency.IDR
    ): GeminiShelfResponse {
        val isEn = language == AppLanguage.EN
        val rescueModels = if (useFallbackModel) {
            // Primary Helium & Hydrogen already timed out or hit quota in this scan;
            // go straight to fallbackLiteModel to avoid stalling another 28s+28s before rescuing.
            listOf(fallbackLiteModel)
        } else {
            buildList {
                if (!isModelOnCooldown("gemini-helium")) add(heliumModel)
                if (!isModelOnCooldown("gemini-4-hydrogen")) add(hydrogenModel)
                add(fallbackLiteModel)
            }
        }
        val focusedCropRegion = computeFocusedRescueCrop(uncoveredOcrHints, uncoveredDetectorBoxes, uncoveredPriceTags)
        val (targetBitmap, actualCropBox) = if (focusedCropRegion != null) {
            val (cropped, clamped) = ImageUtils.cropNormalizedRegion(fullBitmap, focusedCropRegion, paddingFraction = 0.03f)
            val transportCrop = ImageUtils.compressForTransport(cropped)
            if (transportCrop !== cropped && !cropped.isRecycled) cropped.recycle()
            Log.i(TAG, "Using 2x optical-zoom rescue crop: [${clamped.ymin},${clamped.xmin},${clamped.ymax},${clamped.xmax}]")
            transportCrop to clamped
        } else {
            transportBitmap to null
        }

        try {
            val alreadyListed = baseResponse.products.joinToString("\n") { p ->
                "- ${p.brand.ifBlank { "-" }} | ${p.name} [box: ${p.box2d.ymin},${p.box2d.xmin},${p.box2d.ymax},${p.box2d.xmax}]"
            }
            val uncoveredSection = buildString {
                if (uncoveredPriceTags.isNotEmpty()) {
                    val tagCoords = uncoveredPriceTags.take(16).joinToString("\n") { h ->
                        "- Tag harga \"${h.text}\" di [${h.box2d.ymin},${h.box2d.xmin},${h.box2d.ymax},${h.box2d.xmax}] (PERIKSA PRODUK TEPAT DI ATAS TAG INI!)"
                    }
                    appendLine("\nTAG HARGA DI RAK YANG BELUM MEMILIKI PRODUK TERDETEKSI DI ATASNYA (PRIORITAS UTAMA):")
                    appendLine(tagCoords)
                }
                if (uncoveredOcrHints.isNotEmpty()) {
                    val coords = uncoveredOcrHints.take(16).joinToString("\n") { h ->
                        "- Teks \"${h.text}\" di koordinat [${h.box2d.ymin},${h.box2d.xmin},${h.box2d.ymax},${h.box2d.xmax}]"
                    }
                    appendLine("\nAREA KEMASAN YANG TERBACA OCR LOKAL TETAPI BELUM MASUK DAFTAR (WAJIB DIPERIKSA):")
                    appendLine(coords)
                }
                if (uncoveredDetectorBoxes.isNotEmpty()) {
                    val detCoords = uncoveredDetectorBoxes.take(14).joinToString("; ") { b ->
                        "[${b.ymin},${b.xmin},${b.ymax},${b.xmax}]"
                    }
                    appendLine("KOTAK DETEKTOR ML LOKAL YANG BELUM MEMILIKI PRODUK: $detCoords")
                }
            }
            val cropNotice = if (actualCropBox != null) {
                "THIS IMAGE IS AN AUTO-ZOOMED CROP OF THE MISSED SHELF REGION. Return box_2d [0..1000] relative to this cropped image.\n"
            } else {
                ""
            }
            val insightLang = if (isEn) "English" else "Bahasa Indonesia"
            val rescuePrompt = """
                TARGETED SHELF GAP-FILL SWEEP FOR MISSED UNIQUE PRODUCTS (Currency: ${resolvedCurrency.code} ${resolvedCurrency.symbol}).
                $cropNotice
                The initial sweep only captured ${baseResponse.products.size} unique SKUs:
                $alreadyListed
                $uncoveredSection
                TASK: Inspect every shelf gap NOT covered above, across top, middle, and bottom rows plus left/right edges.
                1. Extract ONLY clearly identifiable OTHER unique products whose brand/label is actually readable (different brand, variant, or size, both food_beverage and non_food).
                2. DO NOT repeat products whose brand + variant + size already match the list above, and NEVER guess/hallucinate obscured, blurry, or heavily cut-off items (count those in skipped_obscured_count instead).
                3. If a clearly identified product is only missing its price tag, include it with price_evidence: null and is_price_estimated: true.
                4. Write 'short_insight' (<= 4 words in $insightLang) or null. Return up to 30 additional products in JSON matching the schema.
            """.trimIndent()

            val rescueContent = content {
                image(targetBitmap)
                text(rescuePrompt)
            }

            var rescueJson = ""
            // Fast path: if primary fell back or Google flagship is on cooldown, try fast external Vision (Groq/OpenRouter/Mistral) first!
            if (useFallbackModel && providerConfig?.hasAnyExternalProvider() == true) {
                val extRescue = runCatching {
                    executeExternalVisionPool(
                        spec = ExternalVisionSpec(
                            bitmap = targetBitmap,
                            promptText = rescuePrompt + buildOpenAiJsonContractSuffix(),
                            maxTokens = 6_144,
                            parseJson = { it }
                        ),
                        onStatus = {}
                    )?.value.orEmpty()
                }.onFailure { err ->
                    if (err is CancellationException) throw err
                    Log.w(TAG, "External rescue attempt failed: ${err.message}")
                }.getOrDefault("")
                if (extRescue.isNotBlank()) {
                    rescueJson = extRescue
                }
            }
            if (rescueJson.isBlank()) {
                for (candidateModel in rescueModels) {
                    val attempt = runCatching {
                        withTimeout(RESCUE_TIMEOUT_MS) {
                            generateJsonRecoveringStopped(candidateModel, rescueContent)
                        }
                    }.onFailure { err ->
                        if (err is CancellationException) throw err
                        Log.w(TAG, "Rescue model attempt failed: ${err.message}")
                    }.getOrDefault("")
                    if (attempt.isNotBlank()) {
                        rescueJson = attempt
                        break
                    }
                }
            }
            if (rescueJson.isBlank()) return baseResponse

            if (actualCropBox == null) {
                return mergeRescueProducts(baseResponse, rescueJson, cloudProfiles)
            }
            val rescueParsed = parseRawProductsFromJson(rescueJson, idPrefix = "rescue_")
            if (rescueParsed.rawProducts.isEmpty()) return baseResponse
            val remapped = rescueParsed.rawProducts.map { item ->
                item.copy(box2d = ImageUtils.remapBoxToFullImage(item.box2d, actualCropBox))
            }
            val processed = ShelfProductPostProcessor.process(
                rawProducts = baseResponse.products + remapped,
                reportedSkippedObscured = 0,
                cloudProfiles = cloudProfiles
            )
            if (processed.products.size <= baseResponse.products.size) return baseResponse
            val addedCount = (processed.products.size - baseResponse.products.size).coerceAtLeast(0)
            Log.d(TAG, "2x-zoom rescue expanded shelf: ${baseResponse.products.size} -> ${processed.products.size} (+$addedCount)")
            return GeminiShelfResponse(
                products = processed.products,
                shelfSummary = rescueParsed.summary.takeIf { it.isNotBlank() }
                    ?: if (isEn) {
                        "Detected ${processed.products.size} unique products on the shelf after auto-zoom gap sweep."
                    } else {
                        "Terdeteksi ${processed.products.size} produk unik di rak setelah penyisiran zoom otomatis."
                    },
                duplicateMergedCount = baseResponse.duplicateMergedCount + processed.duplicateMergedCount,
                skippedObscuredCount = (baseResponse.skippedObscuredCount - addedCount).coerceAtLeast(0),
                detectedCurrency = resolvedCurrency
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Gap-fill rescue pass skipped (${e.javaClass.simpleName}): ${e.message}")
            return baseResponse
        } finally {
            if (targetBitmap !== transportBitmap && targetBitmap !== fullBitmap && !targetBitmap.isRecycled) {
                targetBitmap.recycle()
            }
        }
    }

    private fun extractJsonObject(raw: String): String {
        val trimmed = raw.trim().removePrefix("\uFEFF")
        val withoutFence = if (trimmed.startsWith("```")) {
            trimmed
                .removePrefix("```json")
                .removePrefix("```JSON")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
        } else {
            trimmed
        }
        val firstBrace = withoutFence.indexOf('{')
        val lastBrace = withoutFence.lastIndexOf('}')
        return if (firstBrace >= 0 && lastBrace > firstBrace) {
            withoutFence.substring(firstBrace, lastBrace + 1)
        } else {
            withoutFence
        }
    }

    private fun deduplicateId(rawId: String, seenIds: MutableSet<String>): String {
        if (seenIds.add(rawId)) return rawId
        var suffix = 2
        while (!seenIds.add("${rawId}_$suffix")) {
            suffix++
        }
        return "${rawId}_$suffix"
    }

    /**
     * Best-effort recovery when a dense shelf response gets cut off mid-object at the end of a stream.
     * Finds the last completely closed product item inside the "products" array and closes the JSON cleanly.
     */
    internal fun repairTruncatedShelfJson(raw: String): String? {
        val productsIdx = raw.indexOf("\"products\"")
        if (productsIdx < 0) return null
        val arrayStart = raw.indexOf('[', productsIdx)
        if (arrayStart < 0) return null

        var inString = false
        var escaped = false
        var depth = 0
        var lastCompleteItemEnd = -1

        for (i in (arrayStart + 1) until raw.length) {
            val ch = raw[i]
            if (escaped) {
                escaped = false
                continue
            }
            if (ch == '\\' && inString) {
                escaped = true
                continue
            }
            if (ch == '"') {
                inString = !inString
                continue
            }
            if (inString) continue

            when (ch) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) {
                        lastCompleteItemEnd = i
                    }
                }
            }
        }

        if (lastCompleteItemEnd <= arrayStart) return null
        val candidate = raw.substring(0, lastCompleteItemEnd + 1) + "]}"
        return try {
            JSONObject(candidate)
            candidate
        } catch (_: JSONException) {
            null
        }
    }

    internal fun getCachedShelfResponse(fingerprint: String): GeminiShelfResponse? =
        synchronized(shelfScanCache) { shelfScanCache[fingerprint] }

    internal fun putCachedShelfResponse(fingerprint: String, response: GeminiShelfResponse) {
        synchronized(shelfScanCache) {
            shelfScanCache[fingerprint] = response
        }
    }

    /**
     * Generates a deterministic SHA-256 fingerprint from bitmap dimensions and a 24x24 pixel grid
     * so identical shelf photos hit the local LRU cache instead of burning daily API quota.
     */
    internal fun computeBitmapFingerprint(bitmap: Bitmap): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val w = bitmap.width.coerceAtLeast(1)
        val h = bitmap.height.coerceAtLeast(1)
        digest.update("$w:$h".toByteArray())

        val cols = 24
        val rows = 24
        val stepX = (w / cols).coerceAtLeast(1)
        val stepY = (h / rows).coerceAtLeast(1)
        val buffer = ByteArray(cols * rows * 4)
        var offset = 0
        var y = 0
        while (y < h && offset + 4 <= buffer.size) {
            var x = 0
            while (x < w && offset + 4 <= buffer.size) {
                val pixel = bitmap.getPixel(x, y)
                buffer[offset++] = (pixel ushr 24).toByte()
                buffer[offset++] = (pixel ushr 16).toByte()
                buffer[offset++] = (pixel ushr 8).toByte()
                buffer[offset++] = pixel.toByte()
                x += stepX
            }
            y += stepY
        }
        digest.update(buffer, 0, offset)
        return digest.digest().take(16).joinToString("") { "%02x".format(it) }
    }

    internal fun isQuotaLimitFailure(e: Exception): Boolean {
        val chain = generateSequence<Throwable>(e) { it.cause }.toList()
        return chain.any { t ->
            val msg = t.message.orEmpty()
            val msgLower = msg.lowercase()
            t is QuotaExceededException ||
                QUOTA_HTTP_STATUS_REGEX.containsMatchIn(msg) ||
                QUOTA_ERROR_PHRASES.any { phrase -> phrase in msgLower }
        }
    }

    internal fun parseQuotaCooldownMs(e: Exception): Long {
        val chain = generateSequence<Throwable>(e) { it.cause }.toList()
        var isDailyLimit = false
        var bestParsedMs = 0L
        for (t in chain) {
            val msg = t.message.orEmpty()
            val msgLower = msg.lowercase()
            if (DAILY_QUOTA_PHRASES.any { it in msgLower }) {
                isDailyLimit = true
            }
            val match = QUOTA_RETRY_IN_REGEX.find(msg)
            if (match != null) {
                val hours = match.groupValues[1].toLongOrNull() ?: 0L
                val minutes = match.groupValues[2].toLongOrNull() ?: 0L
                val seconds = match.groupValues[3].toDoubleOrNull()?.roundToInt()?.toLong() ?: 0L
                val parsedMs = ((hours * 3600L) + (minutes * 60L) + seconds) * 1000L
                if (parsedMs > bestParsedMs) {
                    bestParsedMs = parsedMs
                }
            }
        }
        return when {
            bestParsedMs > MODEL_QUOTA_COOLDOWN_MS -> bestParsedMs.coerceAtMost(MODEL_MAX_QUOTA_COOLDOWN_MS)
            isDailyLimit -> MODEL_DAILY_QUOTA_COOLDOWN_MS
            else -> MODEL_QUOTA_COOLDOWN_MS
        }
    }

    internal fun isTransientAiFailure(e: Exception): Boolean {
        val chain = generateSequence<Throwable>(e) { it.cause }.toList()
        // Never silently retry permanent auth/App Check/bad-request failures
        val hasPermanentAuthFailure = chain.any { t ->
            val msg = t.message.orEmpty().lowercase()
            "app check" in msg || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg)
        }
        if (hasPermanentAuthFailure) return false

        return chain.any { t ->
            val msgLower = t.message.orEmpty().lowercase()
            t is RequestTimeoutException ||
                t is ResponseStoppedException ||
                t is QuotaExceededException ||
                t is IOException ||
                t is JSONException ||
                t is ServerException ||
                "max_tokens" in msgLower ||
                TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(t.message.orEmpty()) ||
                MODEL_UNAVAILABLE_REGEX.containsMatchIn(t.message.orEmpty()) ||
                "not found" in msgLower ||
                "not supported" in msgLower ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in msgLower }
        }
    }

    internal fun isModelUnavailableFailure(e: Exception): Boolean {
        val chain = generateSequence<Throwable>(e) { it.cause }.toList()
        return chain.any { t ->
            val msg = t.message.orEmpty()
            val msgLower = msg.lowercase()
            MODEL_UNAVAILABLE_REGEX.containsMatchIn(msg) ||
                MODEL_UNAVAILABLE_PHRASES.any { phrase -> phrase in msgLower }
        }
    }

    internal fun buildAuditTierOrder(
        hasHelium: Boolean = true,
        hasHydrogen: Boolean = true
    ): List<String> = buildList {
        if (hasHelium) add("gemini-helium")
        if (hasHydrogen) add("gemini-4-hydrogen")
        add("gemini-3.5-flash-lite")
    }

    private data class ScanExecutionResult<T>(
        val value: T,
        val usedWeakFallback: Boolean,
        val modelLabel: String
    )

    private data class ExternalVisionSpec<T>(
        val bitmap: Bitmap,
        val promptText: String,
        val maxTokens: Int,
        val parseJson: (String) -> T
    )

    internal fun buildOpenAiJsonContractSuffix(): String = """

        OUTPUT FORMAT CONTRACT (STRICT JSON ONLY, NO MARKDOWN):
        Return ONE valid JSON object with exact keys:
        {
          "shelf_summary": "short 1-sentence summary",
          "skipped_obscured_count": 0,
          "products": [
            {
              "id": "prod_1",
              "brand": "Exact brand",
              "name": "Full retail name + variant + size",
              "product_category": "food_beverage or non_food",
              "price_idr": 12500,
              "price_evidence": "Rp 12.500 or null",
              "is_price_estimated": false,
              "promo_label_seen": null,
              "net_content_value": 250,
              "net_content_unit": "ml|g|pcs|lembar|roll|fl oz|oz|lb",
              "facing_count": 1,
              "visibility_confidence": "high|medium|low",
              "sugar_g_per_pack": 0,
              "protein_g_per_pack": 0,
              "calories_kcal_per_pack": 0,
              "is_nutrition_estimated": false,
              "box_2d": [100, 100, 400, 300],
              "short_insight": "short insight or null"
            }
          ]
        }
        IMPORTANT: box_2d MUST be integer coordinates [ymin, xmin, ymax, xmax] scaled 0..1000.
    """.trimIndent()

    internal fun repairExternalBoxesWithLocalAnchors(
        response: GeminiShelfResponse,
        ocrHints: ShelfOcrHints,
        detectorBoxes: List<DetectedShelfRegion>
    ): GeminiShelfResponse {
        if (response.products.isEmpty()) return response
        val wordRegex = Regex("""[a-zA-Z0-9]{3,}""")
        val repaired = response.products.map { product ->
            val b = product.box2d
            val area = (b.safeXmax - b.safeXmin) * (b.safeYmax - b.safeYmin)
            val isDegenerate = area < 400 || (b.safeXmax == 0 && b.safeYmax == 0)
            if (!isDegenerate) return@map product

            val skuTokens = wordRegex.findAll("${product.brand} ${product.name}".lowercase())
                .map { it.value }.toSet()
            val matchedOcr = ocrHints.productHints.firstOrNull { h ->
                val hTokens = wordRegex.findAll(h.text.lowercase()).map { it.value }.toSet()
                hTokens.any { it in skuTokens }
            }
            if (matchedOcr != null) {
                val matchedDetector = detectorBoxes.firstOrNull { det ->
                    val cy = (matchedOcr.box2d.safeYmin + matchedOcr.box2d.safeYmax) / 2
                    val cx = (matchedOcr.box2d.safeXmin + matchedOcr.box2d.safeXmax) / 2
                    cy in det.box2d.safeYmin..det.box2d.safeYmax && cx in det.box2d.safeXmin..det.box2d.safeXmax
                }
                product.copy(box2d = matchedDetector?.box2d ?: matchedOcr.box2d)
            } else {
                product
            }
        }
        return response.copy(products = repaired)
    }

    private fun findFirstHealthyGroqTier(): Triple<ExternalVisionModel, String, Int>? {
        val cfg = providerConfig ?: return null
        val provider = ExternalVisionProvider.GROQ
        val keys = cfg.getApiKeys(provider)
        if (keys.isEmpty()) return null
        for ((idx, apiKey) in keys.withIndex()) {
            if ("${provider.id}:$idx" in authFailedProviders) continue
            val model = provider.models.firstOrNull { !isModelOnCooldown("${it.label}#${idx + 1}") }
            if (model != null) return Triple(model, apiKey, idx)
        }
        return null
    }

    private suspend fun <T> executeSingleExternalModel(
        provider: ExternalVisionProvider,
        model: ExternalVisionModel,
        apiKey: String,
        keyIndex: Int,
        imageBase64: String,
        spec: ExternalVisionSpec<T>
    ): ScanExecutionResult<T> {
        val slotLabel = "${model.label}#${keyIndex + 1}"
        val start = System.currentTimeMillis()
        val rawJson = externalVisionClient.generateVisionJson(
            provider = provider,
            modelId = model.modelId,
            apiKey = apiKey,
            promptText = spec.promptText,
            imageBase64Jpeg = imageBase64,
            maxTokens = spec.maxTokens,
            timeoutMs = model.timeoutMs
        )
        val parsed = spec.parseJson(rawJson)
        Log.i(TAG, "External Vision tier ($slotLabel) succeeded in ${System.currentTimeMillis() - start}ms")
        return ScanExecutionResult(
            value = parsed,
            usedWeakFallback = false,
            modelLabel = slotLabel
        )
    }

    private suspend fun <T> executeExternalVisionPool(
        spec: ExternalVisionSpec<T>,
        onStatus: (String) -> Unit,
        skipLabels: Set<String> = emptySet(),
        preEncodedBase64: String? = null
    ): ScanExecutionResult<T>? {
        val cfg = providerConfig ?: return null
        data class CandidateSlot(
            val provider: ExternalVisionProvider,
            val model: ExternalVisionModel,
            val apiKey: String,
            val keyIndex: Int,
            val slotLabel: String
        )
        val candidates = buildList {
            for (provider in ExternalVisionProvider.entries) {
                val keys = cfg.getApiKeys(provider)
                if (keys.isEmpty()) continue
                for (model in provider.models) {
                    for ((idx, apiKey) in keys.withIndex()) {
                        if ("${provider.id}:$idx" in authFailedProviders) continue
                        val slotLabel = "${model.label}#${idx + 1}"
                        if (slotLabel in skipLabels) continue
                        if (isModelOnCooldown(slotLabel)) continue
                        add(CandidateSlot(provider, model, apiKey, idx, slotLabel))
                    }
                }
            }
        }
        if (candidates.isEmpty()) return null

        val imageBase64 = preEncodedBase64 ?: ImageUtils.encodeJpegBase64ForVision(spec.bitmap)
        for (slot in candidates) {
            try {
                onStatus("Menggunakan ${slot.slotLabel}...")
                return executeSingleExternalModel(slot.provider, slot.model, slot.apiKey, slot.keyIndex, imageBase64, spec)
            } catch (e: CancellationException) {
                throw e
            } catch (e: ExternalVisionHttpException) {
                if (e.isAuthError) {
                    authFailedProviders.add("${slot.provider.id}:${slot.keyIndex}")
                    Log.w(TAG, "External provider ${slot.provider.id}#${slot.keyIndex + 1} auth error (${e.httpCode}); skipping key for session")
                } else if (e.isRateLimit) {
                    val cooldownMs = e.retryAfterSeconds?.times(1_000L) ?: parseQuotaCooldownMs(e)
                    markModelCooldown(slot.slotLabel, cooldownMs.coerceAtLeast(MODEL_QUOTA_COOLDOWN_MS))
                    Log.w(TAG, "External tier (${slot.slotLabel}) rate-limited (HTTP 429); cooldown ${cooldownMs / 1000L}s")
                } else if (e.isTransientServer) {
                    markModelCooldown(slot.slotLabel, MODEL_OVERLOAD_COOLDOWN_MS)
                    Log.w(TAG, "External tier (${slot.slotLabel}) server error (HTTP ${e.httpCode})")
                } else {
                    Log.w(TAG, "External tier (${slot.slotLabel}) failed: ${e.message}")
                }
            } catch (e: Exception) {
                Log.w(TAG, "External tier (${slot.slotLabel}) failed (${e.javaClass.simpleName}): ${e.message}")
            }
        }
        return null
    }

    private suspend fun <T> executeShelfScanWithFallback(
        onStatus: (String) -> Unit,
        useDeepThinking: Boolean = false,
        externalSpec: ExternalVisionSpec<T>? = null,
        block: suspend (GenerativeModel) -> T
    ): ScanExecutionResult<T> {
        data class ModelTier(
            val baseModelName: String,
            val label: String,
            val model: GenerativeModel,
            val timeoutMs: Long,
            val isWeakFallback: Boolean,
            val retryBackoffsMs: List<Long>
        )

        val flagshipTiers = listOf(
            ModelTier(
                baseModelName = "gemini-helium",
                label = if (useDeepThinking) "gemini-helium-dense" else "gemini-helium",
                model = if (useDeepThinking) heliumDeepModel else heliumModel,
                timeoutMs = if (useDeepThinking) DENSE_TIMEOUT_MS else PRIMARY_TIMEOUT_MS,
                isWeakFallback = false,
                retryBackoffsMs = emptyList()
            ),
            ModelTier(
                baseModelName = "gemini-4-hydrogen",
                label = if (useDeepThinking) "gemini-4-hydrogen-dense" else "gemini-4-hydrogen",
                model = if (useDeepThinking) hydrogenDeepModel else hydrogenModel,
                timeoutMs = if (useDeepThinking) DENSE_TIMEOUT_MS else SECONDARY_TIMEOUT_MS,
                isWeakFallback = false,
                retryBackoffsMs = emptyList()
            )
        )
        val emergencyFallbackTier = ModelTier(
            baseModelName = "gemini-3.5-flash-lite",
            label = "gemini-3.5-flash-lite",
            model = fallbackLiteModel,
            timeoutMs = FALLBACK_TIMEOUT_MS,
            isWeakFallback = true,
            retryBackoffsMs = listOf(FALLBACK_RETRY_BACKOFF_MS)
        )

        val activeFlagships = flagshipTiers.filter { !isModelOnCooldown(it.baseModelName) }
        var lastError: Exception? = null
        val alreadyTriedExternal = mutableSetOf<String>()
        var cachedBase64: String? = null

        // Phase 1: Try healthy Google Flagship tiers (with optional Adaptive Hedged Racing against Groq LPU!)
        for ((idx, tier) in activeFlagships.withIndex()) {
            val hedgeGroq = if (
                idx == 0 &&
                externalSpec != null &&
                providerConfig?.isFastHedgedEnabled() == true
            ) {
                findFirstHealthyGroqTier()
            } else {
                null
            }

            if (hedgeGroq != null && externalSpec != null) {
                val (groqModel, groqKey, groqKeyIndex) = hedgeGroq
                val groqSlotLabel = "${groqModel.label}#${groqKeyIndex + 1}"
                val hedgeDelayMs = if (useDeepThinking) HEDGE_DELAY_DENSE_MS else HEDGE_DELAY_NORMAL_MS
                val raced = try {
                    coroutineScope {
                        data class RaceOutcome(val fromPrimary: Boolean, val result: Result<ScanExecutionResult<T>>)
                        val results = Channel<RaceOutcome>(2)
                        val triggerHedgeNow = CompletableDeferred<Unit>()
                        val primaryJob = launch {
                            val start = System.currentTimeMillis()
                            try {
                                val res = withTimeout(tier.timeoutMs) { block(tier.model) }
                                Log.i(TAG, "Model tier (${tier.label}) won hedged race in ${System.currentTimeMillis() - start}ms")
                                results.send(RaceOutcome(true, Result.success(ScanExecutionResult(res, false, tier.label))))
                            } catch (e: CancellationException) {
                                if (e is TimeoutCancellationException) {
                                    currentCoroutineContext().ensureActive()
                                    recordTimeoutAndMaybeCooldown(tier.baseModelName)
                                    Log.w(TAG, "Model tier (${tier.label}) timed out after ${tier.timeoutMs}ms (hedged)")
                                    triggerHedgeNow.complete(Unit)
                                    results.send(RaceOutcome(true, Result.failure(e)))
                                } else {
                                    throw e
                                }
                            } catch (e: Exception) {
                                handleGoogleTierFailureCooldown(tier.baseModelName, e)
                                triggerHedgeNow.complete(Unit)
                                results.send(RaceOutcome(true, Result.failure(e)))
                            }
                        }
                        val hedgeJob = launch {
                            withTimeoutOrNull(hedgeDelayMs) { triggerHedgeNow.await() }
                            onStatus("${tier.label} lambat/penuh, beralih cepat ke $groqSlotLabel...")
                            alreadyTriedExternal.add(groqSlotLabel)
                            val b64 = cachedBase64 ?: ImageUtils.encodeJpegBase64ForVision(externalSpec.bitmap).also {
                                cachedBase64 = it
                            }
                            try {
                                val res = executeSingleExternalModel(
                                    provider = ExternalVisionProvider.GROQ,
                                    model = groqModel,
                                    apiKey = groqKey,
                                    keyIndex = groqKeyIndex,
                                    imageBase64 = b64,
                                    spec = externalSpec
                                )
                                Log.i(TAG, "Hedged Groq ($groqSlotLabel) beat ${tier.label}!")
                                results.send(RaceOutcome(false, Result.success(res)))
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: ExternalVisionHttpException) {
                                if (e.isAuthError) {
                                    authFailedProviders.add("${ExternalVisionProvider.GROQ.id}:$groqKeyIndex")
                                } else if (e.isRateLimit) {
                                    val cd = e.retryAfterSeconds?.times(1_000L) ?: parseQuotaCooldownMs(e)
                                    markModelCooldown(groqSlotLabel, cd.coerceAtLeast(MODEL_QUOTA_COOLDOWN_MS))
                                } else if (e.isTransientServer) {
                                    markModelCooldown(groqSlotLabel, MODEL_OVERLOAD_COOLDOWN_MS)
                                }
                                Log.w(TAG, "Hedged Groq ($groqSlotLabel) failed: ${e.message}")
                                results.send(RaceOutcome(false, Result.failure(e)))
                            } catch (e: Exception) {
                                Log.w(TAG, "Hedged Groq ($groqSlotLabel) failed: ${e.message}")
                                results.send(RaceOutcome(false, Result.failure(e)))
                            }
                        }

                        var winner: ScanExecutionResult<T>? = null
                        repeat(2) {
                            val outcome = results.receive()
                            if (outcome.result.isSuccess) {
                                winner = outcome.result.getOrNull()
                                primaryJob.cancel()
                                hedgeJob.cancel()
                                return@coroutineScope winner
                            } else {
                                val err = outcome.result.exceptionOrNull()
                                if (err is Exception) {
                                    lastError = err
                                }
                            }
                        }
                        primaryJob.cancel()
                        hedgeJob.cancel()
                        winner
                    }
                } catch (e: CancellationException) {
                    throw e
                }
                if (raced != null) return raced
                continue
            }

            // Standard sequential attempt for flagship tier
            val tierStart = System.currentTimeMillis()
            try {
                val result = withTimeout(tier.timeoutMs) { block(tier.model) }
                Log.i(TAG, "Model tier (${tier.label}) succeeded (attempt 1) in ${System.currentTimeMillis() - tierStart}ms")
                return ScanExecutionResult(
                    value = result,
                    usedWeakFallback = false,
                    modelLabel = tier.label
                )
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                lastError = e
                val cooled = recordTimeoutAndMaybeCooldown(tier.baseModelName)
                Log.w(TAG, "Model tier (${tier.label}) timed out after ${tier.timeoutMs}ms (softCooldown=$cooled)", e)
                onStatus("${tier.label} butuh waktu lama, beralih ke tier cepat...")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isTransientAiFailure(e)) throw e
                lastError = e
                handleGoogleTierFailureCooldown(tier.baseModelName, e)
                Log.w(TAG, "Model tier (${tier.label}) error (${e.javaClass.simpleName}) after ${System.currentTimeMillis() - tierStart}ms", e)
                onStatus("${tier.label} sedang penuh/padat, beralih ke cadangan cepat...")
            }
        }

        // Phase 2: Fast External Vision Pool (Groq -> OpenRouter Free VLM -> Mistral Small)
        // Replaces slow gemini-3.5-flash-lite whenever any external API key is configured!
        if (externalSpec != null && providerConfig?.hasAnyExternalProvider() == true) {
            val externalWinner = executeExternalVisionPool(
                spec = externalSpec,
                onStatus = onStatus,
                skipLabels = alreadyTriedExternal,
                preEncodedBase64 = cachedBase64
            )
            if (externalWinner != null) return externalWinner
        }

        // Phase 3: Last-Resort Emergency Safety Net (gemini-3.5-flash-lite)
        val tier = emergencyFallbackTier
        for (attempt in 0..tier.retryBackoffsMs.size) {
            val tierStart = System.currentTimeMillis()
            try {
                val result = withTimeout(tier.timeoutMs) { block(tier.model) }
                Log.i(TAG, "Model tier (${tier.label}) succeeded (attempt ${attempt + 1}) in ${System.currentTimeMillis() - tierStart}ms")
                return ScanExecutionResult(
                    value = result,
                    usedWeakFallback = true,
                    modelLabel = tier.label
                )
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                lastError = e
                Log.w(TAG, "Model tier (${tier.label}) timed out after ${tier.timeoutMs}ms", e)
                break
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isTransientAiFailure(e)) throw e
                lastError = e
                val skipRetry = isQuotaLimitFailure(e) || isModelUnavailableFailure(e)
                Log.w(TAG, "Model tier (${tier.label}) error (${e.javaClass.simpleName}, attempt ${attempt + 1}, skipRetry=$skipRetry) after ${System.currentTimeMillis() - tierStart}ms", e)
                if (skipRetry || attempt >= tier.retryBackoffsMs.size) break
                val waitMs = tier.retryBackoffsMs[attempt]
                onStatus("Server AI Google sedang padat, mencoba ulang otomatis...")
                delay(waitMs)
            }
        }
        throw lastError ?: IllegalStateException("Semua model AI sedang sibuk.")
    }

    private fun handleGoogleTierFailureCooldown(baseModelName: String, e: Exception) {
        if (isModelUnavailableFailure(e)) {
            markModelCooldown(baseModelName, MODEL_UNAVAILABLE_COOLDOWN_MS)
        } else if (isQuotaLimitFailure(e)) {
            val quotaCooldownMs = parseQuotaCooldownMs(e)
            markModelCooldown(baseModelName, quotaCooldownMs)
            Log.i(TAG, "Marking $baseModelName on quota cooldown for ${quotaCooldownMs / 1000L}s")
        } else {
            markModelCooldown(baseModelName, MODEL_OVERLOAD_COOLDOWN_MS)
        }
    }

    private suspend fun <T> runWithModelChain(
        models: List<GenerativeModel>,
        onFallback: () -> Unit = {},
        block: suspend (GenerativeModel) -> T
    ): T {
        require(models.isNotEmpty())
        var lastError: Exception? = null
        var notifiedFallback = false

        for ((index, model) in models.withIndex()) {
            val timeoutMs = if (index == 0) PRIMARY_TIMEOUT_MS else FALLBACK_TIMEOUT_MS
            val tierStart = System.currentTimeMillis()
            try {
                val result = withTimeout(timeoutMs) { block(model) }
                Log.d(TAG, "Model chain tier #$index succeeded in ${System.currentTimeMillis() - tierStart}ms")
                return result
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                lastError = e
                Log.w(TAG, "Model chain tier #$index timed out after ${timeoutMs}ms", e)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isTransientAiFailure(e)) {
                    throw e
                }
                lastError = e
                Log.w(TAG, "Model chain tier #$index hit transient/limit error (${e.javaClass.simpleName}) after ${System.currentTimeMillis() - tierStart}ms", e)
            }

            if (index < models.lastIndex) {
                if (!notifiedFallback) {
                    notifiedFallback = true
                    onFallback()
                }
            } else {
                Log.w(TAG, "Final model tier retrying once after ${PRIMARY_RETRY_BACKOFF_MS}ms")
                delay(PRIMARY_RETRY_BACKOFF_MS)
                return withTimeout(FALLBACK_TIMEOUT_MS) { block(model) }
            }
        }
        throw lastError ?: IllegalStateException("Semua model AI sedang sibuk.")
    }
}
