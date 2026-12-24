package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.NutritionGrade
import com.example.domain.NutritionGradeCalculator
import com.example.domain.ShelfMathEngine
import com.example.model.AllergenDetector
import com.example.model.AppLanguage
import com.example.model.DietPreferences
import com.example.model.NetUnit
import com.example.model.NutritionSource
import com.example.model.RankedProduct
import com.example.model.RawShelfProduct
import com.example.model.ShelfAnalysisResult
import com.example.ui.i18n.AppStrings
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.tr
import com.example.ui.theme.RakLensRadii
import com.example.ui.theme.RakLensThemeTokens
import com.example.ui.theme.TabularDisplayStyle
import com.example.ui.theme.TabularMetricStyle
import com.example.ui.theme.TabularSmallStyle
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProductDetailSheet(
    item: RankedProduct,
    analysis: ShelfAnalysisResult,
    isFavorite: Boolean,
    isScanningNutritionLabel: Boolean,
    nutritionScanError: String?,
    dietPreferences: DietPreferences = DietPreferences(),
    onDismiss: () -> Unit,
    onEditClick: (RawShelfProduct) -> Unit,
    onToggleFavorite: (RankedProduct) -> Unit,
    onScanNutritionCamera: (String) -> Unit,
    onScanNutritionGallery: (String) -> Unit,
    isStandalone: Boolean = false,
    onLogConsumed: ((RawShelfProduct) -> Unit)? = null,
    onAddToShelf: (() -> Unit)? = null,
    onReportWrongRecognition: ((RawShelfProduct) -> Unit)? = null,
    onSelectSubstitute: ((String) -> Unit)? = null
) {
    val colors = RakLensThemeTokens.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RakLensRadii.SheetTop,
        containerColor = colors.surfaceCard
    ) {
        ProductDetailContent(
            item = item,
            analysis = analysis,
            isFavorite = isFavorite,
            isScanningNutritionLabel = isScanningNutritionLabel,
            nutritionScanError = nutritionScanError,
            dietPreferences = dietPreferences,
            onDismiss = onDismiss,
            onEditClick = onEditClick,
            onToggleFavorite = onToggleFavorite,
            onScanNutritionCamera = onScanNutritionCamera,
            isStandalone = isStandalone,
            onLogConsumed = onLogConsumed,
            onAddToShelf = onAddToShelf,
            onReportWrongRecognition = onReportWrongRecognition,
            onSelectSubstitute = onSelectSubstitute,
            onScanNutritionGallery = onScanNutritionGallery,
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProductDetailContent(
    item: RankedProduct,
    analysis: ShelfAnalysisResult,
    isFavorite: Boolean,
    isScanningNutritionLabel: Boolean,
    nutritionScanError: String?,
    dietPreferences: DietPreferences = DietPreferences(),
    onDismiss: () -> Unit,
    onEditClick: (RawShelfProduct) -> Unit,
    onToggleFavorite: (RankedProduct) -> Unit,
    onScanNutritionCamera: (String) -> Unit,
    onScanNutritionGallery: (String) -> Unit,
    isStandalone: Boolean = false,
    onLogConsumed: ((RawShelfProduct) -> Unit)? = null,
    onAddToShelf: (() -> Unit)? = null,
    onReportWrongRecognition: ((RawShelfProduct) -> Unit)? = null,
    onSelectSubstitute: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val colors = RakLensThemeTokens.colors
    val lang = LocalAppLanguage.current
    val product = item.product
    val details = product.nutritionDetails
    val unit = product.netContentUnit.symbol
    val supportsNutrition = product.category.supportsNutrition

    Column(
        modifier = modifier
            .padding(horizontal = 20.dp)
            .padding(bottom = 24.dp)
            .testTag("product_detail_sheet"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header Row: Rank + Product Identity + Close Button
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val rankBg = when {
                        item.isWinnerForGoal -> colors.brandGreen
                        item.isFakePromo || item.isHighSugar -> colors.redAccent
                        item.isOverpriced -> colors.amberAccent
                        else -> colors.nightCanvas
                    }
                    val rankFg = Color.White
                    Surface(color = rankBg, shape = RakLensRadii.Pill) {
                        Text(
                            text = "#${item.rank}",
                            style = TabularSmallStyle.copy(fontWeight = FontWeight.Bold),
                            color = rankFg,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    if (item.isWinnerForGoal) {
                        DetailBadge(
                            text = AppStrings.goalWinnerBadge(analysis.goal, analysis.isAllNonFood, lang),
                            bg = colors.emeraldBg,
                            fg = colors.emeraldText,
                            border = colors.emeraldAccent.copy(alpha = 0.45f)
                        )
                    }
                    if (product.facingCount > 1) {
                        DetailBadge(
                            text = "${product.facingCount}x di rak",
                            bg = colors.surfaceMuted,
                            fg = colors.inkSecondary,
                            border = colors.borderHairline
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = product.name,
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.inkPrimary
                )
                if (product.brand.isNotBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "${product.brand} | ${AppStrings.categoryLabel(product.category, lang)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.inkSecondary
                    )
                }
            }

            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .size(44.dp)
                    .testTag("close_detail_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = tr("Close product details", "Tutup detail produk"),
                    tint = colors.inkSecondary
                )
            }
        }

        // Price & Unit Value Summary Card
        Surface(
            shape = RakLensRadii.Card,
            color = colors.surfaceSubtle,
            border = BorderStroke(1.dp, colors.borderHairline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = ShelfMathEngine.unitPriceColumnTitle(product.netContentUnit, LocalAppLanguage.current),
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.inkSecondary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = ShelfMathEngine.formatMoney(item.pricePer100Unit, analysis.currency),
                            style = TabularDisplayStyle,
                            color = when {
                                item.isWinnerForGoal -> colors.emeraldText
                                item.isFakePromo -> colors.redText
                                item.isOverpriced -> colors.amberText
                                else -> colors.inkPrimary
                            }
                        )
                    }

                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = tr("Pack Price", "Harga Kemasan"),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.inkMuted
                        )
                        Text(
                            text = ShelfMathEngine.formatMoney(product.priceIdr, analysis.currency),
                            style = TabularMetricStyle,
                            color = colors.inkPrimary
                        )
                        Text(
                            text = "${tr("Net", "Isi bersih")} ${ShelfMathEngine.formatNetContent(product.netContentValue, unit)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.inkSecondary
                        )
                    }
                }

                HorizontalDivider(thickness = 1.dp, color = colors.borderHairline)

                val priceEvidenceText = when {
                    product.isUserEdited -> tr("Manually edited", "Diedit manual")
                    product.isPriceEstimated -> tr("Market price estimate", "Estimasi harga pasar")
                    !product.priceEvidence.isNullOrBlank() -> "${tr("Shelf tag", "Label rak")}: ${product.priceEvidence}"
                    else -> tr("Read from shelf tag", "Terbaca dari label rak")
                }
                Text(
                    text = priceEvidenceText,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.inkMuted
                )

                if (item.isFakePromo || item.isOverpriced || !product.promoLabelSeen.isNullOrBlank()) {
                    val statusBg = if (item.isFakePromo) colors.redBg else if (item.isOverpriced) colors.amberBg else colors.cobaltBg
                    val statusFg = if (item.isFakePromo) colors.redText else if (item.isOverpriced) colors.amberText else colors.cobaltText
                    val isEn = LocalAppLanguage.current == AppLanguage.EN
                    val statusText = when {
                        item.isFakePromo -> if (isEn) "Promo trap: +${item.percentMoreExpensiveThanBest}% pricier than best." else "Promo jebakan: +${item.percentMoreExpensiveThanBest}% lebih mahal dari termurah."
                        item.isOverpriced -> if (isEn) "+${item.percentMoreExpensiveThanBest}% pricier than best on shelf." else "+${item.percentMoreExpensiveThanBest}% lebih mahal dibanding termurah di rak."
                        else -> "${tr("Shelf promo", "Promo rak")}: \"${product.promoLabelSeen}\""
                    }
                    Surface(
                        shape = RakLensRadii.Input,
                        color = statusBg,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.bodySmall,
                            color = statusFg,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }

        // Honest Data Source Attribution Card
        DataSourceAttributionCard(
            source = product.nutritionSource,
            sourceNote = details.sourceNote,
            barcode = details.barcode
        )

        if (supportsNutrition) {
            // Dribbble "Menu Details"-inspired 3-Column Macro Stat Strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DetailMacroPill(
                    label = tr("Sugar", "Gula"),
                    value = "${ShelfMathEngine.formatDecimal(product.sugarGPerPack)}g",
                    icon = Icons.Filled.WaterDrop,
                    iconBg = if (item.isHighSugar) colors.redBg else colors.emeraldBg,
                    iconTint = if (item.isHighSugar) colors.redText else colors.emeraldText,
                    valueColor = if (item.isHighSugar) colors.redText else colors.inkPrimary,
                    modifier = Modifier.weight(1f)
                )
                DetailMacroPill(
                    label = "Protein",
                    value = "${ShelfMathEngine.formatDecimal(product.proteinGPerPack)}g",
                    icon = Icons.Filled.FitnessCenter,
                    iconBg = colors.cobaltBg,
                    iconTint = colors.cobaltText,
                    valueColor = colors.inkPrimary,
                    modifier = Modifier.weight(1f)
                )
                DetailMacroPill(
                    label = tr("Energy", "Energi"),
                    value = "${product.caloriesKcalPerPack.roundToInt()} ${tr("kcal", "kkal")}",
                    icon = Icons.Filled.LocalFireDepartment,
                    iconBg = colors.amberBg,
                    iconTint = colors.amberText,
                    valueColor = colors.inkPrimary,
                    modifier = Modifier.weight(1f)
                )
            }

            // Deterministic GGL Grade A-D Card (Honest: Unverified if still AI estimate)
            val gradeResult = NutritionGradeCalculator.evaluate(product, lang)
            val (gBg, gFg, gBorder) = when (gradeResult.grade) {
                NutritionGrade.A -> Triple(colors.emeraldBg, colors.emeraldText, colors.emeraldAccent.copy(alpha = 0.45f))
                NutritionGrade.B -> Triple(colors.cobaltBg, colors.cobaltText, colors.cobaltAccent.copy(alpha = 0.45f))
                NutritionGrade.C -> Triple(colors.amberBg, colors.amberText, colors.amberAccent.copy(alpha = 0.45f))
                NutritionGrade.D -> Triple(colors.redBg, colors.redText, colors.redAccent.copy(alpha = 0.45f))
                else -> Triple(colors.surfaceMuted, colors.inkSecondary, colors.borderHairline)
            }
            Surface(
                shape = RakLensRadii.Card,
                color = gBg,
                border = BorderStroke(1.dp, gBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("nutrition_grade_card")
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = gFg,
                        modifier = Modifier.size(42.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = gradeResult.grade.code,
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${tr("Nutri-Score", "Skor GGL")}: ${AppStrings.gradeShortTitle(gradeResult.grade, lang)}",
                            style = MaterialTheme.typography.labelLarge,
                            color = gFg
                        )
                        Text(
                            text = gradeResult.reason,
                            style = MaterialTheme.typography.bodySmall,
                            color = gFg
                        )
                    }
                }
            }

            // Personal Allergen Alert Banner (only shown if user enabled avoided allergens and product matches)
            val allergenMatches = AllergenDetector.findMatches(product, dietPreferences.avoidedAllergens)
            if (allergenMatches.isNotEmpty()) {
                Surface(
                    shape = RakLensRadii.Card,
                    color = colors.redBg,
                    border = BorderStroke(1.5.dp, colors.redAccent),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("allergen_alert_card")
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Warning,
                                contentDescription = null,
                                tint = colors.redText,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = tr("Allergen / Avoided Ingredient Alert", "Peringatan Alergen / Bahan Dihindari"),
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.redText
                            )
                        }
                        val detailStr = allergenMatches.joinToString("; ") { match ->
                            "${AppStrings.allergenLabel(match.allergen, lang)} (${match.matchedTerms.joinToString(", ")})"
                        }
                        Text(
                            text = tr(
                                "Detected in product name/ingredients: $detailStr.",
                                "Terdeteksi pada nama/komposisi produk: $detailStr."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.redText
                        )
                    }
                }
            }

            // BPOM-style Factual Nutrition Facts Table
            NutritionFactsTableCard(
                item = item
            )

            // Daily Sugar Limit Gauge (Personal Target or Kemenkes RI 50g/hari)
            SugarDailyLimitCard(
                sugarGPerPack = product.sugarGPerPack,
                isHighSugar = item.isHighSugar,
                dailyLimitG = dietPreferences.dailySugarLimitG
            )

            // Ingredients (Komposisi) Card
            IngredientsSectionCard(
                ingredientsText = details.ingredientsText
            )

            // Stage 3: Live Back-of-Pack Nutrition Label OCR Verification
            if (!isStandalone) {
                VerifyLabelOcrCard(
                    productId = product.id,
                    nutritionSource = product.nutritionSource,
                    isScanning = isScanningNutritionLabel,
                    errorMessage = nutritionScanError,
                    onCameraClick = onScanNutritionCamera,
                    onGalleryClick = onScanNutritionGallery
                )
            }

            if (onLogConsumed != null) {
                OutlinedButton(
                    onClick = { onLogConsumed(product) },
                    shape = RakLensRadii.Pill,
                    border = BorderStroke(1.dp, colors.emeraldAccent.copy(alpha = 0.55f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = colors.emeraldBg,
                        contentColor = colors.emeraldText
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("log_consumed_sugar_button")
                ) {
                    Text(
                        text = if (LocalAppLanguage.current == AppLanguage.EN) {
                            "Log Consumed Today (+${ShelfMathEngine.formatDecimal(product.sugarGPerPack)}g sugar)"
                        } else {
                            "Catat Dikonsumsi Hari Ini (+${ShelfMathEngine.formatDecimal(product.sugarGPerPack)}g gula)"
                        },
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        } else {
            // Honest Non-Food Explanation Card
            Surface(
                shape = RakLensRadii.Card,
                color = colors.surfaceSubtle,
                border = BorderStroke(1.dp, colors.borderStrong),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("non_food_detail_notice")
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Info,
                            contentDescription = null,
                            tint = colors.inkSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = tr("Non-Food / Non-Beverage Item", "Produk Non-Makanan / Non-Minuman"),
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.inkPrimary
                        )
                    }
                    Text(
                        text = if (LocalAppLanguage.current == AppLanguage.EN) {
                            "Nutrition facts do not apply to non-food items. Comparison focuses on unit price ${ShelfMathEngine.unitPriceDenominatorLabel(product.netContentUnit, AppLanguage.EN)}."
                        } else {
                            "Nilai gizi tidak berlaku untuk produk non-makanan. Perbandingan berfokus pada harga ${ShelfMathEngine.unitPriceDenominatorLabel(product.netContentUnit, AppLanguage.ID)}."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.inkSecondary
                    )
                    if (product.shortInsight.isNotBlank()) {
                        HorizontalDivider(thickness = 1.dp, color = colors.borderHairline)
                        Text(
                            text = product.shortInsight,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.inkPrimary
                        )
                    }
                }
            }
        }

        if (isStandalone && onAddToShelf != null) {
            Button(
                onClick = onAddToShelf,
                shape = RakLensRadii.Pill,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.ctaContainer,
                    contentColor = colors.ctaContent
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("add_barcode_to_shelf_button")
            ) {
                Text(tr("Add to Active Shelf Comparison", "Tambahkan ke Perbandingan Rak Aktif"))
            }
        }

        // Dribbble-inspired Bottom Action Bar (Edit icon + Price context + Gojek Green full-pill primary Favorite CTA)
        Surface(
            shape = RakLensRadii.Card,
            color = colors.surfaceSubtle,
            border = BorderStroke(1.dp, colors.borderHairline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!isStandalone) {
                    Surface(
                        onClick = {
                            onDismiss()
                            onEditClick(product)
                        },
                        shape = CircleShape,
                        color = colors.surfaceCard,
                        border = BorderStroke(1.dp, colors.borderHairline),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("detail_edit_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.Edit,
                                contentDescription = tr("Edit price", "Edit harga"),
                                tint = colors.inkPrimary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = ShelfMathEngine.formatMoney(product.priceIdr, analysis.currency),
                        style = TabularMetricStyle,
                        color = colors.inkPrimary,
                        maxLines = 1
                    )
                    Text(
                        text = "${ShelfMathEngine.formatMoney(item.pricePer100Unit, analysis.currency)}${ShelfMathEngine.unitPriceShortSuffix(product.netContentUnit, LocalAppLanguage.current)}",
                        style = TabularSmallStyle,
                        color = colors.inkSecondary,
                        maxLines = 1
                    )
                }

                Button(
                    onClick = { onToggleFavorite(item) },
                    shape = RakLensRadii.Pill,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isFavorite) colors.emeraldBg else colors.ctaContainer,
                        contentColor = if (isFavorite) colors.emeraldText else Color.White
                    ),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("detail_favorite_button")
                ) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isFavorite) tr("Saved", "Tersimpan") else tr("Save", "Simpan"),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }

        if (!isStandalone && onReportWrongRecognition != null) {
            OutlinedButton(
                onClick = { onReportWrongRecognition(product) },
                shape = RakLensRadii.Pill,
                border = BorderStroke(1.dp, colors.borderHairline),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .testTag("report_wrong_recognition_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Flag,
                    contentDescription = null,
                    tint = colors.amberText,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = tr("Wrong Match? Correct & Reset ML", "Salah Kenali? Koreksi & Reset ML"),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.inkSecondary
                )
            }
        }

        // Step 3.3: Smart lower-sugar substitute suggestion on the SAME shelf
        val substituteRec = if (!isStandalone) {
            ShelfMathEngine.findHealthierSubstitute(item, analysis, dietPreferences)
        } else {
            null
        }
        if (substituteRec != null) {
            val sub = substituteRec.substitute
            val suffix = ShelfMathEngine.unitPriceShortSuffix(sub.product.netContentUnit)
            val diffThreshold = if (analysis.currency.decimals > 0) 0.05 else 100.0
            val priceNote = when {
                substituteRec.priceDiffPer100 <= -diffThreshold -> tr(
                    "and saves ${ShelfMathEngine.formatMoney(-substituteRec.priceDiffPer100, analysis.currency)}$suffix",
                    "dan lebih hemat ${ShelfMathEngine.formatMoney(-substituteRec.priceDiffPer100, analysis.currency)}$suffix"
                )
                substituteRec.priceDiffPer100 >= diffThreshold -> tr(
                    "diff +${ShelfMathEngine.formatMoney(substituteRec.priceDiffPer100, analysis.currency)}$suffix",
                    "selisih +${ShelfMathEngine.formatMoney(substituteRec.priceDiffPer100, analysis.currency)}$suffix"
                )
                else -> tr("nearly same price", "harga hampir sama")
            }
            Surface(
                onClick = { onSelectSubstitute?.invoke(sub.product.id) },
                enabled = onSelectSubstitute != null,
                shape = RakLensRadii.Card,
                color = colors.emeraldBg,
                border = BorderStroke(1.dp, colors.emeraldAccent.copy(alpha = 0.55f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("low_sugar_substitute_card")
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = tr("Lower-Sugar Alternative on This Shelf", "Alternatif Lebih Rendah Gula di Rak Ini"),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = colors.emeraldText
                    )
                    Text(
                        text = sub.product.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.inkPrimary
                    )
                    Text(
                        text = "${substituteRec.sugarSavedPercent}% lebih sedikit gula (${ShelfMathEngine.formatDecimal(sub.sugarPer100Unit)}g$suffix), $priceNote. Ketuk untuk lihat detail.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.inkSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun DataSourceAttributionCard(
    source: NutritionSource,
    sourceNote: String?,
    barcode: String?
) {
    val colors = RakLensThemeTokens.colors
    val lang = LocalAppLanguage.current
    val (bg, fg, border, icon, defaultNote) = when (source) {
        NutritionSource.CLOUD_CATALOG -> SourceStyle(
            bg = colors.emeraldBg,
            fg = colors.emeraldText,
            border = colors.emeraldAccent.copy(alpha = 0.45f),
            icon = Icons.Filled.Verified,
            defaultNote = tr(
                "Matched against the verified Indonesian BPOM & global nutrition catalog.",
                "Dicocokkan dengan katalog resmi informasi nilai gizi BPOM Indonesia."
            )
        )
        NutritionSource.SCANNED_LABEL -> SourceStyle(
            bg = colors.emeraldBg,
            fg = colors.emeraldText,
            border = colors.emeraldAccent.copy(alpha = 0.45f),
            icon = Icons.Filled.CheckCircle,
            defaultNote = tr(
                "Read directly from a photo of the package Nutrition Facts panel.",
                "Dibaca langsung dari foto tabel Informasi Nilai Gizi pada kemasan asli."
            )
        )
        NutritionSource.OPEN_FOOD_FACTS -> SourceStyle(
            bg = colors.cobaltBg,
            fg = colors.cobaltText,
            border = colors.cobaltAccent.copy(alpha = 0.45f),
            icon = Icons.Filled.Verified,
            defaultNote = tr(
                "Nutrition data retrieved directly from the Open Food Facts database.",
                "Data gizi diambil langsung dari basis data terbuka Open Food Facts."
            )
        )
        NutritionSource.AI_ESTIMATE -> SourceStyle(
            bg = colors.amberBg,
            fg = colors.amberText,
            border = colors.amberAccent.copy(alpha = 0.45f),
            icon = Icons.Filled.Warning,
            defaultNote = tr(
                "Product not found in verified catalogs yet. Numbers below are AI estimates; scan the back nutrition label for 100% accuracy.",
                "Produk belum ada di katalog resmi maupun Open Food Facts. Angka di bawah masih estimasi AI. Foto tabel gizi kemasan untuk data 100% akurat."
            )
        )
        NutritionSource.NOT_APPLICABLE -> SourceStyle(
            bg = colors.surfaceMuted,
            fg = colors.inkSecondary,
            border = colors.borderHairline,
            icon = Icons.Filled.Info,
            defaultNote = tr(
                "Non-food category. Nutrition facts do not apply.",
                "Kategori non-makanan/minuman. Data nilai gizi tidak berlaku."
            )
        )
    }

    var expanded by remember(source, sourceNote, barcode) { mutableStateOf(false) }

    Surface(
        shape = RakLensRadii.Input,
        color = bg,
        border = BorderStroke(1.dp, border),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RakLensRadii.Input)
            .clickable { expanded = !expanded }
            .testTag("nutrition_source_card")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = fg,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "${tr("Source", "Sumber Data")}: ${AppStrings.nutritionSourceLabel(source, lang)}",
                        style = MaterialTheme.typography.labelLarge,
                        color = fg,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(18.dp)
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier.padding(top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = sourceNote?.takeIf { it.isNotBlank() } ?: defaultNote,
                        style = MaterialTheme.typography.bodySmall,
                        color = fg
                    )
                    if (!barcode.isNullOrBlank()) {
                        Text(
                            text = "Barcode: $barcode",
                            style = TabularSmallStyle,
                            color = fg
                        )
                    }
                }
            }
        }
    }
}

private data class SourceStyle(
    val bg: Color,
    val fg: Color,
    val border: Color,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val defaultNote: String
)

@Composable
private fun NutritionFactsTableCard(
    item: RankedProduct
) {
    val colors = RakLensThemeTokens.colors
    val lang = LocalAppLanguage.current
    val product = item.product
    val details = product.nutritionDetails
    val unit = product.netContentUnit
    val safeNet = product.netContentValue.coerceAtLeast(1.0)
    val perReferenceLabel = if (unit == NetUnit.PCS) tr("Per 1 pc", "Per 1 pcs") else "Per 100${unit.symbol}"
    val perReferenceMultiplier = if (unit == NetUnit.PCS) (1.0 / safeNet) else (100.0 / safeNet)

    fun toPerRef(perPack: Double): Double = perPack * perReferenceMultiplier
    val kcalUnit = tr("kcal", "kkal")

    val rows = buildList {
        add(
            NutritionTableRowData(
                label = tr("Total Energy", "Energi Total"),
                perRef = "${toPerRef(product.caloriesKcalPerPack).roundToInt()} $kcalUnit",
                perPack = "${product.caloriesKcalPerPack.roundToInt()} $kcalUnit",
                emphasize = true
            )
        )
        add(
            NutritionTableRowData(
                label = tr("Sugar", "Gula"),
                perRef = "${ShelfMathEngine.formatDecimal(toPerRef(product.sugarGPerPack))} g",
                perPack = "${ShelfMathEngine.formatDecimal(product.sugarGPerPack)} g",
                emphasize = true,
                highlightDanger = item.isHighSugar
            )
        )
        add(
            NutritionTableRowData(
                label = "Protein",
                perRef = "${ShelfMathEngine.formatDecimal(toPerRef(product.proteinGPerPack))} g",
                perPack = "${ShelfMathEngine.formatDecimal(product.proteinGPerPack)} g",
                emphasize = true
            )
        )
        details.fatGPerPack?.let { fat ->
            add(
                NutritionTableRowData(
                    label = tr("Total Fat", "Lemak Total"),
                    perRef = "${ShelfMathEngine.formatDecimal(toPerRef(fat))} g",
                    perPack = "${ShelfMathEngine.formatDecimal(fat)} g"
                )
            )
        }
        details.saturatedFatGPerPack?.let { satFat ->
            add(
                NutritionTableRowData(
                    label = tr("  Saturated Fat", "  Lemak Jenuh"),
                    perRef = "${ShelfMathEngine.formatDecimal(toPerRef(satFat))} g",
                    perPack = "${ShelfMathEngine.formatDecimal(satFat)} g"
                )
            )
        }
        details.carbsGPerPack?.let { carbs ->
            add(
                NutritionTableRowData(
                    label = tr("Total Carbs", "Karbohidrat Total"),
                    perRef = "${ShelfMathEngine.formatDecimal(toPerRef(carbs))} g",
                    perPack = "${ShelfMathEngine.formatDecimal(carbs)} g"
                )
            )
        }
        details.fiberGPerPack?.let { fiber ->
            add(
                NutritionTableRowData(
                    label = tr("Dietary Fiber", "Serat Pangan"),
                    perRef = "${ShelfMathEngine.formatDecimal(toPerRef(fiber))} g",
                    perPack = "${ShelfMathEngine.formatDecimal(fiber)} g"
                )
            )
        }
        details.sodiumMgPerPack?.let { sodium ->
            add(
                NutritionTableRowData(
                    label = tr("Sodium (Salt)", "Natrium (Garam)"),
                    perRef = "${toPerRef(sodium).roundToInt()} mg",
                    perPack = "${sodium.roundToInt()} mg"
                )
            )
        }
    }

    Surface(
        shape = RakLensRadii.Card,
        color = colors.surfaceCard,
        border = BorderStroke(1.dp, colors.borderStrong),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("nutrition_facts_table")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Adaptive BPOM Header Strip
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.headerRaised)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Text(
                    text = tr("Nutrition Facts", "Informasi Nilai Gizi"),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.onHeaderPrimary
                )
                val servingMeta = buildList {
                    details.servingSizeText?.takeIf { it.isNotBlank() }?.let {
                        add("${tr("Serving size", "Takaran saji")}: $it")
                    }
                    details.servingsPerPack?.takeIf { it > 0.0 }?.let {
                        add("${tr("Servings per pack", "Sajian per kemasan")}: ${ShelfMathEngine.formatDecimal(it)}")
                    }
                }.joinToString(" | ")
                if (servingMeta.isNotBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = servingMeta,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onHeaderSecondary
                    )
                }
            }

            HorizontalDivider(thickness = 1.dp, color = colors.borderStrong)

            // Column Headers
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.surfaceSubtle)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = tr("Nutrient", "Zat Gizi"),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.inkSecondary,
                    modifier = Modifier.weight(1.3f)
                )
                Text(
                    text = perReferenceLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.inkSecondary,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(0.85f)
                )
                Text(
                    text = tr("Per Pack", "Per Kemasan"),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.inkSecondary,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(0.85f)
                )
            }

            rows.forEach { row ->
                HorizontalDivider(thickness = 1.dp, color = colors.borderHairline)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val labelColor = if (row.highlightDanger) colors.redText else colors.inkPrimary
                    val valueColor = if (row.highlightDanger) colors.redText else colors.inkPrimary
                    Text(
                        text = row.label,
                        style = if (row.emphasize) {
                            MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                        } else {
                            MaterialTheme.typography.bodySmall
                        },
                        color = labelColor,
                        modifier = Modifier.weight(1.3f)
                    )
                    Text(
                        text = row.perRef,
                        style = TabularSmallStyle.copy(
                            fontWeight = if (row.emphasize) FontWeight.SemiBold else FontWeight.Normal
                        ),
                        color = valueColor,
                        textAlign = TextAlign.End,
                        modifier = Modifier.weight(0.85f)
                    )
                    Text(
                        text = row.perPack,
                        style = TabularSmallStyle.copy(
                            fontWeight = if (row.emphasize) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = valueColor,
                        textAlign = TextAlign.End,
                        modifier = Modifier.weight(0.85f)
                    )
                }
            }

            if (!details.hasExtendedMacros) {
                HorizontalDivider(thickness = 1.dp, color = colors.borderHairline)
                Text(
                    text = tr(
                        "Fat, carbs, and sodium are shown only when available from verified catalogs or scanned nutrition panels.",
                        "Lemak, karbohidrat, dan natrium hanya ditampilkan jika tersedia dari sumber resmi atau hasil foto tabel gizi."
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkMuted,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }
        }
    }
}

private data class NutritionTableRowData(
    val label: String,
    val perRef: String,
    val perPack: String,
    val emphasize: Boolean = false,
    val highlightDanger: Boolean = false
)

@Composable
private fun SugarDailyLimitCard(
    sugarGPerPack: Double,
    isHighSugar: Boolean,
    dailyLimitG: Int = 50
) {
    val colors = RakLensThemeTokens.colors
    val safeLimit = dailyLimitG.coerceIn(10, 100).toDouble()
    val percent = ((sugarGPerPack / safeLimit) * 100.0).roundToInt().coerceAtLeast(0)
    val fraction = (sugarGPerPack / safeLimit).toFloat().coerceIn(0f, 1f)
    val barColor = when {
        percent > 40 || isHighSugar -> colors.redAccent
        percent > 20 -> colors.amberAccent
        else -> colors.emeraldAccent
    }
    val textColor = when {
        percent > 40 || isHighSugar -> colors.redText
        percent > 20 -> colors.amberText
        else -> colors.emeraldText
    }
    val referenceLabel = if (dailyLimitG == 50) {
        tr("WHO/MOH daily sugar guideline (50g/day)", "batas anjuran gula harian Kemenkes RI (50g/hari)")
    } else {
        tr("your personal daily sugar limit (${dailyLimitG}g/day)", "target batas gula harian pribadi kamu (${dailyLimitG}g/hari)")
    }

    Surface(
        shape = RakLensRadii.Card,
        color = colors.surfaceSubtle,
        border = BorderStroke(1.dp, colors.borderHairline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = tr("Daily Sugar Limit", "Batas Gula Harian"),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.inkPrimary
                )
                Text(
                    text = "$percent% ${tr("of", "dari")} ${dailyLimitG}g",
                    style = TabularSmallStyle.copy(fontWeight = FontWeight.Bold),
                    color = textColor
                )
            }
            val animatedFraction by animateFloatAsState(
                targetValue = if (fraction > 0f) fraction.coerceAtLeast(0.03f) else 0f,
                animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
                label = "sugar_bar_anim"
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(colors.surfaceMuted)
            ) {
                if (animatedFraction > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction = animatedFraction)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(999.dp))
                            .background(barColor)
                    )
                }
            }
        }
    }
}

@Composable
private fun IngredientsSectionCard(
    ingredientsText: String?
) {
    val colors = RakLensThemeTokens.colors
    var expanded by remember(ingredientsText) { mutableStateOf(false) }
    val isLongText = (ingredientsText?.length ?: 0) > 95

    Surface(
        shape = RakLensRadii.Card,
        color = colors.surfaceSubtle,
        border = BorderStroke(1.dp, colors.borderHairline),
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isLongText) Modifier.clip(RakLensRadii.Card).clickable { expanded = !expanded } else Modifier
            )
            .testTag("ingredients_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = tr("Ingredients", "Komposisi"),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.inkPrimary
                )
                if (isLongText) {
                    Text(
                        text = if (expanded) tr("Less", "Ringkas") else tr("More", "Selengkapnya"),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.emeraldText
                    )
                }
            }
            if (!ingredientsText.isNullOrBlank()) {
                Text(
                    text = ingredientsText,
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                    color = colors.inkPrimary,
                    maxLines = if (expanded) Int.MAX_VALUE else 2,
                    overflow = TextOverflow.Ellipsis
                )
            } else {
                Text(
                    text = tr(
                        "Not available yet. Photograph the back nutrition label to read ingredients.",
                        "Belum tersedia. Foto tabel belakang kemasan untuk membaca komposisi."
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkMuted
                )
            }
        }
    }
}

@Composable
private fun VerifyLabelOcrCard(
    productId: String,
    nutritionSource: NutritionSource,
    isScanning: Boolean,
    errorMessage: String?,
    onCameraClick: (String) -> Unit,
    onGalleryClick: (String) -> Unit
) {
    val colors = RakLensThemeTokens.colors
    val title = if (nutritionSource == NutritionSource.SCANNED_LABEL) {
        tr("Update from Nutrition Label", "Perbarui dari Tabel Gizi")
    } else {
        tr("Verify Package Nutrition Label", "Verifikasi Tabel Gizi Kemasan")
    }

    Surface(
        shape = RakLensRadii.Card,
        color = colors.surfaceSubtle,
        border = BorderStroke(1.dp, colors.borderHairline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = colors.inkPrimary
            )

            if (isScanning) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(vertical = 2.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = colors.brandGreen
                    )
                    Text(
                        text = tr("Reading nutrition label...", "Membaca tabel gizi..."),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.emeraldText
                    )
                }
            }

            if (!errorMessage.isNullOrBlank()) {
                Surface(
                    shape = RakLensRadii.Input,
                    color = colors.redBg,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.redText,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { onCameraClick(productId) },
                    enabled = !isScanning,
                    shape = RakLensRadii.Pill,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.ctaContainer,
                        contentColor = colors.ctaContent
                    ),
                    modifier = Modifier
                        .weight(1.2f)
                        .height(46.dp)
                        .testTag("scan_nutrition_camera_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.CameraAlt,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = tr("Scan Label", "Foto Label"),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1
                    )
                }

                OutlinedButton(
                    onClick = { onGalleryClick(productId) },
                    enabled = !isScanning,
                    shape = RakLensRadii.Pill,
                    border = BorderStroke(1.dp, colors.borderStrong),
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .testTag("scan_nutrition_gallery_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.PhotoLibrary,
                        contentDescription = null,
                        tint = colors.inkPrimary,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = tr("Gallery", "Galeri"),
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.inkPrimary,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailMacroPill(
    label: String,
    value: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconBg: Color,
    iconTint: Color,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    val colors = RakLensThemeTokens.colors
    Surface(
        shape = RakLensRadii.Input,
        color = colors.surfaceSubtle,
        border = BorderStroke(1.dp, colors.borderHairline),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = iconBg,
                modifier = Modifier.size(30.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = colors.inkMuted,
                maxLines = 1
            )
            Text(
                text = value,
                style = TabularSmallStyle.copy(fontWeight = FontWeight.Bold),
                color = valueColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DetailBadge(
    text: String,
    bg: Color,
    fg: Color,
    border: Color
) {
    Surface(
        color = bg,
        shape = RakLensRadii.Pill,
        border = BorderStroke(1.dp, border)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}
