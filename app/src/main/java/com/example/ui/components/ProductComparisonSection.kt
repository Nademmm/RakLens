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
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.TableRows
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.ShelfMathEngine
import com.example.model.ComparisonViewMode
import com.example.model.RankedProduct
import com.example.model.RawShelfProduct
import com.example.model.ShelfAnalysisResult
import com.example.model.ShoppingGoal
import com.example.ui.theme.Amber50
import com.example.ui.theme.Amber500
import com.example.ui.theme.Amber700
import com.example.ui.theme.BorderHairline
import com.example.ui.theme.Cobalt50
import com.example.ui.theme.Cobalt600
import com.example.ui.theme.Cobalt700
import com.example.ui.theme.Emerald50
import com.example.ui.theme.Emerald500
import com.example.ui.theme.Emerald700
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.Red50
import com.example.ui.theme.Red500
import com.example.ui.theme.Red700
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceMuted
import com.example.ui.theme.SurfaceSubtle
import com.example.ui.theme.TabularMetricStyle
import com.example.ui.theme.TabularSmallStyle

@Composable
fun ComparisonSectionHeader(
    productCount: Int,
    viewMode: ComparisonViewMode,
    onChangeViewMode: (ComparisonViewMode) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column {
            Text(
                text = "Perbandingan Produk ($productCount)",
                style = MaterialTheme.typography.titleMedium,
                color = InkPrimary
            )
            Text(
                text = "Ketuk kartu untuk sorot di foto, atau edit harga/isi",
                style = MaterialTheme.typography.bodySmall,
                color = InkSecondary
            )
        }

        Surface(
            shape = RoundedCornerShape(8.dp),
            color = SurfaceMuted,
            border = BorderStroke(1.dp, BorderHairline)
        ) {
            Row(modifier = Modifier.padding(3.dp)) {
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
}

@Composable
private fun ViewToggleButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = if (selected) SurfaceCard else Color.Transparent,
        modifier = Modifier
            .height(36.dp)
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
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
                tint = if (selected) InkPrimary else InkSecondary,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) InkPrimary else InkSecondary
            )
        }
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
    isFavorite: Boolean = false,
    onToggleFavorite: ((RankedProduct) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val unit = item.product.netContentUnit.symbol
    val borderColor = when {
        isSelected -> Cobalt600
        item.isWinnerForGoal -> Emerald500
        item.isFakePromo -> Red500.copy(alpha = 0.55f)
        else -> BorderHairline
    }
    val borderWidth = if (isSelected || item.isWinnerForGoal) 1.5.dp else 1.dp

    val barProgress = computeRelativeProgress(item, analysis)
    val barColor = when {
        item.isWinnerForGoal -> Emerald500
        item.isFakePromo || item.isHighSugar -> Red500
        item.isOverpriced -> Amber500
        else -> Cobalt600
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = SurfaceCard,
        border = BorderStroke(borderWidth, borderColor),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag("product_card_${item.product.id}")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            // Top Row: Rank + Title + Edit Price/Size CTA
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val rankBg = when {
                        item.isWinnerForGoal -> Emerald500
                        item.isFakePromo || item.isHighSugar -> Red500
                        item.isOverpriced -> Amber500
                        else -> InkPrimary
                    }
                    Surface(
                        color = rankBg,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = "#${item.rank}",
                            style = TabularSmallStyle.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.product.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = InkPrimary
                        )
                        if (!item.product.promoLabelSeen.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = "Tag promo: \"${item.product.promoLabelSeen}\"",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (item.isFakePromo) Red700 else Cobalt700
                            )
                        }
                    }
                }

                // Action buttons: Favorite + Inline Price/Size Editor
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (onToggleFavorite != null) {
                        Surface(
                            onClick = { onToggleFavorite(item) },
                            shape = RoundedCornerShape(8.dp),
                            color = if (isFavorite) Cobalt50 else SurfaceMuted,
                            border = BorderStroke(
                                1.dp,
                                if (isFavorite) Cobalt600.copy(alpha = 0.45f) else BorderHairline
                            ),
                            modifier = Modifier
                                .size(38.dp)
                                .testTag("favorite_button_${item.product.id}")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (isFavorite) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                                    contentDescription = if (isFavorite) "Hapus dari favorit" else "Simpan ke favorit",
                                    tint = if (isFavorite) Cobalt700 else InkPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    Surface(
                        onClick = { onEditClick(item.product) },
                        shape = RoundedCornerShape(8.dp),
                        color = SurfaceMuted,
                        border = BorderStroke(1.dp, BorderHairline),
                        modifier = Modifier
                            .height(38.dp)
                            .testTag("edit_button_${item.product.id}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Edit,
                                contentDescription = "Edit harga atau isi",
                                tint = InkPrimary,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "Edit Harga/Isi",
                                style = MaterialTheme.typography.labelSmall,
                                color = InkPrimary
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
                    BadgePill(
                        text = analysis.goal.winnerBadge,
                        bgColor = Emerald50,
                        textColor = Emerald700,
                        borderColor = Emerald500.copy(alpha = 0.4f)
                    )
                }
                if (item.isFakePromo) {
                    BadgePill(
                        text = "PROMO JEBAKAN (+${item.percentMoreExpensiveThanBest}%)",
                        bgColor = Red50,
                        textColor = Red700,
                        borderColor = Red500.copy(alpha = 0.4f)
                    )
                } else if (item.isOverpriced) {
                    BadgePill(
                        text = "KURANG HEMAT (+${item.percentMoreExpensiveThanBest}%)",
                        bgColor = Amber50,
                        textColor = Amber700,
                        borderColor = Amber500.copy(alpha = 0.4f)
                    )
                }
                if (item.isHighSugar) {
                    BadgePill(
                        text = "GULA TINGGI",
                        bgColor = Red50,
                        textColor = Red700,
                        borderColor = Red500.copy(alpha = 0.4f)
                    )
                }
                if (item.product.isUserEdited) {
                    BadgePill(
                        text = "Diedit manual",
                        bgColor = Cobalt50,
                        textColor = Cobalt700,
                        borderColor = Cobalt600.copy(alpha = 0.35f)
                    )
                } else if (item.product.isPriceEstimated) {
                    BadgePill(
                        text = "Estimasi harga pasar",
                        bgColor = SurfaceMuted,
                        textColor = InkSecondary,
                        borderColor = BorderHairline
                    )
                }
                if (item.product.isNutritionEstimated) {
                    BadgePill(
                        text = "Estimasi gizi",
                        bgColor = SurfaceMuted,
                        textColor = InkSecondary,
                        borderColor = BorderHairline
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 3-Column Swiss-Grid Metrics Strip
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = SurfaceSubtle,
                border = BorderStroke(1.dp, BorderHairline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    MetricColumn(
                        label = "Harga / 100$unit",
                        value = ShelfMathEngine.formatIdr(item.pricePer100Unit),
                        valueColor = when {
                            item.isWinnerForGoal -> Emerald700
                            item.isFakePromo -> Red700
                            item.isOverpriced -> Amber700
                            else -> InkPrimary
                        },
                        modifier = Modifier.weight(1.1f)
                    )
                    MetricColumn(
                        label = "Harga & Isi",
                        value = "${ShelfMathEngine.formatIdr(item.product.priceIdr)} / ${
                            ShelfMathEngine.formatNetContent(item.product.netContentValue, unit)
                        }",
                        valueColor = InkPrimary,
                        modifier = Modifier.weight(1.1f)
                    )
                    MetricColumn(
                        label = "Gula • Prot • Kal",
                        value = "${ShelfMathEngine.formatDecimal(item.product.sugarGPerPack)}g • ${
                            ShelfMathEngine.formatDecimal(item.product.proteinGPerPack)
                        }g • ${item.product.caloriesKcalPerPack.toInt()}",
                        valueColor = if (item.isHighSugar) Red700 else InkPrimary,
                        modifier = Modifier.weight(1.2f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Horizontal Progress Bar for Quick Visual Scanning
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(SurfaceMuted)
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
                color = InkSecondary
            )
        }
    }
}

private fun computeRelativeProgress(
    item: RankedProduct,
    analysis: ShelfAnalysisResult
): Float {
    return when (analysis.goal) {
        ShoppingGoal.PALING_HEMAT -> {
            // Best value = full emerald bar; expensive = shorter bar
            val max = analysis.maxPricePer100.coerceAtLeast(1.0)
            val min = analysis.minPricePer100.coerceAtLeast(1.0)
            if (max - min < 1.0) 1f else (1f - ((item.pricePer100Unit - min) / (max - min)).toFloat() * 0.78f)
        }
        ShoppingGoal.RENDAH_GULA -> {
            val max = analysis.maxSugarPer100.coerceAtLeast(0.1)
            (1f - (item.sugarPer100Unit / max).toFloat() * 0.8f)
        }
        ShoppingGoal.TINGGI_PROTEIN -> {
            val max = analysis.maxProteinPer10k.coerceAtLeast(0.1)
            (item.proteinPer10kIdr / max).toFloat()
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
    Column(modifier = modifier.padding(end = 6.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = InkMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            style = TabularMetricStyle.copy(fontSize = 13.sp),
            color = valueColor,
            maxLines = 1,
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
        shape = RoundedCornerShape(999.dp),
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
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = SurfaceCard,
        border = BorderStroke(1.dp, BorderHairline),
        modifier = modifier
            .fillMaxWidth()
            .testTag("comparison_table")
    ) {
        Column(modifier = Modifier.horizontalScroll(scrollState)) {
            // Table Header
            Row(
                modifier = Modifier
                    .background(SurfaceMuted)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TableCell("Produk", 160.dp, isHeader = true)
                TableCell("Harga", 88.dp, isHeader = true, alignEnd = true)
                TableCell("Isi", 68.dp, isHeader = true, alignEnd = true)
                TableCell("/100ml(g)", 92.dp, isHeader = true, alignEnd = true)
                TableCell("Gula", 58.dp, isHeader = true, alignEnd = true)
                TableCell("Prot", 58.dp, isHeader = true, alignEnd = true)
                TableCell("Kal", 56.dp, isHeader = true, alignEnd = true)
                TableCell("Edit", 48.dp, isHeader = true, alignEnd = true)
            }

            analysis.rankedProducts.forEachIndexed { idx, item ->
                val isSelected = item.product.id == selectedProductId
                val rowBg = when {
                    isSelected -> Cobalt50
                    item.isWinnerForGoal -> Emerald50.copy(alpha = 0.55f)
                    else -> SurfaceCard
                }
                val unit = item.product.netContentUnit.symbol

                HorizontalDivider(thickness = 1.dp, color = BorderHairline)
                Row(
                    modifier = Modifier
                        .background(rowBg)
                        .clickable { onSelectProduct(item.product.id) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.width(160.dp).padding(end = 8.dp)) {
                        Text(
                            text = "#${item.rank} ${item.product.name}",
                            style = MaterialTheme.typography.labelLarge,
                            color = InkPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (item.isFakePromo || item.isHighSugar) {
                            Text(
                                text = if (item.isFakePromo) "Promo Jebakan" else "Gula Tinggi",
                                style = MaterialTheme.typography.labelSmall,
                                color = Red700
                            )
                        }
                    }

                    TableCell(
                        text = ShelfMathEngine.formatIdr(item.product.priceIdr),
                        width = 88.dp,
                        alignEnd = true,
                        isTabular = true
                    )
                    TableCell(
                        text = ShelfMathEngine.formatNetContent(item.product.netContentValue, unit),
                        width = 68.dp,
                        alignEnd = true,
                        isTabular = true
                    )
                    TableCell(
                        text = ShelfMathEngine.formatIdr(item.pricePer100Unit),
                        width = 92.dp,
                        alignEnd = true,
                        isTabular = true,
                        color = if (item.isWinnerForGoal) Emerald700 else if (item.isOverpriced) Red700 else InkPrimary,
                        bold = item.isWinnerForGoal
                    )
                    TableCell(
                        text = "${ShelfMathEngine.formatDecimal(item.product.sugarGPerPack)}g",
                        width = 58.dp,
                        alignEnd = true,
                        isTabular = true,
                        color = if (item.isHighSugar) Red700 else InkPrimary
                    )
                    TableCell(
                        text = "${ShelfMathEngine.formatDecimal(item.product.proteinGPerPack)}g",
                        width = 58.dp,
                        alignEnd = true,
                        isTabular = true
                    )
                    TableCell(
                        text = "${item.product.caloriesKcalPerPack.toInt()}",
                        width = 56.dp,
                        alignEnd = true,
                        isTabular = true
                    )
                    Box(
                        modifier = Modifier.width(48.dp),
                        contentAlignment = Alignment.CenterEnd
                    ) {
                        IconButton(
                            onClick = { onEditClick(item.product) },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Edit,
                                contentDescription = "Edit ${item.product.name}",
                                tint = InkSecondary,
                                modifier = Modifier.size(16.dp)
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
    color: Color = InkPrimary,
    bold: Boolean = false
) {
    val style = when {
        isHeader -> MaterialTheme.typography.labelSmall.copy(color = InkSecondary)
        isTabular -> TabularSmallStyle.copy(
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium,
            color = color
        )
        else -> MaterialTheme.typography.bodySmall.copy(color = color)
    }

    Text(
        text = text,
        style = style,
        color = if (isHeader) InkSecondary else color,
        textAlign = if (alignEnd) TextAlign.End else TextAlign.Start,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.width(width)
    )
}
