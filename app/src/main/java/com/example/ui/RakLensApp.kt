package com.example.ui

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.CenterFocusWeak
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ACTION_SHORTCUT_SCAN_BARCODE
import com.example.ACTION_SHORTCUT_SCAN_SHELF
import com.example.R
import com.example.auth.authStateFlow
import com.example.auth.signOut
import com.example.data.ImageUtils
import com.example.data.ProductCatalogRepository
import com.example.data.ShareCardRenderer
import com.example.data.ShelfCloudRepository
import com.example.data.AiProviderConfig
import com.example.data.OpenAiCompatibleVisionClient
import com.example.data.ShelfScannerRepository
import com.example.data.local.LocalRakLensRepository
import com.example.data.local.RakLensDatabase
import com.example.data.ml.BundledMlSeedLoader
import com.example.data.ml.CommunityVisualIndexSyncRepository
import com.example.data.ml.GeminiNanoAvailability
import com.example.data.ml.OnDeviceGeminiNanoClient
import com.example.data.ml.OnDeviceHybridShelfRecognizer
import com.example.data.ml.OnDeviceShelfDetector
import com.example.data.ml.OnDeviceVisualEmbedder
import com.example.domain.NonFoodIndonesianCatalog
import com.example.domain.ShelfMathEngine
import com.example.model.AppLanguage
import com.example.model.ComparisonViewMode
import com.example.model.DietPreferences
import com.example.model.ProductFilter
import com.example.model.RetailCurrency
import com.example.model.ShelfAnalysisResult
import com.example.ui.i18n.AppStrings
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.auth.AuthScreen
import com.example.ui.components.BarcodeInputDialog
import com.example.ui.components.BarcodeLookingDialog
import com.example.ui.components.BarcodeMessageDialog
import com.example.ui.components.CaptureHomeView
import com.example.ui.components.CompactComparisonTable
import com.example.ui.components.CompareProductsSheet
import com.example.ui.components.ComparisonSectionHeader
import com.example.ui.components.DeleteAccountOrDataDialog
import com.example.ui.components.DietPreferencesSheet
import com.example.ui.components.EditProductSheet
import com.example.ui.components.FavoritesTabScreen
import com.example.ui.components.HeroVerdictCard
import com.example.ui.components.HistoryTabScreen
import com.example.ui.components.InAppShelfCameraDialog
import com.example.ui.components.ManualAddProductSheet
import com.example.ui.components.MlDiagnosticsSheet
import com.example.ui.components.OnboardingDialog
import com.example.ui.components.PriceHistoryAnalyzer
import com.example.ui.components.PriceHistorySheet
import com.example.ui.components.PrivacyPolicyDialog
import com.example.ui.components.ProductDetailSheet
import com.example.ui.components.ProductFilterBar
import com.example.ui.components.ProfileSheet
import com.example.ui.components.RankedProductCard
import com.example.ui.components.ScanErrorView
import com.example.ui.components.SettingsSheet
import com.example.ui.components.ShelfProductSearchBar
import com.example.ui.components.SpatialShelfViewer
import com.example.ui.components.StagedLoadingView
import com.example.ui.components.SugarDiarySheet
import com.example.ui.components.TopControlBar
import com.example.ui.components.filterRankedProducts
import com.example.ui.theme.RakLensThemeTokens
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.io.File

// Set true when ready to require Google Sign-In before entering the app.
private const val REQUIRE_LOGIN_GATE = false

private fun logFlow(event: String) {
    runCatching { Log.i("RakLensFlow", event) }
}

private enum class RakLensTab(val label: String) {
    SCAN("Scan Rak"),
    HISTORY("Riwayat"),
    FAVORITES("Favorit")
}

@Composable
fun RakLensApp(
    darkTheme: Boolean = false,
    onToggleDarkTheme: (Boolean) -> Unit = {},
    appLanguage: AppLanguage = AppLanguage.EN,
    onChangeLanguage: (AppLanguage) -> Unit = {},
    currencyOverride: RetailCurrency? = null,
    onChangeCurrencyOverride: (RetailCurrency?) -> Unit = {},
    dietPreferences: DietPreferences = DietPreferences(),
    onUpdateDietPreferences: (DietPreferences) -> Unit = {},
    shoppingBudgetIdr: Double = 0.0,
    onUpdateShoppingBudget: (Double) -> Unit = {},
    showOnboarding: Boolean = false,
    onDismissOnboarding: () -> Unit = {},
    shareVisualEmbeddingsOptIn: Boolean = false,
    onToggleShareVisualEmbeddings: (Boolean) -> Unit = {},
    initialShortcutAction: String? = null
) {
    val currentUser by remember { Firebase.auth.authStateFlow() }
        .collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)

    var showOptionalAuth by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(currentUser?.uid) {
        if (currentUser != null) {
            showOptionalAuth = false
        }
    }

    val user = currentUser
    CompositionLocalProvider(LocalAppLanguage provides appLanguage) {
        if (user == null && (REQUIRE_LOGIN_GATE || showOptionalAuth)) {
            AuthScreen(
                onAuthSuccess = { showOptionalAuth = false },
                darkTheme = darkTheme,
                onToggleDarkTheme = onToggleDarkTheme,
                onContinueWithoutLogin = if (REQUIRE_LOGIN_GATE) null else ({ showOptionalAuth = false })
            )
        } else {
            key(user?.uid ?: "guest") {
                RakLensMainShell(
                    user = user,
                    darkTheme = darkTheme,
                    onToggleDarkTheme = onToggleDarkTheme,
                    appLanguage = appLanguage,
                    onChangeLanguage = onChangeLanguage,
                    currencyOverride = currencyOverride,
                    onChangeCurrencyOverride = onChangeCurrencyOverride,
                    dietPreferences = dietPreferences,
                    onUpdateDietPreferences = onUpdateDietPreferences,
                    shoppingBudgetIdr = shoppingBudgetIdr,
                    onUpdateShoppingBudget = onUpdateShoppingBudget,
                    showOnboarding = showOnboarding,
                    onDismissOnboarding = onDismissOnboarding,
                    shareVisualEmbeddingsOptIn = shareVisualEmbeddingsOptIn,
                    onToggleShareVisualEmbeddings = onToggleShareVisualEmbeddings,
                    initialShortcutAction = initialShortcutAction,
                    onRequestSignIn = { showOptionalAuth = true }
                )
            }
        }
    }
}

@Composable
private fun RakLensMainShell(
    user: FirebaseUser?,
    darkTheme: Boolean,
    onToggleDarkTheme: (Boolean) -> Unit,
    appLanguage: AppLanguage,
    onChangeLanguage: (AppLanguage) -> Unit,
    currencyOverride: RetailCurrency?,
    onChangeCurrencyOverride: (RetailCurrency?) -> Unit,
    dietPreferences: DietPreferences,
    onUpdateDietPreferences: (DietPreferences) -> Unit,
    shoppingBudgetIdr: Double,
    onUpdateShoppingBudget: (Double) -> Unit,
    showOnboarding: Boolean,
    onDismissOnboarding: () -> Unit,
    shareVisualEmbeddingsOptIn: Boolean,
    onToggleShareVisualEmbeddings: (Boolean) -> Unit,
    initialShortcutAction: String?,
    onRequestSignIn: () -> Unit
) {
    val colors = RakLensThemeTokens.colors
    val haptics = LocalHapticFeedback.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val sessionKey = user?.uid ?: "guest"
    val cloudRepository = remember(sessionKey, context) { ShelfCloudRepository(context) }
    val catalogRepository = remember(context) { ProductCatalogRepository(context) }
    val localRepository = remember(context) {
        LocalRakLensRepository(RakLensDatabase.getInstance(context).dao())
    }
    val visualEmbedder = remember(context) { OnDeviceVisualEmbedder(context) }
    val shelfDetector = remember(context) { OnDeviceShelfDetector(context) }
    val geminiNanoClient = remember { OnDeviceGeminiNanoClient() }
    val hybridRecognizer = remember(visualEmbedder, shelfDetector, geminiNanoClient) {
        OnDeviceHybridShelfRecognizer(
            embedder = visualEmbedder,
            detector = shelfDetector,
            geminiNanoClient = geminiNanoClient
        )
    }
    val communityVisualSync = remember(context) { CommunityVisualIndexSyncRepository(context) }
    val aiProviderConfig = remember(context) { AiProviderConfig(context) }
    val externalVisionClient = remember { OpenAiCompatibleVisionClient() }
    val shelfScannerRepository = remember(hybridRecognizer, localRepository, aiProviderConfig, externalVisionClient) {
        ShelfScannerRepository(
            hybridRecognizer = hybridRecognizer,
            localRepository = localRepository,
            providerConfig = aiProviderConfig,
            externalVisionClient = externalVisionClient
        )
    }

    DisposableEffect(visualEmbedder, shelfDetector) {
        onDispose {
            visualEmbedder.close()
            shelfDetector.close()
        }
    }

    val scannerViewModel: RakLensViewModel = viewModel(
        key = "scanner_$sessionKey",
        factory = viewModelFactory {
            initializer {
                RakLensViewModel(
                    repository = shelfScannerRepository,
                    catalogRepository = catalogRepository,
                    localRepository = localRepository
                )
            }
        }
    )
    val cloudViewModel: CloudHistoryViewModel = viewModel(
        key = "cloud_$sessionKey",
        factory = viewModelFactory {
            initializer {
                CloudHistoryViewModel(
                    repository = cloudRepository,
                    currentUserId = user?.uid.orEmpty(),
                    localRepository = localRepository
                )
            }
        }
    )

    val uiState by scannerViewModel.uiState.collectAsStateWithLifecycle()
    val historyState by cloudViewModel.historyState.collectAsStateWithLifecycle()
    val favoritesState by cloudViewModel.favoritesState.collectAsStateWithLifecycle()
    val favoriteNames by cloudViewModel.favoriteNames.collectAsStateWithLifecycle()
    val offlineQueue by cloudViewModel.offlineQueue.collectAsStateWithLifecycle()
    val todaySugarLogs by cloudViewModel.todaySugarLogs.collectAsStateWithLifecycle()
    val priceHistory by cloudViewModel.priceHistory.collectAsStateWithLifecycle()
    val actionMessage by cloudViewModel.actionMessage.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var selectedTab by rememberSaveable { mutableStateOf(RakLensTab.SCAN) }
    var showDietPrefsSheet by rememberSaveable { mutableStateOf(false) }
    var showProfileSheet by rememberSaveable { mutableStateOf(false) }
    var showSettingsSheet by rememberSaveable { mutableStateOf(false) }
    var showSugarDiarySheet by rememberSaveable { mutableStateOf(false) }
    var showPriceHistorySheet by rememberSaveable { mutableStateOf(false) }
    var showMlDiagnosticsSheet by rememberSaveable { mutableStateOf(false) }
    var isSyncingVisualIndex by remember { mutableStateOf(false) }
    var geminiNanoStatus by remember { mutableStateOf(GeminiNanoAvailability.UNAVAILABLE) }
    var showPrivacyPolicyDialog by rememberSaveable { mutableStateOf(false) }
    var showDeleteAccountDialog by rememberSaveable { mutableStateOf(false) }
    var isDeletingAccount by remember { mutableStateOf(false) }
    var showInAppCamera by remember { mutableStateOf(false) }

    val telemetryRows by remember(localRepository) { localRepository.observeScanTelemetry() }
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val visualIndexCount by remember(localRepository) { localRepository.observeActiveEmbeddingCount() }
        .collectAsStateWithLifecycle(initialValue = 0)

    LaunchedEffect(context, localRepository, scannerViewModel) {
        val bundledProfiles = BundledMlSeedLoader.loadBundledOffCatalogProfiles(context)
        scannerViewModel.setBundledOffProfiles(bundledProfiles)
        val bundledNonFood = BundledMlSeedLoader.loadBundledNonFoodCatalogProfiles(context)
        NonFoodIndonesianCatalog.registerBundledProfiles(bundledNonFood)
        BundledMlSeedLoader.ensureBundledVisualEmbeddingsSeeded(context, localRepository)
    }

    LaunchedEffect(dietPreferences) {
        scannerViewModel.updateDietPreferences(dietPreferences)
    }

    LaunchedEffect(appLanguage, currencyOverride) {
        scannerViewModel.updateLocaleSettings(appLanguage, currencyOverride)
    }

    LaunchedEffect(geminiNanoClient, communityVisualSync, localRepository, shareVisualEmbeddingsOptIn, user?.uid) {
        geminiNanoStatus = geminiNanoClient.checkAvailability()
        communityVisualSync.syncWithCloud(
            localRepository = localRepository,
            allowOptInUpload = shareVisualEmbeddingsOptIn && user != null
        )
    }
    var shortcutHandled by rememberSaveable { mutableStateOf(false) }

    // Automatically record every completed scan directly into Riwayat without manual Save button
    val autoSaveSuccess = uiState.screenState as? ScanScreenState.Success
    LaunchedEffect(autoSaveSuccess?.scanSessionId) {
        val currentSuccess = autoSaveSuccess ?: return@LaunchedEffect
        val total = currentSuccess.analysis.rankedProducts.size
        val topName = currentSuccess.analysis.winner?.product?.name ?: "-"
        logFlow("SCAN_SUCCESS session=${currentSuccess.scanSessionId.take(8)} items=$total winner=\"$topName\" goal=${currentSuccess.analysis.goal.name}")
        cloudViewModel.autoSaveScanHistory(
            scanSessionId = currentSuccess.scanSessionId,
            analysis = currentSuccess.analysis
        )
    }

    val errorScreenState = uiState.screenState as? ScanScreenState.Error
    LaunchedEffect(errorScreenState?.message) {
        val err = errorScreenState ?: return@LaunchedEffect
        logFlow("SCAN_ERROR empty=${err.isEmptyDetection} msg=\"${err.message.take(90)}\"")
    }

    fun shareAnalysisVerdict(bitmap: Bitmap?, analysis: ShelfAnalysisResult) {
        val summaryText = ShelfMathEngine.buildShareSummaryText(analysis, appLanguage)
        scope.launch {
            val imageUri = if (bitmap != null) {
                runCatching { ShareCardRenderer.renderAndSaveShareCard(context, bitmap, analysis) }.getOrNull()
            } else null

            val sendIntent = if (imageUri != null) {
                Intent(Intent.ACTION_SEND).apply {
                    type = "image/jpeg"
                    putExtra(Intent.EXTRA_STREAM, imageUri)
                    putExtra(Intent.EXTRA_SUBJECT, "Hasil Perbandingan RakLens")
                    putExtra(Intent.EXTRA_TEXT, summaryText)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            } else {
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(
                        Intent.EXTRA_SUBJECT,
                        if (appLanguage == AppLanguage.EN) "RakLens Shelf Comparison" else "Hasil Perbandingan RakLens"
                    )
                    putExtra(Intent.EXTRA_TEXT, summaryText)
                }
            }
            try {
                context.startActivity(
                    Intent.createChooser(
                        sendIntent,
                        if (appLanguage == AppLanguage.EN) "Share RakLens scan result" else "Bagikan hasil scan RakLens"
                    )
                )
            } catch (e: ActivityNotFoundException) {
                snackbarHostState.showSnackbar(
                    if (appLanguage == AppLanguage.EN) "No sharing app available." else "Tidak ada aplikasi berbagi yang tersedia."
                )
            }
        }
    }

    LaunchedEffect(Unit) {
        scannerViewModel.syncSampleGallery(context)
    }

    LaunchedEffect(actionMessage) {
        val message = actionMessage
        if (message != null) {
            snackbarHostState.showSnackbar(message)
            cloudViewModel.clearActionMessage()
        }
    }

    var pendingCameraUriString by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingCameraFilePath by rememberSaveable { mutableStateOf<String?>(null) }
    var awaitingCameraReturn by rememberSaveable { mutableStateOf(false) }
    var pendingNutritionProductId by rememberSaveable { mutableStateOf<String?>(null) }
    var permissionWarning by remember { mutableStateOf<String?>(null) }
    val rationaleText = stringResource(R.string.camera_permission_rationale)

    val photoPickerContract = remember { ActivityResultContracts.PickVisualMedia() }
    val cameraCaptureContract = remember { ActivityResultContracts.StartActivityForResult() }
    val cameraPermissionContract = remember { ActivityResultContracts.RequestPermission() }

    fun dispatchCapturedImage(capturedUri: Uri) {
        val targetNutritionProductId = pendingNutritionProductId
        pendingNutritionProductId = null
        permissionWarning = null
        if (targetNutritionProductId != null) {
            logFlow("SCAN_NUTRITION_LABEL_START productId=$targetNutritionProductId")
            scannerViewModel.scanNutritionLabelUri(
                context = context,
                productId = targetNutritionProductId,
                uri = capturedUri
            ) { verifiedProduct ->
                logFlow("SCAN_NUTRITION_LABEL_VERIFIED product=\"${verifiedProduct.name}\"")
                scope.launch {
                    if (user != null) {
                        cloudRepository.saveNutritionSubmission(verifiedProduct)
                    }
                    snackbarHostState.showSnackbar(
                        if (appLanguage == AppLanguage.EN) "Nutrition label verified from package photo."
                        else "Tabel gizi berhasil diverifikasi dari foto kemasan."
                    )
                }
            }
        } else {
            logFlow("SCAN_SHELF_IMAGE_START source=camera_or_gallery")
            selectedTab = RakLensTab.SCAN
            scannerViewModel.analyzeImageUri(context, capturedUri)
        }
    }

    fun consumeCameraResult(source: String, resultCode: Int?, resultData: Intent?) {
        val uriString = pendingCameraUriString
        val filePath = pendingCameraFilePath
        if (uriString == null && filePath == null && resultData?.data == null) {
            awaitingCameraReturn = false
            pendingNutritionProductId = null
            return
        }

        val outputFile = filePath?.let(::File)
        val fileWritten = outputFile != null && outputFile.exists() && outputFile.length() > 0L
        val capturedUri = when {
            fileWritten && uriString != null -> Uri.parse(uriString)
            resultCode == Activity.RESULT_OK && resultData?.data != null -> resultData.data
            resultCode == Activity.RESULT_OK && uriString != null -> Uri.parse(uriString)
            else -> null
        }

        Log.d(
            "RakLensCamera",
            "consumeCameraResult(source=$source, resultCode=$resultCode, fileWritten=$fileWritten, size=${outputFile?.length() ?: -1}, uri=$capturedUri)"
        )

        awaitingCameraReturn = false
        pendingCameraUriString = null
        pendingCameraFilePath = null

        if (capturedUri != null) {
            dispatchCapturedImage(capturedUri)
        } else {
            pendingNutritionProductId = null
            if (outputFile != null && outputFile.exists() && outputFile.length() == 0L) {
                outputFile.delete()
            }
        }
    }

    // Fallback for OEM camera apps (e.g. HyperOS/MIUI) that write EXTRA_OUTPUT but drop ActivityResult.
    // Yield briefly so standard activityResult always takes priority before checking disk fallback.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && awaitingCameraReturn) {
                scope.launch {
                    delay(350L)
                    if (awaitingCameraReturn) {
                        consumeCameraResult(
                            source = "onResumeFallback",
                            resultCode = null,
                            resultData = null
                        )
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = photoPickerContract
    ) { uri ->
        Log.d("RakLensCamera", "photoPickerLauncher result uri=$uri")
        if (uri != null) {
            dispatchCapturedImage(uri)
        } else {
            pendingNutritionProductId = null
        }
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = cameraCaptureContract
    ) { result ->
        consumeCameraResult(
            source = "activityResult",
            resultCode = result.resultCode,
            resultData = result.data
        )
    }

    fun launchCameraCapture() {
        val outputFile = ImageUtils.createCameraOutputFile(context)
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            outputFile
        )
        val captureIntent = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
            putExtra(MediaStore.EXTRA_OUTPUT, uri)
            clipData = ClipData.newRawUri("camera_output", uri)
            addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val resolveInfos = context.packageManager.queryIntentActivities(
            captureIntent,
            PackageManager.MATCH_DEFAULT_ONLY
        )
        for (info in resolveInfos) {
            context.grantUriPermission(
                info.activityInfo.packageName,
                uri,
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }

        pendingCameraUriString = uri.toString()
        pendingCameraFilePath = outputFile.absolutePath
        awaitingCameraReturn = true
        Log.d("RakLensCamera", "Launching camera capture to ${outputFile.absolutePath}")
        try {
            takePictureLauncher.launch(captureIntent)
        } catch (e: ActivityNotFoundException) {
            Log.e("RakLensCamera", "No camera app available on device", e)
            awaitingCameraReturn = false
            pendingCameraUriString = null
            pendingCameraFilePath = null
            pendingNutritionProductId = null
            if (outputFile.exists()) outputFile.delete()
            permissionWarning = "Aplikasi kamera tidak ditemukan di perangkat ini. Kamu tetap bisa unggah foto dari galeri."
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = cameraPermissionContract
    ) { granted ->
        if (granted) {
            permissionWarning = null
            if (pendingNutritionProductId != null) {
                launchCameraCapture()
            } else {
                showInAppCamera = true
            }
        } else {
            pendingNutritionProductId = null
            permissionWarning = rationaleText
        }
    }

    fun handleOpenCamera() {
        logFlow("ACTION_OPEN_CAMERA")
        pendingNutritionProductId = null
        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (hasPermission) {
            showInAppCamera = true
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    fun handleUploadPhoto() {
        logFlow("ACTION_OPEN_GALLERY")
        pendingNutritionProductId = null
        photoPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    fun handleScanBarcode() {
        logFlow("ACTION_OPEN_BARCODE_SCANNER")
        permissionWarning = null
        val options = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(
                Barcode.FORMAT_EAN_13,
                Barcode.FORMAT_EAN_8,
                Barcode.FORMAT_UPC_A,
                Barcode.FORMAT_UPC_E
            )
            .enableAutoZoom()
            .build()
        GmsBarcodeScanning.getClient(context, options)
            .startScan()
            .addOnSuccessListener { barcode ->
                val raw = barcode.rawValue
                if (!raw.isNullOrBlank()) {
                    scannerViewModel.onBarcodeDetected(raw)
                } else {
                    scope.launch {
                        snackbarHostState.showSnackbar(
                            if (appLanguage == AppLanguage.EN) "Barcode unreadable. Point camera steadily at the barcode."
                            else "Barcode tidak terbaca. Coba arahkan ulang ke kode batang."
                        )
                    }
                }
            }
            .addOnFailureListener { e ->
                Log.w("RakLensApp", "ML Kit Barcode Scanner unavailable/failed: ${e.message}")
                scope.launch {
                    snackbarHostState.showSnackbar(
                        if (appLanguage == AppLanguage.EN) {
                            "Barcode scanner not ready (${e.localizedMessage ?: "check Google Play Services"})."
                        } else {
                            "Scanner barcode belum siap (${e.localizedMessage ?: "cek Google Play Services"})."
                        }
                    )
                }
            }
    }

    fun sharePlainText(text: String, chooserTitle: String) {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        runCatching {
            context.startActivity(Intent.createChooser(shareIntent, chooserTitle))
        }.onFailure {
            scope.launch {
                snackbarHostState.showSnackbar(
                    if (appLanguage == AppLanguage.EN) "No app available to share text."
                    else "Tidak ada aplikasi untuk membagikan teks."
                )
            }
        }
    }

    fun handleScanNutritionCamera(productId: String) {
        pendingNutritionProductId = productId
        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (hasPermission) {
            launchCameraCapture()
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    fun handleScanNutritionGallery(productId: String) {
        pendingNutritionProductId = productId
        photoPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    if (selectedTab != RakLensTab.SCAN) {
        BackHandler {
            selectedTab = RakLensTab.SCAN
        }
    } else if (uiState.screenState !is ScanScreenState.Idle) {
        BackHandler {
            scannerViewModel.resetToCapture()
        }
    }

    LaunchedEffect(initialShortcutAction, shortcutHandled) {
        if (!shortcutHandled && !initialShortcutAction.isNullOrBlank()) {
            shortcutHandled = true
            if (showOnboarding) onDismissOnboarding()
            when (initialShortcutAction) {
                ACTION_SHORTCUT_SCAN_SHELF -> handleOpenCamera()
                ACTION_SHORTCUT_SCAN_BARCODE -> handleScanBarcode()
            }
        }
    }

    Scaffold(
        containerColor = colors.surfaceCanvas,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopControlBar(
                selectedGoal = uiState.selectedGoal,
                onSelectGoal = { goal ->
                    logFlow("GOAL_SELECT goal=${goal.name}")
                    scannerViewModel.selectGoal(goal)
                },
                showGoalBar = selectedTab == RakLensTab.SCAN && uiState.screenState is ScanScreenState.Success,
                isAllNonFood = (uiState.screenState as? ScanScreenState.Success)?.analysis?.isAllNonFood == true,
                showRescanButton = selectedTab == RakLensTab.SCAN && uiState.screenState !is ScanScreenState.Idle,
                onRescanClick = {
                    logFlow("ACTION_RESCAN")
                    scannerViewModel.resetToCapture()
                },
                onQuickBarcodeClick = if (selectedTab == RakLensTab.SCAN && uiState.screenState is ScanScreenState.Idle) ::handleScanBarcode else null,
                isSignedIn = user != null,
                userDisplayName = user?.displayName,
                userEmail = user?.email,
                darkTheme = darkTheme,
                onToggleDarkTheme = { enabled ->
                    logFlow("THEME_TOGGLE dark=$enabled")
                    onToggleDarkTheme(enabled)
                },
                appLanguage = appLanguage,
                onChangeLanguage = { lang ->
                    logFlow("LANG_CHANGE lang=${lang.code}")
                    onChangeLanguage(lang)
                },
                currencyOverride = currencyOverride,
                onChangeCurrencyOverride = { cur ->
                    logFlow("CURRENCY_CHANGE code=${cur?.code ?: "AUTO"}")
                    onChangeCurrencyOverride(cur)
                },
                onSignInClick = {
                    logFlow("AUTH_SIGN_IN_CLICK")
                    onRequestSignIn()
                },
                onSignOutClick = {
                    logFlow("AUTH_SIGN_OUT")
                    signOut(credentialManager = credentialManager, scope = scope)
                },
                onOpenDietPreferences = {
                    logFlow("OPEN_DIET_PREFERENCES")
                    showDietPrefsSheet = true
                },
                onOpenSugarDiary = {
                    logFlow("OPEN_SUGAR_DIARY")
                    showSugarDiarySheet = true
                },
                onOpenPriceHistory = {
                    logFlow("OPEN_PRICE_HISTORY")
                    showPriceHistorySheet = true
                },
                onOpenMlDiagnostics = {
                    logFlow("OPEN_ML_DIAGNOSTICS")
                    showMlDiagnosticsSheet = true
                },
                onOpenPrivacyPolicy = {
                    logFlow("OPEN_PRIVACY_POLICY")
                    showPrivacyPolicyDialog = true
                },
                onOpenDeleteAccountOrData = {
                    logFlow("OPEN_DELETE_DATA_DIALOG")
                    showDeleteAccountDialog = true
                },
                onOpenProfile = {
                    logFlow("OPEN_PROFILE_SHEET")
                    showProfileSheet = true
                },
                onOpenSettings = {
                    logFlow("OPEN_SETTINGS_SHEET")
                    showSettingsSheet = true
                }
            )
        },
        bottomBar = {
            Column(modifier = Modifier.fillMaxWidth()) {
                HorizontalDivider(thickness = 1.dp, color = colors.borderHairline)
                NavigationBar(
                    containerColor = colors.surfaceCard,
                    tonalElevation = 0.dp
                ) {
                    val navColors = NavigationBarItemDefaults.colors(
                        selectedIconColor = colors.emeraldText,
                        selectedTextColor = colors.emeraldText,
                        indicatorColor = Color.Transparent,
                        unselectedIconColor = colors.inkMuted,
                        unselectedTextColor = colors.inkMuted
                    )
                    val unpurchasedFavoritesCount = remember(favoritesState) {
                        (favoritesState as? CloudUiState.Success)?.data?.count { !it.purchased } ?: 0
                    }

                    NavigationBarItem(
                        selected = selectedTab == RakLensTab.SCAN,
                        onClick = {
                            if (selectedTab != RakLensTab.SCAN) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                logFlow("TAB_SELECT tab=SCAN")
                                selectedTab = RakLensTab.SCAN
                            }
                        },
                        icon = {
                            Icon(
                                imageVector = if (selectedTab == RakLensTab.SCAN) Icons.Filled.CenterFocusStrong else Icons.Outlined.CenterFocusWeak,
                                contentDescription = AppStrings.tabScan(appLanguage)
                            )
                        },
                        label = {
                            Text(
                                text = AppStrings.tabScan(appLanguage),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                softWrap = false
                            )
                        },
                        colors = navColors,
                        modifier = Modifier.testTag("nav_tab_scan")
                    )

                    NavigationBarItem(
                        selected = selectedTab == RakLensTab.HISTORY,
                        onClick = {
                            if (selectedTab != RakLensTab.HISTORY) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                logFlow("TAB_SELECT tab=HISTORY")
                                selectedTab = RakLensTab.HISTORY
                            }
                        },
                        icon = {
                            Icon(
                                imageVector = if (selectedTab == RakLensTab.HISTORY) Icons.Filled.History else Icons.Outlined.History,
                                contentDescription = AppStrings.tabHistory(appLanguage)
                            )
                        },
                        label = {
                            Text(
                                text = AppStrings.tabHistory(appLanguage),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                softWrap = false
                            )
                        },
                        colors = navColors,
                        modifier = Modifier.testTag("nav_tab_history")
                    )

                    NavigationBarItem(
                        selected = selectedTab == RakLensTab.FAVORITES,
                        onClick = {
                            if (selectedTab != RakLensTab.FAVORITES) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                logFlow("TAB_SELECT tab=FAVORITES")
                                selectedTab = RakLensTab.FAVORITES
                            }
                        },
                        icon = {
                            BadgedBox(
                                badge = {
                                    if (unpurchasedFavoritesCount > 0) {
                                        Badge(
                                            containerColor = colors.ctaContainer,
                                            contentColor = Color.White
                                        ) {
                                            Text(
                                                text = if (unpurchasedFavoritesCount > 99) "99+" else "$unpurchasedFavoritesCount",
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        }
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = if (selectedTab == RakLensTab.FAVORITES) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                                    contentDescription = AppStrings.tabFavorites(appLanguage)
                                )
                            }
                        },
                        label = {
                            Text(
                                text = AppStrings.tabFavorites(appLanguage),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                softWrap = false
                            )
                        },
                        colors = navColors,
                        modifier = Modifier.testTag("nav_tab_favorites")
                    )
                }
            }
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val isExpandedLayout = maxWidth >= 840.dp

            AnimatedContent(
                targetState = selectedTab,
                transitionSpec = {
                    fadeIn(tween(180)) togetherWith fadeOut(tween(150))
                },
                label = "main_tab_transition"
            ) { activeTab ->
            when (activeTab) {
                RakLensTab.HISTORY -> {
                    HistoryTabScreen(
                        state = historyState,
                        isSignedIn = user != null,
                        onSignInClick = onRequestSignIn,
                        onDeleteHistory = cloudViewModel::deleteHistory,
                        onRetry = cloudViewModel::retryHistory,
                        onGoToScan = { selectedTab = RakLensTab.SCAN },
                        onOpenPriceHistory = { showPriceHistorySheet = true },
                        dietPreferences = dietPreferences,
                        favoriteNames = favoriteNames,
                        onToggleFavorite = cloudViewModel::toggleFavoriteProduct,
                        onUpdateHistory = cloudViewModel::updateScanHistoryEntry,
                        onLogConsumed = { p ->
                            cloudViewModel.logConsumedItem(
                                productName = p.name,
                                sugarG = p.sugarGPerPack,
                                proteinG = p.proteinGPerPack,
                                caloriesKcal = p.caloriesKcalPerPack
                            )
                        },
                        onShareAnalysis = { analysis ->
                            sharePlainText(
                                text = ShelfMathEngine.buildShareSummaryText(analysis, appLanguage),
                                chooserTitle = "Bagikan Hasil Riwayat RakLens"
                            )
                        },
                        onLogEvent = ::logFlow
                    )
                }

                RakLensTab.FAVORITES -> {
                    FavoritesTabScreen(
                        state = favoritesState,
                        isSignedIn = user != null,
                        onSignInClick = onRequestSignIn,
                        onTogglePurchased = cloudViewModel::toggleFavoritePurchased,
                        onDeleteFavorite = cloudViewModel::deleteFavorite,
                        onClearPurchased = cloudViewModel::clearPurchasedFavorites,
                        onRetry = cloudViewModel::retryFavorites,
                        onGoToScan = { selectedTab = RakLensTab.SCAN },
                        budgetIdr = shoppingBudgetIdr,
                        onUpdateBudget = onUpdateShoppingBudget,
                        onUpdateQuantity = cloudViewModel::updateFavoriteQuantity,
                        dietPreferences = dietPreferences,
                        onUpdateFavorite = cloudViewModel::updateFavoriteItem,
                        onLogConsumed = { p ->
                            cloudViewModel.logConsumedItem(
                                productName = p.name,
                                sugarG = p.sugarGPerPack,
                                proteinG = p.proteinGPerPack,
                                caloriesKcal = p.caloriesKcalPerPack
                            )
                        },
                        onShareFavorites = { text ->
                            sharePlainText(
                                text = text,
                                chooserTitle = "Bagikan Daftar Belanja RakLens"
                            )
                        },
                        onLogEvent = ::logFlow
                    )
                }

                RakLensTab.SCAN -> {
                    when (val screen = uiState.screenState) {
                        is ScanScreenState.Idle -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState()),
                                contentAlignment = Alignment.TopCenter
                            ) {
                                val todaySugarTotal = remember(todaySugarLogs) { todaySugarLogs.sumOf { it.sugarGrams } }
                                CaptureHomeView(
                                    onOpenCamera = ::handleOpenCamera,
                                    onUploadPhoto = ::handleUploadPhoto,
                                    onScanBarcode = ::handleScanBarcode,
                                    onOpenSugarDiary = { showSugarDiarySheet = true },
                                    onOpenPriceHistory = { showPriceHistorySheet = true },
                                    onOpenDietPreferences = { showDietPrefsSheet = true },
                                    todaySugarGrams = todaySugarTotal,
                                    dailySugarLimitG = dietPreferences.dailySugarLimitG,
                                    priceHistoryCount = priceHistory.size,
                                    activeAllergenCount = dietPreferences.avoidedAllergens.size,
                                    offlineQueue = offlineQueue,
                                    onProcessOfflineItem = { queued ->
                                        val file = File(queued.imageFilePath)
                                        if (file.exists()) {
                                            scannerViewModel.analyzeImageUri(
                                                context = context,
                                                uri = Uri.fromFile(file),
                                                onAnalysisSucceeded = {
                                                    cloudViewModel.removeOfflineQueueItem(queued)
                                                }
                                            )
                                        } else {
                                            cloudViewModel.removeOfflineQueueItem(queued)
                                            scope.launch {
                                                snackbarHostState.showSnackbar(
                                                    if (appLanguage == AppLanguage.EN) "Queued photo file is no longer available."
                                                    else "File foto antrean sudah tidak ditemukan."
                                                )
                                            }
                                        }
                                    },
                                    onRemoveOfflineItem = cloudViewModel::removeOfflineQueueItem,
                                    onSelectSample = { resId ->
                                        logFlow("SCAN_SAMPLE_START drawable=$resId")
                                        permissionWarning = null
                                        scannerViewModel.analyzeSampleDrawable(context, resId)
                                    },
                                    permissionWarning = permissionWarning,
                                    modifier = Modifier.widthIn(max = 600.dp)
                                )
                            }
                        }

                        is ScanScreenState.Loading -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(16.dp),
                                contentAlignment = Alignment.TopCenter
                            ) {
                                StagedLoadingView(
                                    previewBitmap = screen.previewBitmap,
                                    stageText = screen.stageText,
                                    stageIndex = screen.stageIndex,
                                    modifier = Modifier.widthIn(max = 640.dp)
                                )
                            }
                        }

                        is ScanScreenState.Error -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(16.dp),
                                contentAlignment = Alignment.TopCenter
                            ) {
                                ScanErrorView(
                                    message = screen.message,
                                    previewBitmap = screen.previewBitmap,
                                    isEmptyDetection = screen.isEmptyDetection,
                                    onRetry = {
                                        if (screen.previewBitmap != null) {
                                            scannerViewModel.retryLastAnalysis()
                                        } else {
                                            scannerViewModel.resetToCapture()
                                        }
                                    },
                                    onChooseAnotherPhoto = {
                                        scannerViewModel.resetToCapture()
                                    },
                                    onSaveToOfflineQueue = screen.previewBitmap?.let { bmp ->
                                        {
                                            scope.launch {
                                                val file = ImageUtils.saveBitmapToOfflineQueueFile(context, bmp)
                                                cloudViewModel.enqueueOfflinePhoto(file.absolutePath)
                                                scannerViewModel.resetToCapture()
                                            }
                                        }
                                    },
                                    modifier = Modifier.widthIn(max = 600.dp)
                                )
                            }
                        }

                        is ScanScreenState.Success -> {
                            val listState = rememberLazyListState()
                            val analysis = screen.analysis
                            val filteredProducts = remember(
                                analysis.rankedProducts,
                                uiState.activeFilter,
                                uiState.shelfSearchQuery,
                                uiState.selectedUnitFilter
                            ) {
                                filterRankedProducts(
                                    items = analysis.rankedProducts,
                                    filter = uiState.activeFilter,
                                    searchQuery = uiState.shelfSearchQuery,
                                    unitFilter = uiState.selectedUnitFilter
                                )
                            }

                            if (isExpandedLayout) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                            .verticalScroll(rememberScrollState()),
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        SpatialShelfViewer(
                                            bitmap = screen.bitmap,
                                            rankedProducts = analysis.rankedProducts,
                                            goal = analysis.goal,
                                            showOverlay = uiState.showOverlay,
                                            onToggleOverlay = scannerViewModel::setOverlayVisible,
                                            selectedProductId = uiState.selectedProductId,
                                            duplicateMergedCount = analysis.duplicateMergedCount,
                                            skippedObscuredCount = analysis.skippedObscuredCount,
                                            isAllNonFood = analysis.isAllNonFood,
                                            currency = analysis.currency,
                                            photoQualityAdvice = uiState.photoQualityAdvice,
                                            isRescanningRegion = uiState.isRescanningRegion,
                                            onRescanRegion = { region ->
                                                scannerViewModel.rescanMissedRegion(region) { msg ->
                                                    scope.launch { snackbarHostState.showSnackbar(msg) }
                                                }
                                            },
                                            onAddManualClick = scannerViewModel::openManualAddSheet,
                                            onSelectProduct = { id ->
                                                scannerViewModel.selectProduct(id)
                                                if (uiState.activeFilter != ProductFilter.SEMUA) {
                                                    scannerViewModel.setFilter(ProductFilter.SEMUA)
                                                }
                                                val idx = analysis.rankedProducts.indexOfFirst { it.product.id == id }
                                                if (idx >= 0) {
                                                    scope.launch {
                                                        val target = if (uiState.viewMode == ComparisonViewMode.CARDS) idx + 2 else 2
                                                        listState.animateScrollToItem(target)
                                                    }
                                                }
                                            }
                                        )

                                        val winnerFavName = analysis.winner?.product?.name?.trim()?.lowercase()
                                        val isWinnerFav = winnerFavName != null && winnerFavName in favoriteNames
                                        HeroVerdictCard(
                                            analysis = analysis,
                                            dietPreferences = dietPreferences,
                                            isWinnerFavorite = isWinnerFav,
                                            onToggleWinnerFavorite = {
                                                analysis.winner?.let(cloudViewModel::toggleFavoriteProduct)
                                            },
                                            onShareClick = { shareAnalysisVerdict(screen.bitmap, analysis) }
                                        )
                                    }

                                    LazyColumn(
                                        state = listState,
                                        modifier = Modifier
                                            .weight(1.1f)
                                            .fillMaxHeight(),
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                        contentPadding = PaddingValues(bottom = 24.dp)
                                    ) {
                                        item(key = "header") {
                                            ComparisonSectionHeader(
                                                productCount = filteredProducts.size,
                                                viewMode = uiState.viewMode,
                                                onChangeViewMode = scannerViewModel::setViewMode,
                                                isCompareMode = uiState.isCompareMode,
                                                selectedCompareCount = uiState.compareProductIds.size,
                                                onToggleCompareMode = scannerViewModel::toggleCompareMode
                                            )
                                        }

                                        item(key = "filter_bar") {
                                            ProductFilterBar(
                                                analysis = analysis,
                                                activeFilter = uiState.activeFilter,
                                                onSelectFilter = scannerViewModel::setFilter,
                                                selectedUnitFilter = uiState.selectedUnitFilter,
                                                onSelectUnitFilter = scannerViewModel::setUnitFilter
                                            )
                                        }

                                        if (analysis.rankedProducts.size >= 5) {
                                            item(key = "shelf_search") {
                                                ShelfProductSearchBar(
                                                    query = uiState.shelfSearchQuery,
                                                    onQueryChange = scannerViewModel::updateShelfSearchQuery
                                                )
                                            }
                                        }

                                        if (uiState.viewMode == ComparisonViewMode.CARDS) {
                                            itemsIndexed(
                                                items = filteredProducts,
                                                key = { _, item -> item.product.id }
                                            ) { _, item ->
                                                val isFav = item.product.name.trim().lowercase() in favoriteNames
                                                val trendNote = remember(item.product.id, item.product.priceIdr, priceHistory, appLanguage) {
                                                    PriceHistoryAnalyzer.computeTrendNote(item.product, priceHistory, appLanguage)
                                                }
                                                RankedProductCard(
                                                    item = item,
                                                    analysis = analysis,
                                                    isSelected = item.product.id == uiState.selectedProductId,
                                                    onClick = {
                                                        if (uiState.isCompareMode) {
                                                            scannerViewModel.toggleCompareProduct(item.product.id)
                                                        } else {
                                                            scannerViewModel.selectProduct(item.product.id)
                                                        }
                                                    },
                                                    onEditClick = scannerViewModel::openEditor,
                                                    onDetailClick = { product ->
                                                        scannerViewModel.openProductDetail(product.id)
                                                    },
                                                    avoidedAllergens = dietPreferences.avoidedAllergens,
                                                    isFavorite = isFav,
                                                    onToggleFavorite = cloudViewModel::toggleFavoriteProduct,
                                                    isCompareMode = uiState.isCompareMode,
                                                    isSelectedForCompare = item.product.id in uiState.compareProductIds,
                                                    priceTrendNote = trendNote
                                                )
                                            }
                                        } else {
                                            item(key = "table") {
                                                CompactComparisonTable(
                                                    analysis = analysis.copy(rankedProducts = filteredProducts),
                                                    selectedProductId = uiState.selectedProductId,
                                                    onSelectProduct = { id -> scannerViewModel.selectProduct(id) },
                                                    onEditClick = scannerViewModel::openEditor,
                                                    onDetailClick = { product ->
                                                        scannerViewModel.openProductDetail(product.id)
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            } else {
                                LazyColumn(
                                    state = listState,
                                    modifier = Modifier.fillMaxSize(),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                    contentPadding = PaddingValues(
                                        top = 12.dp,
                                        bottom = 24.dp
                                    )
                                ) {
                                    // Photo-First Mobile Hierarchy: Shelf photo with interactive bounding boxes first, then #1 verdict
                                    item(key = "spatial_viewer") {
                                        SpatialShelfViewer(
                                            bitmap = screen.bitmap,
                                            rankedProducts = analysis.rankedProducts,
                                            goal = analysis.goal,
                                            showOverlay = uiState.showOverlay,
                                            onToggleOverlay = scannerViewModel::setOverlayVisible,
                                            selectedProductId = uiState.selectedProductId,
                                            duplicateMergedCount = analysis.duplicateMergedCount,
                                            skippedObscuredCount = analysis.skippedObscuredCount,
                                            isAllNonFood = analysis.isAllNonFood,
                                            currency = analysis.currency,
                                            photoQualityAdvice = uiState.photoQualityAdvice,
                                            isRescanningRegion = uiState.isRescanningRegion,
                                            onRescanRegion = { region ->
                                                scannerViewModel.rescanMissedRegion(region) { msg ->
                                                    scope.launch { snackbarHostState.showSnackbar(msg) }
                                                }
                                            },
                                            onAddManualClick = scannerViewModel::openManualAddSheet,
                                            onOpenSelectedDetail = { id ->
                                                scannerViewModel.openProductDetail(id)
                                            },
                                            onSelectProduct = { id ->
                                                scannerViewModel.selectProduct(id)
                                                if (uiState.activeFilter != ProductFilter.SEMUA) {
                                                    scannerViewModel.setFilter(ProductFilter.SEMUA)
                                                }
                                            },
                                            modifier = Modifier.padding(horizontal = 16.dp)
                                        )
                                    }

                                    item(key = "hero_verdict") {
                                        val winnerFavName = analysis.winner?.product?.name?.trim()?.lowercase()
                                        val isWinnerFav = winnerFavName != null && winnerFavName in favoriteNames
                                        HeroVerdictCard(
                                            analysis = analysis,
                                            dietPreferences = dietPreferences,
                                            isWinnerFavorite = isWinnerFav,
                                            onToggleWinnerFavorite = {
                                                analysis.winner?.let { win ->
                                                    logFlow("FAVORITE_TOGGLE source=hero product=\"${win.product.name}\"")
                                                    cloudViewModel.toggleFavoriteProduct(win)
                                                }
                                            },
                                            onShareClick = {
                                                logFlow("SHARE_VERDICT")
                                                shareAnalysisVerdict(screen.bitmap, analysis)
                                            },
                                            modifier = Modifier.padding(horizontal = 16.dp)
                                        )
                                    }

                                    item(key = "comparison_header") {
                                        ComparisonSectionHeader(
                                            productCount = filteredProducts.size,
                                            viewMode = uiState.viewMode,
                                            onChangeViewMode = scannerViewModel::setViewMode,
                                            isCompareMode = uiState.isCompareMode,
                                            selectedCompareCount = uiState.compareProductIds.size,
                                            onToggleCompareMode = scannerViewModel::toggleCompareMode,
                                            modifier = Modifier.padding(horizontal = 16.dp)
                                        )
                                    }

                                    item(key = "filter_bar") {
                                        ProductFilterBar(
                                            analysis = analysis,
                                            activeFilter = uiState.activeFilter,
                                            onSelectFilter = scannerViewModel::setFilter,
                                            selectedUnitFilter = uiState.selectedUnitFilter,
                                            onSelectUnitFilter = scannerViewModel::setUnitFilter
                                        )
                                    }

                                    if (analysis.rankedProducts.size >= 5) {
                                        item(key = "shelf_search_mobile") {
                                            ShelfProductSearchBar(
                                                query = uiState.shelfSearchQuery,
                                                onQueryChange = scannerViewModel::updateShelfSearchQuery,
                                                modifier = Modifier.padding(horizontal = 16.dp)
                                            )
                                        }
                                    }

                                    if (uiState.viewMode == ComparisonViewMode.CARDS) {
                                        itemsIndexed(
                                            items = filteredProducts,
                                            key = { _, item -> item.product.id }
                                        ) { _, item ->
                                            val isFav = item.product.name.trim().lowercase() in favoriteNames
                                            val trendNote = remember(item.product.id, item.product.priceIdr, priceHistory, appLanguage) {
                                                PriceHistoryAnalyzer.computeTrendNote(item.product, priceHistory, appLanguage)
                                            }
                                            RankedProductCard(
                                                item = item,
                                                analysis = analysis,
                                                isSelected = item.product.id == uiState.selectedProductId,
                                                onClick = {
                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    if (uiState.isCompareMode) {
                                                        logFlow("COMPARE_PICK product=\"${item.product.name}\"")
                                                        scannerViewModel.toggleCompareProduct(item.product.id)
                                                    } else {
                                                        logFlow("PRODUCT_DETAIL_OPEN product=\"${item.product.name}\"")
                                                        scannerViewModel.selectProduct(item.product.id)
                                                        scannerViewModel.openProductDetail(item.product.id)
                                                    }
                                                },
                                                onEditClick = { product ->
                                                    logFlow("PRODUCT_EDIT_OPEN product=\"${product.name}\"")
                                                    scannerViewModel.openEditor(product)
                                                },
                                                onDetailClick = { product ->
                                                    logFlow("PRODUCT_DETAIL_OPEN product=\"${product.name}\"")
                                                    scannerViewModel.openProductDetail(product.id)
                                                },
                                                avoidedAllergens = dietPreferences.avoidedAllergens,
                                                isFavorite = isFav,
                                                onToggleFavorite = { favItem ->
                                                    logFlow("FAVORITE_TOGGLE product=\"${favItem.product.name}\"")
                                                    cloudViewModel.toggleFavoriteProduct(favItem)
                                                },
                                                isCompareMode = uiState.isCompareMode,
                                                isSelectedForCompare = item.product.id in uiState.compareProductIds,
                                                priceTrendNote = trendNote,
                                                modifier = Modifier.padding(horizontal = 16.dp)
                                            )
                                        }
                                    } else {
                                        item(key = "comparison_table") {
                                            CompactComparisonTable(
                                                analysis = analysis.copy(rankedProducts = filteredProducts),
                                                selectedProductId = uiState.selectedProductId,
                                                onSelectProduct = { id -> scannerViewModel.selectProduct(id) },
                                                onEditClick = scannerViewModel::openEditor,
                                                onDetailClick = { product ->
                                                    scannerViewModel.openProductDetail(product.id)
                                                },
                                                modifier = Modifier.padding(horizontal = 16.dp)
                                            )
                                        }
                                    }

                                    item(key = "bottom_spacer") {
                                        Spacer(modifier = Modifier.height(8.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
            }
        }
    }

    val editingItem = uiState.editingProduct
    if (editingItem != null) {
        val activeCurrency = (uiState.screenState as? ScanScreenState.Success)?.analysis?.currency
            ?: currencyOverride ?: RetailCurrency.IDR
        EditProductSheet(
            product = editingItem,
            onDismiss = scannerViewModel::dismissEditor,
            onSave = scannerViewModel::saveProductEdit,
            onSaveDetailed = { id, price, net, unit, category, name ->
                scannerViewModel.saveProductEdit(
                    productId = id,
                    newPriceIdr = price,
                    newNetValue = net,
                    newUnit = unit,
                    newCategory = category,
                    newName = name
                )
            },
            onDelete = { id ->
                scannerViewModel.removeProduct(id)
                scope.launch {
                    snackbarHostState.showSnackbar(
                        if (appLanguage == AppLanguage.EN) "Product removed from shelf comparison."
                        else "Produk dihapus dari perbandingan rak."
                    )
                }
            },
            currency = activeCurrency
        )
    }

    val detailProductId = uiState.detailProductId
    val successScreen = uiState.screenState as? ScanScreenState.Success
    val detailRankedItem = if (detailProductId != null && successScreen != null) {
        successScreen.analysis.rankedProducts.firstOrNull { it.product.id == detailProductId }
    } else null
    if (detailRankedItem != null && successScreen != null) {
        val isFav = detailRankedItem.product.name.trim().lowercase() in favoriteNames
        ProductDetailSheet(
            item = detailRankedItem,
            analysis = successScreen.analysis,
            isFavorite = isFav,
            isScanningNutritionLabel = uiState.isScanningNutritionLabel,
            nutritionScanError = uiState.nutritionScanError,
            dietPreferences = dietPreferences,
            onDismiss = scannerViewModel::dismissProductDetail,
            onEditClick = scannerViewModel::openEditor,
            onToggleFavorite = cloudViewModel::toggleFavoriteProduct,
            onScanNutritionCamera = ::handleScanNutritionCamera,
            onScanNutritionGallery = ::handleScanNutritionGallery,
            onLogConsumed = { p ->
                cloudViewModel.logConsumedItem(
                    productName = p.name,
                    sugarG = p.sugarGPerPack,
                    proteinG = p.proteinGPerPack,
                    caloriesKcal = p.caloriesKcalPerPack
                )
            },
            onReportWrongRecognition = { p ->
                scannerViewModel.reportWrongRecognition(p) { msg ->
                    scope.launch { snackbarHostState.showSnackbar(msg) }
                }
            },
            onSelectSubstitute = { substituteId ->
                scannerViewModel.openProductDetail(substituteId)
            }
        )
    }

    if (uiState.compareProductIds.size == 2 && successScreen != null) {
        val leftItem = successScreen.analysis.rankedProducts.firstOrNull { it.product.id == uiState.compareProductIds[0] }
        val rightItem = successScreen.analysis.rankedProducts.firstOrNull { it.product.id == uiState.compareProductIds[1] }
        if (leftItem != null && rightItem != null) {
            CompareProductsSheet(
                left = leftItem,
                right = rightItem,
                dietPreferences = dietPreferences,
                currency = successScreen.analysis.currency,
                onDismiss = scannerViewModel::clearCompareSelection
            )
        }
    }

    if (showDietPrefsSheet) {
        DietPreferencesSheet(
            currentPreferences = dietPreferences,
            onDismiss = { showDietPrefsSheet = false },
            onSave = { updated ->
                onUpdateDietPreferences(updated)
                showDietPrefsSheet = false
                scope.launch {
                    snackbarHostState.showSnackbar(
                        if (appLanguage == AppLanguage.EN) "Diet & allergen preferences saved."
                        else "Preferensi gizi & alergen tersimpan."
                    )
                }
            }
        )
    }

    if (showSugarDiarySheet) {
        SugarDiarySheet(
            logs = todaySugarLogs,
            dailyLimitG = dietPreferences.dailySugarLimitG,
            onDeleteLog = cloudViewModel::deleteSugarLog,
            onDismiss = { showSugarDiarySheet = false }
        )
    }

    if (showPriceHistorySheet) {
        PriceHistorySheet(
            rows = priceHistory,
            onDeleteRow = cloudViewModel::deletePriceHistory,
            onDismiss = { showPriceHistorySheet = false }
        )
    }

    if (showMlDiagnosticsSheet) {
        val embedderLabel = when {
            visualEmbedder.isUsingMetricProjection -> "MediaPipe MobileNetV3 (Metric-256 + ColorGuard)"
            visualEmbedder.isUsingMediaPipe -> "MediaPipe MobileNetV3"
            else -> "Deskriptor Visual Lokal"
        }
        val detectorLabel = if (shelfDetector.activeEngineName == OnDeviceShelfDetector.ENGINE_CUSTOM_TFLITE) {
            "MediaPipe EfficientDet (Custom)"
        } else {
            "ML Kit Tiled Multi-Object + OCR"
        }
        MlDiagnosticsSheet(
            telemetryRows = telemetryRows,
            visualIndexCount = visualIndexCount,
            embedderEngineLabel = embedderLabel,
            detectorEngineLabel = detectorLabel,
            geminiNanoStatus = geminiNanoStatus,
            shareEmbeddingsOptIn = shareVisualEmbeddingsOptIn,
            isSignedIn = user != null,
            isSyncing = isSyncingVisualIndex,
            onToggleShareEmbeddings = onToggleShareVisualEmbeddings,
            onSyncCommunityIndex = {
                scope.launch {
                    isSyncingVisualIndex = true
                    try {
                        val summary = communityVisualSync.syncWithCloud(
                            localRepository = localRepository,
                            allowOptInUpload = shareVisualEmbeddingsOptIn && user != null
                        )
                        snackbarHostState.showSnackbar(
                            if (appLanguage == AppLanguage.EN) {
                                "Sync complete: ${summary.downloadedCount} downloaded, ${summary.uploadedCount} shared."
                            } else {
                                "Sinkronisasi selesai: ${summary.downloadedCount} diunduh, ${summary.uploadedCount} dibagikan."
                            }
                        )
                    } finally {
                        isSyncingVisualIndex = false
                    }
                }
            },
            onClearVisualIndex = {
                scope.launch {
                    localRepository.clearAllVisualEmbeddings()
                    snackbarHostState.showSnackbar(
                        if (appLanguage == AppLanguage.EN) "Local visual index reset."
                        else "Indeks visual lokal telah direset."
                    )
                }
            },
            onDismiss = { showMlDiagnosticsSheet = false }
        )
    }

    if (showPrivacyPolicyDialog) {
        PrivacyPolicyDialog(onDismiss = { showPrivacyPolicyDialog = false })
    }

    if (showDeleteAccountDialog) {
        DeleteAccountOrDataDialog(
            isSignedIn = user != null,
            isDeleting = isDeletingAccount,
            onDismiss = { showDeleteAccountDialog = false },
            onConfirm = {
                scope.launch {
                    isDeletingAccount = true
                    try {
                        cloudViewModel.clearAllLocalData()
                        localRepository.clearScanTelemetry()
                        localRepository.clearAllVisualEmbeddings()
                        onToggleShareVisualEmbeddings(false)
                        onUpdateDietPreferences(DietPreferences())
                        onUpdateShoppingBudget(0.0)
                        if (user != null) {
                            cloudRepository.deleteAllUserCloudData()
                            val deleteAuthResult = runCatching { user.delete().await() }
                            signOut(credentialManager = credentialManager, scope = scope)
                            showDeleteAccountDialog = false
                            if (deleteAuthResult.isFailure) {
                                snackbarHostState.showSnackbar(
                                    if (appLanguage == AppLanguage.EN) {
                                        "Cloud & local data deleted. Sign in again to delete your Google Auth account."
                                    } else {
                                        "Data cloud & lokal dihapus. Untuk hapus akun Google Auth, masuk ulang lalu ulangi."
                                    }
                                )
                            } else {
                                snackbarHostState.showSnackbar(
                                    if (appLanguage == AppLanguage.EN) "Account and all data deleted."
                                    else "Akun dan seluruh data berhasil dihapus."
                                )
                            }
                        } else {
                            showDeleteAccountDialog = false
                        }
                    } finally {
                        isDeletingAccount = false
                    }
                }
            }
        )
    }

    if (showInAppCamera) {
        InAppShelfCameraDialog(
            onImageCaptured = { uri ->
                showInAppCamera = false
                dispatchCapturedImage(uri)
            },
            onFallbackSystemCamera = {
                showInAppCamera = false
                launchCameraCapture()
            },
            onDismiss = { showInAppCamera = false }
        )
    }

    if (showOnboarding) {
        OnboardingDialog(onFinish = onDismissOnboarding)
    }

    if (showProfileSheet) {
        ProfileSheet(
            isSignedIn = user != null,
            userDisplayName = user?.displayName,
            userEmail = user?.email,
            dietPreferences = dietPreferences,
            onSignInClick = {
                logFlow("AUTH_SIGN_IN_CLICK")
                onRequestSignIn()
            },
            onSignOutClick = {
                logFlow("AUTH_SIGN_OUT")
                signOut(credentialManager = credentialManager, scope = scope)
            },
            onOpenDietPreferences = {
                logFlow("OPEN_DIET_PREFERENCES")
                showDietPrefsSheet = true
            },
            onOpenDeleteAccountOrData = {
                logFlow("OPEN_DELETE_DATA_DIALOG")
                showDeleteAccountDialog = true
            },
            onDismiss = { showProfileSheet = false }
        )
    }

    if (showSettingsSheet) {
        SettingsSheet(
            appLanguage = appLanguage,
            onChangeLanguage = { lang ->
                logFlow("LANG_CHANGE lang=${lang.code}")
                onChangeLanguage(lang)
            },
            currencyOverride = currencyOverride,
            onChangeCurrencyOverride = { cur ->
                logFlow("CURRENCY_CHANGE code=${cur?.code ?: "AUTO"}")
                onChangeCurrencyOverride(cur)
            },
            darkTheme = darkTheme,
            onToggleDarkTheme = { enabled ->
                logFlow("THEME_TOGGLE dark=$enabled")
                onToggleDarkTheme(enabled)
            },
            aiProviderConfig = aiProviderConfig,
            getProviderStatus = { provider -> shelfScannerRepository.getProviderRuntimeStatus(provider) },
            onProviderKeyUpdated = { provider ->
                logFlow("AI_PROVIDER_KEY_UPDATE provider=${provider.id}")
                shelfScannerRepository.clearProviderAuthFailure(provider)
            },
            onTestProvider = { provider, key ->
                logFlow("AI_PROVIDER_TEST provider=${provider.id}")
                externalVisionClient.testConnection(provider, key)
            },
            onOpenMlDiagnostics = {
                logFlow("OPEN_ML_DIAGNOSTICS")
                showMlDiagnosticsSheet = true
            },
            onOpenPrivacyPolicy = {
                logFlow("OPEN_PRIVACY_POLICY")
                showPrivacyPolicyDialog = true
            },
            onDismiss = { showSettingsSheet = false }
        )
    }

    if (uiState.showManualAddSheet) {
        val activeCurrency = (uiState.screenState as? ScanScreenState.Success)?.analysis?.currency
            ?: currencyOverride
            ?: RetailCurrency.IDR
        ManualAddProductSheet(
            onDismiss = scannerViewModel::dismissManualAddSheet,
            onAdd = { name, price, net, unit, category ->
                scannerViewModel.addManualProduct(
                    name = name,
                    priceIdr = price,
                    netValue = net,
                    unit = unit,
                    category = category
                ) { msg ->
                    scope.launch { snackbarHostState.showSnackbar(msg) }
                }
            },
            currency = activeCurrency
        )
    }

    when (val barcodeState = uiState.barcode) {
        BarcodeUiState.Idle -> Unit
        is BarcodeUiState.Looking -> BarcodeLookingDialog(
            code = barcodeState.code,
            onDismiss = scannerViewModel::dismissBarcodeFlow
        )
        is BarcodeUiState.NeedsInput -> {
            val activeCurrency = (uiState.screenState as? ScanScreenState.Success)?.analysis?.currency
                ?: currencyOverride
                ?: RetailCurrency.IDR
            BarcodeInputDialog(
                draft = barcodeState.draft,
                currency = activeCurrency,
                onConfirm = scannerViewModel::confirmBarcodeProduct,
                onDismiss = scannerViewModel::dismissBarcodeFlow
            )
        }
        is BarcodeUiState.Message -> BarcodeMessageDialog(
            title = barcodeState.title,
            body = barcodeState.body,
            onDismiss = scannerViewModel::dismissBarcodeFlow
        )
    }

    val standaloneBarcode = uiState.barcodeResult
    if (standaloneBarcode != null) {
        val isFav = standaloneBarcode.item.product.name.trim().lowercase() in favoriteNames
        ProductDetailSheet(
            item = standaloneBarcode.item,
            analysis = standaloneBarcode.analysis,
            isFavorite = isFav,
            isScanningNutritionLabel = false,
            nutritionScanError = null,
            dietPreferences = dietPreferences,
            onDismiss = scannerViewModel::dismissBarcodeResult,
            onEditClick = {},
            onToggleFavorite = cloudViewModel::toggleFavoriteProduct,
            onScanNutritionCamera = {},
            onScanNutritionGallery = {},
            isStandalone = true,
            onLogConsumed = { p ->
                cloudViewModel.logConsumedItem(
                    productName = p.name,
                    sugarG = p.sugarGPerPack,
                    proteinG = p.proteinGPerPack,
                    caloriesKcal = p.caloriesKcalPerPack
                )
            },
            onAddToShelf = if (successScreen != null) {
                {
                    scannerViewModel.addBarcodeResultToActiveShelf { msg ->
                        scope.launch { snackbarHostState.showSnackbar(msg) }
                    }
                }
            } else null
        )
    }
}
