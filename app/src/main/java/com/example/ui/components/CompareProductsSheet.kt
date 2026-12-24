package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.NutritionGradeCalculator
import com.example.domain.ShelfMathEngine
import com.example.model.AllergenDetector
import com.example.model.DietPreferences
import com.example.model.RankedProduct
import com.example.model.RetailCurrency
import com.example.ui.i18n.AppStrings
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.tr
import com.example.ui.theme.RakLensRadii
import com.example.ui.theme.RakLensThemeTokens
import com.example.ui.theme.TabularSmallStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CompareProductsSheet(
    left: RankedProduct,
    right: RankedProduct,
    dietPreferences: DietPreferences = DietPreferences(),
    currency: RetailCurrency = RetailCurrency.IDR,
    onDismiss: () -> Unit
) {
    val colors = RakLensThemeTokens.colors
    val lang = LocalAppLanguage.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val leftP = left.product
    val rightP = right.product
    val sameUnit = leftP.netContentUnit == rightP.netContentUnit
    val bothFood = leftP.category.supportsNutrition && rightP.category.supportsNutrition
    val leftGrade = NutritionGradeCalculator.evaluate(leftP)
    val rightGrade = NutritionGradeCalculator.evaluate(rightP)
    val leftAllergens = AllergenDetector.findMatches(leftP, dietPreferences.avoidedAllergens)
    val rightAllergens = AllergenDetector.findMatches(rightP, dietPreferences.avoidedAllergens)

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
                .testTag("compare_products_sheet"),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = tr("Compare 2 Products", "Bandingkan 2 Produk"),
                style = MaterialTheme.typography.titleLarge,
                color = colors.inkPrimary
            )
            Text(
                text = tr(
                    "Green values mark the winner on each comparison metric.",
                    "Nilai hijau menandai pemenang pada setiap metrik perbandingan."
                ),
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkSecondary
            )

            // Product Header Columns
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CompareHeaderCard(
                    rank = left.rank,
                    name = leftP.name,
                    sub = "${ShelfMathEngine.formatMoney(leftP.priceIdr, currency)} • ${ShelfMathEngine.formatNetContent(leftP.netContentValue, leftP.netContentUnit.symbol)}",
                    modifier = Modifier.weight(1f)
                )
                CompareHeaderCard(
                    rank = right.rank,
                    name = rightP.name,
                    sub = "${ShelfMathEngine.formatMoney(rightP.priceIdr, currency)} • ${ShelfMathEngine.formatNetContent(rightP.netContentValue, rightP.netContentUnit.symbol)}",
                    modifier = Modifier.weight(1f)
                )
            }

            Surface(
                shape = RakLensRadii.Card,
                color = colors.surfaceSubtle,
                border = BorderStroke(1.dp, colors.borderHairline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    CompareMetricRow(
                        label = tr("Unit Price", "Harga / Satuan"),
                        leftValue = "${ShelfMathEngine.formatMoney(left.pricePer100Unit, currency)} ${ShelfMathEngine.unitPriceShortSuffix(leftP.netContentUnit)}",
                        rightValue = "${ShelfMathEngine.formatMoney(right.pricePer100Unit, currency)} ${ShelfMathEngine.unitPriceShortSuffix(rightP.netContentUnit)}",
                        winnerSide = when {
                            !sameUnit -> 0
                            left.pricePer100Unit < right.pricePer100Unit -> -1
                            right.pricePer100Unit < left.pricePer100Unit -> 1
                            else -> 0
                        }
                    )
                    HorizontalDivider(color = colors.borderHairline)
                    CompareMetricRow(
                        label = tr("Nutri-Score Grade", "Skor GGL"),
                        leftValue = AppStrings.gradeShortTitle(leftGrade.grade, lang),
                        rightValue = AppStrings.gradeShortTitle(rightGrade.grade, lang),
                        winnerSide = when {
                            !bothFood -> 0
                            leftGrade.grade.ordinal < rightGrade.grade.ordinal && leftGrade.grade.ordinal <= 3 && rightGrade.grade.ordinal <= 3 -> -1
                            rightGrade.grade.ordinal < leftGrade.grade.ordinal && leftGrade.grade.ordinal <= 3 && rightGrade.grade.ordinal <= 3 -> 1
                            else -> 0
                        }
                    )
                    if (bothFood) {
                        HorizontalDivider(color = colors.borderHairline)
                        CompareMetricRow(
                            label = tr("Sugar / Pack", "Gula / Kemasan"),
                            leftValue = "${ShelfMathEngine.formatDecimal(leftP.sugarGPerPack)} g",
                            rightValue = "${ShelfMathEngine.formatDecimal(rightP.sugarGPerPack)} g",
                            winnerSide = when {
                                leftP.sugarGPerPack < rightP.sugarGPerPack -> -1
                                rightP.sugarGPerPack < leftP.sugarGPerPack -> 1
                                else -> 0
                            }
                        )
                        HorizontalDivider(color = colors.borderHairline)
                        CompareMetricRow(
                            label = tr("Protein / Pack", "Protein / Kemasan"),
                            leftValue = "${ShelfMathEngine.formatDecimal(leftP.proteinGPerPack)} g",
                            rightValue = "${ShelfMathEngine.formatDecimal(rightP.proteinGPerPack)} g",
                            winnerSide = when {
                                leftP.proteinGPerPack > rightP.proteinGPerPack -> -1
                                rightP.proteinGPerPack > leftP.proteinGPerPack -> 1
                                else -> 0
                            }
                        )
                        HorizontalDivider(color = colors.borderHairline)
                        CompareMetricRow(
                            label = tr("Energy / Pack", "Energi / Kemasan"),
                            leftValue = "${leftP.caloriesKcalPerPack.toInt()} ${tr("kcal", "kkal")}",
                            rightValue = "${rightP.caloriesKcalPerPack.toInt()} ${tr("kcal", "kkal")}",
                            winnerSide = 0
                        )
                        val leftSod = leftP.nutritionDetails.sodiumMgPerPack
                        val rightSod = rightP.nutritionDetails.sodiumMgPerPack
                        if (leftSod != null || rightSod != null) {
                            HorizontalDivider(color = colors.borderHairline)
                            CompareMetricRow(
                                label = tr("Sodium", "Natrium"),
                                leftValue = leftSod?.let { "${it.toInt()} mg" } ?: "-",
                                rightValue = rightSod?.let { "${it.toInt()} mg" } ?: "-",
                                winnerSide = when {
                                    leftSod != null && rightSod != null && leftSod < rightSod -> -1
                                    leftSod != null && rightSod != null && rightSod < leftSod -> 1
                                    else -> 0
                                }
                            )
                        }
                    }
                    HorizontalDivider(color = colors.borderHairline)
                    CompareMetricRow(
                        label = tr("Nutrition Source", "Sumber Gizi"),
                        leftValue = AppStrings.nutritionSourceLabel(leftP.nutritionSource, lang),
                        rightValue = AppStrings.nutritionSourceLabel(rightP.nutritionSource, lang),
                        winnerSide = 0
                    )
                    if (dietPreferences.avoidedAllergens.isNotEmpty()) {
                        HorizontalDivider(color = colors.borderHairline)
                        CompareMetricRow(
                            label = tr("Avoided Allergens", "Alergen Dihindari"),
                            leftValue = if (leftAllergens.isEmpty()) tr("Safe", "Aman") else leftAllergens.joinToString { AppStrings.allergenLabel(it.allergen, lang) },
                            rightValue = if (rightAllergens.isEmpty()) tr("Safe", "Aman") else rightAllergens.joinToString { AppStrings.allergenLabel(it.allergen, lang) },
                            winnerSide = when {
                                leftAllergens.isEmpty() && rightAllergens.isNotEmpty() -> -1
                                rightAllergens.isEmpty() && leftAllergens.isNotEmpty() -> 1
                                else -> 0
                            }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Button(
                onClick = onDismiss,
                shape = RakLensRadii.Pill,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.ctaContainer,
                    contentColor = colors.ctaContent
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("close_compare_sheet_button")
            ) {
                Text(tr("Close Comparison", "Tutup Perbandingan"))
            }
        }
    }
}

@Composable
private fun CompareHeaderCard(
    rank: Int,
    name: String,
    sub: String,
    modifier: Modifier = Modifier
) {
    val colors = RakLensThemeTokens.colors
    Surface(
        shape = RakLensRadii.Input,
        color = colors.surfaceMuted,
        border = BorderStroke(1.dp, colors.borderHairline),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "#$rank",
                style = MaterialTheme.typography.labelSmall,
                color = colors.emeraldText,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = name,
                style = MaterialTheme.typography.titleSmall,
                color = colors.inkPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = sub,
                style = TabularSmallStyle,
                color = colors.inkSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CompareMetricRow(
    label: String,
    leftValue: String,
    rightValue: String,
    winnerSide: Int
) {
    val colors = RakLensThemeTokens.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = colors.inkMuted
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = leftValue,
                style = TabularSmallStyle.copy(
                    fontWeight = if (winnerSide == -1) FontWeight.Bold else FontWeight.Medium
                ),
                color = if (winnerSide == -1) colors.emeraldText else colors.inkPrimary,
                modifier = Modifier
                    .weight(1f)
                    .background(
                        if (winnerSide == -1) colors.emeraldBg else colors.surfaceSubtle,
                        RoundedCornerShape(6.dp)
                    )
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            )
            Text(
                text = rightValue,
                style = TabularSmallStyle.copy(
                    fontWeight = if (winnerSide == 1) FontWeight.Bold else FontWeight.Medium
                ),
                color = if (winnerSide == 1) colors.emeraldText else colors.inkPrimary,
                modifier = Modifier
                    .weight(1f)
                    .background(
                        if (winnerSide == 1) colors.emeraldBg else colors.surfaceSubtle,
                        RoundedCornerShape(6.dp)
                    )
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            )
        }
    }
}
