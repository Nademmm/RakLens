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
