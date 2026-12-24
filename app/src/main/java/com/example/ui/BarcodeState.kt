package com.example.ui

import com.example.data.OpenFoodFactsClient
import com.example.domain.IndonesianProductCatalog
import com.example.domain.NonFoodIndonesianCatalog
import com.example.model.BoundingBox
import com.example.model.NetUnit
import com.example.model.NutritionSource
import com.example.model.ProductCategory
import com.example.model.RankedProduct
import com.example.model.RawShelfProduct
import com.example.model.ShelfAnalysisResult

/** Product recognised from a barcode, still waiting for the shelf price and net content from the user. */
data class BarcodeDraft(
    val barcode: String,
    val brand: String,
    val name: String,
    val netValue: Double?,
    val allowedUnits: List<NetUnit>,
    val suggestedUnit: NetUnit,
    val profile: IndonesianProductCatalog.NutritionProfile?,
    val off: OpenFoodFactsClient.OffLookupResult?,
    val sourceLabel: String,
    val category: ProductCategory = ProductCategory.FOOD_BEVERAGE
)

sealed interface BarcodeUiState {
    data object Idle : BarcodeUiState
    data class Looking(val code: String) : BarcodeUiState
    data class NeedsInput(val draft: BarcodeDraft) : BarcodeUiState
    data class Message(val title: String, val body: String) : BarcodeUiState
}

data class BarcodeResult(
    val item: RankedProduct,
    val analysis: ShelfAnalysisResult
)

internal const val BARCODE_SOURCE_CATALOG = "Katalog Resmi BPOM"
internal const val BARCODE_SOURCE_OFF = "Open Food Facts"
internal const val BARCODE_SOURCE_NON_FOOD = "Katalog Non-Makanan Offline"

internal fun buildBarcodeDraftFromProfile(
    barcode: String,
    profile: IndonesianProductCatalog.NutritionProfile
): BarcodeDraft = BarcodeDraft(
    barcode = barcode,
    brand = "",
    name = profile.canonicalName,
    netValue = profile.servingSizeMlOrG?.takeIf { it > 0.0 },
    allowedUnits = listOf(profile.unit),
    suggestedUnit = profile.unit,
    profile = profile,
    off = null,
    sourceLabel = BARCODE_SOURCE_CATALOG
)

internal fun buildBarcodeDraftFromNonFood(
    barcode: String,
    profile: NonFoodIndonesianCatalog.NonFoodProfile
): BarcodeDraft = BarcodeDraft(
    barcode = barcode,
    brand = profile.brand,
    name = profile.canonicalName,
    netValue = profile.defaultNetValue.takeIf { it > 0.0 },
    allowedUnits = listOf(NetUnit.ML, NetUnit.G, NetUnit.PCS),
    suggestedUnit = profile.defaultUnit,
    profile = null,
    off = null,
    sourceLabel = BARCODE_SOURCE_NON_FOOD,
    category = ProductCategory.NON_FOOD
)

/** Returns null when Open Food Facts knows the product but has no usable nutrition numbers. */
internal fun buildBarcodeDraftFromOff(info: OpenFoodFactsClient.BarcodeProductInfo): BarcodeDraft? {
    val nutrition = info.nutrition ?: return null
    // OFF nutrition is per 100 g or per 100 ml, so a "pcs" quantity cannot be trusted as the unit.
    val knownUnit = info.netUnit?.takeIf { it != NetUnit.PCS }
    return BarcodeDraft(
        barcode = info.barcode,
        brand = info.brand,
        name = info.name,
        netValue = if (knownUnit != null) info.netValue else null,
        allowedUnits = knownUnit?.let { listOf(it) } ?: listOf(NetUnit.ML, NetUnit.G),
        suggestedUnit = knownUnit ?: NetUnit.ML,
        profile = null,
        off = nutrition,
        sourceLabel = BARCODE_SOURCE_OFF
    )
}

internal fun buildBarcodeProduct(
    draft: BarcodeDraft,
    priceIdr: Double,
    netValue: Double,
    unit: NetUnit,
    applyOff: (RawShelfProduct, OpenFoodFactsClient.OffLookupResult) -> RawShelfProduct
): RawShelfProduct? {
    if (!priceIdr.isFinite() || priceIdr <= 0.0) return null
    if (!netValue.isFinite() || netValue <= 0.0) return null
    if (unit !in draft.allowedUnits) return null

    val base = RawShelfProduct(
        id = "barcode_${draft.barcode}",
        name = draft.name,
        priceIdr = priceIdr,
        isPriceEstimated = false,
        netContentValue = netValue,
        netContentUnit = unit,
        promoLabelSeen = null,
        sugarGPerPack = 0.0,
        proteinGPerPack = 0.0,
        caloriesKcalPerPack = 0.0,
        isNutritionEstimated = false,
        box2d = BoundingBox(ymin = 0, xmin = 0, ymax = 1000, xmax = 1000),
        shortInsight = "Dikenali dari barcode ${draft.barcode}.",
        isUserEdited = true,
        brand = draft.brand,
        category = draft.category
    )
    return when {
        draft.category == ProductCategory.NON_FOOD -> base.copy(
            isNutritionEstimated = false,
            isNutritionVerified = false,
            nutritionSource = NutritionSource.NOT_APPLICABLE
        )
        draft.profile != null -> IndonesianProductCatalog.applyProfile(base, draft.profile)
        draft.off != null -> applyOff(base, draft.off)
        else -> null
    }
}
