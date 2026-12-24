package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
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
import com.example.model.NetUnit
import com.example.model.NutritionSource
import com.example.model.ProductFilter
import com.example.model.ProductSubCategory
import com.example.model.RankedProduct
import com.example.model.RawShelfProduct
import com.example.model.ShelfAnalysisResult
import com.example.model.ShoppingGoal
import com.example.ui.i18n.AppStrings
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.tr
import com.example.ui.theme.RakLensRadii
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
    val lang = LocalAppLanguage.current
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = AppStrings.productsCount(productCount, lang),
                style = MaterialTheme.typography.titleMedium,
                color = colors.inkPrimary,
                modifier = Modifier.weight(1f).padding(end = 8.dp)
            )

            Surface(
                shape = RakLensRadii.Pill,
                color = colors.surfaceSubtle,
                border = BorderStroke(1.dp, colors.borderHairline)
            ) {
                Row(modifier = Modifier.padding(3.dp)) {
                    ViewToggleButton(
                        icon = Icons.Filled.GridView,
                        label = AppStrings.cardsLabel(lang),
                        selected = viewMode == ComparisonViewMode.CARDS,
                        onClick = { onChangeViewMode(ComparisonViewMode.CARDS) },
                        testTag = "view_mode_cards"
                    )
                    ViewToggleButton(
                        icon = Icons.Filled.TableRows,
                        label = AppStrings.tableLabel(lang),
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
                shape = RakLensRadii.Pill,
                color = if (isCompareMode) colors.emeraldBg else colors.surfaceCard,
                border = BorderStroke(
                    1.dp,
                    if (isCompareMode) colors.ctaContainer else colors.borderHairline
                ),
                modifier = Modifier
                    .height(40.dp)
                    .testTag("compare_mode_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.CompareArrows,
                        contentDescription = null,
                        tint = if (isCompareMode) colors.emeraldText else colors.inkSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = AppStrings.compareTwoLabel(isCompareMode, selectedCompareCount, lang),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isCompareMode) colors.emeraldText else colors.inkPrimary,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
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
        shape = RakLensRadii.Pill,
        color = if (selected) colors.ctaContainer else Color.Transparent,
        modifier = Modifier
            .height(44.dp)
            .clip(RakLensRadii.Pill)
            .semantics { this.selected = selected }
            .clickable(role = Role.Tab, onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) Color.White else colors.inkSecondary,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) Color.White else colors.inkSecondary,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
fun ProductFilterBar(
    analysis: ShelfAnalysisResult,
    activeFilter: ProductFilter,
    onSelectFilter: (ProductFilter) -> Unit,
    selectedUnitFilter: NetUnit? = null,
    onSelectUnitFilter: ((NetUnit?) -> Unit)? = null,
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
    val unitCohorts = if (analysis.hasMixedUnits && onSelectUnitFilter != null) {
        analysis.rankedProducts
            .groupingBy { it.product.netContentUnit }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
    } else {
        emptyList()
    }

    val options = buildList {
        add(ProductFilter.SEMUA to analysis.rankedProducts.size)
        if (trapCount > 0) add(ProductFilter.PROMO_JEBAKAN to trapCount)
        if (!analysis.isAllNonFood && lowSugarCount > 0) add(ProductFilter.RENDAH_GULA to lowSugarCount)
        if (!analysis.isAllNonFood && verifiedCount > 0) add(ProductFilter.TERVERIFIKASI to verifiedCount)
    }
    if (options.size <= 1 && unitCohorts.size <= 1) return

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .testTag("product_filter_bar"),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { (filter, count) ->
            val selected = filter == activeFilter && selectedUnitFilter == null
            Surface(
                onClick = {
                    onSelectUnitFilter?.invoke(null)
                    onSelectFilter(filter)
                },
                shape = RakLensRadii.Pill,
                color = if (selected) colors.emeraldBg else colors.surfaceCard,
                border = BorderStroke(
                    if (selected) 1.5.dp else 1.dp,
                    if (selected) colors.ctaContainer else colors.borderHairline
                ),
                modifier = Modifier
                    .height(44.dp)
                    .semantics { this.selected = selected }
                    .testTag("filter_chip_${filter.name.lowercase()}")
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = AppStrings.filterLabel(filter, LocalAppLanguage.current) + " ($count)",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = if (selected) colors.emeraldText else colors.inkSecondary
                    )
                }
            }
        }
        unitCohorts.forEach { (unit, count) ->
            val isUnitSelected = selectedUnitFilter == unit
            Surface(
                onClick = {
                    onSelectFilter(ProductFilter.SEMUA)
                    onSelectUnitFilter?.invoke(if (isUnitSelected) null else unit)
                },
                shape = RakLensRadii.Pill,
                color = if (isUnitSelected) colors.cobaltBg else colors.surfaceCard,
                border = BorderStroke(
                    if (isUnitSelected) 1.5.dp else 1.dp,
                    if (isUnitSelected) colors.cobaltAccent else colors.borderHairline
                ),
                modifier = Modifier
                    .height(44.dp)
                    .semantics { this.selected = isUnitSelected }
                    .testTag("unit_filter_chip_${unit.name.lowercase()}")
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "${ShelfMathEngine.unitPriceDenominatorLabel(unit, LocalAppLanguage.current)} ($count)",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (isUnitSelected) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = if (isUnitSelected) colors.cobaltText else colors.inkSecondary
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
        shape = RakLensRadii.Pill,
        placeholder = {
            Text(
                text = AppStrings.searchPlaceholder(LocalAppLanguage.current),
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
    searchQuery: String = "",
    unitFilter: NetUnit? = null
): List<RankedProduct> {
    val byUnit = if (unitFilter == null) items else items.filter { it.product.netContentUnit == unitFilter }
    val byFilter = when (filter) {
        ProductFilter.SEMUA -> byUnit
        ProductFilter.PROMO_JEBAKAN -> byUnit.filter { it.isFakePromo }
        ProductFilter.RENDAH_GULA -> byUnit.filter { it.product.category.supportsNutrition && !it.isHighSugar }
        ProductFilter.TERVERIFIKASI -> byUnit.filter { it.product.category.supportsNutrition && it.product.isNutritionVerified }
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
    val haptics = LocalHapticFeedback.current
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
        shape = RakLensRadii.Card,
        color = colors.surfaceCard,
        border = BorderStroke(borderWidth, borderColor),
        modifier = modifier
            .fillMaxWidth()
            .clip(RakLensRadii.Card)
            .clickable(onClick = onClick)
            .testTag("product_card_${item.product.id}")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Row 1: Rank Pill + Product Name + Minimal Icon Controls (Bookmark & Edit)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f).padding(end = 6.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val rankBg = when {
                        item.isWinnerForGoal -> colors.ctaContainer
                        item.isFakePromo || item.isHighSugar -> colors.redAccent
                        item.isOverpriced -> colors.amberAccent
                        else -> colors.nightCanvas
                    }
                    val rankContentColor = if (item.isOverpriced) Color(0xFF1C1D1D) else Color.White
                    Surface(
                        color = rankBg,
                        shape = RakLensRadii.Pill
                    ) {
                        Text(
                            text = "#${item.rank}",
                            style = TabularSmallStyle.copy(fontWeight = FontWeight.Bold),
                            color = rankContentColor,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }

                    Text(
                        text = item.product.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.inkPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (onToggleFavorite != null) {
                        IconButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onToggleFavorite(item)
                            },
                            modifier = Modifier
                                .size(44.dp)
                                .testTag("favorite_button_${item.product.id}")
                        ) {
                            Icon(
                                imageVector = if (isFavorite) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                                contentDescription = if (isFavorite) "Hapus favorit" else "Simpan favorit",
                                tint = if (isFavorite) colors.emeraldText else colors.inkSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = { onEditClick(item.product) },
                        modifier = Modifier
                            .size(44.dp)
                            .testTag("edit_button_${item.product.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Edit,
                            contentDescription = "Edit harga atau isi",
                            tint = colors.inkSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // Row 2: Scannable Price & Unit Price (zero bulky 3-box table clutter)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = ShelfMathEngine.formatMoney(item.product.priceIdr, analysis.currency),
                        style = TabularMetricStyle.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold),
                        color = colors.inkPrimary
                    )
                    Text(
                        text = "• ${ShelfMathEngine.formatNetContent(item.product.netContentValue, unit)}",
                        style = TabularSmallStyle,
                        color = colors.inkSecondary
                    )
                }

                Text(
                    text = "${ShelfMathEngine.formatMoney(item.pricePer100Unit, analysis.currency)}${ShelfMathEngine.unitPriceShortSuffix(item.product.netContentUnit, LocalAppLanguage.current)}",
                    style = TabularMetricStyle.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold),
                    color = when {
                        item.isWinnerForGoal -> colors.emeraldText
                        item.isFakePromo -> colors.redText
                        item.isOverpriced -> colors.amberText
                        else -> colors.inkPrimary
                    }
                )
            }

            // Smoothly animated relative value comparison bar
            val animatedBar by animateFloatAsState(
                targetValue = barProgress.coerceIn(0.08f, 1f),
                animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
                label = "product_bar_${item.product.id}"
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(colors.surfaceMuted)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction = animatedBar)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(999.dp))
                        .background(barColor)
                )
            }

            // High-signal status chips ONLY (max 2-3 critical chips, zero badge clutter)
            val allergenMatches = AllergenDetector.findMatches(item.product, avoidedAllergens)
            val ggl = if (supportsNutrition) NutritionGradeCalculator.evaluate(item.product) else null
            val hasCriticalChips = item.isWinnerForGoal || !supportsNutrition || item.isFakePromo ||
                item.isOverpriced || item.isHighSugar || isCompareMode || allergenMatches.isNotEmpty() ||
                (ggl != null && ggl.grade in listOf(NutritionGrade.A, NutritionGrade.B, NutritionGrade.C, NutritionGrade.D)) ||
                !priceTrendNote.isNullOrBlank()

            if (hasCriticalChips) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (item.isWinnerForGoal) {
                        val winnerText = AppStrings.goalWinnerBadge(analysis.goal, analysis.isAllNonFood, LocalAppLanguage.current)
                        BadgePill(
                            text = winnerText,
                            bgColor = colors.emeraldBg,
                            textColor = colors.emeraldText,
                            borderColor = colors.emeraldAccent.copy(alpha = 0.35f)
                        )
                    }
                    if (!supportsNutrition) {
                        val subLabel = if (item.product.subCategory != ProductSubCategory.OTHER) {
                            AppStrings.subCategoryLabel(item.product.subCategory, LocalAppLanguage.current)
                        } else {
                            tr("Non-Food", "Non-Makanan")
                        }
                        val formatSuffix = item.product.packFormatLabel?.let { " • $it" }.orEmpty()
                        BadgePill(
                            text = "$subLabel$formatSuffix",
                            bgColor = colors.surfaceMuted,
                            textColor = colors.inkSecondary,
                            borderColor = colors.borderHairline
                        )
                    } else if (!item.product.packFormatLabel.isNullOrBlank()) {
                        BadgePill(
                            text = item.product.packFormatLabel,
                            bgColor = colors.surfaceMuted,
                            textColor = colors.inkSecondary,
                            borderColor = colors.borderHairline
                        )
                    }
                    if (item.isFakePromo) {
                        BadgePill(
                            text = AppStrings.promoTrapBadge(item.percentMoreExpensiveThanBest, LocalAppLanguage.current),
                            bgColor = colors.redBg,
                            textColor = colors.redText,
                            borderColor = colors.redAccent.copy(alpha = 0.4f)
                        )
                    } else if (item.isOverpriced) {
                        BadgePill(
                            text = AppStrings.overpricedBadge(item.percentMoreExpensiveThanBest, LocalAppLanguage.current),
                            bgColor = colors.amberBg,
                            textColor = colors.amberText,
                            borderColor = colors.amberAccent.copy(alpha = 0.4f)
                        )
                    }
                    if (item.isHighSugar) {
                        BadgePill(
                            text = AppStrings.highSugarBadge(LocalAppLanguage.current),
                            bgColor = colors.redBg,
                            textColor = colors.redText,
                            borderColor = colors.redAccent.copy(alpha = 0.4f)
                        )
                    }
                    if (ggl != null && ggl.grade in listOf(NutritionGrade.A, NutritionGrade.B, NutritionGrade.C, NutritionGrade.D)) {
                        val (gglBg, gglFg, gglBorder) = when (ggl.grade) {
                            NutritionGrade.A -> Triple(colors.emeraldBg, colors.emeraldText, colors.emeraldAccent.copy(alpha = 0.4f))
                            NutritionGrade.B -> Triple(colors.cobaltBg, colors.cobaltText, colors.cobaltAccent.copy(alpha = 0.35f))
                            NutritionGrade.C -> Triple(colors.amberBg, colors.amberText, colors.amberAccent.copy(alpha = 0.4f))
                            else -> Triple(colors.redBg, colors.redText, colors.redAccent.copy(alpha = 0.4f))
                        }
                        BadgePill(
                            text = "${tr("Grade", "GGL")} ${ggl.grade.code}",
                            bgColor = gglBg,
                            textColor = gglFg,
                            borderColor = gglBorder
                        )
                    }
                    if (isCompareMode) {
                        BadgePill(
                            text = if (isSelectedForCompare) tr("Selected", "Dipilih") else tr("Tap to Compare", "Pilih Bandingkan"),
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
                            borderColor = colors.cobaltAccent.copy(alpha = 0.35f)
                        )
                    }
                    if (allergenMatches.isNotEmpty()) {
                        val lang = LocalAppLanguage.current
                        BadgePill(
                            text = "${tr("Allergen", "Alergen")}: ${allergenMatches.joinToString(", ") { AppStrings.allergenLabel(it.allergen, lang) }}",
                            bgColor = colors.redBg,
                            textColor = colors.redText,
                            borderColor = colors.redAccent.copy(alpha = 0.45f)
                        )
                    }
                }
            }

            // Row 3: Compact 1-Line Nutrition Meta + Clean "Detail" Pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (supportsNutrition) {
                    val calUnit = tr("kcal", "kkal")
                    val sugarWord = tr("Sugar", "Gula")
                    Text(
                        text = "$sugarWord ${ShelfMathEngine.formatDecimal(item.product.sugarGPerPack)}g • Prot ${
                            ShelfMathEngine.formatDecimal(item.product.proteinGPerPack)
                        }g • ${item.product.caloriesKcalPerPack.toInt()} $calUnit",
                        style = TabularSmallStyle,
                        color = if (item.isHighSugar) colors.redText else colors.inkSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    )
                } else {
                    Row(
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = tr("Nutrition:", "Gizi:"),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.inkMuted
                        )
                        Text(
                            text = tr("Not applicable", "Tidak berlaku"),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.inkMuted
                        )
                    }
                }

                Surface(
                    onClick = { onDetailClick(item.product) },
                    shape = RakLensRadii.Pill,
                    color = colors.emeraldBg,
                    modifier = Modifier
                        .height(40.dp)
                        .testTag("detail_button_${item.product.id}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = tr("Details", "Detail"),
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.emeraldText
                        )
                        Icon(
                            imageVector = Icons.Filled.ChevronRight,
                            contentDescription = null,
                            tint = colors.emeraldText,
                            modifier = Modifier.size(16.dp)
                        )
                    }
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
        shape = RakLensRadii.Pill,
        border = BorderStroke(1.dp, borderColor.copy(alpha = 0.55f))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = textColor,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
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
        shape = RakLensRadii.Card,
        color = colors.surfaceCard,
        border = BorderStroke(1.dp, colors.borderHairline),
        modifier = modifier
            .fillMaxWidth()
            .testTag("comparison_table")
    ) {
        Column(modifier = Modifier.horizontalScroll(scrollState)) {
            // Adaptive Table Header Band
            Row(
                modifier = Modifier
                    .background(colors.headerRaised)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TableCell(tr("Product", "Produk"), 160.dp, isHeader = true)
                TableCell(tr("Price", "Harga"), 88.dp, isHeader = true, alignEnd = true)
                TableCell(tr("Size", "Isi"), 68.dp, isHeader = true, alignEnd = true)
                TableCell(tr("Per Unit", "Per Unit"), 98.dp, isHeader = true, alignEnd = true)
                TableCell(tr("Sugar", "Gula"), 58.dp, isHeader = true, alignEnd = true)
                TableCell("Prot", 58.dp, isHeader = true, alignEnd = true)
                TableCell(tr("Cal", "Kal"), 56.dp, isHeader = true, alignEnd = true)
                TableCell(tr("Info", "Detail"), 52.dp, isHeader = true, alignEnd = true)
                TableCell("Edit", 52.dp, isHeader = true, alignEnd = true)
            }

            analysis.rankedProducts.forEach { item ->
                val isSelected = item.product.id == selectedProductId
                val rowBg = when {
                    isSelected -> colors.cobaltBg
                    item.isWinnerForGoal -> colors.emeraldBg.copy(alpha = 0.65f)
                    else -> colors.surfaceCard
                }
                val unit = item.product.netContentUnit.symbol

                HorizontalDivider(thickness = 1.dp, color = colors.borderHairline)
                Row(
                    modifier = Modifier
                        .background(rowBg)
                        .clickable { onSelectProduct(item.product.id) }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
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
                                text = if (item.isFakePromo) tr("Promo Trap", "Promo Jebakan") else tr("High Sugar", "Gula Tinggi"),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.redText
                            )
                        }
                    }

                    TableCell(
                        text = ShelfMathEngine.formatMoney(item.product.priceIdr, analysis.currency),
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
                        text = "${ShelfMathEngine.formatMoney(item.pricePer100Unit, analysis.currency)}${ShelfMathEngine.unitPriceShortSuffix(item.product.netContentUnit, LocalAppLanguage.current)}",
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
                                tint = colors.emeraldText,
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
    val resolvedColor = color ?: if (isHeader) colors.onHeaderSecondary else colors.inkPrimary
    val style = when {
        isHeader -> MaterialTheme.typography.labelSmall.copy(color = resolvedColor, fontWeight = FontWeight.Bold)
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
