package com.nethrlink.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nethrlink.app.net.ConnectionUiState
import com.nethrlink.app.net.FileTransferProgress
import com.nethrlink.app.net.TransferDirection

@Composable
fun MainScreen(
    connectionState: ConnectionUiState,
    transfers: List<FileTransferProgress> = emptyList(),
    hasOverlayPermission: Boolean,
    hasAccessibilityPermission: Boolean,
    accessibilityEnabledInSettings: Boolean = false,
    showRestrictedSettingsHint: Boolean = true,
    onRequestOverlay: () -> Unit,
    onRequestAccessibility: () -> Unit,
    onOpenAppInfo: () -> Unit = {},
    onDisconnect: () -> Unit,
    onSendFiles: () -> Unit = {},
    onOpenOnboarding: () -> Unit = {}
) {
    var showDesktopQrDialog by remember { mutableStateOf(false) }

    if (showDesktopQrDialog) {
        DesktopDownloadQrDialog(onDismiss = { showDesktopQrDialog = false })
    }

    Scaffold(
        containerColor = NethrColors.CanvasBg,
        contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout),
        topBar = {
            NethrTopBar(
                connected = connectionState.connected,
                reconnecting = connectionState.transportLabel.contains("Reconnect", ignoreCase = true),
                onShowDesktopQr = { showDesktopQrDialog = true },
                onOpenOnboarding = onOpenOnboarding
            )
        }
    ) { padding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            val isWide = maxWidth >= 680.dp
            if (isWide) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        ConnectionHeroCard(
                            connectionState = connectionState,
                            onDisconnect = onDisconnect
                        )
                        PermissionsReadinessCard(
                            hasOverlayPermission = hasOverlayPermission,
                            hasAccessibilityPermission = hasAccessibilityPermission,
                            accessibilityEnabledInSettings = accessibilityEnabledInSettings,
                            showRestrictedSettingsHint = showRestrictedSettingsHint,
                            onRequestOverlay = onRequestOverlay,
                            onRequestAccessibility = onRequestAccessibility,
                            onOpenAppInfo = onOpenAppInfo
                        )
                        FileTransferCard(
                            connected = connectionState.connected,
                            transfers = transfers,
                            onSendFiles = onSendFiles
                        )
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        UsbSetupCard()
                        GetDesktopBannerCard(onOpenQr = { showDesktopQrDialog = true })
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    ConnectionHeroCard(
                        connectionState = connectionState,
                        onDisconnect = onDisconnect
                    )
                    PermissionsReadinessCard(
                        hasOverlayPermission = hasOverlayPermission,
                        hasAccessibilityPermission = hasAccessibilityPermission,
                        accessibilityEnabledInSettings = accessibilityEnabledInSettings,
                        showRestrictedSettingsHint = showRestrictedSettingsHint,
                        onRequestOverlay = onRequestOverlay,
                        onRequestAccessibility = onRequestAccessibility,
                        onOpenAppInfo = onOpenAppInfo
                    )
                    UsbSetupCard()
                    FileTransferCard(
                        connected = connectionState.connected,
                        transfers = transfers,
                        onSendFiles = onSendFiles
                    )
                    GetDesktopBannerCard(onOpenQr = { showDesktopQrDialog = true })
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
    }
}

@Composable
private fun NethrTopBar(
    connected: Boolean,
    reconnecting: Boolean,
    onShowDesktopQr: () -> Unit,
    onOpenOnboarding: () -> Unit
) {
    Surface(
        color = NethrColors.Surface1,
        border = BorderStroke(1.dp, NethrColors.BorderSubtle)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(
                    WindowInsets.systemBars.union(WindowInsets.displayCutout)
                        .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                )
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = NethrColors.Surface2,
                    border = BorderStroke(1.dp, NethrColors.BorderSubtle),
                    modifier = Modifier.size(36.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Computer,
                            contentDescription = null,
                            tint = NethrColors.TextPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Column {
                    Text(
                        text = "NethrLink",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = "Wired USB Input Bridge",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val statusColor = when {
                    connected -> NethrColors.SuccessEmerald
                    reconnecting -> NethrColors.WarningAmber
                    else -> NethrColors.TextMuted
                }
                val statusLabel = when {
                    connected -> "Connected"
                    reconnecting -> "Syncing"
                    else -> "Standby"
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = NethrColors.Surface2,
                    border = BorderStroke(1.dp, NethrColors.BorderSubtle)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(statusColor)
                        )
                        Text(
                            text = statusLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = NethrColors.TextSecondary
                        )
                    }
                }

                IconButton(onClick = onShowDesktopQr) {
                    Icon(
                        imageVector = Icons.Default.QrCode2,
                        contentDescription = "Get Desktop App QR",
                        tint = NethrColors.TextSecondary
                    )
                }
                IconButton(onClick = onOpenOnboarding) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.HelpOutline,
                        contentDescription = "Setup Guide",
                        tint = NethrColors.TextSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun ConnectionHeroCard(
    connectionState: ConnectionUiState,
    onDisconnect: () -> Unit
) {
    val isErrorStatus = !connectionState.connected && (
        connectionState.statusMessage.contains("failed", ignoreCase = true) ||
            connectionState.statusMessage.contains("lost", ignoreCase = true)
        )

    val borderColor = when {
        connectionState.connected -> NethrColors.BorderActive
        isErrorStatus -> NethrColors.ErrorCrimson.copy(alpha = 0.6f)
        else -> NethrColors.BorderSubtle
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = NethrColors.Surface1,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    val iconTint = when {
                        connectionState.connected -> NethrColors.SuccessEmerald
                        else -> NethrColors.TextSecondary
                    }
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(NethrColors.Surface2),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Usb,
                            contentDescription = null,
                            tint = iconTint
                        )
                    }
                    Column {
                        Text(
                            text = when {
                                connectionState.connected && connectionState.peerName.isNotBlank() ->
                                    "Connected to ${connectionState.peerName}"
                                connectionState.connected -> connectionState.transportLabel
                                else -> "Ready for USB Connection"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (connectionState.connected) connectionState.transportLabel else "Plug in via USB with Debugging enabled",
                            style = MaterialTheme.typography.bodySmall,
                            color = NethrColors.TextSecondary
                        )
                    }
                }
            }

            Text(
                text = connectionState.statusMessage,
                style = MaterialTheme.typography.bodyMedium,
                color = when {
                    isErrorStatus -> NethrColors.ErrorCrimson
                    connectionState.connected -> NethrColors.SuccessEmerald
                    else -> NethrColors.TextSecondary
                }
            )

            if (connectionState.connected) {
            OutlinedButton(
                onClick = onDisconnect,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, NethrColors.BorderActive),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = NethrColors.ErrorCrimson),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp)
            ) {
                    Icon(Icons.Default.LinkOff, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Disconnect", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun PermissionsReadinessCard(
    hasOverlayPermission: Boolean,
    hasAccessibilityPermission: Boolean,
    accessibilityEnabledInSettings: Boolean,
    showRestrictedSettingsHint: Boolean,
    onRequestOverlay: () -> Unit,
    onRequestAccessibility: () -> Unit,
    onOpenAppInfo: () -> Unit
) {
    val allReady = hasOverlayPermission && hasAccessibilityPermission
    if (allReady) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = NethrColors.Surface1,
            border = BorderStroke(1.dp, NethrColors.BorderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = NethrColors.SuccessEmerald,
                    modifier = Modifier.size(18.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text("Permissions Active", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Pointer overlay and Accessibility input injection are ready.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
        return
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = NethrColors.Surface1,
        border = BorderStroke(1.dp, NethrColors.WarningAmber.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.WarningAmber, contentDescription = null, tint = NethrColors.WarningAmber)
                Text("Permissions Required", style = MaterialTheme.typography.titleMedium)
            }
            PermissionRow(
                icon = Icons.Default.Layers,
                title = "Cursor Pointer Overlay",
                subtitle = "Draws the desktop pointer across apps.",
                granted = hasOverlayPermission,
                actionLabel = "Grant",
                onAction = onRequestOverlay
            )
            PermissionRow(
                icon = Icons.Default.AccessibilityNew,
                title = "Input Control Service",
                subtitle = "Enable NethrLink Input Service in Accessibility.",
                granted = hasAccessibilityPermission,
                actionLabel = "Enable",
                onAction = onRequestAccessibility
            )
            if (!hasAccessibilityPermission) {
                AccessibilityRestrictedGuide(
                    accessibilityEnabledInSettings = accessibilityEnabledInSettings,
                    showRestrictedSettingsHint = showRestrictedSettingsHint,
                    onOpenAppInfo = onOpenAppInfo
                )
            }
        }
    }
}

@Composable
private fun PermissionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    granted: Boolean,
    actionLabel: String,
    onAction: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = NethrColors.Surface2,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = if (granted) NethrColors.SuccessEmerald else NethrColors.WarningAmber,
                    modifier = Modifier.size(20.dp)
                )
                Column {
                    Text(title, style = MaterialTheme.typography.labelLarge, color = NethrColors.TextPrimary)
                    Text(subtitle, style = MaterialTheme.typography.bodySmall)
                }
            }
            Spacer(Modifier.width(8.dp))
            if (granted) {
                Icon(Icons.Default.CheckCircle, contentDescription = "Ready", tint = NethrColors.SuccessEmerald)
            } else {
                Button(
                    onClick = onAction,
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = NethrColors.AccentPrimary),
                    modifier = Modifier.height(36.dp)
                ) {
                    Text(actionLabel, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun UsbSetupCard() {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = NethrColors.Surface1,
        border = BorderStroke(1.dp, NethrColors.BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("USB (ADB) Connection", style = MaterialTheme.typography.titleMedium)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Default.Usb, contentDescription = null, tint = NethrColors.TextSecondary, modifier = Modifier.size(18.dp))
                Text(
                    "Enable USB Debugging in Developer Options, plug in your USB cable, accept the prompt, and click Connect on NethrLink Desktop.",
                    style = MaterialTheme.typography.bodySmall,
                    color = NethrColors.TextSecondary
                )
            }
        }
    }
}

@Composable
private fun FileTransferCard(
    connected: Boolean,
    transfers: List<FileTransferProgress>,
    onSendFiles: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = NethrColors.Surface1,
        border = BorderStroke(1.dp, NethrColors.BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Folder, contentDescription = null, tint = NethrColors.TextSecondary, modifier = Modifier.size(18.dp))
                Text("File Sharing", style = MaterialTheme.typography.titleMedium)
            }
            Text(
                text = "Received files save to Downloads/NethrLink. Share from any app via Android Share -> NethrLink.",
                style = MaterialTheme.typography.bodySmall,
                color = NethrColors.TextSecondary
            )
            OutlinedButton(
                onClick = onSendFiles,
                enabled = connected,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, if (connected) NethrColors.AccentPrimary else NethrColors.BorderSubtle),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp)
            ) {
                Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Send Files to PC", fontWeight = FontWeight.SemiBold)
            }
            if (transfers.isNotEmpty()) {
                transfers.take(6).forEach { tx ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = NethrColors.Surface2,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            val arrow = if (tx.direction == TransferDirection.OUTGOING) "Sent" else "Received"
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = tx.fileName,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = NethrColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = arrow,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = NethrColors.TextMuted
                                )
                            }
                            if (!tx.completed && !tx.failed && tx.totalBytes > 0L) {
                                val progress = (tx.bytesTransferred.toFloat() / tx.totalBytes.toFloat()).coerceIn(0f, 1f)
                                LinearProgressIndicator(
                                    progress = { progress },
                                    modifier = Modifier.fillMaxWidth(),
                                    color = NethrColors.SuccessEmerald,
                                    trackColor = NethrColors.Surface3
                                )
                            }
                            Text(
                                text = tx.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = when {
                                    tx.completed -> NethrColors.SuccessEmerald
                                    tx.failed -> NethrColors.ErrorCrimson
                                    else -> NethrColors.TextSecondary
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GetDesktopBannerCard(onOpenQr: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = NethrColors.Surface1,
        border = BorderStroke(1.dp, NethrColors.BorderSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenQr)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = NethrColors.Surface2,
                border = BorderStroke(1.dp, NethrColors.BorderSubtle),
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.QrCode2, contentDescription = null, tint = NethrColors.TextSecondary, modifier = Modifier.size(20.dp))
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Get NethrLink Desktop", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Open the GitHub Releases QR code for Windows and Linux installers.",
                    style = MaterialTheme.typography.bodySmall,
                    color = NethrColors.TextSecondary
                )
            }
        }
    }
}
