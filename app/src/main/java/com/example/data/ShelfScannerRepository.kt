package com.example.data

import android.graphics.Bitmap
import android.util.Log
import com.example.domain.IndonesianProductCatalog
import com.example.domain.ShelfProductPostProcessor
import com.example.model.BoundingBox
import com.example.model.DetectionConfidence
import com.example.model.GeminiShelfResponse
import com.example.model.NetUnit
import com.example.model.NutritionDetails
import com.example.model.NutritionSource
import com.example.model.ProductCategory
import com.example.model.RawShelfProduct
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestOptions
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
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
import kotlin.math.roundToInt

private const val TAG = "ShelfScannerRepo"
private const val PRIMARY_TIMEOUT_MS = 30_000L
private const val FALLBACK_TIMEOUT_MS = 22_000L
private const val RESCUE_TIMEOUT_MS = 18_000L
private const val PRIMARY_RETRY_BACKOFF_MS = 1_600L
private const val FALLBACK_RETRY_BACKOFF_MS = 2_500L
private const val FINAL_OVERLOAD_RETRY_BACKOFF_MS = 3_500L
private const val MAX_SCAN_CACHE_ENTRIES = 12
private const val LOW_RECALL_RESCUE_THRESHOLD = 4

private val QUOTA_HTTP_STATUS_REGEX = Regex("\\b429\\b")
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

class ShelfScannerRepository(
    private val openFoodFactsClient: OpenFoodFactsClient = OpenFoodFactsClient()
) {
    // LRU cache keyed by lightweight bitmap fingerprint so repeated scans / sample tests never waste API quota.
    private val shelfScanCache = object : LinkedHashMap<String, GeminiShelfResponse>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, GeminiShelfResponse>?): Boolean {
            return size > MAX_SCAN_CACHE_ENTRIES
        }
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
                description = "Exhaustive list of ALL identifiable UNIQUE retail SKUs (1 to 35 items) scanning row-by-row top to bottom, left to right, including edges and bottom shelves; merge only identical facings"
            ),
            "skipped_obscured_count" to Schema.integer(
                description = "Count of completely unreadable >85% obscured background items skipped"
            ),
            "shelf_summary" to Schema.string(
                description = "1 punchy Bahasa Indonesia sentence summarizing the smartest buy and any fake promo or high sugar warning"
            )
        )
    )

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        temperature = 0.1f
        responseMimeType = "application/json"
        responseSchema = shelfResponseSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    // 3-tier model chain via Firebase AI Logic (zero raw API keys bundled in APK):
    // Tier #0: gemini-helium (newest fast refresh of Hydrogen, ~40% fewer output tokens)
    // Tier #1: gemini-4-hydrogen (high-intelligence backup with separate quota pool)
    // Tier #2: gemini-3.5-flash-lite (final lightweight safety net with MEDIUM thinking)
    private val heliumModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-helium",
            generationConfig = buildConfig(ThinkingLevel.LOW),
            requestOptions = RequestOptions(timeoutInMillis = 36_000L)
        )
    }

    private val hydrogenModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(ThinkingLevel.LOW),
            requestOptions = RequestOptions(timeoutInMillis = 36_000L)
        )
    }

    private val fallbackLiteModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(ThinkingLevel.MEDIUM),
            requestOptions = RequestOptions(timeoutInMillis = 28_000L)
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

    suspend fun analyzeShelfImage(
        bitmap: Bitmap,
        cloudProfiles: List<IndonesianProductCatalog.NutritionProfile> = emptyList(),
        onStageText: (String) -> Unit
    ): GeminiShelfResponse {
        val optimizedBitmap = ImageUtils.compressForTransport(bitmap)
        val fingerprint = computeBitmapFingerprint(optimizedBitmap)

        getCachedShelfResponse(fingerprint)?.let { cached ->
            Log.d(TAG, "Cache hit for shelf photo ($fingerprint); skipping API call to save quota.")
            onStageText("Memuat hasil terverifikasi dari cache lokal...")
            return cached
        }

        onStageText("Membaca teks harga & kemasan lokal (ML Kit OCR)...")
        val ocrHints = OnDeviceShelfMlAnalyzer.extractShelfOcrHints(bitmap)
        val ocrHintSection = ocrHints.buildPromptHintBlock().let { block ->
            if (block.isNotBlank()) "\n\n$block" else ""
        }

        val promptText = """
            Auditor ritel & ahli gizi minimarket Indonesia. Lakukan SAPUAN SISTEMATIS seluruh rak:
            - Pindai baris per baris dari RAK PALING ATAS ke RAK PALING BAWAH, dan dari TEPI KIRI ke TEPI KANAN.
            - Ekstrak SEMUA SKU unik (1-35 produk) yang merek atau kemasannya bisa dikenali, baik 'food_beverage' maupun 'non_food' (sampo/sabun/deterjen/pembersih/tisu/popok/skincare/baterai).
            - JANGAN berhenti setelah beberapa produk pertama; lanjutkan hingga seluruh baris rak di foto selesai dipindai!
            Aturan Wajib:
            1. Cakupan Maksimal: Sertakan produk di tepi kiri/kanan, baris bawah, atau yang tag harganya terpotong/tidak terlihat (set price_evidence: null, is_price_estimated: true, visibility_confidence: 'medium'/'low'). Lewati HANYA barang belakang yang buram total atau tertutup >85%.
            2. Anti-Duplikat Cerdas: Gabung jadi 1 entri + 'facing_count' HANYA jika merek, varian/rasa, DAN ukuran sama persis. Beda merek, beda rasa/varian, atau beda ukuran (mis. 250ml vs 1L) WAJIB entri terpisah.
            3. Harga & Netto: Salin angka tag rak persis ke 'price_evidence' (gunakan harga final jika ada coretan) + 'is_price_estimated': false; jika tidak terbaca, set null + true. Konversi 1L=1000ml, 1kg=1000g.
            4. Kategori & Gizi BPOM: 'non_food' wajib gula=0, protein=0, kalori=0, is_nutrition_estimated=false. 'food_beverage' isi gizi TOTAL 1 kemasan utuh (per sajian x jumlah sajian; air mineral=0).
            5. 'box_2d' [ymin, xmin, ymax, xmax] 0..1000 membungkus 1 unit terdepan. Kembalikan JSON sesuai skema.$ocrHintSection
        """.trimIndent()

        val inputContent = content {
            image(optimizedBitmap)
            text(promptText)
        }

        val (baseResponse, usedFallback) = executeShelfScanWithFallback(
            onStatus = onStageText
        ) { model ->
            onStageText("Mendeteksi semua produk unik di rak...")
            val jsonText = coroutineScope {
                val stageTicker = launch {
                    delay(3_500L)
                    onStageText("Menyapu seluruh baris rak (atas ke bawah)...")
                    delay(5_500L)
                    onStageText("Memverifikasi label harga & gizi BPOM...")
                    delay(6_000L)
                    onStageText("Menyaring duplikat & menghitung per 100ml/g...")
                }
                try {
                    model.generateContent(inputContent).text.orEmpty()
                } finally {
                    stageTicker.cancel()
                }
            }
            if (jsonText.isBlank()) {
                throw IOException("AI mengembalikan respons kosong.")
            }
            onStageText("Menyaring duplikat & menghitung per 100ml/g...")
            parseResponse(jsonText, cloudProfiles)
        }

        val finalResponse = if (shouldTriggerLowRecallRescue(baseResponse, usedFallback)) {
            onStageText("Menyisir ulang produk lain yang terlewat...")
            attemptLowRecallRescue(
                bitmap = optimizedBitmap,
                baseResponse = baseResponse,
                useFallbackModel = usedFallback,
                cloudProfiles = cloudProfiles
            )
        } else {
            baseResponse
        }

        if (finalResponse.products.isNotEmpty()) {
            putCachedShelfResponse(fingerprint, finalResponse)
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

            val (jsonText, _) = executeShelfScanWithFallback(onStatus = onStageText) { model ->
                val raw = model.generateContent(input).text.orEmpty()
                if (raw.isBlank()) throw IOException("AI mengembalikan respons kosong untuk area pilihan.")
                raw
            }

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
            return merged.filter { it.id !in existingIds }
        } finally {
            if (croppedBitmap !== fullBitmap && !croppedBitmap.isRecycled) {
                croppedBitmap.recycle()
            }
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
                val y1 = boxArr.optInt(0, 100)
                val x1 = boxArr.optInt(1, 100)
                val y2 = boxArr.optInt(2, 400)
                val x2 = boxArr.optInt(3, 400)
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

    internal fun shouldTriggerLowRecallRescue(
        baseResponse: GeminiShelfResponse,
        usedFallback: Boolean
    ): Boolean {
        val count = baseResponse.products.size
        if (count == 0) return false
        return (usedFallback && count <= LOW_RECALL_RESCUE_THRESHOLD) ||
            (!usedFallback && count <= 3 && baseResponse.skippedObscuredCount >= 2)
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

        val updatedSummary = rescueParsed.summary
            .takeIf { it.isNotBlank() && mergedList.size > baseResponse.products.size }
            ?: "Terdeteksi ${mergedList.size} produk unik di rak setelah pemindaian menyeluruh."

        Log.d(
            TAG,
            "Low-recall rescue expanded shelf: ${baseResponse.products.size} -> ${mergedList.size} unique products"
        )

        return GeminiShelfResponse(
            products = mergedList,
            shelfSummary = updatedSummary,
            duplicateMergedCount = baseResponse.duplicateMergedCount + processed.duplicateMergedCount,
            skippedObscuredCount = baseResponse.skippedObscuredCount
        )
    }

    private suspend fun attemptLowRecallRescue(
        bitmap: Bitmap,
        baseResponse: GeminiShelfResponse,
        useFallbackModel: Boolean,
        cloudProfiles: List<IndonesianProductCatalog.NutritionProfile>
    ): GeminiShelfResponse {
        val rescueModel = if (useFallbackModel) fallbackLiteModel else heliumModel
        val alreadyListed = baseResponse.products.joinToString("\n") { p ->
            "- ${p.name} [box: ${p.box2d.ymin},${p.box2d.xmin},${p.box2d.ymax},${p.box2d.xmax}]"
        }
        val rescuePrompt = """
            PEMINDAIAN ULANG KHUSUS PRODUK TERLEWAT.
            Sebelumnya baru ${baseResponse.products.size} produk terdeteksi:
            $alreadyListed

            TUGAS: Periksa kembali SELURUH foto dari baris rak paling atas hingga paling bawah serta sisi kiri dan kanan.
            Ekstrak SEMUA produk unik LAIN (merek, varian, atau ukuran berbeda, baik food_beverage maupun non_food) yang BELUM masuk daftar di atas.
            - JANGAN ulangi produk/kotak yang sudah terdaftar di atas.
            - Jika tag harga tidak terlihat atau produk di tepi/rak bawah agak miring, TETAP masukkan dengan price_evidence: null dan is_price_estimated: true.
            - Kembalikan hingga 25 produk tambahan dalam format JSON sesuai skema.
        """.trimIndent()

        val rescueContent = content {
            image(bitmap)
            text(rescuePrompt)
        }

        return try {
            val rescueJson = withTimeout(RESCUE_TIMEOUT_MS) {
                rescueModel.generateContent(rescueContent).text.orEmpty()
            }
            if (rescueJson.isBlank()) baseResponse
            else mergeRescueProducts(baseResponse, rescueJson, cloudProfiles)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Low-recall rescue pass skipped (${e.javaClass.simpleName}): ${e.message}")
            baseResponse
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
                t is QuotaExceededException ||
                t is IOException ||
                t is JSONException ||
                t is ServerException ||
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

    private suspend fun <T> executeShelfScanWithFallback(
        onStatus: (String) -> Unit,
        block: suspend (GenerativeModel) -> T
    ): Pair<T, Boolean> {
        data class ModelTier(
            val label: String,
            val model: GenerativeModel,
            val timeoutMs: Long,
            val isWeakFallback: Boolean,
            val retryBackoffsMs: List<Long>
        )

        val tiers = listOf(
            ModelTier(
                label = "gemini-helium",
                model = heliumModel,
                timeoutMs = PRIMARY_TIMEOUT_MS,
                isWeakFallback = false,
                retryBackoffsMs = listOf(PRIMARY_RETRY_BACKOFF_MS)
            ),
            ModelTier(
                label = "gemini-4-hydrogen",
                model = hydrogenModel,
                timeoutMs = PRIMARY_TIMEOUT_MS,
                isWeakFallback = false,
                retryBackoffsMs = listOf(PRIMARY_RETRY_BACKOFF_MS)
            ),
            ModelTier(
                label = "gemini-3.5-flash-lite",
                model = fallbackLiteModel,
                timeoutMs = FALLBACK_TIMEOUT_MS,
                isWeakFallback = true,
                retryBackoffsMs = listOf(FALLBACK_RETRY_BACKOFF_MS, FINAL_OVERLOAD_RETRY_BACKOFF_MS)
            )
        )

        var lastError: Exception? = null
        for ((index, tier) in tiers.withIndex()) {
            val hasNextTier = index < tiers.lastIndex
            for (attempt in 0..tier.retryBackoffsMs.size) {
                val tierStart = System.currentTimeMillis()
                try {
                    val result = withTimeout(tier.timeoutMs) { block(tier.model) }
                    Log.d(TAG, "Model tier #$index (${tier.label}) succeeded (attempt ${attempt + 1}) in ${System.currentTimeMillis() - tierStart}ms")
                    return result to tier.isWeakFallback
                } catch (e: TimeoutCancellationException) {
                    currentCoroutineContext().ensureActive()
                    lastError = e
                    Log.w(TAG, "Model tier #$index (${tier.label}) timed out after ${tier.timeoutMs}ms", e)
                    if (hasNextTier) {
                        onStatus("${tier.label} butuh waktu lama, beralih ke model cadangan...")
                    }
                    break
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (!isTransientAiFailure(e)) throw e
                    lastError = e
                    val skipRetry = isQuotaLimitFailure(e) || isModelUnavailableFailure(e)
                    Log.w(
                        TAG,
                        "Model tier #$index (${tier.label}) error (${e.javaClass.simpleName}, attempt ${attempt + 1}, skipRetry=$skipRetry) after ${System.currentTimeMillis() - tierStart}ms",
                        e
                    )
                    if (skipRetry || attempt >= tier.retryBackoffsMs.size) {
                        if (hasNextTier) {
                            val reason = when {
                                isQuotaLimitFailure(e) -> "Kuota ${tier.label} penuh"
                                isModelUnavailableFailure(e) -> "Model ${tier.label} belum tersedia"
                                else -> "Server ${tier.label} sedang padat"
                            }
                            onStatus("$reason, beralih ke ${tiers[index + 1].label}...")
                        }
                        break
                    }
                    val waitMs = tier.retryBackoffsMs[attempt]
                    onStatus("Server AI Google sedang padat, mencoba ulang otomatis...")
                    delay(waitMs)
                }
            }
        }
        throw lastError ?: IllegalStateException("Semua model AI sedang sibuk.")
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
