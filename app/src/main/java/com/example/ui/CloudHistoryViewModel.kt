package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ShelfCloudRepository
import com.example.data.local.DailySugarLogRow
import com.example.data.local.LocalRakLensRepository
import com.example.data.local.OfflineScanQueueRow
import com.example.data.local.PriceHistoryRow
import com.example.data.mapFriendlyFirestoreMessage
import com.example.domain.ShelfMathEngine
import com.example.model.FavoriteProductEntity
import com.example.model.NetUnit
import com.example.model.ProductCategory
import com.example.model.RankedProduct
import com.example.model.ScanHistoryEntity
import com.example.model.ShelfAnalysisResult
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface CloudUiState<out T> {
    data object Loading : CloudUiState<Nothing>
    data class Success<T>(val data: T) : CloudUiState<T>
    data class Error(val message: String) : CloudUiState<Nothing>
}

@OptIn(ExperimentalCoroutinesApi::class)
class CloudHistoryViewModel(
    private val repository: ShelfCloudRepository? = null,
    private val currentUserId: String,
    private val localRepository: LocalRakLensRepository? = null
) : ViewModel() {

    private val isSignedIn: Boolean = currentUserId.isNotBlank() && repository != null
    private val historyRetryTrigger = MutableStateFlow(0)
    private val favoritesRetryTrigger = MutableStateFlow(0)
    private val pendingFavoriteKeys = mutableSetOf<String>()
    private val autoSavedSessionIds = mutableSetOf<String>()
    private val localQuantityOverrides = MutableStateFlow<Map<String, Int>>(emptyMap())

    val historyState: StateFlow<CloudUiState<List<ScanHistoryEntity>>> =
        historyRetryTrigger
            .flatMapLatest {
                if (isSignedIn && repository != null) {
                    repository.observeScanHistory(currentUserId)
                        .map<List<ScanHistoryEntity>, CloudUiState<List<ScanHistoryEntity>>> {
                            CloudUiState.Success(it)
                        }
                        .onStart { emit(CloudUiState.Loading) }
                        .catch { error ->
                            val firestoreError = generateSequence(error) { it.cause }
                                .filterIsInstance<FirebaseFirestoreException>()
                                .firstOrNull()
                            if (firestoreError == null && error is CancellationException) throw error
                            emit(
                                CloudUiState.Error(
                                    mapFriendlyFirestoreMessage(
                                        error = firestoreError ?: error,
                                        fallback = "Gagal memuat riwayat scan dari cloud."
                                    )
                                )
                            )
                        }
                } else if (localRepository != null) {
                    localRepository.observeScanHistory()
                        .map<List<ScanHistoryEntity>, CloudUiState<List<ScanHistoryEntity>>> {
                            CloudUiState.Success(it)
                        }
                        .catch { emit(CloudUiState.Success(emptyList())) }
                } else {
                    flowOf(CloudUiState.Success(emptyList()))
                }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = if (isSignedIn) CloudUiState.Loading else CloudUiState.Success(emptyList())
            )

    val favoritesState: StateFlow<CloudUiState<List<FavoriteProductEntity>>> =
        favoritesRetryTrigger
            .flatMapLatest {
                if (isSignedIn && repository != null) {
                    combine(
                        repository.observeFavorites(currentUserId),
                        localQuantityOverrides
                    ) { list, qtyMap ->
                        CloudUiState.Success(
                            list.map { fav ->
                                val overrideQty = qtyMap[fav.id]
                                if (overrideQty != null) fav.copy(quantity = overrideQty) else fav
                            }
                        ) as CloudUiState<List<FavoriteProductEntity>>
                    }
                        .onStart { emit(CloudUiState.Loading) }
                        .catch { error ->
                            val firestoreError = generateSequence(error) { it.cause }
                                .filterIsInstance<FirebaseFirestoreException>()
                                .firstOrNull()
                            if (firestoreError == null && error is CancellationException) throw error
                            emit(
                                CloudUiState.Error(
                                    mapFriendlyFirestoreMessage(
                                        error = firestoreError ?: error,
                                        fallback = "Gagal memuat daftar favorit dari cloud."
                                    )
                                )
                            )
                        }
                } else if (localRepository != null) {
                    localRepository.observeFavorites()
                        .map<List<FavoriteProductEntity>, CloudUiState<List<FavoriteProductEntity>>> {
                            CloudUiState.Success(it)
                        }
                        .catch { emit(CloudUiState.Success(emptyList())) }
                } else {
                    flowOf(CloudUiState.Success(emptyList()))
                }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = if (isSignedIn) CloudUiState.Loading else CloudUiState.Success(emptyList())
            )

    val offlineQueue: StateFlow<List<OfflineScanQueueRow>> =
        (localRepository?.observeOfflineQueue() ?: flowOf(emptyList()))
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = emptyList()
            )

    val todaySugarLogs: StateFlow<List<DailySugarLogRow>> =
        (localRepository?.observeTodaySugar() ?: flowOf(emptyList()))
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = emptyList()
            )

    val priceHistory: StateFlow<List<PriceHistoryRow>> =
        (localRepository?.observeAllPriceHistory() ?: flowOf(emptyList()))
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = emptyList()
            )

    val favoriteNames: StateFlow<Set<String>> = favoritesState
        .map { state ->
            if (state is CloudUiState.Success) {
                state.data.map { it.productName.trim().lowercase() }.toSet()
            } else {
                emptySet()
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = emptySet()
        )

    private val _isSavingScan = MutableStateFlow(false)
    val isSavingScan: StateFlow<Boolean> = _isSavingScan.asStateFlow()

    private val _savedSignatures = MutableStateFlow<Set<String>>(emptySet())
    val savedSignatures: StateFlow<Set<String>> = _savedSignatures.asStateFlow()

    private val _actionMessage = MutableStateFlow<String?>(null)
    val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()

    fun retryHistory() {
        historyRetryTrigger.update { it + 1 }
    }

    fun retryFavorites() {
        favoritesRetryTrigger.update { it + 1 }
    }

    fun autoSaveScanHistory(scanSessionId: String, analysis: ShelfAnalysisResult) {
        if (scanSessionId.isBlank() || !autoSavedSessionIds.add(scanSessionId)) return
        val signature = buildScanSignature(analysis)
        if (signature in _savedSignatures.value) return

        viewModelScope.launch {
            runCatching {
                localRepository?.recordVerifiedPrices(analysis.rankedProducts, "Hasil Scan")
                if (isSignedIn && repository != null) {
                    repository.saveScanHistory(analysis).onSuccess {
                        _savedSignatures.value = _savedSignatures.value + signature
                    }
                } else if (localRepository != null) {
                    localRepository.saveScanHistory(analysis, "")
                    _savedSignatures.value = _savedSignatures.value + signature
                }
            }
        }
    }

    fun buildScanSignature(analysis: ShelfAnalysisResult): String {
        val ids = analysis.rankedProducts.joinToString(",") {
            "${it.product.name}:${it.product.priceIdr.toInt()}:${it.product.netContentValue.toInt()}"
        }
        return "${analysis.goal.name}|$ids"
    }

    fun saveCurrentScan(analysis: ShelfAnalysisResult, storeName: String = "") {
        val signature = buildScanSignature(analysis)
        if (_isSavingScan.value || signature in _savedSignatures.value) return

        viewModelScope.launch {
            _isSavingScan.value = true
            // Always record verified prices into local Price History tracker
            localRepository?.recordVerifiedPrices(analysis.rankedProducts, storeName)

            if (isSignedIn && repository != null) {
                val result = repository.saveScanHistory(analysis)
                _isSavingScan.value = false
                result.fold(
                    onSuccess = {
                        _savedSignatures.value = _savedSignatures.value + signature
                        _actionMessage.value = "Hasil scan berhasil disimpan ke Riwayat Cloud."
                    },
                    onFailure = { error ->
                        _actionMessage.value = mapFriendlyFirestoreMessage(
                            error = error,
                            fallback = "Gagal menyimpan riwayat scan. Periksa koneksi internet."
                        )
                    }
                )
            } else if (localRepository != null) {
                runCatching { localRepository.saveScanHistory(analysis, storeName) }
                    .onSuccess {
                        _savedSignatures.value = _savedSignatures.value + signature
                        _actionMessage.value = "Hasil scan tersimpan lokal di HP (Mode Tamu)."
                    }
                    .onFailure {
                        _actionMessage.value = "Gagal menyimpan riwayat lokal."
                    }
                _isSavingScan.value = false
            } else {
                _isSavingScan.value = false
            }
        }
    }

    fun recordVerifiedPricesOnly(analysis: ShelfAnalysisResult, storeName: String) {
        val local = localRepository ?: return
        viewModelScope.launch {
            val count = local.recordVerifiedPrices(analysis.rankedProducts, storeName)
            if (count > 0) {
                _actionMessage.value = "$count harga terverifikasi dicatat untuk \"${storeName.ifBlank { "Toko" }}\"."
            } else {
                _actionMessage.value = "Belum ada harga tag rak terverifikasi pada scan ini (edit harga dulu agar tercatat)."
            }
        }
    }

    fun toggleFavoriteProduct(item: RankedProduct) {
        val normalized = item.product.name.trim().lowercase()
        if (!pendingFavoriteKeys.add(normalized)) return

        val currentFavorites = (favoritesState.value as? CloudUiState.Success)?.data.orEmpty()
        val existing = currentFavorites.firstOrNull {
            it.productName.trim().lowercase() == normalized
        }

        viewModelScope.launch {
            try {
                if (isSignedIn && repository != null) {
                    if (existing != null) {
                        val result = repository.deleteFavorite(existing.id)
                        result.fold(
                            onSuccess = {
                                _actionMessage.value = "${item.product.name} dihapus dari Favorit."
                            },
                            onFailure = { error ->
                                _actionMessage.value = mapFriendlyFirestoreMessage(
                                    error = error,
                                    fallback = "Gagal menghapus produk dari Favorit."
                                )
                            }
                        )
                    } else {
                        val result = repository.addFavorite(
                            item = item,
                            note = item.product.shortInsight
                        )
                        result.fold(
                            onSuccess = {
                                _actionMessage.value = "${item.product.name} ditambahkan ke Favorit."
                            },
                            onFailure = { error ->
                                _actionMessage.value = mapFriendlyFirestoreMessage(
                                    error = error,
                                    fallback = "Gagal menambahkan produk ke Favorit."
                                )
                            }
                        )
                    }
                } else if (localRepository != null) {
                    if (existing != null) {
                        localRepository.deleteFavorite(existing.id)
                        _actionMessage.value = "${item.product.name} dihapus dari daftar belanja lokal."
                    } else {
                        localRepository.addFavorite(item = item, note = item.product.shortInsight)
                        _actionMessage.value = "${item.product.name} disimpan ke daftar belanja lokal."
                    }
                }
            } finally {
                pendingFavoriteKeys.remove(normalized)
            }
        }
    }

    fun toggleFavoritePurchased(favoriteId: String, purchased: Boolean) {
        viewModelScope.launch {
            if (isSignedIn && repository != null) {
                val result = repository.toggleFavoritePurchased(favoriteId, purchased)
                result.onFailure { error ->
                    _actionMessage.value = mapFriendlyFirestoreMessage(
                        error = error,
                        fallback = "Gagal memperbarui status belanja."
                    )
                }
            } else {
                localRepository?.toggleFavoritePurchased(favoriteId, purchased)
            }
        }
    }

    fun updateFavoriteQuantity(favoriteId: String, newQuantity: Int) {
        val safeQty = newQuantity.coerceIn(1, 99)
        viewModelScope.launch {
            if (isSignedIn) {
                localQuantityOverrides.update { it + (favoriteId to safeQty) }
            } else {
                localRepository?.updateFavoriteQuantity(favoriteId, safeQty)
            }
        }
    }

    fun clearPurchasedFavorites() {
        val purchasedIds = (favoritesState.value as? CloudUiState.Success)
            ?.data
            ?.filter { it.purchased }
            ?.map { it.id }
            .orEmpty()
        if (purchasedIds.isEmpty()) return

        viewModelScope.launch {
            if (isSignedIn && repository != null) {
                val result = repository.deleteFavorites(purchasedIds)
                result.fold(
                    onSuccess = {
                        _actionMessage.value = "${purchasedIds.size} item yang sudah dibeli dihapus."
                    },
                    onFailure = { error ->
                        _actionMessage.value = mapFriendlyFirestoreMessage(
                            error = error,
                            fallback = "Gagal membersihkan item yang sudah dibeli."
                        )
                    }
                )
            } else {
                localRepository?.clearPurchasedFavorites()
                _actionMessage.value = "${purchasedIds.size} item yang sudah dibeli dihapus."
            }
        }
    }

    fun deleteHistory(scanId: String) {
        viewModelScope.launch {
            if (isSignedIn && repository != null) {
                val result = repository.deleteScanHistory(scanId)
                result.fold(
                    onSuccess = {
                        _actionMessage.value = "Riwayat scan dihapus."
                    },
                    onFailure = { error ->
                        _actionMessage.value = mapFriendlyFirestoreMessage(
                            error = error,
                            fallback = "Gagal menghapus riwayat scan."
                        )
                    }
                )
            } else {
                localRepository?.deleteScanHistory(scanId)
                _actionMessage.value = "Riwayat scan lokal dihapus."
            }
        }
    }

    fun updateScanHistoryEntry(
        existing: ScanHistoryEntity,
        updatedAnalysis: ShelfAnalysisResult
    ) {
        viewModelScope.launch {
            if (isSignedIn && repository != null) {
                val result = repository.updateScanHistorySummary(existing.id, updatedAnalysis)
                result.fold(
                    onSuccess = {
                        _actionMessage.value = "Perubahan riwayat diperbarui."
                    },
                    onFailure = { error ->
                        _actionMessage.value = mapFriendlyFirestoreMessage(
                            error = error,
                            fallback = "Gagal memperbarui riwayat di cloud."
                        )
                    }
                )
            } else {
                localRepository?.updateScanHistory(existing, updatedAnalysis)
                _actionMessage.value = "Perubahan riwayat tersimpan."
            }
        }
    }

    fun updateFavoriteItem(
        existing: FavoriteProductEntity,
        newName: String,
        newPriceIdr: Double,
        newNetValue: Double,
        newUnit: NetUnit,
        newCategory: ProductCategory,
        newNote: String,
        newQuantity: Int
    ) {
        val safeQty = newQuantity.coerceIn(1, 99)
        val safePrice = newPriceIdr.coerceAtLeast(100.0)
        val safeNet = newNetValue.coerceAtLeast(1.0)
        val unitPrice = ShelfMathEngine.computeNormalizedUnitPrice(safePrice, safeNet, newUnit)

        viewModelScope.launch {
            if (isSignedIn && repository != null) {
                localQuantityOverrides.update { it + (existing.id to safeQty) }
                val result = repository.updateFavoriteDetails(
                    favoriteId = existing.id,
                    priceIdr = safePrice,
                    netContentValue = safeNet,
                    netContentUnitSymbol = newUnit.symbol,
                    pricePer100Unit = unitPrice,
                    note = newNote
                )
                result.fold(
                    onSuccess = {
                        _actionMessage.value = "${existing.productName} diperbarui."
                    },
                    onFailure = { error ->
                        _actionMessage.value = mapFriendlyFirestoreMessage(
                            error = error,
                            fallback = "Gagal memperbarui item Favorit."
                        )
                    }
                )
            } else {
                localRepository?.updateFavorite(
                    favoriteId = existing.id,
                    productName = newName,
                    priceIdr = safePrice,
                    netContentValue = safeNet,
                    netContentUnit = newUnit,
                    category = newCategory,
                    note = newNote,
                    quantity = safeQty
                )
                _actionMessage.value = "${newName.trim().ifBlank { existing.productName }} diperbarui."
            }
        }
    }

    fun deleteFavorite(favoriteId: String) {
        viewModelScope.launch {
            if (isSignedIn && repository != null) {
                val result = repository.deleteFavorite(favoriteId)
                result.fold(
                    onSuccess = {
                        _actionMessage.value = "Produk dihapus dari daftar Favorit."
                    },
                    onFailure = { error ->
                        _actionMessage.value = mapFriendlyFirestoreMessage(
                            error = error,
                            fallback = "Gagal menghapus item Favorit."
                        )
                    }
                )
            } else {
                localRepository?.deleteFavorite(favoriteId)
                _actionMessage.value = "Produk dihapus dari daftar belanja lokal."
            }
        }
    }

    // === Offline Queue Actions ===
    fun enqueueOfflinePhoto(imageFilePath: String, storeName: String = "") {
        val local = localRepository ?: return
        viewModelScope.launch {
            local.enqueueOfflinePhoto(imageFilePath, storeName)
            _actionMessage.value = "Foto disimpan ke Antrean Offline. Kamu bisa proses ulang saat sinyal stabil."
        }
    }

    fun removeOfflineQueueItem(item: OfflineScanQueueRow) {
        val local = localRepository ?: return
        viewModelScope.launch {
            local.removeOfflineQueueItem(item)
        }
    }

    // === Daily Sugar Diary Actions ===
    fun logConsumedItem(productName: String, sugarG: Double, proteinG: Double, caloriesKcal: Double) {
        val local = localRepository ?: return
        viewModelScope.launch {
            local.logConsumedProduct(productName, sugarG, proteinG, caloriesKcal)
            _actionMessage.value = "Dicatat ke Diary Gula Hari Ini (+${sugarG.toInt()}g gula)."
        }
    }

    fun deleteSugarLog(id: String) {
        val local = localRepository ?: return
        viewModelScope.launch {
            local.deleteSugarLog(id)
        }
    }

    fun deletePriceHistory(id: String) {
        val local = localRepository ?: return
        viewModelScope.launch {
            local.deletePriceHistory(id)
            _actionMessage.value = "Catatan harga dihapus."
        }
    }

    fun clearAllLocalData() {
        val local = localRepository ?: return
        viewModelScope.launch {
            local.clearAllScanHistory()
            local.clearAllFavorites()
            local.clearDailySugar()
            _actionMessage.value = "Seluruh data lokal di perangkat telah dibersihkan."
        }
    }

    fun clearActionMessage() {
        _actionMessage.value = null
    }
}
