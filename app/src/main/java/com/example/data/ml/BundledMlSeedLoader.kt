package com.example.data.ml

import android.content.Context
import android.util.Log
import com.example.data.local.LocalRakLensRepository
import com.example.data.local.VisualProductEmbeddingRow
import com.example.domain.IndonesianProductCatalog
import com.example.model.NetUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.util.zip.GZIPInputStream

private const val TAG = "BundledMlSeedLoader"
private const val PREFS_NAME = "raklens_ml_seed_prefs"
private const val KEY_SEED_VERSION = "bundled_visual_seed_version"
private const val CURRENT_SEED_VERSION = 4

/**
 * Loads pre-trained MobileNetV3 Int8 visual fingerprints and the expanded offline Open Food Facts
 * Indonesia catalog bundled in `app/src/main/assets/` (gzipped for tiny APK footprint) so on-device
 * ML is pre-trained on hundreds of Indonesian retail SKUs starting from Scan #1!
 */
object BundledMlSeedLoader {

    const val ASSET_OFF_CATALOG_GZ = "indonesia_off_catalog.json.gz"
    const val ASSET_OFF_CATALOG_LEGACY = "indonesia_off_catalog.json"
    const val ASSET_VISUAL_EMBEDDINGS_GZ = "visual_seed_embeddings.json.gz"
    const val ASSET_VISUAL_EMBEDDINGS_LEGACY = "visual_seed_embeddings.json"

    @Volatile
    private var cachedOffProfiles: List<IndonesianProductCatalog.NutritionProfile>? = null

    private fun readAssetTextAuto(context: Context, gzName: String, legacyName: String): String {
        val assets = context.applicationContext.assets
        val names = assets.list("").orEmpty().toSet()
        return when {
            gzName in names -> GZIPInputStream(assets.open(gzName)).bufferedReader(Charsets.UTF_8).use { it.readText() }
            legacyName in names -> assets.open(legacyName).bufferedReader(Charsets.UTF_8).use { it.readText() }
            else -> ""
        }
    }

    suspend fun loadBundledOffCatalogProfiles(context: Context): List<IndonesianProductCatalog.NutritionProfile> {
        cachedOffProfiles?.let { return it }
        return withContext(Dispatchers.IO) {
            val loaded = runCatching {
                val raw = readAssetTextAuto(context, ASSET_OFF_CATALOG_GZ, ASSET_OFF_CATALOG_LEGACY)
                if (raw.isBlank()) emptyList() else parseCatalogProfilesJson(raw)
            }.onFailure { err ->
                Log.w(TAG, "Bundled OFF Indonesia catalog not loaded: ${err.message}")
            }.getOrDefault(emptyList())

            if (loaded.isNotEmpty()) {
                cachedOffProfiles = loaded
                Log.i(TAG, "Loaded ${loaded.size} offline Indonesian catalog profiles from assets")
            }
            loaded
        }
    }

    suspend fun ensureBundledVisualEmbeddingsSeeded(
        context: Context,
        localRepository: LocalRakLensRepository
    ): Int = withContext(Dispatchers.IO) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val existingCount = runCatching {
            localRepository.getActiveEmbeddingsForModel(OnDeviceVisualEmbedder.MODEL_MOBILENET_V3_SMALL).size
        }.getOrDefault(0)
        val savedVersion = prefs.getInt(KEY_SEED_VERSION, 0)
        if (savedVersion >= CURRENT_SEED_VERSION && existingCount > 0) {
            Log.i(TAG, "Visual ML seed v$savedVersion already active ($existingCount embeddings in Room)")
            return@withContext 0
        }

        val rows = runCatching {
            val raw = readAssetTextAuto(context, ASSET_VISUAL_EMBEDDINGS_GZ, ASSET_VISUAL_EMBEDDINGS_LEGACY)
            if (raw.isBlank()) emptyList() else parseVisualSeedEmbeddingsJson(raw)
        }.onFailure { err ->
            Log.w(TAG, "Bundled visual seed embeddings not loaded: ${err.message}")
        }.getOrDefault(emptyList())

        if (rows.isNotEmpty()) {
            // Upsert in chunks of 150 so SQLite transactions stay fast & responsive
            rows.chunked(150).forEach { chunk ->
                localRepository.upsertVisualEmbeddings(chunk)
            }
            prefs.edit().putInt(KEY_SEED_VERSION, CURRENT_SEED_VERSION).apply()
            Log.i(TAG, "Auto-seeded ${rows.size} pre-trained MobileNetV3 Int8 visual fingerprints into Room DB (v$CURRENT_SEED_VERSION)")
        }
        rows.size
    }

    internal fun parseCatalogProfilesJson(rawJson: String): List<IndonesianProductCatalog.NutritionProfile> {
        val arr = runCatching { JSONArray(rawJson) }.getOrNull() ?: return emptyList()
        val out = ArrayList<IndonesianProductCatalog.NutritionProfile>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val name = obj.optString("canonicalName").trim()
            if (name.length < 3) continue
            val reqArr = obj.optJSONArray("requiredTokens") ?: continue
            val reqTokens = buildList {
                for (j in 0 until reqArr.length()) {
                    val tok = reqArr.optString(j).trim().lowercase()
                    if (tok.isNotBlank()) add(tok)
                }
            }
            if (reqTokens.size < 2) continue

            val sugar = obj.optDouble("sugarPer100", Double.NaN)
            val protein = obj.optDouble("proteinPer100", Double.NaN)
            val kcal = obj.optDouble("caloriesPer100", Double.NaN)
            if (!sugar.isFinite() || !protein.isFinite() || !kcal.isFinite()) continue

            fun optNullable(key: String): Double? {
                if (!obj.has(key) || obj.isNull(key)) return null
                return obj.optDouble(key, Double.NaN).takeIf { it.isFinite() && it >= 0.0 }
            }

            out.add(
                IndonesianProductCatalog.NutritionProfile(
                    canonicalName = name,
                    unit = NetUnit.fromRaw(obj.optString("unit", "g")),
                    requiredTokens = reqTokens,
                    sugarPer100 = sugar,
                    proteinPer100 = protein,
                    caloriesPer100 = kcal,
                    fatPer100 = optNullable("fatPer100"),
                    saturatedFatPer100 = optNullable("saturatedFatPer100"),
                    carbsPer100 = optNullable("carbsPer100"),
                    sodiumMgPer100 = optNullable("sodiumMgPer100"),
                    fiberPer100 = optNullable("fiberPer100"),
                    servingSizeMlOrG = optNullable("defaultNetValue"),
                    ingredientsText = if (obj.isNull("ingredientsText")) null else obj.optString("ingredientsText").trim().takeIf { it.isNotBlank() },
                    barcode = if (obj.isNull("barcode")) null else obj.optString("barcode").trim().takeIf { it.isNotBlank() },
                    sourceNote = "Open Food Facts Indonesia (ODbL / CC-BY-SA, offline)"
                )
            )
        }
        return out
    }

    internal fun parseVisualSeedEmbeddingsJson(rawJson: String): List<VisualProductEmbeddingRow> {
        val arr = runCatching { JSONArray(rawJson) }.getOrNull() ?: return emptyList()
        val now = System.currentTimeMillis()
        val out = ArrayList<VisualProductEmbeddingRow>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optString("id").trim()
            val productKey = obj.optString("productKey").trim()
            val canonicalName = obj.optString("canonicalName").trim()
            val model = obj.optString("embeddingModel").trim()
            val vectorFormat = obj.optString("vectorFormat", "float32").trim().lowercase()
            val b64 = obj.optString("embeddingBase64").trim()
            val rawBytes = OnDeviceVisualEmbedder.fromBase64(b64)
            if (id.isBlank() || productKey.length < 3 || canonicalName.length < 2 || model.isBlank() || rawBytes.size < 32) {
                continue
            }
            val storedBytes = if (vectorFormat == "int8") {
                OnDeviceVisualEmbedder.wrapRawInt8SeedBytes(rawBytes)
            } else {
                rawBytes
            }
            out.add(
                VisualProductEmbeddingRow(
                    id = id,
                    productKey = productKey,
                    brand = obj.optString("brand").trim(),
                    canonicalName = canonicalName,
                    netContentValue = obj.optDouble("netContentValue", 250.0).coerceAtLeast(1.0),
                    netContentUnit = obj.optString("netContentUnit", "g"),
                    category = obj.optString("category", "FOOD_BEVERAGE"),
                    sugarGPerPack = obj.optDouble("sugarGPerPack", 0.0).coerceAtLeast(0.0),
                    proteinGPerPack = obj.optDouble("proteinGPerPack", 0.0).coerceAtLeast(0.0),
                    caloriesKcalPerPack = obj.optDouble("caloriesKcalPerPack", 0.0).coerceAtLeast(0.0),
                    isNutritionVerified = obj.optBoolean("isNutritionVerified", true),
                    nutritionSource = "OPEN_FOOD_FACTS",
                    embeddingModel = model,
                    embeddingBytes = storedBytes,
                    sampleCount = obj.optInt("sampleCount", 5).coerceIn(1, 500),
                    lastPriceIdr = 0.0,
                    updatedAtMillis = now,
                    isSyncedToCloud = true,
                    isFlaggedWrong = false
                )
            )
        }
        return out
    }
}
