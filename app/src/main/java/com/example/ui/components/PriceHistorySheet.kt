package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.LocalRakLensRepository
import com.example.data.local.PriceHistoryRow
import com.example.domain.ShelfMathEngine
import com.example.model.AppLanguage
import com.example.model.RawShelfProduct
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.tr
import com.example.ui.theme.RakLensRadii
import com.example.ui.theme.RakLensThemeTokens
import com.example.ui.theme.TabularSmallStyle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

object PriceHistoryAnalyzer {
    /**
     * Compares a product's current verified price against previously recorded prices in local Room DB.
     * Returns null if current price is estimated or no prior record exists.
     */
    fun computeTrendNote(
        product: RawShelfProduct,
        history: List<PriceHistoryRow>,
        language: AppLanguage = AppLanguage.ID
    ): String? {
        if (product.isPriceEstimated || history.isEmpty()) return null
        val key = LocalRakLensRepository.buildProductKey(
            product.brand,
            product.name,
            product.netContentValue,
            product.netContentUnit.symbol
        )
        val matches = history.filter { it.productKey == key }
        if (matches.isEmpty()) return null
        val latest = matches.first()
        val diff = product.priceIdr - latest.priceIdr
        if (abs(diff) < 100.0) return null
        return if (diff < 0) {
            if (language == AppLanguage.EN) {
                "${ShelfMathEngine.formatIdr(abs(diff))} cheaper vs ${latest.storeName}"
            } else {
                "Lebih murah ${ShelfMathEngine.formatIdr(abs(diff))} vs ${latest.storeName}"
            }
        } else {
            if (language == AppLanguage.EN) {
                "${ShelfMathEngine.formatIdr(diff)} pricier vs ${latest.storeName}"
            } else {
                "Naik ${ShelfMathEngine.formatIdr(diff)} vs ${latest.storeName}"
            }
        }
    }
}

private val priceDateFormatId = ThreadLocal.withInitial {
    SimpleDateFormat("dd MMM yyyy", Locale.Builder().setLanguage("id").setRegion("ID").build())
}

private val priceDateFormatEn = ThreadLocal.withInitial {
    SimpleDateFormat("dd MMM yyyy", Locale.US)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PriceHistorySheet(
    rows: List<PriceHistoryRow>,
    onDeleteRow: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = RakLensThemeTokens.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val grouped = remember(rows) { rows.groupBy { it.productKey } }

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
                .testTag("price_history_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = tr("Store Price History Tracker", "Pelacak Riwayat Harga Toko"),
                style = MaterialTheme.typography.titleLarge,
                color = colors.inkPrimary
            )
            Text(
                text = tr(
                    "Records only verified prices from shelf tags or manual edits for cross-store comparison.",
                    "Hanya mencatat harga terverifikasi dari tag rak atau edit manual untuk perbandingan antar toko."
                ),
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkSecondary
            )

            if (grouped.isEmpty()) {
                Surface(
                    shape = RakLensRadii.Card,
                    color = colors.surfaceMuted,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.TrendingDown,
                            contentDescription = null,
                            tint = colors.inkMuted,
                            modifier = Modifier.size(28.dp)
                        )
                        Text(
                            text = tr("No verified price records yet", "Belum ada catatan harga terverifikasi"),
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.inkPrimary
                        )
                        Text(
                            text = tr(
                                "Save a scan while selecting a store name (e.g., Indomaret or Alfamart) to start tracking price changes.",
                                "Simpan hasil scan sambil memilih nama toko (mis. Indomaret atau Alfamart) untuk mulai melacak perubahan harga."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.inkSecondary
                        )
                    }
                }
            } else {
                val lang = LocalAppLanguage.current
                fun displayStoreName(name: String): String =
                    if (lang == AppLanguage.EN && name.equals("Hasil Scan", ignoreCase = true)) {
                        "Scan Result"
                    } else {
                        name
                    }
                grouped.values.forEach { entries ->
                    val latest = entries.first()
                    val lowest = entries.minBy { it.priceIdr }
                    val lowestStore = displayStoreName(lowest.storeName)
                    Surface(
                        shape = RakLensRadii.Card,
                        color = colors.surfaceSubtle,
                        border = BorderStroke(1.dp, colors.borderHairline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = latest.productName,
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.inkPrimary
                            )
                            Text(
                                text = tr(
                                    "Lowest recorded: ${ShelfMathEngine.formatIdr(lowest.priceIdr)} at $lowestStore",
                                    "Termurah tercatat: ${ShelfMathEngine.formatIdr(lowest.priceIdr)} di $lowestStore"
                                ),
                                style = TabularSmallStyle,
                                color = colors.emeraldText
                            )
                            HorizontalDivider(color = colors.borderHairline)
                            entries.take(5).forEach { row ->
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
                                            imageVector = Icons.Filled.Storefront,
                                            contentDescription = null,
                                            tint = colors.inkMuted,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Column {
                                            val df = if (lang == AppLanguage.EN) priceDateFormatEn.get()!! else priceDateFormatId.get()!!
                                            Text(
                                                text = "${displayStoreName(row.storeName)} • ${df.format(Date(row.recordedAtMillis))}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = colors.inkPrimary
                                            )
                                            Text(
                                                text = "${ShelfMathEngine.formatIdr(row.priceIdr)} (${ShelfMathEngine.formatIdr(row.pricePer100Unit)}${ShelfMathEngine.unitPriceShortSuffix(row.netContentUnit)})",
                                                style = TabularSmallStyle,
                                                color = colors.inkSecondary
                                            )
                                        }
                                    }
                                    IconButton(onClick = { onDeleteRow(row.id) }) {
                                        Icon(
                                            imageVector = Icons.Filled.DeleteOutline,
                                            contentDescription = tr("Delete price record", "Hapus catatan harga"),
                                            tint = colors.inkMuted
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
        }
    }
}

@Composable
fun SaveWithStoreDialog(
    onConfirm: (storeName: String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = RakLensThemeTokens.colors
    var storeText by remember { mutableStateOf("Indomaret") }
    val quickStores = listOf("Indomaret", "Alfamart", "Alfamidi", "Superindo")

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RakLensRadii.Card,
        containerColor = colors.surfaceCard,
        modifier = Modifier.testTag("save_store_dialog"),
        title = { Text(tr("Save History & Record Store", "Simpan Riwayat & Catat Toko"), color = colors.inkPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = tr(
                        "Choose a store name so RakLens can compare this product's price on your next visit.",
                        "Pilih nama toko agar RakLens bisa membandingkan harga produk ini di kunjungan berikutnya."
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkSecondary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    quickStores.take(2).forEach { store ->
                        FilterChip(
                            selected = storeText.equals(store, ignoreCase = true),
                            onClick = { storeText = store },
                            shape = RakLensRadii.Pill,
                            label = { Text(store) }
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    quickStores.drop(2).forEach { store ->
                        FilterChip(
                            selected = storeText.equals(store, ignoreCase = true),
                            onClick = { storeText = store },
                            shape = RakLensRadii.Pill,
                            label = { Text(store) }
                        )
                    }
                }
                OutlinedTextField(
                    value = storeText,
                    onValueChange = { storeText = it.take(40) },
                    label = { Text(tr("Store name (optional)", "Nama toko (opsional)")) },
                    singleLine = true,
                    shape = RakLensRadii.Input,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(storeText.trim()) },
                modifier = Modifier.testTag("confirm_save_store_button")
            ) { Text(tr("Save", "Simpan")) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(tr("Cancel", "Batal")) }
        }
    )
}
