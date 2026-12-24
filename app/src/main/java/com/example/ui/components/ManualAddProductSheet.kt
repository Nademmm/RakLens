package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import com.example.model.AppLanguage
import com.example.model.ProductCategory
import com.example.model.RetailCurrency
import com.example.ui.i18n.AppStrings
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.tr
import com.example.ui.theme.RakLensRadii
import com.example.ui.theme.RakLensThemeTokens

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ManualAddProductSheet(
    onDismiss: () -> Unit,
    onAdd: (name: String, priceIdr: Double, netValue: Double, unit: NetUnit, category: ProductCategory) -> Unit,
    currency: RetailCurrency = RetailCurrency.IDR
) {
    val colors = RakLensThemeTokens.colors
    val lang = LocalAppLanguage.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var nameText by remember { mutableStateOf("") }
    var priceText by remember { mutableStateOf("") }
    var netText by remember { mutableStateOf("") }
    var selectedUnit by remember { mutableStateOf(NetUnit.ML) }
    var selectedCategory by remember { mutableStateOf(ProductCategory.FOOD_BEVERAGE) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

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
                .testTag("manual_add_product_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = tr("Add Product Manually", "Tambah Produk Manual"),
                style = MaterialTheme.typography.titleLarge,
                color = colors.inkPrimary
            )
            Text(
                text = tr(
                    "Add a missed product without using AI quota. Nutrition is matched automatically against BPOM & Open Food Facts.",
                    "Tambahkan produk yang terlewat tanpa memakai kuota AI. Gizi akan dicocokkan otomatis dengan katalog BPOM & Open Food Facts."
                ),
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkSecondary
            )

            OutlinedTextField(
                value = nameText,
                onValueChange = {
                    nameText = it.take(80)
                    errorMsg = null
                },
                label = { Text(tr("Product name & variant", "Nama produk & varian")) },
                placeholder = { Text(tr("e.g., Ultra Milk Chocolate 250ml", "Contoh: Ultra Milk Cokelat 250ml")) },
                singleLine = true,
                shape = RakLensRadii.Input,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("manual_name_input")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = priceText,
                    onValueChange = {
                        priceText = if (currency.decimals > 0) {
                            it.filter { c -> c.isDigit() || c == '.' || c == ',' }.take(10)
                        } else {
                            it.filter(Char::isDigit).take(9)
                        }
                        errorMsg = null
                    },
                    label = { Text(tr("Price (${currency.symbol})", "Harga (${currency.symbol})")) },
                    singleLine = true,
                    shape = RakLensRadii.Input,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (currency.decimals > 0) KeyboardType.Decimal else KeyboardType.Number
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("manual_price_input")
                )
                OutlinedTextField(
                    value = netText,
                    onValueChange = {
                        netText = it.filter { c -> c.isDigit() || c == '.' || c == ',' }.take(8)
                        errorMsg = null
                    },
                    label = { Text(tr("Net content", "Isi bersih")) },
                    singleLine = true,
                    shape = RakLensRadii.Input,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("manual_net_input")
                )
            }

            Text(
                text = tr("Net Content Unit", "Satuan Isi Bersih"),
                style = MaterialTheme.typography.labelMedium,
                color = colors.inkSecondary
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NetUnit.entries.forEach { unit ->
                    FilterChip(
                        selected = selectedUnit == unit,
                        onClick = { selectedUnit = unit },
                        shape = RakLensRadii.Pill,
                        label = { Text(unit.symbol) },
                        modifier = Modifier.testTag("manual_unit_${unit.symbol}")
                    )
                }
            }

            Text(
                text = tr("Product Category", "Kategori Produk"),
                style = MaterialTheme.typography.labelMedium,
                color = colors.inkSecondary
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ProductCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat },
                        shape = RakLensRadii.Pill,
                        label = { Text(AppStrings.categoryLabel(cat, lang)) },
                        modifier = Modifier.testTag("manual_category_${cat.name.lowercase()}")
                    )
                }
            }

            if (errorMsg != null) {
                Text(
                    text = errorMsg.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.redText
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RakLensRadii.Pill,
                    border = BorderStroke(1.dp, colors.borderStrong),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text(tr("Cancel", "Batal"), color = colors.inkPrimary)
                }

                Button(
                    onClick = {
                        val cleanName = nameText.trim()
                        val price = if (currency.decimals > 0) {
                            priceText.replace(',', '.').toDoubleOrNull()
                        } else {
                            priceText.replace(".", "").replace(",", "").toDoubleOrNull()
                        }
                        val net = netText.replace(',', '.').toDoubleOrNull()
                        when {
                            cleanName.length < 2 -> errorMsg = if (lang == AppLanguage.EN) {
                                "Enter at least 2 characters for the product name."
                            } else {
                                "Isi nama produk minimal 2 huruf."
                            }
                            price == null || price <= 0.0 -> errorMsg = if (lang == AppLanguage.EN) {
                                "Enter a price greater than 0."
                            } else {
                                "Isi harga dengan angka lebih dari 0."
                            }
                            net == null || net <= 0.0 -> errorMsg = if (lang == AppLanguage.EN) {
                                "Enter a net content greater than 0."
                            } else {
                                "Isi takaran bersih lebih dari 0."
                            }
                            else -> onAdd(cleanName, price, net, selectedUnit, selectedCategory)
                        }
                    },
                    shape = RakLensRadii.Pill,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.ctaContainer,
                        contentColor = colors.ctaContent
                    ),
                    modifier = Modifier
                        .weight(1.3f)
                        .height(48.dp)
                        .testTag("manual_add_submit_button")
                ) {
                    Text(tr("Add", "Tambahkan"))
                }
            }
        }
    }
}
