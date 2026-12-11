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
import androidx.compose.material.icons.filled.Wifi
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
import com.nethrlink.app.net.DiscoveredHost
import com.nethrlink.app.net.FileTransferProgress
import com.nethrlink.app.net.TransferDirection

@Composable
fun MainScreen(
    connectionState: ConnectionUiState,
    discoveredHosts: List<DiscoveredHost>,
    transfers: List<FileTransferProgress> = emptyList(),
    hasOverlayPermission: Boolean,
    hasAccessibilityPermission: Boolean,
    accessibilityEnabledInSettings: Boolean = false,
    showRestrictedSettingsHint: Boolean = true,
    onRequestOverlay: () -> Unit,
    onRequestAccessibility: () -> Unit,
    onOpenAppInfo: () -> Unit = {},
    onScanQr: () -> Unit,
    onConnectWifi: (ip: String, port: Int, pin: String) -> Unit,
    onDisconnect: () -> Unit,
    onSendFiles: () -> Unit = {},
    onOpenOnboarding: () -> Unit = {}
) {
    var manualIp by remember { mutableStateOf("") }
    var manualPort by remember { mutableStateOf("55123") }
    var manualPin by remember { mutableStateOf("") }
    var showManualEntry by remember { mutableStateOf(false) }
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
                            onScanQr = onScanQr,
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
                        ConnectPcCard(
                            discoveredHosts = discoveredHosts,
                            manualIp = manualIp,
                            onManualIpChange = { manualIp = it },
                            manualPort = manualPort,
                            onManualPortChange = { manualPort = it },
                            manualPin = manualPin,
                            onManualPinChange = { manualPin = it },
                            showManualEntry = showManualEntry,
                            onToggleManualEntry = { showManualEntry = !showManualEntry },
                            onScanQr = onScanQr,
                            onConnectWifi = onConnectWifi
                        )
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
                        onScanQr = onScanQr,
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
                    ConnectPcCard(
                        discoveredHosts = discoveredHosts,
                        manualIp = manualIp,
                        onManualIpChange = { manualIp = it },
                        manualPort = manualPort,
                        onManualPortChange = { manualPort = it },
                        manualPin = manualPin,
                        onManualPinChange = { manualPin = it },
                        showManualEntry = showManualEntry,
                        onToggleManualEntry = { showManualEntry = !showManualEntry },
                        onScanQr = onScanQr,
                        onConnectWifi = onConnectWifi
                    )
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
    onScanQr: () -> Unit,
    onDisconnect: () -> Unit
) {
    val isReconnecting = !connectionState.connected &&
        connectionState.transportLabel.contains("Reconnect", ignoreCase = true)
    val isErrorStatus = !connectionState.connected && !isReconnecting && (
        connectionState.statusMessage.contains("failed", ignoreCase = true) ||
            connectionState.statusMessage.contains("timed out", ignoreCase = true) ||
            connectionState.statusMessage.contains("refused", ignoreCase = true) ||
            connectionState.statusMessage.contains("Invalid", ignoreCase = true) ||
            connectionState.statusMessage.contains("lost", ignoreCase = true)
        )

    val borderColor = when {
        connectionState.connected -> NethrColors.SuccessEmerald.copy(alpha = 0.7f)
        isReconnecting -> NethrColors.WarningAmber.copy(alpha = 0.65f)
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
                    val isUsb = connectionState.transportLabel.contains("USB", ignoreCase = true)
                    val iconTint = when {
                        connectionState.connected -> NethrColors.SuccessEmerald
                        isReconnecting -> NethrColors.WarningAmber
                        else -> NethrColors.AccentMagenta
                    }
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(iconTint.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isUsb) Icons.Default.Usb else Icons.Default.Wifi,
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
                                isReconnecting -> "Reconnecting Wi-Fi..."
                                else -> "Ready to Connect"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (connectionState.connected) connectionState.transportLabel else "Pair via Wi-Fi QR or plug in USB",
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
                    isReconnecting -> NethrColors.WarningAmber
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
            } else {
                Button(
                    onClick = onScanQr,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = NethrColors.AccentViolet),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                ) {
                    Icon(Icons.Default.QrCodeScanner, contentDescription = null, modifier = Modifier.size(19.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Scan Desktop Pairing QR", fontWeight = FontWeight.SemiBold)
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
private fun ConnectPcCard(
    discoveredHosts: List<DiscoveredHost>,
    manualIp: String,
    onManualIpChange: (String) -> Unit,
    manualPort: String,
    onManualPortChange: (String) -> Unit,
    manualPin: String,
    onManualPinChange: (String) -> Unit,
    showManualEntry: Boolean,
    onToggleManualEntry: () -> Unit,
    onScanQr: () -> Unit,
    onConnectWifi: (ip: String, port: Int, pin: String) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = NethrColors.Surface1,
        border = BorderStroke(1.dp, NethrColors.BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Connect via Wi-Fi or USB", style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = onToggleManualEntry) {
                    Text(
                        text = if (showManualEntry) "Hide PIN form" else "Enter PIN manually",
                        color = NethrColors.AccentMagenta
                    )
                    Icon(
                        imageVector = if (showManualEntry) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = null,
                        tint = NethrColors.AccentMagenta,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (discoveredHosts.isNotEmpty()) {
                Text(
                    text = "PCs Found on Your Wi-Fi",
                    style = MaterialTheme.typography.bodySmall,
                    color = NethrColors.TextSecondary
                )
                discoveredHosts.forEach { host ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = NethrColors.Surface2,
                        border = BorderStroke(
                            1.dp,
                            if (manualIp.trim() == host.ip) NethrColors.AccentViolet else NethrColors.BorderSubtle
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onManualIpChange(host.ip)
                                onManualPortChange(host.tcpPort.toString())
                                if (!showManualEntry) onToggleManualEntry()
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Default.LaptopMac, contentDescription = null, tint = NethrColors.SuccessEmerald)
                                Column {
                                    Text(host.hostName, style = MaterialTheme.typography.labelLarge, color = NethrColors.TextPrimary)
                                    Text(
                                        "${host.ip}:${host.tcpPort}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = NethrColors.TextSecondary
                                    )
                                }
                            }
                            Text(
                                "Select",
                                style = MaterialTheme.typography.labelLarge,
                                color = NethrColors.AccentMagenta
                            )
                        }
                    }
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = NethrColors.Surface2,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Default.Wifi, contentDescription = null, tint = NethrColors.TextMuted)
                        Text(
                            "Open NethrLink Desktop on the same Wi-Fi network and click Pair Wi-Fi to display a QR code & PIN.",
                            style = MaterialTheme.typography.bodySmall,
                            color = NethrColors.TextSecondary
                        )
                    }
                }
            }

            AnimatedVisibility(visible = showManualEntry) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val tfColors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = NethrColors.AccentViolet,
                        unfocusedBorderColor = NethrColors.BorderSubtle,
                        focusedContainerColor = NethrColors.Surface2,
                        unfocusedContainerColor = NethrColors.Surface2
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = manualIp,
                            onValueChange = onManualIpChange,
                            label = { Text("Desktop IP") },
                            singleLine = true,
                            colors = tfColors,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(0.68f)
                        )
                        OutlinedTextField(
                            value = manualPort,
                            onValueChange = { v ->
                                onManualPortChange(v.filter { it.isDigit() }.take(5))
                            },
                            label = { Text("Port") },
                            singleLine = true,
                            colors = tfColors,
                            shape = RoundedCornerShape(10.dp),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(0.32f)
                        )
                    }
                    OutlinedTextField(
                        value = manualPin,
                        onValueChange = { v ->
                            onManualPinChange(v.filter { it.isDigit() }.take(6))
                        },
                        label = { Text("6-Digit Pairing PIN") },
                        singleLine = true,
                        colors = tfColors,
                        shape = RoundedCornerShape(10.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                    val resolvedPort = manualPort.trim().toIntOrNull()?.takeIf { it in 1..65535 }
                        ?: discoveredHosts.firstOrNull { it.ip == manualIp.trim() }?.tcpPort
                        ?: 55123
                    Button(
                        onClick = { onConnectWifi(manualIp.trim(), resolvedPort, manualPin.trim()) },
                        enabled = manualIp.isNotBlank() && manualPin.length == 6,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NethrColors.SuccessEmerald,
                            contentColor = NethrColors.CanvasBg
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                    ) {
                        Text("Connect with PIN", fontWeight = FontWeight.Bold)
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = NethrColors.CanvasBg,
                border = BorderStroke(1.dp, NethrColors.BorderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Default.Usb, contentDescription = null, tint = NethrColors.SuccessEmerald, modifier = Modifier.size(18.dp))
                    Text(
                        "USB mode: Enable USB Debugging, plug in your cable, and click Connect on NethrLink Desktop.",
                        style = MaterialTheme.typography.bodySmall,
                        color = NethrColors.TextSecondary
                    )
                }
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
