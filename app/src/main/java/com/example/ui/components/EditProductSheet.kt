package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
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
import com.example.model.AppLanguage
import com.example.model.NetUnit
import com.example.model.ProductCategory
import com.example.model.RawShelfProduct
import com.example.model.RetailCurrency
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.tr
import com.example.ui.theme.RakLensRadii
import com.example.ui.theme.RakLensThemeTokens
import com.example.ui.theme.TabularMetricStyle
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditProductSheet(
    product: RawShelfProduct,
    onDismiss: () -> Unit,
    onSave: (productId: String, newPriceIdr: Double, newNetValue: Double, newUnit: NetUnit) -> Unit,
    onSaveDetailed: ((productId: String, newPriceIdr: Double, newNetValue: Double, newUnit: NetUnit, newCategory: ProductCategory, newName: String) -> Unit)? = null,
    onDelete: ((productId: String) -> Unit)? = null,
    currency: RetailCurrency = RetailCurrency.IDR
) {
    val colors = RakLensThemeTokens.colors
    val lang = LocalAppLanguage.current
    val isEn = lang == AppLanguage.EN
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var nameInput by remember(product.id) { mutableStateOf(product.name) }
    var priceInput by remember(product.id, currency) {
        val formatted = if (currency.decimals > 0) {
            if (product.priceIdr % 1.0 == 0.0) product.priceIdr.toInt().toString()
            else String.format(java.util.Locale.US, "%.2f", product.priceIdr)
        } else {
            product.priceIdr.roundToInt().toString()
        }
        mutableStateOf(formatted)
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
    var selectedCategory by remember(product.id) { mutableStateOf(product.category) }
    var showDeleteConfirm by remember(product.id) { mutableStateOf(false) }

    val parsedPrice = if (currency.decimals > 0) {
        priceInput.replace(",", ".").toDoubleOrNull()
    } else {
        priceInput.replace(".", "").replace(",", "").toDoubleOrNull()
    }
    val parsedNet = netInput.replace(",", ".").toDoubleOrNull()
    val validPrice = parsedPrice?.takeIf { it.isFinite() && it > 0.0 }
    val validNet = parsedNet?.takeIf { it.isFinite() && it > 0.0 }
    val validName = nameInput.trim().takeIf { it.isNotEmpty() }
    val isValid = validPrice != null && validNet != null && validName != null

    val previewNormalizedPrice = if (validPrice != null && validNet != null) {
        ShelfMathEngine.computeNormalizedUnitPrice(validPrice, validNet, selectedUnit)
    } else null

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = colors.inkPrimary,
        unfocusedTextColor = colors.inkPrimary,
        focusedBorderColor = colors.brandGreen,
        unfocusedBorderColor = colors.borderStrong,
        focusedLabelColor = colors.emeraldText,
        unfocusedLabelColor = colors.inkSecondary,
        focusedPrefixColor = colors.inkSecondary,
        unfocusedPrefixColor = colors.inkSecondary,
        cursorColor = colors.brandGreen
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
                .padding(bottom = 20.dp)
        ) {
            Text(
                text = tr("Edit Product Data", "Edit Data Produk"),
                style = MaterialTheme.typography.titleLarge,
                color = colors.inkPrimary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = tr(
                    "Adjust product name, price, net size, or category if needed.",
                    "Koreksi nama, harga, takaran bersih, atau kategori jika perlu."
                ),
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkSecondary
            )

            Spacer(modifier = Modifier.height(14.dp))

            OutlinedTextField(
                value = nameInput,
                onValueChange = { nameInput = it.take(120) },
                label = { Text(tr("Product Name", "Nama Produk")) },
                isError = validName == null,
                supportingText = if (validName == null) {
                    { Text(tr("Product name cannot be empty", "Nama produk tidak boleh kosong"), color = colors.redText) }
                } else null,
                singleLine = true,
                shape = RakLensRadii.Input,
                colors = fieldColors,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("edit_name_input")
            )

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = priceInput,
                onValueChange = { input ->
                    priceInput = if (currency.decimals > 0) {
                        input.filter { it.isDigit() || it == '.' || it == ',' }.take(10)
                    } else {
                        input.filter { it.isDigit() }.take(9)
                    }
                },
                label = { Text(if (isEn) "Product Price (${currency.code})" else "Harga Produk (${currency.symbol})") },
                prefix = { Text("${currency.symbol} ") },
                isError = validPrice == null,
                supportingText = if (validPrice == null) {
                    { Text(if (isEn) "Enter a price > 0" else "Masukkan harga lebih dari 0", color = colors.redText) }
                } else null,
                singleLine = true,
                shape = RakLensRadii.Input,
                colors = fieldColors,
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (currency.decimals > 0) KeyboardType.Decimal else KeyboardType.Number
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("edit_price_input")
            )

            Spacer(modifier = Modifier.height(10.dp))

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
                    label = { Text(tr("Net Size", "Isi Bersih")) },
                    isError = validNet == null,
                    supportingText = if (validNet == null) {
                        { Text(tr("Net size must be > 0", "Isi bersih harus > 0"), color = colors.redText) }
                    } else null,
                    singleLine = true,
                    shape = RakLensRadii.Input,
                    colors = fieldColors,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("edit_net_input")
                )

                Row(
                    modifier = Modifier
                        .weight(1.25f)
                        .horizontalScroll(rememberScrollState())
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    NetUnit.entries.forEach { unit ->
                        val active = unit == selectedUnit
                        Surface(
                            shape = RakLensRadii.Pill,
                            color = if (active) colors.emeraldBg else colors.surfaceCard,
                            border = BorderStroke(
                                width = if (active) 1.5.dp else 1.dp,
                                color = if (active) colors.brandGreen else colors.borderHairline
                            ),
                            modifier = Modifier
                                .height(52.dp)
                                .clip(RakLensRadii.Pill)
                                .clickable { selectedUnit = unit }
                                .testTag("edit_unit_${unit.symbol}")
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
                                    color = if (active) colors.emeraldText else colors.inkSecondary
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = tr("Product Category", "Kategori Produk"),
                style = MaterialTheme.typography.labelMedium,
                color = colors.inkSecondary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ProductCategory.entries.forEach { cat ->
                    val active = cat == selectedCategory
                    Surface(
                        shape = RakLensRadii.Pill,
                        color = if (active) colors.emeraldBg else colors.surfaceCard,
                        border = BorderStroke(
                            width = if (active) 1.5.dp else 1.dp,
                            color = if (active) colors.brandGreen else colors.borderHairline
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(RakLensRadii.Pill)
                            .clickable { selectedCategory = cat }
                            .testTag("edit_category_${cat.name.lowercase()}")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = when (cat) {
                                    ProductCategory.FOOD_BEVERAGE -> tr("Food & Beverage", "Makanan & Minuman")
                                    ProductCategory.NON_FOOD -> tr("Non-Food", "Non-Makanan")
                                },
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = if (active) colors.emeraldText else colors.inkSecondary
                            )
                        }
                    }
                }
            }

            if (previewNormalizedPrice != null) {
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    color = colors.emeraldBg,
                    shape = RakLensRadii.Input,
                    border = BorderStroke(1.dp, colors.emeraldAccent.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isEn) {
                                "Estimated ${ShelfMathEngine.unitPriceDenominatorLabel(selectedUnit, lang)}:"
                            } else {
                                "Estimasi harga ${ShelfMathEngine.unitPriceDenominatorLabel(selectedUnit, lang)}:"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.emeraldText
                        )
                        Text(
                            text = ShelfMathEngine.formatMoney(previewNormalizedPrice, currency),
                            style = TabularMetricStyle,
                            color = colors.emeraldText
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TextButton(
                    onClick = onDismiss,
                    shape = RakLensRadii.Pill,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text(tr("Cancel", "Batal"), color = colors.inkSecondary)
                }

                Button(
                    onClick = {
                        if (validPrice != null && validNet != null && validName != null) {
                            if (onSaveDetailed != null) {
                                onSaveDetailed(product.id, validPrice, validNet, selectedUnit, selectedCategory, validName)
                            } else {
                                onSave(product.id, validPrice, validNet, selectedUnit)
                            }
                        }
                    },
                    enabled = isValid,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.ctaContainer,
                        contentColor = colors.ctaContent
                    ),
                    shape = RakLensRadii.Pill,
                    modifier = Modifier
                        .weight(2f)
                        .height(48.dp)
                        .testTag("save_edit_button")
                ) {
                    Text(tr("Save & Recalculate", "Simpan & Hitung Ulang"))
                }
            }

            if (onDelete != null) {
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { showDeleteConfirm = true },
                    shape = RakLensRadii.Pill,
                    border = BorderStroke(1.dp, colors.redAccent.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .testTag("delete_product_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.DeleteOutline,
                        contentDescription = null,
                        tint = colors.redText,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = tr("Remove from Scan Results", "Hapus Produk dari Hasil Scan"),
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.redText
                    )
                }
            }
        }
    }

    if (showDeleteConfirm && onDelete != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            shape = RakLensRadii.Card,
            containerColor = colors.surfaceCard,
            titleContentColor = colors.inkPrimary,
            textContentColor = colors.inkSecondary,
            title = { Text(tr("Remove Product?", "Hapus Produk dari Hasil Scan?"), style = MaterialTheme.typography.titleLarge) },
            text = {
                Text(
                    text = if (isEn) {
                        "\"${product.name}\" will be removed from this shelf comparison and rankings will recalculate."
                    } else {
                        "\"${product.name}\" akan dihapus dari perbandingan rak saat ini dan peringkat akan dihitung ulang."
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text(tr("Cancel", "Batal"), color = colors.inkSecondary)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDelete(product.id)
                    },
                    modifier = Modifier.testTag("confirm_delete_product_button")
                ) {
                    Text(tr("Remove", "Hapus"), color = colors.redText, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}
