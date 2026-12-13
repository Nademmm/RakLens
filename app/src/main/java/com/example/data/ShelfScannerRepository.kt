package com.example.data

import android.graphics.Bitmap
import android.util.Log
import com.example.domain.ShelfProductPostProcessor
import com.example.model.BoundingBox
import com.example.model.DetectionConfidence
import com.example.model.GeminiShelfResponse
import com.example.model.NetUnit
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
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "ShelfScannerRepo"
private const val PRIMARY_TIMEOUT_MS = 35_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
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
)

class ShelfScannerRepository {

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
                description = "List of ALL clearly identifiable UNIQUE retail SKUs visible on the shelf (up to 20 unique items; never duplicate identical facings)"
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

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(ThinkingLevel.LOW)
        )
    }

    suspend fun analyzeShelfImage(
        bitmap: Bitmap,
        onStageText: (String) -> Unit
    ): GeminiShelfResponse {
        val optimizedBitmap = ImageUtils.compressForTransport(bitmap)

        val promptText = """
            Kamu adalah auditor ritel & ahli gizi minimarket Indonesia (Indomaret/Alfamart) dengan standar akurasi 100% dan anti-halusinasi.
            Pindai foto ini secara sistematis dari KIRI ke KANAN, lalu BARIS ATAS ke BAWAH.

            ATURAN MUTLAK:
            1. CAKUPAN MENYELURUH (SEMUA SKU UNIK YANG JELAS - MAKANAN & NON-MAKANAN):
               - Deteksi SEMUA produk ritel yang merek/kemasannya terlihat jelas di foto (1 hingga 20 produk unik), baik makanan/minuman maupun produk non-makanan (sampo, sabun, deterjen, pasta gigi, tisu, popok, skincare, pembersih rumah tangga, dll.). Jangan berhenti di beberapa item saja jika masih ada produk lain yang terlihat jelas.
               - Klasifikasikan secara tepat ke 'product_category': 'food_beverage' khusus untuk produk yang dimakan/diminum, dan 'non_food' untuk semua produk non-makanan/non-minuman.
            2. DEDUPLIKASI KEMASAN IDENTIK (WAJIB):
               - Jika ada beberapa botol/kotak/bungkus dengan MEREK, VARIAN RASA, dan UKURAN BERSIH yang SAMA PERSIS berderet di rak (duplikat facing), JANGAN masukkan lebih dari 1 kali.
               - Cukup keluarkan 1 entri dan 1 'box_2d' yang membungkus SATU unit paling jelas/depan/paling dekat label harga, lalu catat jumlah kemasan identik tersebut pada 'facing_count'.
               - SEBALIKNYA, jika merek sama tetapi VARIAN RASA berbeda (mis. Full Cream vs Cokelat) atau UKURAN berbeda (mis. 250ml vs 1000ml), itu adalah SKU BERBEDA dan WAJIB dideteksi masing-masing.
            3. ANTI-HALUSINASI (JANGAN PAKSA SCAN PRODUK TIDAK JELAS):
               - Jika sebuah produk di pinggir/belakang terlalu buram, tertutup, gelap, atau terpotong parah sehingga merek/variannya tidak bisa dipastikan secara visual, LEWATI SAJA dan hitung jumlahnya di 'skipped_obscured_count'.
               - DILARANG mengarang nama merek atau membuat item generik seperti "Minuman Botol" atau "Snack Tidak Jelas".
            4. AKURASI HARGA (BUKTI OCR):
               - Di rak minimarket Indonesia, label harga umumnya berada pada rel rak TEPAT DI BAWAH produk (atau tepat di atasnya). Cocokkan posisi horizontal produk dengan label harganya secara teliti.
               - Salin teks angka harga yang kamu baca persis ke 'price_evidence' (contoh: "Rp 19.500" atau "DISKON Rp 7.800"), lalu tulis angka Rupiah finalnya ke 'price_idr' dan set 'is_price_estimated': false.
               - Jika ada harga coret dan harga diskon final, gunakan HARGA FINAL yang berlaku.
               - Jika label harga benar-benar tidak ada atau terlalu buram untuk dibaca, wajib set 'price_evidence': null, 'is_price_estimated': true, dan berikan estimasi harga wajar minimarket Indonesia.
            5. AKURASI TAKARAN BERSIH:
               - Baca netto kemasan dalam 'ml', 'g', atau 'pcs'. Konversikan 1L -> 1000 ml, 1.5L -> 1500 ml, 0.5kg -> 500 g.
            6. AKURASI KOMPOSISI GIZI (KHUSUS 'food_beverage'; NOL UNTUK 'non_food'):
               - Jika 'product_category' = 'food_beverage': berikan gula (gram), protein (gram), dan kalori (kcal) untuk 1 KEMASAN UTUH berdasarkan data label BPOM resmi produk Indonesia. WAJIB kalikan dengan jumlah sajian per kemasan! Contoh: Susu UHT Full Cream 1000ml = 4 sajian x 250ml -> gula 48g, protein 32g, kalori 600 kcal (BUKAN 12g/8g/150kcal). Air mineral murni -> 0g gula, 0g protein, 0 kcal.
               - Jika 'product_category' = 'non_food' (sampo, sabun, deterjen, tisu, dll.): JANGAN mengarang nilai gizi; wajib set 'sugar_g_per_pack': 0, 'protein_g_per_pack': 0, 'calories_kcal_per_pack': 0, 'is_nutrition_estimated': false, dan fokuskan 'short_insight' pada perbandingan harga per 100ml/g/pcs serta promo.
            7. KOORDINAT 'box_2d':
               - Berikan [ymin, xmin, ymax, xmax] skala 0..1000 yang presisi membungkus fisik SATU kemasan produk (bukan deretan seluruh duplikatnya).
            8. Gunakan Bahasa Indonesia yang natural, faktual, dan ringkas (maks 12 kata untuk 'short_insight'). Kembalikan JSON sesuai skema tanpa teks tambahan.
        """.trimIndent()

        val inputContent = content {
            image(optimizedBitmap)
            text(promptText)
        }

        val jsonText = runWithFallback(onFallback = {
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
            buffer.toString()
        }

        if (jsonText.isBlank()) {
            throw IllegalStateException("AI mengembalikan respons kosong. Silakan foto ulang rak dengan pencahayaan lebih jelas.")
        }

        onStageText("Menyaring duplikat & menghitung per 100ml/g...")
        return parseResponse(jsonText)
    }

    internal fun parseResponse(jsonString: String): GeminiShelfResponse {
        Log.d(TAG, "Gemini JSON response (${jsonString.length} chars)")
        val cleaned = extractJsonObject(jsonString)
        val root = JSONObject(cleaned)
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
            reportedSkippedObscured = reportedSkipped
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

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        onFallback: () -> Unit,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        onFallback()
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }
}
