package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.TipsAndUpdates
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.BorderHairline
import com.example.ui.theme.Cobalt50
import com.example.ui.theme.Cobalt600
import com.example.ui.theme.Cobalt700
import com.example.ui.theme.Emerald50
import com.example.ui.theme.Emerald500
import com.example.ui.theme.Emerald700
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.Red50
import com.example.ui.theme.Red500
import com.example.ui.theme.Red700
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceMuted

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CaptureHomeView(
    onOpenCamera: () -> Unit,
    onUploadPhoto: () -> Unit,
    onSelectSample: (Int) -> Unit,
    permissionWarning: String?,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = SurfaceCard,
            border = BorderStroke(1.dp, BorderHairline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Image(
                    painter = painterResource(id = R.drawable.img_shelf_hero),
                    contentDescription = "Ilustrasi pemindaian rak minimarket RakLens",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
                )

                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Scan Rak Minimarket, Temukan Pilihan Paling Untung",
                        style = MaterialTheme.typography.headlineSmall,
                        color = InkPrimary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Ambil 1 foto rak produk beserta label harganya. RakLens otomatis menghitung harga per 100ml/100g, mendeteksi promo jebakan, dan mengecek gula serta protein.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkSecondary
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FeatureTag("Harga / 100ml(g)")
                        FeatureTag("Deteksi Promo Jebakan")
                        FeatureTag("Cek Gula & Protein")
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Primary Capture CTA
                    Button(
                        onClick = onOpenCamera,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = InkPrimary,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("camera_scan_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CameraAlt,
                            contentDescription = null,
                            tint = Emerald500,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Buka Kamera / Foto Rak",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Secondary Gallery Upload CTA (Android Photo Picker)
                    OutlinedButton(
                        onClick = onUploadPhoto,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, BorderHairline),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = SurfaceCard,
                            contentColor = InkPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("gallery_upload_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PhotoLibrary,
                            contentDescription = null,
                            tint = Cobalt600,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Upload Foto dari Galeri",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }

                    if (!permissionWarning.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Surface(
                            color = Red50,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, Red500.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = permissionWarning,
                                style = MaterialTheme.typography.bodySmall,
                                color = Red700,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
            }
        }

        // Sample Shelf Photos Section (Real Gemini Vision Scan + Synced to Gallery)
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = SurfaceCard,
            border = BorderStroke(1.dp, BorderHairline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = "Contoh Foto Rak (Siap Tes)",
                    style = MaterialTheme.typography.titleSmall,
                    color = InkPrimary
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Ketuk untuk langsung uji analisis AI, atau pilih lewat tombol Upload Foto karena sudah otomatis tersimpan di Galeri (Pictures/RakLens).",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkSecondary
                )
                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SampleShelfTile(
                        drawableRes = R.drawable.img_sample_shelf_drinks,
                        title = "Rak Minuman",
                        subtitle = "4 item + tag diskon",
                        onClick = { onSelectSample(R.drawable.img_sample_shelf_drinks) },
                        testTag = "sample_drinks_button",
                        modifier = Modifier.weight(1f)
                    )
                    SampleShelfTile(
                        drawableRes = R.drawable.img_sample_shelf_snacks,
                        title = "Rak Snack",
                        subtitle = "4 item + promo hemat",
                        onClick = { onSelectSample(R.drawable.img_sample_shelf_snacks) },
                        testTag = "sample_snacks_button",
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Practical Minimarket Tips Card
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = Cobalt50.copy(alpha = 0.65f),
            border = BorderStroke(1.dp, Cobalt600.copy(alpha = 0.25f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    imageVector = Icons.Filled.TipsAndUpdates,
                    contentDescription = null,
                    tint = Cobalt700,
                    modifier = Modifier.size(18.dp)
                )
                Column {
                    Text(
                        text = "Tips Hasil Scan Paling Akurat",
                        style = MaterialTheme.typography.titleSmall,
                        color = Cobalt700
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Pastikan kemasan produk dan label harga rak terlihat cukup jelas. Jika tidak ada label harga di foto, kamu tetap bisa mengedit harga langsung di hasil scan.",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkPrimary
                    )
                }
            }
        }
    }
}

@Composable
private fun FeatureTag(label: String) {
    Surface(
        color = Emerald50,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, Emerald500.copy(alpha = 0.3f))
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Emerald700,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun SampleShelfTile(
    drawableRes: Int,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = SurfaceCard,
        border = BorderStroke(1.dp, BorderHairline),
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Column {
            Image(
                painter = painterResource(id = drawableRes),
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(4f / 3f)
            )
            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    color = InkPrimary
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = InkSecondary
                )
            }
        }
    }
}

@Composable
fun StagedLoadingView(
    previewBitmap: Bitmap?,
    stageText: String,
    stageIndex: Int,
    modifier: Modifier = Modifier
) {
    val stages = listOf(
        "Mendeteksi produk di rak...",
        "Membaca harga & takaran bersih...",
        "Menghitung perbandingan per 100ml/g..."
    )

    val infiniteTransition = rememberInfiniteTransition(label = "scan_line")
    val scanFraction by infiniteTransition.animateFloat(
        initialValue = 0.05f,
        targetValue = 0.92f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1700, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "scan_fraction"
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (previewBitmap != null) {
            val aspectRatio = remember(previewBitmap) {
                (previewBitmap.width.toFloat() / previewBitmap.height.toFloat().coerceAtLeast(1f)).coerceIn(0.5f, 2f)
            }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = SurfaceCard,
                border = BorderStroke(1.dp, BorderHairline),
                modifier = Modifier.fillMaxWidth()
            ) {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(aspectRatio)
                        .clip(RoundedCornerShape(12.dp))
                ) {
                    Image(
                        bitmap = previewBitmap.asImageBitmap(),
                        contentDescription = "Foto sedang dipindai",
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(InkPrimary.copy(alpha = 0.28f))
                    )
                    // Sweeping Emerald Laser Line
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .offset(y = maxHeight * scanFraction)
                            .height(3.dp)
                            .background(
                                Brush.horizontalGradient(
                                    listOf(
                                        Color.Transparent,
                                        Emerald500,
                                        Color.White,
                                        Emerald500,
                                        Color.Transparent
                                    )
                                )
                            )
                    )
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(12.dp),
            color = SurfaceCard,
            border = BorderStroke(1.dp, BorderHairline),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("loading_stage_card")
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(
                        color = Emerald500,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = stageText,
                        style = MaterialTheme.typography.titleSmall,
                        color = InkPrimary
                    )
                }

                stages.forEachIndexed { index, label ->
                    val isDone = index < stageIndex
                    val isActive = index == stageIndex
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (isDone) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                            contentDescription = null,
                            tint = when {
                                isDone -> Emerald500
                                isActive -> Cobalt600
                                else -> InkMuted.copy(alpha = 0.5f)
                            },
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal
                            ),
                            color = when {
                                isDone -> Emerald700
                                isActive -> InkPrimary
                                else -> InkMuted
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ScanErrorView(
    message: String,
    previewBitmap: Bitmap?,
    isEmptyDetection: Boolean,
    onRetry: () -> Unit,
    onChooseAnotherPhoto: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = SurfaceCard,
        border = BorderStroke(
            1.dp,
            if (isEmptyDetection) Cobalt600.copy(alpha = 0.45f) else Red500.copy(alpha = 0.45f)
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("error_card")
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            if (previewBitmap != null) {
                val aspectRatio = remember(previewBitmap) {
                    (previewBitmap.width.toFloat() / previewBitmap.height.toFloat().coerceAtLeast(1f))
                        .coerceIn(0.65f, 2f)
                }
                Image(
                    bitmap = previewBitmap.asImageBitmap(),
                    contentDescription = "Pratinjau foto yang dianalisis",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(aspectRatio)
                        .clip(RoundedCornerShape(8.dp))
                )
                Spacer(modifier = Modifier.height(12.dp))
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (isEmptyDetection) Icons.Filled.TipsAndUpdates else Icons.Filled.ErrorOutline,
                    contentDescription = null,
                    tint = if (isEmptyDetection) Cobalt700 else Red700,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = if (isEmptyDetection) "Produk Belum Terdeteksi" else "Analisis Foto Gagal",
                    style = MaterialTheme.typography.titleMedium,
                    color = if (isEmptyDetection) Cobalt700 else Red700
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = InkPrimary
            )

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onChooseAnotherPhoto,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, BorderHairline),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text("Pilih Foto Lain", color = InkPrimary)
                }

                Button(
                    onClick = onRetry,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = InkPrimary,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("retry_button")
                ) {
                    Text("Coba Lagi")
                }
            }
        }
    }
}
