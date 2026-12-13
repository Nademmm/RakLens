package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.domain.ShelfMathEngine
import com.example.model.NetUnit
import com.example.model.RawShelfProduct
import com.example.ui.theme.RakLensThemeTokens
import com.example.ui.theme.TabularMetricStyle
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditProductSheet(
    product: RawShelfProduct,
    onDismiss: () -> Unit,
    onSave: (productId: String, newPriceIdr: Double, newNetValue: Double, newUnit: NetUnit) -> Unit
) {
    val colors = RakLensThemeTokens.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var priceInput by remember(product.id) {
        mutableStateOf(product.priceIdr.roundToInt().toString())
    }
    var netInput by remember(product.id) {
        val clean = if (product.netContentValue % 1.0 == 0.0) {
            product.netContentValue.toInt().toString()
        } else {
            product.netContentValue.toString()
        }
        mutableStateOf(clean)
    }
    var selectedUnit by remember(product.id) { mutableStateOf(product.netContentUnit) }

    val parsedPrice = priceInput.replace(".", "").replace(",", "").toDoubleOrNull()
    val parsedNet = netInput.replace(",", ".").toDoubleOrNull()
    val validPrice = parsedPrice?.takeIf { it.isFinite() && it > 0.0 }
    val validNet = parsedNet?.takeIf { it.isFinite() && it > 0.0 }
    val isValid = validPrice != null && validNet != null

    val previewPer100 = if (validPrice != null && validNet != null) {
        (validPrice / validNet) * 100.0
    } else null

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = colors.inkPrimary,
        unfocusedTextColor = colors.inkPrimary,
        focusedBorderColor = colors.cobaltAccent,
        unfocusedBorderColor = colors.borderStrong,
        focusedLabelColor = colors.cobaltText,
        unfocusedLabelColor = colors.inkSecondary,
        focusedPrefixColor = colors.inkSecondary,
        unfocusedPrefixColor = colors.inkSecondary,
        cursorColor = colors.cobaltAccent
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surfaceCard
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 20.dp)
        ) {
            Text(
                text = "Edit Harga & Takaran Bersih",
                style = MaterialTheme.typography.titleLarge,
                color = colors.inkPrimary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = product.name,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.inkSecondary
            )

            Spacer(modifier = Modifier.height(16.dp))

            OutlinedTextField(
                value = priceInput,
                onValueChange = { input ->
                    priceInput = input.filter { it.isDigit() }.take(9)
                },
                label = { Text("Harga Produk (Rp)") },
                prefix = { Text("Rp ") },
                isError = validPrice == null,
                supportingText = if (validPrice == null) {
                    { Text("Masukkan harga lebih dari Rp 0", color = colors.redText) }
                } else null,
                singleLine = true,
                colors = fieldColors,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("edit_price_input")
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top
            ) {
                OutlinedTextField(
                    value = netInput,
                    onValueChange = { input ->
                        netInput = input.filter { it.isDigit() || it == '.' || it == ',' }.take(9)
                    },
                    label = { Text("Isi Bersih") },
                    isError = validNet == null,
                    supportingText = if (validNet == null) {
                        { Text("Isi bersih harus > 0", color = colors.redText) }
                    } else null,
                    singleLine = true,
                    colors = fieldColors,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("edit_net_input")
                )

                Row(
                    modifier = Modifier.padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    NetUnit.entries.forEach { unit ->
                        val active = unit == selectedUnit
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (active) colors.cobaltBg else colors.surfaceCard,
                            border = BorderStroke(
                                width = if (active) 1.5.dp else 1.dp,
                                color = if (active) colors.cobaltAccent else colors.borderHairline
                            ),
                            modifier = Modifier
                                .height(52.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { selectedUnit = unit }
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 14.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = unit.symbol,
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = if (active) colors.cobaltText else colors.inkSecondary
                                )
                            }
                        }
                    }
                }
            }

            if (previewPer100 != null) {
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    color = colors.emeraldBg,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, colors.emeraldAccent.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Estimasi harga per 100${selectedUnit.symbol}:",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.emeraldText
                        )
                        Text(
                            text = ShelfMathEngine.formatIdr(previewPer100),
                            style = TabularMetricStyle,
                            color = colors.emeraldText
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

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
                    Text("Batal", color = colors.inkSecondary)
                }

                Button(
                    onClick = {
                        if (validPrice != null && validNet != null) {
                            onSave(product.id, validPrice, validNet, selectedUnit)
                        }
                    },
                    enabled = isValid,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.ctaContainer,
                        contentColor = colors.ctaContent
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(2f)
                        .height(48.dp)
                        .testTag("save_edit_button")
                ) {
                    Text("Simpan & Hitung Ulang")
                }
            }
        }
    }
}
