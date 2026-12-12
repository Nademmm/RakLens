package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material.icons.filled.Logout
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.ShoppingGoal
import com.example.ui.theme.BorderHairline
import com.example.ui.theme.Cobalt50
import com.example.ui.theme.Cobalt600
import com.example.ui.theme.Cobalt700
import com.example.ui.theme.Emerald50
import com.example.ui.theme.Emerald500
import com.example.ui.theme.Emerald700
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.Red700
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceMuted

@Composable
fun TopControlBar(
    selectedGoal: ShoppingGoal,
    onSelectGoal: (ShoppingGoal) -> Unit,
    showGoalBar: Boolean,
    showRescanButton: Boolean,
    onRescanClick: () -> Unit,
    userDisplayName: String?,
    userEmail: String?,
    onSignOutClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var accountMenuExpanded by remember { mutableStateOf(false) }

    Surface(
        color = SurfaceCard,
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
                            .background(InkPrimary),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CenterFocusStrong,
                            contentDescription = "Ikon RakLens",
                            tint = Emerald500,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "RakLens",
                                style = MaterialTheme.typography.titleLarge,
                                color = InkPrimary
                            )
                            Surface(
                                color = Emerald50,
                                shape = RoundedCornerShape(4.dp),
                                border = BorderStroke(1.dp, Emerald500.copy(alpha = 0.35f))
                            ) {
                                Text(
                                    text = "AI SCANNER",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Emerald700,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            text = "Bandingkan harga & gizi rak minimarket",
                            style = MaterialTheme.typography.bodySmall,
                            color = InkSecondary,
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
                            color = SurfaceMuted,
                            border = BorderStroke(1.dp, BorderHairline),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("rescan_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = "Scan rak baru",
                                    tint = InkPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Scan Ulang",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = InkPrimary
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
                                tint = InkPrimary,
                                modifier = Modifier.size(26.dp)
                            )
                        }

                        DropdownMenu(
                            expanded = accountMenuExpanded,
                            onDismissRequest = { accountMenuExpanded = false },
                            containerColor = SurfaceCard
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = userDisplayName?.takeIf { it.isNotBlank() } ?: "Pengguna RakLens",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = InkPrimary
                                )
                                if (!userEmail.isNullOrBlank()) {
                                    Text(
                                        text = userEmail,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = InkSecondary
                                    )
                                }
                            }
                            HorizontalDivider(color = BorderHairline)
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "Keluar Akun",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = Red700
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.Logout,
                                        contentDescription = null,
                                        tint = Red700,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                onClick = {
                                    accountMenuExpanded = false
                                    onSignOutClick()
                                },
                                modifier = Modifier.testTag("sign_out_menu_item")
                            )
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

            HorizontalDivider(thickness = 1.dp, color = BorderHairline)
        }
    }
}

@Composable
private fun GoalChip(
    goal: ShoppingGoal,
    selected: Boolean,
    onClick: () -> Unit
) {
    val icon: ImageVector = when (goal) {
        ShoppingGoal.PALING_HEMAT -> Icons.Filled.LocalOffer
        ShoppingGoal.RENDAH_GULA -> Icons.Filled.WaterDrop
        ShoppingGoal.TINGGI_PROTEIN -> Icons.Filled.FitnessCenter
        ShoppingGoal.PILIHAN_CERDAS -> Icons.Filled.AutoAwesome
    }

    val containerColor = if (selected) Cobalt50 else SurfaceCard
    val contentColor = if (selected) Cobalt700 else InkSecondary
    val borderColor = if (selected) Cobalt600 else BorderHairline

    Surface(
        shape = RoundedCornerShape(999.dp),
        color = containerColor,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, borderColor),
        modifier = Modifier
            .height(40.dp)
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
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
                tint = if (selected) Cobalt600 else InkSecondary,
                modifier = Modifier.size(15.dp)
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
