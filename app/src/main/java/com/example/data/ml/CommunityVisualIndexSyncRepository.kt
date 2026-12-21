package com.example.data.ml

import android.content.Context
import android.util.Log
import com.example.R
import com.example.data.local.LocalRakLensRepository
import com.example.data.local.VisualProductEmbeddingRow
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

private const val TAG = "CommunityVisualIndex"
private const val SYNC_TIMEOUT_MS = 4_000L

data class CommunitySyncSummary(
    val downloadedCount: Int,
    val uploadedCount: Int
)

/**
 * Phase 5: Privacy-first community anonymized visual index sync over Cloud Firestore `/visual_embeddings`.
 * - Download works for all users (including Guest Mode) on Firebase Spark free tier.
 * - Upload is strictly OPT-IN and requires sign-in; transmits ONLY numerical L2-normalized embedding bytes
 *   and public product metadata (NEVER raw photos, NEVER store name, NEVER location).
 */
class CommunityVisualIndexSyncRepository(
    private val db: FirebaseFirestore?
) {
    constructor(context: Context) : this(
        runCatching {
            FirebaseFirestore.getInstance(
                context.applicationContext.getString(R.string.firestore_database_id)
            )
        }.getOrNull()
    )

    suspend fun syncWithCloud(
        localRepository: LocalRakLensRepository,
        allowOptInUpload: Boolean
    ): CommunitySyncSummary {
        val downloaded = downloadCommunityEmbeddings(localRepository)
        val uploaded = if (allowOptInUpload) {
            uploadOptInEmbeddings(localRepository)
        } else {
            0
        }
        return CommunitySyncSummary(downloadedCount = downloaded, uploadedCount = uploaded)
    }

    suspend fun downloadCommunityEmbeddings(
        localRepository: LocalRakLensRepository
    ): Int {
        val firestore = db ?: return 0
        return try {
            val snapshot = withTimeoutOrNull(SYNC_TIMEOUT_MS) {
                firestore.collection("visual_embeddings")
                    .orderBy("updatedAt", Query.Direction.DESCENDING)
                    .limit(200)
                    .get()
                    .await()
            } ?: return 0

            val rows = snapshot.documents.mapNotNull { doc ->
                try {
                    val reportCount = doc.getLong("reportCount") ?: 0L
                    if (reportCount >= 3L) return@mapNotNull null

                    val productKey = doc.getString("productKey")?.trim().orEmpty()
                    val canonicalName = doc.getString("canonicalName")?.trim().orEmpty()
                    val embeddingModel = doc.getString("embeddingModel")?.trim().orEmpty()
                    val embeddingBase64 = doc.getString("embeddingBase64")?.trim().orEmpty()
                    val bytes = OnDeviceVisualEmbedder.fromBase64(embeddingBase64)
                    if (productKey.length < 3 || canonicalName.length < 2 || embeddingModel.isBlank() || bytes.size < 64) {
                        return@mapNotNull null
                    }

                    VisualProductEmbeddingRow(
                        id = "cloud_${doc.id}",
                        productKey = productKey,
                        brand = doc.getString("brand")?.trim().orEmpty(),
                        canonicalName = canonicalName,
                        netContentValue = doc.getDouble("netContentValue") ?: 250.0,
                        netContentUnit = doc.getString("netContentUnit") ?: "ml",
                        category = doc.getString("category") ?: "FOOD_BEVERAGE",
                        sugarGPerPack = doc.getDouble("sugarGPerPack") ?: 0.0,
                        proteinGPerPack = doc.getDouble("proteinGPerPack") ?: 0.0,
                        caloriesKcalPerPack = doc.getDouble("caloriesKcalPerPack") ?: 0.0,
                        isNutritionVerified = doc.getBoolean("isNutritionVerified") ?: false,
                        nutritionSource = if (doc.getBoolean("isNutritionVerified") == true) "CLOUD_CATALOG" else "AI_ESTIMATE",
                        embeddingModel = embeddingModel,
                        embeddingBytes = bytes,
                        sampleCount = (doc.getLong("sampleCount") ?: 1L).toInt().coerceIn(1, 500),
                        lastPriceIdr = 0.0,
                        updatedAtMillis = doc.getTimestamp("updatedAt")?.toDate()?.time ?: System.currentTimeMillis(),
                        isSyncedToCloud = true,
                        isFlaggedWrong = false
                    )
                } catch (e: Exception) {
                    Log.w(TAG, "Skipped malformed community embedding ${doc.id}: ${e.message}")
                    null
                }
            }

            if (rows.isNotEmpty()) {
                localRepository.upsertVisualEmbeddings(rows)
                Log.d(TAG, "Downloaded ${rows.size} anonymized community visual embeddings")
            }
            rows.size
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Community embedding download skipped: ${e.message}")
            0
        }
    }

    suspend fun uploadOptInEmbeddings(
        localRepository: LocalRakLensRepository
    ): Int {
        val firestore = db ?: return 0
        val uid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull() ?: return 0
        val unsynced = localRepository.getUnsyncedEmbeddings()
            .filter { it.embeddingModel == OnDeviceVisualEmbedder.MODEL_MOBILENET_V3_SMALL && !it.isFlaggedWrong }
            .take(15)
        if (unsynced.isEmpty()) return 0

        var uploaded = 0
        for (row in unsynced) {
            val base64 = OnDeviceVisualEmbedder.toBase64(row.embeddingBytes)
            if (base64.length !in 64..16384) continue
            val safeDocId = "${uid.take(12)}_${row.productKey.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(80)}"
            val mutableFields = mapOf(
                "productKey" to row.productKey.take(140),
                "brand" to row.brand.take(100),
                "canonicalName" to row.canonicalName.take(140),
                "netContentValue" to row.netContentValue.coerceIn(1.0, 1_000_000.0),
                "netContentUnit" to row.netContentUnit.lowercase().takeIf { it in setOf("ml", "g", "pcs") }.orEmpty().ifBlank { "ml" },
                "category" to row.category.takeIf { it in setOf("FOOD_BEVERAGE", "NON_FOOD") }.orEmpty().ifBlank { "FOOD_BEVERAGE" },
                "sugarGPerPack" to row.sugarGPerPack.coerceIn(0.0, 10_000.0),
                "proteinGPerPack" to row.proteinGPerPack.coerceIn(0.0, 10_000.0),
                "caloriesKcalPerPack" to row.caloriesKcalPerPack.coerceIn(0.0, 50_000.0),
                "isNutritionVerified" to row.isNutritionVerified,
                "embeddingModel" to row.embeddingModel.take(64),
                "embeddingBase64" to base64,
                "sampleCount" to row.sampleCount.coerceIn(1, 500),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val createPayload = mutableFields + mapOf(
                "contributorUid" to uid,
                "reportCount" to 0,
                "createdAt" to FieldValue.serverTimestamp()
            )
            try {
                withTimeoutOrNull(SYNC_TIMEOUT_MS) {
                    val docRef = firestore.collection("visual_embeddings").document(safeDocId)
                    val existingSnap = docRef.get().await()
                    if (existingSnap.exists()) {
                        docRef.update(mutableFields).await()
                    } else {
                        docRef.set(createPayload).await()
                    }
                } ?: continue
                localRepository.markEmbeddingSynced(row.id)
                uploaded++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Community embedding upload skipped for ${row.productKey}: ${e.message}")
            }
        }
        return uploaded
    }
}
