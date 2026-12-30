package com.nethrlink.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Monitor
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nethrlink.app.accessibility.AdbInputBridge
import com.nethrlink.app.net.ConnectionUiState
import com.nethrlink.app.net.FileTransferProgress
import com.nethrlink.app.net.TransferDirection
import com.nethrlink.app.overlay.CursorOverlayController
import com.nethrlink.app.overlay.DisplayBoundsHelper
import com.nethrlink.app.overlay.OverlayHostPolicy
import kotlin.math.roundToInt

enum class NethrPage(
    val title: String,
    val shortLabel: String,
    val icon: ImageVector,
    val inCompactBottomBar: Boolean
) {
    BRIDGE("Bridge", "Bridge", Icons.Default.Usb, true),
    DISPLAYS("Displays", "Displays", Icons.Default.Devices, true),
    INPUT("Input & Gestures", "Input", Icons.Default.TouchApp, true),
    TRANSFERS("Transfers & Logs", "Transfers", Icons.Default.Folder, true),
    SETTINGS("Settings", "Settings", Icons.Default.Settings, true),
    ABOUT("About & Help", "About", Icons.Default.Info, false),
    PRIVACY("Privacy Policy", "Privacy", Icons.Default.PrivacyTip, false)
}

@Composable
internal fun NethrCard(
    modifier: Modifier = Modifier,
    borderColor: Color = NethrColors.BorderSubtle,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = NethrColors.Surface1,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content
        )
    }
}

@Composable
internal fun BridgePageContent(
    connectionState: ConnectionUiState,
    hasOverlayPermission: Boolean,
    hasAccessibilityPermission: Boolean,
    accessibilityEnabledInSettings: Boolean,
    showRestrictedSettingsHint: Boolean,
    isTwoPane: Boolean,
    isTallTablet: Boolean,
    onRequestOverlay: () -> Unit,
    onRequestAccessibility: () -> Unit,
    onOpenAppInfo: () -> Unit,
    onDisconnect: () -> Unit,
    onOpenQr: () -> Unit,
    onNavigate: (NethrPage) -> Unit
) {
    val adbBridgeActive = remember(connectionState.connected) { AdbInputBridge.isBridgeActiveCached() }

    if (isTwoPane) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                ConnectionHeroCard(connectionState = connectionState, onDisconnect = onDisconnect)
                PermissionsReadinessCard(
                    hasOverlayPermission = hasOverlayPermission,
                    hasAccessibilityPermission = hasAccessibilityPermission,
                    accessibilityEnabledInSettings = accessibilityEnabledInSettings,
                    showRestrictedSettingsHint = showRestrictedSettingsHint,
                    onRequestOverlay = onRequestOverlay,
                    onRequestAccessibility = onRequestAccessibility,
                    onOpenAppInfo = onOpenAppInfo
                )
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                DaemonReadinessCard(
                    connected = connectionState.connected,
                    adbBridgeActive = adbBridgeActive,
                    hasOverlay = hasOverlayPermission,
                    hasAccessibility = hasAccessibilityPermission,
                    onOpenDiagnostics = { onNavigate(NethrPage.TRANSFERS) }
                )
                UsbSetupCard()
                GetDesktopBannerCard(onOpenQr = onOpenQr)
            }
        }
        return
    }

    if (isTallTablet) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                ConnectionHeroCard(connectionState = connectionState, onDisconnect = onDisconnect)
                PermissionsReadinessCard(
                    hasOverlayPermission = hasOverlayPermission,
                    hasAccessibilityPermission = hasAccessibilityPermission,
                    accessibilityEnabledInSettings = accessibilityEnabledInSettings,
                    showRestrictedSettingsHint = showRestrictedSettingsHint,
                    onRequestOverlay = onRequestOverlay,
                    onRequestAccessibility = onRequestAccessibility,
                    onOpenAppInfo = onOpenAppInfo
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        DaemonReadinessCard(
                            connected = connectionState.connected,
                            adbBridgeActive = adbBridgeActive,
                            hasOverlay = hasOverlayPermission,
                            hasAccessibility = hasAccessibilityPermission,
                            onOpenDiagnostics = { onNavigate(NethrPage.TRANSFERS) },
                            modifier = Modifier.fillMaxHeight()
                        )
                    }
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        UsbSetupCard(modifier = Modifier.fillMaxHeight())
                    }
                }
            }
            GetDesktopBannerCard(onOpenQr = onOpenQr)
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        ConnectionHeroCard(connectionState = connectionState, onDisconnect = onDisconnect)
        PermissionsReadinessCard(
            hasOverlayPermission = hasOverlayPermission,
            hasAccessibilityPermission = hasAccessibilityPermission,
            accessibilityEnabledInSettings = accessibilityEnabledInSettings,
            showRestrictedSettingsHint = showRestrictedSettingsHint,
            onRequestOverlay = onRequestOverlay,
            onRequestAccessibility = onRequestAccessibility,
            onOpenAppInfo = onOpenAppInfo
        )
        DaemonReadinessCard(
            connected = connectionState.connected,
            adbBridgeActive = adbBridgeActive,
            hasOverlay = hasOverlayPermission,
            hasAccessibility = hasAccessibilityPermission,
            onOpenDiagnostics = { onNavigate(NethrPage.TRANSFERS) }
        )
        UsbSetupCard()
        GetDesktopBannerCard(onOpenQr = onOpenQr)
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
internal fun DisplaysPageContent(
    connectionState: ConnectionUiState,
    hasOverlayPermission: Boolean,
    hasAccessibilityPermission: Boolean,
    overlayFallbackPolicy: OverlayHostPolicy.OverlayFallbackPolicy,
    isTwoPane: Boolean,
    isTallTablet: Boolean,
    onNavigate: (NethrPage) -> Unit
) {
    val context = LocalContext.current
    val bounds = remember(connectionState.connected) {
        DisplayBoundsHelper.getRealDisplayBounds(context)
    }
    var zoom by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    val hostMode = CursorOverlayController.currentHostMode()

    @Composable
    fun DisplayMetricsCard(modifier: Modifier = Modifier) {
        NethrCard(modifier = modifier) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.Monitor, contentDescription = null, tint = NethrColors.AccentPrimary, modifier = Modifier.size(18.dp))
                Text("Display Bounds & Overlay Layer", style = MaterialTheme.typography.titleMedium)
            }
            MetricLine("Screen Resolution", "${bounds.widthPx} x ${bounds.heightPx} px")
            MetricLine("Density / DPI", "${bounds.densityDpi} dpi (%.2fx)".format(bounds.density))
            MetricLine("Orientation", if (bounds.widthPx >= bounds.heightPx) "Landscape" else "Portrait")
            MetricLine("Overlay Host Mode", hostMode.name)
            MetricLine("Fallback Policy", overlayFallbackPolicy.label)
            MetricLine(
                "Cursor Layer Ready",
                if (hasOverlayPermission || hasAccessibilityPermission) "Ready" else "Needs Permission"
            )
            OutlinedButton(
                onClick = { onNavigate(NethrPage.SETTINGS) },
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, NethrColors.BorderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Configure Overlay Policy", color = NethrColors.TextPrimary)
            }
        }
    }

    @Composable
    fun WorkspacePreviewCard(modifier: Modifier = Modifier, canvasHeightModifier: Modifier) {
        val bgCol = NethrColors.CanvasBg
        val gridCol = NethrColors.BorderSubtle
        val pcFill = NethrColors.Surface2
        val androidFill = if (connectionState.connected) NethrColors.Surface3 else NethrColors.Surface2
        val accentCol = NethrColors.AccentPrimary
        val emeraldCol = NethrColors.SuccessEmerald
        val borderCol = NethrColors.BorderActive

        NethrCard(modifier = modifier) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Workspace Arrangement Preview", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Drag to pan · Zoom ${(zoom * 100).roundToInt()}% · Arranged on Desktop",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { zoom = (zoom - 0.15f).coerceIn(0.6f, 2.2f) }) {
                        Icon(Icons.Default.ZoomOut, contentDescription = "Zoom out", tint = NethrColors.TextSecondary)
                    }
                    IconButton(onClick = { zoom = (zoom + 0.15f).coerceIn(0.6f, 2.2f) }) {
                        Icon(Icons.Default.ZoomIn, contentDescription = "Zoom in", tint = NethrColors.TextSecondary)
                    }
                    IconButton(onClick = {
                        zoom = 1f
                        panOffset = Offset.Zero
                    }) {
                        Icon(Icons.Default.CenterFocusStrong, contentDescription = "Reset View", tint = NethrColors.AccentPrimary)
                    }
                }
            }

            Box(
                modifier = canvasHeightModifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(bgCol)
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            panOffset += dragAmount
                        }
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val step = 36.dp.toPx()
                    val startX = ((panOffset.x % step) + step) % step
                    val startY = ((panOffset.y % step) + step) % step
                    var gx = startX
                    while (gx < size.width) {
                        var gy = startY
                        while (gy < size.height) {
                            drawCircle(color = gridCol.copy(alpha = 0.65f), radius = 1.5f, center = Offset(gx, gy))
                            gy += step
                        }
                        gx += step
                    }

                    val center = Offset(size.width * 0.5f + panOffset.x, size.height * 0.5f + panOffset.y)
                    val pcW = 150.dp.toPx() * zoom
                    val pcH = 92.dp.toPx() * zoom
                    val aspect = (bounds.widthPx.toFloat() / bounds.heightPx.coerceAtLeast(1).toFloat()).coerceIn(0.45f, 1.8f)
                    val devH = 96.dp.toPx() * zoom
                    val devW = devH * aspect

                    val pcTopLeft = Offset(center.x - (pcW + devW) * 0.5f, center.y - pcH * 0.5f)
                    val devTopLeft = Offset(pcTopLeft.x + pcW + 2.dp.toPx(), center.y - devH * 0.5f)

                    drawRoundRect(
                        color = pcFill,
                        topLeft = pcTopLeft,
                        size = Size(pcW, pcH),
                        cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                    )
                    drawRoundRect(
                        color = borderCol,
                        topLeft = pcTopLeft,
                        size = Size(pcW, pcH),
                        cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx()),
                        style = Stroke(width = 1.5.dp.toPx())
                    )

                    drawRoundRect(
                        color = androidFill,
                        topLeft = devTopLeft,
                        size = Size(devW, devH),
                        cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                    )
                    drawRoundRect(
                        color = if (connectionState.connected) accentCol else borderCol,
                        topLeft = devTopLeft,
                        size = Size(devW, devH),
                        cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx()),
                        style = Stroke(width = 2.dp.toPx())
                    )

                    val portalX = devTopLeft.x
                    drawLine(
                        color = if (connectionState.connected) emeraldCol else accentCol,
                        start = Offset(portalX, devTopLeft.y + 8.dp.toPx()),
                        end = Offset(portalX, devTopLeft.y + devH - 8.dp.toPx()),
                        strokeWidth = 3.dp.toPx()
                    )
                }

                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = NethrColors.Surface1.copy(alpha = 0.9f),
                    border = BorderStroke(1.dp, NethrColors.BorderSubtle),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(10.dp)
                ) {
                    Text(
                        text = "PC Host <-> This Android (${bounds.widthPx}x${bounds.heightPx})",
                        style = MaterialTheme.typography.labelMedium,
                        color = NethrColors.TextSecondary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }

    if (isTwoPane) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            WorkspacePreviewCard(
                modifier = Modifier
                    .weight(1.3f)
                    .fillMaxHeight(),
                canvasHeightModifier = Modifier.weight(1f)
            )
            Column(
                modifier = Modifier
                    .weight(0.9f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                DisplayMetricsCard()
            }
        }
    } else if (isTallTablet) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            WorkspacePreviewCard(
                modifier = Modifier.weight(1f),
                canvasHeightModifier = Modifier.weight(1f)
            )
            DisplayMetricsCard()
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            WorkspacePreviewCard(canvasHeightModifier = Modifier.height(220.dp))
            DisplayMetricsCard()
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
internal fun InputGesturesPageContent(
    hasAccessibilityPermission: Boolean,
    isTwoPane: Boolean,
    isTallTablet: Boolean
) {
    val adbDaemonReady = remember { AdbInputBridge.isBridgeActiveCached() }
    val gestures = remember {
        listOf(
            Triple("Left Click / Double / Hold", "Tap, double-tap, long-press, or live drag", "Pointer"),
            Triple("Right Click / Side Back", "Android Back", "Nav"),
            Triple("Middle Click", "Android Recents", "Nav"),
            Triple("Side Forward", "Android Home", "Nav"),
            Triple("Wheel / Shift+Wheel", "Smooth vertical & horizontal scroll", "Scroll"),
            Triple("2-Finger Nav Swipe Up", "Android Home (avoids long-press)", "Nav Bar"),
            Triple("Vertical Swipe (Home/Shade)", "Notifications, Quick Settings, or All-Apps", "System"),
            Triple("Ctrl + Scroll", "Two-finger pinch-to-zoom", "Zoom"),
            Triple("Alt + Scroll", "Two-finger parallel pan", "Pan"),
            Triple("Ctrl+C / V / X / A / Z", "Copy, paste (text & files), cut, select all, undo", "Keys"),
            Triple("Shift+Enter / Enter", "Insert newline vs. send/submit", "Keys"),
            Triple("Ctrl+Alt+Shift+Esc", "Emergency reclaim back to PC", "Safety")
        )
    }

    @Composable
    fun InputReadinessCard() {
        NethrCard {
            Text("Input Pipeline Readiness", style = MaterialTheme.typography.titleMedium)
            MetricLine(
                "Accessibility Injection",
                if (hasAccessibilityPermission) "Active (NethrLink Input Service)" else "Not Enabled"
            )
            MetricLine(
                "NethrInputDaemon (:55129)",
                if (adbDaemonReady) "Online (Low-latency MotionEvent)" else "Standby (Accessibility fallback active)"
            )
            Text(
                "Scroll momentum, SystemVerticalSwipeHelper, and NavBarGestureHelper automatically adapt to Launcher, Shade, and app views.",
                style = MaterialTheme.typography.bodySmall,
                color = NethrColors.TextSecondary
            )
        }
    }

    @Composable
    fun GestureMatrixCard(modifier: Modifier = Modifier) {
        NethrCard(modifier = modifier) {
            Text("Gesture & Shortcut Matrix", style = MaterialTheme.typography.titleMedium)
            gestures.forEach { (trigger, action, tag) ->
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = NethrColors.Surface2,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(trigger, style = MaterialTheme.typography.labelLarge, color = NethrColors.TextPrimary)
                            Text(action, style = MaterialTheme.typography.bodySmall, color = NethrColors.TextSecondary)
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(tag, style = MaterialTheme.typography.labelMedium, color = NethrColors.AccentPrimary)
                    }
                }
            }
        }
    }

    if (isTwoPane) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .weight(0.85f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                InputReadinessCard()
            }
            Column(
                modifier = Modifier
                    .weight(1.25f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                GestureMatrixCard()
            }
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = if (isTallTablet) 20.dp else 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            InputReadinessCard()
            GestureMatrixCard()
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
internal fun TransfersDiagnosticsPageContent(
    connectionState: ConnectionUiState,
    transfers: List<FileTransferProgress>,
    diagLogs: List<String>,
    hasOverlayPermission: Boolean,
    hasAccessibilityPermission: Boolean,
    isTwoPane: Boolean,
    isTallTablet: Boolean,
    onSendFiles: () -> Unit,
    onClearLogs: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var copiedLogs by remember { mutableStateOf(false) }
    val daemonActive = remember(connectionState.connected) { AdbInputBridge.isBridgeActiveCached() }

    @Composable
    fun DiagnosticsCard(modifier: Modifier = Modifier, logBoxModifier: Modifier = Modifier.heightIn(min = 140.dp, max = 260.dp)) {
        NethrCard(modifier = modifier) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("ADB & Daemon Diagnostics", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = {
                        clipboard.setText(AnnotatedString(diagLogs.joinToString("\n")))
                        copiedLogs = true
                    }) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (copiedLogs) "Copied" else "Copy")
                    }
                    TextButton(onClick = {
                        onClearLogs()
                        copiedLogs = false
                    }) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Clear")
                    }
                }
            }
            MetricLine("USB Loopback (:55123)", if (connectionState.connected) "Connected (${connectionState.peerName})" else "Listening on 127.0.0.1:55123")
            MetricLine("NethrInputDaemon (:55129)", if (daemonActive) "Online" else "Standby")
            MetricLine("Overlay / Accessibility", "${if (hasOverlayPermission) "Overlay OK" else "Overlay Off"} · ${if (hasAccessibilityPermission) "A11y OK" else "A11y Off"}")
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = NethrColors.CanvasBg,
                border = BorderStroke(1.dp, NethrColors.BorderSubtle),
                modifier = logBoxModifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .padding(10.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (diagLogs.isEmpty()) {
                        Text("No diagnostic events recorded yet in this session.", style = MaterialTheme.typography.bodySmall)
                    } else {
                        diagLogs.asReversed().forEach { line ->
                            Text(line, style = MaterialTheme.typography.labelMedium, color = NethrColors.TextSecondary)
                        }
                    }
                }
            }
        }
    }

    if (isTwoPane) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                FileTransferCard(connected = connectionState.connected, transfers = transfers, onSendFiles = onSendFiles)
            }
            DiagnosticsCard(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                logBoxModifier = Modifier.weight(1f)
            )
        }
    } else if (isTallTablet) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            FileTransferCard(connected = connectionState.connected, transfers = transfers, onSendFiles = onSendFiles)
            DiagnosticsCard(
                modifier = Modifier.weight(1f),
                logBoxModifier = Modifier.weight(1f)
            )
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            FileTransferCard(connected = connectionState.connected, transfers = transfers, onSendFiles = onSendFiles)
            DiagnosticsCard()
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
internal fun SettingsPageContent(
    themeMode: ThemeMode,
    overlayFallbackPolicy: OverlayHostPolicy.OverlayFallbackPolicy,
    isTwoPane: Boolean,
    isTallTablet: Boolean,
    onThemeModeChange: (ThemeMode) -> Unit,
    onOverlayPolicyChange: (OverlayHostPolicy.OverlayFallbackPolicy) -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onOpenOnboarding: () -> Unit,
    onResetPreferences: () -> Unit,
    onNavigate: (NethrPage) -> Unit
) {
    var confirmReset by remember { mutableStateOf(false) }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            containerColor = NethrColors.Surface1,
            titleContentColor = NethrColors.TextPrimary,
            textContentColor = NethrColors.TextSecondary,
            title = { Text("Reset Local Preferences?") },
            text = { Text("Restores Dark theme, Auto overlay fallback policy, and clears onboarding completion state locally.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmReset = false
                    onResetPreferences()
                }) {
                    Text("Reset", color = NethrColors.ErrorCrimson, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmReset = false }) {
                    Text("Cancel", color = NethrColors.TextSecondary)
                }
            }
        )
    }

    @Composable
    fun AppearanceCard() {
        NethrCard {
            Text("Appearance Theme", style = MaterialTheme.typography.titleMedium)
            Text(
                "Obsidian Desk Dark is the default. System follows your Android display theme.",
                style = MaterialTheme.typography.bodySmall
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ThemeMode.entries.forEach { mode ->
                    val selected = themeMode == mode
                    val icon = when (mode) {
                        ThemeMode.DARK -> Icons.Default.DarkMode
                        ThemeMode.LIGHT -> Icons.Default.LightMode
                        ThemeMode.SYSTEM -> Icons.Default.BrightnessAuto
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) NethrColors.AccentPrimary else NethrColors.Surface2,
                        border = BorderStroke(1.dp, if (selected) NethrColors.AccentPrimary else NethrColors.BorderSubtle),
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onThemeModeChange(mode) }
                    ) {
                        Column(
                            modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                icon,
                                contentDescription = null,
                                tint = if (selected) Color.White else NethrColors.TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) Color.White else NethrColors.TextPrimary
                            )
                        }
                    }
                }
            }
        }
    }

    @Composable
    fun OverlayPolicyCard() {
        NethrCard {
            Text("Overlay Fallback Policy", style = MaterialTheme.typography.titleMedium)
            OverlayHostPolicy.OverlayFallbackPolicy.entries.forEach { policy ->
                val selected = overlayFallbackPolicy == policy
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = NethrColors.Surface2,
                    border = BorderStroke(1.dp, if (selected) NethrColors.AccentPrimary else NethrColors.BorderSubtle),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOverlayPolicyChange(policy) }
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(policy.label, style = MaterialTheme.typography.labelLarge, color = NethrColors.TextPrimary)
                            Text(policy.summary, style = MaterialTheme.typography.bodySmall, color = NethrColors.TextSecondary)
                        }
                        if (selected) {
                            Spacer(Modifier.width(8.dp))
                            Icon(Icons.Default.CheckCircle, contentDescription = "Selected", tint = NethrColors.AccentPrimary)
                        }
                    }
                }
            }
        }
    }

    @Composable
    fun ServiceAndPrivacyCard() {
        NethrCard {
            Text("Service, Setup & Privacy", style = MaterialTheme.typography.titleMedium)
            OutlinedButton(
                onClick = onOpenNotificationSettings,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, NethrColors.BorderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Notifications, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Android Notification Channel Settings", color = NethrColors.TextPrimary)
            }
            OutlinedButton(
                onClick = onOpenOnboarding,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, NethrColors.BorderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.AutoMirrored.Filled.HelpOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Re-open Setup Guide", color = NethrColors.TextPrimary)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { onNavigate(NethrPage.ABOUT) },
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, NethrColors.BorderSubtle),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("About & Help", color = NethrColors.TextPrimary)
                }
                OutlinedButton(
                    onClick = { onNavigate(NethrPage.PRIVACY) },
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, NethrColors.BorderSubtle),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Privacy Policy", color = NethrColors.TextPrimary)
                }
            }
            OutlinedButton(
                onClick = { confirmReset = true },
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, NethrColors.ErrorCrimson.copy(alpha = 0.6f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = NethrColors.ErrorCrimson),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Reset Local Preferences", fontWeight = FontWeight.SemiBold)
            }
        }
    }

    if (isTwoPane) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                AppearanceCard()
                OverlayPolicyCard()
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                ServiceAndPrivacyCard()
            }
        }
    } else if (isTallTablet) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                AppearanceCard()
                OverlayPolicyCard()
                ServiceAndPrivacyCard()
            }
            NethrCard {
                MetricLine("Build", "NethrLink v${NethrLinks.APP_VERSION} (versionCode ${NethrLinks.VERSION_CODE})")
                MetricLine("Storage", "Local SharedPreferences (zero cloud sync)")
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
            AppearanceCard()
            OverlayPolicyCard()
            ServiceAndPrivacyCard()
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
internal fun AboutHelpPageContent(
    isTwoPane: Boolean,
    isTallTablet: Boolean,
    onOpenQr: () -> Unit,
    onOpenOnboarding: () -> Unit,
    onOpenPrivacy: () -> Unit
) {
    val uriHandler = LocalUriHandler.current

    @Composable
    fun VersionCard() {
        NethrCard {
            Text("NethrLink Android Companion", style = MaterialTheme.typography.titleMedium)
            MetricLine("Version", "${NethrLinks.APP_VERSION} (versionCode ${NethrLinks.VERSION_CODE})")
            MetricLine("Transport", "Wired-only USB / ADB (127.0.0.1:55123)")
            MetricLine("Maintainer", "Ajay Carlos (${NethrLinks.MAINTAINER_EMAIL})")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onOpenPrivacy,
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = NethrColors.AccentPrimary),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Privacy Policy", color = Color.White)
                }
                OutlinedButton(
                    onClick = onOpenQr,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, NethrColors.BorderSubtle),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Desktop QR", color = NethrColors.TextPrimary)
                }
            }
        }
    }

    @Composable
    fun PlatformGuideCard() {
        NethrCard {
            Text("Wired-Only USB / ADB Guide", style = MaterialTheme.typography.titleMedium)
            Text("Android 10 (API 29):", style = MaterialTheme.typography.labelLarge, color = NethrColors.TextPrimary)
            Text(
                "Enable USB Debugging, grant Display over other apps + Accessibility. Ongoing session notification clears automatically on Disconnect or USB cable unplug.",
                style = MaterialTheme.typography.bodySmall,
                color = NethrColors.TextSecondary
            )
            HorizontalDivider(color = NethrColors.BorderSubtle)
            Text("Android 13–16 (One UI / SM-X115):", style = MaterialTheme.typography.labelLarge, color = NethrColors.TextPrimary)
            Text(
                "For sideloaded APKs showing 'Controlled by restricted setting', tap OK -> Open App Info -> ⋮ -> Allow restricted settings -> authenticate -> enable NethrLink Input Service.",
                style = MaterialTheme.typography.bodySmall,
                color = NethrColors.TextSecondary
            )
            OutlinedButton(
                onClick = onOpenOnboarding,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, NethrColors.BorderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Launch Interactive Setup Wizard", color = NethrColors.TextPrimary)
            }
        }
    }

    @Composable
    fun LicensesCard() {
        NethrCard {
            Text("Open-Source Notices", style = MaterialTheme.typography.titleMedium)
            Text(
                "• Jetpack Compose & Material 3 (Apache-2.0)\n" +
                    "• Kotlin & Kotlinx Coroutines (Apache-2.0)\n" +
                    "• ZXing Core QR Generator (Apache-2.0)\n" +
                    "• Desktop: SDL2 (zlib), Dear ImGui (MIT), Nayuki QR (MIT)",
                style = MaterialTheme.typography.bodySmall,
                color = NethrColors.TextSecondary
            )
            OutlinedButton(
                onClick = { runCatching { uriHandler.openUri(NethrLinks.REPOSITORY_URL) } },
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, NethrColors.BorderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text("Open GitHub Repository", color = NethrColors.TextPrimary)
            }
        }
    }

    if (isTwoPane) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                VersionCard()
                LicensesCard()
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                PlatformGuideCard()
            }
        }
    } else if (isTallTablet) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                VersionCard()
                PlatformGuideCard()
            }
            LicensesCard()
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            VersionCard()
            PlatformGuideCard()
            LicensesCard()
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
internal fun PrivacyPolicyPageContent(
    isTallTablet: Boolean,
    onResetPreferences: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val uriHandler = LocalUriHandler.current
    var copiedPolicy by remember { mutableStateOf(false) }

    val summaryText = remember {
        """
        NethrLink Privacy Policy (Effective December 30, 2026)
        1. Wired-Only USB/ADB: Runs strictly over local USB ADB loopback (127.0.0.1:55123 / 55129). Zero cloud relay, zero ads, zero analytics SDKs.
        2. Accessibility Service: Translates PC cursor taps, drags, scrolls, and keyboard input into local Android actions. Never records or transmits screen contents or passwords.
        3. Display Over Other Apps: Draws only the local virtual pointer graphic.
        4. Clipboard & File Transfers: Syncs only when enabled or user-initiated; incoming files save to Downloads/NethrLink.
        5. Local Retention & Reset: Preferences live in private SharedPreferences; logs remain in memory only and can be cleared anytime.
        6. Maintainer Contact: Ajay Carlos (ajaypulikkal940@gmail.com) - ${NethrLinks.PRIVACY_POLICY_URL}
        """.trimIndent()
    }

    @Composable
    fun PolicyCard(title: String, body: String) {
        NethrCard {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(body, style = MaterialTheme.typography.bodySmall, color = NethrColors.TextSecondary)
        }
    }

    @Composable
    fun PolicyActionsCard() {
        NethrCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(summaryText))
                        copiedPolicy = true
                    },
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, NethrColors.BorderSubtle),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (copiedPolicy) "Copied!" else "Copy Policy", color = NethrColors.TextPrimary)
                }
                OutlinedButton(
                    onClick = { runCatching { uriHandler.openUri(NethrLinks.PRIVACY_POLICY_URL) } },
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, NethrColors.BorderSubtle),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("PRIVACY.md", color = NethrColors.TextPrimary)
                }
            }
            OutlinedButton(
                onClick = onResetPreferences,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, NethrColors.ErrorCrimson.copy(alpha = 0.55f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = NethrColors.ErrorCrimson),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Reset Local Preferences", fontWeight = FontWeight.SemiBold)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = if (isTallTablet) 20.dp else 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(
            modifier = if (isTallTablet) {
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
            } else {
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
            },
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            NethrCard(borderColor = NethrColors.SuccessEmerald.copy(alpha = 0.45f)) {
                Text("NethrLink Privacy Policy", style = MaterialTheme.typography.titleLarge)
                Text(
                    "Wired-Only USB / ADB · Zero Cloud Relay · Zero Ads or Tracking",
                    style = MaterialTheme.typography.labelLarge,
                    color = NethrColors.SuccessEmerald
                )
                Text("Effective Date: December 30, 2026 · v${NethrLinks.APP_VERSION} (versionCode ${NethrLinks.VERSION_CODE})", style = MaterialTheme.typography.bodySmall)
            }
            PolicyCard(
                "1. Wired-Only USB / ADB Operation",
                "NethrLink communicates exclusively over a local USB cable using ADB loopback port forwarding (127.0.0.1:55123 and optional input daemon 127.0.0.1:55129). It does not contact cloud relays, require accounts, show ads, or embed third-party analytics SDKs."
            )
            PolicyCard(
                "2. Accessibility & Overlay Permissions",
                "• NethrLink Input Service (Accessibility): Converts pointer clicks, drags, scrolls, nav-bar gestures, and keyboard events from your USB-connected PC into local Android input. It never reads, logs, or transmits screen contents or passwords.\n" +
                    "• Display Over Other Apps (SYSTEM_ALERT_WINDOW): Draws only the local virtual cursor arrow when the Accessibility overlay layer is unavailable or blocked."
            )
            PolicyCard(
                "3. File Transfers & Local Storage",
                "Clipboard text syncs only during an active wired session when enabled on Desktop. Files sent or received over USB save locally to Downloads/NethrLink. App preferences (onboarding_completed, theme_mode, overlay_fallback_policy) live locally in SharedPreferences and diagnostic logs remain in memory only."
            )
            PolicyCard(
                "4. Maintainer Contact",
                "Maintainer: Ajay Carlos (${NethrLinks.MAINTAINER_EMAIL})\nRepository: ${NethrLinks.REPOSITORY_URL}"
            )
        }
        PolicyActionsCard()
    }
}

@Composable
private fun MetricLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = NethrColors.TextSecondary)
        Spacer(Modifier.width(8.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            color = NethrColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun DaemonReadinessCard(
    connected: Boolean,
    adbBridgeActive: Boolean,
    hasOverlay: Boolean,
    hasAccessibility: Boolean,
    onOpenDiagnostics: () -> Unit,
    modifier: Modifier = Modifier
) {
    NethrCard(modifier = modifier) {
        Text("Bridge & Daemon Readiness", style = MaterialTheme.typography.titleMedium)
        MetricLine("USB Session", if (connected) "Active" else "Standby")
        MetricLine("NethrInputDaemon (:55129)", if (adbBridgeActive) "Online" else "Standby")
        MetricLine("Overlay / Accessibility", "${if (hasOverlay) "OK" else "Pending"} / ${if (hasAccessibility) "OK" else "Pending"}")
        OutlinedButton(
            onClick = onOpenDiagnostics,
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, NethrColors.BorderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Open Transfers & Diagnostics", color = NethrColors.TextPrimary)
        }
    }
}

@Composable
internal fun ConnectionHeroCard(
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

    NethrCard(borderColor = borderColor) {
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
                val iconTint = if (connectionState.connected) NethrColors.SuccessEmerald else NethrColors.TextSecondary
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(NethrColors.Surface2),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Usb, contentDescription = null, tint = iconTint)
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

@Composable
internal fun PermissionsReadinessCard(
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
                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = NethrColors.SuccessEmerald, modifier = Modifier.size(18.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Permissions Active", style = MaterialTheme.typography.titleMedium)
                    Text("Pointer overlay and Accessibility input injection are ready.", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        return
    }

    NethrCard(borderColor = NethrColors.WarningAmber.copy(alpha = 0.55f)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                    Text(actionLabel, style = MaterialTheme.typography.labelLarge, color = Color.White)
                }
            }
        }
    }
}

@Composable
internal fun UsbSetupCard(modifier: Modifier = Modifier) {
    NethrCard(modifier = modifier) {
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

@Composable
internal fun FileTransferCard(
    connected: Boolean,
    transfers: List<FileTransferProgress>,
    onSendFiles: () -> Unit
) {
    NethrCard {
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
                            Text(arrow, style = MaterialTheme.typography.labelMedium, color = NethrColors.TextMuted)
                        }
                        if (!tx.completed && !tx.failed && tx.totalBytes > 0L) {
                            val raw = (tx.bytesTransferred.toFloat() / tx.totalBytes.toFloat()).coerceIn(0f, 1f)
                            val progress by animateFloatAsState(raw, tween(120), label = "txProgress")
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

@Composable
internal fun GetDesktopBannerCard(onOpenQr: () -> Unit) {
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
