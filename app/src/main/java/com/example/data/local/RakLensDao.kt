package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface RakLensDao {

    // === Local Scan History ===
    @Query("SELECT * FROM local_scan_history ORDER BY createdAtMillis DESC LIMIT 60")
    fun observeScanHistory(): Flow<List<LocalScanHistoryRow>>

    @Query("SELECT * FROM local_scan_history ORDER BY createdAtMillis DESC LIMIT 60")
    suspend fun getScanHistoryOnce(): List<LocalScanHistoryRow>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertScanHistory(row: LocalScanHistoryRow)

    @Query("DELETE FROM local_scan_history WHERE id = :scanId")
    suspend fun deleteScanHistory(scanId: String)

    @Query("DELETE FROM local_scan_history")
    suspend fun clearAllScanHistory()

    // === Local Favorites / Shopping List ===
    @Query("SELECT * FROM local_favorites ORDER BY purchased ASC, createdAtMillis DESC")
    fun observeFavorites(): Flow<List<LocalFavoriteRow>>

    @Query("SELECT * FROM local_favorites ORDER BY purchased ASC, createdAtMillis DESC")
    suspend fun getFavoritesOnce(): List<LocalFavoriteRow>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFavorite(row: LocalFavoriteRow)

    @Query("UPDATE local_favorites SET purchased = :purchased WHERE id = :favoriteId")
    suspend fun setFavoritePurchased(favoriteId: String, purchased: Boolean)

    @Query("UPDATE local_favorites SET quantity = :quantity WHERE id = :favoriteId")
    suspend fun setFavoriteQuantity(favoriteId: String, quantity: Int)

    @Query(
        """
        UPDATE local_favorites
        SET productName = :productName,
            priceIdr = :priceIdr,
            netContentValue = :netContentValue,
            netContentUnit = :netContentUnit,
            pricePer100Unit = :pricePer100Unit,
            priceEstimated = :priceEstimated,
            category = :category,
            note = :note,
            quantity = :quantity
        WHERE id = :favoriteId
        """
    )
    suspend fun updateFavoriteDetails(
        favoriteId: String,
        productName: String,
        priceIdr: Double,
        netContentValue: Double,
        netContentUnit: String,
        pricePer100Unit: Double,
        priceEstimated: Boolean,
        category: String,
        note: String,
        quantity: Int
    )

    @Query("DELETE FROM local_favorites WHERE id = :favoriteId")
    suspend fun deleteFavorite(favoriteId: String)

    @Query("DELETE FROM local_favorites WHERE purchased = 1")
    suspend fun deletePurchasedFavorites()

    @Query("DELETE FROM local_favorites")
    suspend fun clearAllFavorites()

    // === Offline Scan Queue ===
    @Query("SELECT * FROM offline_scan_queue ORDER BY createdAtMillis ASC")
    fun observeOfflineQueue(): Flow<List<OfflineScanQueueRow>>

    @Query("SELECT * FROM offline_scan_queue ORDER BY createdAtMillis ASC")
    suspend fun getOfflineQueueOnce(): List<OfflineScanQueueRow>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOfflineQueue(row: OfflineScanQueueRow)

    @Query("UPDATE offline_scan_queue SET status = :status, lastError = :lastError WHERE id = :id")
    suspend fun updateOfflineQueueStatus(id: String, status: String, lastError: String?)

    @Query("DELETE FROM offline_scan_queue WHERE id = :id")
    suspend fun deleteOfflineQueueItem(id: String)

    // === Daily Sugar Diary ===
    @Query("SELECT * FROM daily_sugar_log WHERE dateKey = :dateKey ORDER BY loggedAtMillis DESC")
    fun observeDailySugar(dateKey: String): Flow<List<DailySugarLogRow>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSugarLog(row: DailySugarLogRow)

    @Query("DELETE FROM daily_sugar_log WHERE id = :id")
    suspend fun deleteSugarLog(id: String)

    @Query("DELETE FROM daily_sugar_log WHERE dateKey = :dateKey")
    suspend fun clearDailySugar(dateKey: String)

    // === Verified Price History ===
    @Query("SELECT * FROM price_history ORDER BY recordedAtMillis DESC LIMIT 200")
    fun observeAllPriceHistory(): Flow<List<PriceHistoryRow>>

    @Query("SELECT * FROM price_history WHERE productKey = :productKey ORDER BY recordedAtMillis DESC LIMIT 20")
    suspend fun getPriceHistoryForProduct(productKey: String): List<PriceHistoryRow>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPriceHistory(rows: List<PriceHistoryRow>)

    @Query("DELETE FROM price_history WHERE id = :id")
    suspend fun deletePriceHistory(id: String)

    // === Phase 0: Scan Telemetry ===
    @Query("SELECT * FROM scan_telemetry ORDER BY timestampMillis DESC LIMIT 100")
    fun observeScanTelemetry(): Flow<List<ScanTelemetryRow>>

    @Query("SELECT * FROM scan_telemetry ORDER BY timestampMillis DESC LIMIT 100")
    suspend fun getScanTelemetryOnce(): List<ScanTelemetryRow>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertScanTelemetry(row: ScanTelemetryRow)

    @Query("UPDATE scan_telemetry SET userCorrectionsCount = userCorrectionsCount + 1 WHERE id = :scanId")
    suspend fun incrementScanUserCorrection(scanId: String)

    @Query("DELETE FROM scan_telemetry")
    suspend fun clearScanTelemetry()

    // === Phase 1 & 5: On-Device Visual Product Embeddings ===
    @Query("SELECT * FROM visual_product_embeddings WHERE isFlaggedWrong = 0 AND embeddingModel = :model ORDER BY updatedAtMillis DESC LIMIT 6500")
    suspend fun getActiveEmbeddingsForModel(model: String): List<VisualProductEmbeddingRow>

    @Query("SELECT * FROM visual_product_embeddings WHERE isFlaggedWrong = 0 ORDER BY updatedAtMillis DESC")
    fun observeActiveEmbeddings(): Flow<List<VisualProductEmbeddingRow>>

    @Query("SELECT COUNT(*) FROM visual_product_embeddings WHERE isFlaggedWrong = 0")
    fun observeActiveEmbeddingCount(): Flow<Int>

    @Query("SELECT * FROM visual_product_embeddings WHERE productKey = :productKey AND embeddingModel = :model AND isFlaggedWrong = 0")
    suspend fun getEmbeddingsForProductKey(productKey: String, model: String): List<VisualProductEmbeddingRow>

    @Query("SELECT * FROM visual_product_embeddings WHERE isSyncedToCloud = 0 AND isFlaggedWrong = 0 LIMIT 50")
    suspend fun getUnsyncedEmbeddings(): List<VisualProductEmbeddingRow>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVisualEmbedding(row: VisualProductEmbeddingRow)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVisualEmbeddings(rows: List<VisualProductEmbeddingRow>)

    @Query("UPDATE visual_product_embeddings SET isSyncedToCloud = 1 WHERE id = :id")
    suspend fun markEmbeddingSynced(id: String)

    @Query("UPDATE visual_product_embeddings SET isFlaggedWrong = 1 WHERE productKey = :productKey")
    suspend fun flagEmbeddingsWrongForProduct(productKey: String)

    @Query("DELETE FROM visual_product_embeddings WHERE productKey = :productKey")
    suspend fun deleteEmbeddingsForProduct(productKey: String)

    @Query("DELETE FROM visual_product_embeddings")
    suspend fun clearAllVisualEmbeddings()
}
