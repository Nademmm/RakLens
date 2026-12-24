package com.example.ui.components

import android.net.Uri
import android.util.Log
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceOrientedMeteringPointFactory
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.ImageUtils
import com.example.model.AppLanguage
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.tr
import com.example.ui.theme.RakLensRadii
import kotlinx.coroutines.delay
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

private const val CAM_TAG = "InAppShelfCamera"

/**
 * In-app CameraX shelf capture dialog with live shelf-row framing guide lines,
 * real-time low-light warning via ImageAnalysis, torch toggle, and fallback to system camera.
 */
@Composable
fun InAppShelfCameraDialog(
    onImageCaptured: (Uri) -> Unit,
    onFallbackSystemCamera: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val lang = LocalAppLanguage.current
    val haptics = LocalHapticFeedback.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }

    var cameraProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var torchEnabled by remember { mutableStateOf(false) }
    var isLowLight by remember { mutableStateOf(false) }
    var isCapturing by remember { mutableStateOf(false) }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var zoomRatio by remember { mutableFloatStateOf(1f) }
    var focusPoint by remember { mutableStateOf<Offset?>(null) }
    var previewSize by remember { mutableStateOf(IntSize.Zero) }
    val lastLumaSampleMs = remember { AtomicLong(0L) }

    LaunchedEffect(focusPoint) {
        if (focusPoint != null) {
            delay(1_100L)
            focusPoint = null
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { camera?.cameraControl?.enableTorch(false) }
            runCatching { cameraProvider?.unbindAll() }
            analysisExecutor.shutdown()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .testTag("in_app_camera_dialog")
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    val previewView = PreviewView(ctx).apply {
                        scaleType = PreviewView.ScaleType.FILL_CENTER
                    }
                    val providerFuture = ProcessCameraProvider.getInstance(ctx)
                    providerFuture.addListener({
                        try {
                            val provider = providerFuture.get()
                            cameraProvider = provider
                            val mainExecutor = ContextCompat.getMainExecutor(ctx)
                            val preview = Preview.Builder().build().also {
                                it.surfaceProvider = previewView.surfaceProvider
                            }
                            val capture = ImageCapture.Builder()
                                .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                                .build()
                            val analyzer = ImageAnalysis.Builder()
                                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                .build().also { analysis ->
                                    analysis.setAnalyzer(analysisExecutor) { proxy ->
                                        try {
                                            val now = System.currentTimeMillis()
                                            if (now - lastLumaSampleMs.get() >= 550L) {
                                                lastLumaSampleMs.set(now)
                                                val buffer = proxy.planes.firstOrNull()?.buffer
                                                if (buffer != null && buffer.remaining() > 0) {
                                                    val step = (buffer.remaining() / 200).coerceAtLeast(1)
                                                    var sum = 0L
                                                    var count = 0
                                                    var idx = 0
                                                    while (idx < buffer.remaining()) {
                                                        sum += (buffer.get(idx).toInt() and 0xFF)
                                                        count++
                                                        idx += step
                                                    }
                                                    val avg = if (count > 0) sum.toDouble() / count else 128.0
                                                    val lowLightNow = avg < 58.0
                                                    mainExecutor.execute { isLowLight = lowLightNow }
                                                }
                                            }
                                        } finally {
                                            proxy.close()
                                        }
                                    }
                                }

                            provider.unbindAll()
                            val bound = provider.bindToLifecycle(
                                lifecycleOwner,
                                CameraSelector.DEFAULT_BACK_CAMERA,
                                preview,
                                capture,
                                analyzer
                            )
                            camera = bound
                            imageCapture = capture
                        } catch (e: Exception) {
                            Log.e(CAM_TAG, "Failed to bind CameraX", e)
                            cameraError = "Kamera internal tidak tersedia di perangkat ini."
                        }
                    }, ContextCompat.getMainExecutor(ctx))
                    previewView
                }
            )

            // Shelf-Row Framing Guide Grid + Tap-to-Focus + Pinch-to-Zoom Surface
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { previewSize = it }
                    .pointerInput(camera) {
                        detectTransformGestures { _, _, zoomChange, _ ->
                            val cam = camera ?: return@detectTransformGestures
                            val zoomState = cam.cameraInfo.zoomState.value ?: return@detectTransformGestures
                            val nextZoom = (zoomRatio * zoomChange)
                                .coerceIn(zoomState.minZoomRatio, zoomState.maxZoomRatio.coerceAtMost(5f))
                            zoomRatio = nextZoom
                            runCatching { cam.cameraControl.setZoomRatio(nextZoom) }
                        }
                    }
                    .pointerInput(camera, previewSize) {
                        detectTapGestures { offset ->
                            val cam = camera ?: return@detectTapGestures
                            if (previewSize.width <= 0 || previewSize.height <= 0) return@detectTapGestures
                            focusPoint = offset
                            runCatching {
                                val factory = SurfaceOrientedMeteringPointFactory(
                                    previewSize.width.toFloat(),
                                    previewSize.height.toFloat()
                                )
                                val point = factory.createPoint(offset.x, offset.y)
                                val action = FocusMeteringAction.Builder(point)
                                    .setAutoCancelDuration(3, TimeUnit.SECONDS)
                                    .build()
                                cam.cameraControl.startFocusAndMetering(action)
                            }
                        }
                    }
            ) {
                // Apple/Google Lens-style Corner Viewfinder Brackets + Subtle Shelf Horizon Guide
                val marginX = size.width * 0.06f
                val topY = size.height * 0.16f
                val bottomY = size.height * 0.76f
                val arm = 26.dp.toPx()
                val bracketStroke = 3.dp.toPx()
                val bracketColor = Color.White.copy(alpha = 0.86f)

                // Top-Left
                drawLine(bracketColor, Offset(marginX, topY), Offset(marginX + arm, topY), bracketStroke, StrokeCap.Round)
                drawLine(bracketColor, Offset(marginX, topY), Offset(marginX, topY + arm), bracketStroke, StrokeCap.Round)
                // Top-Right
                drawLine(bracketColor, Offset(size.width - marginX, topY), Offset(size.width - marginX - arm, topY), bracketStroke, StrokeCap.Round)
                drawLine(bracketColor, Offset(size.width - marginX, topY), Offset(size.width - marginX, topY + arm), bracketStroke, StrokeCap.Round)
                // Bottom-Left
                drawLine(bracketColor, Offset(marginX, bottomY), Offset(marginX + arm, bottomY), bracketStroke, StrokeCap.Round)
                drawLine(bracketColor, Offset(marginX, bottomY), Offset(marginX, bottomY - arm), bracketStroke, StrokeCap.Round)
                // Bottom-Right
                drawLine(bracketColor, Offset(size.width - marginX, bottomY), Offset(size.width - marginX - arm, bottomY), bracketStroke, StrokeCap.Round)
                drawLine(bracketColor, Offset(size.width - marginX, bottomY), Offset(size.width - marginX, bottomY - arm), bracketStroke, StrokeCap.Round)

                // Subtle single shelf-row horizon line at center
                val midY = (topY + bottomY) * 0.5f
                drawLine(
                    color = Color.White.copy(alpha = 0.20f),
                    start = Offset(marginX + arm, midY),
                    end = Offset(size.width - marginX - arm, midY),
                    strokeWidth = 1.dp.toPx()
                )

                focusPoint?.let { fp ->
                    drawCircle(
                        color = Color(0xFF00880D),
                        radius = 34.dp.toPx(),
                        center = fp,
                        style = Stroke(width = 2.5.dp.toPx())
                    )
                }
            }

            // Top Toolbar: Close, Guidance, Torch
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .align(Alignment.TopCenter),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    onClick = onDismiss,
                    shape = CircleShape,
                    color = Color(0xCC101820),
                    modifier = Modifier.size(44.dp).testTag("close_in_app_camera_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Close, contentDescription = tr("Close camera", "Tutup kamera"), tint = Color.White)
                    }
                }

                Surface(
                    color = Color(0xCC101820),
                    shape = RakLensRadii.Pill
                ) {
                    Text(
                        text = if (zoomRatio > 1.05f) {
                            String.format(
                                Locale.US,
                                tr("Zoom %.1fx • Tap to focus", "Zoom %.1fx • Ketuk untuk fokus"),
                                zoomRatio
                            )
                        } else {
                            tr("Tap to focus • Pinch to zoom", "Ketuk untuk fokus • Cubit untuk zoom")
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }

                Surface(
                    onClick = {
                        val next = !torchEnabled
                        torchEnabled = next
                        runCatching { camera?.cameraControl?.enableTorch(next) }
                    },
                    shape = CircleShape,
                    color = if (torchEnabled) Color(0xFF00880D) else Color(0xCC101820),
                    modifier = Modifier.size(44.dp).testTag("toggle_camera_torch_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (torchEnabled) Icons.Filled.FlashOn else Icons.Filled.FlashOff,
                            contentDescription = tr("Flashlight", "Lampu flash"),
                            tint = Color.White
                        )
                    }
                }
            }

            // Bottom Controls + Live Low-Light Banner
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(Color(0x99000000))
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (isLowLight && !torchEnabled) {
                    Surface(
                        color = Color(0xFF92400E),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Filled.LightMode, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                            Text(
                                text = tr(
                                    "Low light, turn on flash at top right",
                                    "Cahaya agak gelap, nyalakan flash di kanan atas"
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White
                            )
                        }
                    }
                }

                if (cameraError != null) {
                    Text(
                        text = cameraError.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFFCA5A5)
                    )
                }

                // 1-Tap Zoom Preset Pills (1x / 2x) for quick shelf & price-tag framing
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf(1f to "1x", 2f to "2x").forEach { (targetZoom, label) ->
                        val active = kotlin.math.abs(zoomRatio - targetZoom) < 0.35f
                        Surface(
                            onClick = {
                                val cam = camera ?: return@Surface
                                val zoomState = cam.cameraInfo.zoomState.value ?: return@Surface
                                val clamped = targetZoom.coerceIn(zoomState.minZoomRatio, zoomState.maxZoomRatio.coerceAtMost(5f))
                                zoomRatio = clamped
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                runCatching { cam.cameraControl.setZoomRatio(clamped) }
                            },
                            shape = RakLensRadii.Pill,
                            color = if (active) Color(0xFF00880D) else Color(0xCC101820),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = if (active) 0.35f else 0.16f))
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = {
                            onDismiss()
                            onFallbackSystemCamera()
                        },
                        modifier = Modifier.testTag("fallback_system_camera_button")
                    ) {
                        Text(tr("System Camera", "Kamera HP"), color = Color(0xFFCBD5E1))
                    }

                    // Shutter Button with Haptic Feedback
                    Surface(
                        onClick = {
                            val capture = imageCapture ?: return@Surface
                            if (isCapturing) return@Surface
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            isCapturing = true
                            val file = ImageUtils.createCameraOutputFile(context)
                            val outputOptions = ImageCapture.OutputFileOptions.Builder(file).build()
                            capture.takePicture(
                                outputOptions,
                                ContextCompat.getMainExecutor(context),
                                object : ImageCapture.OnImageSavedCallback {
                                    override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                                        isCapturing = false
                                        val uri = FileProvider.getUriForFile(
                                            context,
                                            "${context.packageName}.fileprovider",
                                            file
                                        )
                                        onImageCaptured(uri)
                                    }

                                    override fun onError(exception: ImageCaptureException) {
                                        isCapturing = false
                                        Log.e(CAM_TAG, "Capture failed", exception)
                                        cameraError = if (lang == AppLanguage.EN) {
                                            "Failed to capture photo. Try again or use System Camera."
                                        } else {
                                            "Gagal mengambil foto. Coba lagi atau pakai Kamera HP."
                                        }
                                    }
                                }
                            )
                        },
                        shape = CircleShape,
                        color = Color.White,
                        border = BorderStroke(4.dp, Color(0xFF00880D)),
                        modifier = Modifier.size(72.dp).testTag("camera_shutter_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (isCapturing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(28.dp),
                                    strokeWidth = 3.dp,
                                    color = Color(0xFF00880D)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.CameraAlt,
                                    contentDescription = tr("Capture shelf photo", "Ambil foto rak"),
                                    tint = Color(0xFF101820),
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.size(72.dp))
                }
            }
        }
    }
}
