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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Balance
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.LocalDrink
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.Refresh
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.ShoppingGoal
import com.example.ui.theme.RakLensThemeTokens

@Composable
fun TopControlBar(
    selectedGoal: ShoppingGoal,
    onSelectGoal: (ShoppingGoal) -> Unit,
    showGoalBar: Boolean,
    showRescanButton: Boolean,
    onRescanClick: () -> Unit,
    userDisplayName: String?,
    userEmail: String?,
    darkTheme: Boolean,
    onToggleDarkTheme: (Boolean) -> Unit,
    onSignOutClick: () -> Unit,
    isSignedIn: Boolean = true,
    onSignInClick: () -> Unit = {},
    onOpenDietPreferences: (() -> Unit)? = null,
    onOpenSugarDiary: (() -> Unit)? = null,
    onOpenPriceHistory: (() -> Unit)? = null,
    onOpenMlDiagnostics: (() -> Unit)? = null,
    onOpenPrivacyPolicy: (() -> Unit)? = null,
    onOpenDeleteAccountOrData: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val colors = RakLensThemeTokens.colors
    var accountMenuExpanded by remember { mutableStateOf(false) }

    Surface(
        color = colors.surfaceCard,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
        ) {
            // Top Brand Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.ctaContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CenterFocusStrong,
                            contentDescription = "Ikon RakLens",
                            tint = colors.emeraldAccent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "RakLens",
                            style = MaterialTheme.typography.titleLarge,
                            color = colors.inkPrimary
                        )
                        Text(
                            text = "Bandingkan harga & gizi rak minimarket",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.inkSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (showRescanButton) {
                        Surface(
                            onClick = onRescanClick,
                            shape = RoundedCornerShape(8.dp),
                            color = colors.surfaceMuted,
                            border = BorderStroke(1.dp, colors.borderHairline),
                            modifier = Modifier
                                .height(44.dp)
                                .testTag("rescan_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = "Scan rak baru",
                                    tint = colors.inkPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Scan Ulang",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.inkPrimary
                                )
                            }
                        }
                    }

                    Box {
                        IconButton(
                            onClick = { accountMenuExpanded = true },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("account_menu_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AccountCircle,
                                contentDescription = "Menu akun Google",
                                tint = colors.inkPrimary,
                                modifier = Modifier.size(26.dp)
                            )
                        }

                        DropdownMenu(
                            expanded = accountMenuExpanded,
                            onDismissRequest = { accountMenuExpanded = false },
                            containerColor = colors.surfaceCard
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = if (isSignedIn) {
                                        userDisplayName?.takeIf { it.isNotBlank() } ?: "Pengguna RakLens"
                                    } else {
                                        "Mode Tamu"
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.inkPrimary
                                )
                                Text(
                                    text = if (isSignedIn) {
                                        userEmail?.takeIf { it.isNotBlank() } ?: "Sinkronisasi cloud aktif"
                                    } else {
                                        "Tanpa login (scan tetap aktif)"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.inkSecondary
                                )
                            }
                            HorizontalDivider(color = colors.borderHairline)
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = if (darkTheme) "Ganti ke Mode Terang" else "Ganti ke Mode Gelap",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = colors.inkPrimary
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (darkTheme) Icons.Filled.LightMode else Icons.Filled.DarkMode,
                                        contentDescription = null,
                                        tint = colors.cobaltAccent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                onClick = {
                                    accountMenuExpanded = false
                                    onToggleDarkTheme(!darkTheme)
                                },
                                modifier = Modifier.testTag("theme_toggle_menu_item")
                            )
                            if (onOpenDietPreferences != null) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "Preferensi Gizi & Alergen",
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
                                            text = "Diary Gula Hari Ini",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = colors.inkPrimary
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Filled.LocalDrink,
                                            contentDescription = null,
                                            tint = colors.cobaltText,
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
                                            text = "Riwayat Harga Toko",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = colors.inkPrimary
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.TrendingDown,
                                            contentDescription = null,
                                            tint = colors.emeraldText,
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
                            if (onOpenMlDiagnostics != null) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "Statistik & Indeks ML Lokal",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = colors.inkPrimary
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Filled.Memory,
                                            contentDescription = null,
                                            tint = colors.emeraldText,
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
                            if (onOpenPrivacyPolicy != null) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "Kebijakan Privasi",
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
                            if (onOpenDeleteAccountOrData != null) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = if (isSignedIn) "Hapus Akun & Data" else "Hapus Data Lokal",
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
                                            text = "Keluar Akun",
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
                                            text = "Masuk dengan Google",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = colors.cobaltText
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.Login,
                                            contentDescription = null,
                                            tint = colors.cobaltAccent,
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

            if (showGoalBar) {
                // 1-Tap Goal Selector Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ShoppingGoal.entries.forEach { goal ->
                        val isSelected = goal == selectedGoal
                        GoalChip(
                            goal = goal,
                            selected = isSelected,
                            onClick = { onSelectGoal(goal) }
                        )
                    }
                }
            }

            HorizontalDivider(thickness = 1.dp, color = colors.borderHairline)
        }
    }
}

@Composable
private fun GoalChip(
    goal: ShoppingGoal,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = RakLensThemeTokens.colors
    // Each icon maps directly to the shopper's decision criterion (price, sugar, protein, balanced score).
    val icon: ImageVector = when (goal) {
        ShoppingGoal.PALING_HEMAT -> Icons.Filled.LocalOffer
        ShoppingGoal.RENDAH_GULA -> Icons.Filled.WaterDrop
        ShoppingGoal.TINGGI_PROTEIN -> Icons.Filled.FitnessCenter
        ShoppingGoal.PILIHAN_CERDAS -> Icons.Filled.Balance
    }

    val containerColor = if (selected) colors.cobaltBg else colors.surfaceCard
    val contentColor = if (selected) colors.cobaltText else colors.inkSecondary
    val borderColor = if (selected) colors.cobaltAccent else colors.borderHairline

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = containerColor,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, borderColor),
        modifier = Modifier
            .height(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .semantics { this.selected = selected }
            .clickable(role = Role.Tab, onClick = onClick)
            .testTag("goal_chip_${goal.name.lowercase()}")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) colors.cobaltAccent else colors.inkSecondary,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = goal.title,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                ),
                color = contentColor,
                maxLines = 1
            )
        }
    }
}
