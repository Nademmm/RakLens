package com.example.data

import android.util.Log
import com.example.model.NetUnit
import com.example.model.NutritionDetails
import com.example.model.NutritionSource
import com.example.model.RawShelfProduct
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

private const val TAG = "OpenFoodFactsClient"

/**
 * Live fallback lookup against the public Open Food Facts database (id.openfoodfacts.org),
 * providing real back-of-pack nutrition facts, ingredients lists, and EAN barcodes for thousands
 * of Indonesian and international retail food & beverage SKUs not present in the local/cloud catalog.
 */
class OpenFoodFactsClient(
    private val httpClient: OkHttpClient = defaultClient()
) {
    // ConcurrentHashMap forbids null values on JVM/Android; wrap entries in a non-null sealed type.
    private sealed interface CacheEntry {
        data class Hit(val result: OffLookupResult) : CacheEntry
        data object Miss : CacheEntry
    }

    private sealed interface FetchOutcome {
        data class Found(val result: OffLookupResult) : FetchOutcome
        data object NotFound : FetchOutcome
        data object TransientError : FetchOutcome
    }

    private val memoryCache = ConcurrentHashMap<String, CacheEntry>()
    // Limit parallel queries to Open Food Facts search API to avoid HTTP 503 rate limiting.
    private val concurrencyLimit = Semaphore(permits = 2)

    data class OffLookupResult(
        val sugarPer100: Double,
        val proteinPer100: Double,
        val caloriesPer100: Double,
        val fatPer100: Double?,
        val saturatedFatPer100: Double?,
        val carbsPer100: Double?,
        val sodiumMgPer100: Double?,
        val fiberPer100: Double?,
        val servingSizeText: String?,
        val ingredientsText: String?,
        val barcode: String?,
        val matchedProductName: String
    )

    suspend fun enrichProduct(product: RawShelfProduct): RawShelfProduct {
        if (!product.category.supportsNutrition || product.isNutritionVerified) return product
        if (product.netContentUnit == NetUnit.PCS) return product

        val cacheKey = buildQueryKey(product.brand, product.name)
        if (cacheKey.isBlank()) return product

        return try {
            val cached = memoryCache[cacheKey]
            val match = when (cached) {
                is CacheEntry.Hit -> cached.result
                is CacheEntry.Miss -> null
                null -> {
                    val outcome = concurrencyLimit.withPermit {
                        fetchFromApi(cacheKey, product.brand, product.name)
                    }
                    when (outcome) {
                        is FetchOutcome.Found -> {
                            memoryCache[cacheKey] = CacheEntry.Hit(outcome.result)
                            outcome.result
                        }
                        FetchOutcome.NotFound -> {
                            memoryCache[cacheKey] = CacheEntry.Miss
                            null
                        }
                        FetchOutcome.TransientError -> null
                    }
                }
            }
            if (match != null) applyLookupResult(product, match) else product
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Open Food Facts enrichment safely skipped for '${product.name}': ${e.message}")
            product
        }
    }

    data class BarcodeProductInfo(
        val barcode: String,
        val brand: String,
        val name: String,
        val netValue: Double?,
        val netUnit: NetUnit?,
        val nutrition: OffLookupResult?
    )

    sealed interface BarcodeOutcome {
        data class Found(val info: BarcodeProductInfo) : BarcodeOutcome
        data object NotFound : BarcodeOutcome
        data object Failed : BarcodeOutcome
    }

    /** Exact lookup by EAN/UPC barcode. No AI involved, so it never consumes Gemini quota. */
    suspend fun lookupByBarcode(code: String): BarcodeOutcome = withContext(Dispatchers.IO) {
        val clean = code.trim()
        if (!clean.matches(Regex("""\d{8,14}"""))) return@withContext BarcodeOutcome.NotFound
        try {
            val url = "https://world.openfoodfacts.org/api/v2/product/$clean.json".toHttpUrl().newBuilder()
                .addQueryParameter(
                    "fields",
                    "code,product_name,product_name_id,brands,quantity,nutriments,ingredients_text_id,ingredients_text,serving_size"
                )
                .build()
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "RakLensAndroid/1.0 (https://github.com/Nademmm/RakLens)")
                .get()
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (response.code == 404) return@withContext BarcodeOutcome.NotFound
                if (!response.isSuccessful) {
                    Log.w(TAG, "Open Food Facts barcode HTTP ${response.code} for $clean")
                    return@withContext BarcodeOutcome.Failed
                }
                val body = response.body?.string().orEmpty()
                val info = parseBarcodeProduct(body, clean)
                if (info != null) BarcodeOutcome.Found(info) else BarcodeOutcome.NotFound
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Open Food Facts barcode lookup failed for $clean: ${e.message}")
            BarcodeOutcome.Failed
        }
    }

    internal fun parseBarcodeProduct(jsonBody: String, code: String): BarcodeProductInfo? {
        val root = try {
            JSONObject(jsonBody)
        } catch (_: Exception) {
            return null
        }
        if (root.optInt("status", 0) != 1) return null
        val obj = root.optJSONObject("product") ?: return null

        val name = obj.optString("product_name_id").trim()
            .ifBlank { obj.optString("product_name").trim() }
        if (name.isBlank()) return null
        val brand = obj.optString("brands").split(',').firstOrNull()?.trim().orEmpty()
        val quantity = parseQuantity(obj.optString("quantity"))
        val nutrition = obj.optJSONObject("nutriments")?.let { parseNutritionBlock(obj, it, name, code) }

        return BarcodeProductInfo(
            barcode = code,
            brand = brand,
            name = name,
            netValue = quantity?.first,
            netUnit = quantity?.second,
            nutrition = nutrition
        )
    }

    private fun parseNutritionBlock(
        obj: JSONObject,
        nutriments: JSONObject,
        name: String,
        code: String
    ): OffLookupResult? {
        val kcal = optPositiveOrZero(nutriments, "energy-kcal_100g")
            ?: optPositiveOrZero(nutriments, "energy-kcal_value")
            ?: return null
        val sugar = optPositiveOrZero(nutriments, "sugars_100g") ?: return null
        val protein = optPositiveOrZero(nutriments, "proteins_100g") ?: 0.0
        if (kcal > 950.0 || sugar > 100.0 || protein > 100.0) return null

        val ingredients = obj.optString("ingredients_text_id").trim()
            .ifBlank { obj.optString("ingredients_text").trim() }
            .takeIf { it.isNotBlank() }
            ?.take(1000)
        val sodiumG = optPositiveOrZero(nutriments, "sodium_100g")
            ?: optPositiveOrZero(nutriments, "salt_100g")?.div(2.5)
        return OffLookupResult(
            sugarPer100 = sugar,
            proteinPer100 = protein,
            caloriesPer100 = kcal,
            fatPer100 = optPositiveOrZero(nutriments, "fat_100g"),
            saturatedFatPer100 = optPositiveOrZero(nutriments, "saturated-fat_100g"),
            carbsPer100 = optPositiveOrZero(nutriments, "carbohydrates_100g"),
            sodiumMgPer100 = sodiumG?.times(1000.0),
            fiberPer100 = optPositiveOrZero(nutriments, "fiber_100g"),
            servingSizeText = obj.optString("serving_size").trim().takeIf { it.isNotBlank() },
            ingredientsText = ingredients,
            barcode = code,
            matchedProductName = name
        )
    }

    /** Parses OFF `quantity` text such as "250 ml", "1,5 L", or "12 fl oz". Multipacks ("6 x 250 ml") are ambiguous, so null. */
    internal fun parseQuantity(raw: String?): Pair<Double, NetUnit>? {
        val text = raw?.lowercase()?.trim().orEmpty()
        if (text.isBlank() || Regex("""\d\s*[x\u00d7]\s*\d""").containsMatchIn(text)) return null
        val match = Regex("""(\d+(?:[.,]\d+)?)\s*(fl\s*\.?\s*oz|oz|lbs?|kg|gram|gr|g|liter|litre|l|ml|cl|pcs)\b""").find(text) ?: return null
        val value = match.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
        if (value <= 0.0) return null
        val unitToken = match.groupValues[2].replace(Regex("\\s+"), " ").trim()
        return when {
            unitToken.startsWith("fl") -> value to NetUnit.FL_OZ
            unitToken == "oz" -> value to NetUnit.OZ
            unitToken == "lb" || unitToken == "lbs" -> value to NetUnit.LB
            unitToken == "kg" -> value * 1000.0 to NetUnit.G
            unitToken in setOf("gram", "gr", "g") -> value to NetUnit.G
            unitToken in setOf("liter", "litre", "l") -> value * 1000.0 to NetUnit.ML
            unitToken == "cl" -> value * 10.0 to NetUnit.ML
            unitToken == "ml" -> value to NetUnit.ML
            else -> value to NetUnit.PCS
        }
    }

    private suspend fun fetchFromApi(
        query: String,
        brand: String,
        productName: String
    ): FetchOutcome = withContext(Dispatchers.IO) {
        val endpoints = listOf(
            "https://search.openfoodfacts.org/search".toHttpUrl().newBuilder()
                .addQueryParameter("q", query)
                .addQueryParameter("page_size", "6")
                .addQueryParameter(
                    "fields",
                    "code,product_name,brands,quantity,nutriments,ingredients_text_id,ingredients_text,serving_size"
                )
                .build(),
            "https://world.openfoodfacts.org/cgi/search.pl".toHttpUrl().newBuilder()
                .addQueryParameter("search_terms", query)
                .addQueryParameter("search_simple", "1")
                .addQueryParameter("action", "process")
                .addQueryParameter("json", "1")
                .addQueryParameter("page_size", "6")
                .addQueryParameter(
                    "fields",
                    "code,product_name,brands,quantity,nutriments,ingredients_text_id,ingredients_text,serving_size"
                )
                .build()
        )
        var sawTransient = false
        for (url in endpoints) {
            try {
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", "RakLensAndroid/1.0 (https://github.com/Nademmm/RakLens)")
                    .get()
                    .build()

                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        Log.w(TAG, "Open Food Facts HTTP ${response.code} (${url.host}) for '$query'")
                        sawTransient = true
                        return@use
                    }
                    val body = response.body?.string().orEmpty()
                    if (body.isBlank()) return@withContext FetchOutcome.NotFound
                    val best = parseBestCandidate(body, brand, productName)
                    return@withContext if (best != null) FetchOutcome.Found(best) else FetchOutcome.NotFound
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Open Food Facts lookup skipped (${url.host}) for '$query': ${e.message}")
                sawTransient = true
            }
        }
        if (sawTransient) FetchOutcome.TransientError else FetchOutcome.NotFound
    }

    internal fun parseBestCandidate(
        jsonBody: String,
        targetBrand: String,
        targetName: String
    ): OffLookupResult? {
        val root = try {
            JSONObject(jsonBody)
        } catch (_: Exception) {
            return null
        }
        val products = root.optJSONArray("hits") ?: root.optJSONArray("products") ?: return null
        if (products.length() == 0) return null

        val targetTokens = tokenize("$targetBrand $targetName")
        val brandTokens = tokenize(targetBrand)
        if (targetTokens.isEmpty()) return null

        var bestScore = 0.0
        var bestResult: OffLookupResult? = null

        for (i in 0 until products.length()) {
            val obj = products.optJSONObject(i) ?: continue
            val nutriments = obj.optJSONObject("nutriments") ?: continue

            val kcal = optPositiveOrZero(nutriments, "energy-kcal_100g")
                ?: optPositiveOrZero(nutriments, "energy-kcal_value")
                ?: continue
            val sugar = optPositiveOrZero(nutriments, "sugars_100g") ?: continue
            val protein = optPositiveOrZero(nutriments, "proteins_100g") ?: 0.0

            // Basic physical validity check on OFF crowd data
            if (kcal > 950.0 || sugar > 100.0 || protein > 100.0) continue

            val offName = obj.optString("product_name").trim()
            val offBrands = obj.optString("brands").trim()
            val candidateTokens = tokenize("$offBrands $offName")
            if (candidateTokens.isEmpty()) continue

            // Require at least one brand token match when brand is known
            if (brandTokens.isNotEmpty() && brandTokens.none { it in candidateTokens }) continue

            val overlap = targetTokens.intersect(candidateTokens).size.toDouble()
            val coverage = overlap / targetTokens.size.toDouble()
            if (coverage < 0.45) continue

            val ingredients = obj.optString("ingredients_text_id").trim()
                .ifBlank { obj.optString("ingredients_text").trim() }
                .takeIf { it.isNotBlank() }
                ?.take(1000)

            var score = coverage * 100.0
            if (ingredients != null) score += 15.0
            if (obj.optString("code").isNotBlank()) score += 5.0

            if (score > bestScore) {
                bestScore = score
                val sodiumG = optPositiveOrZero(nutriments, "sodium_100g")
                    ?: optPositiveOrZero(nutriments, "salt_100g")?.div(2.5)
                bestResult = OffLookupResult(
                    sugarPer100 = sugar,
                    proteinPer100 = protein,
                    caloriesPer100 = kcal,
                    fatPer100 = optPositiveOrZero(nutriments, "fat_100g"),
                    saturatedFatPer100 = optPositiveOrZero(nutriments, "saturated-fat_100g"),
                    carbsPer100 = optPositiveOrZero(nutriments, "carbohydrates_100g"),
                    sodiumMgPer100 = sodiumG?.times(1000.0),
                    fiberPer100 = optPositiveOrZero(nutriments, "fiber_100g"),
                    servingSizeText = obj.optString("serving_size").trim().takeIf { it.isNotBlank() },
                    ingredientsText = ingredients,
                    barcode = obj.optString("code").trim().takeIf { it.isNotBlank() },
                    matchedProductName = offName.ifBlank { targetName }
                )
            }
        }

        return bestResult
    }

    internal fun applyLookupResult(
        product: RawShelfProduct,
        result: OffLookupResult
    ): RawShelfProduct {
        val metricNet = product.netContentUnit.toMetricMlOrG(product.netContentValue.coerceAtLeast(1.0))
        val factor = metricNet / 100.0
        val sugar = round1(result.sugarPer100 * factor)
        val protein = round1(result.proteinPer100 * factor)
        val calories = (result.caloriesPer100 * factor).roundToInt().toDouble()

        val details = NutritionDetails(
            fatGPerPack = result.fatPer100?.let { round1(it * factor) },
            saturatedFatGPerPack = result.saturatedFatPer100?.let { round1(it * factor) },
            carbsGPerPack = result.carbsPer100?.let { round1(it * factor) },
            sodiumMgPerPack = result.sodiumMgPer100?.let { (it * factor).roundToInt().toDouble() },
            fiberGPerPack = result.fiberPer100?.let { round1(it * factor) },
            servingSizeText = result.servingSizeText,
            ingredientsText = result.ingredientsText,
            barcode = result.barcode,
            sourceNote = "Data Label Kemasan dari Open Food Facts (${result.matchedProductName})"
        )

        return product.copy(
            sugarGPerPack = sugar,
            proteinGPerPack = protein,
            caloriesKcalPerPack = calories,
            isNutritionEstimated = false,
            isNutritionVerified = true,
            nutritionSource = NutritionSource.OPEN_FOOD_FACTS,
            nutritionDetails = details
        )
    }

    private fun buildQueryKey(brand: String, name: String): String {
        val cleaned = "$brand $name"
            .lowercase()
            .replace(Regex("""\b\d+(?:[.,]\d+)?\s*(?:fl\s*\.?\s*oz|oz|lbs?|ml|l|liter|g|gr|gram|kg|pcs)\b"""), " ")
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .split(Regex("\\s+"))
            .filter { it.length >= 2 }
            .distinct()
            .take(5)
            .joinToString(" ")
        return cleaned.trim()
    }

    private fun tokenize(raw: String): Set<String> {
        return raw.lowercase()
            .replace(Regex("""\b\d+(?:[.,]\d+)?\s*(?:fl\s*\.?\s*oz|oz|lbs?|ml|l|liter|g|gr|gram|kg|pcs)\b"""), " ")
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .split(Regex("\\s+"))
            .filter { it.length >= 2 && it !in setOf("uht", "minuman", "makanan", "botol", "kotak", "kemasan") }
            .toSet()
    }

    private fun optPositiveOrZero(obj: JSONObject, key: String): Double? {
        if (!obj.has(key) || obj.isNull(key)) return null
        val v = obj.optDouble(key, Double.NaN)
        return if (v.isFinite() && v >= 0.0) v else null
    }

    private fun round1(v: Double): Double = (v * 10.0).roundToInt() / 10.0

    companion object {
        private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .callTimeout(5, TimeUnit.SECONDS)
            .build()
    }
}
