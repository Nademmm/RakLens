package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ShelfCloudRepository
import com.example.data.mapFriendlyFirestoreMessage
import com.example.model.FavoriteProductEntity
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
import kotlinx.coroutines.flow.flatMapLatest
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
    private val repository: ShelfCloudRepository,
    private val currentUserId: String
) : ViewModel() {

    private val historyRetryTrigger = MutableStateFlow(0)
    private val favoritesRetryTrigger = MutableStateFlow(0)
    private val pendingFavoriteKeys = mutableSetOf<String>()

    val historyState: StateFlow<CloudUiState<List<ScanHistoryEntity>>> =
        historyRetryTrigger
            .flatMapLatest {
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
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = CloudUiState.Loading
            )

    val favoritesState: StateFlow<CloudUiState<List<FavoriteProductEntity>>> =
        favoritesRetryTrigger
            .flatMapLatest {
                repository.observeFavorites(currentUserId)
                    .map<List<FavoriteProductEntity>, CloudUiState<List<FavoriteProductEntity>>> {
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
                                    fallback = "Gagal memuat daftar favorit dari cloud."
                                )
                            )
                        )
                    }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = CloudUiState.Loading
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

    fun buildScanSignature(analysis: ShelfAnalysisResult): String {
        val ids = analysis.rankedProducts.joinToString(",") {
            "${it.product.name}:${it.product.priceIdr.toInt()}:${it.product.netContentValue.toInt()}"
        }
        return "${analysis.goal.name}|$ids"
    }

    fun saveCurrentScan(analysis: ShelfAnalysisResult) {
        val signature = buildScanSignature(analysis)
        if (_isSavingScan.value || signature in _savedSignatures.value) return

        viewModelScope.launch {
            _isSavingScan.value = true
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
            } finally {
                pendingFavoriteKeys.remove(normalized)
            }
        }
    }

    fun toggleFavoritePurchased(favoriteId: String, purchased: Boolean) {
        viewModelScope.launch {
            val result = repository.toggleFavoritePurchased(favoriteId, purchased)
            result.onFailure { error ->
                _actionMessage.value = mapFriendlyFirestoreMessage(
                    error = error,
                    fallback = "Gagal memperbarui status belanja."
                )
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
        }
    }

    fun deleteHistory(scanId: String) {
        viewModelScope.launch {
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
        }
    }

    fun deleteFavorite(favoriteId: String) {
        viewModelScope.launch {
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
        }
    }

    fun clearActionMessage() {
        _actionMessage.value = null
    }
}
