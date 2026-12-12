package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.ShelfMathEngine
import com.example.model.FavoriteProductEntity
import com.example.model.ScanHistoryEntity
import com.example.ui.CloudUiState
import com.example.ui.theme.BorderHairline
import com.example.ui.theme.Cobalt50
import com.example.ui.theme.Cobalt600
import com.example.ui.theme.Cobalt700
import com.example.ui.theme.Emerald50
import com.example.ui.theme.Emerald500
import com.example.ui.theme.Emerald700
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.Red50
import com.example.ui.theme.Red500
import com.example.ui.theme.Red700
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceMuted
import com.example.ui.theme.SurfaceSubtle
import com.example.ui.theme.TabularDisplayStyle
import com.example.ui.theme.TabularMetricStyle
import com.example.ui.theme.TabularSmallStyle
import com.google.firebase.Timestamp
import java.text.SimpleDateFormat
import java.util.Locale

private val idDateFormat by lazy {
    SimpleDateFormat("dd MMM yyyy • HH:mm", Locale("id", "ID"))
}

private fun formatTimestampId(timestamp: Timestamp?): String {
    val date = timestamp?.toDate() ?: return "Baru saja disinkronkan"
    return idDateFormat.format(date)
}

@Composable
fun HistoryTabScreen(
    state: CloudUiState<List<ScanHistoryEntity>>,
    onDeleteHistory: (String) -> Unit,
    onGoToScan: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        when (state) {
            is CloudUiState.Loading -> {
                CloudLoadingBox(label = "Memuat riwayat scan dari cloud...")
            }
            is CloudUiState.Error -> {
                CloudErrorBox(message = state.message)
            }
            is CloudUiState.Success -> {
                val items = state.data
                if (items.isEmpty()) {
                    CloudEmptyBox(
                        icon = Icons.Filled.History,
                        title = "Belum Ada Riwayat Scan",
                        description = "Setelah memindai rak minimarket, ketuk tombol \"Simpan ke Riwayat\" untuk menyimpan hasil perbandingan ke akun Google Anda.",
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
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = "Riwayat Scan Rak (${items.size})",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = InkPrimary
                                    )
                                    Text(
                                        text = "Tersinkronisasi otomatis ke akun Google Anda",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = InkSecondary
                                    )
                                }
                            }
                        }

                        items(
                            items = items,
                            key = { it.id }
                        ) { entry ->
                            ScanHistoryCard(
                                entry = entry,
                                onDelete = { onDeleteHistory(entry.id) }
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
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScanHistoryCard(
    entry: ScanHistoryEntity,
    onDelete: () -> Unit
) {
    var expanded by remember(entry.id) { mutableStateOf(false) }
    val goal = entry.safeGoal()

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = SurfaceCard,
        border = BorderStroke(1.dp, BorderHairline),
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
                            color = Cobalt50,
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, Cobalt600.copy(alpha = 0.3f))
                        ) {
                            Text(
                                text = goal.title.uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = Cobalt700,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                        Text(
                            text = formatTimestampId(entry.createdAt),
                            style = MaterialTheme.typography.bodySmall,
                            color = InkMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Text(
                        text = entry.winnerName,
                        style = MaterialTheme.typography.titleMedium,
                        color = InkPrimary
                    )

                    Text(
                        text = "Pemenang: ${ShelfMathEngine.formatIdr(entry.winnerPricePer100)} / 100${entry.winnerUnit} • ${entry.itemCount} produk",
                        style = TabularSmallStyle,
                        color = Emerald700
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
                        tint = InkSecondary
                    )
                }
            }

            if (entry.heroSavingsBadge.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    color = Emerald50,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, Emerald500.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = entry.heroSavingsBadge,
                        style = MaterialTheme.typography.labelMedium,
                        color = Emerald700,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            if (entry.shelfSummary.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = entry.shelfSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = InkSecondary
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
                            bg = Red50,
                            textColor = Red700,
                            border = Red500.copy(alpha = 0.4f)
                        )
                    }
                    if (entry.highSugarCount > 0) {
                        SmallTagPill(
                            text = "${entry.highSugarCount} Gula Tinggi",
                            bg = Red50,
                            textColor = Red700,
                            border = Red500.copy(alpha = 0.4f)
                        )
                    }
                }
            }

            if (entry.summaryItems.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    color = SurfaceSubtle,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, BorderHairline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { expanded = !expanded }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (expanded) "Tutup rincian ${entry.summaryItems.size} produk"
                            else "Lihat rincian ${entry.summaryItems.size} produk",
                            style = MaterialTheme.typography.labelMedium,
                            color = InkPrimary
                        )
                        Icon(
                            imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = null,
                            tint = InkSecondary,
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
                                color = SurfaceSubtle,
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, BorderHairline),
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
                                            color = InkPrimary,
                                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                                        )
                                        Text(
                                            text = "${ShelfMathEngine.formatIdr(item.pricePer100Unit)}/100${item.netContentUnit}",
                                            style = TabularSmallStyle.copy(fontWeight = FontWeight.Bold),
                                            color = if (index == 0) Emerald700 else InkPrimary
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "${ShelfMathEngine.formatIdr(item.priceIdr)} • ${
                                            ShelfMathEngine.formatNetContent(item.netContentValue, item.netContentUnit)
                                        } • Gula ${ShelfMathEngine.formatDecimal(item.sugarGPerPack)}g • Prot ${
                                            ShelfMathEngine.formatDecimal(item.proteinGPerPack)
                                        }g • ${item.caloriesKcalPerPack.toInt()} kkal",
                                        style = TabularSmallStyle,
                                        color = InkSecondary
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

@Composable
fun FavoritesTabScreen(
    state: CloudUiState<List<FavoriteProductEntity>>,
    onTogglePurchased: (String, Boolean) -> Unit,
    onDeleteFavorite: (String) -> Unit,
    onGoToScan: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        when (state) {
            is CloudUiState.Loading -> {
                CloudLoadingBox(label = "Memuat daftar belanja favorit...")
            }
            is CloudUiState.Error -> {
                CloudErrorBox(message = state.message)
            }
            is CloudUiState.Success -> {
                val items = state.data
                if (items.isEmpty()) {
                    CloudEmptyBox(
                        icon = Icons.Filled.BookmarkBorder,
                        title = "Daftar Belanja Favorit Kosong",
                        description = "Ketuk ikon simpan di kartu produk hasil scan untuk memasukkannya ke daftar belanja cloud yang dapat diceklis saat di minimarket.",
                        actionLabel = "Scan Rak Sekarang",
                        onAction = onGoToScan,
                        testTag = "favorites_empty_state"
                    )
                } else {
                    val remainingItems = items.filter { !it.purchased }
                    val remainingTotal = remainingItems.sumOf { it.priceIdr }
                    val purchasedCount = items.count { it.purchased }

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
                                color = SurfaceCard,
                                border = BorderStroke(1.dp, BorderHairline),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.ShoppingBag,
                                                contentDescription = null,
                                                tint = Cobalt600,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Text(
                                                text = "Checklist Belanja (${items.size})",
                                                style = MaterialTheme.typography.titleMedium,
                                                color = InkPrimary
                                            )
                                        }
                                        Text(
                                            text = "$purchasedCount sudah dibeli • ${remainingItems.size} belum dibeli",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = InkSecondary
                                        )
                                    }

                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = "Sisa Estimasi",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = InkMuted
                                        )
                                        Text(
                                            text = ShelfMathEngine.formatIdr(remainingTotal),
                                            style = TabularDisplayStyle,
                                            color = Cobalt700
                                        )
                                    }
                                }
                            }
                        }

                        items(
                            items = items,
                            key = { it.id }
                        ) { fav ->
                            FavoriteChecklistCard(
                                item = fav,
                                onTogglePurchased = {
                                    onTogglePurchased(fav.id, !fav.purchased)
                                },
                                onDelete = { onDeleteFavorite(fav.id) }
                            )
                        }

                        item(key = "favorites_spacer") {
                            Spacer(modifier = Modifier.height(12.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FavoriteChecklistCard(
    item: FavoriteProductEntity,
    onTogglePurchased: () -> Unit,
    onDelete: () -> Unit
) {
    val borderColor = if (item.purchased) Emerald500.copy(alpha = 0.45f) else BorderHairline
    val bgColor = if (item.purchased) Emerald50.copy(alpha = 0.4f) else SurfaceCard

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
                    tint = if (item.purchased) Emerald700 else InkSecondary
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
                    color = if (item.purchased) InkSecondary else InkPrimary
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = ShelfMathEngine.formatIdr(item.priceIdr),
                        style = TabularMetricStyle,
                        color = InkPrimary
                    )
                    Text(
                        text = "• ${ShelfMathEngine.formatNetContent(item.netContentValue, item.netContentUnit)} (${
                            ShelfMathEngine.formatIdr(item.pricePer100Unit)
                        }/100${item.netContentUnit})",
                        style = TabularSmallStyle,
                        color = Emerald700
                    )
                }

                Text(
                    text = "Gula ${ShelfMathEngine.formatDecimal(item.sugarGPerPack)}g • Protein ${
                        ShelfMathEngine.formatDecimal(item.proteinGPerPack)
                    }g • ${item.caloriesKcalPerPack.toInt()} kkal",
                    style = TabularSmallStyle,
                    color = InkMuted
                )

                if (item.note.isNotBlank()) {
                    Text(
                        text = item.note,
                        style = MaterialTheme.typography.bodySmall,
                        color = InkSecondary
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (item.purchased) {
                        SmallTagPill(
                            text = "SUDAH DIBELI",
                            bg = Emerald50,
                            textColor = Emerald700,
                            border = Emerald500.copy(alpha = 0.4f)
                        )
                    }
                    if (item.priceEstimated) {
                        SmallTagPill(
                            text = "Estimasi harga",
                            bg = SurfaceMuted,
                            textColor = InkSecondary,
                            border = BorderHairline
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
                    tint = InkSecondary
                )
            }
        }
    }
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
        shape = RoundedCornerShape(999.dp),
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
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        CircularProgressIndicator(color = Cobalt600)
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = InkSecondary
        )
    }
}

@Composable
private fun CloudErrorBox(message: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = Red50,
            border = BorderStroke(1.dp, Red500.copy(alpha = 0.45f)),
            modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    imageVector = Icons.Filled.CloudOff,
                    contentDescription = null,
                    tint = Red700
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Gangguan Sinkronisasi Cloud",
                        style = MaterialTheme.typography.titleSmall,
                        color = Red700
                    )
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = Red700
                    )
                }
            }
        }
    }
}

@Composable
private fun CloudEmptyBox(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    description: String,
    actionLabel: String,
    onAction: () -> Unit,
    testTag: String
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = SurfaceCard,
            border = BorderStroke(1.dp, BorderHairline),
            modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    color = SurfaceSubtle,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, BorderHairline),
                    modifier = Modifier.size(52.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = InkSecondary,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = InkPrimary
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = InkSecondary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Button(
                    onClick = onAction,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = InkPrimary,
                        contentColor = Color.White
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
