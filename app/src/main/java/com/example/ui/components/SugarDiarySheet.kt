package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.LocalDrink
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.DailySugarLogRow
import com.example.domain.ShelfMathEngine
import com.example.model.AppLanguage
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.tr
import com.example.ui.theme.RakLensRadii
import com.example.ui.theme.RakLensThemeTokens
import com.example.ui.theme.TabularDisplayStyle
import com.example.ui.theme.TabularSmallStyle
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SugarDiarySheet(
    logs: List<DailySugarLogRow>,
    dailyLimitG: Int,
    onDeleteLog: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = RakLensThemeTokens.colors
    val lang = LocalAppLanguage.current
    val isEn = lang == AppLanguage.EN
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val totalSugar = logs.sumOf { it.sugarGrams }
    val totalProtein = logs.sumOf { it.proteinGrams }
    val totalKcal = logs.sumOf { it.caloriesKcal }.roundToInt()
    val safeLimit = dailyLimitG.coerceAtLeast(10)
    val ratio = (totalSugar / safeLimit.toDouble()).toFloat().coerceIn(0f, 1f)
    val percent = ((totalSugar / safeLimit.toDouble()) * 100.0).roundToInt()
    val isOver = totalSugar > safeLimit.toDouble()
    val barColor = when {
        isOver -> colors.redAccent
        percent >= 75 -> colors.amberAccent
        else -> colors.emeraldAccent
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RakLensRadii.SheetTop,
        containerColor = colors.surfaceCard
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding()
                .testTag("sugar_diary_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = tr("Today's Sugar Diary", "Diary Gula Hari Ini"),
                style = MaterialTheme.typography.titleLarge,
                color = colors.inkPrimary
            )
            Text(
                text = if (isEn) {
                    "Track your daily sugar intake against your personal target (${safeLimit}g/day). Resets automatically each day."
                } else {
                    "Pantau total asupan gula harianmu terhadap target batas pribadi (${safeLimit}g/hari). Catatan reset otomatis setiap pergantian hari."
                },
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkSecondary
            )

            Surface(
                shape = RakLensRadii.Card,
                color = if (isOver) colors.redBg else colors.surfaceSubtle,
                border = BorderStroke(1.dp, if (isOver) colors.redAccent.copy(alpha = 0.5f) else colors.borderHairline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Text(
                            text = "${ShelfMathEngine.formatDecimal(totalSugar)}g / ${safeLimit}g",
                            style = TabularDisplayStyle,
                            color = if (isOver) colors.redText else colors.inkPrimary
                        )
                        Text(
                            text = if (isEn) "$percent% of daily limit" else "$percent% batas harian",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isOver) colors.redText else colors.inkSecondary
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(colors.surfaceMuted)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(ratio.coerceAtLeast(if (totalSugar > 0.0) 0.04f else 0f))
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(999.dp))
                                .background(barColor)
                        )
                    }
                    Text(
                        text = if (isEn) {
                            "Today's total: $totalKcal kcal • Protein ${ShelfMathEngine.formatDecimal(totalProtein)}g"
                        } else {
                            "Total hari ini: $totalKcal kkal • Protein ${ShelfMathEngine.formatDecimal(totalProtein)}g"
                        },
                        style = TabularSmallStyle,
                        color = colors.inkSecondary
                    )
                }
            }

            if (logs.isEmpty()) {
                Surface(
                    shape = RakLensRadii.Card,
                    color = colors.surfaceMuted,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.LocalDrink,
                            contentDescription = null,
                            tint = colors.inkMuted,
                            modifier = Modifier.size(28.dp)
                        )
                        Text(
                            text = tr("No intake logged today yet", "Belum ada konsumsi dicatat hari ini"),
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.inkPrimary
                        )
                        Text(
                            text = tr(
                                "Open Nutrition Details on any scanned product and tap \"Log Consumed Today\".",
                                "Buka Detail Gizi pada produk hasil scan lalu ketuk \"Catat Dikonsumsi Hari Ini\"."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.inkSecondary
                        )
                    }
                }
            } else {
                Surface(
                    shape = RakLensRadii.Card,
                    color = colors.surfaceCard,
                    border = BorderStroke(1.dp, colors.borderHairline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        logs.forEachIndexed { index, entry ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = entry.productName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.inkPrimary
                                    )
                                    Text(
                                        text = if (isEn) {
                                            "Sugar ${ShelfMathEngine.formatDecimal(entry.sugarGrams)}g • Protein ${ShelfMathEngine.formatDecimal(entry.proteinGrams)}g • ${entry.caloriesKcal.toInt()} kcal"
                                        } else {
                                            "Gula ${ShelfMathEngine.formatDecimal(entry.sugarGrams)}g • Protein ${ShelfMathEngine.formatDecimal(entry.proteinGrams)}g • ${entry.caloriesKcal.toInt()} kkal"
                                        },
                                        style = TabularSmallStyle,
                                        color = colors.inkSecondary
                                    )
                                }
                                IconButton(
                                    onClick = { onDeleteLog(entry.id) },
                                    modifier = Modifier.testTag("delete_sugar_log_${entry.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.DeleteOutline,
                                        contentDescription = "Hapus catatan",
                                        tint = colors.inkMuted
                                    )
                                }
                            }
                            if (index < logs.lastIndex) {
                                HorizontalDivider(color = colors.borderHairline)
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
        }
    }
}
