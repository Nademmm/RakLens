package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TableRows
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.NutritionGrade
import com.example.domain.NutritionGradeCalculator
import com.example.domain.ShelfMathEngine
import com.example.model.AllergenDetector
import com.example.model.AllergenOption
import com.example.model.ComparisonViewMode
import com.example.model.NutritionSource
import com.example.model.ProductFilter
import com.example.model.RankedProduct
import com.example.model.RawShelfProduct
import com.example.model.ShelfAnalysisResult
import com.example.model.ShoppingGoal
import com.example.ui.theme.RakLensThemeTokens
import com.example.ui.theme.TabularMetricStyle
import com.example.ui.theme.TabularSmallStyle

@Composable
fun ComparisonSectionHeader(
    productCount: Int,
    viewMode: ComparisonViewMode,
    onChangeViewMode: (ComparisonViewMode) -> Unit,
    isCompareMode: Boolean = false,
    selectedCompareCount: Int = 0,
    onToggleCompareMode: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val colors = RakLensThemeTokens.colors
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = "Perbandingan Produk ($productCount)",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.inkPrimary
                )
                Text(
                    text = if (isCompareMode) {
                        "Pilih 2 produk untuk dibandingkan berdampingan ($selectedCompareCount/2)"
                    } else {
                        "Ketuk kartu untuk sorot di foto, atau buka Detail Gizi"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isCompareMode) colors.cobaltText else colors.inkSecondary
                )
            }

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = colors.surfaceMuted,
                border = BorderStroke(1.dp, colors.borderHairline)
            ) {
                Row(modifier = Modifier.padding(2.dp)) {
                    ViewToggleButton(
                        icon = Icons.Filled.GridView,
                        label = "Kartu",
                        selected = viewMode == ComparisonViewMode.CARDS,
                        onClick = { onChangeViewMode(ComparisonViewMode.CARDS) },
                        testTag = "view_mode_cards"
                    )
                    ViewToggleButton(
                        icon = Icons.Filled.TableRows,
                        label = "Tabel",
                        selected = viewMode == ComparisonViewMode.TABLE,
                        onClick = { onChangeViewMode(ComparisonViewMode.TABLE) },
                        testTag = "view_mode_table"
                    )
                }
            }
        }

        if (onToggleCompareMode != null && productCount >= 2) {
            Surface(
                onClick = onToggleCompareMode,
                shape = RoundedCornerShape(8.dp),
                color = if (isCompareMode) colors.cobaltBg else colors.surfaceCard,
                border = BorderStroke(
                    1.dp,
                    if (isCompareMode) colors.cobaltAccent else colors.borderHairline
                ),
                modifier = Modifier
                    .height(44.dp)
                    .testTag("compare_mode_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.CompareArrows,
                        contentDescription = null,
                        tint = if (isCompareMode) colors.cobaltText else colors.inkSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (isCompareMode) "Batal Bandingkan ($selectedCompareCount/2)" else "Bandingkan 2 Produk",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isCompareMode) colors.cobaltText else colors.inkPrimary
                    )
                }
            }
        }
    }
}

@Composable
private fun ViewToggleButton(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    val colors = RakLensThemeTokens.colors
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = if (selected) colors.surfaceCard else Color.Transparent,
        modifier = Modifier
            .height(44.dp)
            .clip(RoundedCornerShape(6.dp))
            .semantics { this.selected = selected }
            .clickable(role = Role.Tab, onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) colors.inkPrimary else colors.inkSecondary,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) colors.inkPrimary else colors.inkSecondary
            )
        }
    }
}

@Composable
fun ProductFilterBar(
    analysis: ShelfAnalysisResult,
    activeFilter: ProductFilter,
    onSelectFilter: (ProductFilter) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = RakLensThemeTokens.colors
    val trapCount = analysis.rankedProducts.count { it.isFakePromo }
    val lowSugarCount = analysis.rankedProducts.count {
        it.product.category.supportsNutrition && !it.isHighSugar
    }
    val verifiedCount = analysis.rankedProducts.count {
        it.product.category.supportsNutrition && it.product.isNutritionVerified
    }

    val options = buildList {
        add(ProductFilter.SEMUA to analysis.rankedProducts.size)
        if (trapCount > 0) add(ProductFilter.PROMO_JEBAKAN to trapCount)
        if (!analysis.isAllNonFood && lowSugarCount > 0) add(ProductFilter.RENDAH_GULA to lowSugarCount)
        if (!analysis.isAllNonFood && verifiedCount > 0) add(ProductFilter.TERVERIFIKASI to verifiedCount)
    }
    if (options.size <= 1) return

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .testTag("product_filter_bar"),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { (filter, count) ->
            val selected = filter == activeFilter
            Surface(
                onClick = { onSelectFilter(filter) },
                shape = RoundedCornerShape(8.dp),
                color = if (selected) colors.cobaltBg else colors.surfaceCard,
                border = BorderStroke(
                    if (selected) 1.5.dp else 1.dp,
                    if (selected) colors.cobaltAccent else colors.borderHairline
                ),
                modifier = Modifier
                    .height(44.dp)
                    .semantics { this.selected = selected }
                    .testTag("filter_chip_${filter.name.lowercase()}")
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "${filter.label} ($count)",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = if (selected) colors.cobaltText else colors.inkSecondary
                    )
                }
            }
        }
    }
}

@Composable
fun ShelfProductSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = RakLensThemeTokens.colors
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        shape = RoundedCornerShape(10.dp),
        placeholder = {
            Text(
                text = "Cari merek atau varian di rak ini...",
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkSecondary
            )
        },
        leadingIcon = {
            Icon(
                imageVector = Icons.Filled.Search,
                contentDescription = "Cari produk",
                tint = colors.inkSecondary,
                modifier = Modifier.size(18.dp)
            )
        },
        trailingIcon = if (query.isNotBlank()) {
            {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Hapus pencarian",
                        tint = colors.inkSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        } else null,
        modifier = modifier
            .fillMaxWidth()
            .testTag("shelf_search_input")
    )
}

fun filterRankedProducts(
    items: List<RankedProduct>,
    filter: ProductFilter,
    searchQuery: String = ""
): List<RankedProduct> {
    val byFilter = when (filter) {
        ProductFilter.SEMUA -> items
        ProductFilter.PROMO_JEBAKAN -> items.filter { it.isFakePromo }
        ProductFilter.RENDAH_GULA -> items.filter { it.product.category.supportsNutrition && !it.isHighSugar }
        ProductFilter.TERVERIFIKASI -> items.filter { it.product.category.supportsNutrition && it.product.isNutritionVerified }
    }
    val q = searchQuery.trim().lowercase()
    if (q.isBlank()) return byFilter
    return byFilter.filter { ranked ->
        val p = ranked.product
        p.name.lowercase().contains(q) || p.brand.lowercase().contains(q)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RankedProductCard(
    item: RankedProduct,
    analysis: ShelfAnalysisResult,
    isSelected: Boolean,
    onClick: () -> Unit,
    onEditClick: (RawShelfProduct) -> Unit,
    onDetailClick: (RawShelfProduct) -> Unit = {},
    avoidedAllergens: Set<AllergenOption> = emptySet(),
    isFavorite: Boolean = false,
    onToggleFavorite: ((RankedProduct) -> Unit)? = null,
    isCompareMode: Boolean = false,
    isSelectedForCompare: Boolean = false,
    priceTrendNote: String? = null,
    modifier: Modifier = Modifier
) {
    val colors = RakLensThemeTokens.colors
    val unit = item.product.netContentUnit.symbol
    val supportsNutrition = item.product.category.supportsNutrition
    val isNutritionGoal = analysis.goal == ShoppingGoal.RENDAH_GULA || analysis.goal == ShoppingGoal.TINGGI_PROTEIN
    val borderColor = when {
        isSelectedForCompare -> colors.cobaltAccent
        isSelected -> colors.cobaltAccent
        item.isWinnerForGoal -> colors.emeraldAccent
        item.isFakePromo -> colors.redAccent.copy(alpha = 0.6f)
        else -> colors.borderHairline
    }
    val borderWidth = if (isSelectedForCompare || isSelected || item.isWinnerForGoal) 2.dp else 1.dp

    val barProgress = computeRelativeProgress(item, analysis)
    val barColor = when {
        !supportsNutrition && !analysis.isAllNonFood && isNutritionGoal -> colors.inkMuted
        item.isWinnerForGoal -> colors.emeraldAccent
        item.isFakePromo || item.isHighSugar -> colors.redAccent
        item.isOverpriced -> colors.amberAccent
        else -> colors.cobaltAccent
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = colors.surfaceCard,
        border = BorderStroke(borderWidth, borderColor),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag("product_card_${item.product.id}")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            // Top Row: Rank + Title + Action Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val rankBg = when {
                        item.isWinnerForGoal -> Color(0xFF047857)
                        item.isFakePromo || item.isHighSugar -> Color(0xFFB91C1C)
                        item.isOverpriced -> Color(0xFFB45309)
                        else -> colors.ctaContainer
                    }
                    val rankContentColor = when {
                        item.isWinnerForGoal || item.isFakePromo || item.isHighSugar || item.isOverpriced -> Color.White
                        else -> colors.ctaContent
                    }
                    Surface(
                        color = rankBg,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = "#${item.rank}",
                            style = TabularSmallStyle.copy(fontWeight = FontWeight.Bold),
                            color = rankContentColor,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.product.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.inkPrimary
                        )
                        if (!item.product.promoLabelSeen.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = "Tag promo: \"${item.product.promoLabelSeen}\"",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (item.isFakePromo) colors.redText else colors.cobaltText
                            )
                        }
                    }
                }

                // Action buttons with 44dp minimum tap target
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (onToggleFavorite != null) {
                        Surface(
                            onClick = { onToggleFavorite(item) },
                            shape = RoundedCornerShape(8.dp),
                            color = if (isFavorite) colors.cobaltBg else colors.surfaceMuted,
                            border = BorderStroke(
                                1.dp,
                                if (isFavorite) colors.cobaltAccent.copy(alpha = 0.5f) else colors.borderHairline
                            ),
                            modifier = Modifier
                                .size(44.dp)
                                .testTag("favorite_button_${item.product.id}")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (isFavorite) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                                    contentDescription = if (isFavorite) "Hapus dari favorit" else "Simpan ke favorit",
                                    tint = if (isFavorite) colors.cobaltText else colors.inkPrimary,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }

                    Surface(
                        onClick = { onEditClick(item.product) },
                        shape = RoundedCornerShape(8.dp),
                        color = colors.surfaceMuted,
                        border = BorderStroke(1.dp, colors.borderHairline),
                        modifier = Modifier
                            .height(44.dp)
                            .testTag("edit_button_${item.product.id}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Edit,
                                contentDescription = "Edit harga atau isi",
                                tint = colors.inkPrimary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Edit",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.inkPrimary
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Semantic & Transparency Badges
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (item.isWinnerForGoal) {
                    val winnerText = if (analysis.isAllNonFood && isNutritionGoal) {
                        "#1 TERHEMAT"
                    } else {
                        analysis.goal.winnerBadge
                    }
                    BadgePill(
                        text = winnerText,
                        bgColor = colors.emeraldBg,
                        textColor = colors.emeraldText,
                        borderColor = colors.emeraldAccent.copy(alpha = 0.45f)
                    )
                }
                if (!supportsNutrition) {
                    BadgePill(
                        text = "Non-Makanan",
                        bgColor = colors.surfaceMuted,
                        textColor = colors.inkSecondary,
                        borderColor = colors.borderStrong
                    )
                }
                if (item.isFakePromo) {
                    BadgePill(
                        text = "PROMO JEBAKAN (+${item.percentMoreExpensiveThanBest}%)",
                        bgColor = colors.redBg,
                        textColor = colors.redText,
                        borderColor = colors.redAccent.copy(alpha = 0.45f)
                    )
                } else if (item.isOverpriced) {
                    BadgePill(
                        text = "KURANG HEMAT (+${item.percentMoreExpensiveThanBest}%)",
                        bgColor = colors.amberBg,
                        textColor = colors.amberText,
                        borderColor = colors.amberAccent.copy(alpha = 0.45f)
                    )
                }
                if (item.isHighSugar) {
                    BadgePill(
                        text = "GULA TINGGI",
                        bgColor = colors.redBg,
                        textColor = colors.redText,
                        borderColor = colors.redAccent.copy(alpha = 0.45f)
                    )
                }
                if (item.product.isUserEdited) {
                    BadgePill(
                        text = "Diedit manual",
                        bgColor = colors.cobaltBg,
                        textColor = colors.cobaltText,
                        borderColor = colors.cobaltAccent.copy(alpha = 0.4f)
                    )
                } else if (item.product.isPriceEstimated) {
                    BadgePill(
                        text = "Estimasi harga pasar",
                        bgColor = colors.surfaceMuted,
                        textColor = colors.inkSecondary,
                        borderColor = colors.borderHairline
                    )
                } else {
                    val tagText = item.product.priceEvidence
                        ?.takeIf { it.length <= 24 }
                        ?.let { "Label: $it" }
                        ?: "Harga rak terbaca"
                    BadgePill(
                        text = tagText,
                        bgColor = colors.emeraldBg,
                        textColor = colors.emeraldText,
                        borderColor = colors.emeraldAccent.copy(alpha = 0.35f)
                    )
                }
                if (supportsNutrition) {
                    when (item.product.nutritionSource) {
                        NutritionSource.CLOUD_CATALOG -> {
                            BadgePill(
                                text = "BPOM terverifikasi",
                                bgColor = colors.cobaltBg,
                                textColor = colors.cobaltText,
                                borderColor = colors.cobaltAccent.copy(alpha = 0.35f)
                            )
                        }
                        NutritionSource.SCANNED_LABEL -> {
                            BadgePill(
                                text = "Label gizi difoto",
                                bgColor = colors.emeraldBg,
                                textColor = colors.emeraldText,
                                borderColor = colors.emeraldAccent.copy(alpha = 0.35f)
                            )
                        }
                        NutritionSource.OPEN_FOOD_FACTS -> {
                            BadgePill(
                                text = "Open Food Facts",
                                bgColor = colors.cobaltBg,
                                textColor = colors.cobaltText,
                                borderColor = colors.cobaltAccent.copy(alpha = 0.35f)
                            )
                        }
                        NutritionSource.AI_ESTIMATE -> {
                            BadgePill(
                                text = "Estimasi gizi",
                                bgColor = colors.surfaceMuted,
                                textColor = colors.inkSecondary,
                                borderColor = colors.borderHairline
                            )
                        }
                        NutritionSource.NOT_APPLICABLE -> Unit
                    }
                }
                if (supportsNutrition) {
                    val ggl = NutritionGradeCalculator.evaluate(item.product)
                    if (ggl.grade in listOf(NutritionGrade.A, NutritionGrade.B, NutritionGrade.C, NutritionGrade.D)) {
                        val (gglBg, gglFg, gglBorder) = when (ggl.grade) {
                            NutritionGrade.A -> Triple(colors.emeraldBg, colors.emeraldText, colors.emeraldAccent.copy(alpha = 0.45f))
                            NutritionGrade.B -> Triple(colors.cobaltBg, colors.cobaltText, colors.cobaltAccent.copy(alpha = 0.4f))
                            NutritionGrade.C -> Triple(colors.amberBg, colors.amberText, colors.amberAccent.copy(alpha = 0.45f))
                            else -> Triple(colors.redBg, colors.redText, colors.redAccent.copy(alpha = 0.45f))
                        }
                        BadgePill(
                            text = "GGL ${ggl.grade.code}",
                            bgColor = gglBg,
                            textColor = gglFg,
                            borderColor = gglBorder
                        )
                    }
                }
                if (isCompareMode) {
                    BadgePill(
                        text = if (isSelectedForCompare) "Dipilih Bandingkan" else "Ketuk untuk Bandingkan",
                        bgColor = if (isSelectedForCompare) colors.cobaltBg else colors.surfaceMuted,
                        textColor = if (isSelectedForCompare) colors.cobaltText else colors.inkSecondary,
                        borderColor = if (isSelectedForCompare) colors.cobaltAccent else colors.borderHairline
                    )
                }
                if (!priceTrendNote.isNullOrBlank()) {
                    BadgePill(
                        text = priceTrendNote,
                        bgColor = colors.cobaltBg,
                        textColor = colors.cobaltText,
                        borderColor = colors.cobaltAccent.copy(alpha = 0.4f)
                    )
                }
                if (item.product.facingCount > 1) {
                    BadgePill(
                        text = "${item.product.facingCount}x di rak",
                        bgColor = colors.surfaceMuted,
                        textColor = colors.inkSecondary,
                        borderColor = colors.borderHairline
                    )
                }
                val allergenMatches = AllergenDetector.findMatches(item.product, avoidedAllergens)
                if (allergenMatches.isNotEmpty()) {
                    val allergenLabel = allergenMatches.joinToString(", ") { it.allergen.label }
                    BadgePill(
                        text = "Alergen: $allergenLabel",
                        bgColor = colors.redBg,
                        textColor = colors.redText,
                        borderColor = colors.redAccent.copy(alpha = 0.5f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 3-Column Swiss-Grid Metrics Strip
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = colors.surfaceSubtle,
                border = BorderStroke(1.dp, colors.borderHairline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    MetricColumn(
                        label = ShelfMathEngine.unitPriceColumnTitle(item.product.netContentUnit),
                        value = ShelfMathEngine.formatIdr(item.pricePer100Unit),
                        valueColor = when {
                            item.isWinnerForGoal -> colors.emeraldText
                            item.isFakePromo -> colors.redText
                            item.isOverpriced -> colors.amberText
                            else -> colors.inkPrimary
                        },
                        modifier = Modifier.weight(1.1f)
                    )
                    MetricColumn(
                        label = "Harga & Isi",
                        value = "${ShelfMathEngine.formatIdr(item.product.priceIdr)} / ${
                            ShelfMathEngine.formatNetContent(item.product.netContentValue, unit)
                        }",
                        valueColor = colors.inkPrimary,
                        modifier = Modifier.weight(1.1f)
                    )
                    if (supportsNutrition) {
                        MetricColumn(
                            label = "Gula • Prot • Kal",
                            value = "${ShelfMathEngine.formatDecimal(item.product.sugarGPerPack)}g • ${
                                ShelfMathEngine.formatDecimal(item.product.proteinGPerPack)
                            }g • ${item.product.caloriesKcalPerPack.toInt()}",
                            valueColor = if (item.isHighSugar) colors.redText else colors.inkPrimary,
                            modifier = Modifier.weight(1.2f)
                        )
                    } else {
                        MetricColumn(
                            label = "Komposisi Gizi",
                            value = "Tidak berlaku",
                            valueColor = colors.inkMuted,
                            modifier = Modifier.weight(1.2f)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Horizontal Progress Bar for Quick Visual Scanning
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(colors.surfaceMuted)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction = barProgress.coerceIn(0.08f, 1f))
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(999.dp))
                        .background(barColor)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = item.product.shortInsight,
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkSecondary
            )

            Spacer(modifier = Modifier.height(10.dp))

            val detailLabel = if (supportsNutrition) {
                "Lihat Detail Gizi & Komposisi"
            } else {
                "Lihat Detail Produk & Harga"
            }
            Surface(
                onClick = { onDetailClick(item.product) },
                shape = RoundedCornerShape(8.dp),
                color = colors.surfaceSubtle,
                border = BorderStroke(1.dp, colors.borderHairline),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .testTag("detail_button_${item.product.id}")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Info,
                            contentDescription = null,
                            tint = colors.cobaltText,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = detailLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.cobaltText
                        )
                    }
                    Icon(
                        imageVector = Icons.Filled.ChevronRight,
                        contentDescription = null,
                        tint = colors.cobaltText,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

private fun computeRelativeProgress(
    item: RankedProduct,
    analysis: ShelfAnalysisResult
): Float {
    val peers = analysis.rankedProducts.filter { it.product.netContentUnit == item.product.netContentUnit }
    val supportsNutrition = item.product.category.supportsNutrition
    return when (analysis.goal) {
        ShoppingGoal.PALING_HEMAT -> {
            val max = (peers.maxOfOrNull { it.pricePer100Unit } ?: analysis.maxPricePer100).coerceAtLeast(1.0)
            val min = (peers.minOfOrNull { it.pricePer100Unit } ?: analysis.minPricePer100).coerceAtLeast(1.0)
            if (max - min < 1.0) 1f else (1f - ((item.pricePer100Unit - min) / (max - min)).toFloat() * 0.78f)
        }
        ShoppingGoal.RENDAH_GULA -> {
            if (analysis.isAllNonFood) {
                val max = (peers.maxOfOrNull { it.pricePer100Unit } ?: analysis.maxPricePer100).coerceAtLeast(1.0)
                val min = (peers.minOfOrNull { it.pricePer100Unit } ?: analysis.minPricePer100).coerceAtLeast(1.0)
                if (max - min < 1.0) 1f else (1f - ((item.pricePer100Unit - min) / (max - min)).toFloat() * 0.78f)
            } else if (!supportsNutrition) {
                0.15f
            } else {
                val max = (peers.filter { it.product.category.supportsNutrition }.maxOfOrNull { it.sugarPer100Unit }
                    ?: analysis.maxSugarPer100).coerceAtLeast(0.1)
                (1f - (item.sugarPer100Unit / max).toFloat() * 0.8f)
            }
        }
        ShoppingGoal.TINGGI_PROTEIN -> {
            if (analysis.isAllNonFood) {
                val max = (peers.maxOfOrNull { it.pricePer100Unit } ?: analysis.maxPricePer100).coerceAtLeast(1.0)
                val min = (peers.minOfOrNull { it.pricePer100Unit } ?: analysis.minPricePer100).coerceAtLeast(1.0)
                if (max - min < 1.0) 1f else (1f - ((item.pricePer100Unit - min) / (max - min)).toFloat() * 0.78f)
            } else if (!supportsNutrition) {
                0.15f
            } else {
                val max = analysis.maxProteinPer10k.coerceAtLeast(0.1)
                (item.proteinPer10kIdr / max).toFloat()
            }
        }
        ShoppingGoal.PILIHAN_CERDAS -> {
            (item.smartScore / 100.0).toFloat()
        }
    }
}

@Composable
private fun MetricColumn(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    val colors = RakLensThemeTokens.colors
    Column(modifier = modifier.padding(end = 6.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = colors.inkMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            style = TabularMetricStyle.copy(fontSize = 12.sp, lineHeight = 16.sp),
            color = valueColor,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun BadgePill(
    text: String,
    bgColor: Color,
    textColor: Color,
    borderColor: Color
) {
    Surface(
        color = bgColor,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, borderColor)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = textColor,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
fun CompactComparisonTable(
    analysis: ShelfAnalysisResult,
    selectedProductId: String?,
    onSelectProduct: (String) -> Unit,
    onEditClick: (RawShelfProduct) -> Unit,
    onDetailClick: (RawShelfProduct) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colors = RakLensThemeTokens.colors
    val scrollState = rememberScrollState()

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = colors.surfaceCard,
        border = BorderStroke(1.dp, colors.borderHairline),
        modifier = modifier
            .fillMaxWidth()
            .testTag("comparison_table")
    ) {
        Column(modifier = Modifier.horizontalScroll(scrollState)) {
            // Table Header
            Row(
                modifier = Modifier
                    .background(colors.surfaceMuted)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TableCell("Produk", 160.dp, isHeader = true)
                TableCell("Harga", 88.dp, isHeader = true, alignEnd = true)
                TableCell("Isi", 68.dp, isHeader = true, alignEnd = true)
                TableCell("Per Unit", 98.dp, isHeader = true, alignEnd = true)
                TableCell("Gula", 58.dp, isHeader = true, alignEnd = true)
                TableCell("Prot", 58.dp, isHeader = true, alignEnd = true)
                TableCell("Kal", 56.dp, isHeader = true, alignEnd = true)
                TableCell("Detail", 52.dp, isHeader = true, alignEnd = true)
                TableCell("Edit", 52.dp, isHeader = true, alignEnd = true)
            }

            analysis.rankedProducts.forEach { item ->
                val isSelected = item.product.id == selectedProductId
                val rowBg = when {
                    isSelected -> colors.cobaltBg
                    item.isWinnerForGoal -> colors.emeraldBg.copy(alpha = 0.55f)
                    else -> colors.surfaceCard
                }
                val unit = item.product.netContentUnit.symbol

                HorizontalDivider(thickness = 1.dp, color = colors.borderHairline)
                Row(
                    modifier = Modifier
                        .background(rowBg)
                        .clickable { onSelectProduct(item.product.id) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.width(160.dp).padding(end = 8.dp)) {
                        Text(
                            text = "#${item.rank} ${item.product.name}",
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.inkPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (item.isFakePromo || item.isHighSugar) {
                            Text(
                                text = if (item.isFakePromo) "Promo Jebakan" else "Gula Tinggi",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.redText
                            )
                        }
                    }

                    TableCell(
                        text = ShelfMathEngine.formatIdr(item.product.priceIdr),
                        width = 88.dp,
                        alignEnd = true,
                        isTabular = true,
                        color = colors.inkPrimary
                    )
                    TableCell(
                        text = ShelfMathEngine.formatNetContent(item.product.netContentValue, unit),
                        width = 68.dp,
                        alignEnd = true,
                        isTabular = true,
                        color = colors.inkPrimary
                    )
                    TableCell(
                        text = "${ShelfMathEngine.formatIdr(item.pricePer100Unit)}${ShelfMathEngine.unitPriceShortSuffix(item.product.netContentUnit)}",
                        width = 98.dp,
                        alignEnd = true,
                        isTabular = true,
                        color = if (item.isWinnerForGoal) colors.emeraldText else if (item.isOverpriced) colors.redText else colors.inkPrimary,
                        bold = item.isWinnerForGoal
                    )
                    val rowSupportsNutrition = item.product.category.supportsNutrition
                    TableCell(
                        text = if (rowSupportsNutrition) "${ShelfMathEngine.formatDecimal(item.product.sugarGPerPack)}g" else "N/A",
                        width = 58.dp,
                        alignEnd = true,
                        isTabular = true,
                        color = if (!rowSupportsNutrition) colors.inkMuted else if (item.isHighSugar) colors.redText else colors.inkPrimary
                    )
                    TableCell(
                        text = if (rowSupportsNutrition) "${ShelfMathEngine.formatDecimal(item.product.proteinGPerPack)}g" else "N/A",
                        width = 58.dp,
                        alignEnd = true,
                        isTabular = true,
                        color = if (!rowSupportsNutrition) colors.inkMuted else colors.inkPrimary
                    )
                    TableCell(
                        text = if (rowSupportsNutrition) "${item.product.caloriesKcalPerPack.toInt()}" else "N/A",
                        width = 56.dp,
                        alignEnd = true,
                        isTabular = true,
                        color = if (!rowSupportsNutrition) colors.inkMuted else colors.inkPrimary
                    )
                    Box(
                        modifier = Modifier.width(52.dp),
                        contentAlignment = Alignment.CenterEnd
                    ) {
                        IconButton(
                            onClick = { onDetailClick(item.product) },
                            modifier = Modifier
                                .size(44.dp)
                                .testTag("table_detail_button_${item.product.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Info,
                                contentDescription = "Detail gizi ${item.product.name}",
                                tint = colors.cobaltText,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Box(
                        modifier = Modifier.width(52.dp),
                        contentAlignment = Alignment.CenterEnd
                    ) {
                        IconButton(
                            onClick = { onEditClick(item.product) },
                            modifier = Modifier.size(44.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Edit,
                                contentDescription = "Edit ${item.product.name}",
                                tint = colors.inkSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TableCell(
    text: String,
    width: Dp,
    isHeader: Boolean = false,
    alignEnd: Boolean = false,
    isTabular: Boolean = false,
    color: Color? = null,
    bold: Boolean = false
) {
    val colors = RakLensThemeTokens.colors
    val resolvedColor = color ?: if (isHeader) colors.inkSecondary else colors.inkPrimary
    val style = when {
        isHeader -> MaterialTheme.typography.labelSmall.copy(color = colors.inkSecondary)
        isTabular -> TabularSmallStyle.copy(
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium,
            color = resolvedColor
        )
        else -> MaterialTheme.typography.bodySmall.copy(color = resolvedColor)
    }

    Text(
        text = text,
        style = style,
        color = resolvedColor,
        textAlign = if (alignEnd) TextAlign.End else TextAlign.Start,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.width(width)
    )
}
