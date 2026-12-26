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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.LaptopMac
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.QrCodeScanner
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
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
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(NethrColors.AccentViolet, NethrColors.AccentMagenta)
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Computer,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column {
                    Text(
                        text = "NethrLink",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = "Cursor & Keyboard Portal",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val pillColor = when {
                    connected -> NethrColors.SuccessEmerald
                    reconnecting -> NethrColors.WarningAmber
                    else -> NethrColors.TextMuted
                }
                val pillLabel = when {
                    connected -> "Linked"
                    reconnecting -> "Reconnecting"
                    else -> "Standby"
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = pillColor.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, pillColor.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(pillColor)
                        )
                        Text(
                            text = pillLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = pillColor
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
        connectionState.connected -> NethrColors.SuccessEmerald.copy(alpha = 0.7f)
        isErrorStatus -> NethrColors.ErrorCrimson.copy(alpha = 0.65f)
        else -> NethrColors.BorderSubtle
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = NethrColors.Surface1,
        border = BorderStroke(1.2.dp, borderColor),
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
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, NethrColors.ErrorCrimson.copy(alpha = 0.6f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = NethrColors.ErrorCrimson),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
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
            shape = RoundedCornerShape(14.dp),
            color = NethrColors.Surface1,
            border = BorderStroke(1.dp, NethrColors.SuccessEmerald.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = NethrColors.SuccessEmerald,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text("All permissions active", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Pointer overlay and touch/keyboard control are ready.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
        return
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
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
                Text("Finish Setup to Enable Input", style = MaterialTheme.typography.titleMedium)
            }
            PermissionRow(
                icon = Icons.Default.Layers,
                title = "Cursor Pointer Overlay",
                subtitle = "Shows the cursor arrow across apps.",
                granted = hasOverlayPermission,
                actionLabel = "Grant",
                onAction = onRequestOverlay
            )
            PermissionRow(
                icon = Icons.Default.AccessibilityNew,
                title = "Touch & Keyboard Service",
                subtitle = "Enable NethrLink Input Portal in Accessibility.",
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
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = NethrColors.AccentViolet),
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
        shape = RoundedCornerShape(16.dp),
        color = NethrColors.Surface1,
        border = BorderStroke(1.dp, NethrColors.BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Connect via USB (ADB)", style = MaterialTheme.typography.titleMedium)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Default.Usb, contentDescription = null, tint = NethrColors.SuccessEmerald, modifier = Modifier.size(18.dp))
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
        shape = RoundedCornerShape(16.dp),
        color = NethrColors.Surface1,
        border = BorderStroke(1.dp, NethrColors.BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Folder, contentDescription = null, tint = NethrColors.AccentMagenta)
                Text("File Sharing", style = MaterialTheme.typography.titleMedium)
            }
            Text(
                text = "Received files save to Downloads/NethrLink. You can also share directly from any app via Share -> NethrLink.",
                style = MaterialTheme.typography.bodySmall,
                color = NethrColors.TextSecondary
            )
            OutlinedButton(
                onClick = onSendFiles,
                enabled = connected,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, if (connected) NethrColors.AccentViolet else NethrColors.BorderSubtle),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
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
        shape = RoundedCornerShape(16.dp),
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
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(NethrColors.AccentViolet.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.QrCode2, contentDescription = null, tint = NethrColors.AccentMagenta)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Need NethrLink on another PC?", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Show the GitHub Releases QR code for Windows & Linux installers.",
                    style = MaterialTheme.typography.bodySmall,
                    color = NethrColors.TextSecondary
                )
            }
        }
    }
}
