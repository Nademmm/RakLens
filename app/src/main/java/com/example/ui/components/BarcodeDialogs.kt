package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.model.NetUnit
import com.example.model.RetailCurrency
import com.example.ui.BarcodeDraft
import com.example.model.AppLanguage
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.tr
import com.example.ui.theme.RakLensRadii
import com.example.ui.theme.RakLensThemeTokens

private fun formatInitialNet(value: Double?): String = when {
    value == null -> ""
    value % 1.0 == 0.0 -> value.toInt().toString()
    else -> value.toString()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BarcodeInputDialog(
    draft: BarcodeDraft,
    onConfirm: (priceIdr: Double, netValue: Double, unit: NetUnit) -> Unit,
    onDismiss: () -> Unit,
    currency: RetailCurrency = RetailCurrency.IDR
) {
    val colors = RakLensThemeTokens.colors
    var priceText by remember(draft.barcode) { mutableStateOf("") }
    var netText by remember(draft.barcode) { mutableStateOf(formatInitialNet(draft.netValue)) }
    var unit by remember(draft.barcode) { mutableStateOf(draft.suggestedUnit) }
    var showError by remember(draft.barcode) { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RakLensRadii.Card,
        containerColor = colors.surfaceCard,
        modifier = Modifier.testTag("barcode_input_dialog"),
        title = { Text(text = draft.name, style = MaterialTheme.typography.titleMedium, color = colors.inkPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = tr(
                        "Nutrition from ${draft.sourceLabel}. Enter shelf price and net content so unit price can be calculated.",
                        "Data gizi dari ${draft.sourceLabel}. Isi harga di rak dan isi bersih supaya harga per satuan bisa dihitung."
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkSecondary
                )
                OutlinedTextField(
                    value = priceText,
                    onValueChange = {
                        priceText = if (currency.decimals > 0) {
                            it.filter { c -> c.isDigit() || c == '.' || c == ',' }.take(10)
                        } else {
                            it.filter(Char::isDigit).take(9)
                        }
                    },
                    label = { Text(tr("Shelf price (${currency.symbol})", "Harga di rak (${currency.symbol})")) },
                    singleLine = true,
                    shape = RakLensRadii.Input,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (currency.decimals > 0) KeyboardType.Decimal else KeyboardType.Number
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("barcode_price_input")
                )
                OutlinedTextField(
                    value = netText,
                    onValueChange = { netText = it.filter { c -> c.isDigit() || c == '.' || c == ',' }.take(8) },
                    label = { Text(tr("Net content", "Isi bersih")) },
                    singleLine = true,
                    shape = RakLensRadii.Input,
                    suffix = if (draft.allowedUnits.size == 1) {
                        { Text(draft.allowedUnits.first().symbol) }
                    } else null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth().testTag("barcode_net_input")
                )
                if (draft.allowedUnits.size > 1) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        draft.allowedUnits.forEach { option ->
                            FilterChip(
                                selected = unit == option,
                                onClick = { unit = option },
                                shape = RakLensRadii.Pill,
                                label = { Text(option.symbol) },
                                modifier = Modifier.testTag("barcode_unit_${option.symbol}")
                            )
                        }
                    }
                }
                if (showError) {
                    Text(
                        text = tr(
                            "Enter price and net content greater than 0.",
                            "Isi harga dan isi bersih dengan angka lebih dari 0."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.redText
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val price = if (currency.decimals > 0) {
                        priceText.replace(',', '.').toDoubleOrNull()
                    } else {
                        priceText.replace(".", "").replace(",", "").toDoubleOrNull()
                    }
                    val net = netText.replace(',', '.').toDoubleOrNull()
                    if (price == null || price <= 0.0 || net == null || net <= 0.0) {
                        showError = true
                    } else {
                        onConfirm(price, net, unit)
                    }
                },
                modifier = Modifier.testTag("barcode_confirm_button")
            ) { Text(tr("View Details", "Lihat Detail")) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(tr("Cancel", "Batal")) }
        }
    )
}

@Composable
fun BarcodeLookingDialog(code: String, onDismiss: () -> Unit) {
    val colors = RakLensThemeTokens.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RakLensRadii.Card,
        containerColor = colors.surfaceCard,
        modifier = Modifier.testTag("barcode_looking_dialog"),
        title = { Text(tr("Looking up product...", "Mencari produk..."), color = colors.inkPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator(color = colors.brandGreen)
                Text("Barcode $code", style = MaterialTheme.typography.bodySmall, color = colors.inkSecondary)
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel", "Batal"), color = colors.inkSecondary) } }
    )
}

@Composable
fun BarcodeMessageDialog(title: String, body: String, onDismiss: () -> Unit) {
    val colors = RakLensThemeTokens.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RakLensRadii.Card,
        containerColor = colors.surfaceCard,
        modifier = Modifier.testTag("barcode_message_dialog"),
        title = { Text(title, color = colors.inkPrimary) },
        text = { Text(body, style = MaterialTheme.typography.bodyMedium, color = colors.inkSecondary) },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("Got It", "Mengerti"), color = colors.emeraldText) } }
    )
}
