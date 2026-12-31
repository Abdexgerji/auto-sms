package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ActivityKind
import com.example.ActivityLogEntry
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.IconBadge
import com.example.ui.components.InsetDivider
import com.example.ui.components.InsetGroupedCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.SettingsRow
import com.example.ui.theme.semanticColors

@Composable
fun ActivityScreen(
    activityLogs: List<ActivityLogEntry>,
    activeCooldownCount: Int,
    onRefresh: () -> Unit,
    onClearLogs: () -> Unit,
    onResetCooldowns: () -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val semantic = MaterialTheme.semanticColors

    val sentCount = remember(activityLogs) {
        activityLogs.count { it.kind == ActivityKind.SENT }
    }
    val skippedCount = remember(activityLogs) {
        activityLogs.count { it.kind == ActivityKind.SKIPPED }
    }
    val failedCount = remember(activityLogs) {
        activityLogs.count { it.kind == ActivityKind.FAILED }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 600.dp)
                .verticalScroll(rememberScrollState())
                .padding(contentPadding)
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Activity",
                        style = MaterialTheme.typography.displaySmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Recent calls and SMS deliveries",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onRefresh()
                        },
                        modifier = Modifier.testTag("refresh_logs_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh activity",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    if (activityLogs.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onClearLogs()
                            },
                            modifier = Modifier.testTag("clear_logs_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteSweep,
                                contentDescription = "Clear activity log",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Summary metrics row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StatTile(
                    label = "Sent",
                    count = sentCount,
                    accentColor = semantic.active,
                    modifier = Modifier.weight(1f)
                )
                StatTile(
                    label = "Skipped",
                    count = skippedCount,
                    accentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                StatTile(
                    label = "Failed",
                    count = failedCount,
                    accentColor = MaterialTheme.colorScheme.error,
                    modifier = Modifier.weight(1f)
                )
            }

            // Testing / Cooldown utility row
            InsetGroupedCard {
                SettingsRow(
                    icon = Icons.Rounded.RestartAlt,
                    iconTint = MaterialTheme.colorScheme.primary,
                    iconContainer = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                    title = "Reset 24h Cooldowns",
                    subtitle = when (activeCooldownCount) {
                        0 -> "No numbers currently on cooldown"
                        1 -> "1 number waiting before next auto-reply"
                        else -> "$activeCooldownCount numbers waiting before next auto-reply"
                    },
                    showChevron = true,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onResetCooldowns()
                    },
                    modifier = Modifier.testTag("reset_cooldowns_button")
                )
            }

            // Timeline feed
            if (activityLogs.isEmpty()) {
                EmptyStateCard(
                    icon = Icons.Rounded.Schedule,
                    title = "All quiet for now",
                    subtitle = "Whenever a missed call triggers or gets skipped, you'll see the exact reason and delivery result right here."
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(title = "Timeline")

                    InsetGroupedCard {
                        activityLogs.forEachIndexed { index, entry ->
                            ActivityRow(entry = entry)
                            if (index < activityLogs.lastIndex) {
                                InsetDivider(startPadding = 64.dp)
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun StatTile(
    label: String,
    count: Int,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = "$count",
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                color = if (count > 0) accentColor else MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ActivityRow(entry: ActivityLogEntry) {
    val semantic = MaterialTheme.semanticColors
    val (icon, tint, container) = when (entry.kind) {
        ActivityKind.SENT -> Triple(
            Icons.Rounded.CheckCircle,
            semantic.active,
            semantic.activeSoft
        )
        ActivityKind.FAILED -> Triple(
            Icons.Rounded.ErrorOutline,
            MaterialTheme.colorScheme.error,
            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.8f)
        )
        ActivityKind.SKIPPED -> Triple(
            Icons.Rounded.Block,
            MaterialTheme.colorScheme.onSurfaceVariant,
            semantic.neutralSoft
        )
        ActivityKind.SENDING -> Triple(
            Icons.Rounded.ArrowUpward,
            MaterialTheme.colorScheme.primary,
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f)
        )
        ActivityKind.INFO -> Triple(
            Icons.Rounded.Info,
            MaterialTheme.colorScheme.onSurfaceVariant,
            semantic.neutralSoft
        )
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.Top
    ) {
        IconBadge(
            icon = icon,
            tint = tint,
            containerColor = container,
            size = 36.dp,
            iconSize = 18.dp
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = when (entry.kind) {
                        ActivityKind.SENT -> "Delivered"
                        ActivityKind.FAILED -> "Failed"
                        ActivityKind.SKIPPED -> "Skipped"
                        ActivityKind.SENDING -> "Dispatching"
                        ActivityKind.INFO -> "Update"
                    },
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = if (entry.kind == ActivityKind.FAILED) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                )
                Text(
                    text = entry.formattedTime(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = entry.message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
