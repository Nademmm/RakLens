package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.LocalDrink
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.TipsAndUpdates
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.OfflineScanQueueRow
import com.example.domain.ShelfMathEngine
import com.example.model.AppLanguage
import com.example.ui.i18n.AppStrings
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.tr
import com.example.ui.theme.NightInk
import com.example.ui.theme.RakLensRadii
import com.example.ui.theme.RakLensThemeTokens
import com.example.ui.theme.TabularSmallStyle

private val HERO_HEADLINE_ROTATION_ID = listOf(
    "Mau cek rak apa\nhari ini?",
    "Biar belanja lebih\npasti dan hemat",
    "Cek harga asli dan\nkandungan sekaligus",
    "Bandingin isi rak\ndalam hitungan detik",
    "Pilih yang paling pas,\ntanpa nebak-nebak"
)

private val HERO_HEADLINE_ROTATION_EN = listOf(
    "What shelf are we\nchecking today?",
    "Compare true value,\nnot loud promos",
    "Unit prices & real\nnutrition in one shot",
    "Scan any aisle\nin just seconds",
    "Pick the smartest buy\nwith zero guesswork"
)

@Composable
fun CaptureHomeView(
    onOpenCamera: () -> Unit,
    onUploadPhoto: () -> Unit,
    onSelectSample: (Int) -> Unit,
    permissionWarning: String?,
    onScanBarcode: (() -> Unit)? = null,
    onOpenSugarDiary: (() -> Unit)? = null,
    onOpenPriceHistory: (() -> Unit)? = null,
    onOpenDietPreferences: (() -> Unit)? = null,
    todaySugarGrams: Double = 0.0,
    dailySugarLimitG: Int = 50,
    priceHistoryCount: Int = 0,
    activeAllergenCount: Int = 0,
    offlineQueue: List<OfflineScanQueueRow> = emptyList(),
    onProcessOfflineItem: ((OfflineScanQueueRow) -> Unit)? = null,
    onRemoveOfflineItem: ((OfflineScanQueueRow) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val colors = RakLensThemeTokens.colors
    val haptics = LocalHapticFeedback.current
    val lang = LocalAppLanguage.current
    val headlines = if (lang == AppLanguage.EN) HERO_HEADLINE_ROTATION_EN else HERO_HEADLINE_ROTATION_ID

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        // 1. Unified Seamless Top Header + Hero (NO top border or seam line; clean bottom curve onto canvas)
        Surface(
            color = colors.headerBg,
            shape = RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 22.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                val headlineInteraction = remember { MutableInteractionSource() }
                var headlineIndex by remember { mutableIntStateOf(0) }
                    LaunchedEffect(lang) {
                        while (true) {
                            delay(4500L)
                            headlineIndex = (headlineIndex + 1) % headlines.size
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 72.dp)
                            .clickable(
                                interactionSource = headlineInteraction,
                                indication = null
                            ) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                headlineIndex = (headlineIndex + 1) % headlines.size
                            }
                            .testTag("hero_rotating_headline"),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        AnimatedContent(
                            targetState = headlines[headlineIndex % headlines.size],
                        transitionSpec = {
                            (fadeIn(tween(340)) + slideInVertically(tween(340)) { it / 5 }) togetherWith
                                (fadeOut(tween(240)) + slideOutVertically(tween(240)) { -it / 5 })
                        },
                        label = "hero_headline_rotation"
                    ) { headline ->
                        Text(
                            text = headline,
                            style = MaterialTheme.typography.displaySmall,
                            color = colors.onHeaderPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Tactile Dual-Action Embedded Pill Dock
                Surface(
                    shape = RakLensRadii.Pill,
                    color = colors.headerRaised,
                    border = BorderStroke(1.dp, colors.headerBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val scanSource = remember { MutableInteractionSource() }
                        Button(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onOpenCamera()
                            },
                            interactionSource = scanSource,
                            shape = RakLensRadii.Pill,
                            contentPadding = PaddingValues(horizontal = 18.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.ctaContainer,
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .weight(1.35f)
                                .height(50.dp)
                                .tactilePressScale(scanSource)
                                .testTag("camera_scan_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CameraAlt,
                                contentDescription = null,
                                modifier = Modifier.size(19.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = AppStrings.scanShelfBtn(lang),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        val gallerySource = remember { MutableInteractionSource() }
                        OutlinedButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onUploadPhoto()
                            },
                            interactionSource = gallerySource,
                            shape = RakLensRadii.Pill,
                            border = BorderStroke(1.dp, if (colors.isDark) Color.White else colors.headerBorder),
                            contentPadding = PaddingValues(horizontal = 14.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (colors.isDark) Color.White else Color(0xFFF0F6F1),
                                contentColor = Color(0xFF141F17)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .tactilePressScale(gallerySource)
                                .testTag("gallery_upload_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PhotoLibrary,
                                contentDescription = null,
                                tint = colors.brandGreenPressed,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = AppStrings.galleryBtn(lang),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (!permissionWarning.isNullOrBlank()) {
                    Surface(
                        color = colors.redBg,
                        shape = RakLensRadii.Input,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = permissionWarning,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.redText,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        )
                    }
                }
            }
        }

        // 2. Spotlight Feature Card: Scan Barcode
        if (onScanBarcode != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = if (lang == AppLanguage.EN) "Quick Check" else "Cek Cepat",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.inkPrimary
                )
                val barcodeSource = remember { MutableInteractionSource() }
                Surface(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onScanBarcode()
                    },
                    interactionSource = barcodeSource,
                    shape = RakLensRadii.Card,
                    color = colors.surfaceCard,
                    border = BorderStroke(1.dp, colors.borderHairline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .tactilePressScale(barcodeSource, pressedScale = 0.985f)
                        .testTag("barcode_scan_button")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier.weight(1f).padding(end = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = if (lang == AppLanguage.EN) "Scan Barcode" else "Scan Barcode",
                                style = MaterialTheme.typography.titleLarge,
                                color = colors.inkPrimary
                            )
                            Text(
                                text = if (lang == AppLanguage.EN) {
                                    "Instant nutrition facts & calories per pack."
                                } else {
                                    "Data gizi BPOM & kalori 1 kemasan instan."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.inkSecondary,
                                maxLines = 2
                            )
                            Spacer(modifier = Modifier.height(5.dp))
                            Surface(
                                shape = RakLensRadii.Pill,
                                color = colors.ctaContainer
                            ) {
                                Text(
                                    text = if (lang == AppLanguage.EN) "Open Scanner" else "Buka Scanner",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp)
                                )
                            }
                        }

                        Box(
                            modifier = Modifier.size(80.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(80.dp)
                                    .clip(CircleShape)
                                    .background(colors.cobaltBg)
                            )
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .background(colors.serviceInfoTeal),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.QrCodeScanner,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. Full-Bleed Edge-to-Edge Horizontal Slider for Live Quick-Tools
        val hasQuickTools = onOpenSugarDiary != null || onOpenPriceHistory != null || onOpenDietPreferences != null
        if (hasQuickTools) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (onOpenSugarDiary != null) {
                    val sugarStatus = if (todaySugarGrams > 0.0) {
                        "${ShelfMathEngine.formatDecimal(todaySugarGrams)}/${dailySugarLimitG}g"
                    } else {
                        "0/${dailySugarLimitG}g"
                    }
                    val isOverSugar = todaySugarGrams > dailySugarLimitG.toDouble()
                    LiveToolPill(
                        label = if (lang == AppLanguage.EN) "Sugar Diary" else "Diary Gula",
                        meta = sugarStatus,
                        metaColor = if (isOverSugar) colors.redText else colors.inkSecondary,
                        icon = Icons.Filled.LocalDrink,
                        badgeColor = colors.serviceFoodRed,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onOpenSugarDiary()
                        },
                        testTag = "quick_sugar_diary_card"
                    )
                }
                if (onOpenPriceHistory != null) {
                    val priceMeta = if (priceHistoryCount > 0) {
                        if (lang == AppLanguage.EN) "$priceHistoryCount logs" else "$priceHistoryCount catatan"
                    } else {
                        if (lang == AppLanguage.EN) "Track" else "Pantau"
                    }
                    LiveToolPill(
                        label = if (lang == AppLanguage.EN) "Price Log" else "Harga Toko",
                        meta = priceMeta,
                        metaColor = colors.inkSecondary,
                        icon = Icons.AutoMirrored.Filled.TrendingDown,
                        badgeColor = colors.servicePaymentsPurple,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onOpenPriceHistory()
                        },
                        testTag = "quick_price_history_card"
                    )
                }
                if (onOpenDietPreferences != null) {
                    val dietMeta = if (activeAllergenCount > 0) {
                        if (lang == AppLanguage.EN) "$activeAllergenCount allergens" else "$activeAllergenCount alergen"
                    } else {
                        if (lang == AppLanguage.EN) "Limit ${dailySugarLimitG}g" else "Batas ${dailySugarLimitG}g"
                    }
                    LiveToolPill(
                        label = if (lang == AppLanguage.EN) "Diet & Allergens" else "Atur Diet",
                        meta = dietMeta,
                        metaColor = colors.emeraldText,
                        icon = Icons.Filled.HealthAndSafety,
                        badgeColor = colors.ctaContainer,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onOpenDietPreferences()
                        },
                        testTag = "quick_diet_prefs_card"
                    )
                }
            }
        }

        // Remaining padded sections (Offline Queue + Sample Shelves)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp)
        ) {

            // 4. Offline Queue (only shown when queued photos exist)
            if (offlineQueue.isNotEmpty() && onProcessOfflineItem != null) {
                Surface(
                    shape = RakLensRadii.Card,
                    color = colors.amberBg,
                    border = BorderStroke(1.dp, colors.amberAccent.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("offline_queue_card")
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CloudQueue,
                                contentDescription = null,
                                tint = colors.amberText,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Antrean Offline (${offlineQueue.size})",
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.amberText
                            )
                        }
                        offlineQueue.take(3).forEachIndexed { idx, item ->
                            Surface(
                                shape = RakLensRadii.Input,
                                color = colors.surfaceCard,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = if (lang == AppLanguage.EN) "Photo #${idx + 1}" else "Foto #${idx + 1}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = colors.inkPrimary,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Button(
                                        onClick = { onProcessOfflineItem(item) },
                                        shape = RakLensRadii.Pill,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = colors.ctaContainer,
                                            contentColor = Color.White
                                        ),
                                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                                        modifier = Modifier
                                            .height(40.dp)
                                            .testTag("process_offline_${item.id}")
                                    ) {
                                        Text(if (lang == AppLanguage.EN) "Analyze" else "Analisis", style = MaterialTheme.typography.labelMedium)
                                    }
                                    if (onRemoveOfflineItem != null) {
                                        IconButton(onClick = { onRemoveOfflineItem(item) }) {
                                            Icon(
                                                imageVector = Icons.Filled.DeleteOutline,
                                                contentDescription = "Hapus dari antrean",
                                                tint = colors.inkMuted
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 5. Tactile Photo Showcase Cards
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = AppStrings.trySampleTitle(lang),
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.inkPrimary
                    )
                    Text(
                        text = if (lang == AppLanguage.EN) "Real AI demo" else "Simulasi rak",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.inkMuted
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    DribbbleSampleCard(
                        drawableRes = R.drawable.img_sample_shelf_drinks,
                        badgeLabel = if (lang == AppLanguage.EN) "Drinks" else "Minuman",
                        title = if (lang == AppLanguage.EN) "Drink Shelf" else "Rak Minuman",
                        subtitle = if (lang == AppLanguage.EN) "Sugar & unit price" else "Cek gula & promo",
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelectSample(R.drawable.img_sample_shelf_drinks)
                        },
                        testTag = "sample_drinks_button",
                        modifier = Modifier.weight(1f)
                    )
                    DribbbleSampleCard(
                        drawableRes = R.drawable.img_sample_shelf_snacks,
                        badgeLabel = "Snack",
                        title = if (lang == AppLanguage.EN) "Snack Shelf" else "Rak Snack",
                        subtitle = if (lang == AppLanguage.EN) "Compare /100g" else "Cek harga /100g",
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelectSample(R.drawable.img_sample_shelf_snacks)
                        },
                        testTag = "sample_snacks_button",
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
        }
    }
}

@Composable
private fun LiveToolPill(
    label: String,
    meta: String,
    metaColor: Color,
    icon: ImageVector,
    badgeColor: Color,
    onClick: () -> Unit,
    testTag: String
) {
    val colors = RakLensThemeTokens.colors
    val source = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        interactionSource = source,
        shape = RakLensRadii.Pill,
        color = colors.surfaceCard,
        border = BorderStroke(1.dp, colors.borderHairline),
        modifier = Modifier
            .height(56.dp)
            .tactilePressScale(source)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(start = 8.dp, end = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(badgeColor),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(19.dp)
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = colors.inkPrimary,
                    maxLines = 1
                )
                Text(
                    text = meta,
                    style = TabularSmallStyle,
                    color = metaColor,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun DribbbleSampleCard(
    drawableRes: Int,
    badgeLabel: String,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val colors = RakLensThemeTokens.colors
    val source = remember { MutableInteractionSource() }
    Surface(
        shape = RakLensRadii.Card,
        color = colors.surfaceCard,
        border = BorderStroke(1.dp, colors.borderHairline),
        modifier = modifier
            .tactilePressScale(source, pressedScale = 0.98f)
            .clip(RakLensRadii.Card)
            .clickable(interactionSource = source, indication = null, onClick = onClick)
            .testTag(testTag)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(8.dp)
                    .aspectRatio(4f / 3f)
                    .clip(RoundedCornerShape(18.dp))
            ) {
                Image(
                    painter = painterResource(id = drawableRes),
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Surface(
                    color = Color.White.copy(alpha = 0.94f),
                    shape = RakLensRadii.Pill,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(colors.ctaContainer)
                        )
                        Text(
                            text = badgeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF1C1D1D)
                        )
                    }
                }
                Surface(
                    color = Color.White.copy(alpha = 0.92f),
                    shape = CircleShape,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(28.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            tint = Color(0xFF1C1D1D),
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 2.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.inkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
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
    val colors = RakLensThemeTokens.colors
    val infiniteTransition = rememberInfiniteTransition(label = "scan_line")
    val scanFraction by infiniteTransition.animateFloat(
        initialValue = 0.06f,
        targetValue = 0.92f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "scan_fraction"
    )
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.4f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 700, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_alpha"
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (previewBitmap != null) {
            val aspectRatio = remember(previewBitmap) {
                (previewBitmap.width.toFloat() / previewBitmap.height.toFloat().coerceAtLeast(1f)).coerceIn(0.55f, 2f)
            }
            Surface(
                shape = RakLensRadii.Card,
                color = colors.nightCanvas,
                modifier = Modifier.fillMaxWidth()
            ) {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(aspectRatio)
                        .clip(RakLensRadii.Card)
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
                            .background(NightInk.copy(alpha = 0.30f))
                    )
                    // Corner Viewfinder Brackets (Google Lens craft)
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val inset = 20.dp.toPx()
                        val arm = 24.dp.toPx()
                        val stroke = 3.dp.toPx()
                        val bracketColor = Color.White.copy(alpha = 0.85f)
                        // Top-left
                        drawLine(bracketColor, Offset(inset, inset), Offset(inset + arm, inset), stroke, StrokeCap.Round)
                        drawLine(bracketColor, Offset(inset, inset), Offset(inset, inset + arm), stroke, StrokeCap.Round)
                        // Top-right
                        drawLine(bracketColor, Offset(size.width - inset, inset), Offset(size.width - inset - arm, inset), stroke, StrokeCap.Round)
                        drawLine(bracketColor, Offset(size.width - inset, inset), Offset(size.width - inset, inset + arm), stroke, StrokeCap.Round)
                        // Bottom-left
                        drawLine(bracketColor, Offset(inset, size.height - inset), Offset(inset + arm, size.height - inset), stroke, StrokeCap.Round)
                        drawLine(bracketColor, Offset(inset, size.height - inset), Offset(inset, size.height - inset - arm), stroke, StrokeCap.Round)
                        // Bottom-right
                        drawLine(bracketColor, Offset(size.width - inset, size.height - inset), Offset(size.width - inset - arm, size.height - inset), stroke, StrokeCap.Round)
                        drawLine(bracketColor, Offset(size.width - inset, size.height - inset), Offset(size.width - inset, size.height - inset - arm), stroke, StrokeCap.Round)
                    }
                    // Soft Emerald Laser Sweep
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .offset(y = maxHeight * scanFraction)
                            .height(3.dp)
                            .background(
                                Brush.horizontalGradient(
                                    listOf(
                                        Color.Transparent,
                                        colors.brandGreen,
                                        Color.White,
                                        colors.brandGreen,
                                        Color.Transparent
                                    )
                                )
                            )
                    )
                }
            }
        }

        // Minimalist Animated 3-Segment Progress Card
        Surface(
            shape = RakLensRadii.Card,
            color = colors.surfaceCard,
            border = BorderStroke(1.dp, colors.borderHairline),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("loading_stage_card")
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(colors.ctaContainer.copy(alpha = pulseAlpha))
                    )
                    Text(
                        text = stageText,
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.inkPrimary
                    )
                }

                // 3-Segment Animated Progress Strip
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    repeat(3) { idx ->
                        val targetFill = when {
                            idx < stageIndex -> 1f
                            idx == stageIndex -> 0.65f
                            else -> 0f
                        }
                        val animatedFill by animateFloatAsState(
                            targetValue = targetFill,
                            animationSpec = tween(durationMillis = 450, easing = FastOutSlowInEasing),
                            label = "stage_seg_$idx"
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(6.dp)
                                .clip(RakLensRadii.Pill)
                                .background(colors.surfaceMuted)
                        ) {
                            if (animatedFill > 0f) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(animatedFill)
                                        .height(6.dp)
                                        .clip(RakLensRadii.Pill)
                                        .background(colors.ctaContainer)
                                )
                            }
                        }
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
    onSaveToOfflineQueue: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val colors = RakLensThemeTokens.colors
    Surface(
        shape = RakLensRadii.Card,
        color = colors.surfaceCard,
        border = BorderStroke(
            1.dp,
            if (isEmptyDetection) colors.cobaltAccent.copy(alpha = 0.45f) else colors.redAccent.copy(alpha = 0.45f)
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("error_card")
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            if (previewBitmap != null) {
                val aspectRatio = remember(previewBitmap) {
                    (previewBitmap.width.toFloat() / previewBitmap.height.toFloat().coerceAtLeast(1f))
                        .coerceIn(0.65f, 2f)
                }
                Image(
                    bitmap = previewBitmap.asImageBitmap(),
                    contentDescription = "Pratinjau foto",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(aspectRatio)
                        .clip(RakLensRadii.Input)
                )
                Spacer(modifier = Modifier.height(14.dp))
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (isEmptyDetection) Icons.Filled.TipsAndUpdates else Icons.Filled.ErrorOutline,
                    contentDescription = null,
                    tint = if (isEmptyDetection) colors.cobaltText else colors.redText,
                    modifier = Modifier.size(20.dp)
                )
                val lang = LocalAppLanguage.current
                Text(
                    text = if (isEmptyDetection) {
                        if (lang == AppLanguage.EN) "No Products Detected Yet" else "Produk Belum Terdeteksi"
                    } else {
                        if (lang == AppLanguage.EN) "Analysis Failed" else "Analisis Gagal"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = if (isEmptyDetection) colors.cobaltText else colors.redText
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkSecondary
            )

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onChooseAnotherPhoto,
                    shape = RakLensRadii.Pill,
                    border = BorderStroke(1.dp, colors.borderStrong),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text(
                        tr("Other Photo", "Foto Lain"),
                        color = colors.inkPrimary
                    )
                }

                Button(
                    onClick = onRetry,
                    shape = RakLensRadii.Pill,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.ctaContainer,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("retry_button")
                ) {
                    Text(tr("Retry", "Coba Lagi"))
                }
            }

            if (!isEmptyDetection && previewBitmap != null && onSaveToOfflineQueue != null) {
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onSaveToOfflineQueue,
                    shape = RakLensRadii.Pill,
                    border = BorderStroke(1.dp, colors.amberAccent),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .testTag("save_offline_queue_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.CloudQueue,
                        contentDescription = null,
                        tint = colors.amberText,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Simpan Offline",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.amberText
                    )
                }
            }
        }
    }
}
