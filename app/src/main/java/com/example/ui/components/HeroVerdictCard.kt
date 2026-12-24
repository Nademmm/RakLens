package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkAdded
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.ShelfMathEngine
import com.example.model.AppLanguage
import com.example.model.DietPreferences
import com.example.model.ShelfAnalysisResult
import com.example.model.ShoppingGoal
import com.example.ui.i18n.AppStrings
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.tr
import com.example.ui.theme.RakLensRadii
import com.example.ui.theme.RakLensThemeTokens
import com.example.ui.theme.TabularDisplayStyle
import com.example.ui.theme.TabularSmallStyle

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HeroVerdictCard(
    analysis: ShelfAnalysisResult,
    dietPreferences: DietPreferences = DietPreferences(),
    isSavingHistory: Boolean = false,
    isSavedHistory: Boolean = false,
    onSaveHistoryClick: (() -> Unit)? = null,
    isWinnerFavorite: Boolean = false,
    onToggleWinnerFavorite: (() -> Unit)? = null,
    onShareClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val winner = analysis.winner ?: return
    val colors = RakLensThemeTokens.colors
    val lang = LocalAppLanguage.current
    val unit = winner.product.netContentUnit.symbol
    val isNutritionGoal = analysis.goal == ShoppingGoal.RENDAH_GULA || analysis.goal == ShoppingGoal.TINGGI_PROTEIN
    val effectiveWinnerBadge = AppStrings.goalWinnerBadge(analysis.goal, analysis.isAllNonFood, lang)
    var detailsExpanded by remember(winner.product.id, analysis.goal) { mutableStateOf(false) }

    Surface(
        shape = RakLensRadii.Card,
        color = colors.surfaceCard,
        border = BorderStroke(1.5.dp, colors.ctaContainer),
        modifier = modifier
            .fillMaxWidth()
            .testTag("hero_verdict_card")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Crisp Gojek Green (#00880d) Top Banner
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.ctaContainer)
                    .padding(horizontal = 18.dp, vertical = 11.dp),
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
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = effectiveWinnerBadge,
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Clean consumer status pill ONLY when offline / 0-quota local mode
                val mlBadgeLabel = when {
                    analysis.modelUsed == "local-cache" -> tr("Local Cache • 0 Quota", "Cache Lokal • 0 Kuota")
                    analysis.modelUsed == "on-device-ml-offline" -> tr("Offline ML • 0 Quota", "ML Offline • 0 Kuota")
                    analysis.llmCallsMade == 0 && analysis.onDeviceMatchedCount > 0 -> tr("On-Device ML • 0 Quota", "ML Lokal • 0 Kuota")
                    else -> null
                }
                if (mlBadgeLabel != null) {
                    Surface(
                        color = Color.White.copy(alpha = 0.2f),
                        shape = RakLensRadii.Pill,
                        modifier = Modifier.testTag("hero_ml_efficiency_badge")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Memory,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = mlBadgeLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White
                            )
                        }
                    }
                } else if (winner.product.isPriceEstimated && !winner.product.isUserEdited) {
                    Surface(
                        color = Color.White.copy(alpha = 0.2f),
                        shape = RakLensRadii.Pill
                    ) {
                        Text(
                            text = tr("Estimated", "Estimasi"),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Scannable Winner Title + Unit Price
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = winner.product.name,
                            style = MaterialTheme.typography.titleLarge,
                            color = colors.inkPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = "${ShelfMathEngine.formatMoney(winner.product.priceIdr, analysis.currency)} • ${
                                ShelfMathEngine.formatNetContent(winner.product.netContentValue, unit)
                            }",
                            style = TabularSmallStyle,
                            color = colors.inkSecondary
                        )
                    }

                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = ShelfMathEngine.formatMoney(winner.pricePer100Unit, analysis.currency),
                            style = TabularDisplayStyle,
                            color = colors.emeraldText
                        )
                        Text(
                            text = ShelfMathEngine.unitPriceDenominatorLabel(winner.product.netContentUnit, lang),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.inkSecondary
                        )
                    }
                }

                // 1-Line Savings Wash Pill
                if (analysis.heroSavingsBadge.isNotBlank()) {
                    Surface(
                        color = colors.emeraldBg,
                        shape = RakLensRadii.Input,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = analysis.heroSavingsBadge,
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.emeraldText,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                        )
                    }
                }

                // Compact Warning Pills (only when traps/high sugar exist)
                if (analysis.fakePromoCount > 0 || analysis.highSugarCount > 0) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (analysis.fakePromoCount > 0) {
                            AlertPill(
                                text = if (lang == AppLanguage.EN) "${analysis.fakePromoCount} Promo Traps" else "${analysis.fakePromoCount} Promo Jebakan",
                                bgColor = colors.redBg,
                                textColor = colors.redText
                            )
                        }
                        if (analysis.highSugarCount > 0) {
                            AlertPill(
                                text = if (lang == AppLanguage.EN) "${analysis.highSugarCount} High Sugar" else "${analysis.highSugarCount} Gula Tinggi",
                                bgColor = colors.redBg,
                                textColor = colors.redText
                            )
                        }
                    }
                }

                // Concise Non-Food Notice (1 short line)
                if (analysis.nonFoodCount > 0) {
                    Surface(
                        color = colors.cobaltBg,
                        shape = RakLensRadii.Input,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("non_food_notice_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Info,
                                contentDescription = null,
                                tint = colors.cobaltText,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = if (analysis.isAllNonFood) {
                                    tr("Non-food items: compared by unit price.", "Produk non-makanan: dibandingkan dari harga satuan.")
                                } else {
                                    if (lang == AppLanguage.EN) "${analysis.nonFoodCount} non-food items excluded from nutrition."
                                    else "${analysis.nonFoodCount} produk non-makanan tidak dihitung gizinya."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.cobaltText
                            )
                        }
                    }
                }

                // Clean 0-Quota Local Breakdown Line (ONLY on offline/0-quota local mode)
                if (analysis.llmCallsMade == 0 && (analysis.modelUsed == "local-cache" || analysis.modelUsed == "on-device-ml-offline" || analysis.onDeviceMatchedCount > 0)) {
                    val totalSku = analysis.rankedProducts.size.coerceAtLeast(1)
                    val mlCount = analysis.onDeviceMatchedCount.coerceIn(0, totalSku)
                    val breakdownText = when {
                        analysis.modelUsed == "local-cache" -> tr("Loaded instantly from local cache.", "Dimuat instan dari cache lokal.")
                        analysis.modelUsed == "on-device-ml-offline" -> tr("Offline Mode: $mlCount items recognized locally.", "Mode Offline: $mlCount produk dikenali lokal.")
                        else -> tr("On-Device ML: $mlCount/$totalSku items, 0 cloud quota.", "ML Lokal: $mlCount/$totalSku produk, 0 kuota cloud.")
                    }
                    Text(
                        text = breakdownText,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.emeraldText,
                        modifier = Modifier.testTag("hero_ml_vs_llm_summary")
                    )
                }

                // Smart Progressive Disclosure: Compact expandable "Kenapa #1?" row
                val factReasons = ShelfMathEngine.buildWinnerFactReasons(analysis, dietPreferences, lang)
                val hasExtraReasoning = factReasons.isNotEmpty() || analysis.heroReasonDetail.isNotBlank() || analysis.aiShelfSummary.isNotBlank()
                if (hasExtraReasoning) {
                    Surface(
                        color = colors.surfaceSubtle,
                        shape = RakLensRadii.Input,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RakLensRadii.Input)
                            .clickable { detailsExpanded = !detailsExpanded }
                            .testTag("hero_fact_reasons")
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = if (detailsExpanded) tr("Why #1 Won", "Ringkasan Alasan #1") else tr("See why #1 won", "Lihat alasan pilihan #1"),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.inkPrimary
                                )
                                Icon(
                                    imageVector = if (detailsExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                    contentDescription = null,
                                    tint = colors.inkSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            AnimatedVisibility(visible = detailsExpanded) {
                                Column(
                                    modifier = Modifier.padding(top = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    factReasons.forEach { reason ->
                                        Text(
                                            text = "• $reason",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.inkSecondary
                                        )
                                    }
                                    if (analysis.heroReasonDetail.isNotBlank()) {
                                        Text(
                                            text = analysis.heroReasonDetail,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.inkSecondary
                                        )
                                    }
                                    if (analysis.aiShelfSummary.isNotBlank()) {
                                        Text(
                                            text = analysis.aiShelfSummary,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.inkPrimary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Action Row: Save Winner to Favorites + Share Pill (history auto-saves)
                val showPrimarySave = onToggleWinnerFavorite != null || onSaveHistoryClick != null
                if (showPrimarySave || onShareClick != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (onToggleWinnerFavorite != null) {
                            Button(
                                onClick = onToggleWinnerFavorite,
                                shape = RakLensRadii.Pill,
                                contentPadding = PaddingValues(horizontal = 18.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isWinnerFavorite) colors.emeraldBg else colors.ctaContainer,
                                    contentColor = if (isWinnerFavorite) colors.emeraldText else Color.White
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("hero_favorite_button")
                            ) {
                                Icon(
                                    imageVector = if (isWinnerFavorite) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.size(6.dp))
                                Text(
                                    text = if (isWinnerFavorite) tr("Saved", "Di Favorit") else tr("Save Favorite", "Simpan ke Favorit"),
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        } else if (onSaveHistoryClick != null) {
                            Button(
                                onClick = onSaveHistoryClick,
                                enabled = !isSavingHistory && !isSavedHistory,
                                shape = RakLensRadii.Pill,
                                contentPadding = PaddingValues(horizontal = 18.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isSavedHistory) colors.emeraldBg else colors.ctaContainer,
                                    contentColor = if (isSavedHistory) colors.emeraldText else Color.White,
                                    disabledContainerColor = if (isSavedHistory) colors.emeraldBg else colors.surfaceMuted,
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
                                        color = Color.White
                                    )
                                    Spacer(modifier = Modifier.size(8.dp))
                                    Text(tr("Saving...", "Menyimpan..."), style = MaterialTheme.typography.labelLarge)
                                } else {
                                    Icon(
                                        imageVector = if (isSavedHistory) Icons.Filled.CloudDone else Icons.Filled.BookmarkAdded,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.size(6.dp))
                                    Text(
                                        text = if (isSavedHistory) tr("Saved", "Tersimpan") else tr("Save", "Simpan"),
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                }
                            }
                        }

                        if (onShareClick != null) {
                            OutlinedButton(
                                onClick = onShareClick,
                                shape = RakLensRadii.Pill,
                                border = BorderStroke(1.dp, colors.borderStrong),
                                contentPadding = PaddingValues(horizontal = 18.dp),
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
                                Text(tr("Share", "Bagikan"), style = MaterialTheme.typography.labelLarge)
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
    textColor: Color
) {
    Surface(
        color = bgColor,
        shape = RakLensRadii.Pill
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Warning,
                contentDescription = null,
                tint = textColor,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = textColor
            )
        }
    }
}
