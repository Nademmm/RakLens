package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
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
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.ShelfMathEngine
import com.example.model.AppLanguage
import com.example.model.DietPreferences
import com.example.model.FavoriteProductEntity
import com.example.model.NetUnit
import com.example.model.ProductCategory
import com.example.model.RankedProduct
import com.example.model.RawShelfProduct
import com.example.model.ScanHistoryEntity
import com.example.model.ShelfAnalysisResult
import com.example.ui.CloudUiState
import com.example.ui.i18n.AppStrings
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.tr
import com.example.ui.theme.RakLensRadii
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

private val enDateFormat = ThreadLocal.withInitial {
    SimpleDateFormat("dd MMM yyyy • HH:mm", Locale.US)
}

private fun formatTimestampId(timestamp: Timestamp?, lang: AppLanguage = AppLanguage.ID): String {
    val date = timestamp?.toDate() ?: return if (lang == AppLanguage.EN) "Just synced" else "Baru saja disinkronkan"
    return if (lang == AppLanguage.EN) enDateFormat.get()!!.format(date) else idDateFormat.get()!!.format(date)
}

private fun localizeSavingsBadge(raw: String, lang: AppLanguage): String {
    if (lang != AppLanguage.EN || raw.isBlank()) return raw
    return raw
        .replace(Regex("""(\d+),(\d+)"""), "$1.$2")
        .replace(Regex("""lebih sedikit gula per (\S+) \((\d+)% lebih rendah\)""", RegexOption.IGNORE_CASE), "less sugar per $1 ($2% lower)")
        .replace(Regex("""lebih sedikit gula (\S+) \((\d+)% lebih rendah\)""", RegexOption.IGNORE_CASE), "less sugar $1 ($2% lower)")
        .replace(Regex("""^Hemat\s+""", RegexOption.IGNORE_CASE), "Save ")
        .replace("lebih murah dari opsi termahal", "cheaper than priciest option")
        .replace("lebih murah dari rata-rata rak", "cheaper than shelf average")
        .replace("lebih murah", "cheaper")
        .replace("lebih rendah", "lower")
        .replace("lebih banyak protein per Rp 10.000", "more protein per Rp 10k")
        .replace("Harga unit terbaik:", "Best unit price:")
        .replace("Kadar gula terendah:", "Lowest sugar:")
}

enum class FavoriteSortMode(val label: String) {
    DEFAULT("Terbaru"),
    PALING_HEMAT("Paling Hemat"),
    RENDAH_GULA("Rendah Gula"),
    TINGGI_PROTEIN("Tinggi Protein"),
    TERMURAH("Harga Termurah")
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
    dietPreferences: DietPreferences = DietPreferences(),
    favoriteNames: Set<String> = emptySet(),
    onToggleFavorite: ((RankedProduct) -> Unit)? = null,
    onUpdateHistory: ((ScanHistoryEntity, ShelfAnalysisResult) -> Unit)? = null,
    onLogConsumed: ((RawShelfProduct) -> Unit)? = null,
    onShareAnalysis: ((ShelfAnalysisResult) -> Unit)? = null,
    onLogEvent: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val colors = RakLensThemeTokens.colors
    val isEn = LocalAppLanguage.current == AppLanguage.EN
    var pendingDeleteEntry by remember { mutableStateOf<ScanHistoryEntity?>(null) }
    var selectedHistoryId by remember { mutableStateOf<String?>(null) }

    val loadedItems = (state as? CloudUiState.Success)?.data
    val selectedEntry = remember(loadedItems, selectedHistoryId) {
        selectedHistoryId?.let { id -> loadedItems?.firstOrNull { it.id == id } }
    }

    BackHandler(enabled = selectedEntry != null) {
        selectedHistoryId = null
    }

    if (!isSignedIn && loadedItems.isNullOrEmpty()) {
        CloudGuestBox(
            icon = Icons.Filled.History,
            title = tr("Scan History", "Riwayat Scan"),
            description = tr(
                "Every shelf scan is saved locally on this phone, or sign in with Google to sync to the cloud.",
                "Setiap hasil scan rak otomatis tersimpan di HP ini, atau masuk Google untuk sinkronisasi cloud."
            ),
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
                CloudLoadingBox(label = tr("Loading scan history...", "Memuat riwayat scan dari cloud..."))
            }
            is CloudUiState.Error -> {
                CloudErrorBox(message = state.message, onRetry = onRetry)
            }
            is CloudUiState.Success -> {
                AnimatedContent(
                    targetState = selectedEntry,
                    transitionSpec = {
                        fadeIn(tween(180)) togetherWith fadeOut(tween(140))
                    },
                    label = "history_list_or_detail"
                ) { activeEntry ->
                    if (activeEntry != null) {
                        HistoryDetailView(
                            entry = activeEntry,
                            timestampLabel = formatTimestampId(activeEntry.createdAt),
                            dietPreferences = dietPreferences,
                            favoriteNames = favoriteNames,
                            onBack = { selectedHistoryId = null },
                            onDeleteEntry = { pendingDeleteEntry = activeEntry },
                            onToggleFavorite = onToggleFavorite,
                            onPersistUpdatedHistory = onUpdateHistory,
                            onLogConsumed = onLogConsumed,
                            onShareAnalysis = onShareAnalysis,
                            onLogEvent = onLogEvent
                        )
                    } else {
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
                                title = tr("No Scan History Yet", "Belum Ada Riwayat"),
                                description = tr(
                                    "Every completed shelf scan is automatically recorded here.",
                                    "Setiap hasil scan rak otomatis tercatat dan tampil di sini."
                                ),
                                actionLabel = tr("Scan Shelf", "Scan Rak"),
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
                                                    text = if (isEn) "Shelf Scan History (${visibleHistory.size})" else "Riwayat Scan Rak (${visibleHistory.size})",
                                                    style = MaterialTheme.typography.titleMedium,
                                                    color = colors.inkPrimary
                                                )
                                                Text(
                                                    text = if (isSignedIn) {
                                                        tr("Tap a card to switch goals, inspect nutrition & edit", "Ketuk kartu untuk ganti tujuan, detail gizi & edit")
                                                    } else {
                                                        tr("Saved locally • Tap a card to re-check", "Tersimpan lokal • Ketuk kartu untuk cek ulang")
                                                    },
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = colors.inkSecondary
                                                )
                                            }
                                            if (onOpenPriceHistory != null) {
                                                OutlinedButton(
                                                    onClick = onOpenPriceHistory,
                                                    shape = RakLensRadii.Pill,
                                                    border = BorderStroke(1.dp, colors.brandGreen.copy(alpha = 0.45f)),
                                                    colors = ButtonDefaults.outlinedButtonColors(
                                                        containerColor = colors.emeraldBg,
                                                        contentColor = colors.emeraldText
                                                    ),
                                                    modifier = Modifier
                                                        .height(44.dp)
                                                        .testTag("open_price_history_button")
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.AutoMirrored.Filled.TrendingDown,
                                                        contentDescription = null,
                                                        tint = colors.emeraldText,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Spacer(modifier = Modifier.size(4.dp))
                                                    Text(tr("Price Log", "Harga Toko"), style = MaterialTheme.typography.labelMedium, color = colors.emeraldText)
                                                }
                                            }
                                        }
                                        if (items.size >= 4) {
                                            OutlinedTextField(
                                                value = historyQuery,
                                                onValueChange = { historyQuery = it.take(60) },
                                                singleLine = true,
                                                shape = RakLensRadii.Pill,
                                                placeholder = {
                                                    Text(
                                                        text = tr("Search product or store name...", "Cari riwayat produk atau nama toko..."),
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = colors.inkSecondary
                                                    )
                                                },
                                                leadingIcon = {
                                                    Icon(
                                                        imageVector = Icons.Filled.Search,
                                                        contentDescription = tr("Search history", "Cari riwayat"),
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
                                        onOpen = {
                                            onLogEvent?.invoke("HISTORY_OPEN id=${entry.id} items=${entry.itemCount}")
                                            selectedHistoryId = entry.id
                                        },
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
        }
    }

    val entryToDelete = pendingDeleteEntry
    if (entryToDelete != null) {
        val targetStorage = if (isSignedIn) tr("from cloud", "dari cloud") else tr("from this device", "dari perangkat ini")
        ConfirmDeleteDialog(
            title = tr("Delete Scan History?", "Hapus Riwayat Scan?"),
            message = if (isEn) {
                "\"${entryToDelete.winnerName}\" (${entryToDelete.itemCount} items) will be permanently removed $targetStorage."
            } else {
                "Riwayat \"${entryToDelete.winnerName}\" (${entryToDelete.itemCount} produk) akan dihapus permanen $targetStorage."
            },
            confirmLabel = tr("Delete", "Hapus"),
            onDismiss = { pendingDeleteEntry = null },
            onConfirm = {
                if (selectedHistoryId == entryToDelete.id) {
                    selectedHistoryId = null
                }
                onDeleteHistory(entryToDelete.id)
                pendingDeleteEntry = null
            }
        )
    }
}

@Composable
private fun ScanHistoryCard(
    entry: ScanHistoryEntity,
    onOpen: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = RakLensThemeTokens.colors
    val haptics = LocalHapticFeedback.current
    val goal = entry.safeGoal()

    Surface(
        shape = RakLensRadii.Card,
        color = colors.surfaceCard,
        border = BorderStroke(1.dp, colors.borderHairline),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RakLensRadii.Card)
            .clickable {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onOpen()
            }
            .testTag("history_card_${entry.id}")
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Row(
                    modifier = Modifier.weight(1f).padding(end = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Surface(
                        shape = CircleShape,
                        color = colors.emeraldBg,
                        modifier = Modifier.size(42.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.History,
                                contentDescription = null,
                                tint = colors.emeraldText,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val lang = LocalAppLanguage.current
                        Surface(
                            color = colors.emeraldBg,
                            shape = RakLensRadii.Pill
                        ) {
                            Text(
                                text = AppStrings.goalTitle(goal, lang).uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.emeraldText,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                            )
                        }
                        Text(
                            text = formatTimestampId(entry.createdAt, lang),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.inkMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        Text(
                            text = entry.winnerName,
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.inkPrimary
                        )

                        Text(
                            text = "${ShelfMathEngine.formatIdr(entry.winnerPricePer100)}${ShelfMathEngine.unitPriceShortSuffix(entry.winnerUnit)} • ${entry.itemCount} ${tr("items", "produk")}" +
                                if (entry.storeName.isNotBlank()) " • ${entry.storeName}" else "",
                            style = TabularSmallStyle,
                            color = colors.emeraldText
                        )
                    }
                }

                IconButton(
                    onClick = onDelete,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("delete_history_${entry.id}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.DeleteOutline,
                        contentDescription = tr("Delete history ${entry.winnerName}", "Hapus riwayat ${entry.winnerName}"),
                        tint = colors.inkSecondary
                    )
                }
            }

            if (entry.heroSavingsBadge.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    color = colors.emeraldBg,
                    shape = RakLensRadii.Input,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = localizeSavingsBadge(entry.heroSavingsBadge, LocalAppLanguage.current),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.emeraldText,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Surface(
                color = colors.surfaceSubtle,
                shape = RakLensRadii.Pill,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = tr(
                            "Open results (${entry.summaryItems.size.coerceAtLeast(entry.itemCount)} items) • Switch goal & edit",
                            "Buka hasil (${entry.summaryItems.size.coerceAtLeast(entry.itemCount)} produk) • Ganti tujuan & edit"
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.inkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                        tint = colors.emeraldText,
                        modifier = Modifier.size(16.dp)
                    )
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
    onClearPurchased: () -> Unit,
    onRetry: () -> Unit,
    onGoToScan: () -> Unit,
    isSignedIn: Boolean = true,
    onSignInClick: () -> Unit = {},
    budgetIdr: Double = 0.0,
    onUpdateBudget: ((Double) -> Unit)? = null,
    onUpdateQuantity: ((String, Int) -> Unit)? = null,
    dietPreferences: DietPreferences = DietPreferences(),
    onUpdateFavorite: ((FavoriteProductEntity, String, Double, Double, NetUnit, ProductCategory, String, Int) -> Unit)? = null,
    onLogConsumed: ((RawShelfProduct) -> Unit)? = null,
    onShareFavorites: ((String) -> Unit)? = null,
    onLogEvent: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val colors = RakLensThemeTokens.colors
    val isEn = LocalAppLanguage.current == AppLanguage.EN
    var pendingDeleteFav by remember { mutableStateOf<FavoriteProductEntity?>(null) }
    var detailFavorite by remember { mutableStateOf<FavoriteProductEntity?>(null) }
    var editingFavorite by remember { mutableStateOf<FavoriteProductEntity?>(null) }
    var showClearPurchasedDialog by remember { mutableStateOf(false) }
    var showBudgetDialog by remember { mutableStateOf(false) }
    var categoryFilter by remember { mutableStateOf("ALL") }
    var sortMode by remember { mutableStateOf(FavoriteSortMode.DEFAULT) }
    var searchQuery by remember { mutableStateOf("") }

    val loadedFavs = (state as? CloudUiState.Success)?.data
    if (!isSignedIn && loadedFavs.isNullOrEmpty()) {
        CloudGuestBox(
            icon = Icons.Filled.BookmarkBorder,
            title = tr("Shopping List", "Daftar Belanja"),
            description = tr(
                "Save favorite products locally on this phone, or sign in with Google to sync.",
                "Simpan produk favorit di HP ini, atau masuk Google untuk sinkronisasi cloud."
            ),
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
                CloudLoadingBox(label = tr("Loading favorites...", "Memuat daftar belanja favorit..."))
            }
            is CloudUiState.Error -> {
                CloudErrorBox(message = state.message, onRetry = onRetry)
            }
            is CloudUiState.Success -> {
                val items = state.data
                if (items.isEmpty()) {
                    CloudEmptyBox(
                        icon = Icons.Filled.BookmarkBorder,
                        title = tr("Shopping List is Empty", "Daftar Belanja Kosong"),
                        description = tr(
                            "Tap the bookmark icon on any scanned product to build your shopping checklist.",
                            "Ketuk ikon simpan pada produk hasil scan untuk membuat checklist belanja."
                        ),
                        actionLabel = tr("Scan Shelf", "Scan Rak"),
                        onAction = onGoToScan,
                        testTag = "favorites_empty_state"
                    )
                } else {
                    val remainingItems = items.filter { !it.purchased }
                    val remainingTotal = remainingItems.sumOf { it.priceIdr * it.quantity.coerceAtLeast(1) }
                    val grandTotal = items.sumOf { it.priceIdr * it.quantity.coerceAtLeast(1) }
                    val purchasedCount = items.count { it.purchased }

                    val visibleItems = remember(items, categoryFilter, sortMode, searchQuery) {
                        val filtered = when (categoryFilter) {
                            "REMAINING" -> items.filter { !it.purchased }
                            "FOOD" -> items.filter { !it.isNonFood() }
                            "NON_FOOD" -> items.filter { it.isNonFood() }
                            else -> items
                        }
                        val q = searchQuery.trim().lowercase()
                        val searched = if (q.isBlank()) filtered else filtered.filter {
                            it.productName.lowercase().contains(q) || it.note.lowercase().contains(q)
                        }
                        when (sortMode) {
                            FavoriteSortMode.DEFAULT -> searched
                            FavoriteSortMode.PALING_HEMAT -> searched.sortedWith(
                                compareBy<FavoriteProductEntity> { it.purchased }
                                    .thenBy { if (it.pricePer100Unit > 0.0) it.pricePer100Unit else Double.MAX_VALUE }
                            )
                            FavoriteSortMode.RENDAH_GULA -> searched.sortedWith(
                                compareBy<FavoriteProductEntity> { it.purchased }
                                    .thenBy { it.isNonFood() }
                                    .thenBy { it.sugarGPerPack / it.netContentValue.coerceAtLeast(1.0) }
                            )
                            FavoriteSortMode.TINGGI_PROTEIN -> searched.sortedWith(
                                compareBy<FavoriteProductEntity> { it.purchased }
                                    .thenBy { it.isNonFood() }
                                    .thenByDescending { it.proteinGPerPack / (it.priceIdr.coerceAtLeast(100.0) / 10_000.0) }
                            )
                            FavoriteSortMode.TERMURAH -> searched.sortedWith(
                                compareBy<FavoriteProductEntity> { it.purchased }
                                    .thenBy { it.priceIdr }
                            )
                        }
                    }

                    LazyColumn(
                        modifier = Modifier
                            .widthIn(max = 720.dp)
                            .fillMaxSize()
                            .testTag("favorites_list"),
                        contentPadding = PaddingValues(top = 14.dp, bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        item(key = "favorites_summary") {
                            Surface(
                                shape = RakLensRadii.Card,
                                color = colors.surfaceCard,
                                border = BorderStroke(1.dp, colors.borderHairline),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp)
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(colors.headerRaised)
                                            .padding(16.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(
                                            modifier = Modifier.weight(1f).padding(end = 10.dp),
                                            verticalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.ShoppingBag,
                                                    contentDescription = null,
                                                    tint = colors.emeraldText,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Text(
                                                    text = if (isEn) "Shopping List (${items.size})" else "Checklist Belanja (${items.size})",
                                                    style = MaterialTheme.typography.titleMedium,
                                                    color = colors.onHeaderPrimary
                                                )
                                            }
                                            Text(
                                                text = if (isEn) {
                                                    "$purchasedCount bought • ${remainingItems.size} left" + if (!isSignedIn) " • Local" else ""
                                                } else {
                                                    "$purchasedCount sudah dibeli • ${remainingItems.size} belum dibeli" + if (!isSignedIn) " • Lokal" else ""
                                                },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = colors.onHeaderSecondary
                                            )
                                        }

                                        Column(horizontalAlignment = Alignment.End) {
                                            Text(
                                                text = tr("Remaining Est.", "Sisa Estimasi"),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = colors.onHeaderSecondary
                                            )
                                            Text(
                                                text = ShelfMathEngine.formatIdr(remainingTotal),
                                                style = TabularDisplayStyle,
                                                color = colors.emeraldText
                                            )
                                        }
                                    }

                                    // Target Budget Bar
                                    if (onUpdateBudget != null) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 10.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = if (budgetIdr > 0.0) {
                                                        tr("Budget: ${ShelfMathEngine.formatIdr(budgetIdr)}", "Target Budget: ${ShelfMathEngine.formatIdr(budgetIdr)}")
                                                    } else {
                                                        tr("No budget target set", "Target Budget belum diatur")
                                                    },
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = colors.inkPrimary
                                                )
                                                TextButton(
                                                    onClick = { showBudgetDialog = true },
                                                    shape = RakLensRadii.Pill,
                                                    modifier = Modifier.testTag("set_budget_button")
                                                ) {
                                                    Text(
                                                        if (budgetIdr > 0.0) tr("Edit", "Ubah") else tr("Set Budget", "Atur Budget"),
                                                        color = colors.emeraldText
                                                    )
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
                                                        tr(
                                                            "Over budget by ${ShelfMathEngine.formatIdr(diff)} (List total: ${ShelfMathEngine.formatIdr(grandTotal)})",
                                                            "Melebihi budget sebesar ${ShelfMathEngine.formatIdr(diff)} (Total daftar: ${ShelfMathEngine.formatIdr(grandTotal)})"
                                                        )
                                                    } else {
                                                        tr(
                                                            "Remaining budget: ${ShelfMathEngine.formatIdr(diff)}",
                                                            "Sisa budget: ${ShelfMathEngine.formatIdr(diff)}"
                                                        )
                                                    },
                                                    style = TabularSmallStyle,
                                                    color = if (isOverBudget) colors.redText else colors.emeraldText
                                                )
                                            }
                                        }
                                    }

                                    // Quick Share & Clear Purchased Action Bar
                                    if (onShareFavorites != null || purchasedCount > 0) {
                                        HorizontalDivider(color = colors.borderHairline)
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 4.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            if (onShareFavorites != null) {
                                                TextButton(
                                                    onClick = {
                                                        onLogEvent?.invoke("FAVORITES_SHARE count=${items.size}")
                                                        onShareFavorites(buildFavoritesShareText(items, budgetIdr))
                                                    },
                                                    modifier = Modifier.testTag("share_favorites_button")
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Filled.Share,
                                                        contentDescription = null,
                                                        tint = colors.emeraldText,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Spacer(modifier = Modifier.size(6.dp))
                                                    Text(
                                                        text = tr("Share List", "Bagikan Daftar"),
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = colors.emeraldText
                                                    )
                                                }
                                            } else {
                                                Spacer(modifier = Modifier.width(4.dp))
                                            }

                                            if (purchasedCount > 0) {
                                                TextButton(
                                                    onClick = { showClearPurchasedDialog = true },
                                                    modifier = Modifier.testTag("clear_purchased_button")
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Filled.DeleteSweep,
                                                        contentDescription = null,
                                                        tint = colors.redText,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Spacer(modifier = Modifier.size(6.dp))
                                                    Text(
                                                        text = if (isEn) "Clear $purchasedCount Bought" else "Hapus $purchasedCount Dibeli",
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = colors.redText
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (items.size >= 4) {
                            item(key = "favorites_search") {
                                OutlinedTextField(
                                    value = searchQuery,
                                    onValueChange = { searchQuery = it.take(60) },
                                    singleLine = true,
                                    shape = RakLensRadii.Pill,
                                    placeholder = {
                                        Text(
                                            text = tr("Search favorite product or note...", "Cari produk atau catatan favorit..."),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.inkSecondary
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Filled.Search,
                                            contentDescription = tr("Search favorites", "Cari favorit"),
                                            tint = colors.inkSecondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    },
                                    trailingIcon = if (searchQuery.isNotBlank()) {
                                        {
                                            IconButton(onClick = { searchQuery = "" }) {
                                                Icon(
                                                    imageVector = Icons.Filled.Close,
                                                    contentDescription = tr("Clear search", "Hapus pencarian"),
                                                    tint = colors.inkSecondary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    } else null,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp)
                                        .testTag("favorites_search_input")
                                )
                            }
                        }

                        // Edge-to-Edge Category Filter Strip
                        item(key = "favorites_category_filter") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Spacer(modifier = Modifier.width(8.dp))
                                FilterChip(
                                    selected = categoryFilter == "ALL",
                                    onClick = { categoryFilter = "ALL" },
                                    shape = RakLensRadii.Pill,
                                    label = { Text(if (isEn) "All (${items.size})" else "Semua (${items.size})") }
                                )
                                FilterChip(
                                    selected = categoryFilter == "REMAINING",
                                    onClick = { categoryFilter = "REMAINING" },
                                    shape = RakLensRadii.Pill,
                                    label = { Text(if (isEn) "To Buy (${remainingItems.size})" else "Belum Dibeli (${remainingItems.size})") }
                                )
                                FilterChip(
                                    selected = categoryFilter == "FOOD",
                                    onClick = { categoryFilter = "FOOD" },
                                    shape = RakLensRadii.Pill,
                                    label = { Text(if (isEn) "Food & Drinks (${items.count { !it.isNonFood() }})" else "Makanan & Minuman (${items.count { !it.isNonFood() }})") }
                                )
                                FilterChip(
                                    selected = categoryFilter == "NON_FOOD",
                                    onClick = { categoryFilter = "NON_FOOD" },
                                    shape = RakLensRadii.Pill,
                                    label = { Text(if (isEn) "Non-Food (${items.count { it.isNonFood() }})" else "Non-Makanan (${items.count { it.isNonFood() }})") }
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                            }
                        }

                        // Edge-to-Edge Sort Strip (Paling Hemat, Rendah Gula, Tinggi Protein, dll.)
                        item(key = "favorites_sort_strip") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = tr("Sort:", "Urutkan:"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.inkMuted
                                )
                                FavoriteSortMode.entries.forEach { mode ->
                                    val active = mode == sortMode
                                    val modeLabel = when (mode) {
                                        FavoriteSortMode.DEFAULT -> tr("Newest", "Terbaru")
                                        FavoriteSortMode.PALING_HEMAT -> tr("Best Value", "Paling Hemat")
                                        FavoriteSortMode.RENDAH_GULA -> tr("Low Sugar", "Rendah Gula")
                                        FavoriteSortMode.TINGGI_PROTEIN -> tr("High Protein", "Tinggi Protein")
                                        FavoriteSortMode.TERMURAH -> tr("Lowest Price", "Harga Termurah")
                                    }
                                    Surface(
                                        onClick = {
                                            if (sortMode != mode) {
                                                sortMode = mode
                                                onLogEvent?.invoke("FAVORITES_SORT mode=${mode.name}")
                                            }
                                        },
                                        shape = RakLensRadii.Pill,
                                        color = if (active) colors.emeraldBg else colors.surfaceCard,
                                        border = BorderStroke(
                                            1.dp,
                                            if (active) colors.emeraldAccent else colors.borderHairline
                                        ),
                                        modifier = Modifier
                                            .height(34.dp)
                                            .testTag("favorites_sort_${mode.name}")
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier.padding(horizontal = 12.dp)
                                        ) {
                                            Text(
                                                text = modeLabel,
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                                                ),
                                                color = if (active) colors.emeraldText else colors.inkSecondary
                                            )
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                            }
                        }

                        if (visibleItems.isEmpty()) {
                            item(key = "favorites_filter_empty") {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = colors.surfaceMuted,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = tr("No products in this filter.", "Belum ada produk pada filter ini."),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.inkSecondary
                                        )
                                        TextButton(onClick = {
                                            categoryFilter = "ALL"
                                            searchQuery = ""
                                        }) {
                                            Text(tr("Show All", "Tampilkan Semua"), color = colors.cobaltText)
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
                                    onOpenDetail = {
                                        onLogEvent?.invoke("FAVORITE_OPEN_DETAIL product=\"${fav.productName}\"")
                                        detailFavorite = fav
                                    },
                                    onEdit = onUpdateFavorite?.let {
                                        {
                                            onLogEvent?.invoke("FAVORITE_OPEN_EDIT product=\"${fav.productName}\"")
                                            editingFavorite = fav
                                        }
                                    },
                                    onUpdateQuantity = onUpdateQuantity?.let { cb -> { qty -> cb(fav.id, qty) } },
                                    onDelete = { pendingDeleteFav = fav },
                                    modifier = Modifier.padding(horizontal = 16.dp)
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

    // Full ProductDetailSheet for tapped Favorite item
    val activeDetailFav = detailFavorite
    if (activeDetailFav != null) {
        val (rankedFav, singleAnalysis) = remember(activeDetailFav, dietPreferences) {
            hydrateFavoriteToDetail(activeDetailFav, dietPreferences)
        }
        ProductDetailSheet(
            item = rankedFav,
            analysis = singleAnalysis,
            isFavorite = true,
            isScanningNutritionLabel = false,
            nutritionScanError = null,
            dietPreferences = dietPreferences,
            onDismiss = { detailFavorite = null },
            onEditClick = {
                detailFavorite = null
                if (onUpdateFavorite != null) {
                    editingFavorite = activeDetailFav
                }
            },
            onToggleFavorite = {
                detailFavorite = null
                pendingDeleteFav = activeDetailFav
            },
            onScanNutritionCamera = {},
            onScanNutritionGallery = {},
            isStandalone = true,
            onLogConsumed = onLogConsumed
        )
    }

    // EditFavoriteSheet for editing price, net content, unit, category, quantity, and note
    val activeEditFav = editingFavorite
    if (activeEditFav != null && onUpdateFavorite != null) {
        EditFavoriteSheet(
            item = activeEditFav,
            onDismiss = { editingFavorite = null },
            onSave = { name, price, net, unit, category, note, qty ->
                onLogEvent?.invoke("FAVORITE_EDIT_SAVE product=\"$name\"")
                onUpdateFavorite(activeEditFav, name, price, net, unit, category, note, qty)
                editingFavorite = null
            },
            onDelete = {
                editingFavorite = null
                onDeleteFavorite(activeEditFav.id)
            }
        )
    }

    val favToDelete = pendingDeleteFav
    if (favToDelete != null) {
        ConfirmDeleteDialog(
            title = tr("Remove from Favorites?", "Hapus dari Favorit?"),
            message = tr(
                "\"${favToDelete.productName}\" will be removed from your shopping list.",
                "\"${favToDelete.productName}\" akan dihapus dari daftar belanja favorit kamu."
            ),
            confirmLabel = tr("Delete", "Hapus"),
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
            title = tr("Clear Purchased Items?", "Bersihkan Item Sudah Dibeli?"),
            message = tr(
                "$count checked items will be removed from your shopping list.",
                "$count produk yang sudah dicentang akan dihapus dari daftar belanja kamu."
            ),
            confirmLabel = tr("Clear", "Bersihkan"),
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
            shape = RakLensRadii.Card,
            containerColor = colors.surfaceCard,
            title = { Text("Atur Target Budget Belanja") },
            text = {
                OutlinedTextField(
                    value = budgetInput,
                    onValueChange = { budgetInput = it.filter(Char::isDigit).take(9) },
                    label = { Text("Budget maksimal (Rp), 0 untuk hapus") },
                    singleLine = true,
                    shape = RakLensRadii.Input,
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
    onOpenDetail: () -> Unit,
    onEdit: (() -> Unit)? = null,
    onUpdateQuantity: ((Int) -> Unit)? = null,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = RakLensThemeTokens.colors
    val haptics = LocalHapticFeedback.current
    val borderColor by animateColorAsState(
        targetValue = if (item.purchased) colors.emeraldAccent.copy(alpha = 0.5f) else colors.borderHairline,
        animationSpec = tween(220),
        label = "fav_border"
    )
    val bgColor by animateColorAsState(
        targetValue = if (item.purchased) colors.emeraldBg.copy(alpha = 0.55f) else colors.surfaceCard,
        animationSpec = tween(220),
        label = "fav_bg"
    )

    Surface(
        shape = RakLensRadii.Card,
        color = bgColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .fillMaxWidth()
            .clip(RakLensRadii.Card)
            .clickable {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onOpenDetail()
            }
            .testTag("favorite_card_${item.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                IconButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onTogglePurchased()
                    },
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

                    Text(
                        text = if (item.isNonFood()) {
                            tr("Non-Food • Nutrition facts do not apply", "Non-Makanan • Komposisi gizi tidak berlaku")
                        } else {
                            tr(
                                "Sugar ${ShelfMathEngine.formatDecimal(item.sugarGPerPack)}g • Protein ${ShelfMathEngine.formatDecimal(item.proteinGPerPack)}g • ${item.caloriesKcalPerPack.toInt()} kcal",
                                "Gula ${ShelfMathEngine.formatDecimal(item.sugarGPerPack)}g • Protein ${ShelfMathEngine.formatDecimal(item.proteinGPerPack)}g • ${item.caloriesKcalPerPack.toInt()} kkal"
                            )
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
                                text = tr("BOUGHT", "SUDAH DIBELI"),
                                bg = colors.emeraldBg,
                                textColor = colors.emeraldText,
                                border = colors.emeraldAccent.copy(alpha = 0.45f)
                            )
                        }
                        if (item.priceEstimated) {
                            SmallTagPill(
                                text = tr("Estimated price", "Estimasi harga"),
                                bg = colors.surfaceMuted,
                                textColor = colors.inkSecondary,
                                border = colors.borderHairline
                            )
                        }
                    }
                }
            }

            // Bottom Action Row: Quantity Stepper + Edit + Delete
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 46.dp, end = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (onUpdateQuantity != null) {
                    val qty = item.quantity.coerceAtLeast(1)
                    Surface(
                        shape = RakLensRadii.Pill,
                        color = colors.surfaceSubtle,
                        border = BorderStroke(1.dp, colors.borderHairline)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Surface(
                                onClick = {
                                    if (qty > 1) {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onUpdateQuantity(qty - 1)
                                    }
                                },
                                shape = CircleShape,
                                color = colors.surfaceCard,
                                modifier = Modifier.size(30.dp).testTag("qty_dec_${item.id}")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Filled.Remove, contentDescription = "Kurangi jumlah", tint = colors.inkPrimary, modifier = Modifier.size(14.dp))
                                }
                            }
                            Text(
                                text = "$qty",
                                style = TabularSmallStyle.copy(fontWeight = FontWeight.Bold),
                                color = colors.inkPrimary,
                                modifier = Modifier.padding(horizontal = 8.dp)
                            )
                            Surface(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onUpdateQuantity((qty + 1).coerceAtMost(99))
                                },
                                shape = CircleShape,
                                color = colors.ctaContainer,
                                modifier = Modifier.size(30.dp).testTag("qty_inc_${item.id}")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Filled.Add, contentDescription = "Tambah jumlah", tint = Color.White, modifier = Modifier.size(14.dp))
                                }
                            }
                        }
                    }
                } else {
                    Spacer(modifier = Modifier.width(4.dp))
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (onEdit != null) {
                        IconButton(
                            onClick = onEdit,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("edit_favorite_${item.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Edit,
                                contentDescription = "Edit ${item.productName}",
                                tint = colors.inkSecondary,
                                modifier = Modifier.size(19.dp)
                            )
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
                            tint = colors.inkSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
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
        shape = RakLensRadii.Card,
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
        shape = RakLensRadii.Pill,
        border = BorderStroke(1.dp, border)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = textColor,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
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
        CircularProgressIndicator(color = colors.brandGreen)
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
            shape = RakLensRadii.Card,
            color = colors.redBg,
            border = BorderStroke(1.dp, colors.redAccent.copy(alpha = 0.45f)),
            modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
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
                    shape = RakLensRadii.Pill,
                    border = BorderStroke(1.dp, colors.redAccent.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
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
            shape = RakLensRadii.Card,
            color = colors.surfaceCard,
            border = BorderStroke(1.dp, colors.borderHairline),
            modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    color = colors.emeraldBg,
                    shape = CircleShape,
                    modifier = Modifier.size(56.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = colors.emeraldText,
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
                Spacer(modifier = Modifier.height(6.dp))
                Button(
                    onClick = onAction,
                    shape = RakLensRadii.Pill,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.ctaContainer,
                        contentColor = colors.ctaContent
                    ),
                    modifier = Modifier.fillMaxWidth().height(50.dp)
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
            shape = RakLensRadii.Card,
            color = colors.surfaceCard,
            border = BorderStroke(1.dp, colors.borderHairline),
            modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    color = colors.emeraldBg,
                    shape = CircleShape,
                    modifier = Modifier.size(56.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = colors.emeraldText,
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
                Spacer(modifier = Modifier.height(6.dp))
                Button(
                    onClick = onSignInClick,
                    shape = RakLensRadii.Pill,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.ctaContainer,
                        contentColor = colors.ctaContent
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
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
                    shape = RakLensRadii.Pill,
                    border = BorderStroke(1.dp, colors.borderHairline),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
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
