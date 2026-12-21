package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkAdded
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.domain.ShelfMathEngine
import com.example.model.ShelfAnalysisResult
import com.example.model.ShoppingGoal
import com.example.ui.theme.RakLensThemeTokens
import com.example.ui.theme.TabularDisplayStyle
import com.example.ui.theme.TabularSmallStyle

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HeroVerdictCard(
    analysis: ShelfAnalysisResult,
    isSavingHistory: Boolean = false,
    isSavedHistory: Boolean = false,
    onSaveHistoryClick: (() -> Unit)? = null,
    onShareClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val winner = analysis.winner ?: return
    val colors = RakLensThemeTokens.colors
    val unit = winner.product.netContentUnit.symbol
    val isNutritionGoal = analysis.goal == ShoppingGoal.RENDAH_GULA || analysis.goal == ShoppingGoal.TINGGI_PROTEIN
    val effectiveWinnerBadge = if (analysis.isAllNonFood && isNutritionGoal) {
        "#1 TERHEMAT (NON-MAKANAN)"
    } else {
        analysis.goal.winnerBadge
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = colors.surfaceCard,
        border = BorderStroke(1.5.dp, colors.emeraldAccent),
        modifier = modifier
            .fillMaxWidth()
            .testTag("hero_verdict_card")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Emerald Verdict Banner Strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.emeraldBg)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = colors.emeraldText,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "REKOMENDASI TERBAIK • $effectiveWinnerBadge",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.emeraldText
                    )
                }

                val mlBadgeLabel = when {
                    analysis.modelUsed == "local-cache" -> "Cache Lokal • 0 Kuota"
                    analysis.llmCallsMade == 0 && analysis.onDeviceMatchedCount > 0 -> "ML Lokal • 0 Kuota"
                    analysis.onDeviceMatchedCount > 0 && analysis.llmCallsMade > 0 -> "Hybrid ML • ${analysis.onDeviceMatchedCount}/${analysis.rankedProducts.size} Lokal"
                    else -> null
                }
                if (mlBadgeLabel != null) {
                    Surface(
                        color = colors.surfaceCard.copy(alpha = 0.9f),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, colors.emeraldAccent.copy(alpha = 0.45f)),
                        modifier = Modifier.testTag("hero_ml_efficiency_badge")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Memory,
                                contentDescription = null,
                                tint = colors.emeraldText,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = mlBadgeLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.emeraldText
                            )
                        }
                    }
                } else if (winner.product.isPriceEstimated && !winner.product.isUserEdited) {
                    Text(
                        text = "Estimasi harga",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.emeraldText
                    )
                }
            }

            HorizontalDivider(thickness = 1.dp, color = colors.emeraldDivider)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp)
            ) {
                // Winner Name + Key Unit Price
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = winner.product.name,
                            style = MaterialTheme.typography.titleLarge,
                            color = colors.inkPrimary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "${ShelfMathEngine.formatIdr(winner.product.priceIdr)} • Isi ${
                                ShelfMathEngine.formatNetContent(
                                    winner.product.netContentValue,
                                    unit
                                )
                            }",
                            style = TabularSmallStyle,
                            color = colors.inkSecondary
                        )
                    }

                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = ShelfMathEngine.formatIdr(winner.pricePer100Unit),
                            style = TabularDisplayStyle,
                            color = colors.emeraldText
                        )
                        Text(
                            text = ShelfMathEngine.unitPriceDenominatorLabel(winner.product.netContentUnit),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.inkSecondary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Exact Savings / Advantage Pill
                if (analysis.heroSavingsBadge.isNotBlank()) {
                    Surface(
                        color = colors.emeraldBg,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, colors.emeraldAccent.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = analysis.heroSavingsBadge,
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.emeraldText,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }

                if (analysis.heroReasonDetail.isNotBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = analysis.heroReasonDetail,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.inkSecondary
                    )
                }

                // Non-food nutrition transparency notice
                if (analysis.nonFoodCount > 0) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        color = colors.surfaceSubtle,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, colors.borderStrong),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("non_food_notice_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Info,
                                contentDescription = null,
                                tint = colors.cobaltAccent,
                                modifier = Modifier.size(16.dp).padding(top = 1.dp)
                            )
                            Text(
                                text = if (analysis.isAllNonFood) {
                                    "Produk di rak ini bukan makanan/minuman, sehingga komposisi gizi (gula, protein, kalori) tidak berlaku. Perbandingan difokuskan pada harga ${ShelfMathEngine.unitPriceDenominatorLabel(winner.product.netContentUnit)} dan deteksi promo jebakan."
                                } else {
                                    "Terdapat ${analysis.nonFoodCount} produk non-makanan di foto ini. Komposisi gizi hanya dihitung untuk produk makanan & minuman."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.inkPrimary
                            )
                        }
                    }
                }

                // Mixed-unit transparency note
                if (analysis.hasMixedUnits) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        color = colors.cobaltBg,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, colors.cobaltAccent.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Foto berisi satuan berbeda (ml/g/pcs). Status hemat dan promo jebakan dibandingkan per kelompok satuan.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.cobaltText,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                        )
                    }
                }

                // AI Shelf Summary Box
                if (analysis.aiShelfSummary.isNotBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        color = colors.surfaceSubtle,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, colors.borderHairline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Info,
                                contentDescription = null,
                                tint = colors.inkSecondary,
                                modifier = Modifier.size(16.dp).padding(top = 1.dp)
                            )
                            Text(
                                text = analysis.aiShelfSummary,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.inkPrimary
                            )
                        }
                    }
                }

                // Trap & Sugar Summary Alerts
                if (analysis.fakePromoCount > 0 || analysis.overpricedCount > 0 || analysis.highSugarCount > 0) {
                    Spacer(modifier = Modifier.height(10.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (analysis.fakePromoCount > 0) {
                            AlertPill(
                                text = "${analysis.fakePromoCount} Promo Jebakan",
                                bgColor = colors.redBg,
                                borderColor = colors.redAccent,
                                textColor = colors.redText
                            )
                        }
                        if (analysis.overpricedCount > 0) {
                            AlertPill(
                                text = "${analysis.overpricedCount} Kurang Hemat",
                                bgColor = colors.amberBg,
                                borderColor = colors.amberAccent,
                                textColor = colors.amberText
                            )
                        }
                        if (analysis.highSugarCount > 0) {
                            AlertPill(
                                text = "${analysis.highSugarCount} Gula Tinggi",
                                bgColor = colors.redBg,
                                borderColor = colors.redAccent,
                                textColor = colors.redText
                            )
                        }
                    }
                }

                if (onSaveHistoryClick != null || onShareClick != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (onSaveHistoryClick != null) {
                            OutlinedButton(
                                onClick = onSaveHistoryClick,
                                enabled = !isSavingHistory && !isSavedHistory,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (isSavedHistory) colors.emeraldAccent else colors.borderHairline
                                ),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = if (isSavedHistory) colors.emeraldBg else colors.surfaceSubtle,
                                    contentColor = if (isSavedHistory) colors.emeraldText else colors.inkPrimary,
                                    disabledContainerColor = if (isSavedHistory) colors.emeraldBg else colors.surfaceSubtle,
                                    disabledContentColor = if (isSavedHistory) colors.emeraldText else colors.inkSecondary
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("save_history_button")
                            ) {
                                if (isSavingHistory) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = colors.inkPrimary
                                    )
                                    Spacer(modifier = Modifier.size(8.dp))
                                    Text(
                                        text = "Menyimpan...",
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                } else {
                                    Icon(
                                        imageVector = if (isSavedHistory) Icons.Filled.CloudDone else Icons.Filled.BookmarkAdded,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.size(6.dp))
                                    Text(
                                        text = if (isSavedHistory) "Tersimpan" else "Simpan Riwayat",
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                }
                            }
                        }

                        if (onShareClick != null) {
                            OutlinedButton(
                                onClick = onShareClick,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, colors.borderStrong),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = colors.surfaceCard,
                                    contentColor = colors.inkPrimary
                                ),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("share_verdict_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Share,
                                    contentDescription = "Bagikan hasil scan",
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.size(6.dp))
                                Text(
                                    text = "Bagikan",
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AlertPill(
    text: String,
    bgColor: Color,
    borderColor: Color,
    textColor: Color
) {
    Surface(
        color = bgColor,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, borderColor.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Warning,
                contentDescription = null,
                tint = textColor,
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = textColor
            )
        }
    }
}
