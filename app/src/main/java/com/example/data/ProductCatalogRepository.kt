package com.example.data

import android.content.Context
import android.util.Log
import com.example.R
import com.example.domain.IndonesianProductCatalog.NutritionProfile
import com.example.model.NetUnit
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

private const val TAG = "ProductCatalogRepo"
private const val CATALOG_FETCH_TIMEOUT_MS = 2_500L

/**
 * Loads dynamic verified product nutrition entries from Cloud Firestore `/product_catalog`.
 * Uses Firestore's built-in offline cache + in-memory cache so lookups are instant and never
 * block or fail shelf scans when offline.
 */
class ProductCatalogRepository(
    private val db: FirebaseFirestore?
) {
    constructor(context: Context) : this(
        runCatching {
            FirebaseFirestore.getInstance(
                context.applicationContext.getString(R.string.firestore_database_id)
            )
        }.getOrNull()
    )

    @Volatile
    private var cachedProfiles: List<NutritionProfile>? = null

    suspend fun getCloudProfiles(): List<NutritionProfile> {
        cachedProfiles?.let { return it }
        val firestore = db ?: return emptyList()

        return try {
            val snapshot = withTimeoutOrNull(CATALOG_FETCH_TIMEOUT_MS) {
                firestore.collection("product_catalog")
                    .limit(500)
                    .get()
                    .await()
            } ?: return emptyList()

            val loaded = snapshot.documents.mapNotNull { doc ->
                try {
                    val canonicalName = doc.getString("canonicalName")?.trim().orEmpty()
                    if (canonicalName.isBlank()) return@mapNotNull null

                    val unit = NetUnit.fromRaw(doc.getString("unit"))
                    @Suppress("UNCHECKED_CAST")
                    val required = (doc.get("requiredTokens") as? List<*>)
                        ?.mapNotNull { it?.toString()?.trim()?.lowercase() }
                        ?.filter { it.isNotBlank() }
                        .orEmpty()
                    @Suppress("UNCHECKED_CAST")
                    val anyOf = (doc.get("anyOfTokens") as? List<*>)
                        ?.mapNotNull { it?.toString()?.trim()?.lowercase() }
                        ?.filter { it.isNotBlank() }
                        .orEmpty()
                    @Suppress("UNCHECKED_CAST")
                    val forbidden = (doc.get("forbiddenTokens") as? List<*>)
                        ?.mapNotNull { it?.toString()?.trim()?.lowercase() }
                        ?.filter { it.isNotBlank() }
                        .orEmpty()

                    val sugar = doc.getDouble("sugarPer100") ?: return@mapNotNull null
                    val protein = doc.getDouble("proteinPer100") ?: return@mapNotNull null
                    val calories = doc.getDouble("caloriesPer100") ?: return@mapNotNull null

                    NutritionProfile(
                        canonicalName = canonicalName,
                        unit = unit,
                        requiredTokens = required,
                        anyOfTokens = anyOf,
                        forbiddenTokens = forbidden,
                        sugarPer100 = sugar,
                        proteinPer100 = protein,
                        caloriesPer100 = calories,
                        fatPer100 = doc.getDouble("fatPer100"),
                        saturatedFatPer100 = doc.getDouble("saturatedFatPer100"),
                        carbsPer100 = doc.getDouble("carbsPer100"),
                        sodiumMgPer100 = doc.getDouble("sodiumMgPer100"),
                        fiberPer100 = doc.getDouble("fiberPer100"),
                        servingSizeMlOrG = doc.getDouble("servingSizeMlOrG"),
                        ingredientsText = doc.getString("ingredientsText")?.takeIf { it.isNotBlank() },
                        barcode = doc.getString("barcode")?.takeIf { it.isNotBlank() },
                        sourceNote = doc.getString("sourceNote")?.takeIf { it.isNotBlank() }
                            ?: "Katalog Cloud RakLens (Terverifikasi BPOM)"
                    )
                } catch (e: Exception) {
                    Log.w(TAG, "Skipped malformed catalog doc ${doc.id}: ${e.message}")
                    null
                }
            }

            cachedProfiles = loaded
            Log.d(TAG, "Loaded ${loaded.size} verified profiles from Cloud /product_catalog")
            loaded
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Cloud catalog unavailable; using bundled fallback: ${e.message}")
            emptyList()
        }
    }
}
