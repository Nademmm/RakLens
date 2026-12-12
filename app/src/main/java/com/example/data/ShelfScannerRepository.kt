package com.example.data

import android.graphics.Bitmap
import android.util.Log
import com.example.model.BoundingBox
import com.example.model.GeminiShelfResponse
import com.example.model.NetUnit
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
private const val PRIMARY_TIMEOUT_MS = 25_000L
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
            "name" to Schema.string(description = "Clear Indonesian retail product name and variant, e.g. Ultra Milk Full Cream 250ml"),
            "price_idr" to Schema.double(
                description = "Price in Indonesian Rupiah read from shelf tag, or realistic typical Indonesian minimarket price if no tag is visible",
                nullable = true
            ),
            "is_price_estimated" to Schema.boolean(description = "True if price tag was not clearly visible in the photo and had to be estimated"),
            "net_content_value" to Schema.double(description = "Numeric volume or weight per single unit/pack, e.g. 250, 450, 68"),
            "net_content_unit" to Schema.enumeration(
                values = listOf("ml", "g", "pcs"),
                description = "Measurement unit of net content"
            ),
            "promo_label_seen" to Schema.string(
                description = "Exact promo text seen on tag or pack such as Beli 2 Rp 12.000 or Diskon 15%, or null if none",
                nullable = true
            ),
            "sugar_g_per_pack" to Schema.double(description = "Total sugar in grams per pack/bottle based on label or accurate Indonesian product nutrition data"),
            "protein_g_per_pack" to Schema.double(description = "Total protein in grams per pack/bottle"),
            "calories_kcal_per_pack" to Schema.double(description = "Total energy in kcal per pack/bottle"),
            "is_nutrition_estimated" to Schema.boolean(description = "True if nutrition facts panel was not readable in photo and nutritional values were estimated"),
            "box_2d" to Schema.array(
                items = Schema.integer(),
                description = "Exact bounding box [ymin, xmin, ymax, xmax] normalized 0 to 1000 around the product packaging"
            ),
            "short_insight" to Schema.string(description = "Concise insight in natural Bahasa Indonesia, max 12 words")
        ),
        optionalProperties = listOf("price_idr", "promo_label_seen")
    )

    private val shelfResponseSchema = Schema.obj(
        properties = mapOf(
            "shelf_summary" to Schema.string(
                description = "1-2 punchy sentences in natural Bahasa Indonesia summarizing the smartest buy and any fake promo or high sugar warning"
            ),
            "products" to Schema.array(
                items = productItemSchema,
                description = "List of all visible packaged food, beverage, snack, dairy, or retail items detected anywhere in the photo (up to 10 items)"
            )
        )
    )

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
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
            generationConfig = buildConfig(ThinkingLevel.MINIMAL)
        )
    }

    suspend fun analyzeShelfImage(
        bitmap: Bitmap,
        onStageText: (String) -> Unit
    ): GeminiShelfResponse {
        val optimizedBitmap = ImageUtils.compressForTransport(bitmap)

        val promptText = """
            Kamu adalah analis ritel minimarket Indonesia (Indomaret/Alfamart) yang sangat teliti dan fleksibel.
            Analisis foto ini dan deteksi SEMUA produk makanan, minuman, snack, susu, botol, kaleng, kotak, atau barang kemasan ritel yang terlihat di rak, meja, atau tangan (1 hingga 10 item).

            Aturan ketat:
            1. Deteksi produk walaupun hanya ada 1 item, walaupun tidak berada di rak toko, atau walaupun mereknya bukan merek Indonesia. Jangan mengembalikan daftar kosong selama ada kemasan makanan/minuman/produk ritel yang terlihat.
            2. Gunakan Bahasa Indonesia yang natural dan ringkas untuk 'shelf_summary' dan 'short_insight' (maksimal 12 kata per short_insight). Jika memang sama sekali tidak ada produk makanan/minuman/ritel di foto, jelaskan singkat apa yang terlihat di 'shelf_summary'.
            3. Baca harga (dalam Rupiah/IDR) dari label harga di rak jika terlihat. Jika label harga tidak terlihat atau buram, berikan estimasi harga wajar minimarket Indonesia dan set 'is_price_estimated': true.
            4. Identifikasi ukuran bersih ('net_content_value' dan 'net_content_unit': 'ml', 'g', atau 'pcs') dari kemasan atau perkiraan ukuran standar kemasan tersebut.
            5. Catat teks promo jika ada tag promo/hemat ('promo_label_seen'), jika tidak ada isi null.
            6. Ekstrak gula (gram), protein (gram), dan kalori (kcal) per 1 kemasan utuh. Set 'is_nutrition_estimated': true jika tabel gizi tidak terbaca langsung di foto.
            7. Untuk 'box_2d', berikan koordinat bounding box [ymin, xmin, ymax, xmax] dalam skala 0 sampai 1000 yang membungkus fisik produk tersebut secara presisi.
            8. Kembalikan JSON sesuai skema tanpa teks tambahan.
        """.trimIndent()

        val inputContent = content {
            image(optimizedBitmap)
            text(promptText)
        }

        val jsonText = runWithFallback { model ->
            onStageText("Mendeteksi produk di rak...")
            val buffer = StringBuilder()
            var stageUpdatedToRead = false
            var stageUpdatedToMath = false

            model.generateContentStream(inputContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    val len = buffer.length
                    if (!stageUpdatedToRead && len > 120) {
                        stageUpdatedToRead = true
                        onStageText("Membaca harga & takaran bersih...")
                    } else if (!stageUpdatedToMath && len > 450) {
                        stageUpdatedToMath = true
                        onStageText("Menghitung perbandingan per 100ml/g...")
                    }
                }
            }
            buffer.toString()
        }

        if (jsonText.isBlank()) {
            throw IllegalStateException("AI mengembalikan respons kosong. Silakan foto ulang rak dengan pencahayaan lebih jelas.")
        }

        onStageText("Menghitung perbandingan per 100ml/g...")
        return parseResponse(jsonText)
    }

    private fun parseResponse(jsonString: String): GeminiShelfResponse {
        Log.d(TAG, "Gemini JSON response (${jsonString.length} chars)")
        val root = JSONObject(jsonString)
        val summary = root.optString(
            "shelf_summary",
            "Tidak ada produk kemasan yang terdeteksi pada foto ini."
        )
        val arr = root.optJSONArray("products")
        if (arr == null || arr.length() == 0) {
            return GeminiShelfResponse(
                products = emptyList(),
                shelfSummary = summary
            )
        }

        val items = mutableListOf<RawShelfProduct>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optString("id").ifBlank { "prod_${i + 1}" }
            val name = obj.optString("name").ifBlank { "Produk ${i + 1}" }

            val rawPrice = if (obj.isNull("price_idr")) 0.0 else obj.optDouble("price_idr", 0.0)
            val isPriceEstimated = obj.optBoolean("is_price_estimated", rawPrice <= 0.0) || rawPrice <= 0.0
            val safePrice = if (rawPrice > 0.0) rawPrice else 10000.0

            val netValue = obj.optDouble("net_content_value", 250.0).let {
                if (it > 0.0) it else 250.0
            }
            val netUnit = NetUnit.fromRaw(obj.optString("net_content_unit", "ml"))
            val promoSeen = if (obj.isNull("promo_label_seen")) null else obj.optString("promo_label_seen").takeIf { it.isNotBlank() }

            val sugar = obj.optDouble("sugar_g_per_pack", 0.0).coerceAtLeast(0.0)
            val protein = obj.optDouble("protein_g_per_pack", 0.0).coerceAtLeast(0.0)
            val calories = obj.optDouble("calories_kcal_per_pack", 0.0).coerceAtLeast(0.0)
            val isNutritionEstimated = obj.optBoolean("is_nutrition_estimated", true)

            val boxArr = obj.optJSONArray("box_2d")
            val box = if (boxArr != null && boxArr.length() >= 4) {
                BoundingBox(
                    ymin = boxArr.optInt(0, 100),
                    xmin = boxArr.optInt(1, 100),
                    ymax = boxArr.optInt(2, 400),
                    xmax = boxArr.optInt(3, 400)
                )
            } else {
                // Reasonable non-overlapping fallback grid if a box array is malformed
                val col = i % 3
                val row = i / 3
                BoundingBox(
                    ymin = (100 + row * 300).coerceAtMost(700),
                    xmin = (80 + col * 300).coerceAtMost(700),
                    ymax = (380 + row * 300).coerceAtMost(950),
                    xmax = (340 + col * 300).coerceAtMost(950)
                )
            }

            val shortInsight = obj.optString("short_insight").ifBlank {
                "Perbandingan unit dihitung otomatis."
            }

            items.add(
                RawShelfProduct(
                    id = id,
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
                    shortInsight = shortInsight
                )
            )
        }

        return GeminiShelfResponse(
            products = items,
            shelfSummary = summary
        )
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
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }
}
