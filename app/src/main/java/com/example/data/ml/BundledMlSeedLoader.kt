package com.example.data.ml

import android.content.Context
import android.util.Log
import com.example.data.local.LocalRakLensRepository
import com.example.data.local.VisualProductEmbeddingRow
import com.example.domain.IndonesianProductCatalog
import com.example.domain.NonFoodIndonesianCatalog
import com.example.model.NetUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.zip.GZIPInputStream

private const val TAG = "BundledMlSeedLoader"
private const val PREFS_NAME = "raklens_ml_seed_prefs"
private const val KEY_SEED_VERSION = "bundled_visual_seed_version"
private const val CURRENT_SEED_VERSION = 10

data class VisualSeedGuard(
    val hsv12: FloatArray?,
    val strictMargin: Boolean
)

/**
 * Loads pre-trained MobileNetV3 Int8 visual fingerprints, packaging HSV color & confusion guards,
 * and the expanded sanitized Indonesian catalog bundled in `app/src/main/assets/`.
 */
object BundledMlSeedLoader {

    const val ASSET_OFF_CATALOG_GZ = "indonesia_off_catalog.json.gz"
    const val ASSET_OFF_CATALOG_LEGACY = "indonesia_off_catalog.json"
    const val ASSET_NONFOOD_CATALOG_GZ = "indonesia_nonfood_catalog.json.gz"
    const val ASSET_NONFOOD_CATALOG_PLAIN = "indonesia_nonfood_catalog.json"
    const val ASSET_VISUAL_EMBEDDINGS_GZ = "visual_seed_embeddings.json.gz"
    const val ASSET_VISUAL_EMBEDDINGS_LEGACY = "visual_seed_embeddings.json"
    const val ASSET_VISUAL_GUARDS_GZ = "visual_seed_guards.json.gz"
    const val ASSET_VISUAL_GUARDS_PLAIN = "visual_seed_guards.json"

    @Volatile
    private var cachedOffProfiles: List<IndonesianProductCatalog.NutritionProfile>? = null

    @Volatile
    private var cachedNonFoodProfiles: List<NonFoodIndonesianCatalog.NonFoodProfile>? = null

    @Volatile
    private var cachedVisualGuards: Map<String, VisualSeedGuard>? = null

    fun getVisualGuard(productKey: String): VisualSeedGuard? = cachedVisualGuards?.get(productKey)

    private fun readAssetTextAuto(context: Context, gzName: String, legacyName: String): String {
        val assets = context.applicationContext.assets
        val names = assets.list("").orEmpty().toSet()
        val strippedName = gzName.removeSuffix(".gz")
        return when {
            gzName in names -> GZIPInputStream(assets.open(gzName)).bufferedReader(Charsets.UTF_8).use { it.readText() }
            legacyName.isNotBlank() && legacyName in names -> assets.open(legacyName).bufferedReader(Charsets.UTF_8).use { it.readText() }
            strippedName.isNotBlank() && strippedName in names -> assets.open(strippedName).bufferedReader(Charsets.UTF_8).use { it.readText() }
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
                Log.i(TAG, "Loaded ${loaded.size} offline Indonesian Food catalog profiles from assets")
            }
            loaded
        }
    }

    suspend fun loadBundledNonFoodCatalogProfiles(context: Context): List<NonFoodIndonesianCatalog.NonFoodProfile> {
        cachedNonFoodProfiles?.let { return it }
        return withContext(Dispatchers.IO) {
            val loaded = runCatching {
                val raw = readAssetTextAuto(context, ASSET_NONFOOD_CATALOG_GZ, ASSET_NONFOOD_CATALOG_PLAIN)
                if (raw.isBlank()) emptyList() else parseNonFoodCatalogJson(raw)
            }.onFailure { err ->
                Log.w(TAG, "Bundled Non-Food catalog not loaded: ${err.message}")
            }.getOrDefault(emptyList())

            if (loaded.isNotEmpty()) {
                cachedNonFoodProfiles = loaded
                Log.i(TAG, "Loaded ${loaded.size} offline Indonesian Non-Food catalog profiles from assets")
            }
            loaded
        }
    }

    suspend fun ensureBundledVisualEmbeddingsSeeded(
        context: Context,
        localRepository: LocalRakLensRepository
    ): Int = withContext(Dispatchers.IO) {
        if (cachedVisualGuards == null) {
            runCatching {
                val rawGuards = readAssetTextAuto(context, ASSET_VISUAL_GUARDS_GZ, ASSET_VISUAL_GUARDS_PLAIN)
                if (rawGuards.isNotBlank()) {
                    cachedVisualGuards = parseVisualGuardsJson(rawGuards)
                    Log.i(TAG, "Loaded ${cachedVisualGuards?.size ?: 0} color & confusion visual guards")
                }
            }
        }
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val existingM256 = runCatching {
            localRepository.getActiveEmbeddingsForModel(OnDeviceVisualEmbedder.MODEL_MOBILENET_V3_M256).size
        }.getOrDefault(0)
        val existingSmall = runCatching {
            localRepository.getActiveEmbeddingsForModel(OnDeviceVisualEmbedder.MODEL_MOBILENET_V3_SMALL).size
        }.getOrDefault(0)
        val savedVersion = prefs.getInt(KEY_SEED_VERSION, 0)
        if (savedVersion >= CURRENT_SEED_VERSION && (existingM256 > 0 || existingSmall > 0)) {
            Log.i(TAG, "Visual ML seed v$savedVersion already active (m256=$existingM256, raw=$existingSmall)")
            return@withContext 0
        }

        val rows = runCatching {
            val raw = readAssetTextAuto(context, ASSET_VISUAL_EMBEDDINGS_GZ, ASSET_VISUAL_EMBEDDINGS_LEGACY)
            if (raw.isBlank()) emptyList() else parseVisualSeedEmbeddingsJson(raw)
        }.onFailure { err ->
            Log.w(TAG, "Bundled visual seed embeddings not loaded: ${err.message}")
        }.getOrDefault(emptyList())

        if (rows.isNotEmpty()) {
            rows.chunked(150).forEach { chunk ->
                localRepository.upsertVisualEmbeddings(chunk)
            }
            prefs.edit().putInt(KEY_SEED_VERSION, CURRENT_SEED_VERSION).apply()
            Log.i(TAG, "Auto-seeded ${rows.size} pre-trained Metric256 Int8 visual fingerprints into Room DB (v$CURRENT_SEED_VERSION)")
        }
        rows.size
    }

    internal fun parseVisualGuardsJson(rawJson: String): Map<String, VisualSeedGuard> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyMap()
        val out = HashMap<String, VisualSeedGuard>(root.length())
        val keys = root.keys()
        while (keys.hasNext()) {
            val pkey = keys.next()
            val obj = root.optJSONObject(pkey) ?: continue
            val hsvArr = obj.optJSONArray("hsv")
            val hsv12 = if (hsvArr != null && hsvArr.length() == 12) {
                OnDeviceVisualEmbedder.l2Normalize(FloatArray(12) { idx -> hsvArr.optDouble(idx, 0.0).toFloat() })
            } else {
                null
            }
            val strict = obj.optBoolean("strict", false)
            out[pkey] = VisualSeedGuard(hsv12 = hsv12, strictMargin = strict)
        }
        return out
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

            fun optStringList(key: String): List<String> {
                val a = obj.optJSONArray(key) ?: return emptyList()
                return buildList {
                    for (j in 0 until a.length()) {
                        val s = a.optString(j).trim().lowercase()
                        if (s.isNotBlank()) add(s)
                    }
                }
            }

            out.add(
                IndonesianProductCatalog.NutritionProfile(
                    canonicalName = name,
                    unit = NetUnit.fromRaw(obj.optString("unit", "g")),
                    requiredTokens = reqTokens,
                    anyOfTokens = optStringList("anyOfTokens"),
                    forbiddenTokens = optStringList("forbiddenTokens"),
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
            val category = obj.optString("category", "FOOD_BEVERAGE").trim().uppercase().let {
                if (it == "NON_FOOD") "NON_FOOD" else "FOOD_BEVERAGE"
            }
            val isFood = category != "NON_FOOD"
            out.add(
                VisualProductEmbeddingRow(
                    id = id,
                    productKey = productKey,
                    brand = obj.optString("brand").trim(),
                    canonicalName = canonicalName,
                    netContentValue = obj.optDouble("netContentValue", 250.0).coerceAtLeast(1.0),
                    netContentUnit = obj.optString("netContentUnit", "g"),
                    category = category,
                    sugarGPerPack = if (isFood) obj.optDouble("sugarGPerPack", 0.0).coerceAtLeast(0.0) else 0.0,
                    proteinGPerPack = if (isFood) obj.optDouble("proteinGPerPack", 0.0).coerceAtLeast(0.0) else 0.0,
                    caloriesKcalPerPack = if (isFood) obj.optDouble("caloriesKcalPerPack", 0.0).coerceAtLeast(0.0) else 0.0,
                    isNutritionVerified = isFood && obj.optBoolean("isNutritionVerified", true),
                    nutritionSource = if (isFood) "OPEN_FOOD_FACTS" else "NOT_APPLICABLE",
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

    internal fun parseNonFoodCatalogJson(rawJson: String): List<NonFoodIndonesianCatalog.NonFoodProfile> {
        val arr = runCatching { JSONArray(rawJson) }.getOrNull() ?: return emptyList()
        val out = ArrayList<NonFoodIndonesianCatalog.NonFoodProfile>(arr.length())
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

            fun optStringList(key: String): List<String> {
                val a = obj.optJSONArray(key) ?: return emptyList()
                return buildList {
                    for (j in 0 until a.length()) {
                        val s = a.optString(j).trim().lowercase()
                        if (s.isNotBlank()) add(s)
                    }
                }
            }

            out.add(
                NonFoodIndonesianCatalog.NonFoodProfile(
                    brand = obj.optString("brand").trim().ifBlank { name.substringBefore(" ") },
                    canonicalName = name,
                    requiredTokens = reqTokens,
                    anyOfTokens = optStringList("anyOfTokens"),
                    defaultNetValue = obj.optDouble("defaultNetValue", 150.0).takeIf { it.isFinite() && it > 0.0 } ?: 150.0,
                    defaultUnit = NetUnit.fromRaw(obj.optString("unit", "ml")),
                    forbiddenTokens = optStringList("forbiddenTokens"),
                    barcode = if (obj.isNull("barcode")) null else obj.optString("barcode").trim().takeIf { it.isNotBlank() }
                )
            )
        }
        return out
    }
}
