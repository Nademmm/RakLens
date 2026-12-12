package com.example.ui

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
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
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.auth.authStateFlow
import com.example.auth.signOut
import com.example.data.ImageUtils
import com.example.data.ShelfCloudRepository
import com.example.model.ComparisonViewMode
import com.example.ui.auth.AuthScreen
import com.example.ui.components.CaptureHomeView
import com.example.ui.components.CompactComparisonTable
import com.example.ui.components.ComparisonSectionHeader
import com.example.ui.components.EditProductSheet
import com.example.ui.components.FavoritesTabScreen
import com.example.ui.components.HeroVerdictCard
import com.example.ui.components.HistoryTabScreen
import com.example.ui.components.RankedProductCard
import com.example.ui.components.ScanErrorView
import com.example.ui.components.SpatialShelfViewer
import com.example.ui.components.StagedLoadingView
import com.example.ui.components.TopControlBar
import com.example.ui.theme.BorderHairline
import com.example.ui.theme.Cobalt50
import com.example.ui.theme.Cobalt700
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.SurfaceCanvas
import com.example.ui.theme.SurfaceCard
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch

private enum class RakLensTab(val label: String) {
    SCAN("Scan Rak"),
    HISTORY("Riwayat"),
    FAVORITES("Favorit")
}

@Composable
fun RakLensApp() {
    val currentUser by remember { Firebase.auth.authStateFlow() }
        .collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = {})
    } else {
        key(user.uid) {
            AuthenticatedRakLensShell(user = user)
        }
    }
}

@Composable
private fun AuthenticatedRakLensShell(
    user: FirebaseUser
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val cloudRepository = remember(user.uid, context) { ShelfCloudRepository(context) }

    val scannerViewModel: RakLensViewModel = viewModel(key = user.uid)
    val cloudViewModel: CloudHistoryViewModel = viewModel(
        key = user.uid,
        factory = viewModelFactory {
            initializer {
                CloudHistoryViewModel(
                    repository = cloudRepository,
                    currentUserId = user.uid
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

    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var permissionWarning by remember { mutableStateOf<String?>(null) }
    val rationaleText = stringResource(R.string.camera_permission_rationale)

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            permissionWarning = null
            selectedTab = RakLensTab.SCAN
            scannerViewModel.analyzeImageUri(context, uri)
        }
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        if (success && uri != null) {
            permissionWarning = null
            selectedTab = RakLensTab.SCAN
            scannerViewModel.analyzeImageUri(context, uri)
        }
    }

    fun launchCameraCapture() {
        val outputFile = ImageUtils.createCameraOutputFile(context)
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            outputFile
        )
        pendingCameraUri = uri
        takePictureLauncher.launch(uri)
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            permissionWarning = null
            launchCameraCapture()
        } else {
            permissionWarning = rationaleText
        }
    }

    fun handleOpenCamera() {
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

    Scaffold(
        containerColor = SurfaceCanvas,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopControlBar(
                selectedGoal = uiState.selectedGoal,
                onSelectGoal = scannerViewModel::selectGoal,
                showGoalBar = selectedTab == RakLensTab.SCAN,
                showRescanButton = selectedTab == RakLensTab.SCAN && uiState.screenState !is ScanScreenState.Idle,
                onRescanClick = scannerViewModel::resetToCapture,
                userDisplayName = user.displayName,
                userEmail = user.email,
                onSignOutClick = {
                    signOut(credentialManager = credentialManager, scope = scope)
                }
            )
        },
        bottomBar = {
            Column(modifier = Modifier.fillMaxWidth()) {
                HorizontalDivider(thickness = 1.dp, color = BorderHairline)
                NavigationBar(
                    containerColor = SurfaceCard
                ) {
                    val navColors = NavigationBarItemDefaults.colors(
                        selectedIconColor = Cobalt700,
                        selectedTextColor = Cobalt700,
                        indicatorColor = Cobalt50,
                        unselectedIconColor = InkSecondary,
                        unselectedTextColor = InkSecondary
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
                        onDeleteHistory = cloudViewModel::deleteHistory,
                        onGoToScan = { selectedTab = RakLensTab.SCAN }
                    )
                }

                RakLensTab.FAVORITES -> {
                    FavoritesTabScreen(
                        state = favoritesState,
                        onTogglePurchased = cloudViewModel::toggleFavoritePurchased,
                        onDeleteFavorite = cloudViewModel::deleteFavorite,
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
                                            onSelectProduct = { id ->
                                                scannerViewModel.selectProduct(id)
                                                val idx = analysis.rankedProducts.indexOfFirst { it.product.id == id }
                                                if (idx >= 0) {
                                                    scope.launch {
                                                        val target = if (uiState.viewMode == ComparisonViewMode.CARDS) idx + 1 else 1
                                                        listState.animateScrollToItem(target)
                                                    }
                                                }
                                            }
                                        )

                                        HeroVerdictCard(
                                            analysis = analysis,
                                            isSavingHistory = isSavingScan,
                                            isSavedHistory = isSavedHistory,
                                            onSaveHistoryClick = { cloudViewModel.saveCurrentScan(analysis) }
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
                                                productCount = analysis.rankedProducts.size,
                                                viewMode = uiState.viewMode,
                                                onChangeViewMode = scannerViewModel::setViewMode
                                            )
                                        }

                                        if (uiState.viewMode == ComparisonViewMode.CARDS) {
                                            itemsIndexed(
                                                items = analysis.rankedProducts,
                                                key = { _, item -> item.product.id }
                                            ) { _, item ->
                                                val isFav = item.product.name.trim().lowercase() in favoriteNames
                                                RankedProductCard(
                                                    item = item,
                                                    analysis = analysis,
                                                    isSelected = item.product.id == uiState.selectedProductId,
                                                    onClick = { scannerViewModel.selectProduct(item.product.id) },
                                                    onEditClick = scannerViewModel::openEditor,
                                                    isFavorite = isFav,
                                                    onToggleFavorite = cloudViewModel::toggleFavoriteProduct
                                                )
                                            }
                                        } else {
                                            item(key = "table") {
                                                CompactComparisonTable(
                                                    analysis = analysis,
                                                    selectedProductId = uiState.selectedProductId,
                                                    onSelectProduct = { id -> scannerViewModel.selectProduct(id) },
                                                    onEditClick = scannerViewModel::openEditor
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
                                            onSelectProduct = { id ->
                                                scannerViewModel.selectProduct(id)
                                                val idx = analysis.rankedProducts.indexOfFirst { it.product.id == id }
                                                if (idx >= 0) {
                                                    scope.launch {
                                                        val targetIndex = if (uiState.viewMode == ComparisonViewMode.CARDS) {
                                                            3 + idx
                                                        } else {
                                                            3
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
                                            onSaveHistoryClick = { cloudViewModel.saveCurrentScan(analysis) }
                                        )
                                    }

                                    item(key = "comparison_header") {
                                        ComparisonSectionHeader(
                                            productCount = analysis.rankedProducts.size,
                                            viewMode = uiState.viewMode,
                                            onChangeViewMode = scannerViewModel::setViewMode
                                        )
                                    }

                                    if (uiState.viewMode == ComparisonViewMode.CARDS) {
                                        itemsIndexed(
                                            items = analysis.rankedProducts,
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
                                                isFavorite = isFav,
                                                onToggleFavorite = cloudViewModel::toggleFavoriteProduct
                                            )
                                        }
                                    } else {
                                        item(key = "comparison_table") {
                                            CompactComparisonTable(
                                                analysis = analysis,
                                                selectedProductId = uiState.selectedProductId,
                                                onSelectProduct = { id -> scannerViewModel.selectProduct(id) },
                                                onEditClick = scannerViewModel::openEditor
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
            onSave = scannerViewModel::saveProductEdit
        )
    }
}
