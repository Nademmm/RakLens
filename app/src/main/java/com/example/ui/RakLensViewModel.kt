package com.example.ui

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.annotation.DrawableRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ImageUtils
import com.example.data.OnDeviceShelfMlAnalyzer
import com.example.data.OpenFoodFactsClient
import com.example.data.ProductCatalogRepository
import com.example.data.ShelfScannerRepository
import com.example.data.local.LocalRakLensRepository
import com.example.domain.IndonesianProductCatalog
import com.example.domain.NonFoodIndonesianCatalog
import com.example.domain.ShelfMathEngine
import com.example.domain.ShelfProductPostProcessor
import com.example.model.AppLanguage
import com.example.model.BoundingBox
import com.example.model.ComparisonViewMode
import com.example.model.DietPreferences
import com.example.model.NetUnit
import com.example.model.NutritionDetails
import com.example.model.NutritionSource
import com.example.model.ProductCategory
import com.example.model.ProductFilter
import com.example.model.RawShelfProduct
import com.example.model.RetailCurrency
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
        val analysis: ShelfAnalysisResult,
        val scanSessionId: String = java.util.UUID.randomUUID().toString()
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
    val selectedUnitFilter: NetUnit? = null,
    val selectedProductId: String? = null,
    val editingProduct: RawShelfProduct? = null,
    val detailProductId: String? = null,
    val isScanningNutritionLabel: Boolean = false,
    val nutritionScanError: String? = null,
    val barcode: BarcodeUiState = BarcodeUiState.Idle,
    val barcodeResult: BarcodeResult? = null,
    val photoQualityAdvice: String? = null,
    val isRescanningRegion: Boolean = false,
    val showManualAddSheet: Boolean = false,
    val isCompareMode: Boolean = false,
    val compareProductIds: List<String> = emptyList(),
    val shelfSearchQuery: String = ""
)

class RakLensViewModel(
    private val repository: ShelfScannerRepository = ShelfScannerRepository(),
    private val catalogRepository: ProductCatalogRepository? = null,
    private val localRepository: LocalRakLensRepository? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow(RakLensUiState())
    val uiState: StateFlow<RakLensUiState> = _uiState.asStateFlow()

    private var rawProducts: List<RawShelfProduct> = emptyList()
    private var aiSummary: String = ""
    private var lastDuplicateMergedCount: Int = 0
    private var lastSkippedObscuredCount: Int = 0
    private var lastOnDeviceMatchedCount: Int = 0
    private var lastLlmCallsMade: Int = 0
    private var lastModelUsed: String = ""
    private var activeDietPreferences: DietPreferences = DietPreferences()
    private var activeLanguage: AppLanguage = AppLanguage.EN
    private var activeCurrencyOverride: RetailCurrency? = null
    private var lastDetectedCurrency: RetailCurrency = RetailCurrency.IDR
    private var lastTelemetryScanId: String = ""
    private var lastBitmap: Bitmap? = null
    private var cachedCloudProfiles: List<IndonesianProductCatalog.NutritionProfile> = emptyList()
    private var bundledOffProfiles: List<IndonesianProductCatalog.NutritionProfile> = emptyList()
    private var activeAnalysisJob: Job? = null
    private var labelScanJob: Job? = null
    private var offEnrichmentJob: Job? = null
    private var regionRescanJob: Job? = null

    private fun resolvedCurrency(): RetailCurrency = activeCurrencyOverride ?: lastDetectedCurrency

    private fun displayProductsForCurrency(products: List<RawShelfProduct>): List<RawShelfProduct> {
        val target = resolvedCurrency()
        if (target == lastDetectedCurrency) return products
        return products.map { p ->
            p.copy(priceIdr = RetailCurrency.convert(p.priceIdr, lastDetectedCurrency, target))
        }
    }

    fun updateLocaleSettings(language: AppLanguage, currencyOverride: RetailCurrency?) {
        val changed = activeLanguage != language || activeCurrencyOverride != currencyOverride
        activeLanguage = language
        activeCurrencyOverride = currencyOverride
        if (!changed || rawProducts.isEmpty()) return
        _uiState.update { state ->
            val current = state.screenState as? ScanScreenState.Success ?: return@update state
            val reEvaluated = ShelfMathEngine.evaluate(
                products = displayProductsForCurrency(rawProducts),
                goal = state.selectedGoal,
                aiShelfSummary = aiSummary,
                duplicateMergedCount = lastDuplicateMergedCount,
                skippedObscuredCount = lastSkippedObscuredCount,
                onDeviceMatchedCount = lastOnDeviceMatchedCount,
                llmCallsMade = lastLlmCallsMade,
                modelUsed = lastModelUsed,
                dietPreferences = activeDietPreferences,
                currency = resolvedCurrency(),
                lang = activeLanguage
            )
            state.copy(screenState = current.copy(analysis = reEvaluated))
        }
    }

    private fun allCatalogProfiles(): List<IndonesianProductCatalog.NutritionProfile> =
        if (bundledOffProfiles.isEmpty()) cachedCloudProfiles else cachedCloudProfiles + bundledOffProfiles

    fun setBundledOffProfiles(profiles: List<IndonesianProductCatalog.NutritionProfile>) {
        if (profiles.isNotEmpty()) {
            bundledOffProfiles = profiles
        }
    }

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

    fun analyzeImageUri(
        context: Context,
        uri: Uri,
        onAnalysisSucceeded: () -> Unit = {}
    ) {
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
                analyzeBitmapInternal(bitmap, onAnalysisSucceeded)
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

    fun onBarcodeDetected(code: String) {
        val clean = code.trim()
        if (clean.isBlank()) return
        _uiState.update { it.copy(barcode = BarcodeUiState.Looking(clean)) }
        viewModelScope.launch {
            val catalogMatch = IndonesianProductCatalog.findByBarcode(clean, allCatalogProfiles())
            if (catalogMatch != null) {
                val draft = buildBarcodeDraftFromProfile(clean, catalogMatch)
                _uiState.update { it.copy(barcode = BarcodeUiState.NeedsInput(draft)) }
                return@launch
            }
            val nonFoodMatch = NonFoodIndonesianCatalog.findByBarcode(clean)
            if (nonFoodMatch != null) {
                val draft = buildBarcodeDraftFromNonFood(clean, nonFoodMatch)
                _uiState.update { it.copy(barcode = BarcodeUiState.NeedsInput(draft)) }
                return@launch
            }
            val next: BarcodeUiState = when (val outcome = repository.lookupBarcode(clean)) {
                is OpenFoodFactsClient.BarcodeOutcome.Found -> {
                    val info = outcome.info
                    val draft = buildBarcodeDraftFromOff(info) ?: run {
                        // Cross-match OFF product name/brand against verified Indonesian BPOM catalog
                        val guessedUnit = info.netUnit?.takeIf { it != NetUnit.PCS } ?: NetUnit.ML
                        val bpomFallback = IndonesianProductCatalog.findMatch(
                            brand = info.brand,
                            name = info.name,
                            unit = guessedUnit,
                            cloudEntries = allCatalogProfiles()
                        ) ?: IndonesianProductCatalog.findMatch(
                            brand = info.brand,
                            name = info.name,
                            unit = if (guessedUnit == NetUnit.ML) NetUnit.G else NetUnit.ML,
                            cloudEntries = allCatalogProfiles()
                        )
                        bpomFallback?.let { profile ->
                            buildBarcodeDraftFromProfile(clean, profile).copy(
                                brand = info.brand,
                                name = info.name.ifBlank { profile.canonicalName },
                                netValue = info.netValue
                            )
                        }
                    }
                    if (draft != null) {
                        BarcodeUiState.NeedsInput(draft)
                    } else {
                        BarcodeUiState.Message(
                            title = "Data gizi belum tersedia",
                            body = "Produk \"${info.name}\" dikenali, tetapi belum ada data gizi terverifikasi untuknya. Gunakan scan foto rak atau foto tabel gizi di kemasan."
                        )
                    }
                }
                OpenFoodFactsClient.BarcodeOutcome.NotFound -> BarcodeUiState.Message(
                    title = "Barcode belum terdaftar",
                    body = "Barcode $clean belum ada di katalog RakLens maupun Open Food Facts. Coba scan foto rak produk ini."
                )
                OpenFoodFactsClient.BarcodeOutcome.Failed -> BarcodeUiState.Message(
                    title = "Gagal mencari barcode",
                    body = "Koneksi ke database produk bermasalah. Periksa internet lalu scan barcode lagi."
                )
            }
            _uiState.update { it.copy(barcode = next) }
        }
    }

    fun confirmBarcodeProduct(priceIdr: Double, netValue: Double, unit: NetUnit) {
        val draft = (_uiState.value.barcode as? BarcodeUiState.NeedsInput)?.draft ?: return
        val basePrice = RetailCurrency.convert(priceIdr, resolvedCurrency(), lastDetectedCurrency)
        val product = buildBarcodeProduct(draft, basePrice, netValue, unit, repository::applyOpenFoodFacts)
        if (product == null) {
            val isEn = activeLanguage == AppLanguage.EN
            _uiState.update {
                it.copy(
                    barcode = BarcodeUiState.Message(
                        title = if (isEn) "Invalid input" else "Data belum valid",
                        body = if (isEn) {
                            "Price and net content must be greater than 0 and the unit must match the product nutrition."
                        } else {
                            "Harga dan isi bersih harus lebih dari 0 dan satuannya sesuai data gizi produk."
                        }
                    )
                )
            }
            return
        }
        val analysis = evaluateCurrentShelf(listOf(product), _uiState.value.selectedGoal)
        val item = analysis.rankedProducts.firstOrNull() ?: return
        _uiState.update {
            it.copy(
                barcode = BarcodeUiState.Idle,
                barcodeResult = BarcodeResult(item = item, analysis = analysis)
            )
        }
    }

    fun dismissBarcodeFlow() {
        _uiState.update { it.copy(barcode = BarcodeUiState.Idle) }
    }

    fun dismissBarcodeResult() {
        _uiState.update { it.copy(barcodeResult = null) }
    }

    /** Adds the currently viewed barcode product directly into the active shelf comparison. */
    fun addBarcodeResultToActiveShelf(onResult: (String) -> Unit = {}) {
        val product = _uiState.value.barcodeResult?.item?.product ?: return
        val currentScreen = _uiState.value.screenState as? ScanScreenState.Success ?: return
        val alreadyExists = rawProducts.any { it.id == product.id }
        if (alreadyExists) {
            _uiState.update { it.copy(barcodeResult = null, selectedProductId = product.id) }
            onResult("\"${product.name}\" sudah ada di daftar perbandingan rak.")
            return
        }
        val uniqueProduct = product.copy(
            box2d = BoundingBox(ymin = 420, xmin = 320, ymax = 580, xmax = 680)
        )
        rawProducts = rawProducts + uniqueProduct
        _uiState.update { state ->
            val updated = evaluateCurrentShelf(rawProducts, state.selectedGoal)
            state.copy(
                screenState = currentScreen.copy(analysis = updated),
                barcodeResult = null,
                selectedProductId = uniqueProduct.id,
                activeFilter = ProductFilter.SEMUA
            )
        }
        onResult("\"${uniqueProduct.name}\" ditambahkan ke perbandingan rak.")
    }

    fun toggleCompareMode() {
        _uiState.update { state ->
            val next = !state.isCompareMode
            state.copy(
                isCompareMode = next,
                compareProductIds = if (next) emptyList() else emptyList()
            )
        }
    }

    fun toggleCompareProduct(productId: String) {
        _uiState.update { state ->
            val current = state.compareProductIds
            val updated = when {
                productId in current -> current - productId
                current.size >= 2 -> listOf(current.last(), productId)
                else -> current + productId
            }
            state.copy(compareProductIds = updated)
        }
    }

    fun clearCompareSelection() {
        _uiState.update { it.copy(isCompareMode = false, compareProductIds = emptyList()) }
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

    private suspend fun analyzeBitmapInternal(
        bitmap: Bitmap,
        onAnalysisSucceeded: () -> Unit = {}
    ) {
        lastBitmap = bitmap
        val qualityReport = OnDeviceShelfMlAnalyzer.assessPhotoQuality(bitmap)
        _uiState.update {
            it.copy(
                screenState = ScanScreenState.Loading(
                    previewBitmap = bitmap,
                    stageText = "Mendeteksi produk di rak...",
                    stageIndex = 0
                ),
                selectedProductId = null,
                editingProduct = null,
                activeFilter = ProductFilter.SEMUA,
                photoQualityAdvice = qualityReport.adviceText,
                isRescanningRegion = false,
                showManualAddSheet = false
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
                cloudProfiles = allCatalogProfiles(),
                language = activeLanguage,
                currencyOverride = activeCurrencyOverride
            ) { stage ->
                val idx = when {
                    stage.contains("label harga", ignoreCase = true) ||
                        stage.contains("takaran", ignoreCase = true) ||
                        stage.contains("price tags", ignoreCase = true) -> 1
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
            val durationMs = System.currentTimeMillis() - startMs
            Log.d(TAG, "Shelf analysis completed in ${durationMs}ms (model=${response.modelUsed}, llmCalls=${response.llmCallsMade}, onDevice=${response.onDeviceMatchedCount})")

            localRepository?.let { repo ->
                runCatching {
                    lastTelemetryScanId = repo.recordScanTelemetry(
                        totalProducts = response.products.size,
                        onDeviceMatchedCount = response.onDeviceMatchedCount,
                        llmResolvedCount = (response.products.size - response.onDeviceMatchedCount).coerceAtLeast(0),
                        llmCallsMade = response.llmCallsMade,
                        modelUsed = response.modelUsed.ifBlank { "cloud-ai" },
                        detectorBoxesFound = response.detectorBoxesFound,
                        durationMs = durationMs
                    )
                }.onFailure { err ->
                    Log.w(TAG, "Telemetry write skipped: ${err.message}")
                }
            }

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
            lastOnDeviceMatchedCount = response.onDeviceMatchedCount
            lastLlmCallsMade = response.llmCallsMade
            lastModelUsed = response.modelUsed
            lastDetectedCurrency = RetailCurrency.inferActualCurrency(
                prices = response.products.map { it.priceIdr },
                priceEvidences = response.products.map { it.priceEvidence },
                hintCurrency = response.detectedCurrency
            )
            val currentGoal = _uiState.value.selectedGoal
            val evaluated = ShelfMathEngine.evaluate(
                products = displayProductsForCurrency(rawProducts),
                goal = currentGoal,
                aiShelfSummary = aiSummary,
                duplicateMergedCount = lastDuplicateMergedCount,
                skippedObscuredCount = lastSkippedObscuredCount,
                onDeviceMatchedCount = lastOnDeviceMatchedCount,
                llmCallsMade = lastLlmCallsMade,
                modelUsed = lastModelUsed,
                dietPreferences = activeDietPreferences,
                currency = resolvedCurrency(),
                lang = activeLanguage
            )

            _uiState.update {
                it.copy(
                    screenState = ScanScreenState.Success(
                        bitmap = bitmap,
                        analysis = evaluated
                    ),
                    selectedProductId = evaluated.winner?.product?.id,
                    selectedUnitFilter = null,
                    shelfSearchQuery = ""
                )
            }
            onAnalysisSucceeded()

            // Enrich remaining unverified edible SKUs quietly in the background without blocking scan UI
            offEnrichmentJob?.cancel()
            offEnrichmentJob = viewModelScope.launch {
                val enriched = repository.enrichProductsWithOpenFoodFacts(rawProducts, bitmap) ?: return@launch
                val enrichedById = enriched.associateBy { it.id }
                val newlyVerified = mutableListOf<RawShelfProduct>()
                rawProducts = rawProducts.map { current ->
                    val candidate = enrichedById[current.id]
                    if (candidate != null && !current.isUserEdited && !current.isNutritionVerified && candidate.isNutritionVerified) {
                        newlyVerified.add(candidate)
                        candidate
                    } else {
                        current
                    }
                }
                newlyVerified.forEach { verifiedItem ->
                    repository.persistVerifiedNutritionToMlIndex(verifiedItem)
                }
                _uiState.update { state ->
                    val currentScreen = state.screenState
                    if (currentScreen is ScanScreenState.Success && currentScreen.bitmap === bitmap) {
                        val updated = evaluateCurrentShelf(rawProducts, state.selectedGoal)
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

    private fun evaluateCurrentShelf(
        products: List<RawShelfProduct>,
        goal: ShoppingGoal
    ): ShelfAnalysisResult = ShelfMathEngine.evaluate(
        products = displayProductsForCurrency(products),
        goal = goal,
        aiShelfSummary = aiSummary,
        duplicateMergedCount = lastDuplicateMergedCount,
        skippedObscuredCount = lastSkippedObscuredCount,
        onDeviceMatchedCount = lastOnDeviceMatchedCount,
        llmCallsMade = lastLlmCallsMade,
        modelUsed = lastModelUsed,
        dietPreferences = activeDietPreferences,
        currency = resolvedCurrency(),
        lang = activeLanguage
    )

    private fun mapFriendlyError(e: Exception): String {
        val raw = e.localizedMessage.orEmpty()
        val lower = raw.lowercase()
        val isEn = activeLanguage == AppLanguage.EN
        return when {
            "403" in lower || "app check" in lower -> if (isEn) {
                "AI access not verified yet (App Check 403). Close and reopen the app."
            } else {
                "Akses AI belum terverifikasi (App Check 403). Coba tutup dan buka ulang aplikasi."
            }
            "overloaded" in lower || "503" in lower || "unavailable" in lower || "high demand" in lower -> if (isEn) {
                "Google AI servers are temporarily busy (503 Overloaded), not out of quota. Wait 10-30s and tap Retry."
            } else {
                "Server AI Google sedang padat sementara (503 Overloaded), bukan kuota habis. Tunggu 10-30 detik lalu ketuk Coba Lagi."
            }
            "429" in lower || "quota" in lower || "resource_exhausted" in lower || "resource exhausted" in lower -> if (isEn) {
                "AI rate/quota limit reached (429). Wait a moment and retry."
            } else {
                "Kuota harian AI sedang mencapai batas (429). Tunggu sebentar atau coba lagi setelah kuota reset."
            }
            "unable to resolve host" in lower || "unknownhost" in lower || "network" in lower || "connection" in lower -> if (isEn) {
                "No internet connection. Check Wi-Fi or mobile data and tap Retry."
            } else {
                "Koneksi internet terputus. Pastikan Wi-Fi atau data seluler aktif lalu ketuk Coba Lagi."
            }
            raw.isNotBlank() -> raw
            else -> if (isEn) {
                "Failed to analyze shelf photo. Try taking a clearer photo with brighter lighting."
            } else {
                "Gagal menganalisis foto rak. Silakan coba foto ulang dengan cahaya lebih terang."
            }
        }
    }

    fun selectGoal(goal: ShoppingGoal) {
        _uiState.update { state ->
            val currentScreen = state.screenState
            if (currentScreen is ScanScreenState.Success && rawProducts.isNotEmpty()) {
                val reEvaluated = evaluateCurrentShelf(rawProducts, goal)
                state.copy(
                    selectedGoal = goal,
                    screenState = currentScreen.copy(analysis = reEvaluated)
                )
            } else {
                state.copy(selectedGoal = goal)
            }
        }
    }

    fun updateDietPreferences(preferences: DietPreferences) {
        if (activeDietPreferences == preferences) return
        activeDietPreferences = preferences
        _uiState.update { state ->
            val currentScreen = state.screenState
            if (currentScreen is ScanScreenState.Success && rawProducts.isNotEmpty()) {
                val reEvaluated = evaluateCurrentShelf(rawProducts, state.selectedGoal)
                state.copy(screenState = currentScreen.copy(analysis = reEvaluated))
            } else {
                state
            }
        }
    }

    fun updateShelfSearchQuery(query: String) {
        _uiState.update { it.copy(shelfSearchQuery = query.take(60)) }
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

    fun setUnitFilter(unit: NetUnit?) {
        _uiState.update { it.copy(selectedUnitFilter = unit) }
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
                        val reEvaluated = evaluateCurrentShelf(rawProducts, state.selectedGoal)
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

                updatedProduct?.let { verified ->
                    repository.persistVerifiedNutritionToMlIndex(verified)
                    onVerified(verified)
                }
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

        val previousItem = rawProducts.firstOrNull { it.id == productId }
        if (previousItem != null && localRepository != null) {
            val nameChanged = !newName.isNullOrBlank() && !newName.trim().equals(previousItem.name.trim(), ignoreCase = true)
            viewModelScope.launch {
                runCatching {
                    localRepository.incrementScanUserCorrection(lastTelemetryScanId)
                    if (nameChanged) {
                        localRepository.invalidateVisualEmbeddingsForProduct(
                            brand = previousItem.brand,
                            name = previousItem.name,
                            netValue = previousItem.netContentValue,
                            unit = previousItem.netContentUnit.symbol
                        )
                        repository.invalidateVisualIndexCache()
                    }
                }
            }
        }

        val baseNewPrice = RetailCurrency.convert(newPriceIdr, resolvedCurrency(), lastDetectedCurrency)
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
                    priceIdr = baseNewPrice,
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
                        val calibrated = IndonesianProductCatalog.calibrate(edited, allCatalogProfiles())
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

        val updatedItem = rawProducts.firstOrNull { it.id == productId }
        val activeBmp = lastBitmap
        if (updatedItem != null && activeBmp != null && !activeBmp.isRecycled) {
            viewModelScope.launch {
                repository.learnSingleProductFromBitmap(activeBmp, updatedItem)
            }
        }

        _uiState.update { state ->
            val currentScreen = state.screenState
            if (currentScreen is ScanScreenState.Success) {
                val updated = evaluateCurrentShelf(rawProducts, state.selectedGoal)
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

    /**
     * Phase 5 anti-poisoning safeguard: invalidates bad local visual embeddings for a misrecognized
     * product, increments correction telemetry, and opens the product editor for immediate fix.
     */
    fun reportWrongRecognition(
        product: RawShelfProduct,
        onReported: (String) -> Unit = {}
    ) {
        if (localRepository != null) {
            viewModelScope.launch {
                runCatching {
                    localRepository.invalidateVisualEmbeddingsForProduct(
                        brand = product.brand,
                        name = product.name,
                        netValue = product.netContentValue,
                        unit = product.netContentUnit.symbol
                    )
                    repository.invalidateVisualIndexCache()
                    localRepository.incrementScanUserCorrection(lastTelemetryScanId)
                }
            }
        }
        _uiState.update {
            it.copy(
                detailProductId = null,
                editingProduct = product
            )
        }
        onReported("Sidik jari ML untuk \"${product.name}\" direset. Silakan koreksi nama atau harga produk.")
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
                val updated = evaluateCurrentShelf(remaining, state.selectedGoal)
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

    fun openManualAddSheet() {
        _uiState.update { it.copy(showManualAddSheet = true) }
    }

    fun dismissManualAddSheet() {
        _uiState.update { it.copy(showManualAddSheet = false) }
    }

    fun addManualProduct(
        name: String,
        priceIdr: Double,
        netValue: Double,
        unit: NetUnit,
        category: ProductCategory,
        onAdded: (String) -> Unit = {}
    ) {
        val cleanName = name.trim()
        if (cleanName.length < 2 || !priceIdr.isFinite() || priceIdr <= 0.0 || !netValue.isFinite() || netValue <= 0.0) {
            return
        }
        val brandGuess = cleanName.split(Regex("\\s+")).firstOrNull().orEmpty()
        val id = "manual_${System.currentTimeMillis()}"
        val basePrice = RetailCurrency.convert(priceIdr, resolvedCurrency(), lastDetectedCurrency)
        val draft = RawShelfProduct(
            id = id,
            name = cleanName,
            priceIdr = basePrice,
            isPriceEstimated = false,
            netContentValue = netValue,
            netContentUnit = unit,
            promoLabelSeen = null,
            sugarGPerPack = 0.0,
            proteinGPerPack = 0.0,
            caloriesKcalPerPack = 0.0,
            isNutritionEstimated = category.supportsNutrition,
            box2d = BoundingBox(ymin = 420, xmin = 320, ymax = 580, xmax = 680),
            shortInsight = if (activeLanguage == AppLanguage.EN) "Added manually by user." else "Ditambahkan manual oleh pengguna.",
            isUserEdited = true,
            brand = brandGuess,
            category = category
        )
        val processedItem = ShelfProductPostProcessor.calibrateAndValidateNutrition(
            ShelfProductPostProcessor.classifyCategory(draft),
            allCatalogProfiles()
        )

        rawProducts = rawProducts + processedItem
        _uiState.update { state ->
            val currentScreen = state.screenState
            if (currentScreen is ScanScreenState.Success) {
                val updated = evaluateCurrentShelf(rawProducts, state.selectedGoal)
                state.copy(
                    screenState = currentScreen.copy(analysis = updated),
                    showManualAddSheet = false,
                    selectedProductId = processedItem.id,
                    activeFilter = ProductFilter.SEMUA
                )
            } else {
                state.copy(showManualAddSheet = false)
            }
        }
        onAdded("Produk \"${processedItem.name}\" ditambahkan ke perbandingan.")

        // Trigger background Open Food Facts lookup if edible & not yet in BPOM catalog
        if (processedItem.category.supportsNutrition && !processedItem.isNutritionVerified) {
            viewModelScope.launch {
                val enriched = repository.enrichProductsWithOpenFoodFacts(listOf(processedItem), null) ?: return@launch
                val updatedItem = enriched.firstOrNull() ?: return@launch
                if (!updatedItem.isNutritionVerified) return@launch
                rawProducts = rawProducts.map { if (it.id == processedItem.id) updatedItem else it }
                _uiState.update { state ->
                    val screen = state.screenState as? ScanScreenState.Success ?: return@update state
                    val reEvaluated = evaluateCurrentShelf(rawProducts, state.selectedGoal)
                    state.copy(screenState = screen.copy(analysis = reEvaluated))
                }
            }
        }
    }

    fun rescanMissedRegion(
        region: BoundingBox,
        onResult: (String) -> Unit
    ) {
        val currentScreen = _uiState.value.screenState as? ScanScreenState.Success ?: return
        regionRescanJob?.cancel()
        regionRescanJob = viewModelScope.launch {
            _uiState.update { it.copy(isRescanningRegion = true) }
            try {
                val addedProducts = repository.rescanShelfRegion(
                    fullBitmap = currentScreen.bitmap,
                    selectedRegion = region,
                    existingProducts = rawProducts,
                    cloudProfiles = allCatalogProfiles()
                )
                if (addedProducts.isEmpty()) {
                    _uiState.update { it.copy(isRescanningRegion = false) }
                    onResult("Tidak ditemukan produk baru di area yang ditandai. Kamu bisa tambah manual.")
                    return@launch
                }

                rawProducts = rawProducts + addedProducts
                val newestId = addedProducts.first().id
                _uiState.update { state ->
                    val screen = state.screenState as? ScanScreenState.Success
                    if (screen != null && screen.bitmap === currentScreen.bitmap) {
                        val updated = evaluateCurrentShelf(rawProducts, state.selectedGoal)
                        state.copy(
                            screenState = screen.copy(analysis = updated),
                            isRescanningRegion = false,
                            selectedProductId = newestId,
                            activeFilter = ProductFilter.SEMUA
                        )
                    } else {
                        state.copy(isRescanningRegion = false)
                    }
                }
                onResult("Berhasil menambahkan ${addedProducts.size} produk baru dari area pilihan.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Region rescan failed", e)
                _uiState.update { it.copy(isRescanningRegion = false) }
                onResult(mapFriendlyError(e))
            }
        }
    }

    fun resetToCapture() {
        activeAnalysisJob?.cancel()
        activeAnalysisJob = null
        labelScanJob?.cancel()
        labelScanJob = null
        offEnrichmentJob?.cancel()
        offEnrichmentJob = null
        regionRescanJob?.cancel()
        regionRescanJob = null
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
                nutritionScanError = null,
                photoQualityAdvice = null,
                isRescanningRegion = false,
                showManualAddSheet = false,
                isCompareMode = false,
                compareProductIds = emptyList()
            )
        }
    }
}
