package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.IndonesianProductCatalog
import com.example.domain.ShelfMathEngine
import com.example.model.BoundingBox
import com.example.model.ComparisonViewMode
import com.example.model.DetectionConfidence
import com.example.model.DietPreferences
import com.example.model.FavoriteProductEntity
import com.example.model.NetUnit
import com.example.model.NutritionSource
import com.example.model.ProductCategory
import com.example.model.ProductFilter
import com.example.model.RankedProduct
import com.example.model.RawShelfProduct
import com.example.model.ScanHistoryEntity
import com.example.model.ShelfAnalysisResult
import com.example.model.AppLanguage
import com.example.model.ShoppingGoal
import com.example.ui.i18n.AppStrings
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.tr
import com.example.ui.theme.RakLensRadii
import com.example.ui.theme.RakLensThemeTokens
import com.example.ui.theme.TabularMetricStyle
import com.example.ui.theme.TabularSmallStyle
import kotlin.math.roundToInt

/**
 * Hydrates stored ScanHistoryItem records back into full RawShelfProduct objects
 * enriched with bundled BPOM catalog facts so goal switching, nutrition grading,
 * allergen checks, detail sheets, and product edits work seamlessly.
 */
fun hydrateHistoryEntryToProducts(entry: ScanHistoryEntity): List<RawShelfProduct> {
    if (entry.summaryItems.isNotEmpty()) {
        return entry.summaryItems.mapIndexed { idx, item ->
            val unit = NetUnit.fromRaw(item.netContentUnit)
            val category = ProductCategory.fromRaw(item.category)
            val base = RawShelfProduct(
                id = "hist_${entry.id}_$idx",
                name = item.name.ifBlank { "Produk #${idx + 1}" },
                priceIdr = item.priceIdr.coerceAtLeast(100.0),
                isPriceEstimated = false,
                netContentValue = item.netContentValue.coerceAtLeast(1.0),
                netContentUnit = unit,
                promoLabelSeen = null,
                sugarGPerPack = item.sugarGPerPack.coerceAtLeast(0.0),
                proteinGPerPack = item.proteinGPerPack.coerceAtLeast(0.0),
                caloriesKcalPerPack = item.caloriesKcalPerPack.coerceAtLeast(0.0),
                isNutritionEstimated = !category.supportsNutrition,
                box2d = BoundingBox(0, 0, 100, 100),
                shortInsight = item.shortInsight,
                isUserEdited = false,
                isNutritionVerified = false,
                confidence = DetectionConfidence.HIGH,
                category = category,
                nutritionSource = if (category.supportsNutrition) NutritionSource.AI_ESTIMATE else NutritionSource.NOT_APPLICABLE
            )
            if (category.supportsNutrition) {
                IndonesianProductCatalog.calibrate(base)
            } else {
                base
            }
        }
    }

    if (entry.winnerName.isBlank()) return emptyList()
    val unit = NetUnit.fromRaw(entry.winnerUnit)
    val fallback = RawShelfProduct(
        id = "hist_${entry.id}_winner",
        name = entry.winnerName,
        priceIdr = entry.winnerPricePer100.coerceAtLeast(100.0),
        isPriceEstimated = true,
        netContentValue = if (unit == NetUnit.PCS) 1.0 else 100.0,
        netContentUnit = unit,
        promoLabelSeen = null,
        sugarGPerPack = 0.0,
        proteinGPerPack = 0.0,
        caloriesKcalPerPack = 0.0,
        isNutritionEstimated = true,
        box2d = BoundingBox(0, 0, 100, 100),
        shortInsight = entry.shelfSummary,
        confidence = DetectionConfidence.MEDIUM,
        category = ProductCategory.FOOD_BEVERAGE,
        nutritionSource = NutritionSource.AI_ESTIMATE
    )
    return listOf(IndonesianProductCatalog.calibrate(fallback))
}

/**
 * Hydrates a FavoriteProductEntity into a RankedProduct + single-item ShelfAnalysisResult
 * so the full ProductDetailSheet (BPOM facts, GGL grade, allergens, sugar diary) can open directly.
 */
fun hydrateFavoriteToDetail(
    fav: FavoriteProductEntity,
    dietPreferences: DietPreferences = DietPreferences()
): Pair<RankedProduct, ShelfAnalysisResult> {
    val unit = NetUnit.fromRaw(fav.netContentUnit)
    val category = ProductCategory.fromRaw(fav.category)
    val base = RawShelfProduct(
        id = "fav_${fav.id}",
        name = fav.productName.ifBlank { "Produk Favorit" },
        priceIdr = fav.priceIdr.coerceAtLeast(100.0),
        isPriceEstimated = fav.priceEstimated,
        netContentValue = fav.netContentValue.coerceAtLeast(1.0),
        netContentUnit = unit,
        promoLabelSeen = null,
        sugarGPerPack = fav.sugarGPerPack.coerceAtLeast(0.0),
        proteinGPerPack = fav.proteinGPerPack.coerceAtLeast(0.0),
        caloriesKcalPerPack = fav.caloriesKcalPerPack.coerceAtLeast(0.0),
        isNutritionEstimated = false,
        box2d = BoundingBox(0, 0, 100, 100),
        shortInsight = fav.note,
        isUserEdited = false,
        isNutritionVerified = false,
        confidence = DetectionConfidence.HIGH,
        category = category,
        nutritionSource = if (category.supportsNutrition) NutritionSource.AI_ESTIMATE else NutritionSource.NOT_APPLICABLE
    )
    val calibrated = if (category.supportsNutrition) {
        IndonesianProductCatalog.calibrate(base)
    } else {
        base
    }
    val analysis = ShelfMathEngine.evaluate(
        products = listOf(calibrated),
        goal = ShoppingGoal.PALING_HEMAT,
        aiShelfSummary = fav.note,
        dietPreferences = dietPreferences
    )
    return analysis.rankedProducts.first() to analysis
}

fun buildFavoritesShareText(
    items: List<FavoriteProductEntity>,
    budgetIdr: Double = 0.0,
    language: AppLanguage = AppLanguage.ID
): String {
    if (items.isEmpty()) {
        return if (language == AppLanguage.EN) {
            "RakLens shopping list is still empty."
        } else {
            "Daftar belanja RakLens masih kosong."
        }
    }
    val remaining = items.filter { !it.purchased }
    val purchased = items.filter { it.purchased }
    val remainingTotal = remaining.sumOf { it.priceIdr * it.quantity.coerceAtLeast(1) }
    return buildString {
        appendLine(
            if (language == AppLanguage.EN) {
                "RakLens Shopping List (${items.size} items)"
            } else {
                "Daftar Belanja RakLens (${items.size} produk)"
            }
        )
        if (remaining.isNotEmpty()) {
            appendLine()
            appendLine(if (language == AppLanguage.EN) "To buy:" else "Belum dibeli:")
            remaining.forEach { item ->
                val qty = item.quantity.coerceAtLeast(1)
                val lineTotal = ShelfMathEngine.formatIdr(item.priceIdr * qty)
                val qtyText = if (qty > 1) "${qty}x " else ""
                append("- [ ] $qtyText${item.productName} ($lineTotal)")
                if (item.note.isNotBlank()) append(" (${item.note})")
                appendLine()
            }
        }
        if (purchased.isNotEmpty()) {
            appendLine()
            appendLine(if (language == AppLanguage.EN) "Purchased:" else "Sudah dibeli:")
            purchased.forEach { item ->
                val qty = item.quantity.coerceAtLeast(1)
                val qtyText = if (qty > 1) "${qty}x " else ""
                appendLine("- [x] $qtyText${item.productName}")
            }
        }
        appendLine()
        appendLine(
            if (language == AppLanguage.EN) {
                "Estimated remaining total: ${ShelfMathEngine.formatIdr(remainingTotal)}"
            } else {
                "Estimasi sisa belanja: ${ShelfMathEngine.formatIdr(remainingTotal)}"
            }
        )
        if (budgetIdr > 0.0) {
            appendLine(
                if (language == AppLanguage.EN) {
                    "Target budget: ${ShelfMathEngine.formatIdr(budgetIdr)}"
                } else {
                    "Target budget: ${ShelfMathEngine.formatIdr(budgetIdr)}"
                }
            )
        }
        append(if (language == AppLanguage.EN) "Created with RakLens" else "Dibuat dengan RakLens")
    }
}

@Composable
fun HistoryDetailView(
    entry: ScanHistoryEntity,
    timestampLabel: String,
    dietPreferences: DietPreferences,
    favoriteNames: Set<String>,
    onBack: () -> Unit,
    onDeleteEntry: () -> Unit,
    onToggleFavorite: ((RankedProduct) -> Unit)? = null,
    onPersistUpdatedHistory: ((ScanHistoryEntity, ShelfAnalysisResult) -> Unit)? = null,
    onLogConsumed: ((RawShelfProduct) -> Unit)? = null,
    onShareAnalysis: ((ShelfAnalysisResult) -> Unit)? = null,
    onLogEvent: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val colors = RakLensThemeTokens.colors
    val lang = LocalAppLanguage.current
    val haptics = LocalHapticFeedback.current

    var rawProducts by remember(entry.id) { mutableStateOf(hydrateHistoryEntryToProducts(entry)) }
    var selectedGoal by remember(entry.id) { mutableStateOf(entry.safeGoal()) }
    var activeFilter by remember(entry.id) { mutableStateOf(ProductFilter.SEMUA) }
    var viewMode by remember(entry.id) { mutableStateOf(ComparisonViewMode.CARDS) }
    var searchQuery by remember(entry.id) { mutableStateOf("") }
    var selectedProductId by remember(entry.id) { mutableStateOf<String?>(null) }
    var detailProductId by remember(entry.id) { mutableStateOf<String?>(null) }
    var editingProduct by remember(entry.id) { mutableStateOf<RawShelfProduct?>(null) }
    var isCompareMode by remember(entry.id) { mutableStateOf(false) }
    var compareProductIds by remember(entry.id) { mutableStateOf<List<String>>(emptyList()) }

    // Keep products synced if parent entry reloads externally
    LaunchedEffect(entry.id, entry.summaryItems) {
        if (editingProduct == null) {
            rawProducts = hydrateHistoryEntryToProducts(entry)
        }
    }

    val analysis = remember(rawProducts, selectedGoal, entry.shelfSummary, dietPreferences) {
        ShelfMathEngine.evaluate(
            products = rawProducts,
            goal = selectedGoal,
            aiShelfSummary = entry.shelfSummary,
            dietPreferences = dietPreferences
        )
    }

    val filteredProducts = remember(analysis.rankedProducts, activeFilter, searchQuery) {
        val base = when (activeFilter) {
            ProductFilter.SEMUA -> analysis.rankedProducts
            ProductFilter.PROMO_JEBAKAN -> analysis.rankedProducts.filter { it.isFakePromo || it.isOverpriced }
            ProductFilter.RENDAH_GULA -> analysis.rankedProducts.filter {
                it.product.category.supportsNutrition && !it.isHighSugar
            }
            ProductFilter.TERVERIFIKASI -> analysis.rankedProducts.filter {
                it.product.isNutritionVerified && it.product.category.supportsNutrition
            }
        }
        val q = searchQuery.trim().lowercase()
        if (q.isBlank()) base else base.filter {
            it.product.name.lowercase().contains(q) || it.product.brand.lowercase().contains(q)
        }
    }

    fun applyProductsAndPersist(updatedList: List<RawShelfProduct>) {
        rawProducts = updatedList
        val updatedAnalysis = ShelfMathEngine.evaluate(
            products = updatedList,
            goal = selectedGoal,
            aiShelfSummary = entry.shelfSummary,
            dietPreferences = dietPreferences
        )
        onPersistUpdatedHistory?.invoke(entry, updatedAnalysis)
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize()
                .testTag("history_detail_screen"),
            contentPadding = PaddingValues(top = 10.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Top Detail Header Bar
            item(key = "history_detail_topbar") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onBack()
                            },
                            shape = CircleShape,
                            color = colors.surfaceCard,
                            border = BorderStroke(1.dp, colors.borderHairline),
                            modifier = Modifier
                                .size(42.dp)
                                .testTag("history_detail_back_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = tr("Back to history list", "Kembali ke daftar riwayat"),
                                    tint = colors.inkPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = entry.storeName.ifBlank { tr("Scan History Details", "Detail Riwayat Scan") },
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.inkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "$timestampLabel • ${rawProducts.size} ${tr("items", "produk")}",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.inkSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (onShareAnalysis != null) {
                            Surface(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onLogEvent?.invoke("HISTORY_SHARE goal=${selectedGoal.name}")
                                    onShareAnalysis(analysis)
                                },
                                shape = CircleShape,
                                color = colors.surfaceCard,
                                border = BorderStroke(1.dp, colors.borderHairline),
                                modifier = Modifier
                                    .size(42.dp)
                                    .testTag("history_detail_share_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.Share,
                                        contentDescription = tr("Share history result", "Bagikan hasil riwayat"),
                                        tint = colors.inkPrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        Surface(
                            onClick = onDeleteEntry,
                            shape = CircleShape,
                            color = colors.surfaceCard,
                            border = BorderStroke(1.dp, colors.borderHairline),
                            modifier = Modifier
                                .size(42.dp)
                                .testTag("history_detail_delete_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.DeleteOutline,
                                    contentDescription = tr("Delete this history", "Hapus riwayat ini"),
                                    tint = colors.inkSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Edge-to-Edge Interactive Goal Switcher
            item(key = "history_goal_switcher") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Spacer(modifier = Modifier.width(8.dp))
                    ShoppingGoal.entries.forEach { goal ->
                        val isSelected = goal == selectedGoal
                        Surface(
                            onClick = {
                                if (selectedGoal != goal) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    selectedGoal = goal
                                    onLogEvent?.invoke("HISTORY_GOAL_SWITCH goal=${goal.name} entry=${entry.id}")
                                    val updated = ShelfMathEngine.evaluate(
                                        products = rawProducts,
                                        goal = goal,
                                        aiShelfSummary = entry.shelfSummary,
                                        dietPreferences = dietPreferences
                                    )
                                    onPersistUpdatedHistory?.invoke(entry, updated)
                                }
                            },
                            shape = RakLensRadii.Pill,
                            color = if (isSelected) colors.ctaContainer else colors.surfaceCard,
                            border = BorderStroke(
                                1.dp,
                                if (isSelected) colors.ctaContainer else colors.borderHairline
                            ),
                            modifier = Modifier
                                .height(40.dp)
                                .testTag("history_goal_${goal.name}")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 14.dp)
                            ) {
                                Text(
                                    text = AppStrings.goalTitle(goal, lang),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = if (isSelected) Color.White else colors.inkPrimary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                }
            }

            // Live Recalculated Hero Verdict Card
            if (analysis.winner != null) {
                item(key = "history_hero_verdict") {
                    val winnerName = analysis.winner.product.name.trim().lowercase()
                    val isWinnerFav = winnerName in favoriteNames
                    HeroVerdictCard(
                        analysis = analysis,
                        dietPreferences = dietPreferences,
                        isWinnerFavorite = isWinnerFav,
                        onToggleWinnerFavorite = onToggleFavorite?.let { cb ->
                            {
                                onLogEvent?.invoke("HISTORY_FAVORITE_TOGGLE product=\"${analysis.winner.product.name}\"")
                                cb(analysis.winner)
                            }
                        },
                        onShareClick = onShareAnalysis?.let { cb -> { cb(analysis) } },
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
            }

            // Comparison Header (Cards / Table / Compare 2)
            item(key = "history_comparison_header") {
                ComparisonSectionHeader(
                    productCount = filteredProducts.size,
                    viewMode = viewMode,
                    onChangeViewMode = { viewMode = it },
                    isCompareMode = isCompareMode,
                    selectedCompareCount = compareProductIds.size,
                    onToggleCompareMode = {
                        isCompareMode = !isCompareMode
                        if (!isCompareMode) compareProductIds = emptyList()
                    },
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }

            // Edge-to-Edge Product Filter Bar
            item(key = "history_filter_bar") {
                ProductFilterBar(
                    analysis = analysis,
                    activeFilter = activeFilter,
                    onSelectFilter = { activeFilter = it }
                )
            }

            if (analysis.rankedProducts.size >= 5) {
                item(key = "history_product_search") {
                    ShelfProductSearchBar(
                        query = searchQuery,
                        onQueryChange = { searchQuery = it.take(60) },
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
            }

            if (filteredProducts.isEmpty()) {
                item(key = "history_filtered_empty") {
                    Surface(
                        shape = RakLensRadii.Card,
                        color = colors.surfaceMuted,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = tr(
                                    "No products match this filter.",
                                    "Tidak ada produk yang cocok dengan filter ini."
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.inkSecondary,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = {
                                activeFilter = ProductFilter.SEMUA
                                searchQuery = ""
                            }) {
                                Text("Reset", color = colors.emeraldText)
                            }
                        }
                    }
                }
            } else if (viewMode == ComparisonViewMode.CARDS) {
                itemsIndexed(
                    items = filteredProducts,
                    key = { _, item -> item.product.id }
                ) { _, item ->
                    val isFav = item.product.name.trim().lowercase() in favoriteNames
                    RankedProductCard(
                        item = item,
                        analysis = analysis,
                        isSelected = item.product.id == selectedProductId,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            if (isCompareMode) {
                                compareProductIds = if (item.product.id in compareProductIds) {
                                    compareProductIds - item.product.id
                                } else {
                                    (compareProductIds + item.product.id).takeLast(2)
                                }
                            } else {
                                selectedProductId = item.product.id
                                detailProductId = item.product.id
                                onLogEvent?.invoke("HISTORY_PRODUCT_DETAIL product=\"${item.product.name}\"")
                            }
                        },
                        onEditClick = { product ->
                            editingProduct = product
                            onLogEvent?.invoke("HISTORY_PRODUCT_EDIT product=\"${product.name}\"")
                        },
                        onDetailClick = { product ->
                            selectedProductId = product.id
                            detailProductId = product.id
                            onLogEvent?.invoke("HISTORY_PRODUCT_DETAIL product=\"${product.name}\"")
                        },
                        avoidedAllergens = dietPreferences.avoidedAllergens,
                        isFavorite = isFav,
                        onToggleFavorite = onToggleFavorite?.let { cb ->
                            { ranked ->
                                onLogEvent?.invoke("HISTORY_FAVORITE_TOGGLE product=\"${ranked.product.name}\"")
                                cb(ranked)
                            }
                        },
                        isCompareMode = isCompareMode,
                        isSelectedForCompare = item.product.id in compareProductIds,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
            } else {
                item(key = "history_table") {
                    CompactComparisonTable(
                        analysis = analysis.copy(rankedProducts = filteredProducts),
                        selectedProductId = selectedProductId,
                        onSelectProduct = { id ->
                            selectedProductId = id
                            detailProductId = id
                        },
                        onEditClick = { editingProduct = it },
                        onDetailClick = { detailProductId = it.id },
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
            }
        }
    }

    // Detail Sheet for any product in this historical scan
    val activeDetail = detailProductId?.let { id ->
        analysis.rankedProducts.firstOrNull { it.product.id == id }
    }
    if (activeDetail != null) {
        val isFav = activeDetail.product.name.trim().lowercase() in favoriteNames
        ProductDetailSheet(
            item = activeDetail,
            analysis = analysis,
            isFavorite = isFav,
            isScanningNutritionLabel = false,
            nutritionScanError = null,
            dietPreferences = dietPreferences,
            onDismiss = { detailProductId = null },
            onEditClick = { product ->
                detailProductId = null
                editingProduct = product
            },
            onToggleFavorite = { ranked ->
                onToggleFavorite?.invoke(ranked)
            },
            onScanNutritionCamera = {},
            onScanNutritionGallery = {},
            isStandalone = true,
            onLogConsumed = onLogConsumed,
            onSelectSubstitute = { subId -> detailProductId = subId }
        )
    }

    // Edit Sheet for any product in this historical scan (persists edits!)
    val activeEditing = editingProduct
    if (activeEditing != null) {
        EditProductSheet(
            product = activeEditing,
            onDismiss = { editingProduct = null },
            onSave = { id, price, net, unit ->
                val updated = rawProducts.map { p ->
                    if (p.id == id) {
                        p.copy(
                            priceIdr = price,
                            netContentValue = net,
                            netContentUnit = unit,
                            isPriceEstimated = false,
                            isUserEdited = true
                        )
                    } else p
                }
                editingProduct = null
                applyProductsAndPersist(updated)
            },
            onSaveDetailed = { id, price, net, unit, category, name ->
                val updated = rawProducts.map { p ->
                    if (p.id == id) {
                        val edited = p.copy(
                            name = name.trim().ifBlank { p.name },
                            priceIdr = price,
                            netContentValue = net,
                            netContentUnit = unit,
                            category = category,
                            isPriceEstimated = false,
                            isUserEdited = true
                        )
                        if (category.supportsNutrition) IndonesianProductCatalog.calibrate(edited) else edited
                    } else p
                }
                editingProduct = null
                applyProductsAndPersist(updated)
            },
            onDelete = if (rawProducts.size > 1) {
                { id ->
                    val updated = rawProducts.filterNot { it.id == id }
                    editingProduct = null
                    if (detailProductId == id) detailProductId = null
                    applyProductsAndPersist(updated)
                }
            } else null
        )
    }

    // Compare 2 Products side-by-side inside History
    if (compareProductIds.size == 2) {
        val left = analysis.rankedProducts.firstOrNull { it.product.id == compareProductIds[0] }
        val right = analysis.rankedProducts.firstOrNull { it.product.id == compareProductIds[1] }
        if (left != null && right != null) {
            CompareProductsSheet(
                left = left,
                right = right,
                dietPreferences = dietPreferences,
                currency = analysis.currency,
                onDismiss = {
                    compareProductIds = emptyList()
                    isCompareMode = false
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditFavoriteSheet(
    item: FavoriteProductEntity,
    onDismiss: () -> Unit,
    onSave: (
        newName: String,
        newPriceIdr: Double,
        newNetValue: Double,
        newUnit: NetUnit,
        newCategory: ProductCategory,
        newNote: String,
        newQuantity: Int
    ) -> Unit,
    onDelete: () -> Unit
) {
    val colors = RakLensThemeTokens.colors
    val lang = LocalAppLanguage.current
    val haptics = LocalHapticFeedback.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var nameInput by remember(item.id) { mutableStateOf(item.productName) }
    var priceInput by remember(item.id) {
        val clean = if (item.priceIdr % 1.0 == 0.0) {
            item.priceIdr.roundToInt().toString()
        } else {
            String.format(java.util.Locale.US, "%.2f", item.priceIdr)
        }
        mutableStateOf(clean)
    }
    var netInput by remember(item.id) {
        val clean = if (item.netContentValue % 1.0 == 0.0) {
            item.netContentValue.toInt().toString()
        } else {
            item.netContentValue.toString()
        }
        mutableStateOf(clean)
    }
    var selectedUnit by remember(item.id) { mutableStateOf(NetUnit.fromRaw(item.netContentUnit)) }
    var selectedCategory by remember(item.id) { mutableStateOf(ProductCategory.fromRaw(item.category)) }
    var noteInput by remember(item.id) { mutableStateOf(item.note) }
    var quantity by remember(item.id) { mutableIntStateOf(item.quantity.coerceIn(1, 99)) }
    var showDeleteConfirm by remember(item.id) { mutableStateOf(false) }

    val validPrice = priceInput.replace(",", ".").toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
    val validNet = netInput.replace(",", ".").toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
    val validName = nameInput.trim().takeIf { it.isNotEmpty() }
    val isValid = validPrice != null && validNet != null && validName != null

    val previewPer100 = if (validPrice != null && validNet != null) {
        ShelfMathEngine.computeNormalizedUnitPrice(validPrice, validNet, selectedUnit)
    } else null

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = colors.brandGreen,
        unfocusedBorderColor = colors.borderHairline,
        focusedTextColor = colors.inkPrimary,
        unfocusedTextColor = colors.inkPrimary,
        focusedLabelColor = colors.emeraldText,
        unfocusedLabelColor = colors.inkSecondary
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surfaceCard,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 6.dp)
                .testTag("edit_favorite_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = tr("Edit Favorite Product", "Edit Produk Favorit"),
                style = MaterialTheme.typography.titleLarge,
                color = colors.inkPrimary
            )

            OutlinedTextField(
                value = nameInput,
                onValueChange = { nameInput = it.take(140) },
                label = { Text(tr("Product name", "Nama produk")) },
                singleLine = true,
                shape = RakLensRadii.Input,
                colors = fieldColors,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("edit_favorite_name_input")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = priceInput,
                    onValueChange = { priceInput = it.filter(Char::isDigit).take(9) },
                    label = { Text(tr("Price (Rp)", "Harga (Rp)")) },
                    singleLine = true,
                    shape = RakLensRadii.Input,
                    colors = fieldColors,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("edit_favorite_price_input")
                )
                OutlinedTextField(
                    value = netInput,
                    onValueChange = { netInput = it.filter { c -> c.isDigit() || c == '.' || c == ',' }.take(8) },
                    label = { Text(tr("Amount (${selectedUnit.symbol})", "Takaran (${selectedUnit.symbol})")) },
                    singleLine = true,
                    shape = RakLensRadii.Input,
                    colors = fieldColors,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("edit_favorite_net_input")
                )
            }

            // Unit selector pills (horizontally scrollable so labels like "lembar" / "fl oz" never wrap or clip)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                NetUnit.entries.forEach { unit ->
                    val active = unit == selectedUnit
                    val unitLabel = if (unit == NetUnit.SHEET && lang == AppLanguage.EN) "sheet" else unit.symbol
                    Surface(
                        onClick = { selectedUnit = unit },
                        shape = RakLensRadii.Pill,
                        color = if (active) colors.emeraldBg else colors.surfaceSubtle,
                        border = BorderStroke(1.dp, if (active) colors.emeraldAccent else colors.borderHairline),
                        modifier = Modifier.height(38.dp)
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = unitLabel,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = if (active) colors.emeraldText else colors.inkSecondary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            // Category toggle pills
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ProductCategory.entries.forEach { cat ->
                    val active = cat == selectedCategory
                    Surface(
                        onClick = { selectedCategory = cat },
                        shape = RakLensRadii.Pill,
                        color = if (active) colors.emeraldBg else colors.surfaceSubtle,
                        border = BorderStroke(1.dp, if (active) colors.emeraldAccent else colors.borderHairline),
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = AppStrings.categoryLabel(cat, lang),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (active) colors.emeraldText else colors.inkSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Quantity & live price preview row
            Surface(
                shape = RakLensRadii.Input,
                color = colors.surfaceSubtle,
                border = BorderStroke(1.dp, colors.borderHairline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = tr("Quantity", "Jumlah Beli"),
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.inkPrimary
                        )
                        if (previewPer100 != null) {
                            Text(
                                text = "${ShelfMathEngine.formatIdr(previewPer100)}${ShelfMathEngine.unitPriceShortSuffix(selectedUnit)}",
                                style = TabularSmallStyle,
                                color = colors.emeraldText
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            onClick = {
                                if (quantity > 1) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    quantity -= 1
                                }
                            },
                            shape = CircleShape,
                            color = colors.surfaceCard,
                            border = BorderStroke(1.dp, colors.borderHairline),
                            modifier = Modifier.size(34.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Filled.Remove, contentDescription = tr("Decrease", "Kurangi"), tint = colors.inkPrimary, modifier = Modifier.size(16.dp))
                            }
                        }
                        Text(
                            text = "$quantity",
                            style = TabularMetricStyle,
                            color = colors.inkPrimary
                        )
                        Surface(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                quantity = (quantity + 1).coerceAtMost(99)
                            },
                            shape = CircleShape,
                            color = colors.ctaContainer,
                            modifier = Modifier.size(34.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Filled.Add, contentDescription = tr("Increase", "Tambah"), tint = Color.White, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }

            OutlinedTextField(
                value = noteInput,
                onValueChange = { noteInput = it.take(200) },
                label = { Text(tr("Notes / store name (optional)", "Catatan / nama toko (opsional)")) },
                placeholder = { Text(tr("e.g., Bought at Indomaret, plain variant", "Contoh: Beli di Indomaret, varian plain")) },
                maxLines = 2,
                shape = RakLensRadii.Input,
                colors = fieldColors,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("edit_favorite_note_input")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { showDeleteConfirm = true },
                    shape = RakLensRadii.Pill,
                    border = BorderStroke(1.dp, colors.redAccent.copy(alpha = 0.45f)),
                    modifier = Modifier.height(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.DeleteOutline,
                        contentDescription = tr("Delete favorite", "Hapus favorit"),
                        tint = colors.redText,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Button(
                    onClick = {
                        if (validName != null && validPrice != null && validNet != null) {
                            onSave(
                                validName,
                                validPrice,
                                validNet,
                                selectedUnit,
                                selectedCategory,
                                noteInput.trim(),
                                quantity
                            )
                        }
                    },
                    enabled = isValid,
                    shape = RakLensRadii.Pill,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.ctaContainer,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("save_favorite_edit_button")
                ) {
                    Text(tr("Save Changes", "Simpan Perubahan"), style = MaterialTheme.typography.labelLarge)
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            shape = RakLensRadii.Card,
            containerColor = colors.surfaceCard,
            title = { Text(tr("Remove from Favorites?", "Hapus dari Favorit?")) },
            text = {
                Text(
                    tr(
                        "\"${item.productName}\" will be removed from your favorite shopping list.",
                        "\"${item.productName}\" akan dihapus dari daftar belanja favorit."
                    )
                )
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text(tr("Cancel", "Batal")) }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDelete()
                    }
                ) {
                    Text(tr("Delete", "Hapus"), color = colors.redText, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}
