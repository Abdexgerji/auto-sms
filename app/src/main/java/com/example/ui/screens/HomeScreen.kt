package com.example.ui.screens

import android.telephony.SubscriptionInfo
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CallMissed
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PhoneEnabled
import androidx.compose.material.icons.rounded.PhonePaused
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SimCard
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.AutoReplyStore
import com.example.ui.components.IconBadge
import com.example.ui.components.InsetDivider
import com.example.ui.components.InsetGroupedCard
import com.example.ui.components.PulsingStatusDot
import com.example.ui.components.SectionHeader
import com.example.ui.components.SettingsRow
import com.example.ui.theme.semanticColors

private data class ReplyTemplate(
    val label: String,
    val body: String
)

private val QuickTemplates = listOf(
    ReplyTemplate("Default", AutoReplyStore.DEFAULT_MESSAGE),
    ReplyTemplate("Driving", "I'm driving right now and missed your call. I'll call you back safely soon."),
    ReplyTemplate("Meeting", "I'm in a meeting at the moment. Please text me if it's urgent."),
    ReplyTemplate("Busy", "Sorry I missed you — I'm tied up right now and will get back to you shortly.")
)

@Composable
fun HomeScreen(
    isEnabled: Boolean,
    missingPermissionNames: List<String>,
    hasNotifications: Boolean,
    smsMessage: String,
    selectedSubscriptionId: Int,
    activeSubscriptions: List<SubscriptionInfo>,
    activeCooldownCount: Int,
    onToggleEnabled: (Boolean) -> Unit,
    onMessageChanged: (String) -> Unit,
    onOpenSimPicker: () -> Unit,
    onOpenSettings: () -> Unit,
    onResetCooldowns: () -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val semantic = MaterialTheme.semanticColors
    val needsPermissions = missingPermissionNames.isNotEmpty()
    val isLive = isEnabled && !needsPermissions

    val selectedSimLabel = remember(selectedSubscriptionId, activeSubscriptions) {
        if (selectedSubscriptionId == -1) {
            "Default SIM"
        } else {
            activeSubscriptions.find { it.subscriptionId == selectedSubscriptionId }?.let { sub ->
                sub.displayName?.toString()?.takeIf { it.isNotBlank() }
                    ?: "SIM ${sub.simSlotIndex + 1}"
            } ?: "Default SIM"
        }
    }

    val segmentInfo = remember(smsMessage) {
        AutoReplyStore.calculateSmsSegments(smsMessage)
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
            // Large refined screen header with live status pill
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "Auto SMS",
                        style = MaterialTheme.typography.displaySmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Missed call responder",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Surface(
                    shape = CircleShape,
                    color = when {
                        needsPermissions && isEnabled -> MaterialTheme.colorScheme.errorContainer
                        isLive -> semantic.activeSoft
                        else -> MaterialTheme.colorScheme.surfaceVariant
                    },
                    border = BorderStroke(
                        1.dp,
                        when {
                            needsPermissions && isEnabled -> MaterialTheme.colorScheme.error.copy(alpha = 0.25f)
                            isLive -> semantic.active.copy(alpha = 0.25f)
                            else -> MaterialTheme.colorScheme.outlineVariant
                        }
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        PulsingStatusDot(
                            isActive = isLive,
                            needsAttention = needsPermissions && isEnabled
                        )
                        Text(
                            text = when {
                                needsPermissions && isEnabled -> "Setup"
                                isLive -> "Live"
                                else -> "Paused"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = when {
                                needsPermissions && isEnabled -> MaterialTheme.colorScheme.error
                                isLive -> semantic.active
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
            }

            // Hero Status Toggle Card
            HeroStatusCard(
                isLive = isLive,
                isEnabled = isEnabled,
                needsPermissions = needsPermissions,
                onToggle = { checked ->
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onToggleEnabled(checked)
                }
            )

            // Contextual Permission Card
            AnimatedVisibility(
                visible = needsPermissions,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.22f))
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            IconBadge(
                                icon = Icons.Rounded.Warning,
                                tint = MaterialTheme.colorScheme.error,
                                containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                                size = 34.dp,
                                iconSize = 18.dp
                            )
                            Text(
                                text = "Permissions required",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                        Text(
                            text = "Allow ${missingPermissionNames.joinToString(", ")} so Auto SMS can detect missed calls and reply automatically.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Text(
                            text = "On Android 13+, sideloaded apps may require App Info → menu (⋮) → Allow restricted settings.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f)
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Button(
                                onClick = { onToggleEnabled(true) },
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError
                                ),
                                modifier = Modifier.testTag("grant_permissions_button")
                            ) {
                                Text("Grant access")
                            }
                            TextButton(
                                onClick = onOpenSettings,
                                modifier = Modifier.testTag("open_settings_button")
                            ) {
                                Text(
                                    "Open Settings",
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }
                }
            }

            // Gentle notification-disabled hint
            AnimatedVisibility(
                visible = isLive && !hasNotifications,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenSettings() },
                    shape = RoundedCornerShape(16.dp),
                    color = semantic.warningSoft,
                    border = BorderStroke(1.dp, semantic.warning.copy(alpha = 0.2f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.NotificationsOff,
                            contentDescription = null,
                            tint = semantic.warning,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Delivery alerts are off. Replies still send — tap to enable notifications.",
                            style = MaterialTheme.typography.bodySmall,
                            color = semantic.warning,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Reply Message Composer Card with live SMS Preview Bubble
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionHeader(
                    title = "Auto-Reply Message",
                    trailing = {
                        Text(
                            text = "${segmentInfo.charCount} / ${segmentInfo.perSegmentLimit} · ${segmentInfo.segmentCount} SMS",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                )

                InsetGroupedCard {
                    // Live SMS Preview canvas
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.55f))
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Incoming missed call pill
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CallMissed,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Missed call · Just now",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        // Outgoing SMS bubble preview
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            Surface(
                                shape = RoundedCornerShape(
                                    topStart = 18.dp,
                                    topEnd = 18.dp,
                                    bottomStart = 18.dp,
                                    bottomEnd = 5.dp
                                ),
                                color = semantic.bubbleOutgoing,
                                modifier = Modifier.widthIn(max = 280.dp)
                            ) {
                                Text(
                                    text = smsMessage.ifBlank { "Your auto-reply message appears here..." },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (smsMessage.isBlank()) {
                                        semantic.bubbleOnOutgoing.copy(alpha = 0.7f)
                                    } else {
                                        semantic.bubbleOnOutgoing
                                    },
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            Text(
                                text = "Sent via $selectedSimLabel",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                            )
                        }
                    }

                    HorizontalDivider(
                        thickness = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
                    )

                    // Clean borderless message editor
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        BasicTextField(
                            value = smsMessage,
                            onValueChange = onMessageChanged,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            minLines = 2,
                            maxLines = 5,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("reply_message_input"),
                            decorationBox = { innerTextField ->
                                if (smsMessage.isEmpty()) {
                                    Text(
                                        text = "Write your missed-call reply...",
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                                    )
                                }
                                innerTextField()
                            }
                        )

                        // Quick templates strip
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            QuickTemplates.forEach { template ->
                                val isSelected = smsMessage.trim() == template.body
                                Surface(
                                    shape = CircleShape,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                                    },
                                    border = if (isSelected) {
                                        BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                                    } else {
                                        null
                                    },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(CircleShape)
                                        .clickable {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onMessageChanged(template.body)
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        if (isSelected) {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Rounded.AutoAwesome,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(13.dp)
                                            )
                                        }
                                        Text(
                                            text = template.label,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = if (isSelected) {
                                                MaterialTheme.colorScheme.onPrimaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Delivery & Protection grouped card
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionHeader(title = "Delivery & Protection")

                InsetGroupedCard {
                    SettingsRow(
                        icon = Icons.Rounded.SimCard,
                        iconTint = MaterialTheme.colorScheme.primary,
                        iconContainer = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f),
                        title = "Send SMS From",
                        subtitle = if (activeSubscriptions.size > 1) {
                            "${activeSubscriptions.size} active SIM cards detected"
                        } else {
                            "Follows your default SIM card"
                        },
                        trailingText = selectedSimLabel,
                        showChevron = activeSubscriptions.isNotEmpty(),
                        onClick = if (activeSubscriptions.isNotEmpty()) {
                            { onOpenSimPicker() }
                        } else null,
                        modifier = Modifier.testTag("sim_selector_field")
                    )

                    InsetDivider()

                    SettingsRow(
                        icon = Icons.Rounded.Shield,
                        iconTint = semantic.active,
                        iconContainer = semantic.activeSoft,
                        title = "24-Hour Cooldown",
                        subtitle = when (activeCooldownCount) {
                            0 -> "1 reply max per caller per day"
                            1 -> "1 caller currently paused"
                            else -> "$activeCooldownCount callers currently paused"
                        },
                        trailingContent = {
                            TextButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onResetCooldowns()
                                },
                                modifier = Modifier.testTag("home_reset_cooldowns_button")
                            ) {
                                Text("Reset")
                            }
                        }
                    )

                    InsetDivider()

                    SettingsRow(
                        icon = Icons.Rounded.Radar,
                        iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                        iconContainer = semantic.neutralSoft,
                        title = "Call Detection",
                        subtitle = "Ringing & Call Log watcher",
                        trailingText = if (isLive) "On" else "Standby"
                    )
                }
            }

            Text(
                text = "Standard carrier SMS rates apply. All processing stays strictly on your device.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            )
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun HeroStatusCard(
    isLive: Boolean,
    isEnabled: Boolean,
    needsPermissions: Boolean,
    onToggle: (Boolean) -> Unit
) {
    val semantic = MaterialTheme.semanticColors
    val startColor by animateColorAsState(
        targetValue = when {
            isLive -> MaterialTheme.colorScheme.primary
            needsPermissions && isEnabled -> MaterialTheme.colorScheme.errorContainer
            else -> MaterialTheme.colorScheme.surface
        },
        label = "hero_start"
    )
    val endColor by animateColorAsState(
        targetValue = when {
            isLive -> semantic.active
            needsPermissions && isEnabled -> MaterialTheme.colorScheme.errorContainer
            else -> MaterialTheme.colorScheme.surface
        },
        label = "hero_end"
    )
    val iconScale by animateFloatAsState(
        targetValue = if (isLive) 1f else 0.94f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "hero_icon_scale"
    )
    val contentColor = when {
        isLive -> MaterialTheme.colorScheme.onPrimary
        needsPermissions && isEnabled -> MaterialTheme.colorScheme.onErrorContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
    val subtitleColor = when {
        isLive -> MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.86f)
        needsPermissions && isEnabled -> MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f)
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        border = if (isLive) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        tonalElevation = 0.dp
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.linearGradient(listOf(startColor, endColor)))
                .padding(horizontal = 20.dp, vertical = 22.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .scale(iconScale)
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            if (isLive) {
                                MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.2f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isLive) Icons.Rounded.PhoneEnabled else Icons.Rounded.PhonePaused,
                        contentDescription = null,
                        tint = if (isLive) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(26.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            isLive -> "Auto-Reply On"
                            needsPermissions && isEnabled -> "Needs Access"
                            else -> "Auto-Reply Off"
                        },
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = contentColor
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = when {
                            isLive -> "Replying silently to missed calls in the background."
                            needsPermissions && isEnabled -> "Grant permissions below to resume listening."
                            else -> "Toggle on to respond when you miss a call."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = subtitleColor
                    )
                }

                Switch(
                    checked = isEnabled,
                    onCheckedChange = onToggle,
                    modifier = Modifier.testTag("auto_reply_switch"),
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.primary,
                        checkedTrackColor = MaterialTheme.colorScheme.onPrimary,
                        checkedBorderColor = MaterialTheme.colorScheme.onPrimary,
                        uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                        uncheckedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                    )
                )
            }
        }
    }
}
