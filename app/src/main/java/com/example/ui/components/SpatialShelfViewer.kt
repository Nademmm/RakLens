package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.ZoomOutMap
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import com.example.model.RankedProduct
import com.example.model.ShoppingGoal
import com.example.ui.theme.Amber500
import com.example.ui.theme.Cobalt600
import com.example.ui.theme.Emerald500
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.RakLensThemeTokens
import com.example.ui.theme.Red500

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SpatialShelfViewer(
    bitmap: Bitmap,
    rankedProducts: List<RankedProduct>,
    goal: ShoppingGoal,
    showOverlay: Boolean,
    onToggleOverlay: (Boolean) -> Unit,
    selectedProductId: String?,
    onSelectProduct: (String) -> Unit,
    duplicateMergedCount: Int = 0,
    skippedObscuredCount: Int = 0,
    isAllNonFood: Boolean = false,
    modifier: Modifier = Modifier
) {
    val colors = RakLensThemeTokens.colors
    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
    val aspectRatio = remember(bitmap) {
        (bitmap.width.toFloat() / bitmap.height.toFloat().coerceAtLeast(1f)).coerceIn(0.45f, 2.2f)
    }
    var showFullscreenZoom by remember(bitmap) { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = colors.surfaceCard,
        border = BorderStroke(1.dp, colors.borderHairline),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Card Header with Overlay Switch
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Layers,
                        contentDescription = null,
                        tint = colors.cobaltAccent,
                        modifier = Modifier.size(18.dp)
                    )
                    Column {
                        Text(
                            text = "Peta Produk Rak (${rankedProducts.size} produk unik)",
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.inkPrimary
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.TouchApp,
                                contentDescription = null,
                                tint = colors.inkSecondary,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = "Ketuk kotak pada foto untuk detail",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.inkSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        onClick = { showFullscreenZoom = true },
                        shape = RoundedCornerShape(8.dp),
                        color = colors.surfaceMuted,
                        border = BorderStroke(1.dp, colors.borderHairline),
                        modifier = Modifier
                            .size(44.dp)
                            .testTag("zoom_shelf_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.ZoomOutMap,
                                contentDescription = "Perbesar foto rak",
                                tint = colors.inkPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Text(
                        text = "Overlay",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.inkPrimary
                    )
                    Switch(
                        checked = showOverlay,
                        onCheckedChange = onToggleOverlay,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = colors.emeraldAccent,
                            uncheckedThumbColor = colors.inkSecondary,
                            uncheckedTrackColor = colors.surfaceMuted
                        ),
                        modifier = Modifier.testTag("overlay_toggle_switch")
                    )
                }
            }

            // Tightly-wrapped image container so bounding boxes never drift
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(aspectRatio)
                    .background(colors.surfaceMuted)
                    .clip(RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp))
            ) {
                val containerW = maxWidth
                val containerH = maxHeight

                Image(
                    bitmap = imageBitmap,
                    contentDescription = "Foto rak minimarket yang dianalisis",
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier.fillMaxSize()
                )

                androidx.compose.animation.AnimatedVisibility(
                    visible = showOverlay,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier.fillMaxSize()
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        rankedProducts.forEach { item ->
                            val isSelected = item.product.id == selectedProductId
                            val box = item.product.box2d

                            val borderColor = when {
                                item.isWinnerForGoal -> Emerald500
                                item.isFakePromo || item.isHighSugar -> Red500
                                item.isOverpriced -> Amber500
                                isSelected -> Cobalt600
                                else -> Color.White.copy(alpha = 0.92f)
                            }

                            val pillBgColor = when {
                                item.isWinnerForGoal -> Color(0xFF047857)
                                item.isFakePromo || item.isHighSugar -> Color(0xFFB91C1C)
                                item.isOverpriced -> Color(0xFFB45309)
                                isSelected -> Cobalt600
                                else -> InkPrimary.copy(alpha = 0.90f)
                            }

                            val boxWidth = (containerW * box.widthFraction).coerceIn(32.dp, containerW)
                            val boxHeight = (containerH * box.heightFraction).coerceIn(32.dp, containerH)
                            val maxOffsetX = (containerW - boxWidth).coerceAtLeast(0.dp)
                            val maxOffsetY = (containerH - boxHeight).coerceAtLeast(0.dp)
                            val offsetX = (containerW * box.leftFraction).coerceIn(0.dp, maxOffsetX)
                            val offsetY = (containerH * box.topFraction).coerceIn(0.dp, maxOffsetY)

                            // Use compact rank badge on narrow bottles so labels never clip into "#1 T..."
                            val isCompactBox = boxWidth < 96.dp
                            val isNutritionGoal = goal == ShoppingGoal.RENDAH_GULA || goal == ShoppingGoal.TINGGI_PROTEIN
                            val pillText = if (isCompactBox) {
                                "#${item.rank}"
                            } else {
                                when {
                                    item.isWinnerForGoal -> if (isAllNonFood && isNutritionGoal) "#1 TERHEMAT" else goal.winnerBadge
                                    item.isFakePromo -> "#${item.rank} JEBAKAN"
                                    item.isOverpriced -> "#${item.rank} KURANG HEMAT"
                                    item.isHighSugar -> "#${item.rank} GULA TINGGI"
                                    else -> "#${item.rank}"
                                }
                            }

                            val fillColor = when {
                                isSelected -> borderColor.copy(alpha = 0.24f)
                                item.isWinnerForGoal -> Emerald500.copy(alpha = 0.12f)
                                item.isFakePromo || item.isHighSugar -> Red500.copy(alpha = 0.10f)
                                else -> Color.Transparent
                            }

                            val zOrder = when {
                                isSelected -> 3f
                                item.isWinnerForGoal -> 2f
                                else -> 1f
                            }

                            Box(
                                modifier = Modifier
                                    .zIndex(zOrder)
                                    .offset(x = offsetX, y = offsetY)
                                    .size(width = boxWidth, height = boxHeight)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(fillColor)
                                    .border(
                                        width = if (isSelected || item.isWinnerForGoal) 2.5.dp else 1.5.dp,
                                        color = borderColor,
                                        shape = RoundedCornerShape(6.dp)
                                    )
                                    .semantics {
                                        contentDescription = "Peringkat ${item.rank}, ${item.product.name}, $pillText"
                                    }
                                    .clickable(role = Role.Button) { onSelectProduct(item.product.id) }
                                    .testTag("bbox_${item.product.id}")
                            ) {
                                Surface(
                                    color = pillBgColor,
                                    shape = RoundedCornerShape(bottomEnd = 6.dp, topStart = 4.dp),
                                    modifier = Modifier.align(Alignment.TopStart)
                                ) {
                                    Text(
                                        text = pillText,
                                        color = Color.White,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Compact Color Legend Bar (wraps cleanly on narrow phones)
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                LegendDot(color = colors.emeraldAccent, textColor = colors.emeraldText, label = "Terbaik")
                LegendDot(color = colors.amberAccent, textColor = colors.amberText, label = "Kurang Hemat")
                LegendDot(color = colors.redAccent, textColor = colors.redText, label = "Jebakan / Gula Tinggi")
            }

            if (duplicateMergedCount > 0 || skippedObscuredCount > 0) {
                val notes = buildList {
                    if (duplicateMergedCount > 0) {
                        add("$duplicateMergedCount kemasan duplikat digabung")
                    }
                    if (skippedObscuredCount > 0) {
                        add("$skippedObscuredCount produk buram/tertutup dilewati agar akurat")
                    }
                }.joinToString(" • ")
                Text(
                    text = notes,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkSecondary,
                    modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 10.dp)
                )
            }
        }
    }

    if (showFullscreenZoom) {
        FullscreenZoomableShelfDialog(
            bitmap = bitmap,
            rankedProducts = rankedProducts,
            goal = goal,
            showOverlay = showOverlay,
            selectedProductId = selectedProductId,
            isAllNonFood = isAllNonFood,
            onDismiss = { showFullscreenZoom = false },
            onSelectProduct = { id ->
                showFullscreenZoom = false
                onSelectProduct(id)
            }
        )
    }
}

@Composable
private fun FullscreenZoomableShelfDialog(
    bitmap: Bitmap,
    rankedProducts: List<RankedProduct>,
    goal: ShoppingGoal,
    showOverlay: Boolean,
    selectedProductId: String?,
    isAllNonFood: Boolean,
    onDismiss: () -> Unit,
    onSelectProduct: (String) -> Unit
) {
    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
    val aspectRatio = remember(bitmap) {
        (bitmap.width.toFloat() / bitmap.height.toFloat().coerceAtLeast(1f)).coerceIn(0.45f, 2.2f)
    }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF070B14))
                .testTag("fullscreen_zoom_dialog")
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val newScale = (scale * zoom).coerceIn(1f, 4f)
                            scale = newScale
                            offset = if (newScale <= 1.02f) {
                                Offset.Zero
                            } else {
                                val maxX = (size.width * (newScale - 1f)) / 2f
                                val maxY = (size.height * (newScale - 1f)) / 2f
                                Offset(
                                    x = (offset.x + pan.x).coerceIn(-maxX, maxX),
                                    y = (offset.y + pan.y).coerceIn(-maxY, maxY)
                                )
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(aspectRatio)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        }
                ) {
                    val containerW = maxWidth
                    val containerH = maxHeight
                    Image(
                        bitmap = imageBitmap,
                        contentDescription = "Tampilan perbesar foto rak",
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier.fillMaxSize()
                    )

                    if (showOverlay) {
                        rankedProducts.forEach { item ->
                            val isSelected = item.product.id == selectedProductId
                            val box = item.product.box2d
                            val borderColor = when {
                                item.isWinnerForGoal -> Emerald500
                                item.isFakePromo || item.isHighSugar -> Red500
                                item.isOverpriced -> Amber500
                                isSelected -> Cobalt600
                                else -> Color.White.copy(alpha = 0.92f)
                            }
                            val pillBgColor = when {
                                item.isWinnerForGoal -> Color(0xFF047857)
                                item.isFakePromo || item.isHighSugar -> Color(0xFFB91C1C)
                                item.isOverpriced -> Color(0xFFB45309)
                                isSelected -> Cobalt600
                                else -> InkPrimary.copy(alpha = 0.90f)
                            }
                            val boxWidth = (containerW * box.widthFraction).coerceIn(28.dp, containerW)
                            val boxHeight = (containerH * box.heightFraction).coerceIn(28.dp, containerH)
                            val offsetX = (containerW * box.leftFraction).coerceIn(0.dp, (containerW - boxWidth).coerceAtLeast(0.dp))
                            val offsetY = (containerH * box.topFraction).coerceIn(0.dp, (containerH - boxHeight).coerceAtLeast(0.dp))
                            val isNutritionGoal = goal == ShoppingGoal.RENDAH_GULA || goal == ShoppingGoal.TINGGI_PROTEIN
                            val pillText = if (boxWidth < 90.dp) "#${item.rank}" else when {
                                item.isWinnerForGoal -> if (isAllNonFood && isNutritionGoal) "#1 TERHEMAT" else goal.winnerBadge
                                item.isFakePromo -> "#${item.rank} JEBAKAN"
                                item.isOverpriced -> "#${item.rank} KURANG HEMAT"
                                item.isHighSugar -> "#${item.rank} GULA TINGGI"
                                else -> "#${item.rank}"
                            }

                            Box(
                                modifier = Modifier
                                    .offset(x = offsetX, y = offsetY)
                                    .size(width = boxWidth, height = boxHeight)
                                    .clip(RoundedCornerShape(6.dp))
                                    .border(
                                        width = if (isSelected || item.isWinnerForGoal) 2.dp else 1.5.dp,
                                        color = borderColor,
                                        shape = RoundedCornerShape(6.dp)
                                    )
                                    .clickable { onSelectProduct(item.product.id) }
                            ) {
                                Surface(
                                    color = pillBgColor,
                                    shape = RoundedCornerShape(bottomEnd = 6.dp, topStart = 4.dp),
                                    modifier = Modifier.align(Alignment.TopStart)
                                ) {
                                    Text(
                                        text = pillText,
                                        color = Color.White,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Top overlay toolbar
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
                    color = Color(0xCC0F172A),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = "Cubit untuk zoom (${String.format("%.1fx", scale)})",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (scale > 1.05f) {
                        Surface(
                            onClick = {
                                scale = 1f
                                offset = Offset.Zero
                            },
                            color = Color(0xCC0F172A),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.RestartAlt,
                                    contentDescription = "Reset zoom",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    Surface(
                        onClick = onDismiss,
                        color = Color(0xCC0F172A),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .size(44.dp)
                            .testTag("close_fullscreen_zoom_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Tutup tampilan perbesar",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            // Bottom hint bar
            Surface(
                color = Color(0xCC0F172A),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 16.dp)
            ) {
                Text(
                    text = "Ketuk kotak produk untuk langsung menyorot detailnya",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFCBD5E1),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color, textColor: Color, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(color)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = textColor
        )
    }
}
