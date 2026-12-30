package com.nethrlink.app.ui

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

enum class SetupStepStatus {
    PENDING,
    ACTION_REQUIRED,
    READY
}

/**
 * Pure, JVM-testable state model for the 4-step guided Android device setup checklist.
 */
data class SetupChecklistState(
    val developerOptionsEnabled: Boolean,
    val usbDebuggingEnabled: Boolean,
    val overlayGranted: Boolean,
    val accessibilityEnabled: Boolean,
    val connected: Boolean = false
) {
    val effectiveDevOptions: Boolean
        get() = developerOptionsEnabled || usbDebuggingEnabled || connected

    val effectiveUsbDebugging: Boolean
        get() = usbDebuggingEnabled || connected

    val step1DevOptions: SetupStepStatus
        get() = if (effectiveDevOptions) SetupStepStatus.READY else SetupStepStatus.ACTION_REQUIRED

    val step2UsbDebugging: SetupStepStatus
        get() = when {
            effectiveUsbDebugging -> SetupStepStatus.READY
            effectiveDevOptions -> SetupStepStatus.ACTION_REQUIRED
            else -> SetupStepStatus.PENDING
        }

    val permissionsReady: Boolean
        get() = overlayGranted && accessibilityEnabled

    val step3Permissions: SetupStepStatus
        get() = if (permissionsReady) SetupStepStatus.READY else SetupStepStatus.ACTION_REQUIRED

    val allReady: Boolean
        get() = effectiveDevOptions && effectiveUsbDebugging && permissionsReady

    val step4Ready: SetupStepStatus
        get() = if (allReady) SetupStepStatus.READY else SetupStepStatus.PENDING

    val completedCount: Int
        get() = listOf(
            step1DevOptions == SetupStepStatus.READY,
            step2UsbDebugging == SetupStepStatus.READY,
            step3Permissions == SetupStepStatus.READY,
            step4Ready == SetupStepStatus.READY
        ).count { it }
}

@Composable
fun GuidedSetupChecklistCard(
    state: SetupChecklistState,
    accessibilityEnabledInSettings: Boolean,
    showRestrictedSettingsHint: Boolean,
    onOpenAboutDevice: () -> Unit,
    onOpenDeveloperOptions: () -> Unit,
    onRequestOverlay: () -> Unit,
    onRequestAccessibility: () -> Unit,
    onOpenAppInfo: () -> Unit,
    modifier: Modifier = Modifier,
    collapsibleWhenReady: Boolean = true
) {
    var expanded by remember(state.allReady) {
        mutableStateOf(!state.allReady || !collapsibleWhenReady)
    }

    val borderCol = if (state.allReady) {
        NethrColors.SuccessEmerald.copy(alpha = 0.45f)
    } else {
        NethrColors.BorderActive
    }

    NethrCard(modifier = modifier, borderColor = borderCol) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (collapsibleWhenReady && state.allReady) Modifier.clickable { expanded = !expanded } else Modifier),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(NethrSpace.md),
                modifier = Modifier.weight(1f)
            ) {
                Surface(
                    shape = RoundedCornerShape(NethrSpace.radiusSm),
                    color = NethrColors.Surface2,
                    modifier = Modifier.size(36.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (state.allReady) Icons.Rounded.CheckCircle else Icons.Rounded.RocketLaunch,
                            contentDescription = null,
                            tint = if (state.allReady) NethrColors.SuccessEmerald else NethrColors.AccentPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Column {
                    Text(
                        text = if (state.allReady) "Device Setup Ready" else "Guided Device Setup",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = when {
                            state.allReady && state.connected -> "All checks passed · USB bridge active"
                            state.allReady -> "All checks passed · Connect USB cable & click Connect on Desktop"
                            else -> "Complete ${4 - state.completedCount} remaining step(s) to start"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (state.allReady) NethrColors.SuccessEmerald else NethrColors.TextSecondary
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(NethrSpace.sm)
            ) {
                Surface(
                    shape = RoundedCornerShape(NethrSpace.radiusSm),
                    color = NethrColors.Surface2,
                    border = BorderStroke(1.dp, NethrColors.BorderSubtle)
                ) {
                    Text(
                        text = if (state.allReady) "READY" else "${state.completedCount}/4",
                        style = NethrTypography.statusBadge,
                        color = if (state.allReady) NethrColors.SuccessEmerald else NethrColors.AccentPrimary,
                        modifier = Modifier.padding(horizontal = NethrSpace.sm, vertical = NethrSpace.xs)
                    )
                }
                if (collapsibleWhenReady && state.allReady) {
                    Icon(
                        imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = if (expanded) "Collapse" else "Expand",
                        tint = NethrColors.TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // Segmented 4-step progress strip
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(NethrSpace.xs)
        ) {
            val stepDone = listOf(
                state.step1DevOptions == SetupStepStatus.READY,
                state.step2UsbDebugging == SetupStepStatus.READY,
                state.step3Permissions == SetupStepStatus.READY,
                state.step4Ready == SetupStepStatus.READY
            )
            stepDone.forEach { done ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(if (done) NethrColors.SuccessEmerald else NethrColors.Surface3)
                )
            }
        }

        AnimatedVisibility(visible = expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(NethrSpace.sm)) {
                // Step 1: Developer Options
                ChecklistStepItem(
                    stepNumber = 1,
                    icon = Icons.Rounded.Build,
                    title = "Developer Options",
                    status = state.step1DevOptions,
                    summary = if (state.effectiveDevOptions) {
                        "Enabled on this Android device."
                    } else {
                        "How to enable: Open Settings -> About phone/tablet (or Software information) and tap Build number 7 times."
                    },
                    actionLabel = if (!state.effectiveDevOptions) "Open About Device" else null,
                    onAction = onOpenAboutDevice
                )

                // Step 2: USB Debugging
                ChecklistStepItem(
                    stepNumber = 2,
                    icon = Icons.Rounded.Usb,
                    title = "USB Debugging",
                    status = state.step2UsbDebugging,
                    summary = when (state.step2UsbDebugging) {
                        SetupStepStatus.READY -> "USB Debugging is turned on."
                        SetupStepStatus.ACTION_REQUIRED -> "Open Developer options, switch USB debugging ON, and tap Allow when plugged into your PC."
                        SetupStepStatus.PENDING -> "Complete Step 1 first, then turn on USB debugging inside Developer options."
                    },
                    actionLabel = if (!state.effectiveUsbDebugging) "Open Developer Options" else null,
                    actionEnabled = state.effectiveDevOptions,
                    onAction = onOpenDeveloperOptions
                )

                // Step 3: Overlay & Accessibility permissions
                Surface(
                    shape = RoundedCornerShape(NethrSpace.radiusMd),
                    color = NethrColors.Surface2,
                    border = BorderStroke(
                        1.dp,
                        if (state.permissionsReady) NethrColors.SuccessEmerald.copy(alpha = 0.35f) else NethrColors.BorderSubtle
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(NethrSpace.md),
                        verticalArrangement = Arrangement.spacedBy(NethrSpace.sm)
                    ) {
                        StepHeaderRow(
                            stepNumber = 3,
                            icon = Icons.Rounded.Layers,
                            title = "Overlay & Input Control Permissions",
                            status = state.step3Permissions
                        )
                        PermissionSubRow(
                            icon = Icons.Rounded.Layers,
                            label = "Display over other apps",
                            subtitle = "Draws the PC pointer cleanly above apps.",
                            granted = state.overlayGranted,
                            actionLabel = "Grant",
                            onAction = onRequestOverlay
                        )
                        PermissionSubRow(
                            icon = Icons.Rounded.AccessibilityNew,
                            label = "NethrLink Input Service",
                            subtitle = "Translates clicks, scrolls, and typing.",
                            granted = state.accessibilityEnabled,
                            actionLabel = "Enable",
                            onAction = onRequestAccessibility
                        )
                        if (!state.accessibilityEnabled) {
                            AccessibilityRestrictedGuide(
                                accessibilityEnabledInSettings = accessibilityEnabledInSettings,
                                showRestrictedSettingsHint = showRestrictedSettingsHint,
                                onOpenAppInfo = onOpenAppInfo
                            )
                        }
                    }
                }

                // Step 4: Ready
                ChecklistStepItem(
                    stepNumber = 4,
                    icon = Icons.Rounded.RocketLaunch,
                    title = "Ready to Bridge",
                    status = state.step4Ready,
                    summary = when {
                        state.allReady && state.connected -> "Active USB link established. Control is ready."
                        state.allReady -> "All checks passed! Plug in your USB cable and click Connect in NethrLink Desktop."
                        else -> "Finish Steps 1–3 above. Status updates automatically when you return from Settings."
                    },
                    actionLabel = null,
                    onAction = {}
                )
            }
        }
    }
}

@Composable
private fun StepHeaderRow(
    stepNumber: Int,
    icon: ImageVector,
    title: String,
    status: SetupStepStatus
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(NethrSpace.sm),
            modifier = Modifier.weight(1f)
        ) {
            val badgeBg = when (status) {
                SetupStepStatus.READY -> NethrColors.SuccessEmerald.copy(alpha = 0.16f)
                SetupStepStatus.ACTION_REQUIRED -> NethrColors.AccentPrimary.copy(alpha = 0.16f)
                SetupStepStatus.PENDING -> NethrColors.Surface3
            }
            val badgeFg = when (status) {
                SetupStepStatus.READY -> NethrColors.SuccessEmerald
                SetupStepStatus.ACTION_REQUIRED -> NethrColors.AccentPrimary
                SetupStepStatus.PENDING -> NethrColors.TextMuted
            }
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(badgeBg),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stepNumber.toString(),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = badgeFg
                )
            }
            Icon(icon, contentDescription = null, tint = badgeFg, modifier = Modifier.size(18.dp))
            Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = NethrColors.TextPrimary)
        }
        Spacer(Modifier.width(NethrSpace.sm))
        Icon(
            imageVector = when (status) {
                SetupStepStatus.READY -> Icons.Rounded.CheckCircle
                SetupStepStatus.ACTION_REQUIRED -> Icons.Rounded.RadioButtonUnchecked
                SetupStepStatus.PENDING -> Icons.Rounded.RadioButtonUnchecked
            },
            contentDescription = status.name,
            tint = when (status) {
                SetupStepStatus.READY -> NethrColors.SuccessEmerald
                SetupStepStatus.ACTION_REQUIRED -> NethrColors.WarningAmber
                SetupStepStatus.PENDING -> NethrColors.TextMuted
            },
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun ChecklistStepItem(
    stepNumber: Int,
    icon: ImageVector,
    title: String,
    status: SetupStepStatus,
    summary: String,
    actionLabel: String?,
    actionEnabled: Boolean = true,
    onAction: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(NethrSpace.radiusMd),
        color = NethrColors.Surface2,
        border = BorderStroke(
            1.dp,
            if (status == SetupStepStatus.READY) NethrColors.SuccessEmerald.copy(alpha = 0.35f) else NethrColors.BorderSubtle
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(NethrSpace.md),
            verticalArrangement = Arrangement.spacedBy(NethrSpace.sm)
        ) {
            StepHeaderRow(stepNumber = stepNumber, icon = icon, title = title, status = status)
            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall,
                color = if (status == SetupStepStatus.READY) NethrColors.TextSecondary else NethrColors.TextPrimary
            )
            if (actionLabel != null) {
                if (actionEnabled) {
                    Button(
                        onClick = onAction,
                        shape = RoundedCornerShape(NethrSpace.radiusSm),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NethrColors.AccentBtn,
                            contentColor = Color.White
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(actionLabel, fontWeight = FontWeight.SemiBold)
                    }
                } else {
                    OutlinedButton(
                        onClick = onAction,
                        shape = RoundedCornerShape(NethrSpace.radiusSm),
                        border = BorderStroke(1.dp, NethrColors.BorderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(actionLabel, color = NethrColors.TextSecondary)
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionSubRow(
    icon: ImageVector,
    label: String,
    subtitle: String,
    granted: Boolean,
    actionLabel: String,
    onAction: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(NethrSpace.radiusSm),
        color = NethrColors.Surface1,
        border = BorderStroke(1.dp, NethrColors.BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = NethrSpace.md, vertical = NethrSpace.sm),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(NethrSpace.sm)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (granted) NethrColors.SuccessEmerald else NethrColors.WarningAmber,
                    modifier = Modifier.size(18.dp)
                )
                Column {
                    Text(label, style = MaterialTheme.typography.labelLarge, color = NethrColors.TextPrimary)
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = NethrColors.TextSecondary)
                }
            }
            Spacer(Modifier.width(NethrSpace.sm))
            if (granted) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Granted",
                    tint = NethrColors.SuccessEmerald,
                    modifier = Modifier.size(20.dp)
                )
            } else {
                Button(
                    onClick = onAction,
                    shape = RoundedCornerShape(NethrSpace.radiusSm),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NethrColors.AccentBtn,
                        contentColor = Color.White
                    ),
                    modifier = Modifier.height(34.dp)
                ) {
                    Text(actionLabel, style = MaterialTheme.typography.labelLarge, color = Color.White)
                }
            }
        }
    }
}
