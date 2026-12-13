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
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.security.MessageDigest
import kotlin.math.roundToInt

private const val TAG = "ShelfScannerRepo"
private const val PRIMARY_TIMEOUT_MS = 45_000L
private const val FALLBACK_TIMEOUT_MS = 38_000L
private const val RETRY_BACKOFF_MS = 1_200L
private const val MAX_SCAN_CACHE_ENTRIES = 12

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|500|502|503|504)\\b")
private val MODEL_UNAVAILABLE_REGEX = Regex("\\b404\\b")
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
            "id" to Schema.string(description = "Unique short identifier such as prod_1"),
            "brand" to Schema.string(description = "Official brand name read from packaging, e.g. Ultra Milk, Teh Pucuk Harum, Pantene, Rinso"),
            "name" to Schema.string(description = "Exact retail product name including flavor/variant and size, e.g. Ultra Milk Full Cream 1000ml or Lifebuoy Sabun Cair 450ml"),
            "product_category" to Schema.enumeration(
                values = listOf("food_beverage", "non_food"),
                description = "Use 'food_beverage' ONLY for edible food, drinks, milk, snacks, cooking ingredients, or supplements. Use 'non_food' for non-edible retail items such as shampoo, soap, detergent, toothpaste, skincare, tissue, diapers, household cleaners, stationery, or batteries."
            ),
            "price_idr" to Schema.double(
                description = "Final price in Indonesian Rupiah read directly from the aligned shelf price tag, or realistic typical Indonesian minimarket price ONLY if no tag is visible",
                nullable = true
            ),
            "price_evidence" to Schema.string(
                description = "Exact raw price text visibly read on the shelf tag aligned with this product (e.g. 'Rp 19.500' or 'DISKON Rp 7.800'), or null if no price tag is clearly readable",
                nullable = true
            ),
            "is_price_estimated" to Schema.boolean(description = "False ONLY when the exact price was clearly read from a shelf tag in the photo; true if estimated"),
            "net_content_value" to Schema.double(description = "Numeric volume or weight per single unit/pack in ml, g, or pcs, e.g. 250, 1000, 68"),
            "net_content_unit" to Schema.enumeration(
                values = listOf("ml", "g", "pcs"),
                description = "Measurement unit of net content (convert L to ml and kg to g)"
            ),
            "promo_label_seen" to Schema.string(
                description = "Exact promo text seen on tag or pack such as 'DISKON', 'Beli 2 Rp 12.000', or 'Hemat 15%', or null if none",
                nullable = true
            ),
            "facing_count" to Schema.integer(description = "How many identical packages of this exact same SKU (same brand, variant, and size) appear side by side on the shelf (at least 1)"),
            "visibility_confidence" to Schema.enumeration(
                values = listOf("high", "medium", "low"),
                description = "Visual certainty of identifying this product: high if brand and variant are clearly readable, medium if partially visible but certain, low if blurry/uncertain"
            ),
            "sugar_g_per_pack" to Schema.double(description = "TOTAL sugar in grams for the ENTIRE single pack/bottle (multiply serving size by servings per pack!). MUST be 0 for 'non_food' items."),
            "protein_g_per_pack" to Schema.double(description = "TOTAL protein in grams for the ENTIRE single pack/bottle. MUST be 0 for 'non_food' items."),
            "calories_kcal_per_pack" to Schema.double(description = "TOTAL energy in kcal for the ENTIRE single pack/bottle. MUST be 0 for 'non_food' items."),
            "is_nutrition_estimated" to Schema.boolean(description = "For 'food_beverage': true if the nutrition facts panel is not directly readable in the photo. For 'non_food': always false."),
            "box_2d" to Schema.array(
                items = Schema.integer(),
                description = "Exact bounding box [ymin, xmin, ymax, xmax] normalized 0 to 1000 around ONE single clearest front-most unit of this unique SKU"
            ),
            "short_insight" to Schema.string(description = "Concise factual insight in natural Bahasa Indonesia, max 12 words")
        ),
        optionalProperties = listOf("price_idr", "price_evidence", "promo_label_seen")
    )

    private val shelfResponseSchema = Schema.obj(
        properties = mapOf(
            "shelf_summary" to Schema.string(
                description = "1-2 punchy factual sentences in natural Bahasa Indonesia summarizing the smartest buy and any fake promo or high sugar warning"
            ),
            "skipped_obscured_count" to Schema.integer(
                description = "Number of blurry, cut-off, or obscured background items intentionally skipped to avoid hallucination"
            ),
            "products" to Schema.array(
                items = productItemSchema,
                description = "Exhaustive list of ALL identifiable UNIQUE retail SKUs across EVERY visible shelf row (top, middle, bottom) and edges (up to 25 unique items; never skip clear lower-row or side-edge products, and never duplicate identical facings)"
            )
        )
    )

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        temperature = 0.1f
        responseMimeType = "application/json"
        responseSchema = shelfResponseSchema
        maxOutputTokens = 16384
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(ThinkingLevel.MEDIUM)
        )
    }

    private val secondaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.8-flash",
            generationConfig = buildConfig(ThinkingLevel.MEDIUM)
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(ThinkingLevel.MEDIUM)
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

    private val labelPrimaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildLabelConfig()
        )
    }

    private val labelSecondaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.8-flash",
            generationConfig = buildLabelConfig()
        )
    }

    private val labelFallbackModel: GenerativeModel by lazy {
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

        val promptText = """
            Kamu adalah auditor ritel & ahli gizi minimarket Indonesia (Indomaret/Alfamart) dengan standar akurasi 100% dan cakupan menyeluruh.
            Lakukan pemindaian SISTEMATIS BARIS DEMI BARIS:
            - Periksa SEMUA rak yang terlihat di foto: RAK ATAS, RAK TENGAH, hingga RAK BAWAH, dari KIRI paling pinggir sampai KANAN paling pinggir.
            - Jangan berhenti hanya di rak tengah atau 4-6 produk utama!

            ATURAN MUTLAK:
            1. CAKUPAN MENYELURUH (WAJIB SCAN SEMUA PRODUK UNIK YANG TERBACA - MAKANAN & NON-MAKANAN):
               - Deteksi SEMUA produk ritel unik yang merek atau kemasannya dapat dikenali di foto (1 hingga 25 produk unik) di seluruh baris rak, baik makanan/minuman maupun produk non-makanan (sampo, sabun, deterjen, pembersih lantai, pasta gigi, tisu, popok, skincare, dll.).
               - Produk yang berada di RAK BAWAH/ATAS atau di tepi kanan/kiri foto (termasuk yang terpotong sebagian oleh tepi kamera, atau yang label harganya tidak ikut terfoto) TETAP WAJIB DIDETEKSI selama merek/logo kemasannya masih terbaca! Berikan 'visibility_confidence': 'medium' atau 'low' dan estimasikan harga wajarnya jika tag harga terpotong.
               - Klasifikasikan secara tepat ke 'product_category': 'food_beverage' khusus untuk produk yang dimakan/diminum, dan 'non_food' untuk semua produk non-makanan/non-minuman.
            2. DEDUPLIKASI KEMASAN IDENTIK (WAJIB):
               - Jika ada beberapa botol/kotak/bungkus dengan MEREK, VARIAN RASA/AROMA, dan UKURAN BERSIH yang SAMA PERSIS berderet di rak (duplikat facing), JANGAN masukkan lebih dari 1 kali.
               - Cukup keluarkan 1 entri dan 1 'box_2d' yang membungkus SATU unit paling jelas/depan/paling dekat label harga, lalu catat jumlah kemasan identik tersebut pada 'facing_count'.
               - SEBALIKNYA, jika merek sama tetapi VARIAN RASA/WARNA/AROMA berbeda (mis. Full Cream vs Cokelat, Sereh vs Rose vs Lavender, Original vs Keju) atau UKURAN berbeda (mis. 250ml vs 1000ml), itu adalah SKU BERBEDA dan WAJIB dideteksi masing-masing.
            3. ANTI-HALUSINASI KETAT (HANYA LEWATI JIKA BENAR-BENAR TIDAK TERBACA):
               - Hanya lewati produk di latar belakang jauh/buram total yang merek maupun produknya SAMA SEKALI tidak dapat dikenali oleh mata manusia, lalu catat jumlahnya di 'skipped_obscured_count'.
               - DILARANG mengarang nama merek atau membuat item generik seperti "Minuman Botol" atau "Snack Tidak Jelas".
            4. AKURASI HARGA (BUKTI OCR):
               - Di rak minimarket Indonesia, label harga umumnya berada pada rel rak TEPAT DI BAWAH produk (atau tepat di atasnya). Cocokkan posisi horizontal produk dengan label harganya secara teliti.
               - Salin teks angka harga yang kamu baca persis ke 'price_evidence' (contoh: "Rp 19.500" atau "DISKON Rp 7.800"), lalu tulis angka Rupiah finalnya ke 'price_idr' dan set 'is_price_estimated': false.
               - Jika ada harga coret dan harga diskon final, gunakan HARGA FINAL yang berlaku.
               - Jika label harga tidak ada di foto atau terpotong (mis. produk di rak bawah), wajib set 'price_evidence': null, 'is_price_estimated': true, dan berikan estimasi harga wajar minimarket Indonesia.
            5. AKURASI TAKARAN BERSIH:
               - Baca netto kemasan dalam 'ml', 'g', atau 'pcs'. Konversikan 1L -> 1000 ml, 1.5L -> 1500 ml, 0.5kg -> 500 g. Jika angka gram/ml di kemasan terpotong, gunakan ukuran kemasan standar resmi produk tersebut di Indonesia.
            6. AKURASI KOMPOSISI GIZI (KHUSUS 'food_beverage'; NOL UNTUK 'non_food'):
               - Jika 'product_category' = 'food_beverage': berikan gula (gram), protein (gram), dan kalori (kcal) untuk 1 KEMASAN UTUH berdasarkan data label BPOM resmi produk Indonesia. WAJIB kalikan dengan jumlah sajian per kemasan! Contoh: Susu UHT Full Cream 1000ml = 4 sajian x 250ml -> gula 48g, protein 32g, kalori 600 kcal (BUKAN 12g/8g/150kcal). Air mineral murni -> 0g gula, 0g protein, 0 kcal.
               - Jika 'product_category' = 'non_food' (sampo, sabun, deterjen, pembersih lantai, tisu, dll.): JANGAN mengarang nilai gizi; wajib set 'sugar_g_per_pack': 0, 'protein_g_per_pack': 0, 'calories_kcal_per_pack': 0, 'is_nutrition_estimated': false, dan fokuskan 'short_insight' pada perbandingan harga per unit serta promo.
            7. KOORDINAT 'box_2d':
               - Berikan [ymin, xmin, ymax, xmax] skala 0..1000 yang presisi membungkus fisik SATU kemasan produk (bukan deretan seluruh duplikatnya).
            8. Gunakan Bahasa Indonesia yang natural, faktual, dan ringkas (maks 12 kata untuk 'short_insight'). Kembalikan JSON sesuai skema tanpa teks tambahan.
        """.trimIndent()

        val inputContent = content {
            image(optimizedBitmap)
            text(promptText)
        }

        val baseResponse = runWithFallback(onFallback = {
            onStageText("Server utama sibuk, beralih ke model cepat...")
        }) { model ->
            onStageText("Mendeteksi semua produk unik di rak...")
            val buffer = StringBuilder()
            var stageUpdatedToRead = false
            var stageUpdatedToMath = false

            model.generateContentStream(inputContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    val len = buffer.length
                    if (!stageUpdatedToRead && len > 180) {
                        stageUpdatedToRead = true
                        onStageText("Memverifikasi label harga & gizi BPOM...")
                    } else if (!stageUpdatedToMath && len > 650) {
                        stageUpdatedToMath = true
                        onStageText("Menyaring duplikat & menghitung per 100ml/g...")
                    }
                }
            }
            val jsonText = buffer.toString()
            if (jsonText.isBlank()) {
                throw IOException("AI mengembalikan respons kosong.")
            }
            onStageText("Menyaring duplikat & menghitung per 100ml/g...")
            parseResponse(jsonText, cloudProfiles)
        }

        // Tier 2 Waterfall: best-effort enrichment via Open Food Facts (capped to 4 items, max 3.8s).
        // Wrapped in supervisorScope + try/catch so external API failures can NEVER break shelf analysis.
        val unverifiedIds = baseResponse.products
            .filter { it.category.supportsNutrition && !it.isNutritionVerified && it.netContentUnit != NetUnit.PCS }
            .take(4)
            .map { it.id }
            .toSet()
        val finalResponse = if (unverifiedIds.isEmpty()) {
            baseResponse
        } else {
            onStageText("Memverifikasi komposisi via Open Food Facts...")
            val enrichedProducts = try {
                withTimeoutOrNull(3_800L) {
                    supervisorScope {
                        baseResponse.products.map { product ->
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
                } ?: baseResponse.products
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Open Food Facts enrichment batch skipped: ${e.message}")
                baseResponse.products
            }
            baseResponse.copy(products = enrichedProducts)
        }

        if (finalResponse.products.isNotEmpty()) {
            putCachedShelfResponse(fingerprint, finalResponse)
        }
        return finalResponse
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

        val jsonText = runWithModelChain(
            models = listOf(labelPrimaryModel, labelSecondaryModel, labelFallbackModel)
        ) { model ->
            val response = model.generateContent(input)
            response.text.orEmpty()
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

    internal fun parseResponse(
        jsonString: String,
        cloudProfiles: List<IndonesianProductCatalog.NutritionProfile> = emptyList()
    ): GeminiShelfResponse {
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
        val summary = root.optString(
            "shelf_summary",
            "Tidak ada produk kemasan yang terdeteksi secara jelas pada foto ini."
        ).trim().ifBlank {
            "Tidak ada produk kemasan yang terdeteksi secara jelas pada foto ini."
        }
        val reportedSkipped = root.optInt("skipped_obscured_count", 0).coerceAtLeast(0)

        val arr = root.optJSONArray("products")
        if (arr == null || arr.length() == 0) {
            return GeminiShelfResponse(
                products = emptyList(),
                shelfSummary = summary,
                duplicateMergedCount = 0,
                skippedObscuredCount = reportedSkipped
            )
        }

        val rawItems = mutableListOf<RawShelfProduct>()
        val seenIds = mutableSetOf<String>()

        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val rawId = obj.optString("id").trim().ifBlank { "prod_${i + 1}" }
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
            val isNutritionEstimated = obj.optBoolean("is_nutrition_estimated", true)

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
                "Perbandingan unit dihitung otomatis."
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

        // Run deterministic anti-hallucination, OCR price verification, BPOM nutrition calibration,
        // and duplicate-facing deduplication before returning to ViewModel.
        val processed = ShelfProductPostProcessor.process(
            rawProducts = rawItems,
            reportedSkippedObscured = reportedSkipped,
            cloudProfiles = cloudProfiles
        )

        Log.d(
            TAG,
            "Post-processed shelf: raw=${rawItems.size}, unique=${processed.products.size}, mergedDuplicates=${processed.duplicateMergedCount}, skippedObscured=${processed.skippedObscuredCount}"
        )

        return GeminiShelfResponse(
            products = processed.products,
            shelfSummary = summary,
            duplicateMergedCount = processed.duplicateMergedCount,
            skippedObscuredCount = processed.skippedObscuredCount
        )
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

    private suspend fun <T> runWithFallback(
        onFallback: () -> Unit,
        block: suspend (GenerativeModel) -> T
    ): T = runWithModelChain(
        models = listOf(primaryModel, secondaryModel, fallbackModel),
        onFallback = onFallback,
        block = block
    )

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
            try {
                return withTimeout(timeoutMs) { block(model) }
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                lastError = e
                Log.w(TAG, "Model tier #$index timed out after ${timeoutMs}ms", e)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isTransientAiFailure(e)) {
                    throw e
                }
                lastError = e
                Log.w(TAG, "Model tier #$index hit transient/limit error (${e.javaClass.simpleName})", e)
            }

            if (index < models.lastIndex) {
                if (!notifiedFallback) {
                    notifiedFallback = true
                    onFallback()
                }
            } else {
                // One final retry with short backoff on last tier before surfacing error
                Log.w(TAG, "Final model tier retrying once after ${RETRY_BACKOFF_MS}ms")
                delay(RETRY_BACKOFF_MS)
                return withTimeout(FALLBACK_TIMEOUT_MS) { block(model) }
            }
        }
        throw lastError ?: IllegalStateException("Semua model AI sedang sibuk.")
    }
}
