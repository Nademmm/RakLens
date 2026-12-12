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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.data.ImageUtils
import com.example.model.ComparisonViewMode
import com.example.ui.components.CaptureHomeView
import com.example.ui.components.CompactComparisonTable
import com.example.ui.components.ComparisonSectionHeader
import com.example.ui.components.EditProductSheet
import com.example.ui.components.HeroVerdictCard
import com.example.ui.components.RankedProductCard
import com.example.ui.components.ScanErrorView
import com.example.ui.components.SpatialShelfViewer
import com.example.ui.components.StagedLoadingView
import com.example.ui.components.TopControlBar
import com.example.ui.theme.SurfaceCanvas
import kotlinx.coroutines.launch

@Composable
fun RakLensApp(
    viewModel: RakLensViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        viewModel.syncSampleGallery(context)
    }

    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var permissionWarning by remember { mutableStateOf<String?>(null) }
    val rationaleText = stringResource(R.string.camera_permission_rationale)

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            permissionWarning = null
            viewModel.analyzeImageUri(context, uri)
        }
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        if (success && uri != null) {
            permissionWarning = null
            viewModel.analyzeImageUri(context, uri)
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

    // Allow system Back from result/loading/error back to capture screen
    if (uiState.screenState !is ScanScreenState.Idle) {
        BackHandler {
            viewModel.resetToCapture()
        }
    }

    Scaffold(
        containerColor = SurfaceCanvas,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopControlBar(
                selectedGoal = uiState.selectedGoal,
                onSelectGoal = viewModel::selectGoal,
                showRescanButton = uiState.screenState !is ScanScreenState.Idle,
                onRescanClick = viewModel::resetToCapture
            )
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val isExpandedLayout = maxWidth >= 840.dp

            when (val screen = uiState.screenState) {
                is ScanScreenState.Idle -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .navigationBarsPadding()
                            .padding(16.dp),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        CaptureHomeView(
                            onOpenCamera = ::handleOpenCamera,
                            onUploadPhoto = ::handleUploadPhoto,
                            onSelectSample = { resId ->
                                permissionWarning = null
                                viewModel.analyzeSampleDrawable(context, resId)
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
                            .navigationBarsPadding()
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
                            .navigationBarsPadding()
                            .padding(16.dp),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        ScanErrorView(
                            message = screen.message,
                            previewBitmap = screen.previewBitmap,
                            isEmptyDetection = screen.isEmptyDetection,
                            onRetry = {
                                if (screen.previewBitmap != null) {
                                    viewModel.retryLastAnalysis()
                                } else {
                                    viewModel.resetToCapture()
                                }
                            },
                            onChooseAnotherPhoto = {
                                viewModel.resetToCapture()
                            },
                            modifier = Modifier.widthIn(max = 600.dp)
                        )
                    }
                }

                is ScanScreenState.Success -> {
                    val listState = rememberLazyListState()
                    val analysis = screen.analysis

                    if (isExpandedLayout) {
                        // Canonical 2-pane layout for tablets/foldables
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .navigationBarsPadding()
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
                                    onToggleOverlay = viewModel::setOverlayVisible,
                                    selectedProductId = uiState.selectedProductId,
                                    onSelectProduct = { id ->
                                        viewModel.selectProduct(id)
                                        val idx = analysis.rankedProducts.indexOfFirst { it.product.id == id }
                                        if (idx >= 0) {
                                            scope.launch {
                                                val target = if (uiState.viewMode == ComparisonViewMode.CARDS) idx + 1 else 1
                                                listState.animateScrollToItem(target)
                                            }
                                        }
                                    }
                                )

                                HeroVerdictCard(analysis = analysis)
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
                                        onChangeViewMode = viewModel::setViewMode
                                    )
                                }

                                if (uiState.viewMode == ComparisonViewMode.CARDS) {
                                    itemsIndexed(
                                        items = analysis.rankedProducts,
                                        key = { _, item -> item.product.id }
                                    ) { _, item ->
                                        RankedProductCard(
                                            item = item,
                                            analysis = analysis,
                                            isSelected = item.product.id == uiState.selectedProductId,
                                            onClick = { viewModel.selectProduct(item.product.id) },
                                            onEditClick = viewModel::openEditor
                                        )
                                    }
                                } else {
                                    item(key = "table") {
                                        CompactComparisonTable(
                                            analysis = analysis,
                                            selectedProductId = uiState.selectedProductId,
                                            onSelectProduct = { id -> viewModel.selectProduct(id) },
                                            onEditClick = viewModel::openEditor
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        // Mobile-first vertical Swiss-grid feed
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .navigationBarsPadding(),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 12.dp,
                                bottom = 28.dp
                            )
                        ) {
                            item(key = "spatial_viewer") {
                                SpatialShelfViewer(
                                    bitmap = screen.bitmap,
                                    rankedProducts = analysis.rankedProducts,
                                    goal = analysis.goal,
                                    showOverlay = uiState.showOverlay,
                                    onToggleOverlay = viewModel::setOverlayVisible,
                                    selectedProductId = uiState.selectedProductId,
                                    onSelectProduct = { id ->
                                        viewModel.selectProduct(id)
                                        val idx = analysis.rankedProducts.indexOfFirst { it.product.id == id }
                                        if (idx >= 0) {
                                            scope.launch {
                                                // Indices: 0=spatial, 1=hero, 2=header, 3+=cards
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
                                HeroVerdictCard(analysis = analysis)
                            }

                            item(key = "comparison_header") {
                                ComparisonSectionHeader(
                                    productCount = analysis.rankedProducts.size,
                                    viewMode = uiState.viewMode,
                                    onChangeViewMode = viewModel::setViewMode
                                )
                            }

                            if (uiState.viewMode == ComparisonViewMode.CARDS) {
                                itemsIndexed(
                                    items = analysis.rankedProducts,
                                    key = { _, item -> item.product.id }
                                ) { _, item ->
                                    RankedProductCard(
                                        item = item,
                                        analysis = analysis,
                                        isSelected = item.product.id == uiState.selectedProductId,
                                        onClick = {
                                            viewModel.selectProduct(item.product.id)
                                            scope.launch {
                                                listState.animateScrollToItem(0)
                                            }
                                        },
                                        onEditClick = viewModel::openEditor
                                    )
                                }
                            } else {
                                item(key = "comparison_table") {
                                    CompactComparisonTable(
                                        analysis = analysis,
                                        selectedProductId = uiState.selectedProductId,
                                        onSelectProduct = { id -> viewModel.selectProduct(id) },
                                        onEditClick = viewModel::openEditor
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

    val editingItem = uiState.editingProduct
    if (editingItem != null) {
        EditProductSheet(
            product = editingItem,
            onDismiss = viewModel::dismissEditor,
            onSave = viewModel::saveProductEdit
        )
    }
}
