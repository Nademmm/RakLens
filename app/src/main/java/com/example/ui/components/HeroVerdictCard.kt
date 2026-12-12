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
import com.example.ui.theme.Amber50
import com.example.ui.theme.Amber500
import com.example.ui.theme.Amber700
import com.example.ui.theme.BorderHairline
import com.example.ui.theme.Emerald100
import com.example.ui.theme.Emerald50
import com.example.ui.theme.Emerald500
import com.example.ui.theme.Emerald700
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.Red50
import com.example.ui.theme.Red500
import com.example.ui.theme.Red700
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceSubtle
import com.example.ui.theme.TabularDisplayStyle
import com.example.ui.theme.TabularSmallStyle

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HeroVerdictCard(
    analysis: ShelfAnalysisResult,
    isSavingHistory: Boolean = false,
    isSavedHistory: Boolean = false,
    onSaveHistoryClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val winner = analysis.winner ?: return
    val unit = winner.product.netContentUnit.symbol

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = SurfaceCard,
        border = BorderStroke(1.5.dp, Emerald500),
        modifier = modifier
            .fillMaxWidth()
            .testTag("hero_verdict_card")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Emerald Verdict Banner Strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Emerald50)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = Emerald700,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "REKOMENDASI TERBAIK • ${analysis.goal.winnerBadge}",
                        style = MaterialTheme.typography.labelMedium,
                        color = Emerald700
                    )
                }

                if (winner.product.isPriceEstimated && !winner.product.isUserEdited) {
                    Text(
                        text = "Estimasi harga",
                        style = MaterialTheme.typography.labelSmall,
                        color = Emerald700
                    )
                }
            }

            HorizontalDivider(thickness = 1.dp, color = Emerald100)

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
                            color = InkPrimary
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
                            color = InkSecondary
                        )
                    }

                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = ShelfMathEngine.formatIdr(winner.pricePer100Unit),
                            style = TabularDisplayStyle,
                            color = Emerald700
                        )
                        Text(
                            text = "per 100$unit",
                            style = MaterialTheme.typography.labelSmall,
                            color = InkSecondary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Exact Savings / Advantage Pill
                if (analysis.heroSavingsBadge.isNotBlank()) {
                    Surface(
                        color = Emerald50,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, Emerald500.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = analysis.heroSavingsBadge,
                            style = MaterialTheme.typography.labelLarge,
                            color = Emerald700,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }

                if (analysis.heroReasonDetail.isNotBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = analysis.heroReasonDetail,
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkSecondary
                    )
                }

                // AI Shelf Summary Box
                if (analysis.aiShelfSummary.isNotBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        color = SurfaceSubtle,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, BorderHairline),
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
                                tint = InkSecondary,
                                modifier = Modifier.size(16.dp).padding(top = 1.dp)
                            )
                            Text(
                                text = analysis.aiShelfSummary,
                                style = MaterialTheme.typography.bodyMedium,
                                color = InkPrimary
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
                                bgColor = Red50,
                                borderColor = Red500,
                                textColor = Red700
                            )
                        }
                        if (analysis.overpricedCount > 0) {
                            AlertPill(
                                text = "${analysis.overpricedCount} Kurang Hemat",
                                bgColor = Amber50,
                                borderColor = Amber500,
                                textColor = Amber700
                            )
                        }
                        if (analysis.highSugarCount > 0) {
                            AlertPill(
                                text = "${analysis.highSugarCount} Gula Tinggi",
                                bgColor = Red50,
                                borderColor = Red500,
                                textColor = Red700
                            )
                        }
                    }
                }

                if (onSaveHistoryClick != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = onSaveHistoryClick,
                        enabled = !isSavingHistory && !isSavedHistory,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(
                            1.dp,
                            if (isSavedHistory) Emerald500 else BorderHairline
                        ),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = if (isSavedHistory) Emerald50 else SurfaceSubtle,
                            contentColor = if (isSavedHistory) Emerald700 else InkPrimary,
                            disabledContainerColor = if (isSavedHistory) Emerald50 else SurfaceSubtle,
                            disabledContentColor = if (isSavedHistory) Emerald700 else InkSecondary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("save_history_button")
                    ) {
                        if (isSavingHistory) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = InkPrimary
                            )
                            Spacer(modifier = Modifier.size(8.dp))
                            Text(
                                text = "Menyimpan ke Riwayat...",
                                style = MaterialTheme.typography.labelLarge
                            )
                        } else {
                            Icon(
                                imageVector = if (isSavedHistory) Icons.Filled.CloudDone else Icons.Filled.BookmarkAdded,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.size(8.dp))
                            Text(
                                text = if (isSavedHistory) "Tersimpan di Riwayat Cloud" else "Simpan ke Riwayat",
                                style = MaterialTheme.typography.labelLarge
                            )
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
        shape = RoundedCornerShape(999.dp),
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
