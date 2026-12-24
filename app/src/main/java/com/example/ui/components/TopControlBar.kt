package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Balance
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.LocalDrink
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.AppLanguage
import com.example.model.RetailCurrency
import com.example.model.ShoppingGoal
import com.example.ui.i18n.AppStrings
import com.example.ui.theme.RakLensRadii
import com.example.ui.theme.RakLensThemeTokens

@Composable
fun TopControlBar(
    selectedGoal: ShoppingGoal,
    onSelectGoal: (ShoppingGoal) -> Unit,
    showGoalBar: Boolean,
    isAllNonFood: Boolean = false,
    showRescanButton: Boolean,
    onRescanClick: () -> Unit,
    onQuickBarcodeClick: (() -> Unit)? = null,
    userDisplayName: String?,
    userEmail: String?,
    darkTheme: Boolean,
    onToggleDarkTheme: (Boolean) -> Unit,
    appLanguage: AppLanguage = AppLanguage.EN,
    onChangeLanguage: (AppLanguage) -> Unit = {},
    currencyOverride: RetailCurrency? = null,
    onChangeCurrencyOverride: (RetailCurrency?) -> Unit = {},
    onSignOutClick: () -> Unit,
    isSignedIn: Boolean = true,
    onSignInClick: () -> Unit = {},
    onOpenDietPreferences: (() -> Unit)? = null,
    onOpenSugarDiary: (() -> Unit)? = null,
    onOpenPriceHistory: (() -> Unit)? = null,
    onOpenMlDiagnostics: (() -> Unit)? = null,
    onOpenPrivacyPolicy: (() -> Unit)? = null,
    onOpenDeleteAccountOrData: (() -> Unit)? = null,
    onOpenProfile: (() -> Unit)? = null,
    onOpenSettings: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val colors = RakLensThemeTokens.colors
    val haptics = LocalHapticFeedback.current
    var accountMenuExpanded by remember { mutableStateOf(false) }
    var goalMenuExpanded by remember { mutableStateOf(false) }

    // Adaptive clean header (crisp white in Light Mode, deep slate in Dark Mode)
    Surface(
        color = colors.headerBg,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Interactive Top-Left Identity + Live Goal Switcher when goal bar is tucked away
                Box(modifier = Modifier.weight(1f, fill = false).padding(end = 6.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .clip(RakLensRadii.Input)
                            .then(
                                if (!showGoalBar) {
                                    Modifier.clickable {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        goalMenuExpanded = true
                                    }
                                } else {
                                    Modifier
                                }
                            )
                            .padding(end = 4.dp, top = 2.dp, bottom = 2.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(colors.ctaContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CenterFocusStrong,
                                contentDescription = AppStrings.str(appLanguage, "RakLens icon", "Ikon RakLens"),
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                text = "RakLens",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.onHeaderPrimary,
                                maxLines = 1,
                                softWrap = false
                            )
                            if (!showGoalBar) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = AppStrings.goalTitle(selectedGoal, appLanguage),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.onHeaderAccent,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Icon(
                                        imageVector = Icons.Filled.ExpandMore,
                                        contentDescription = AppStrings.str(
                                            appLanguage,
                                            "Change shopping priority",
                                            "Ubah prioritas belanja"
                                        ),
                                        tint = colors.onHeaderAccent,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }

                    DropdownMenu(
                        expanded = goalMenuExpanded,
                        onDismissRequest = { goalMenuExpanded = false },
                        shape = RoundedCornerShape(20.dp),
                        containerColor = colors.surfaceCard
                    ) {
                        Text(
                            text = AppStrings.str(appLanguage, "Analysis Priority", "Prioritas Analisis"),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.inkMuted,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                        ShoppingGoal.entries.forEach { goal ->
                            val isSelected = goal == selectedGoal
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = AppStrings.goalTitle(goal, appLanguage),
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                        ),
                                        color = if (isSelected) colors.emeraldText else colors.inkPrimary
                                    )
                                },
                                trailingIcon = if (isSelected) {
                                    {
                                        Icon(
                                            imageVector = Icons.Filled.Check,
                                            contentDescription = null,
                                            tint = colors.emeraldText,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                } else null,
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    goalMenuExpanded = false
                                    onSelectGoal(goal)
                                }
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (showRescanButton) {
                        Surface(
                            onClick = onRescanClick,
                            shape = RakLensRadii.Pill,
                            color = colors.headerRaised,
                            border = BorderStroke(1.dp, colors.headerBorder),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .height(38.dp)
                                .testTag("rescan_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = AppStrings.str(appLanguage, "New shelf scan", "Scan rak baru"),
                                    tint = colors.onHeaderPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = if (appLanguage == AppLanguage.EN) "New Scan" else "Scan Ulang",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.onHeaderPrimary,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    } else if (onQuickBarcodeClick != null) {
                        Surface(
                            shape = CircleShape,
                            color = colors.headerRaised,
                            border = BorderStroke(1.dp, colors.headerBorder)
                        ) {
                            IconButton(
                                onClick = onQuickBarcodeClick,
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.QrCodeScanner,
                                    contentDescription = AppStrings.str(appLanguage, "Quick barcode scan", "Scan barcode cepat"),
                                    tint = colors.onHeaderPrimary,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                        }
                    }

                    Box {
                        Surface(
                            shape = CircleShape,
                            color = colors.headerRaised,
                            border = BorderStroke(1.dp, colors.headerBorder)
                        ) {
                            IconButton(
                                onClick = { accountMenuExpanded = true },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("account_menu_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AccountCircle,
                                    contentDescription = AppStrings.str(appLanguage, "Account & settings menu", "Menu akun & pengaturan"),
                                    tint = colors.onHeaderPrimary,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }

                        DropdownMenu(
                            expanded = accountMenuExpanded,
                            onDismissRequest = { accountMenuExpanded = false },
                            shape = RoundedCornerShape(20.dp),
                            containerColor = colors.surfaceCard
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = if (isSignedIn) {
                                        userDisplayName?.takeIf { it.isNotBlank() }
                                            ?: AppStrings.str(appLanguage, "RakLens User", "Pengguna RakLens")
                                    } else {
                                        AppStrings.str(appLanguage, "Guest Mode", "Mode Tamu")
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    color = colors.inkPrimary
                                )
                                Text(
                                    text = if (isSignedIn) {
                                        userEmail?.takeIf { it.isNotBlank() }
                                            ?: AppStrings.str(appLanguage, "Cloud sync active", "Sinkronisasi cloud aktif")
                                    } else {
                                        AppStrings.str(appLanguage, "Scan instantly without sign-in", "Scan langsung tanpa login")
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.inkSecondary
                                )
                            }
                            HorizontalDivider(color = colors.borderHairline)
                            if (onOpenProfile != null) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = AppStrings.str(appLanguage, "Profile & Account", "Profil & Akun"),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = colors.inkPrimary
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Filled.Person,
                                            contentDescription = null,
                                            tint = colors.emeraldText,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    },
                                    onClick = {
                                        accountMenuExpanded = false
                                        onOpenProfile()
                                    },
                                    modifier = Modifier.testTag("profile_menu_item")
                                )
                            }
                            if (onOpenSettings != null) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = AppStrings.str(appLanguage, "Settings", "Pengaturan"),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = colors.inkPrimary
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Filled.Settings,
                                            contentDescription = null,
                                            tint = colors.emeraldText,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    },
                                    onClick = {
                                        accountMenuExpanded = false
                                        onOpenSettings()
                                    },
                                    modifier = Modifier.testTag("settings_menu_item")
                                )
                            }
                            DropdownMenuItem(
                                text = {
                                    val nextLabel = if (appLanguage == AppLanguage.EN) "EN -> ID" else "ID -> EN"
                                    Text(
                                        text = AppStrings.str(appLanguage, "Language: $nextLabel", "Bahasa: $nextLabel"),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = colors.inkPrimary
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.Language,
                                        contentDescription = null,
                                        tint = colors.emeraldText,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                onClick = {
                                    onChangeLanguage(if (appLanguage == AppLanguage.EN) AppLanguage.ID else AppLanguage.EN)
                                },
                                modifier = Modifier.testTag("language_menu_item")
                            )
                            if (onOpenSettings == null) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = if (darkTheme) {
                                                if (appLanguage == AppLanguage.EN) "Light Mode" else "Mode Terang"
                                            } else {
                                                if (appLanguage == AppLanguage.EN) "Dark Mode" else "Mode Gelap"
                                            },
                                            style = MaterialTheme.typography.labelLarge,
                                            color = colors.inkPrimary
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = if (darkTheme) Icons.Filled.LightMode else Icons.Filled.DarkMode,
                                            contentDescription = null,
                                            tint = colors.emeraldText,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    },
                                    onClick = {
                                        accountMenuExpanded = false
                                        onToggleDarkTheme(!darkTheme)
                                    },
                                    modifier = Modifier.testTag("theme_toggle_menu_item")
                                )
                            }
                            if (onOpenDietPreferences != null) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = AppStrings.str(appLanguage, "Diet & Allergen Preferences", "Preferensi Gizi & Alergen"),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = colors.inkPrimary
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Filled.HealthAndSafety,
                                            contentDescription = null,
                                            tint = colors.emeraldText,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    },
                                    onClick = {
                                        accountMenuExpanded = false
                                        onOpenDietPreferences()
                                    },
                                    modifier = Modifier.testTag("diet_preferences_menu_item")
                                )
                            }
                            if (onOpenSugarDiary != null) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = AppStrings.str(appLanguage, "Today's Sugar Diary", "Diary Gula Hari Ini"),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = colors.inkPrimary
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Filled.LocalDrink,
                                            contentDescription = null,
                                            tint = colors.redText,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    },
                                    onClick = {
                                        accountMenuExpanded = false
                                        onOpenSugarDiary()
                                    },
                                    modifier = Modifier.testTag("sugar_diary_menu_item")
                                )
                            }
                            if (onOpenPriceHistory != null) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = AppStrings.str(appLanguage, "Store Price History", "Riwayat Harga Toko"),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = colors.inkPrimary
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.TrendingDown,
                                            contentDescription = null,
                                            tint = colors.servicePaymentsPurple,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    },
                                    onClick = {
                                        accountMenuExpanded = false
                                        onOpenPriceHistory()
                                    },
                                    modifier = Modifier.testTag("price_history_menu_item")
                                )
                            }
                            if (onOpenProfile == null) {
                                if (onOpenPrivacyPolicy != null) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = AppStrings.str(appLanguage, "Privacy Policy", "Kebijakan Privasi"),
                                                style = MaterialTheme.typography.labelLarge,
                                                color = colors.inkPrimary
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Filled.PrivacyTip,
                                                contentDescription = null,
                                                tint = colors.inkSecondary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        },
                                        onClick = {
                                            accountMenuExpanded = false
                                            onOpenPrivacyPolicy()
                                        },
                                        modifier = Modifier.testTag("privacy_policy_menu_item")
                                    )
                                }
                                if (onOpenMlDiagnostics != null) {
                                    HorizontalDivider(color = colors.borderHairline)
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = AppStrings.str(appLanguage, "ML Diagnostics (Advanced)", "Pengaturan Pengenalan (Lanjutan)"),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = colors.inkSecondary
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Filled.Memory,
                                                contentDescription = null,
                                                tint = colors.inkMuted,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        },
                                        onClick = {
                                            accountMenuExpanded = false
                                            onOpenMlDiagnostics()
                                        },
                                        modifier = Modifier.testTag("ml_diagnostics_menu_item")
                                    )
                                }
                                if (onOpenDeleteAccountOrData != null) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = if (isSignedIn) {
                                                    AppStrings.str(appLanguage, "Delete Account & Data", "Hapus Akun & Data")
                                                } else {
                                                    AppStrings.str(appLanguage, "Clear Local Data", "Hapus Data Lokal")
                                                },
                                                style = MaterialTheme.typography.labelLarge,
                                                color = colors.redText
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Filled.DeleteForever,
                                                contentDescription = null,
                                                tint = colors.redText,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        },
                                        onClick = {
                                            accountMenuExpanded = false
                                            onOpenDeleteAccountOrData()
                                        },
                                        modifier = Modifier.testTag("delete_account_menu_item")
                                    )
                                }
                                if (isSignedIn) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = AppStrings.str(appLanguage, "Sign Out", "Keluar Akun"),
                                                style = MaterialTheme.typography.labelLarge,
                                                color = colors.redText
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.Logout,
                                                contentDescription = null,
                                                tint = colors.redText,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        },
                                        onClick = {
                                            accountMenuExpanded = false
                                            onSignOutClick()
                                        },
                                        modifier = Modifier.testTag("sign_out_menu_item")
                                    )
                                } else {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = AppStrings.str(appLanguage, "Sign In with Google", "Masuk dengan Google"),
                                                style = MaterialTheme.typography.labelLarge,
                                                color = colors.emeraldText
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.Login,
                                                contentDescription = null,
                                                tint = colors.emeraldText,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        },
                                        onClick = {
                                            accountMenuExpanded = false
                                            onSignInClick()
                                        },
                                        modifier = Modifier.testTag("sign_in_menu_item")
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (showGoalBar) {
                val visibleGoals = if (isAllNonFood) {
                    listOf(ShoppingGoal.PALING_HEMAT, ShoppingGoal.PILIHAN_CERDAS)
                } else {
                    ShoppingGoal.entries
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(start = 20.dp, end = 20.dp, bottom = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    visibleGoals.forEach { goal ->
                        GoalPill(
                            goal = goal,
                            label = AppStrings.goalTitle(goal, appLanguage),
                            selected = goal == selectedGoal,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelectGoal(goal)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GoalPill(
    goal: ShoppingGoal,
    label: String = goal.title,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = RakLensThemeTokens.colors
    val icon: ImageVector = when (goal) {
        ShoppingGoal.PALING_HEMAT -> Icons.Filled.LocalOffer
        ShoppingGoal.RENDAH_GULA -> Icons.Filled.WaterDrop
        ShoppingGoal.TINGGI_PROTEIN -> Icons.Filled.FitnessCenter
        ShoppingGoal.PILIHAN_CERDAS -> Icons.Filled.Balance
    }

    val containerColor = if (selected) colors.ctaContainer else colors.headerRaised
    val contentColor = if (selected) Color.White else colors.onHeaderSecondary
    val borderColor = if (selected) colors.ctaContainer else colors.headerBorder

    Surface(
        shape = RakLensRadii.Section,
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .height(44.dp)
            .clip(RakLensRadii.Section)
            .semantics { this.selected = selected }
            .clickable(role = Role.Tab, onClick = onClick)
            .testTag("goal_chip_${goal.name.lowercase()}")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                ),
                color = contentColor,
                maxLines = 1
            )
        }
    }
}
