package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PrivacyTip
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.AppLanguage
import com.example.model.DietPreferences
import com.example.model.RetailCurrency
import com.example.ui.i18n.AppStrings
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.tr
import com.example.ui.theme.RakLensRadii
import com.example.ui.theme.RakLensThemeTokens

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileSheet(
    isSignedIn: Boolean,
    userDisplayName: String?,
    userEmail: String?,
    dietPreferences: DietPreferences,
    onSignInClick: () -> Unit,
    onSignOutClick: () -> Unit,
    onOpenDietPreferences: () -> Unit,
    onOpenDeleteAccountOrData: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = RakLensThemeTokens.colors
    val lang = LocalAppLanguage.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val displayName = if (isSignedIn) {
        userDisplayName?.takeIf { it.isNotBlank() } ?: tr("RakLens User", "Pengguna RakLens")
    } else {
        tr("Guest Mode", "Mode Tamu")
    }
    val initialChar = displayName.firstOrNull()?.uppercaseChar()?.toString() ?: "R"

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RakLensRadii.SheetTop,
        containerColor = colors.surfaceCard
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .testTag("profile_sheet"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = tr("Profile & Account", "Profil & Akun"),
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.inkPrimary
                )
                IconButton(onClick = onDismiss, modifier = Modifier.size(44.dp)) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = tr("Close profile", "Tutup profil"),
                        tint = colors.inkSecondary
                    )
                }
            }

            // Account Identity Card
            Surface(
                shape = RakLensRadii.Card,
                color = colors.surfaceSubtle,
                border = BorderStroke(1.dp, colors.borderHairline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(if (isSignedIn) colors.ctaContainer else colors.surfaceMuted),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isSignedIn) {
                            Text(
                                text = initialChar,
                                style = MaterialTheme.typography.titleLarge,
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.AccountCircle,
                                contentDescription = null,
                                tint = colors.inkSecondary,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = displayName,
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.inkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (isSignedIn) {
                                userEmail?.takeIf { it.isNotBlank() }
                                    ?: tr("Google account connected (Cloud sync active)", "Akun Google terhubung (Sinkronisasi aktif)")
                            } else {
                                tr("Data stored locally on this device", "Data tersimpan lokal di perangkat ini")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.inkSecondary
                        )
                    }
                }
            }

            // Health & Diet Profile Card
            Surface(
                onClick = {
                    onDismiss()
                    onOpenDietPreferences()
                },
                shape = RakLensRadii.Card,
                color = colors.surfaceSubtle,
                border = BorderStroke(1.dp, colors.borderHairline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.HealthAndSafety,
                        contentDescription = null,
                        tint = colors.emeraldText,
                        modifier = Modifier.size(22.dp)
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = tr("Health & Diet Profile", "Profil Gizi & Diet"),
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.inkPrimary
                        )
                        val allergenSummary = if (dietPreferences.avoidedAllergens.isEmpty()) {
                            tr("No avoided allergens", "Tidak ada alergen dihindari")
                        } else {
                            dietPreferences.avoidedAllergens.joinToString(", ") {
                                AppStrings.allergenLabel(it, lang)
                            }
                        }
                        Text(
                            text = tr(
                                "Daily sugar limit: ${dietPreferences.dailySugarLimitG}g • $allergenSummary",
                                "Batas gula harian: ${dietPreferences.dailySugarLimitG}g • $allergenSummary"
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.inkSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        imageVector = Icons.Filled.ChevronRight,
                        contentDescription = null,
                        tint = colors.inkMuted
                    )
                }
            }

            // Sign In / Sign Out Button
            if (isSignedIn) {
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onSignOutClick()
                    },
                    shape = RakLensRadii.Pill,
                    border = BorderStroke(1.dp, colors.borderStrong),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("profile_sign_out_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Logout,
                        contentDescription = null,
                        tint = colors.inkPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = tr("Sign Out", "Keluar dari Akun"),
                        color = colors.inkPrimary,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            } else {
                Button(
                    onClick = {
                        onDismiss()
                        onSignInClick()
                    },
                    shape = RakLensRadii.Pill,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.ctaContainer,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("profile_sign_in_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Login,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = tr("Sign In with Google", "Masuk dengan Google"),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }

            // Danger Zone: Delete Account / Clear Local Data
            Surface(
                shape = RakLensRadii.Card,
                color = colors.redBg,
                border = BorderStroke(1.dp, colors.redAccent.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RakLensRadii.Card)
                    .clickable {
                        onDismiss()
                        onOpenDeleteAccountOrData()
                    }
                    .testTag("profile_delete_data_button")
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.DeleteForever,
                        contentDescription = null,
                        tint = colors.redText,
                        modifier = Modifier.size(22.dp)
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = if (isSignedIn) {
                                tr("Delete Account & All Data", "Hapus Akun & Semua Data")
                            } else {
                                tr("Clear Local Data", "Hapus Data Lokal")
                            },
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.redText
                        )
                        Text(
                            text = if (isSignedIn) {
                                tr("Permanently remove cloud history, favorites, and auth account.", "Hapus permanen riwayat cloud, favorit, dan akun Google.")
                            } else {
                                tr("Remove all scan history, favorites, and diary on this device.", "Hapus seluruh riwayat scan, favorit, dan diary di perangkat ini.")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.redText.copy(alpha = 0.85f)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    appLanguage: AppLanguage,
    onChangeLanguage: (AppLanguage) -> Unit,
    currencyOverride: RetailCurrency?,
    onChangeCurrencyOverride: (RetailCurrency?) -> Unit,
    darkTheme: Boolean,
    onToggleDarkTheme: (Boolean) -> Unit,
    onOpenMlDiagnostics: () -> Unit,
    onOpenPrivacyPolicy: () -> Unit,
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
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .testTag("settings_sheet"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = tr("Settings", "Pengaturan"),
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.inkPrimary
                )
                IconButton(onClick = onDismiss, modifier = Modifier.size(44.dp)) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = tr("Close settings", "Tutup pengaturan"),
                        tint = colors.inkSecondary
                    )
                }
            }

            // Language Preference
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
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Language,
                            contentDescription = null,
                            tint = colors.emeraldText,
                            modifier = Modifier.size(19.dp)
                        )
                        Text(
                            text = tr("App Language", "Bahasa Aplikasi"),
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.inkPrimary
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            AppLanguage.EN to "English (EN)",
                            AppLanguage.ID to "Indonesia (ID)"
                        ).forEach { (option, label) ->
                            val selected = appLanguage == option
                            Surface(
                                onClick = { onChangeLanguage(option) },
                                shape = RakLensRadii.Pill,
                                color = if (selected) colors.ctaContainer else colors.surfaceCard,
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) colors.ctaContainer else colors.borderHairline
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(42.dp)
                                    .testTag("settings_lang_${option.code}")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (selected) Color.White else colors.inkPrimary,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Currency Preference (Auto, IDR, USD)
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
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.LocalOffer,
                            contentDescription = null,
                            tint = colors.emeraldText,
                            modifier = Modifier.size(19.dp)
                        )
                        Column {
                            Text(
                                text = tr("Display Currency", "Mata Uang Tampilan"),
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.inkPrimary
                            )
                            Text(
                                text = tr(
                                    "Auto-detects from price tags; converts automatically when switched.",
                                    "Otomatis membaca tag rak; mengonversi nilai saat diganti."
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.inkSecondary
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            null to "Auto (OCR)",
                            RetailCurrency.IDR to "IDR (Rp)",
                            RetailCurrency.USD to "USD ($)"
                        ).forEach { (option, label) ->
                            val selected = currencyOverride == option
                            Surface(
                                onClick = { onChangeCurrencyOverride(option) },
                                shape = RakLensRadii.Pill,
                                color = if (selected) colors.ctaContainer else colors.surfaceCard,
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) colors.ctaContainer else colors.borderHairline
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(40.dp)
                                    .testTag("settings_currency_${option?.code ?: "AUTO"}")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (selected) Color.White else colors.inkPrimary,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Dark Mode Toggle
            Surface(
                shape = RakLensRadii.Card,
                color = colors.surfaceSubtle,
                border = BorderStroke(1.dp, colors.borderHairline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DarkMode,
                            contentDescription = null,
                            tint = colors.emeraldText,
                            modifier = Modifier.size(20.dp)
                        )
                        Column {
                            Text(
                                text = tr("Dark Mode", "Mode Gelap"),
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.inkPrimary
                            )
                            Text(
                                text = tr("Switch between light and dark theme", "Ganti tampilan terang dan gelap"),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.inkSecondary
                            )
                        }
                    }
                    Switch(
                        checked = darkTheme,
                        onCheckedChange = onToggleDarkTheme,
                        modifier = Modifier.testTag("settings_dark_mode_switch")
                    )
                }
            }

            // Advanced & Legal Links
            Surface(
                shape = RakLensRadii.Card,
                color = colors.surfaceSubtle,
                border = BorderStroke(1.dp, colors.borderHairline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    SettingsNavRow(
                        icon = Icons.Filled.Memory,
                        title = tr("ML Diagnostics & Quota Saver", "Statistik ML Lokal & Hemat Kuota"),
                        subtitle = tr("On-device visual index & telemetry", "Indeks visual di perangkat & telemetri"),
                        onClick = {
                            onDismiss()
                            onOpenMlDiagnostics()
                        }
                    )
                    HorizontalDivider(color = colors.borderHairline)
                    SettingsNavRow(
                        icon = Icons.Filled.PrivacyTip,
                        title = tr("Privacy Policy", "Kebijakan Privasi"),
                        subtitle = tr("Data storage & anonymous vector opt-in", "Penyimpanan data & berbagi vektor anonim"),
                        onClick = {
                            onDismiss()
                            onOpenPrivacyPolicy()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsNavRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    val colors = RakLensThemeTokens.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.inkSecondary,
            modifier = Modifier.size(20.dp)
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = colors.inkPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkSecondary
            )
        }
        Icon(
            imageVector = Icons.Filled.ChevronRight,
            contentDescription = null,
            tint = colors.inkMuted
        )
    }
}
