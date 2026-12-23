package com.example.data

import android.content.Context
import com.example.R
import com.example.model.FavoriteProductEntity
import com.example.model.RankedProduct
import com.example.model.RawShelfProduct
import com.example.model.ScanHistoryEntity
import com.example.model.ShelfAnalysisResult
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class ShelfCloudRepository(
    private val db: FirebaseFirestore
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("Silakan masuk dengan akun Google terlebih dahulu.")
    }

    fun observeScanHistory(userId: String): Flow<List<ScanHistoryEntity>> = flow {
        if (userId.isBlank() || auth.currentUser?.uid != userId) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$userId/scan_history"
        emitAll(
            db.collection("users")
                .document(userId)
                .collection("scan_history")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ScanHistoryEntity::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveScanHistory(analysis: ShelfAnalysisResult): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/scan_history"
        return try {
            val uid = requireUserId()
            val limitedItems = analysis.rankedProducts.take(20)
            require(limitedItems.isNotEmpty()) { "Minimal 1 produk diperlukan untuk menyimpan riwayat." }

            val winner = analysis.winner ?: limitedItems.first()
            val docRef = db.collection("users")
                .document(uid)
                .collection("scan_history")
                .document()
            docPath = docRef.path

            val summaryMaps = limitedItems.map { ranked ->
                mapOf(
                    "name" to ranked.product.name.trim().ifBlank { "Produk" }.take(140),
                    "priceIdr" to ranked.product.priceIdr.safeBounded(0.0, 100_000_000.0),
                    "netContentValue" to ranked.product.netContentValue.safeBounded(1.0, 1_000_000.0),
                    "netContentUnit" to normalizeUnit(ranked.product.netContentUnit.symbol),
                    "pricePer100Unit" to ranked.pricePer100Unit.safeBounded(0.0, 100_000_000.0),
                    "sugarGPerPack" to ranked.product.sugarGPerPack.safeBounded(0.0, 10_000.0),
                    "proteinGPerPack" to ranked.product.proteinGPerPack.safeBounded(0.0, 10_000.0),
                    "caloriesKcalPerPack" to ranked.product.caloriesKcalPerPack.safeBounded(0.0, 50_000.0),
                    "shortInsight" to ranked.product.shortInsight.trim().take(240),
                    "category" to ranked.product.category.name
                )
            }

            val payload = mapOf(
                "userId" to uid,
                "goalName" to analysis.goal.name,
                "shelfSummary" to analysis.aiShelfSummary.trim().take(600),
                "winnerName" to winner.product.name.trim().ifBlank { "Produk Pilihan" }.take(140),
                "winnerPricePer100" to winner.pricePer100Unit.safeBounded(0.0, 100_000_000.0),
                "winnerUnit" to normalizeUnit(winner.product.netContentUnit.symbol),
                "heroSavingsBadge" to analysis.heroSavingsBadge.trim().take(200),
                "itemCount" to summaryMaps.size.coerceIn(1, 20),
                "fakePromoCount" to analysis.fakePromoCount.coerceIn(0, 20),
                "highSugarCount" to analysis.highSugarCount.coerceIn(0, 20),
                "summaryItems" to summaryMaps,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )

            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteScanHistory(scanId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/scan_history/$scanId"
        return try {
            val uid = requireUserId()
            require(scanId.isNotBlank()) { "ID riwayat tidak valid." }
            val docRef = db.collection("users")
                .document(uid)
                .collection("scan_history")
                .document(scanId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    fun observeFavorites(userId: String): Flow<List<FavoriteProductEntity>> = flow {
        if (userId.isBlank() || auth.currentUser?.uid != userId) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$userId/favorites"
        emitAll(
            db.collection("users")
                .document(userId)
                .collection("favorites")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        FavoriteProductEntity::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun addFavorite(item: RankedProduct, note: String = ""): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/favorites"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users")
                .document(uid)
                .collection("favorites")
                .document()
            docPath = docRef.path

            val cleanName = item.product.name.trim().ifBlank { "Produk Minimarket" }.take(140)
            val safePrice = item.product.priceIdr.safeBounded(100.0, 100_000_000.0)
            val safeNet = item.product.netContentValue.safeBounded(1.0, 1_000_000.0)

            val payload = mapOf(
                "userId" to uid,
                "productName" to cleanName,
                "priceIdr" to safePrice,
                "netContentValue" to safeNet,
                "netContentUnit" to normalizeUnit(item.product.netContentUnit.symbol),
                "pricePer100Unit" to item.pricePer100Unit.safeBounded(0.0, 100_000_000.0),
                "sugarGPerPack" to item.product.sugarGPerPack.safeBounded(0.0, 10_000.0),
                "proteinGPerPack" to item.product.proteinGPerPack.safeBounded(0.0, 10_000.0),
                "caloriesKcalPerPack" to item.product.caloriesKcalPerPack.safeBounded(0.0, 50_000.0),
                "priceEstimated" to (item.product.isPriceEstimated && !item.product.isUserEdited),
                "purchased" to false,
                "note" to note.trim().take(200),
                "category" to item.product.category.name,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )

            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun toggleFavoritePurchased(favoriteId: String, purchased: Boolean): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/favorites/$favoriteId"
        return try {
            val uid = requireUserId()
            require(favoriteId.isNotBlank()) { "ID favorit tidak valid." }
            val docRef = db.collection("users")
                .document(uid)
                .collection("favorites")
                .document(favoriteId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "purchased" to purchased,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateScanHistorySummary(
        scanId: String,
        analysis: ShelfAnalysisResult
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/scan_history/$scanId"
        return try {
            val uid = requireUserId()
            require(scanId.isNotBlank()) { "ID riwayat tidak valid." }
            val winner = analysis.winner ?: return Result.success(Unit)
            val docRef = db.collection("users")
                .document(uid)
                .collection("scan_history")
                .document(scanId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "goalName" to analysis.goal.name,
                    "winnerName" to winner.product.name.trim().ifBlank { "Produk Pilihan" }.take(140),
                    "winnerPricePer100" to winner.pricePer100Unit.safeBounded(0.0, 100_000_000.0),
                    "winnerUnit" to normalizeUnit(winner.product.netContentUnit.symbol),
                    "heroSavingsBadge" to analysis.heroSavingsBadge.trim().take(200),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateFavoriteDetails(
        favoriteId: String,
        priceIdr: Double,
        netContentValue: Double,
        netContentUnitSymbol: String,
        pricePer100Unit: Double,
        note: String
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/favorites/$favoriteId"
        return try {
            val uid = requireUserId()
            require(favoriteId.isNotBlank()) { "ID favorit tidak valid." }
            val docRef = db.collection("users")
                .document(uid)
                .collection("favorites")
                .document(favoriteId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "priceIdr" to priceIdr.safeBounded(100.0, 100_000_000.0),
                    "netContentValue" to netContentValue.safeBounded(1.0, 1_000_000.0),
                    "netContentUnit" to normalizeUnit(netContentUnitSymbol),
                    "pricePer100Unit" to pricePer100Unit.safeBounded(0.0, 100_000_000.0),
                    "priceEstimated" to false,
                    "note" to note.trim().take(200),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteFavorite(favoriteId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/favorites/$favoriteId"
        return try {
            val uid = requireUserId()
            require(favoriteId.isNotBlank()) { "ID favorit tidak valid." }
            val docRef = db.collection("users")
                .document(uid)
                .collection("favorites")
                .document(favoriteId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteFavorites(favoriteIds: List<String>): Result<Unit> {
        val cleanIds = favoriteIds.filter { it.isNotBlank() }.distinct()
        if (cleanIds.isEmpty()) return Result.success(Unit)
        val path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/favorites"
        return try {
            val uid = requireUserId()
            val collection = db.collection("users").document(uid).collection("favorites")
            cleanIds.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { id -> batch.delete(collection.document(id)) }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun saveNutritionSubmission(product: RawShelfProduct): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.success(Unit)
        var docPath = "users/$uid/nutrition_submissions"
        return try {
            val docRef = db.collection("users")
                .document(uid)
                .collection("nutrition_submissions")
                .document()
            docPath = docRef.path

            val servingInfo = buildString {
                product.nutritionDetails.servingSizeText?.let { append(it) }
                product.nutritionDetails.servingsPerPack?.let {
                    if (isNotEmpty()) append(" • ")
                    append("${it}x sajian")
                }
            }.take(120)

            val payload = mapOf(
                "userId" to uid,
                "productName" to product.name.trim().ifBlank { "Produk" }.take(140),
                "brand" to product.brand.trim().take(100),
                "netContentValue" to product.netContentValue.safeBounded(1.0, 1_000_000.0),
                "netContentUnit" to normalizeUnit(product.netContentUnit.symbol),
                "sugarGPerPack" to product.sugarGPerPack.safeBounded(0.0, 10_000.0),
                "proteinGPerPack" to product.proteinGPerPack.safeBounded(0.0, 10_000.0),
                "caloriesKcalPerPack" to product.caloriesKcalPerPack.safeBounded(0.0, 50_000.0),
                "fatGPerPack" to (product.nutritionDetails.fatGPerPack ?: 0.0).safeBounded(0.0, 10_000.0),
                "carbsGPerPack" to (product.nutritionDetails.carbsGPerPack ?: 0.0).safeBounded(0.0, 10_000.0),
                "sodiumMgPerPack" to (product.nutritionDetails.sodiumMgPerPack ?: 0.0).safeBounded(0.0, 100_000.0),
                "ingredientsText" to product.nutritionDetails.ingredientsText.orEmpty().trim().take(1200),
                "servingInfo" to servingInfo,
                "createdAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    /** Deletes all Firestore subcollections owned by the current authenticated user (Google Play Data Safety). */
    suspend fun deleteAllUserCloudData(): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.success(Unit)
        return try {
            val collections = listOf("scan_history", "favorites", "nutrition_submissions")
            for (col in collections) {
                val snap = db.collection("users").document(uid).collection(col).get().await()
                if (!snap.isEmpty) {
                    snap.documents.chunked(400).forEach { chunk ->
                        val batch = db.batch()
                        chunk.forEach { doc -> batch.delete(doc.reference) }
                        batch.commit().await()
                    }
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "users/$uid")
            Result.failure(e)
        }
    }

    private fun Double.safeBounded(min: Double, max: Double): Double {
        return if (isFinite()) coerceIn(min, max) else min
    }

    private fun normalizeUnit(raw: String): String {
        return when (raw.trim().lowercase()) {
            "g" -> "g"
            "pcs" -> "pcs"
            else -> "ml"
        }
    }
}
