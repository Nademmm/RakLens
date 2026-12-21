package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class ScanHistoryItem(
    val name: String = "",
    val priceIdr: Double = 0.0,
    val netContentValue: Double = 0.0,
    val netContentUnit: String = "ml",
    val pricePer100Unit: Double = 0.0,
    val sugarGPerPack: Double = 0.0,
    val proteinGPerPack: Double = 0.0,
    val caloriesKcalPerPack: Double = 0.0,
    val shortInsight: String = "",
    val category: String = ProductCategory.FOOD_BEVERAGE.name
) {
    fun isNonFood(): Boolean = ProductCategory.fromRaw(category) == ProductCategory.NON_FOOD
}

@Keep
@IgnoreExtraProperties
data class ScanHistoryEntity(
    @DocumentId val id: String = "",
    val userId: String = "",
    val goalName: String = ShoppingGoal.PALING_HEMAT.name,
    val shelfSummary: String = "",
    val winnerName: String = "",
    val winnerPricePer100: Double = 0.0,
    val winnerUnit: String = "ml",
    val heroSavingsBadge: String = "",
    val itemCount: Int = 0,
    val fakePromoCount: Int = 0,
    val highSugarCount: Int = 0,
    val summaryItems: List<ScanHistoryItem> = emptyList(),
    val storeName: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun safeGoal(): ShoppingGoal =
        ShoppingGoal.entries.firstOrNull { it.name == goalName } ?: ShoppingGoal.PALING_HEMAT
}

@Keep
@IgnoreExtraProperties
data class FavoriteProductEntity(
    @DocumentId val id: String = "",
    val userId: String = "",
    val productName: String = "",
    val priceIdr: Double = 0.0,
    val netContentValue: Double = 0.0,
    val netContentUnit: String = "ml",
    val pricePer100Unit: Double = 0.0,
    val sugarGPerPack: Double = 0.0,
    val proteinGPerPack: Double = 0.0,
    val caloriesKcalPerPack: Double = 0.0,
    val priceEstimated: Boolean = false,
    val purchased: Boolean = false,
    val note: String = "",
    val category: String = ProductCategory.FOOD_BEVERAGE.name,
    val quantity: Int = 1,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun isNonFood(): Boolean = ProductCategory.fromRaw(category) == ProductCategory.NON_FOOD
}
