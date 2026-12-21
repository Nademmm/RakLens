package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.ShelfMathEngine
import com.example.model.FavoriteProductEntity
import com.example.model.ScanHistoryEntity
import com.example.ui.CloudUiState
import com.example.ui.theme.RakLensThemeTokens
import com.example.ui.theme.TabularDisplayStyle
import com.example.ui.theme.TabularMetricStyle
import com.example.ui.theme.TabularSmallStyle
import com.google.firebase.Timestamp
import java.text.SimpleDateFormat
import java.util.Locale

private val idLocale: Locale = Locale.Builder()
    .setLanguage("id")
    .setRegion("ID")
    .build()

private val idDateFormat = ThreadLocal.withInitial {
    SimpleDateFormat("dd MMM yyyy • HH:mm", idLocale)
}

private fun formatTimestampId(timestamp: Timestamp?): String {
    val date = timestamp?.toDate() ?: return "Baru saja disinkronkan"
    return idDateFormat.get()!!.format(date)
}

@Composable
fun HistoryTabScreen(
    state: CloudUiState<List<ScanHistoryEntity>>,
    onDeleteHistory: (String) -> Unit,
    onRetry: () -> Unit,
    onGoToScan: () -> Unit,
    isSignedIn: Boolean = true,
    onSignInClick: () -> Unit = {},
    onOpenPriceHistory: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val colors = RakLensThemeTokens.colors
    var pendingDeleteEntry by remember { mutableStateOf<ScanHistoryEntity?>(null) }

    val loadedItems = (state as? CloudUiState.Success)?.data
    if (!isSignedIn && loadedItems.isNullOrEmpty()) {
        CloudGuestBox(
            icon = Icons.Filled.History,
            title = "Riwayat Lokal & Cloud",
            description = "Kamu sedang di Mode Tamu. Simpan hasil scan secara lokal di perangkat ini tanpa login, atau masuk Google untuk sinkronisasi lintas perangkat.",
            onSignInClick = onSignInClick,
            onGoToScan = onGoToScan,
            testTag = "history_guest_state",
            modifier = modifier
        )
        return
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        when (state) {
            is CloudUiState.Loading -> {
                CloudLoadingBox(label = "Memuat riwayat scan dari cloud...")
            }
            is CloudUiState.Error -> {
                CloudErrorBox(message = state.message, onRetry = onRetry)
            }
            is CloudUiState.Success -> {
                val items = state.data
                var historyQuery by remember { mutableStateOf("") }
                val visibleHistory = remember(items, historyQuery) {
                    val q = historyQuery.trim().lowercase()
                    if (q.isBlank()) items else items.filter { entry ->
                        entry.winnerName.lowercase().contains(q) ||
                            entry.storeName.lowercase().contains(q) ||
                            entry.shelfSummary.lowercase().contains(q) ||
                            entry.summaryItems.any { it.name.lowercase().contains(q) }
                    }
                }
                if (items.isEmpty()) {
                    CloudEmptyBox(
                        icon = Icons.Filled.History,
                        title = "Belum Ada Riwayat Scan",
                        description = "Setelah memindai rak minimarket, ketuk tombol \"Simpan ke Riwayat\" untuk menyimpan hasil perbandingan ke akun Google kamu.",
                        actionLabel = "Mulai Scan Rak",
                        onAction = onGoToScan,
                        testTag = "history_empty_state"
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .widthIn(max = 720.dp)
                            .fillMaxSize()
                            .testTag("history_list"),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item(key = "history_header") {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Riwayat Scan Rak (${visibleHistory.size})",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = colors.inkPrimary
                                        )
                                        Text(
                                            text = if (isSignedIn) "Tersinkronisasi ke Cloud Firestore" else "Tersimpan lokal di perangkat (Mode Tamu)",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.inkSecondary
                                        )
                                    }
                                    if (onOpenPriceHistory != null) {
                                        OutlinedButton(
                                            onClick = onOpenPriceHistory,
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier
                                                .height(44.dp)
                                                .testTag("open_price_history_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.TrendingDown,
                                                contentDescription = null,
                                                tint = colors.cobaltText,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.size(4.dp))
                                            Text("Harga Toko", style = MaterialTheme.typography.labelMedium, color = colors.cobaltText)
                                        }
                                    }
                                }
                                if (items.size >= 4) {
                                    OutlinedTextField(
                                        value = historyQuery,
                                        onValueChange = { historyQuery = it.take(60) },
                                        singleLine = true,
                                        shape = RoundedCornerShape(10.dp),
                                        placeholder = {
                                            Text(
                                                text = "Cari riwayat produk atau nama toko...",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = colors.inkSecondary
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Filled.Search,
                                                contentDescription = "Cari riwayat",
                                                tint = colors.inkSecondary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        },
                                        trailingIcon = if (historyQuery.isNotBlank()) {
                                            {
                                                IconButton(onClick = { historyQuery = "" }) {
                                                    Icon(
                                                        imageVector = Icons.Filled.Close,
                                                        contentDescription = "Hapus pencarian",
                                                        tint = colors.inkSecondary,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        } else null,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("history_search_input")
                                    )
                                }
                            }
                        }

                        items(
                            items = visibleHistory,
                            key = { it.id }
                        ) { entry ->
                            ScanHistoryCard(
                                entry = entry,
                                onDelete = { pendingDeleteEntry = entry }
                            )
                        }

                        item(key = "history_spacer") {
                            Spacer(modifier = Modifier.height(12.dp))
                        }
                    }
                }
            }
        }
    }

    val entryToDelete = pendingDeleteEntry
    if (entryToDelete != null) {
        val targetStorage = if (isSignedIn) "dari cloud" else "dari perangkat ini"
        ConfirmDeleteDialog(
            title = "Hapus Riwayat Scan?",
            message = "Riwayat \"${entryToDelete.winnerName}\" (${entryToDelete.itemCount} produk) akan dihapus permanen $targetStorage.",
            confirmLabel = "Hapus",
            onDismiss = { pendingDeleteEntry = null },
            onConfirm = {
                onDeleteHistory(entryToDelete.id)
                pendingDeleteEntry = null
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScanHistoryCard(
    entry: ScanHistoryEntity,
    onDelete: () -> Unit
) {
    val colors = RakLensThemeTokens.colors
    var expanded by remember(entry.id) { mutableStateOf(false) }
    val goal = entry.safeGoal()

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = colors.surfaceCard,
        border = BorderStroke(1.dp, colors.borderHairline),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("history_card_${entry.id}")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = colors.cobaltBg,
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, colors.cobaltAccent.copy(alpha = 0.35f))
                        ) {
                            Text(
                                text = goal.title.uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.cobaltText,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                        Text(
                            text = formatTimestampId(entry.createdAt),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.inkMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Text(
                        text = entry.winnerName,
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.inkPrimary
                    )

                    Text(
                        text = "Pemenang: ${ShelfMathEngine.formatIdr(entry.winnerPricePer100)}${ShelfMathEngine.unitPriceShortSuffix(entry.winnerUnit)} • ${entry.itemCount} produk" +
                            if (entry.storeName.isNotBlank()) " • ${entry.storeName}" else "",
                        style = TabularSmallStyle,
                        color = colors.emeraldText
                    )
                }

                IconButton(
                    onClick = onDelete,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("delete_history_${entry.id}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.DeleteOutline,
                        contentDescription = "Hapus riwayat ${entry.winnerName}",
                        tint = colors.inkSecondary
                    )
                }
            }

            if (entry.heroSavingsBadge.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    color = colors.emeraldBg,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, colors.emeraldAccent.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = entry.heroSavingsBadge,
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.emeraldText,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            if (entry.shelfSummary.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = entry.shelfSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkSecondary
                )
            }

            if (entry.fakePromoCount > 0 || entry.highSugarCount > 0) {
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (entry.fakePromoCount > 0) {
                        SmallTagPill(
                            text = "${entry.fakePromoCount} Promo Jebakan",
                            bg = colors.redBg,
                            textColor = colors.redText,
                            border = colors.redAccent.copy(alpha = 0.45f)
                        )
                    }
                    if (entry.highSugarCount > 0) {
                        SmallTagPill(
                            text = "${entry.highSugarCount} Gula Tinggi",
                            bg = colors.redBg,
                            textColor = colors.redText,
                            border = colors.redAccent.copy(alpha = 0.45f)
                        )
                    }
                }
            }

            if (entry.summaryItems.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    color = colors.surfaceSubtle,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, colors.borderHairline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { expanded = !expanded }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (expanded) "Tutup rincian ${entry.summaryItems.size} produk"
                            else "Lihat rincian ${entry.summaryItems.size} produk",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.inkPrimary
                        )
                        Icon(
                            imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = null,
                            tint = colors.inkSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                AnimatedVisibility(visible = expanded) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        entry.summaryItems.forEachIndexed { index, item ->
                            Surface(
                                color = colors.surfaceSubtle,
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, colors.borderHairline),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Text(
                                            text = "#${index + 1} ${item.name}",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = colors.inkPrimary,
                                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                                        )
                                        Text(
                                            text = "${ShelfMathEngine.formatIdr(item.pricePer100Unit)}${ShelfMathEngine.unitPriceShortSuffix(item.netContentUnit)}",
                                            style = TabularSmallStyle.copy(fontWeight = FontWeight.Bold),
                                            color = if (index == 0) colors.emeraldText else colors.inkPrimary
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(2.dp))
                                    val detailLine = if (item.isNonFood()) {
                                        "${ShelfMathEngine.formatIdr(item.priceIdr)} • ${
                                            ShelfMathEngine.formatNetContent(item.netContentValue, item.netContentUnit)
                                        } • Non-Makanan (gizi tidak berlaku)"
                                    } else {
                                        "${ShelfMathEngine.formatIdr(item.priceIdr)} • ${
                                            ShelfMathEngine.formatNetContent(item.netContentValue, item.netContentUnit)
                                        } • Gula ${ShelfMathEngine.formatDecimal(item.sugarGPerPack)}g • Prot ${
                                            ShelfMathEngine.formatDecimal(item.proteinGPerPack)
                                        }g • ${item.caloriesKcalPerPack.toInt()} kkal"
                                    }
                                    Text(
                                        text = detailLine,
                                        style = TabularSmallStyle,
                                        color = colors.inkSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FavoritesTabScreen(
    state: CloudUiState<List<FavoriteProductEntity>>,
    onTogglePurchased: (String, Boolean) -> Unit,
    onDeleteFavorite: (String) -> Unit,
    onClearPurchased: () -> Unit,
    onRetry: () -> Unit,
    onGoToScan: () -> Unit,
    isSignedIn: Boolean = true,
    onSignInClick: () -> Unit = {},
    budgetIdr: Double = 0.0,
    onUpdateBudget: ((Double) -> Unit)? = null,
    onUpdateQuantity: ((String, Int) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val colors = RakLensThemeTokens.colors
    var pendingDeleteFav by remember { mutableStateOf<FavoriteProductEntity?>(null) }
    var showClearPurchasedDialog by remember { mutableStateOf(false) }
    var showBudgetDialog by remember { mutableStateOf(false) }
    var categoryFilter by remember { mutableStateOf("ALL") }

    val loadedFavs = (state as? CloudUiState.Success)?.data
    if (!isSignedIn && loadedFavs.isNullOrEmpty()) {
        CloudGuestBox(
            icon = Icons.Filled.BookmarkBorder,
            title = "Daftar Belanja Lokal & Cloud",
            description = "Kamu sedang di Mode Tamu. Simpan produk favorit langsung ke daftar belanja lokal di HP ini, atau masuk Google untuk sinkronisasi cloud.",
            onSignInClick = onSignInClick,
            onGoToScan = onGoToScan,
            testTag = "favorites_guest_state",
            modifier = modifier
        )
        return
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        when (state) {
            is CloudUiState.Loading -> {
                CloudLoadingBox(label = "Memuat daftar belanja favorit...")
            }
            is CloudUiState.Error -> {
                CloudErrorBox(message = state.message, onRetry = onRetry)
            }
            is CloudUiState.Success -> {
                val items = state.data
                if (items.isEmpty()) {
                    CloudEmptyBox(
                        icon = Icons.Filled.BookmarkBorder,
                        title = "Daftar Belanja Favorit Kosong",
                        description = "Ketuk ikon simpan di kartu produk hasil scan untuk memasukkannya ke daftar belanja cloud yang bisa kamu centang saat di minimarket.",
                        actionLabel = "Scan Rak Sekarang",
                        onAction = onGoToScan,
                        testTag = "favorites_empty_state"
                    )
                } else {
                    val remainingItems = items.filter { !it.purchased }
                    val remainingTotal = remainingItems.sumOf { it.priceIdr * it.quantity.coerceAtLeast(1) }
                    val grandTotal = items.sumOf { it.priceIdr * it.quantity.coerceAtLeast(1) }
                    val purchasedCount = items.count { it.purchased }
                    val visibleItems = when (categoryFilter) {
                        "FOOD" -> items.filter { !it.isNonFood() }
                        "NON_FOOD" -> items.filter { it.isNonFood() }
                        else -> items
                    }

                    LazyColumn(
                        modifier = Modifier
                            .widthIn(max = 720.dp)
                            .fillMaxSize()
                            .testTag("favorites_list"),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        item(key = "favorites_summary") {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = colors.surfaceCard,
                                border = BorderStroke(1.dp, colors.borderHairline),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(
                                            modifier = Modifier.weight(1f).padding(end = 10.dp),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.ShoppingBag,
                                                    contentDescription = null,
                                                    tint = colors.cobaltAccent,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Text(
                                                    text = "Checklist Belanja (${items.size})",
                                                    style = MaterialTheme.typography.titleMedium,
                                                    color = colors.inkPrimary
                                                )
                                            }
                                            Text(
                                                text = "$purchasedCount sudah dibeli • ${remainingItems.size} belum dibeli" +
                                                    if (!isSignedIn) " • Lokal" else "",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = colors.inkSecondary
                                            )
                                        }

                                        Column(horizontalAlignment = Alignment.End) {
                                            Text(
                                                text = "Sisa Estimasi",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = colors.inkMuted
                                            )
                                            Text(
                                                text = ShelfMathEngine.formatIdr(remainingTotal),
                                                style = TabularDisplayStyle,
                                                color = colors.cobaltText
                                            )
                                        }
                                    }

                                    // Target Budget Bar
                                    if (onUpdateBudget != null) {
                                        HorizontalDivider(color = colors.borderHairline)
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 14.dp, vertical = 10.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = if (budgetIdr > 0.0) {
                                                        "Target Budget: ${ShelfMathEngine.formatIdr(budgetIdr)}"
                                                    } else {
                                                        "Target Budget belum diatur"
                                                    },
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = colors.inkPrimary
                                                )
                                                TextButton(
                                                    onClick = { showBudgetDialog = true },
                                                    modifier = Modifier.testTag("set_budget_button")
                                                ) {
                                                    Text(if (budgetIdr > 0.0) "Ubah" else "Atur Budget", color = colors.cobaltText)
                                                }
                                            }
                                            if (budgetIdr > 0.0) {
                                                val isOverBudget = grandTotal > budgetIdr
                                                val diff = kotlin.math.abs(budgetIdr - grandTotal)
                                                val progress = (grandTotal / budgetIdr).toFloat().coerceIn(0f, 1f)
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(8.dp)
                                                        .clip(RoundedCornerShape(999.dp))
                                                        .background(colors.surfaceMuted)
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxWidth(progress)
                                                            .fillMaxHeight()
                                                            .clip(RoundedCornerShape(999.dp))
                                                            .background(if (isOverBudget) colors.redAccent else colors.emeraldAccent)
                                                    )
                                                }
                                                Text(
                                                    text = if (isOverBudget) {
                                                        "Melebihi budget sebesar ${ShelfMathEngine.formatIdr(diff)} (Total daftar: ${ShelfMathEngine.formatIdr(grandTotal)})"
                                                    } else {
                                                        "Sisa budget: ${ShelfMathEngine.formatIdr(diff)}"
                                                    },
                                                    style = TabularSmallStyle,
                                                    color = if (isOverBudget) colors.redText else colors.emeraldText
                                                )
                                            }
                                        }
                                    }

                                    if (purchasedCount > 0) {
                                        HorizontalDivider(color = colors.borderHairline)
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 6.dp),
                                            horizontalArrangement = Arrangement.End
                                        ) {
                                            TextButton(
                                                onClick = { showClearPurchasedDialog = true },
                                                modifier = Modifier.testTag("clear_purchased_button")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.DeleteSweep,
                                                    contentDescription = null,
                                                    tint = colors.redText,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(modifier = Modifier.size(6.dp))
                                                Text(
                                                    text = "Hapus $purchasedCount yang Sudah Dibeli",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = colors.redText
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        item(key = "favorites_category_filter") {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                FilterChip(
                                    selected = categoryFilter == "ALL",
                                    onClick = { categoryFilter = "ALL" },
                                    label = { Text("Semua (${items.size})") }
                                )
                                FilterChip(
                                    selected = categoryFilter == "FOOD",
                                    onClick = { categoryFilter = "FOOD" },
                                    label = { Text("Makanan & Minuman (${items.count { !it.isNonFood() }})") }
                                )
                                FilterChip(
                                    selected = categoryFilter == "NON_FOOD",
                                    onClick = { categoryFilter = "NON_FOOD" },
                                    label = { Text("Non-Makanan (${items.count { it.isNonFood() }})") }
                                )
                            }
                        }

                        if (visibleItems.isEmpty()) {
                            item(key = "favorites_filter_empty") {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = colors.surfaceMuted,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Belum ada produk pada kategori ini.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.inkSecondary
                                        )
                                        TextButton(onClick = { categoryFilter = "ALL" }) {
                                            Text("Tampilkan Semua", color = colors.cobaltText)
                                        }
                                    }
                                }
                            }
                        } else {
                            items(
                                items = visibleItems,
                                key = { it.id }
                            ) { fav ->
                                FavoriteChecklistCard(
                                    item = fav,
                                    onTogglePurchased = {
                                        onTogglePurchased(fav.id, !fav.purchased)
                                    },
                                    onUpdateQuantity = onUpdateQuantity?.let { cb -> { qty -> cb(fav.id, qty) } },
                                    onDelete = { pendingDeleteFav = fav }
                                )
                            }
                        }

                        item(key = "favorites_spacer") {
                            Spacer(modifier = Modifier.height(12.dp))
                        }
                    }
                }
            }
        }
    }

    val favToDelete = pendingDeleteFav
    if (favToDelete != null) {
        ConfirmDeleteDialog(
            title = "Hapus dari Favorit?",
            message = "\"${favToDelete.productName}\" akan dihapus dari daftar belanja favorit kamu.",
            confirmLabel = "Hapus",
            onDismiss = { pendingDeleteFav = null },
            onConfirm = {
                onDeleteFavorite(favToDelete.id)
                pendingDeleteFav = null
            }
        )
    }

    if (showClearPurchasedDialog) {
        val count = (state as? CloudUiState.Success)?.data?.count { it.purchased } ?: 0
        ConfirmDeleteDialog(
            title = "Bersihkan Item Sudah Dibeli?",
            message = "$count produk yang sudah dicentang akan dihapus dari daftar belanja kamu.",
            confirmLabel = "Bersihkan",
            onDismiss = { showClearPurchasedDialog = false },
            onConfirm = {
                onClearPurchased()
                showClearPurchasedDialog = false
            }
        )
    }

    if (showBudgetDialog && onUpdateBudget != null) {
        var budgetInput by remember { mutableStateOf(if (budgetIdr > 0.0) budgetIdr.toInt().toString() else "") }
        AlertDialog(
            onDismissRequest = { showBudgetDialog = false },
            title = { Text("Atur Target Budget Belanja") },
            text = {
                OutlinedTextField(
                    value = budgetInput,
                    onValueChange = { budgetInput = it.filter(Char::isDigit).take(9) },
                    label = { Text("Budget maksimal (Rp), 0 untuk hapus") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth().testTag("budget_amount_input")
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onUpdateBudget(budgetInput.toDoubleOrNull() ?: 0.0)
                        showBudgetDialog = false
                    },
                    modifier = Modifier.testTag("confirm_budget_button")
                ) { Text("Simpan") }
            },
            dismissButton = {
                TextButton(onClick = { showBudgetDialog = false }) { Text("Batal") }
            }
        )
    }
}

@Composable
private fun FavoriteChecklistCard(
    item: FavoriteProductEntity,
    onTogglePurchased: () -> Unit,
    onUpdateQuantity: ((Int) -> Unit)? = null,
    onDelete: () -> Unit
) {
    val colors = RakLensThemeTokens.colors
    val borderColor = if (item.purchased) colors.emeraldAccent.copy(alpha = 0.5f) else colors.borderHairline
    val bgColor = if (item.purchased) colors.emeraldBg.copy(alpha = 0.45f) else colors.surfaceCard

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onTogglePurchased)
            .testTag("favorite_card_${item.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconButton(
                onClick = onTogglePurchased,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("toggle_favorite_${item.id}")
            ) {
                Icon(
                    imageVector = if (item.purchased) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank,
                    contentDescription = if (item.purchased) "Tandai belum dibeli" else "Tandai sudah dibeli",
                    tint = if (item.purchased) colors.emeraldText else colors.inkSecondary
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = item.productName,
                    style = MaterialTheme.typography.titleMedium.copy(
                        textDecoration = if (item.purchased) TextDecoration.LineThrough else TextDecoration.None
                    ),
                    color = if (item.purchased) colors.inkSecondary else colors.inkPrimary
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val qty = item.quantity.coerceAtLeast(1)
                    Text(
                        text = if (qty > 1) {
                            "${ShelfMathEngine.formatIdr(item.priceIdr * qty)} (${qty}x)"
                        } else {
                            ShelfMathEngine.formatIdr(item.priceIdr)
                        },
                        style = TabularMetricStyle,
                        color = colors.inkPrimary
                    )
                    Text(
                        text = "• ${ShelfMathEngine.formatNetContent(item.netContentValue, item.netContentUnit)} (${
                            ShelfMathEngine.formatIdr(item.pricePer100Unit)
                        }${ShelfMathEngine.unitPriceShortSuffix(item.netContentUnit)})",
                        style = TabularSmallStyle,
                        color = colors.emeraldText
                    )
                }

                if (onUpdateQuantity != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val qty = item.quantity.coerceAtLeast(1)
                        Surface(
                            onClick = { if (qty > 1) onUpdateQuantity(qty - 1) },
                            shape = RoundedCornerShape(6.dp),
                            color = colors.surfaceMuted,
                            modifier = Modifier.size(32.dp).testTag("qty_dec_${item.id}")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Filled.Remove, contentDescription = "Kurangi jumlah", tint = colors.inkPrimary, modifier = Modifier.size(14.dp))
                            }
                        }
                        Text(
                            text = "${qty}x",
                            style = TabularSmallStyle.copy(fontWeight = FontWeight.Bold),
                            color = colors.inkPrimary,
                            modifier = Modifier.padding(horizontal = 6.dp)
                        )
                        Surface(
                            onClick = { onUpdateQuantity((qty + 1).coerceAtMost(99)) },
                            shape = RoundedCornerShape(6.dp),
                            color = colors.surfaceMuted,
                            modifier = Modifier.size(32.dp).testTag("qty_inc_${item.id}")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Filled.Add, contentDescription = "Tambah jumlah", tint = colors.inkPrimary, modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                }

                Text(
                    text = if (item.isNonFood()) {
                        "Non-Makanan • Komposisi gizi tidak berlaku"
                    } else {
                        "Gula ${ShelfMathEngine.formatDecimal(item.sugarGPerPack)}g • Protein ${
                            ShelfMathEngine.formatDecimal(item.proteinGPerPack)
                        }g • ${item.caloriesKcalPerPack.toInt()} kkal"
                    },
                    style = TabularSmallStyle,
                    color = colors.inkMuted
                )

                if (item.note.isNotBlank()) {
                    Text(
                        text = item.note,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.inkSecondary
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (item.purchased) {
                        SmallTagPill(
                            text = "SUDAH DIBELI",
                            bg = colors.emeraldBg,
                            textColor = colors.emeraldText,
                            border = colors.emeraldAccent.copy(alpha = 0.45f)
                        )
                    }
                    if (item.priceEstimated) {
                        SmallTagPill(
                            text = "Estimasi harga",
                            bg = colors.surfaceMuted,
                            textColor = colors.inkSecondary,
                            border = colors.borderHairline
                        )
                    }
                }
            }

            IconButton(
                onClick = onDelete,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("delete_favorite_${item.id}")
            ) {
                Icon(
                    imageVector = Icons.Filled.DeleteOutline,
                    contentDescription = "Hapus ${item.productName}",
                    tint = colors.inkSecondary
                )
            }
        }
    }
}

@Composable
private fun ConfirmDeleteDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val colors = RakLensThemeTokens.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceCard,
        titleContentColor = colors.inkPrimary,
        textContentColor = colors.inkSecondary,
        title = {
            Text(text = title, style = MaterialTheme.typography.titleLarge)
        },
        text = {
            Text(text = message, style = MaterialTheme.typography.bodyMedium)
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal", color = colors.inkSecondary)
            }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                modifier = Modifier.testTag("confirm_delete_button")
            ) {
                Text(confirmLabel, color = colors.redText, fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
private fun SmallTagPill(
    text: String,
    bg: Color,
    textColor: Color,
    border: Color
) {
    Surface(
        color = bg,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, border)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = textColor,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun CloudLoadingBox(label: String) {
    val colors = RakLensThemeTokens.colors
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        CircularProgressIndicator(color = colors.cobaltAccent)
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.inkSecondary
        )
    }
}

@Composable
private fun CloudErrorBox(
    message: String,
    onRetry: () -> Unit
) {
    val colors = RakLensThemeTokens.colors
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = colors.redBg,
            border = BorderStroke(1.dp, colors.redAccent.copy(alpha = 0.45f)),
            modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Filled.CloudOff,
                        contentDescription = null,
                        tint = colors.redText
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Gangguan Sinkronisasi Cloud",
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.redText
                        )
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.redText
                        )
                    }
                }
                OutlinedButton(
                    onClick = onRetry,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, colors.redAccent.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .testTag("cloud_retry_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = null,
                        tint = colors.redText,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.size(6.dp))
                    Text(
                        text = "Coba Muat Ulang",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.redText
                    )
                }
            }
        }
    }
}

@Composable
private fun CloudEmptyBox(
    icon: ImageVector,
    title: String,
    description: String,
    actionLabel: String,
    onAction: () -> Unit,
    testTag: String
) {
    val colors = RakLensThemeTokens.colors
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = colors.surfaceCard,
            border = BorderStroke(1.dp, colors.borderHairline),
            modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    color = colors.surfaceSubtle,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, colors.borderHairline),
                    modifier = Modifier.size(52.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = colors.inkSecondary,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.inkPrimary
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkSecondary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Button(
                    onClick = onAction,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.ctaContainer,
                        contentColor = colors.ctaContent
                    ),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.CenterFocusStrong,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(text = actionLabel, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun CloudGuestBox(
    icon: ImageVector,
    title: String,
    description: String,
    onSignInClick: () -> Unit,
    onGoToScan: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val colors = RakLensThemeTokens.colors
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(20.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = colors.surfaceCard,
            border = BorderStroke(1.dp, colors.borderHairline),
            modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    color = colors.surfaceSubtle,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, colors.borderHairline),
                    modifier = Modifier.size(52.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = colors.inkSecondary,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.inkPrimary
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkSecondary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Button(
                    onClick = onSignInClick,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.ctaContainer,
                        contentColor = colors.ctaContent
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("${testTag}_sign_in_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Login,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(text = "Masuk dengan Google", style = MaterialTheme.typography.labelLarge)
                }
                OutlinedButton(
                    onClick = onGoToScan,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, colors.borderHairline),
                    modifier = Modifier.fillMaxWidth().height(46.dp)
                ) {
                    Text(
                        text = "Kembali ke Scan Rak",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.inkPrimary
                    )
                }
            }
        }
    }
}
