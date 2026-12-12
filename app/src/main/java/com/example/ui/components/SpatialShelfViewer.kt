package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.model.RankedProduct
import com.example.model.ShoppingGoal
import com.example.ui.theme.Amber500
import com.example.ui.theme.Amber700
import com.example.ui.theme.BorderHairline
import com.example.ui.theme.Cobalt600
import com.example.ui.theme.Emerald500
import com.example.ui.theme.Emerald700
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.Red500
import com.example.ui.theme.Red700
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceMuted

@Composable
fun SpatialShelfViewer(
    bitmap: Bitmap,
    rankedProducts: List<RankedProduct>,
    goal: ShoppingGoal,
    showOverlay: Boolean,
    onToggleOverlay: (Boolean) -> Unit,
    selectedProductId: String?,
    onSelectProduct: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
    val aspectRatio = remember(bitmap) {
        (bitmap.width.toFloat() / bitmap.height.toFloat().coerceAtLeast(1f)).coerceIn(0.45f, 2.2f)
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = SurfaceCard,
        border = BorderStroke(1.dp, BorderHairline),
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
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Layers,
                        contentDescription = null,
                        tint = Cobalt600,
                        modifier = Modifier.size(18.dp)
                    )
                    Column {
                        Text(
                            text = "Peta Produk Rak (${rankedProducts.size} item)",
                            style = MaterialTheme.typography.titleSmall,
                            color = InkPrimary
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.TouchApp,
                                contentDescription = null,
                                tint = InkSecondary,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = "Ketuk kotak pada foto untuk detail",
                                style = MaterialTheme.typography.bodySmall,
                                color = InkSecondary
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Tampilkan Overlay",
                        style = MaterialTheme.typography.labelMedium,
                        color = InkPrimary
                    )
                    Switch(
                        checked = showOverlay,
                        onCheckedChange = onToggleOverlay,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = Emerald500,
                            uncheckedThumbColor = InkSecondary,
                            uncheckedTrackColor = SurfaceMuted
                        ),
                        modifier = Modifier.testTag("overlay_toggle_switch")
                    )
                }
            }

            // Tightly-wrapped image container so bounding boxes NEVER drift
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(aspectRatio)
                    .background(SurfaceMuted)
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
                        // Draw non-selected items first, winner & selected on top via zIndex
                        rankedProducts.forEach { item ->
                            val isSelected = item.product.id == selectedProductId
                            val box = item.product.box2d

                            val borderColor = when {
                                item.isWinnerForGoal -> Emerald500
                                item.isFakePromo || item.isHighSugar -> Red500
                                item.isOverpriced -> Amber500
                                isSelected -> Cobalt600
                                else -> Color.White.copy(alpha = 0.9f)
                            }

                            val pillBgColor = when {
                                item.isWinnerForGoal -> Emerald500
                                item.isFakePromo || item.isHighSugar -> Red500
                                item.isOverpriced -> Amber500
                                isSelected -> Cobalt600
                                else -> InkPrimary.copy(alpha = 0.88f)
                            }

                            val pillText = when {
                                item.isWinnerForGoal -> goal.winnerBadge
                                item.isFakePromo -> "#${item.rank} JEBAKAN"
                                item.isOverpriced -> "#${item.rank} KURANG HEMAT"
                                item.isHighSugar -> "#${item.rank} GULA TINGGI"
                                else -> "#${item.rank}"
                            }

                            val fillColor = when {
                                isSelected -> borderColor.copy(alpha = 0.22f)
                                item.isWinnerForGoal -> Emerald500.copy(alpha = 0.12f)
                                item.isFakePromo || item.isHighSugar -> Red500.copy(alpha = 0.10f)
                                else -> Color.Transparent
                            }

                            val boxWidth = (containerW * box.widthFraction).coerceAtLeast(28.dp)
                            val boxHeight = (containerH * box.heightFraction).coerceAtLeast(28.dp)
                            val offsetX = containerW * box.leftFraction
                            val offsetY = containerH * box.topFraction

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
                                    .clickable { onSelectProduct(item.product.id) }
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

            // Compact Color Legend Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LegendDot(color = Emerald500, textColor = Emerald700, label = "Terbaik")
                LegendDot(color = Amber500, textColor = Amber700, label = "Kurang Hemat")
                LegendDot(color = Red500, textColor = Red700, label = "Jebakan / Gula Tinggi")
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
