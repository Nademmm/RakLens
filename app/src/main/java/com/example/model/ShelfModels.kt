package com.example.model

enum class ShoppingGoal(
    val title: String,
    val subtitle: String,
    val winnerBadge: String
) {
    PALING_HEMAT(
        title = "Paling Hemat",
        subtitle = "Harga termurah per 100ml/100g",
        winnerBadge = "#1 TERHEMAT"
    ),
    RENDAH_GULA(
        title = "Rendah Gula",
        subtitle = "Gula paling rendah per 100ml/100g",
        winnerBadge = "#1 RENDAH GULA"
    ),
    TINGGI_PROTEIN(
        title = "Tinggi Protein",
        subtitle = "Protein tertinggi per Rp 10.000",
        winnerBadge = "#1 TINGGI PROTEIN"
    ),
    PILIHAN_CERDAS(
        title = "Pilihan Cerdas",
        subtitle = "Skor seimbang: hemat + lebih sehat",
        winnerBadge = "#1 PILIHAN CERDAS"
    )
}

enum class NetUnit(val symbol: String) {
    ML("ml"),
    G("g"),
    PCS("pcs");

    companion object {
        fun fromRaw(raw: String?): NetUnit = when (raw?.trim()?.lowercase()) {
            "ml", "l", "liter" -> ML
            "g", "gr", "gram", "kg" -> G
            "pcs", "buah", "biji", "sachet", "pak" -> PCS
            else -> ML
        }
    }
}

data class BoundingBox(
    val ymin: Int,
    val xmin: Int,
    val ymax: Int,
    val xmax: Int
) {
    val safeYmin: Int get() = ymin.coerceIn(0, 999)
    val safeXmin: Int get() = xmin.coerceIn(0, 999)
    val safeYmax: Int get() = ymax.coerceIn(safeYmin + 1, 1000)
    val safeXmax: Int get() = xmax.coerceIn(safeXmin + 1, 1000)

    val topFraction: Float get() = safeYmin / 1000f
    val leftFraction: Float get() = safeXmin / 1000f
    val heightFraction: Float get() = (safeYmax - safeYmin) / 1000f
    val widthFraction: Float get() = (safeXmax - safeXmin) / 1000f
}

data class RawShelfProduct(
    val id: String,
    val name: String,
    val priceIdr: Double,
    val isPriceEstimated: Boolean,
    val netContentValue: Double,
    val netContentUnit: NetUnit,
    val promoLabelSeen: String?,
    val sugarGPerPack: Double,
    val proteinGPerPack: Double,
    val caloriesKcalPerPack: Double,
    val isNutritionEstimated: Boolean,
    val box2d: BoundingBox,
    val shortInsight: String,
    val isUserEdited: Boolean = false
)

data class GeminiShelfResponse(
    val products: List<RawShelfProduct>,
    val shelfSummary: String
)

data class RankedProduct(
    val product: RawShelfProduct,
    val rank: Int,
    val pricePer100Unit: Double,
    val sugarPer100Unit: Double,
    val proteinPer10kIdr: Double,
    val smartScore: Double,
    val isWinnerForGoal: Boolean,
    val isBestValueOverall: Boolean,
    val isFakePromo: Boolean,
    val isOverpriced: Boolean,
    val isHighSugar: Boolean,
    val percentMoreExpensiveThanBest: Int
) {
    val isTrapOrWarning: Boolean get() = isFakePromo || isOverpriced || isHighSugar
}

data class ShelfAnalysisResult(
    val goal: ShoppingGoal,
    val rankedProducts: List<RankedProduct>,
    val winner: RankedProduct?,
    val worstValue: RankedProduct?,
    val heroSavingsBadge: String,
    val heroReasonDetail: String,
    val aiShelfSummary: String,
    val fakePromoCount: Int,
    val overpricedCount: Int,
    val highSugarCount: Int,
    val maxPricePer100: Double,
    val minPricePer100: Double,
    val maxSugarPer100: Double,
    val maxProteinPer10k: Double,
    val hasMixedUnits: Boolean = false
)

enum class ComparisonViewMode {
    CARDS,
    TABLE
}
