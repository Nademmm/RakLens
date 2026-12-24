package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.AllergenOption
import com.example.model.AppLanguage
import com.example.model.DietPreferences
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.tr
import com.example.ui.theme.RakLensRadii
import com.example.ui.theme.RakLensThemeTokens
import com.example.ui.theme.TabularMetricStyle

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DietPreferencesSheet(
    currentPreferences: DietPreferences,
    onDismiss: () -> Unit,
    onSave: (DietPreferences) -> Unit
) {
    val colors = RakLensThemeTokens.colors
    val lang = LocalAppLanguage.current
    val isEn = lang == AppLanguage.EN
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var sugarLimitG by remember(currentPreferences) {
        mutableIntStateOf(currentPreferences.dailySugarLimitG)
    }
    var avoidedAllergens by remember(currentPreferences) {
        mutableStateOf(currentPreferences.avoidedAllergens)
    }

    val sugarPresets = listOf(
        Triple(50, if (isEn) "50g / day" else "50g / hari", if (isEn) "Standard Limit" else "Standar Kemenkes RI"),
        Triple(35, if (isEn) "35g / day" else "35g / hari", if (isEn) "Moderate Diet" else "Diet Sedang"),
        Triple(25, if (isEn) "25g / day" else "25g / hari", if (isEn) "Strict (WHO)" else "Ketat (WHO)")
    )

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
                .navigationBarsPadding()
                .padding(bottom = 22.dp)
                .testTag("diet_preferences_sheet"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column {
                Text(
                    text = tr("Diet & Allergen Preferences", "Preferensi Gizi & Alergen"),
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.inkPrimary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = tr(
                        "Set your personal daily sugar limit and ingredients to avoid. Alerts appear automatically on product cards and details.",
                        "Atur batas gula harian pribadi dan bahan yang ingin kamu hindari. Peringatan akan muncul otomatis di kartu dan Detail Gizi."
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkSecondary
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = tr("Daily Sugar Limit Target", "Target Batas Gula Harian"),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.inkPrimary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    sugarPresets.forEach { (grams, title, subtitle) ->
                        val active = sugarLimitG == grams
                        Surface(
                            shape = RakLensRadii.Input,
                            color = if (active) colors.emeraldBg else colors.surfaceSubtle,
                            border = BorderStroke(
                                if (active) 1.5.dp else 1.dp,
                                if (active) colors.brandGreen else colors.borderHairline
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RakLensRadii.Input)
                                .clickable { sugarLimitG = grams }
                                .testTag("sugar_limit_$grams")
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = title,
                                    style = TabularMetricStyle.copy(
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold
                                    ),
                                    color = if (active) colors.emeraldText else colors.inkPrimary
                                )
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (active) colors.emeraldText else colors.inkSecondary
                                )
                            }
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = tr("Allergens / Ingredients to Avoid", "Alergen / Bahan yang Dihindari"),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.inkPrimary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AllergenOption.entries.forEach { option ->
                        val selected = option in avoidedAllergens
                        Surface(
                            shape = RakLensRadii.Pill,
                            color = if (selected) colors.redBg else colors.surfaceSubtle,
                            border = BorderStroke(
                                if (selected) 1.5.dp else 1.dp,
                                if (selected) colors.redAccent else colors.borderHairline
                            ),
                            modifier = Modifier
                                .height(44.dp)
                                .clip(RakLensRadii.Pill)
                                .clickable {
                                    avoidedAllergens = if (selected) {
                                        avoidedAllergens - option
                                    } else {
                                        avoidedAllergens + option
                                    }
                                }
                                .testTag("allergen_chip_${option.id}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = null,
                                        tint = colors.redText,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                Text(
                                    text = com.example.ui.i18n.AppStrings.allergenLabel(option, LocalAppLanguage.current),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = if (selected) colors.redText else colors.inkPrimary
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text(tr("Cancel", "Batal"), color = colors.inkSecondary)
                }

                Button(
                    onClick = {
                        onSave(
                            DietPreferences(
                                dailySugarLimitG = sugarLimitG,
                                avoidedAllergens = avoidedAllergens
                            )
                        )
                    },
                    shape = RakLensRadii.Pill,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.ctaContainer,
                        contentColor = colors.ctaContent
                    ),
                    modifier = Modifier
                        .weight(2f)
                        .height(48.dp)
                        .testTag("save_diet_prefs_button")
                ) {
                    Text(tr("Save Preferences", "Simpan Preferensi"))
                }
            }
        }
    }
}
