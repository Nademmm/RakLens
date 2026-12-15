package com.example.ui

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.annotation.DrawableRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ImageUtils
import com.example.data.ProductCatalogRepository
import com.example.data.ShelfScannerRepository
import com.example.domain.IndonesianProductCatalog
import com.example.domain.ShelfMathEngine
import com.example.model.ComparisonViewMode
import com.example.model.NetUnit
import com.example.model.NutritionDetails
import com.example.model.NutritionSource
import com.example.model.ProductCategory
import com.example.model.ProductFilter
import com.example.model.RawShelfProduct
import com.example.model.ShelfAnalysisResult
import com.example.model.ShoppingGoal
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val TAG = "RakLensViewModel"

sealed interface ScanScreenState {
    data object Idle : ScanScreenState
    data class Loading(
        val previewBitmap: Bitmap?,
        val stageText: String,
        val stageIndex: Int
    ) : ScanScreenState

    data class Success(
        val bitmap: Bitmap,
        val analysis: ShelfAnalysisResult
    ) : ScanScreenState

    data class Error(
        val previewBitmap: Bitmap?,
        val message: String,
        val isEmptyDetection: Boolean = false
    ) : ScanScreenState
}

data class RakLensUiState(
    val screenState: ScanScreenState = ScanScreenState.Idle,
    val selectedGoal: ShoppingGoal = ShoppingGoal.PALING_HEMAT,
    val showOverlay: Boolean = true,
    val viewMode: ComparisonViewMode = ComparisonViewMode.CARDS,
    val activeFilter: ProductFilter = ProductFilter.SEMUA,
    val selectedProductId: String? = null,
    val editingProduct: RawShelfProduct? = null,
    val detailProductId: String? = null,
    val isScanningNutritionLabel: Boolean = false,
    val nutritionScanError: String? = null
)

class RakLensViewModel(
    private val repository: ShelfScannerRepository = ShelfScannerRepository(),
    private val catalogRepository: ProductCatalogRepository? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow(RakLensUiState())
    val uiState: StateFlow<RakLensUiState> = _uiState.asStateFlow()

    private var rawProducts: List<RawShelfProduct> = emptyList()
    private var aiSummary: String = ""
    private var lastDuplicateMergedCount: Int = 0
    private var lastSkippedObscuredCount: Int = 0
    private var lastBitmap: Bitmap? = null
    private var cachedCloudProfiles: List<IndonesianProductCatalog.NutritionProfile> = emptyList()
    private var activeAnalysisJob: Job? = null
    private var labelScanJob: Job? = null
    private var offEnrichmentJob: Job? = null

    init {
        if (catalogRepository != null) {
            viewModelScope.launch {
                val loaded = catalogRepository.getCloudProfiles()
                if (loaded.isNotEmpty()) {
                    cachedCloudProfiles = loaded
                }
            }
        }
    }

    fun analyzeImageUri(context: Context, uri: Uri) {
        activeAnalysisJob?.cancel()
        activeAnalysisJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    screenState = ScanScreenState.Loading(
                        previewBitmap = null,
                        stageText = "Memuat foto rak...",
                        stageIndex = 0
                    ),
                    selectedProductId = null,
                    editingProduct = null
                )
            }

            try {
                val bitmap = ImageUtils.loadOrientedBitmap(context, uri)
                if (bitmap == null) {
                    _uiState.update {
                        it.copy(
                            screenState = ScanScreenState.Error(
                                previewBitmap = null,
                                message = "Foto tidak dapat dibaca. Pastikan format gambar valid dan coba lagi."
                            )
                        )
                    }
                    return@launch
                }
                analyzeBitmapInternal(bitmap)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to load image URI", e)
                _uiState.update {
                    it.copy(
                        screenState = ScanScreenState.Error(
                            previewBitmap = lastBitmap,
                            message = "Gagal membuka foto: ${e.localizedMessage ?: "Kesalahan file gambar."}"
                        )
                    )
                }
            }
        }
    }

    fun syncSampleGallery(context: Context) {
        viewModelScope.launch {
            ImageUtils.ensureSamplePhotosInGallery(context.applicationContext)
        }
    }

    fun analyzeSampleDrawable(context: Context, @DrawableRes resId: Int) {
        activeAnalysisJob?.cancel()
        activeAnalysisJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    screenState = ScanScreenState.Loading(
                        previewBitmap = null,
                        stageText = "Memuat foto contoh rak...",
                        stageIndex = 0
                    ),
                    selectedProductId = null,
                    editingProduct = null
                )
            }
            val bitmap = ImageUtils.loadDrawableBitmap(context, resId)
            if (bitmap == null) {
                _uiState.update {
                    it.copy(
                        screenState = ScanScreenState.Error(
                            previewBitmap = null,
                            message = "Foto contoh tidak dapat dimuat."
                        )
                    )
                }
                return@launch
            }
            analyzeBitmapInternal(bitmap)
        }
    }

    fun retryLastAnalysis() {
        val bitmap = lastBitmap ?: return
        activeAnalysisJob?.cancel()
        activeAnalysisJob = viewModelScope.launch {
            analyzeBitmapInternal(bitmap)
        }
    }

    private suspend fun analyzeBitmapInternal(bitmap: Bitmap) {
        lastBitmap = bitmap
        _uiState.update {
            it.copy(
                screenState = ScanScreenState.Loading(
                    previewBitmap = bitmap,
                    stageText = "Mendeteksi produk di rak...",
                    stageIndex = 0
                ),
                selectedProductId = null,
                editingProduct = null,
                activeFilter = ProductFilter.SEMUA
            )
        }

        try {
            if (cachedCloudProfiles.isEmpty() && catalogRepository != null) {
                cachedCloudProfiles = withTimeoutOrNull(400L) {
                    catalogRepository.getCloudProfiles()
                }.orEmpty()
            }

            val startMs = System.currentTimeMillis()
            val response = repository.analyzeShelfImage(
                bitmap = bitmap,
                cloudProfiles = cachedCloudProfiles
            ) { stage ->
                val idx = when {
                    stage.contains("label harga", ignoreCase = true) || stage.contains("takaran", ignoreCase = true) -> 1
                    stage.contains("duplikat", ignoreCase = true) ||
                        stage.contains("perbandingan", ignoreCase = true) ||
                        stage.contains("menyisir", ignoreCase = true) -> 2
                    else -> 0
                }
                _uiState.update { state ->
                    if (state.screenState is ScanScreenState.Loading) {
                        state.copy(
                            screenState = state.screenState.copy(
                                stageText = stage,
                                stageIndex = idx
                            )
                        )
                    } else state
                }
            }
            Log.d(TAG, "Shelf analysis completed in ${System.currentTimeMillis() - startMs}ms")

            if (response.products.isEmpty()) {
                val detail = response.shelfSummary.takeIf { it.isNotBlank() }
                    ?: "Tidak ada produk makanan atau minuman kemasan yang terlihat jelas di foto ini."
                _uiState.update {
                    it.copy(
                        screenState = ScanScreenState.Error(
                            previewBitmap = bitmap,
                            message = "$detail Coba arahkan kamera lebih dekat ke kemasan produk atau unggah foto rak dari galeri.",
                            isEmptyDetection = true
                        )
                    )
                }
                return
            }

            rawProducts = response.products
            aiSummary = response.shelfSummary
            lastDuplicateMergedCount = response.duplicateMergedCount
            lastSkippedObscuredCount = response.skippedObscuredCount
            val currentGoal = _uiState.value.selectedGoal
            val evaluated = ShelfMathEngine.evaluate(
                products = rawProducts,
                goal = currentGoal,
                aiShelfSummary = aiSummary,
                duplicateMergedCount = lastDuplicateMergedCount,
                skippedObscuredCount = lastSkippedObscuredCount
            )

            _uiState.update {
                it.copy(
                    screenState = ScanScreenState.Success(
                        bitmap = bitmap,
                        analysis = evaluated
                    ),
                    selectedProductId = evaluated.winner?.product?.id
                )
            }

            // Enrich remaining unverified edible SKUs quietly in the background without blocking scan UI
            offEnrichmentJob?.cancel()
            offEnrichmentJob = viewModelScope.launch {
                val enriched = repository.enrichProductsWithOpenFoodFacts(rawProducts, bitmap) ?: return@launch
                val enrichedById = enriched.associateBy { it.id }
                rawProducts = rawProducts.map { current ->
                    val candidate = enrichedById[current.id]
                    if (candidate != null && !current.isUserEdited && !current.isNutritionVerified && candidate.isNutritionVerified) {
                        candidate
                    } else {
                        current
                    }
                }
                _uiState.update { state ->
                    val currentScreen = state.screenState
                    if (currentScreen is ScanScreenState.Success && currentScreen.bitmap === bitmap) {
                        val updated = ShelfMathEngine.evaluate(
                            products = rawProducts,
                            goal = state.selectedGoal,
                            aiShelfSummary = aiSummary,
                            duplicateMergedCount = lastDuplicateMergedCount,
                            skippedObscuredCount = lastSkippedObscuredCount
                        )
                        state.copy(screenState = currentScreen.copy(analysis = updated))
                    } else state
                }
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Gemini analysis timed out", e)
            _uiState.update {
                it.copy(
                    screenState = ScanScreenState.Error(
                        previewBitmap = bitmap,
                        message = "Waktu analisis habis (timeout). Periksa koneksi internet dan coba lagi."
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Gemini analysis failed", e)
            val friendlyMsg = mapFriendlyError(e)
            _uiState.update {
                it.copy(
                    screenState = ScanScreenState.Error(
                        previewBitmap = bitmap,
                        message = friendlyMsg
                    )
                )
            }
        }
    }

    private fun mapFriendlyError(e: Exception): String {
        val raw = e.localizedMessage.orEmpty()
        val lower = raw.lowercase()
        return when {
            "403" in lower || "app check" in lower ->
                "Akses AI belum terverifikasi (App Check 403). Coba tutup dan buka ulang aplikasi."
            "overloaded" in lower || "503" in lower || "unavailable" in lower || "high demand" in lower ->
                "Server AI Google sedang padat sementara (503 Overloaded), bukan kuota habis. Tunggu 10-30 detik lalu ketuk Coba Lagi."
            "429" in lower || "quota" in lower || "resource_exhausted" in lower || "resource exhausted" in lower ->
                "Kuota harian AI sedang mencapai batas (429). Tunggu sebentar atau coba lagi setelah kuota reset."
            "unable to resolve host" in lower || "unknownhost" in lower || "network" in lower || "connection" in lower ->
                "Koneksi internet terputus. Pastikan Wi-Fi atau data seluler aktif lalu ketuk Coba Lagi."
            raw.isNotBlank() -> raw
            else -> "Gagal menganalisis foto rak. Silakan coba foto ulang dengan cahaya lebih terang."
        }
    }

    fun selectGoal(goal: ShoppingGoal) {
        _uiState.update { state ->
            val currentScreen = state.screenState
            if (currentScreen is ScanScreenState.Success && rawProducts.isNotEmpty()) {
                val reEvaluated = ShelfMathEngine.evaluate(
                    products = rawProducts,
                    goal = goal,
                    aiShelfSummary = aiSummary,
                    duplicateMergedCount = lastDuplicateMergedCount,
                    skippedObscuredCount = lastSkippedObscuredCount
                )
                state.copy(
                    selectedGoal = goal,
                    screenState = currentScreen.copy(analysis = reEvaluated)
                )
            } else {
                state.copy(selectedGoal = goal)
            }
        }
    }

    fun setOverlayVisible(visible: Boolean) {
        _uiState.update { it.copy(showOverlay = visible) }
    }

    fun setViewMode(mode: ComparisonViewMode) {
        _uiState.update { it.copy(viewMode = mode) }
    }

    fun setFilter(filter: ProductFilter) {
        _uiState.update { it.copy(activeFilter = filter) }
    }

    fun selectProduct(productId: String?) {
        _uiState.update { it.copy(selectedProductId = productId) }
    }

    fun openEditor(product: RawShelfProduct) {
        _uiState.update { it.copy(editingProduct = product) }
    }

    fun dismissEditor() {
        _uiState.update { it.copy(editingProduct = null) }
    }

    fun openProductDetail(productId: String) {
        _uiState.update {
            it.copy(
                detailProductId = productId,
                selectedProductId = productId,
                nutritionScanError = null
            )
        }
    }

    fun dismissProductDetail() {
        labelScanJob?.cancel()
        labelScanJob = null
        _uiState.update {
            it.copy(
                detailProductId = null,
                isScanningNutritionLabel = false,
                nutritionScanError = null
            )
        }
    }

    fun scanNutritionLabelUri(
        context: Context,
        productId: String,
        uri: Uri,
        onVerified: (RawShelfProduct) -> Unit = {}
    ) {
        val target = rawProducts.firstOrNull { it.id == productId } ?: return
        labelScanJob?.cancel()
        labelScanJob = viewModelScope.launch {
            _uiState.update {
                it.copy(isScanningNutritionLabel = true, nutritionScanError = null)
            }
            try {
                val bitmap = ImageUtils.loadOrientedBitmap(context, uri)
                    ?: throw IllegalStateException("Foto tabel gizi tidak dapat dibaca.")
                val scanned = repository.analyzeNutritionLabelImage(bitmap, target.name)

                var updatedProduct: RawShelfProduct? = null
                rawProducts = rawProducts.map { item ->
                    if (item.id == productId) {
                        val merged = item.copy(
                            sugarGPerPack = scanned.sugarGPerPack,
                            proteinGPerPack = scanned.proteinGPerPack,
                            caloriesKcalPerPack = scanned.caloriesKcalPerPack,
                            isNutritionEstimated = false,
                            isNutritionVerified = true,
                            nutritionSource = NutritionSource.SCANNED_LABEL,
                            nutritionDetails = scanned.details.copy(
                                barcode = item.nutritionDetails.barcode
                            )
                        )
                        updatedProduct = merged
                        merged
                    } else {
                        item
                    }
                }

                _uiState.update { state ->
                    val currentScreen = state.screenState
                    val nextScreen = if (currentScreen is ScanScreenState.Success) {
                        val reEvaluated = ShelfMathEngine.evaluate(
                            products = rawProducts,
                            goal = state.selectedGoal,
                            aiShelfSummary = aiSummary,
                            duplicateMergedCount = lastDuplicateMergedCount,
                            skippedObscuredCount = lastSkippedObscuredCount
                        )
                        currentScreen.copy(analysis = reEvaluated)
                    } else {
                        currentScreen
                    }
                    state.copy(
                        screenState = nextScreen,
                        isScanningNutritionLabel = false,
                        nutritionScanError = null
                    )
                }

                updatedProduct?.let(onVerified)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Nutrition label OCR failed", e)
                _uiState.update {
                    it.copy(
                        isScanningNutritionLabel = false,
                        nutritionScanError = mapFriendlyError(e)
                    )
                }
            }
        }
    }

    fun saveProductEdit(
        productId: String,
        newPriceIdr: Double,
        newNetValue: Double,
        newUnit: NetUnit,
        newCategory: ProductCategory? = null,
        newName: String? = null
    ) {
        if (newPriceIdr <= 0.0 || newNetValue <= 0.0) return

        rawProducts = rawProducts.map { item ->
            if (item.id == productId) {
                val resolvedCategory = newCategory ?: item.category
                val resolvedName = newName?.trim()?.takeIf { it.isNotBlank() } ?: item.name
                val sizeRatio = if (item.netContentValue > 0.0) {
                    newNetValue / item.netContentValue
                } else 1.0
                val sizeChanged = abs(sizeRatio - 1.0) > 0.01

                val edited = item.copy(
                    name = resolvedName,
                    priceIdr = newPriceIdr,
                    isPriceEstimated = false,
                    netContentValue = newNetValue,
                    netContentUnit = newUnit,
                    category = resolvedCategory,
                    isUserEdited = true
                )

                when {
                    !resolvedCategory.supportsNutrition -> {
                        edited.copy(
                            sugarGPerPack = 0.0,
                            proteinGPerPack = 0.0,
                            caloriesKcalPerPack = 0.0,
                            isNutritionEstimated = false,
                            isNutritionVerified = false,
                            nutritionSource = NutritionSource.NOT_APPLICABLE,
                            nutritionDetails = NutritionDetails()
                        )
                    }
                    // Preserve user-scanned back-of-pack label or Open Food Facts verification!
                    item.category.supportsNutrition &&
                        (item.nutritionSource == NutritionSource.SCANNED_LABEL ||
                            item.nutritionSource == NutritionSource.OPEN_FOOD_FACTS) -> {
                        if (sizeChanged) scaleNutritionProportionally(edited, sizeRatio) else edited
                    }
                    else -> {
                        val calibrated = IndonesianProductCatalog.calibrate(edited, cachedCloudProfiles)
                        if (calibrated.isNutritionVerified) {
                            calibrated
                        } else if (sizeChanged && item.category.supportsNutrition) {
                            scaleNutritionProportionally(
                                edited.copy(nutritionSource = NutritionSource.AI_ESTIMATE),
                                sizeRatio
                            )
                        } else {
                            edited.copy(
                                isNutritionEstimated = true,
                                isNutritionVerified = false,
                                nutritionSource = NutritionSource.AI_ESTIMATE
                            )
                        }
                    }
                }
            } else {
                item
            }
        }

        _uiState.update { state ->
            val currentScreen = state.screenState
            if (currentScreen is ScanScreenState.Success) {
                val updated = ShelfMathEngine.evaluate(
                    products = rawProducts,
                    goal = state.selectedGoal,
                    aiShelfSummary = aiSummary,
                    duplicateMergedCount = lastDuplicateMergedCount,
                    skippedObscuredCount = lastSkippedObscuredCount
                )
                state.copy(
                    screenState = currentScreen.copy(analysis = updated),
                    editingProduct = null,
                    selectedProductId = productId
                )
            } else {
                state.copy(editingProduct = null)
            }
        }
    }

    fun removeProduct(productId: String) {
        val remaining = rawProducts.filterNot { it.id == productId }
        rawProducts = remaining
        _uiState.update { state ->
            val currentScreen = state.screenState
            if (remaining.isEmpty()) {
                state.copy(
                    screenState = ScanScreenState.Idle,
                    selectedProductId = null,
                    editingProduct = null,
                    detailProductId = null,
                    activeFilter = ProductFilter.SEMUA
                )
            } else if (currentScreen is ScanScreenState.Success) {
                val updated = ShelfMathEngine.evaluate(
                    products = remaining,
                    goal = state.selectedGoal,
                    aiShelfSummary = aiSummary,
                    duplicateMergedCount = lastDuplicateMergedCount,
                    skippedObscuredCount = lastSkippedObscuredCount
                )
                state.copy(
                    screenState = currentScreen.copy(analysis = updated),
                    editingProduct = if (state.editingProduct?.id == productId) null else state.editingProduct,
                    detailProductId = if (state.detailProductId == productId) null else state.detailProductId,
                    selectedProductId = if (state.selectedProductId == productId) updated.winner?.product?.id else state.selectedProductId
                )
            } else {
                state.copy(editingProduct = null, detailProductId = null)
            }
        }
    }

    private fun scaleNutritionProportionally(product: RawShelfProduct, ratio: Double): RawShelfProduct {
        val safeRatio = ratio.coerceIn(0.05, 25.0)
        fun r1(v: Double): Double = ((v * safeRatio) * 10.0).roundToInt() / 10.0
        fun r0(v: Double): Double = (v * safeRatio).roundToInt().toDouble()
        val d = product.nutritionDetails
        return product.copy(
            sugarGPerPack = r1(product.sugarGPerPack),
            proteinGPerPack = r1(product.proteinGPerPack),
            caloriesKcalPerPack = r0(product.caloriesKcalPerPack),
            nutritionDetails = d.copy(
                fatGPerPack = d.fatGPerPack?.let(::r1),
                saturatedFatGPerPack = d.saturatedFatGPerPack?.let(::r1),
                carbsGPerPack = d.carbsGPerPack?.let(::r1),
                sodiumMgPerPack = d.sodiumMgPerPack?.let(::r0),
                fiberGPerPack = d.fiberGPerPack?.let(::r1),
                servingsPerPack = d.servingsPerPack?.let(::r1)
            )
        )
    }

    fun resetToCapture() {
        activeAnalysisJob?.cancel()
        activeAnalysisJob = null
        labelScanJob?.cancel()
        labelScanJob = null
        offEnrichmentJob?.cancel()
        offEnrichmentJob = null
        rawProducts = emptyList()
        aiSummary = ""
        lastDuplicateMergedCount = 0
        lastSkippedObscuredCount = 0
        lastBitmap = null
        _uiState.update {
            it.copy(
                screenState = ScanScreenState.Idle,
                selectedProductId = null,
                editingProduct = null,
                detailProductId = null,
                activeFilter = ProductFilter.SEMUA,
                isScanningNutritionLabel = false,
                nutritionScanError = null
            )
        }
    }
}
