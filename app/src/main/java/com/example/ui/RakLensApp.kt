package com.example.ui

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.platform.LocalContext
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
import com.example.R
import com.example.auth.authStateFlow
import com.example.auth.signOut
import com.example.data.ImageUtils
import com.example.data.ProductCatalogRepository
import com.example.data.ShelfCloudRepository
import com.example.domain.ShelfMathEngine
import com.example.model.ComparisonViewMode
import com.example.model.DietPreferences
import com.example.model.ProductFilter
import com.example.model.ShelfAnalysisResult
import com.example.ui.auth.AuthScreen
import com.example.ui.components.CaptureHomeView
import com.example.ui.components.CompactComparisonTable
import com.example.ui.components.ComparisonSectionHeader
import com.example.ui.components.DietPreferencesSheet
import com.example.ui.components.EditProductSheet
import com.example.ui.components.FavoritesTabScreen
import com.example.ui.components.HeroVerdictCard
import com.example.ui.components.HistoryTabScreen
import com.example.ui.components.ProductDetailSheet
import com.example.ui.components.ProductFilterBar
import com.example.ui.components.RankedProductCard
import com.example.ui.components.ScanErrorView
import com.example.ui.components.SpatialShelfViewer
import com.example.ui.components.StagedLoadingView
import com.example.ui.components.TopControlBar
import com.example.ui.components.filterRankedProducts
import com.example.ui.theme.RakLensThemeTokens
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

// Set true when ready to require Google Sign-In before entering the app.
private const val REQUIRE_LOGIN_GATE = false

private enum class RakLensTab(val label: String) {
    SCAN("Scan Rak"),
    HISTORY("Riwayat"),
    FAVORITES("Favorit")
}

@Composable
fun RakLensApp(
    darkTheme: Boolean = false,
    onToggleDarkTheme: (Boolean) -> Unit = {},
    dietPreferences: DietPreferences = DietPreferences(),
    onUpdateDietPreferences: (DietPreferences) -> Unit = {}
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
                dietPreferences = dietPreferences,
                onUpdateDietPreferences = onUpdateDietPreferences,
                onRequestSignIn = { showOptionalAuth = true }
            )
        }
    }
}

@Composable
private fun RakLensMainShell(
    user: FirebaseUser?,
    darkTheme: Boolean,
    onToggleDarkTheme: (Boolean) -> Unit,
    dietPreferences: DietPreferences,
    onUpdateDietPreferences: (DietPreferences) -> Unit,
    onRequestSignIn: () -> Unit
) {
    val colors = RakLensThemeTokens.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val sessionKey = user?.uid ?: "guest"
    val cloudRepository = remember(sessionKey, context) { ShelfCloudRepository(context) }
    val catalogRepository = remember(context) { ProductCatalogRepository(context) }

    val scannerViewModel: RakLensViewModel = viewModel(
        key = "scanner_$sessionKey",
        factory = viewModelFactory {
            initializer {
                RakLensViewModel(catalogRepository = catalogRepository)
            }
        }
    )
    val cloudViewModel: CloudHistoryViewModel = viewModel(
        key = "cloud_$sessionKey",
        factory = viewModelFactory {
            initializer {
                CloudHistoryViewModel(
                    repository = cloudRepository,
                    currentUserId = user?.uid.orEmpty()
                )
            }
        }
    )

    val uiState by scannerViewModel.uiState.collectAsStateWithLifecycle()
    val historyState by cloudViewModel.historyState.collectAsStateWithLifecycle()
    val favoritesState by cloudViewModel.favoritesState.collectAsStateWithLifecycle()
    val favoriteNames by cloudViewModel.favoriteNames.collectAsStateWithLifecycle()
    val isSavingScan by cloudViewModel.isSavingScan.collectAsStateWithLifecycle()
    val savedSignatures by cloudViewModel.savedSignatures.collectAsStateWithLifecycle()
    val actionMessage by cloudViewModel.actionMessage.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var selectedTab by rememberSaveable { mutableStateOf(RakLensTab.SCAN) }
    var showDietPrefsSheet by rememberSaveable { mutableStateOf(false) }

    fun shareAnalysisVerdict(analysis: ShelfAnalysisResult) {
        val summaryText = ShelfMathEngine.buildShareSummaryText(analysis)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Hasil Perbandingan RakLens")
            putExtra(Intent.EXTRA_TEXT, summaryText)
        }
        try {
            context.startActivity(Intent.createChooser(sendIntent, "Bagikan hasil scan RakLens"))
        } catch (e: ActivityNotFoundException) {
            scope.launch {
                snackbarHostState.showSnackbar("Tidak ada aplikasi berbagi yang tersedia.")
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
            scannerViewModel.scanNutritionLabelUri(
                context = context,
                productId = targetNutritionProductId,
                uri = capturedUri
            ) { verifiedProduct ->
                scope.launch {
                    if (user != null) {
                        cloudRepository.saveNutritionSubmission(verifiedProduct)
                    }
                    snackbarHostState.showSnackbar("Tabel gizi berhasil diverifikasi dari foto kemasan.")
                }
            }
        } else {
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
            launchCameraCapture()
        } else {
            pendingNutritionProductId = null
            permissionWarning = rationaleText
        }
    }

    fun handleOpenCamera() {
        pendingNutritionProductId = null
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

    fun handleUploadPhoto() {
        pendingNutritionProductId = null
        photoPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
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

    fun promptSignInForCloud(featureLabel: String) {
        scope.launch {
            val result = snackbarHostState.showSnackbar(
                message = "Masuk Google dulu untuk $featureLabel ke cloud.",
                actionLabel = "Masuk",
                duration = SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed) {
                onRequestSignIn()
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
                onSelectGoal = scannerViewModel::selectGoal,
                showGoalBar = selectedTab == RakLensTab.SCAN,
                showRescanButton = selectedTab == RakLensTab.SCAN && uiState.screenState !is ScanScreenState.Idle,
                onRescanClick = scannerViewModel::resetToCapture,
                isSignedIn = user != null,
                userDisplayName = user?.displayName,
                userEmail = user?.email,
                darkTheme = darkTheme,
                onToggleDarkTheme = onToggleDarkTheme,
                onSignInClick = onRequestSignIn,
                onSignOutClick = {
                    signOut(credentialManager = credentialManager, scope = scope)
                },
                onOpenDietPreferences = { showDietPrefsSheet = true }
            )
        },
        bottomBar = {
            Column(modifier = Modifier.fillMaxWidth()) {
                HorizontalDivider(thickness = 1.dp, color = colors.borderHairline)
                NavigationBar(
                    containerColor = colors.surfaceCard
                ) {
                    val navColors = NavigationBarItemDefaults.colors(
                        selectedIconColor = colors.cobaltText,
                        selectedTextColor = colors.cobaltText,
                        indicatorColor = colors.cobaltBg,
                        unselectedIconColor = colors.inkSecondary,
                        unselectedTextColor = colors.inkSecondary
                    )

                    NavigationBarItem(
                        selected = selectedTab == RakLensTab.SCAN,
                        onClick = { selectedTab = RakLensTab.SCAN },
                        icon = {
                            Icon(
                                imageVector = Icons.Filled.CenterFocusStrong,
                                contentDescription = "Tab Scan Rak"
                            )
                        },
                        label = {
                            Text(
                                text = RakLensTab.SCAN.label,
                                style = MaterialTheme.typography.labelMedium
                            )
                        },
                        colors = navColors,
                        modifier = Modifier.testTag("nav_tab_scan")
                    )

                    NavigationBarItem(
                        selected = selectedTab == RakLensTab.HISTORY,
                        onClick = { selectedTab = RakLensTab.HISTORY },
                        icon = {
                            Icon(
                                imageVector = Icons.Filled.History,
                                contentDescription = "Tab Riwayat Scan"
                            )
                        },
                        label = {
                            Text(
                                text = RakLensTab.HISTORY.label,
                                style = MaterialTheme.typography.labelMedium
                            )
                        },
                        colors = navColors,
                        modifier = Modifier.testTag("nav_tab_history")
                    )

                    NavigationBarItem(
                        selected = selectedTab == RakLensTab.FAVORITES,
                        onClick = { selectedTab = RakLensTab.FAVORITES },
                        icon = {
                            Icon(
                                imageVector = Icons.Filled.Bookmark,
                                contentDescription = "Tab Daftar Favorit"
                            )
                        },
                        label = {
                            Text(
                                text = RakLensTab.FAVORITES.label,
                                style = MaterialTheme.typography.labelMedium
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

            when (selectedTab) {
                RakLensTab.HISTORY -> {
                    HistoryTabScreen(
                        state = historyState,
                        isSignedIn = user != null,
                        onSignInClick = onRequestSignIn,
                        onDeleteHistory = cloudViewModel::deleteHistory,
                        onRetry = cloudViewModel::retryHistory,
                        onGoToScan = { selectedTab = RakLensTab.SCAN }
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
                        onGoToScan = { selectedTab = RakLensTab.SCAN }
                    )
                }

                RakLensTab.SCAN -> {
                    when (val screen = uiState.screenState) {
                        is ScanScreenState.Idle -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(16.dp),
                                contentAlignment = Alignment.TopCenter
                            ) {
                                CaptureHomeView(
                                    onOpenCamera = ::handleOpenCamera,
                                    onUploadPhoto = ::handleUploadPhoto,
                                    onSelectSample = { resId ->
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
                                    modifier = Modifier.widthIn(max = 600.dp)
                                )
                            }
                        }

                        is ScanScreenState.Success -> {
                            val listState = rememberLazyListState()
                            val analysis = screen.analysis
                            val filteredProducts = remember(analysis.rankedProducts, uiState.activeFilter) {
                                filterRankedProducts(analysis.rankedProducts, uiState.activeFilter)
                            }
                            val isSavedHistory = cloudViewModel.buildScanSignature(analysis) in savedSignatures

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

                                        HeroVerdictCard(
                                            analysis = analysis,
                                            isSavingHistory = isSavingScan,
                                            isSavedHistory = isSavedHistory,
                                            onSaveHistoryClick = {
                                                if (user != null) {
                                                    cloudViewModel.saveCurrentScan(analysis)
                                                } else {
                                                    promptSignInForCloud("menyimpan riwayat")
                                                }
                                            },
                                            onShareClick = { shareAnalysisVerdict(analysis) }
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
                                                onChangeViewMode = scannerViewModel::setViewMode
                                            )
                                        }

                                        item(key = "filter_bar") {
                                            ProductFilterBar(
                                                analysis = analysis,
                                                activeFilter = uiState.activeFilter,
                                                onSelectFilter = scannerViewModel::setFilter
                                            )
                                        }

                                        if (uiState.viewMode == ComparisonViewMode.CARDS) {
                                            itemsIndexed(
                                                items = filteredProducts,
                                                key = { _, item -> item.product.id }
                                            ) { _, item ->
                                                val isFav = item.product.name.trim().lowercase() in favoriteNames
                                                RankedProductCard(
                                                    item = item,
                                                    analysis = analysis,
                                                    isSelected = item.product.id == uiState.selectedProductId,
                                                    onClick = { scannerViewModel.selectProduct(item.product.id) },
                                                    onEditClick = scannerViewModel::openEditor,
                                                    onDetailClick = { product ->
                                                        scannerViewModel.openProductDetail(product.id)
                                                    },
                                                    avoidedAllergens = dietPreferences.avoidedAllergens,
                                                    isFavorite = isFav,
                                                    onToggleFavorite = { ranked ->
                                                        if (user != null) {
                                                            cloudViewModel.toggleFavoriteProduct(ranked)
                                                        } else {
                                                            promptSignInForCloud("menyimpan favorit")
                                                        }
                                                    }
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
                                        start = 16.dp,
                                        end = 16.dp,
                                        top = 12.dp,
                                        bottom = 24.dp
                                    )
                                ) {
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
                                            onSelectProduct = { id ->
                                                scannerViewModel.selectProduct(id)
                                                if (uiState.activeFilter != ProductFilter.SEMUA) {
                                                    scannerViewModel.setFilter(ProductFilter.SEMUA)
                                                }
                                                val idx = analysis.rankedProducts.indexOfFirst { it.product.id == id }
                                                if (idx >= 0) {
                                                    scope.launch {
                                                        val targetIndex = if (uiState.viewMode == ComparisonViewMode.CARDS) {
                                                            4 + idx
                                                        } else {
                                                            4
                                                        }
                                                        listState.animateScrollToItem(targetIndex)
                                                    }
                                                }
                                            }
                                        )
                                    }

                                    item(key = "hero_verdict") {
                                        HeroVerdictCard(
                                            analysis = analysis,
                                            isSavingHistory = isSavingScan,
                                            isSavedHistory = isSavedHistory,
                                            onSaveHistoryClick = {
                                                if (user != null) {
                                                    cloudViewModel.saveCurrentScan(analysis)
                                                } else {
                                                    promptSignInForCloud("menyimpan riwayat")
                                                }
                                            },
                                            onShareClick = { shareAnalysisVerdict(analysis) }
                                        )
                                    }

                                    item(key = "comparison_header") {
                                        ComparisonSectionHeader(
                                            productCount = filteredProducts.size,
                                            viewMode = uiState.viewMode,
                                            onChangeViewMode = scannerViewModel::setViewMode
                                        )
                                    }

                                    item(key = "filter_bar") {
                                        ProductFilterBar(
                                            analysis = analysis,
                                            activeFilter = uiState.activeFilter,
                                            onSelectFilter = scannerViewModel::setFilter
                                        )
                                    }

                                    if (uiState.viewMode == ComparisonViewMode.CARDS) {
                                        itemsIndexed(
                                            items = filteredProducts,
                                            key = { _, item -> item.product.id }
                                        ) { _, item ->
                                            val isFav = item.product.name.trim().lowercase() in favoriteNames
                                            RankedProductCard(
                                                item = item,
                                                analysis = analysis,
                                                isSelected = item.product.id == uiState.selectedProductId,
                                                onClick = {
                                                    scannerViewModel.selectProduct(item.product.id)
                                                    scope.launch {
                                                        listState.animateScrollToItem(0)
                                                    }
                                                },
                                                onEditClick = scannerViewModel::openEditor,
                                                onDetailClick = { product ->
                                                    scannerViewModel.openProductDetail(product.id)
                                                },
                                                avoidedAllergens = dietPreferences.avoidedAllergens,
                                                isFavorite = isFav,
                                                onToggleFavorite = { ranked ->
                                                    if (user != null) {
                                                        cloudViewModel.toggleFavoriteProduct(ranked)
                                                    } else {
                                                        promptSignInForCloud("menyimpan favorit")
                                                    }
                                                }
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
                                                }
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

    val editingItem = uiState.editingProduct
    if (editingItem != null) {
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
                    snackbarHostState.showSnackbar("Produk dihapus dari perbandingan rak.")
                }
            }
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
            onToggleFavorite = { ranked ->
                if (user != null) {
                    cloudViewModel.toggleFavoriteProduct(ranked)
                } else {
                    promptSignInForCloud("menyimpan favorit")
                }
            },
            onScanNutritionCamera = ::handleScanNutritionCamera,
            onScanNutritionGallery = ::handleScanNutritionGallery
        )
    }

    if (showDietPrefsSheet) {
        DietPreferencesSheet(
            currentPreferences = dietPreferences,
            onDismiss = { showDietPrefsSheet = false },
            onSave = { updated ->
                onUpdateDietPreferences(updated)
                showDietPrefsSheet = false
                scope.launch {
                    snackbarHostState.showSnackbar("Preferensi gizi & alergen tersimpan.")
                }
            }
        )
    }
}
