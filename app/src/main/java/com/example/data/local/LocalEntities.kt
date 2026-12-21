package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "local_scan_history")
data class LocalScanHistoryRow(
    @PrimaryKey val id: String,
    val goalName: String,
    val shelfSummary: String,
    val winnerName: String,
    val winnerPricePer100: Double,
    val winnerUnit: String,
    val heroSavingsBadge: String,
    val itemCount: Int,
    val fakePromoCount: Int,
    val highSugarCount: Int,
    val summaryItemsJson: String,
    val storeName: String = "",
    val createdAtMillis: Long
)

@Entity(
    tableName = "local_favorites",
    indices = [Index(value = ["normalizedName"], unique = true)]
)
data class LocalFavoriteRow(
    @PrimaryKey val id: String,
    val normalizedName: String,
    val productName: String,
    val priceIdr: Double,
    val netContentValue: Double,
    val netContentUnit: String,
    val pricePer100Unit: Double,
    val sugarGPerPack: Double,
    val proteinGPerPack: Double,
    val caloriesKcalPerPack: Double,
    val priceEstimated: Boolean,
    val purchased: Boolean,
    val note: String,
    val category: String,
    val quantity: Int = 1,
    val createdAtMillis: Long
)

@Entity(tableName = "offline_scan_queue")
data class OfflineScanQueueRow(
    @PrimaryKey val id: String,
    val imageFilePath: String,
    val storeName: String = "",
    val status: String = "PENDING",
    val lastError: String? = null,
    val createdAtMillis: Long
)

@Entity(
    tableName = "daily_sugar_log",
    indices = [Index(value = ["dateKey"])]
)
data class DailySugarLogRow(
    @PrimaryKey val id: String,
    val dateKey: String,
    val productName: String,
    val sugarGrams: Double,
    val proteinGrams: Double,
    val caloriesKcal: Double,
    val loggedAtMillis: Long
)

@Entity(
    tableName = "price_history",
    indices = [Index(value = ["productKey"])]
)
data class PriceHistoryRow(
    @PrimaryKey val id: String,
    val productKey: String,
    val productName: String,
    val brand: String,
    val priceIdr: Double,
    val netContentValue: Double,
    val netContentUnit: String,
    val pricePer100Unit: Double,
    val storeName: String,
    val recordedAtMillis: Long
)

/**
 * Phase 0: Local scan telemetry measuring real on-device ML vs Cloud LLM usage per scan.
 */
@Entity(
    tableName = "scan_telemetry",
    indices = [Index(value = ["timestampMillis"])]
)
data class ScanTelemetryRow(
    @PrimaryKey val id: String,
    val timestampMillis: Long,
    val totalProducts: Int,
    val onDeviceMatchedCount: Int,
    val llmResolvedCount: Int,
    val llmCallsMade: Int,
    val modelUsed: String,
    val detectorBoxesFound: Int,
    val durationMs: Long,
    val userCorrectionsCount: Int = 0
)

/**
 * Phase 1 & 5: On-device visual fingerprint index (MediaPipe MobileNetV3 L2-normalized embedding).
 * Stores ONLY numerical vector bytes + product metadata (never raw camera photos).
 */
@Entity(
    tableName = "visual_product_embeddings",
    indices = [
        Index(value = ["productKey"]),
        Index(value = ["embeddingModel"])
    ]
)
data class VisualProductEmbeddingRow(
    @PrimaryKey val id: String,
    val productKey: String,
    val brand: String,
    val canonicalName: String,
    val netContentValue: Double,
    val netContentUnit: String,
    val category: String,
    val sugarGPerPack: Double,
    val proteinGPerPack: Double,
    val caloriesKcalPerPack: Double,
    val isNutritionVerified: Boolean,
    val nutritionSource: String,
    val embeddingModel: String,
    val embeddingBytes: ByteArray,
    val sampleCount: Int = 1,
    val lastPriceIdr: Double = 0.0,
    val updatedAtMillis: Long,
    val isSyncedToCloud: Boolean = false,
    val isFlaggedWrong: Boolean = false
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is VisualProductEmbeddingRow) return false
        return id == other.id &&
            productKey == other.productKey &&
            embeddingModel == other.embeddingModel &&
            sampleCount == other.sampleCount &&
            updatedAtMillis == other.updatedAtMillis &&
            isSyncedToCloud == other.isSyncedToCloud &&
            isFlaggedWrong == other.isFlaggedWrong &&
            embeddingBytes.contentEquals(other.embeddingBytes)
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + productKey.hashCode()
        result = 31 * result + embeddingModel.hashCode()
        result = 31 * result + embeddingBytes.contentHashCode()
        result = 31 * result + updatedAtMillis.hashCode()
        return result
    }
}
