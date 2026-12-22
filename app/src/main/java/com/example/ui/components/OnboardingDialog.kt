package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.theme.RakLensRadii
import com.example.ui.theme.RakLensThemeTokens

private data class OnboardingPage(
    val icon: ImageVector,
    val title: String,
    val body: String
)

@Composable
fun OnboardingDialog(
    onFinish: () -> Unit
) {
    val colors = RakLensThemeTokens.colors
    var pageIndex by remember { mutableIntStateOf(0) }
    val pages = remember {
        listOf(
            OnboardingPage(
                icon = Icons.Filled.CameraAlt,
                title = "1. Foto 1 Rak Sekaligus",
                body = "Sejajarkan kamera dengan rak dan label harga. RakLens otomatis menghitung harga per 100ml/100g/pcs, mendeteksi promo jebakan, dan menampilkan skor GGL A sampai D."
            ),
            OnboardingPage(
                icon = Icons.Filled.QrCodeScanner,
                title = "2. Scan Barcode Instan (0 Kuota AI)",
                body = "Ingin cek cepat 1 kemasan tanpa memakai kuota AI? Ketuk Scan Barcode untuk langsung mengambil data gizi terverifikasi dari katalog BPOM dan Open Food Facts."
            ),
            OnboardingPage(
                icon = Icons.Filled.CropFree,
                title = "3. Tandai Terlewat & Diary Gula",
                body = "Jika ada produk terlewat di sudut rak, seret kotak untuk memindai ulang area tersebut atau tambah manual. Semua riwayat, daftar belanja, dan diary gula tersimpan lokal meski tanpa login."
            )
        )
    }
    val page = pages[pageIndex]

    AlertDialog(
        onDismissRequest = onFinish,
        shape = RakLensRadii.Card,
        modifier = Modifier.testTag("onboarding_dialog"),
        containerColor = colors.surfaceCard,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = colors.emeraldBg,
                    modifier = Modifier.size(42.dp)
                ) {
                    Icon(
                        imageVector = page.icon,
                        contentDescription = null,
                        tint = colors.emeraldText,
                        modifier = Modifier.padding(8.dp)
                    )
                }
                Text(
                    text = page.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.inkPrimary
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = page.body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.inkSecondary
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Langkah ${pageIndex + 1} dari ${pages.size}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.inkMuted
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (pageIndex < pages.lastIndex) {
                        pageIndex++
                    } else {
                        onFinish()
                    }
                },
                shape = RakLensRadii.Pill,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.ctaContainer,
                    contentColor = colors.ctaContent
                ),
                modifier = Modifier.testTag("onboarding_next_button")
            ) {
                Text(if (pageIndex < pages.lastIndex) "Lanjut" else "Mulai Pakai")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onFinish,
                modifier = Modifier.testTag("onboarding_skip_button")
            ) {
                Text("Lewati", color = colors.inkSecondary)
            }
        }
    )
}
