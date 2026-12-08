package com.nethrlink.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    onRequestOverlay: () -> Unit,
    onRequestAccessibility: () -> Unit,
    onScanQr: () -> Unit,
    onConnectWifi: (ip: String, port: Int, pin: String) -> Unit,
    onDisconnect: () -> Unit,
    onSendFiles: () -> Unit = {}
) {
    var manualIp by remember { mutableStateOf("") }
    var manualPort by remember { mutableStateOf("55123") }
    var manualPin by remember { mutableStateOf("") }

    Scaffold(containerColor = NethrColors.ObsidianBg) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "NethrLink",
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        color = NethrColors.TextPrimary
                    )
                    Text(
                        text = "Cross-Device Cursor & Keyboard Portal",
                        fontSize = 13.sp,
                        color = NethrColors.TextMuted
                    )
                }
                Text(
                    text = if (connectionState.connected) "ACTIVE" else "READY",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = if (connectionState.connected) NethrColors.ActiveEmerald else NethrColors.PortalMagenta
                )
            }

            // Link Status Card
            Card(
                colors = CardDefaults.cardColors(containerColor = NethrColors.ObsidianSurface),
                border = BorderStroke(
                    1.5.dp,
                    if (connectionState.connected) NethrColors.ActiveEmerald else NethrColors.ObsidianBorder
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (connectionState.transportLabel.contains("USB")) Icons.Default.Usb else Icons.Default.Wifi,
                            contentDescription = null,
                            tint = if (connectionState.connected) NethrColors.ActiveEmerald else NethrColors.PortalMagenta
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = connectionState.transportLabel,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 17.sp,
                            color = NethrColors.TextPrimary
                        )
                    }
                    val isErrorStatus = !connectionState.connected && (
                        connectionState.statusMessage.contains("failed", ignoreCase = true) ||
                            connectionState.statusMessage.contains("timed out", ignoreCase = true) ||
                            connectionState.statusMessage.contains("refused", ignoreCase = true) ||
                            connectionState.statusMessage.contains("Invalid", ignoreCase = true)
                        )
                    Text(
                        text = connectionState.statusMessage,
                        fontSize = 13.sp,
                        color = if (isErrorStatus) NethrColors.WarningCrimson else NethrColors.TextMuted
                    )
                    if (connectionState.connected) {
                        Button(
                            onClick = onDisconnect,
                            colors = ButtonDefaults.buttonColors(containerColor = NethrColors.WarningCrimson),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.LinkOff, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Disconnect")
                        }
                    }
                }
            }

            // 3-Step Guided Setup
            Card(
                colors = CardDefaults.cardColors(containerColor = NethrColors.ObsidianSurface),
                border = BorderStroke(1.dp, NethrColors.ObsidianBorder),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "3-Step Portal Setup",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp,
                        color = NethrColors.TextPrimary
                    )
                    SetupStepRow(
                        step = "1. Cursor Overlay Permission",
                        description = "Shows the glowing Nether Portal pointer on screen.",
                        done = hasOverlayPermission,
                        actionLabel = "Grant",
                        onAction = onRequestOverlay
                    )
                    SetupStepRow(
                        step = "2. Accessibility Input Service",
                        description = "Lets NethrLink perform clicks, drags, scroll, and typing.",
                        done = hasAccessibilityPermission,
                        actionLabel = "Enable",
                        onAction = onRequestAccessibility
                    )
                    SetupStepRow(
                        step = "3. Connect USB or Wi-Fi",
                        description = "Plug USB cable (USB Debugging ON) or pair via Wi-Fi below.",
                        done = connectionState.connected,
                        actionLabel = "Scan QR",
                        onAction = onScanQr
                    )
                }
            }

            // Wi-Fi Pairing & LAN Discovery
            Card(
                colors = CardDefaults.cardColors(containerColor = NethrColors.ObsidianSurface),
                border = BorderStroke(1.dp, NethrColors.ObsidianBorder),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Wi-Fi Pairing",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp,
                        color = NethrColors.TextPrimary
                    )
                    Button(
                        onClick = onScanQr,
                        colors = ButtonDefaults.buttonColors(containerColor = NethrColors.PortalViolet),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.QrCodeScanner, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Scan Desktop QR Code")
                    }

                    if (discoveredHosts.isNotEmpty()) {
                        Text("Discovered PCs on LAN", fontSize = 12.sp, color = NethrColors.TextMuted)
                        discoveredHosts.forEach { h ->
                            OutlinedButton(
                                onClick = {
                                    manualIp = h.ip
                                    manualPort = h.tcpPort.toString()
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("${h.hostName} (${h.ip}:${h.tcpPort})", fontFamily = FontFamily.Monospace)
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = manualIp,
                            onValueChange = { manualIp = it },
                            label = { Text("Desktop IP Address") },
                            singleLine = true,
                            modifier = Modifier.weight(0.68f)
                        )
                        OutlinedTextField(
                            value = manualPort,
                            onValueChange = { v ->
                                val digits = v.filter { it.isDigit() }.take(5)
                                manualPort = digits
                            },
                            label = { Text("Port") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(0.32f)
                        )
                    }
                    OutlinedTextField(
                        value = manualPin,
                        onValueChange = { if (it.length <= 6) manualPin = it },
                        label = { Text("6-Digit PIN") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                    val resolvedPort = manualPort.trim().toIntOrNull()?.takeIf { it in 1..65535 }
                        ?: discoveredHosts.firstOrNull { it.ip == manualIp.trim() }?.tcpPort
                        ?: 55123
                    Button(
                        onClick = { onConnectWifi(manualIp.trim(), resolvedPort, manualPin.trim()) },
                        enabled = manualIp.isNotBlank() && manualPin.length == 6,
                        colors = ButtonDefaults.buttonColors(containerColor = NethrColors.ActiveEmerald),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Connect with PIN", color = NethrColors.ObsidianBg, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Cross-Device File Transfer Card
            Card(
                colors = CardDefaults.cardColors(containerColor = NethrColors.ObsidianSurface),
                border = BorderStroke(1.dp, NethrColors.ObsidianBorder),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Folder, contentDescription = null, tint = NethrColors.PortalMagenta)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Cross-Device File Transfer",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 16.sp,
                            color = NethrColors.TextPrimary
                        )
                    }
                    Text(
                        text = "Incoming files are saved to Downloads/NethrLink/. You can also use Android Share -> NethrLink from any app.",
                        fontSize = 12.sp,
                        color = NethrColors.TextMuted
                    )
                    Button(
                        onClick = onSendFiles,
                        enabled = connectionState.connected,
                        colors = ButtonDefaults.buttonColors(containerColor = NethrColors.PortalViolet),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.UploadFile, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Send Files to PC")
                    }
                    if (transfers.isNotEmpty()) {
                        transfers.take(6).forEach { tx ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(NethrColors.ObsidianBg, RoundedCornerShape(8.dp))
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                val arrow = if (tx.direction == TransferDirection.OUTGOING) "->" else "<-"
                                Text(
                                    text = "$arrow ${tx.fileName}",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = NethrColors.TextPrimary
                                )
                                if (!tx.completed && !tx.failed && tx.totalBytes > 0L) {
                                    val progress = (tx.bytesTransferred.toFloat() / tx.totalBytes.toFloat()).coerceIn(0f, 1f)
                                    LinearProgressIndicator(
                                        progress = { progress },
                                        modifier = Modifier.fillMaxWidth(),
                                        color = NethrColors.ActiveEmerald
                                    )
                                }
                                Text(
                                    text = tx.message,
                                    fontSize = 11.sp,
                                    color = when {
                                        tx.completed -> NethrColors.ActiveEmerald
                                        tx.failed -> NethrColors.WarningCrimson
                                        else -> NethrColors.TextMuted
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SetupStepRow(
    step: String,
    description: String,
    done: Boolean,
    actionLabel: String,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(NethrColors.ObsidianBg, RoundedCornerShape(10.dp))
            .padding(12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(step, fontWeight = FontWeight.Medium, fontSize = 14.sp, color = NethrColors.TextPrimary)
            Text(description, fontSize = 12.sp, color = NethrColors.TextMuted)
        }
        Spacer(Modifier.width(8.dp))
        if (done) {
            Icon(Icons.Default.CheckCircle, contentDescription = "Done", tint = NethrColors.ActiveEmerald)
        } else {
            OutlinedButton(onClick = onAction, modifier = Modifier.height(36.dp)) {
                Text(actionLabel, fontSize = 12.sp)
            }
        }
    }
}
