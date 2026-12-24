package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.LocalRakLensRepository
import com.example.data.local.ScanTelemetryRow
import com.example.data.ml.GeminiNanoAvailability
import com.example.model.AppLanguage
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.tr
import com.example.ui.theme.RakLensRadii
import com.example.ui.theme.RakLensThemeTokens
import com.example.ui.theme.TabularMetricStyle
import com.example.ui.theme.TabularSmallStyle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Phase 0 & 5: Honest on-device ML telemetry, local visual index stats, and opt-in community sync sheet.
 * Displays strictly real measurements stored in local Room DB (zero fabricated statistics).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MlDiagnosticsSheet(
    telemetryRows: List<ScanTelemetryRow>,
    visualIndexCount: Int,
    embedderEngineLabel: String,
    detectorEngineLabel: String,
    geminiNanoStatus: GeminiNanoAvailability,
    shareEmbeddingsOptIn: Boolean,
    isSignedIn: Boolean,
    isSyncing: Boolean,
    onToggleShareEmbeddings: (Boolean) -> Unit,
    onSyncCommunityIndex: () -> Unit,
    onClearVisualIndex: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = RakLensThemeTokens.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RakLensRadii.SheetTop,
        containerColor = colors.surfaceCard
    ) {
        MlDiagnosticsContent(
            telemetryRows = telemetryRows,
            visualIndexCount = visualIndexCount,
            embedderEngineLabel = embedderEngineLabel,
            detectorEngineLabel = detectorEngineLabel,
            geminiNanoStatus = geminiNanoStatus,
            shareEmbeddingsOptIn = shareEmbeddingsOptIn,
            isSignedIn = isSignedIn,
            isSyncing = isSyncing,
            onToggleShareEmbeddings = onToggleShareEmbeddings,
            onSyncCommunityIndex = onSyncCommunityIndex,
            onClearVisualIndex = onClearVisualIndex,
            onDismiss = onDismiss,
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
        )
    }
}

@Composable
fun MlDiagnosticsContent(
    telemetryRows: List<ScanTelemetryRow>,
    visualIndexCount: Int,
    embedderEngineLabel: String,
    detectorEngineLabel: String,
    geminiNanoStatus: GeminiNanoAvailability,
    shareEmbeddingsOptIn: Boolean,
    isSignedIn: Boolean,
    isSyncing: Boolean,
    onToggleShareEmbeddings: (Boolean) -> Unit,
    onSyncCommunityIndex: () -> Unit,
    onClearVisualIndex: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = RakLensThemeTokens.colors
    val lang = LocalAppLanguage.current
    val totalScans = telemetryRows.size
    val totalZeroCloudScans = telemetryRows.count { it.llmCallsMade == 0 }
    val totalOnDeviceProducts = telemetryRows.sumOf { it.onDeviceMatchedCount }
    val totalLlmCalls = telemetryRows.sumOf { it.llmCallsMade }
    val avgDurationSec = if (telemetryRows.isNotEmpty()) {
        val avgMs = telemetryRows.map { it.durationMs }.average()
        ((avgMs / 100.0).roundToInt() / 10.0)
    } else {
        null
    }

    Column(
        modifier = modifier
            .padding(horizontal = 20.dp)
            .padding(bottom = 24.dp)
            .testTag("ml_diagnostics_sheet"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Memory,
                    contentDescription = null,
                    tint = colors.emeraldText,
                    modifier = Modifier.size(22.dp)
                )
                Column {
                    Text(
                        text = tr("On-Device ML & Quota Saver", "Mesin ML Lokal & Hemat Kuota"),
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.inkPrimary
                    )
                    Text(
                        text = tr("Real measurements from scans on this device", "Statistik nyata dari scan di perangkat ini"),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.inkSecondary
                    )
                }
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(44.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = tr("Close ML stats", "Tutup statistik ML"),
                    tint = colors.inkSecondary
                )
            }
        }

        // Real Telemetry Summary Grid
        Surface(
            shape = RakLensRadii.Card,
            color = colors.surfaceSubtle,
            border = BorderStroke(1.dp, colors.borderHairline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = tr("Real Measurements (Phase 0)", "Pengukuran Nyata (Fase 0)"),
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.inkPrimary
                )
                if (totalScans == 0) {
                    Text(
                        text = tr(
                            "No scan telemetry recorded yet. Scan a shelf first to start measuring real LLM quota savings.",
                            "Belum ada data scan tercatat. Lakukan 1 scan rak terlebih dahulu untuk mulai mengukur penghematan kuota LLM secara nyata."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.inkSecondary
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StatMetricTile(
                            label = tr("Total Scans", "Total Scan"),
                            value = "$totalScans",
                            modifier = Modifier.weight(1f)
                        )
                        StatMetricTile(
                            label = tr("0-Quota Scans", "Scan 0 Kuota"),
                            value = "$totalZeroCloudScans",
                            modifier = Modifier.weight(1f)
                        )
                        StatMetricTile(
                            label = tr("LLM Calls", "Panggilan LLM"),
                            value = "$totalLlmCalls",
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StatMetricTile(
                            label = tr("Local Hits", "Cocok Lokal"),
                            value = "$totalOnDeviceProducts SKU",
                            modifier = Modifier.weight(1f)
                        )
                        StatMetricTile(
                            label = tr("Average", "Rata-rata"),
                            value = "${avgDurationSec ?: 0.0} ${tr("s", "dtk")}",
                            modifier = Modifier.weight(1f)
                        )
                        StatMetricTile(
                            label = tr("Visual Index", "Indeks Visual"),
                            value = "$visualIndexCount",
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // Step 1.5: Local Daily Quota Tracker per Model (strictly local device count, not Google server quota)
        val todayKey = LocalRakLensRepository.todayDateKey()
        val todayRows = telemetryRows.filter { LocalRakLensRepository.todayDateKey(it.timestampMillis) == todayKey }
        val todayCallsByModel = todayRows
            .filter { it.llmCallsMade > 0 }
            .groupBy { it.modelUsed.ifBlank { "cloud-ai" } }
            .mapValues { (_, list) -> list.sumOf { it.llmCallsMade } }
            .entries
            .sortedByDescending { it.value }
        val todayZeroQuotaScans = todayRows.count { it.llmCallsMade == 0 }

        Surface(
            shape = RakLensRadii.Card,
            color = colors.surfaceSubtle,
            border = BorderStroke(1.dp, colors.borderHairline),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("daily_quota_tracker_card")
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = tr("Today's AI Calls ($todayKey)", "Pelacak Panggilan AI Hari Ini ($todayKey)"),
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.inkPrimary
                )
                if (todayRows.isEmpty()) {
                    Text(
                        text = tr(
                            "No scans yet today. Every AI model call is tracked here locally.",
                            "Belum ada scan hari ini. Setiap panggilan model AI akan tercatat di sini secara lokal."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.inkSecondary
                    )
                } else {
                    EngineStatusRow(
                        label = tr("Zero-Cloud Scans (Local/Cache)", "Scan Tanpa Kuota Cloud (Lokal/Cache)"),
                        value = "$todayZeroQuotaScans ${tr("scans", "scan")}"
                    )
                    todayCallsByModel.forEach { (model, calls) ->
                        HorizontalDivider(color = colors.borderHairline)
                        EngineStatusRow(label = model, value = "$calls ${tr("calls", "panggilan")}")
                    }
                    Text(
                        text = tr(
                            "Note: this is a local device counter, not official Google server quota.",
                            "Catatan: ini hitungan lokal perangkat, bukan angka kuota resmi server Google."
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.inkSecondary
                    )
                }
            }
        }

        // Per-Scan ML vs LLM Breakdown History (real recorded scans)
        val totalMeasuredProducts = telemetryRows.sumOf { it.totalProducts }.coerceAtLeast(0)
        val overallMlSharePct = if (totalMeasuredProducts > 0) {
            ((totalOnDeviceProducts.toDouble() / totalMeasuredProducts.toDouble()) * 100.0).roundToInt().coerceIn(0, 100)
        } else {
            0
        }
        val timeFmt = SimpleDateFormat("dd/MM HH:mm", Locale.US)

        Surface(
            shape = RakLensRadii.Card,
            color = colors.surfaceSubtle,
            border = BorderStroke(1.dp, colors.borderHairline),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("per_scan_ml_llm_history_card")
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = tr("Per-Scan Breakdown: Local ML vs LLM", "Rincian Per Scan: ML Lokal vs LLM"),
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.inkPrimary
                )
                if (telemetryRows.isEmpty()) {
                    Text(
                        text = tr(
                            "No scan history recorded yet. After scanning a shelf, Local ML vs LLM breakdown appears here.",
                            "Belum ada riwayat scan tercatat. Setelah kamu scan rak, porsi ML Lokal vs LLM tiap scan akan muncul di sini."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.inkSecondary
                    )
                } else {
                    Text(
                        text = tr(
                            "Cumulative: $totalOnDeviceProducts of $totalMeasuredProducts products ($overallMlSharePct%) matched by Local ML without full LLM re-send.",
                            "Akumulasi: $totalOnDeviceProducts dari $totalMeasuredProducts produk ($overallMlSharePct%) dikenali ML Lokal tanpa perlu kirim ulang penuh ke LLM."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.emeraldText
                    )
                    telemetryRows.take(8).forEachIndexed { idx, row ->
                        if (idx > 0) HorizontalDivider(color = colors.borderHairline)
                        val denom = row.totalProducts.coerceAtLeast(1)
                        val rowMlPct = ((row.onDeviceMatchedCount.toDouble() / denom.toDouble()) * 100.0).roundToInt().coerceIn(0, 100)
                        val secText = "${((row.durationMs / 100.0).roundToInt() / 10.0)} ${tr("s", "dtk")}"
                        val timeLabel = timeFmt.format(Date(row.timestampMillis))
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "$timeLabel • ${row.modelUsed}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.inkPrimary
                                )
                                Text(
                                    text = secText,
                                    style = TabularSmallStyle,
                                    color = colors.inkSecondary
                                )
                            }
                            Text(
                                text = tr(
                                    "Local ML: ${row.onDeviceMatchedCount}/${row.totalProducts} SKU ($rowMlPct%) • LLM: ${row.llmCallsMade} calls • Detector: ${row.detectorBoxesFound} boxes",
                                    "ML Lokal: ${row.onDeviceMatchedCount}/${row.totalProducts} SKU ($rowMlPct%) • LLM: ${row.llmCallsMade} panggilan • Detektor: ${row.detectorBoxesFound} kotak"
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.inkSecondary
                            )
                        }
                    }
                }
            }
        }

        // Active On-Device Engines Card
        Surface(
            shape = RakLensRadii.Card,
            color = colors.surfaceSubtle,
            border = BorderStroke(1.dp, colors.borderHairline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = tr("On-Device ML Engine Status", "Status Mesin ML di Perangkat"),
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.inkPrimary
                )
                EngineStatusRow(
                    label = tr("Visual Index", "Indeks Visual"),
                    value = "$embedderEngineLabel ($visualIndexCount ${tr("Int8 entries", "entri Int8")})"
                )
                HorizontalDivider(color = colors.borderHairline)
                EngineStatusRow(label = tr("Package Detector", "Detektor Kemasan"), value = detectorEngineLabel)
                HorizontalDivider(color = colors.borderHairline)
                EngineStatusRow(
                    label = tr("ML + LLM Synergy", "Sinergi ML + LLM"),
                    value = tr("4-Path Router + Promo Audit + Auto-Heal", "Router 4-Jalur + Audit Promo + Auto-Heal")
                )
                HorizontalDivider(color = colors.borderHairline)
                EngineStatusRow(label = tr("Gemini Nano (Phase 4)", "Gemini Nano (Fase 4)"), value = geminiNanoStatus.displayLabel)
            }
        }

        // Phase 5: Opt-in Community Anonymized Visual Index Sync
        Surface(
            shape = RakLensRadii.Card,
            color = colors.surfaceSubtle,
            border = BorderStroke(1.dp, colors.borderHairline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text(
                            text = tr("Share Anonymous Visual Fingerprints", "Berbagi Sidik Jari Visual Anonim"),
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.inkPrimary
                        )
                        Text(
                            text = if (isSignedIn) {
                                tr(
                                    "Only packaging vector numbers and product names are shared, never camera photos or store locations.",
                                    "Hanya angka vektor kemasan dan nama produk yang dibagikan, tidak pernah foto kamera atau lokasi toko."
                                )
                            } else {
                                tr(
                                    "Sign in with Google to contribute vectors to the community. Downloading the community index stays active in Guest Mode.",
                                    "Masuk dengan Google jika ingin ikut berbagi vektor ke komunitas. Unduh indeks komunitas tetap aktif di Mode Tamu."
                                )
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.inkSecondary
                        )
                    }
                    Switch(
                        checked = shareEmbeddingsOptIn,
                        onCheckedChange = onToggleShareEmbeddings,
                        modifier = Modifier.testTag("share_embeddings_switch")
                    )
                }

                Button(
                    onClick = onSyncCommunityIndex,
                    enabled = !isSyncing,
                    shape = RakLensRadii.Pill,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.ctaContainer,
                        contentColor = colors.ctaContent
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("sync_visual_index_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.CloudSync,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isSyncing) {
                            tr("Syncing index...", "Menyinkronkan indeks...")
                        } else {
                            tr("Sync Cloud ML Index", "Sinkronkan Indeks ML Cloud")
                        },
                        style = MaterialTheme.typography.labelLarge
                    )
                }

                OutlinedButton(
                    onClick = onClearVisualIndex,
                    enabled = visualIndexCount > 0 && !isSyncing,
                    shape = RakLensRadii.Pill,
                    border = BorderStroke(1.dp, colors.borderStrong),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .testTag("clear_visual_index_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.DeleteSweep,
                        contentDescription = null,
                        tint = colors.redText,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = tr("Reset Local Visual Index", "Reset Indeks Visual Lokal"),
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.redText
                    )
                }
            }
        }
    }
}

@Composable
private fun StatMetricTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    val colors = RakLensThemeTokens.colors
    Surface(
        shape = RakLensRadii.Input,
        color = colors.surfaceCard,
        border = BorderStroke(1.dp, colors.borderHairline),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = value,
                style = TabularMetricStyle.copy(fontWeight = FontWeight.Bold),
                color = colors.inkPrimary
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = colors.inkSecondary
            )
        }
    }
}

@Composable
private fun EngineStatusRow(
    label: String,
    value: String
) {
    val colors = RakLensThemeTokens.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = colors.inkSecondary
        )
        Text(
            text = value,
            style = TabularSmallStyle.copy(fontWeight = FontWeight.SemiBold),
            color = colors.inkPrimary
        )
    }
}
