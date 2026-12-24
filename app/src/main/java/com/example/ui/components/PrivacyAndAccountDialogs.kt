package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.i18n.tr
import com.example.ui.theme.RakLensRadii
import com.example.ui.theme.RakLensThemeTokens

@Composable
fun PrivacyPolicyDialog(
    onDismiss: () -> Unit
) {
    val colors = RakLensThemeTokens.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RakLensRadii.Card,
        modifier = Modifier.testTag("privacy_policy_dialog"),
        containerColor = colors.surfaceCard,
        title = {
            Text(
                text = tr("RakLens Privacy Policy", "Kebijakan Privasi RakLens"),
                style = MaterialTheme.typography.titleLarge,
                color = colors.inkPrimary
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = tr("1. Shelf Photos & Packaging Labels", "1. Foto Rak & Label Kemasan"),
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.inkPrimary
                )
                Text(
                    text = tr(
                        "Photos you take are only used for product analysis via on-device ML Kit and Firebase AI Logic. RakLens never uploads shelf photos to a public gallery or sells your data.",
                        "Foto yang kamu ambil hanya digunakan untuk analisis produk via ML Kit di perangkat dan Firebase AI Logic. RakLens tidak mengunggah foto rak ke galeri publik atau menjual datamu."
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkSecondary
                )
                Text(
                    text = tr("2. Local & Cloud Storage", "2. Penyimpanan Lokal & Cloud"),
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.inkPrimary
                )
                Text(
                    text = tr(
                        "In Guest Mode, scan history, shopping lists, sugar diary, and price history are stored locally on your device (Room Database). If you sign in with Google, history and favorites are stored in Cloud Firestore isolated to your account.",
                        "Dalam Mode Tamu, riwayat scan, daftar belanja, diary gula, dan riwayat harga tersimpan lokal di perangkatmu (Room Database). Jika kamu masuk dengan Google, riwayat dan favorit disimpan di Cloud Firestore yang terisolasi khusus akunmu."
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkSecondary
                )
                Text(
                    text = tr("3. Right to Delete Data & Account", "3. Hak Hapus Data & Akun"),
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.inkPrimary
                )
                Text(
                    text = tr(
                        "You can delete all local data or cloud account data anytime from Account -> Delete Account / Data.",
                        "Kamu bisa menghapus seluruh data lokal maupun data akun cloud kapan saja langsung dari menu Akun -> Hapus Data / Akun."
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkSecondary
                )
                Text(
                    text = tr("4. Local ML Visual Index & Anonymous Sharing", "4. Indeks Visual ML Lokal & Berbagi Anonim"),
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.inkPrimary
                )
                Text(
                    text = tr(
                        "RakLens stores visual fingerprints as numeric vectors (never camera photos) on your device so repeat products are recognized without cloud quota. Community vector sharing is strictly opt-in and can be turned off anytime in ML Diagnostics. Reference nutrition facts use BPOM RI and Open Food Facts (ODbL / CC-BY-SA).",
                        "RakLens menyimpan sidik jari visual berupa vektor angka (bukan foto kamera) di perangkatmu agar produk yang sama dikenali tanpa kuota cloud. Opsi berbagi vektor ke komunitas bersifat sukarela (opt-in) dan dapat dimatikan kapan saja di menu Statistik & Indeks ML Lokal. Data nutrisi referensi menggunakan katalog BPOM RI dan Open Food Facts (ODbL / CC-BY-SA)."
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkSecondary
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(tr("Close", "Tutup"), color = colors.emeraldText)
            }
        }
    )
}

@Composable
fun DeleteAccountOrDataDialog(
    isSignedIn: Boolean,
    isDeleting: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = RakLensThemeTokens.colors
    AlertDialog(
        onDismissRequest = { if (!isDeleting) onDismiss() },
        shape = RakLensRadii.Card,
        modifier = Modifier.testTag("delete_account_dialog"),
        containerColor = colors.surfaceCard,
        title = {
            Text(
                text = if (isSignedIn) {
                    tr("Delete Account & All Data?", "Hapus Akun & Semua Data?")
                } else {
                    tr("Delete All Local Data?", "Hapus Semua Data Lokal?")
                },
                style = MaterialTheme.typography.titleLarge,
                color = colors.inkPrimary
            )
        },
        text = {
            Text(
                text = if (isSignedIn) {
                    tr(
                        "This will delete all scan history, favorites, and nutrition label notes in Cloud Firestore, clear local device data, and permanently delete your RakLens authentication account.",
                        "Tindakan ini akan menghapus seluruh riwayat scan, favorit, dan catatan label gizi di Cloud Firestore, membersihkan data lokal di HP, serta menghapus akun autentikasi RakLens kamu secara permanen."
                    )
                } else {
                    tr(
                        "This will delete all local scan history, shopping lists, sugar diary entries, and preferences on this device.",
                        "Tindakan ini akan menghapus seluruh riwayat scan lokal, daftar belanja, diary gula, dan preferensi di perangkat ini."
                    )
                },
                style = MaterialTheme.typography.bodyMedium,
                color = colors.inkSecondary
            )
        },
        dismissButton = {
            TextButton(
                enabled = !isDeleting,
                onClick = onDismiss
            ) {
                Text(tr("Cancel", "Batal"), color = colors.inkSecondary)
            }
        },
        confirmButton = {
            TextButton(
                enabled = !isDeleting,
                onClick = onConfirm,
                modifier = Modifier.testTag("confirm_delete_account_button")
            ) {
                Text(
                    text = if (isDeleting) tr("Deleting...", "Menghapus...") else tr("Delete Permanently", "Hapus Permanen"),
                    color = colors.redText,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    )
}
