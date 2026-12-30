package com.nethrlink.app.ui

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.Shader
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Monitor
import androidx.compose.material.icons.rounded.Mouse
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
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
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nethrlink.app.R
import com.nethrlink.app.accessibility.AdbInputBridge
import com.nethrlink.app.net.ConnectionUiState
import com.nethrlink.app.net.FileTransferProgress
import com.nethrlink.app.net.TransferDirection
import com.nethrlink.app.overlay.CursorOverlayController
import com.nethrlink.app.overlay.DisplayBoundsHelper
import com.nethrlink.app.overlay.OverlayHostPolicy
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

enum class NethrPage(
    val title: String,
    val shortLabel: String,
    val icon: ImageVector,
    val inCompactBottomBar: Boolean
) {
    BRIDGE("Workspace", "Workspace", Icons.Rounded.Usb, true),
    DISPLAYS("Displays", "Displays", Icons.Rounded.Devices, true),
    INPUT("Input & Gestures", "Input", Icons.Rounded.TouchApp, true),
    TRANSFERS("Transfers", "Transfers", Icons.Rounded.Folder, true),
    SETTINGS("Settings", "Settings", Icons.Rounded.Settings, true),
    ABOUT("About & Help", "About", Icons.Rounded.Info, false),
    PRIVACY("Privacy Policy", "Privacy", Icons.Rounded.PrivacyTip, false);

    fun navTitle(devMode: Boolean): String =
        if (this == TRANSFERS && devMode) "Transfers & Logs" else title

    fun navShortLabel(devMode: Boolean): String =
        if (this == TRANSFERS && devMode) "Logs" else shortLabel
}

private val PORTAL_SHADES_ARGB = intArrayOf(
    0xFF1C044E.toInt(),
    0xFF290570.toInt(),
    0xFF370B86.toInt(),
    0xFF4A1498.toInt(),
    0xFF5E21B2.toInt(),
    0xFF7834CC.toInt(),
    0xFF9850E8.toInt(),
    0xFFC084FC.toInt()
)

private val PORTAL_TILE_16 = arrayOf(
    intArrayOf(1, 1, 2, 3, 2, 1, 0, 1, 2, 3, 4, 3, 2, 1, 0, 1),
    intArrayOf(1, 2, 4, 5, 4, 2, 1, 0, 1, 3, 5, 6, 4, 2, 1, 1),
    intArrayOf(2, 3, 5, 6, 5, 3, 1, 1, 2, 4, 6, 5, 3, 2, 1, 2),
    intArrayOf(2, 4, 4, 3, 5, 4, 2, 1, 2, 3, 4, 3, 2, 2, 3, 2),
    intArrayOf(1, 3, 2, 2, 4, 6, 5, 3, 1, 1, 2, 2, 3, 4, 5, 3),
    intArrayOf(0, 1, 2, 3, 5, 7, 6, 4, 2, 0, 1, 2, 4, 6, 4, 1),
    intArrayOf(1, 0, 1, 4, 6, 5, 4, 5, 3, 1, 0, 2, 5, 5, 3, 1),
    intArrayOf(2, 1, 2, 5, 4, 2, 2, 4, 5, 3, 1, 1, 3, 4, 2, 1),
    intArrayOf(3, 2, 3, 4, 3, 1, 2, 5, 6, 5, 2, 1, 2, 2, 1, 2),
    intArrayOf(2, 4, 5, 3, 1, 0, 2, 4, 7, 6, 4, 2, 1, 0, 1, 2),
    intArrayOf(1, 3, 6, 4, 2, 1, 1, 3, 5, 5, 5, 3, 2, 1, 2, 3),
    intArrayOf(1, 2, 4, 5, 3, 2, 1, 1, 2, 3, 4, 5, 4, 2, 1, 1),
    intArrayOf(2, 1, 2, 3, 4, 5, 3, 2, 1, 2, 3, 4, 5, 3, 1, 0),
    intArrayOf(2, 2, 1, 2, 4, 6, 5, 3, 1, 0, 1, 3, 5, 4, 2, 1),
    intArrayOf(1, 3, 2, 1, 2, 4, 5, 4, 2, 1, 1, 2, 4, 3, 2, 1),
    intArrayOf(1, 2, 3, 2, 1, 2, 3, 2, 1, 1, 2, 3, 3, 2, 1, 1)
)

private fun createPortalTileBitmap(): Bitmap {
    val size = 32
    val pixels = IntArray(size * size)
    for (y in 0 until size) {
        for (x in 0 until size) {
            val tx = x % 16
            val ty = y % 16
            val quad = ((x / 16) xor (y / 16)) and 1
            val idx = if (quad != 0) {
                PORTAL_TILE_16[(15 - ty) % 16][(tx + 3) % 16]
            } else {
                PORTAL_TILE_16[ty][tx]
            }
            pixels[y * size + x] = PORTAL_SHADES_ARGB[idx]
        }
    }
    return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
}

@Composable
internal fun NetherPortalBackdrop(
    modifier: Modifier = Modifier,
    activeGlow: Boolean = true,
    content: @Composable BoxScope.() -> Unit = {}
) {
    val portalBmp = remember { createPortalTileBitmap() }
    val shader = remember(portalBmp) {
        BitmapShader(portalBmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }
    val paint = remember(shader) {
        android.graphics.Paint().apply {
            isFilterBitmap = false
            isAntiAlias = false
            this.shader = shader
            alpha = 235
        }
    }
    val matrix = remember { Matrix() }

    val transition = rememberInfiniteTransition(label = "netherPortalShimmer")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 7000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "portalDrift"
    )

    Box(modifier = modifier) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val blockPx = 5.dp.toPx()
            val scale = blockPx * 1f // 32x32 tile -> each pixel block is 5dp
            val driftX = sin(phase * 2.0 * PI).toFloat() * 14f
            val driftY = phase * 32f * scale
            matrix.reset()
            matrix.postScale(scale, scale)
            matrix.postTranslate(driftX, driftY)
            shader.setLocalMatrix(matrix)
            paint.alpha = if (activeGlow) 235 else 175

            drawIntoCanvas { canvas ->
                canvas.nativeCanvas.drawRect(0f, 0f, size.width, size.height, paint)
            }

            // High-contrast dark obsidian scrim so bold #FFFFFF text stays sharp
            drawRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color(0xD90A0414),
                        Color(0xA616082C),
                        Color(0x66270E4B)
                    )
                )
            )

            // Subtle moving ambient portal glow
            val glowCenterX = size.width * (0.48f + 0.34f * sin(phase * 2.0 * PI).toFloat())
            val glowCenterY = size.height * 0.45f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(if (activeGlow) 0x45C084FC else 0x26A855F7),
                        Color.Transparent
                    ),
                    center = Offset(glowCenterX, glowCenterY),
                    radius = size.maxDimension * 0.65f
                ),
                radius = size.maxDimension * 0.65f,
                center = Offset(glowCenterX, glowCenterY)
            )
        }
        content()
    }
}

@Composable
internal fun StatusPillBadge(
    label: String,
    dotColor: Color,
    textColor: Color = NethrColors.TextPrimary,
    borderColor: Color = NethrColors.BorderSubtle
) {
    Surface(
        shape = RoundedCornerShape(NethrSpace.radiusSm),
        color = Color(0xCC110B1D),
        border = BorderStroke(1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = NethrSpace.sm, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(androidx.compose.foundation.shape.CircleShape)
                    .background(dotColor)
            )
            Text(
                text = label,
                style = NethrTypography.statusBadge,
                color = textColor
            )
        }
    }
}

@Composable
internal fun NethrCard(
    modifier: Modifier = Modifier,
    borderColor: Color = NethrColors.BorderSubtle,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        shape = RoundedCornerShape(NethrSpace.radiusMd),
        color = NethrColors.Surface1,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(NethrSpace.lg),
            verticalArrangement = Arrangement.spacedBy(NethrSpace.md),
            content = content
        )
    }
}

@Composable
private fun SectionHeader(
    icon: ImageVector,
    title: String,
    tint: Color = NethrColors.AccentPrimary
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(NethrSpace.sm)
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
        Text(title, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
internal fun BridgePageContent(
    connectionState: ConnectionUiState,
    setupChecklistState: SetupChecklistState,
    accessibilityEnabledInSettings: Boolean,
    showRestrictedSettingsHint: Boolean,
    devMode: Boolean,
    isTwoPane: Boolean,
    isTallTablet: Boolean,
    onOpenAboutDevice: () -> Unit,
    onOpenDeveloperOptions: () -> Unit,
    onRequestOverlay: () -> Unit,
    onRequestAccessibility: () -> Unit,
    onOpenAppInfo: () -> Unit,
    onDisconnect: () -> Unit,
    onSendFiles: () -> Unit,
    onOpenQr: () -> Unit,
    onNavigate: (NethrPage) -> Unit
) {
    val adbBridgeActive = remember(connectionState.connected, devMode) {
        if (devMode) AdbInputBridge.isBridgeActiveCached() else false
    }

    @Composable
    fun HeroAndActions() {
        Column(verticalArrangement = Arrangement.spacedBy(NethrSpace.sm)) {
            Text(
                text = "Workspace Connection",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = NethrColors.TextPrimary
            )
            ConnectionHeroCard(
                connectionState = connectionState,
                devMode = devMode,
                onDisconnect = onDisconnect,
                onSendFiles = onSendFiles,
                onOpenGestures = { onNavigate(NethrPage.INPUT) }
            )
        }
    }

    @Composable
    fun SetupChecklistBlock() {
        GuidedSetupChecklistCard(
            state = setupChecklistState,
            accessibilityEnabledInSettings = accessibilityEnabledInSettings,
            showRestrictedSettingsHint = showRestrictedSettingsHint,
            onOpenAboutDevice = onOpenAboutDevice,
            onOpenDeveloperOptions = onOpenDeveloperOptions,
            onRequestOverlay = onRequestOverlay,
            onRequestAccessibility = onRequestAccessibility,
            onOpenAppInfo = onOpenAppInfo
        )
    }

    if (isTwoPane) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = NethrSpace.xl, vertical = NethrSpace.lg),
            horizontalArrangement = Arrangement.spacedBy(NethrSpace.lg)
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(NethrSpace.lg)
            ) {
                HeroAndActions()
                GetDesktopBannerCard(onOpenQr = onOpenQr)
                if (devMode) {
                    DaemonReadinessCard(
                        connected = connectionState.connected,
                        adbBridgeActive = adbBridgeActive,
                        hasOverlay = setupChecklistState.overlayGranted,
                        hasAccessibility = setupChecklistState.accessibilityEnabled,
                        onOpenDiagnostics = { onNavigate(NethrPage.TRANSFERS) }
                    )
                }
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(NethrSpace.lg)
            ) {
                SetupChecklistBlock()
            }
        }
        return
    }

    if (isTallTablet) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = NethrSpace.xl, vertical = NethrSpace.lg),
            verticalArrangement = Arrangement.spacedBy(NethrSpace.lg)
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(NethrSpace.lg)
            ) {
                HeroAndActions()
                SetupChecklistBlock()
                if (devMode) {
                    DaemonReadinessCard(
                        connected = connectionState.connected,
                        adbBridgeActive = adbBridgeActive,
                        hasOverlay = setupChecklistState.overlayGranted,
                        hasAccessibility = setupChecklistState.accessibilityEnabled,
                        onOpenDiagnostics = { onNavigate(NethrPage.TRANSFERS) }
                    )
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
            .padding(horizontal = NethrSpace.lg, vertical = NethrSpace.md),
        verticalArrangement = Arrangement.spacedBy(NethrSpace.lg)
    ) {
        HeroAndActions()
        SetupChecklistBlock()
        if (devMode) {
            DaemonReadinessCard(
                connected = connectionState.connected,
                adbBridgeActive = adbBridgeActive,
                hasOverlay = setupChecklistState.overlayGranted,
                hasAccessibility = setupChecklistState.accessibilityEnabled,
                onOpenDiagnostics = { onNavigate(NethrPage.TRANSFERS) }
            )
        }
        GetDesktopBannerCard(onOpenQr = onOpenQr)
        Spacer(Modifier.height(NethrSpace.sm))
    }
}

@Composable
internal fun DisplaysPageContent(
    connectionState: ConnectionUiState,
    hasOverlayPermission: Boolean,
    hasAccessibilityPermission: Boolean,
    overlayFallbackPolicy: OverlayHostPolicy.OverlayFallbackPolicy,
    devMode: Boolean,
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
            SectionHeader(Icons.Rounded.Monitor, "Display Info")
            MetricLine("Screen Resolution", "${bounds.widthPx} x ${bounds.heightPx} px")
            MetricLine("Density / DPI", "${bounds.densityDpi} dpi (%.2fx)".format(bounds.density))
            MetricLine("Orientation", if (bounds.widthPx >= bounds.heightPx) "Landscape" else "Portrait")
            MetricLine(
                "Pointer Layer",
                if (hasOverlayPermission || hasAccessibilityPermission) "Ready" else "Needs Permission"
            )
            if (devMode) {
                HorizontalDivider(color = NethrColors.BorderSubtle)
                MetricLine("Overlay Host Mode", hostMode.name)
                MetricLine("Fallback Policy", overlayFallbackPolicy.label)
                OutlinedButton(
                    onClick = { onNavigate(NethrPage.SETTINGS) },
                    shape = RoundedCornerShape(NethrSpace.radiusSm),
                    border = BorderStroke(1.dp, NethrColors.BorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(16.dp), tint = NethrColors.TextPrimary)
                    Spacer(Modifier.width(NethrSpace.sm))
                    Text("Configure Overlay Policy", color = NethrColors.TextPrimary)
                }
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(NethrSpace.sm),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Devices, contentDescription = null, tint = NethrColors.AccentPrimary, modifier = Modifier.size(18.dp))
                    Column {
                        Text("Workspace Preview", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Drag to pan · Zoom ${(zoom * 100).roundToInt()}% · Arranged on Desktop",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { zoom = (zoom - 0.15f).coerceIn(0.6f, 2.2f) }) {
                        Icon(Icons.Rounded.ZoomOut, contentDescription = "Zoom out", tint = NethrColors.TextSecondary)
                    }
                    IconButton(onClick = { zoom = (zoom + 0.15f).coerceIn(0.6f, 2.2f) }) {
                        Icon(Icons.Rounded.ZoomIn, contentDescription = "Zoom in", tint = NethrColors.TextSecondary)
                    }
                    IconButton(onClick = {
                        zoom = 1f
                        panOffset = Offset.Zero
                    }) {
                        Icon(Icons.Rounded.CenterFocusStrong, contentDescription = "Reset View", tint = NethrColors.AccentPrimary)
                    }
                }
            }

            Box(
                modifier = canvasHeightModifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(NethrSpace.radiusSm))
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            panOffset += dragAmount
                        }
                    }
            ) {
                NetherPortalBackdrop(
                    modifier = Modifier.fillMaxSize(),
                    activeGlow = connectionState.connected
                )
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val step = 36.dp.toPx()
                    val startX = ((panOffset.x % step) + step) % step
                    val startY = ((panOffset.y % step) + step) % step
                    var gx = startX
                    while (gx < size.width) {
                        var gy = startY
                        while (gy < size.height) {
                            drawCircle(color = accentCol.copy(alpha = 0.25f), radius = 1.5f, center = Offset(gx, gy))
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
                    shape = RoundedCornerShape(NethrSpace.radiusSm),
                    color = NethrColors.Surface1.copy(alpha = 0.92f),
                    border = BorderStroke(1.dp, NethrColors.BorderSubtle),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(NethrSpace.sm)
                ) {
                    Text(
                        text = "PC Host <-> This Android (${bounds.widthPx}x${bounds.heightPx})",
                        style = NethrTypography.mono,
                        color = NethrColors.TextSecondary,
                        modifier = Modifier.padding(horizontal = NethrSpace.sm, vertical = NethrSpace.xs)
                    )
                }
            }
        }
    }

    if (isTwoPane) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = NethrSpace.xl, vertical = NethrSpace.lg),
            horizontalArrangement = Arrangement.spacedBy(NethrSpace.lg)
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
                verticalArrangement = Arrangement.spacedBy(NethrSpace.lg)
            ) {
                DisplayMetricsCard()
            }
        }
    } else if (isTallTablet) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = NethrSpace.xl, vertical = NethrSpace.lg),
            verticalArrangement = Arrangement.spacedBy(NethrSpace.lg)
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
                .padding(horizontal = NethrSpace.lg, vertical = NethrSpace.md),
            verticalArrangement = Arrangement.spacedBy(NethrSpace.lg)
        ) {
            WorkspacePreviewCard(canvasHeightModifier = Modifier.height(220.dp))
            DisplayMetricsCard()
            Spacer(Modifier.height(NethrSpace.sm))
        }
    }
}

private data class GestureGuideItem(
    val icon: ImageVector,
    val trigger: String,
    val action: String,
    val category: String
)

@Composable
internal fun InputGesturesPageContent(
    hasAccessibilityPermission: Boolean,
    devMode: Boolean,
    isTwoPane: Boolean,
    isTallTablet: Boolean
) {
    val adbDaemonReady = remember(devMode) { if (devMode) AdbInputBridge.isBridgeActiveCached() else false }
    val gestures = remember {
        listOf(
            GestureGuideItem(Icons.Rounded.Mouse, "Left Click / Double / Hold", "Tap, double-tap, long-press, or live drag", "Pointer"),
            GestureGuideItem(Icons.Rounded.TouchApp, "Right Click / Side Back", "Android Back", "Nav"),
            GestureGuideItem(Icons.Rounded.TouchApp, "Middle Click", "Android Recents", "Nav"),
            GestureGuideItem(Icons.Rounded.TouchApp, "Side Forward", "Android Home", "Nav"),
            GestureGuideItem(Icons.Rounded.SwapVert, "Wheel / Shift+Wheel", "Smooth vertical & horizontal scroll", "Scroll"),
            GestureGuideItem(Icons.Rounded.TouchApp, "2-Finger Nav Swipe Up", "Android Home (avoids long-press)", "Nav Bar"),
            GestureGuideItem(Icons.Rounded.SwapVert, "Vertical Swipe (Home/Shade)", "Notifications, Quick Settings, or All-Apps", "System"),
            GestureGuideItem(Icons.Rounded.OpenInFull, "Ctrl + Scroll", "Two-finger pinch-to-zoom", "Zoom"),
            GestureGuideItem(Icons.Rounded.OpenInFull, "Alt + Scroll", "Two-finger parallel pan", "Pan"),
            GestureGuideItem(Icons.Rounded.Keyboard, "Ctrl+C / V / X / A / Z", "Copy, paste (text & files), cut, select all, undo", "Keys"),
            GestureGuideItem(Icons.Rounded.Keyboard, "Shift+Enter / Enter", "Insert newline vs. send/submit", "Keys"),
            GestureGuideItem(Icons.Rounded.Shield, "Ctrl+Alt+Shift+Esc", "Emergency reclaim back to PC", "Safety")
        )
    }

    @Composable
    fun InputReadinessCard() {
        NethrCard {
            SectionHeader(Icons.Rounded.TouchApp, "Input Readiness")
            MetricLine(
                "Touch & Scroll Control",
                if (hasAccessibilityPermission) "Active" else "Needs Permission"
            )
            if (devMode) {
                MetricLine(
                    "Accessibility Injection",
                    if (hasAccessibilityPermission) "NethrLink Input Service" else "Not Enabled"
                )
                MetricLine(
                    "NethrInputDaemon (:55129)",
                    if (adbDaemonReady) "Online (MotionEvent)" else "Standby (Accessibility fallback)"
                )
                Text(
                    "Scroll momentum, SystemVerticalSwipeHelper, and NavBarGestureHelper adapt to Launcher, Shade, and app views.",
                    style = MaterialTheme.typography.bodySmall,
                    color = NethrColors.TextSecondary
                )
            } else {
                Text(
                    "Smooth scrolling, edge navigation, and keyboard shortcuts adapt automatically to your apps.",
                    style = MaterialTheme.typography.bodySmall,
                    color = NethrColors.TextSecondary
                )
            }
        }
    }

    @Composable
    fun GestureMatrixCard(modifier: Modifier = Modifier) {
        NethrCard(modifier = modifier) {
            SectionHeader(Icons.Rounded.Keyboard, "Gesture & Shortcut Guide")
            gestures.forEach { item ->
                Surface(
                    shape = RoundedCornerShape(NethrSpace.radiusSm),
                    color = NethrColors.Surface2,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = NethrSpace.md, vertical = NethrSpace.sm),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(NethrSpace.sm),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(item.icon, contentDescription = null, tint = NethrColors.TextSecondary, modifier = Modifier.size(16.dp))
                            Column {
                                Text(item.trigger, style = MaterialTheme.typography.labelLarge, color = NethrColors.TextPrimary)
                                Text(item.action, style = MaterialTheme.typography.bodySmall, color = NethrColors.TextSecondary)
                            }
                        }
                        Spacer(Modifier.width(NethrSpace.sm))
                        Text(item.category, style = MaterialTheme.typography.labelMedium, color = NethrColors.AccentPrimary)
                    }
                }
            }
        }
    }

    if (isTwoPane) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = NethrSpace.xl, vertical = NethrSpace.lg),
            horizontalArrangement = Arrangement.spacedBy(NethrSpace.lg)
        ) {
            Column(
                modifier = Modifier
                    .weight(0.85f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(NethrSpace.lg)
            ) {
                InputReadinessCard()
            }
            Column(
                modifier = Modifier
                    .weight(1.25f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(NethrSpace.lg)
            ) {
                GestureMatrixCard()
            }
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = if (isTallTablet) NethrSpace.xl else NethrSpace.lg, vertical = NethrSpace.md),
            verticalArrangement = Arrangement.spacedBy(NethrSpace.lg)
        ) {
            InputReadinessCard()
            GestureMatrixCard()
            Spacer(Modifier.height(NethrSpace.sm))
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
    devMode: Boolean,
    isTwoPane: Boolean,
    isTallTablet: Boolean,
    onSendFiles: () -> Unit,
    onClearLogs: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var copiedLogs by remember { mutableStateOf(false) }
    val daemonActive = remember(connectionState.connected, devMode) {
        if (devMode) AdbInputBridge.isBridgeActiveCached() else false
    }

    @Composable
    fun DiagnosticsCard(modifier: Modifier = Modifier, logBoxModifier: Modifier = Modifier.heightIn(min = 140.dp, max = 260.dp)) {
        NethrCard(modifier = modifier) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SectionHeader(Icons.Rounded.Code, "ADB & Daemon Diagnostics")
                Row(horizontalArrangement = Arrangement.spacedBy(NethrSpace.xs)) {
                    TextButton(onClick = {
                        clipboard.setText(AnnotatedString(diagLogs.joinToString("\n")))
                        copiedLogs = true
                    }) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(NethrSpace.xs))
                        Text(if (copiedLogs) "Copied" else "Copy")
                    }
                    TextButton(onClick = {
                        onClearLogs()
                        copiedLogs = false
                    }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(NethrSpace.xs))
                        Text("Clear")
                    }
                }
            }
            MetricLine("USB Loopback (:55123)", if (connectionState.connected) "Connected (${connectionState.peerName})" else "Listening on 127.0.0.1:55123")
            MetricLine("NethrInputDaemon (:55129)", if (daemonActive) "Online" else "Standby")
            MetricLine("Overlay / Accessibility", "${if (hasOverlayPermission) "Overlay OK" else "Overlay Off"} · ${if (hasAccessibilityPermission) "A11y OK" else "A11y Off"}")
            Surface(
                shape = RoundedCornerShape(NethrSpace.radiusSm),
                color = NethrColors.CanvasBg,
                border = BorderStroke(1.dp, NethrColors.BorderSubtle),
                modifier = logBoxModifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .padding(NethrSpace.md)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(NethrSpace.xs)
                ) {
                    if (diagLogs.isEmpty()) {
                        Text("No diagnostic events recorded yet in this session.", style = MaterialTheme.typography.bodySmall)
                    } else {
                        diagLogs.asReversed().forEach { line ->
                            Text(line, style = NethrTypography.mono, color = NethrColors.TextSecondary)
                        }
                    }
                }
            }
        }
    }

    if (!devMode) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = if (isTallTablet) NethrSpace.xl else NethrSpace.lg, vertical = NethrSpace.md),
            verticalArrangement = Arrangement.spacedBy(NethrSpace.lg)
        ) {
            FileTransferCard(connected = connectionState.connected, transfers = transfers, onSendFiles = onSendFiles)
            Spacer(Modifier.height(NethrSpace.sm))
        }
        return
    }

    if (isTwoPane) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = NethrSpace.xl, vertical = NethrSpace.lg),
            horizontalArrangement = Arrangement.spacedBy(NethrSpace.lg)
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(NethrSpace.lg)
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
                .padding(horizontal = NethrSpace.xl, vertical = NethrSpace.lg),
            verticalArrangement = Arrangement.spacedBy(NethrSpace.lg)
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
                .padding(horizontal = NethrSpace.lg, vertical = NethrSpace.md),
            verticalArrangement = Arrangement.spacedBy(NethrSpace.lg)
        ) {
            FileTransferCard(connected = connectionState.connected, transfers = transfers, onSendFiles = onSendFiles)
            DiagnosticsCard()
            Spacer(Modifier.height(NethrSpace.sm))
        }
    }
}

@Composable
internal fun SettingsPageContent(
    devMode: Boolean,
    overlayFallbackPolicy: OverlayHostPolicy.OverlayFallbackPolicy,
    isTwoPane: Boolean,
    isTallTablet: Boolean,
    onDevModeChange: (Boolean) -> Unit,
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
            title = { Text("Reset Local Preferences?", fontWeight = FontWeight.Bold) },
            text = { Text("Disables Developer Mode, resets overlay fallback policy to Auto, and re-enables Setup onboarding.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmReset = false
                    onResetPreferences()
                }) {
                    Text("Reset", color = NethrColors.ErrorCrimson, fontWeight = FontWeight.Bold)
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
    fun ThemeInfoCard() {
        NethrCard(borderColor = NethrColors.BorderActive.copy(alpha = 0.6f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SectionHeader(Icons.Rounded.Layers, "Obsidian & Nether Portal")
                StatusPillBadge(
                    label = "ACTIVE",
                    dotColor = NethrColors.PortalGlow,
                    textColor = NethrColors.AccentPrimary,
                    borderColor = NethrColors.BorderActive
                )
            }
            Text(
                "Unified dark Obsidian & Nether Portal visual theme with Plus Jakarta Sans bold typography.",
                style = MaterialTheme.typography.bodySmall,
                color = NethrColors.TextSecondary
            )
        }
    }

    @Composable
    fun DeveloperModeCard() {
        NethrCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(NethrSpace.md),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Code,
                        contentDescription = null,
                        tint = if (devMode) NethrColors.AccentPrimary else NethrColors.TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text("Developer Mode", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Reveal ADB ports, daemon internals, raw logs, and overlay policy controls.",
                            style = MaterialTheme.typography.bodySmall,
                            color = NethrColors.TextSecondary
                        )
                    }
                }
                Spacer(Modifier.width(NethrSpace.sm))
                Switch(
                    checked = devMode,
                    onCheckedChange = onDevModeChange,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = NethrColors.AccentBtn,
                        uncheckedThumbColor = NethrColors.TextSecondary,
                        uncheckedTrackColor = NethrColors.Surface3
                    )
                )
            }
            if (devMode) {
                HorizontalDivider(color = NethrColors.BorderSubtle)
                OutlinedButton(
                    onClick = { onNavigate(NethrPage.TRANSFERS) },
                    shape = RoundedCornerShape(NethrSpace.radiusSm),
                    border = BorderStroke(1.dp, NethrColors.BorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Code, contentDescription = null, modifier = Modifier.size(16.dp), tint = NethrColors.AccentPrimary)
                    Spacer(Modifier.width(NethrSpace.sm))
                    Text("Open ADB Diagnostics & Session Logs", color = NethrColors.TextPrimary)
                }
            }
        }
    }

    @Composable
    fun OverlayPolicyCard() {
        NethrCard {
            SectionHeader(Icons.Rounded.Layers, "Overlay Fallback Policy")
            OverlayHostPolicy.OverlayFallbackPolicy.entries.forEach { policy ->
                val selected = overlayFallbackPolicy == policy
                Surface(
                    shape = RoundedCornerShape(NethrSpace.radiusSm),
                    color = NethrColors.Surface2,
                    border = BorderStroke(1.dp, if (selected) NethrColors.AccentPrimary else NethrColors.BorderSubtle),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOverlayPolicyChange(policy) }
                ) {
                    Row(
                        modifier = Modifier.padding(NethrSpace.md),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(policy.label, style = MaterialTheme.typography.labelLarge, color = NethrColors.TextPrimary)
                            Text(policy.summary, style = MaterialTheme.typography.bodySmall, color = NethrColors.TextSecondary)
                        }
                        if (selected) {
                            Spacer(Modifier.width(NethrSpace.sm))
                            Icon(Icons.Rounded.CheckCircle, contentDescription = "Selected", tint = NethrColors.AccentPrimary)
                        }
                    }
                }
            }
        }
    }

    @Composable
    fun ServiceAndPrivacyCard() {
        NethrCard {
            SectionHeader(Icons.Rounded.Shield, "Service, Setup & Privacy")
            OutlinedButton(
                onClick = onOpenNotificationSettings,
                shape = RoundedCornerShape(NethrSpace.radiusSm),
                border = BorderStroke(1.dp, NethrColors.BorderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.Notifications, contentDescription = null, modifier = Modifier.size(18.dp), tint = NethrColors.TextPrimary)
                Spacer(Modifier.width(NethrSpace.sm))
                Text("Android Notification Settings", color = NethrColors.TextPrimary)
            }
            OutlinedButton(
                onClick = onOpenOnboarding,
                shape = RoundedCornerShape(NethrSpace.radiusSm),
                border = BorderStroke(1.dp, NethrColors.BorderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.AutoMirrored.Rounded.HelpOutline, contentDescription = null, modifier = Modifier.size(18.dp), tint = NethrColors.TextPrimary)
                Spacer(Modifier.width(NethrSpace.sm))
                Text("Re-open Setup Guide", color = NethrColors.TextPrimary)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(NethrSpace.sm)
            ) {
                OutlinedButton(
                    onClick = { onNavigate(NethrPage.ABOUT) },
                    shape = RoundedCornerShape(NethrSpace.radiusSm),
                    border = BorderStroke(1.dp, NethrColors.BorderSubtle),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Info, contentDescription = null, modifier = Modifier.size(16.dp), tint = NethrColors.TextPrimary)
                    Spacer(Modifier.width(NethrSpace.xs))
                    Text("About", color = NethrColors.TextPrimary)
                }
                OutlinedButton(
                    onClick = { onNavigate(NethrPage.PRIVACY) },
                    shape = RoundedCornerShape(NethrSpace.radiusSm),
                    border = BorderStroke(1.dp, NethrColors.BorderSubtle),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.PrivacyTip, contentDescription = null, modifier = Modifier.size(16.dp), tint = NethrColors.TextPrimary)
                    Spacer(Modifier.width(NethrSpace.xs))
                    Text("Privacy", color = NethrColors.TextPrimary)
                }
            }
            OutlinedButton(
                onClick = { confirmReset = true },
                shape = RoundedCornerShape(NethrSpace.radiusSm),
                border = BorderStroke(1.dp, NethrColors.ErrorCrimson.copy(alpha = 0.6f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = NethrColors.ErrorCrimson),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(NethrSpace.sm))
                Text("Reset Local Preferences", fontWeight = FontWeight.SemiBold)
            }
        }
    }

    if (isTwoPane) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = NethrSpace.xl, vertical = NethrSpace.lg),
            horizontalArrangement = Arrangement.spacedBy(NethrSpace.lg)
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(NethrSpace.lg)
            ) {
                ThemeInfoCard()
                DeveloperModeCard()
                if (devMode) {
                    OverlayPolicyCard()
                }
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(NethrSpace.lg)
            ) {
                ServiceAndPrivacyCard()
            }
        }
    } else if (isTallTablet) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = NethrSpace.xl, vertical = NethrSpace.lg),
            verticalArrangement = Arrangement.spacedBy(NethrSpace.lg)
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(NethrSpace.lg)
            ) {
                ThemeInfoCard()
                DeveloperModeCard()
                if (devMode) {
                    OverlayPolicyCard()
                }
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
                .padding(horizontal = NethrSpace.lg, vertical = NethrSpace.md),
            verticalArrangement = Arrangement.spacedBy(NethrSpace.lg)
        ) {
            ThemeInfoCard()
            DeveloperModeCard()
            if (devMode) {
                OverlayPolicyCard()
            }
            ServiceAndPrivacyCard()
            Spacer(Modifier.height(NethrSpace.sm))
        }
    }
}

@Composable
internal fun AboutHelpPageContent(
    devMode: Boolean,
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
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(NethrSpace.md)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_nethrlink_logo),
                    contentDescription = "NethrLink",
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(NethrSpace.radiusSm))
                )
                Column {
                    Text("NethrLink Android Companion", style = MaterialTheme.typography.titleMedium)
                    Text("v${NethrLinks.APP_VERSION} · Wired USB Input Bridge", style = MaterialTheme.typography.bodySmall)
                }
            }
            MetricLine("Version", "${NethrLinks.APP_VERSION} (versionCode ${NethrLinks.VERSION_CODE})")
            MetricLine(
                "Transport",
                if (devMode) "Wired USB / ADB (127.0.0.1:55123)" else "Wired-only USB Cable"
            )
            MetricLine("Maintainer", "Ajay Carlos (${NethrLinks.MAINTAINER_EMAIL})")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(NethrSpace.sm)
            ) {
                Button(
                    onClick = onOpenPrivacy,
                    shape = RoundedCornerShape(NethrSpace.radiusSm),
                    colors = ButtonDefaults.buttonColors(containerColor = NethrColors.AccentBtn),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.PrivacyTip, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color.White)
                    Spacer(Modifier.width(NethrSpace.xs))
                    Text("Privacy Policy", color = Color.White)
                }
                OutlinedButton(
                    onClick = onOpenQr,
                    shape = RoundedCornerShape(NethrSpace.radiusSm),
                    border = BorderStroke(1.dp, NethrColors.BorderSubtle),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.QrCode2, contentDescription = null, modifier = Modifier.size(16.dp), tint = NethrColors.TextPrimary)
                    Spacer(Modifier.width(NethrSpace.xs))
                    Text("Desktop QR", color = NethrColors.TextPrimary)
                }
            }
        }
    }

    @Composable
    fun PlatformGuideCard() {
        NethrCard {
            SectionHeader(Icons.Rounded.Usb, "Wired-Only USB Setup Guide")
            Text("Android 10 (API 29):", style = MaterialTheme.typography.labelLarge, color = NethrColors.TextPrimary)
            Text(
                "Enable Developer Options and USB Debugging, then grant Display over other apps + Accessibility. The active session notification clears automatically on Disconnect or USB unplug.",
                style = MaterialTheme.typography.bodySmall,
                color = NethrColors.TextSecondary
            )
            HorizontalDivider(color = NethrColors.BorderSubtle)
            Text("Android 13–16 (One UI / SM-X115):", style = MaterialTheme.typography.labelLarge, color = NethrColors.TextPrimary)
            Text(
                "For sideloaded APKs showing 'Controlled by restricted setting', tap OK -> Open App Info -> More (top-right) -> Allow restricted settings -> authenticate -> enable NethrLink Input Service.",
                style = MaterialTheme.typography.bodySmall,
                color = NethrColors.TextSecondary
            )
            OutlinedButton(
                onClick = onOpenOnboarding,
                shape = RoundedCornerShape(NethrSpace.radiusSm),
                border = BorderStroke(1.dp, NethrColors.BorderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.AutoMirrored.Rounded.HelpOutline, contentDescription = null, modifier = Modifier.size(16.dp), tint = NethrColors.TextPrimary)
                Spacer(Modifier.width(NethrSpace.sm))
                Text("Launch Interactive Setup Guide", color = NethrColors.TextPrimary)
            }
        }
    }

    @Composable
    fun LicensesCard() {
        NethrCard {
            SectionHeader(Icons.Rounded.Info, "Open-Source Notices", tint = NethrColors.TextSecondary)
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
                shape = RoundedCornerShape(NethrSpace.radiusSm),
                border = BorderStroke(1.dp, NethrColors.BorderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp), tint = NethrColors.TextPrimary)
                Spacer(Modifier.width(NethrSpace.sm))
                Text("Open GitHub Repository", color = NethrColors.TextPrimary)
            }
        }
    }

    if (isTwoPane) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = NethrSpace.xl, vertical = NethrSpace.lg),
            horizontalArrangement = Arrangement.spacedBy(NethrSpace.lg)
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(NethrSpace.lg)
            ) {
                VersionCard()
                LicensesCard()
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(NethrSpace.lg)
            ) {
                PlatformGuideCard()
            }
        }
    } else if (isTallTablet) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = NethrSpace.xl, vertical = NethrSpace.lg),
            verticalArrangement = Arrangement.spacedBy(NethrSpace.lg)
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(NethrSpace.lg)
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
                .padding(horizontal = NethrSpace.lg, vertical = NethrSpace.md),
            verticalArrangement = Arrangement.spacedBy(NethrSpace.lg)
        ) {
            VersionCard()
            PlatformGuideCard()
            LicensesCard()
            Spacer(Modifier.height(NethrSpace.sm))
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
    fun PolicyCard(icon: ImageVector, title: String, body: String) {
        NethrCard {
            SectionHeader(icon, title)
            Text(body, style = MaterialTheme.typography.bodySmall, color = NethrColors.TextSecondary)
        }
    }

    @Composable
    fun PolicyActionsCard() {
        NethrCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(NethrSpace.sm)
            ) {
                OutlinedButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(summaryText))
                        copiedPolicy = true
                    },
                    shape = RoundedCornerShape(NethrSpace.radiusSm),
                    border = BorderStroke(1.dp, NethrColors.BorderSubtle),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp), tint = NethrColors.TextPrimary)
                    Spacer(Modifier.width(NethrSpace.xs))
                    Text(if (copiedPolicy) "Copied!" else "Copy Policy", color = NethrColors.TextPrimary)
                }
                OutlinedButton(
                    onClick = { runCatching { uriHandler.openUri(NethrLinks.PRIVACY_POLICY_URL) } },
                    shape = RoundedCornerShape(NethrSpace.radiusSm),
                    border = BorderStroke(1.dp, NethrColors.BorderSubtle),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp), tint = NethrColors.TextPrimary)
                    Spacer(Modifier.width(NethrSpace.xs))
                    Text("PRIVACY.md", color = NethrColors.TextPrimary)
                }
            }
            OutlinedButton(
                onClick = onResetPreferences,
                shape = RoundedCornerShape(NethrSpace.radiusSm),
                border = BorderStroke(1.dp, NethrColors.ErrorCrimson.copy(alpha = 0.55f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = NethrColors.ErrorCrimson),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(NethrSpace.sm))
                Text("Reset Local Preferences", fontWeight = FontWeight.SemiBold)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = if (isTallTablet) NethrSpace.xl else NethrSpace.lg, vertical = NethrSpace.md),
        verticalArrangement = Arrangement.spacedBy(NethrSpace.md)
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(NethrSpace.md)
        ) {
            NethrCard(borderColor = NethrColors.SuccessEmerald.copy(alpha = 0.45f)) {
                SectionHeader(Icons.Rounded.PrivacyTip, "NethrLink Privacy Policy", tint = NethrColors.SuccessEmerald)
                Text(
                    "Wired-Only USB / ADB · Zero Cloud Relay · Zero Ads or Tracking",
                    style = MaterialTheme.typography.labelLarge,
                    color = NethrColors.SuccessEmerald
                )
                Text("Effective Date: December 30, 2026 · v${NethrLinks.APP_VERSION} (versionCode ${NethrLinks.VERSION_CODE})", style = MaterialTheme.typography.bodySmall)
            }
            PolicyCard(
                Icons.Rounded.Usb,
                "1. Wired-Only USB / ADB Operation",
                "NethrLink communicates exclusively over a local USB cable using ADB loopback port forwarding (127.0.0.1:55123 and optional input daemon 127.0.0.1:55129). It does not contact cloud relays, require accounts, show ads, or embed third-party analytics SDKs."
            )
            PolicyCard(
                Icons.Rounded.Shield,
                "2. Accessibility & Overlay Permissions",
                "• NethrLink Input Service (Accessibility): Converts pointer clicks, drags, scrolls, nav-bar gestures, and keyboard events from your USB-connected PC into local Android input. It never reads, logs, or transmits screen contents or passwords.\n" +
                    "• Display Over Other Apps (SYSTEM_ALERT_WINDOW): Draws only the local virtual cursor arrow when the Accessibility overlay layer is unavailable or blocked."
            )
            PolicyCard(
                Icons.Rounded.Folder,
                "3. File Transfers & Local Storage",
                "Clipboard text syncs only during an active wired session when enabled on Desktop. Files sent or received over USB save locally to Downloads/NethrLink. App preferences (onboarding_completed, dev_mode, overlay_fallback_policy) live locally in SharedPreferences and diagnostic logs remain in memory only."
            )
            PolicyCard(
                Icons.Rounded.Info,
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
        Spacer(Modifier.width(NethrSpace.sm))
        Text(
            text = value,
            style = NethrTypography.mono,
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
        SectionHeader(Icons.Rounded.Code, "ADB & Daemon Internals")
        MetricLine("USB Session", if (connected) "Active" else "Standby")
        MetricLine("Loopback Port", ":55123 (127.0.0.1)")
        MetricLine("NethrInputDaemon (:55129)", if (adbBridgeActive) "Online" else "Standby")
        MetricLine("Overlay / Accessibility", "${if (hasOverlay) "OK" else "Pending"} / ${if (hasAccessibility) "OK" else "Pending"}")
        OutlinedButton(
            onClick = onOpenDiagnostics,
            shape = RoundedCornerShape(NethrSpace.radiusSm),
            border = BorderStroke(1.dp, NethrColors.BorderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Rounded.Code, contentDescription = null, modifier = Modifier.size(16.dp), tint = NethrColors.TextPrimary)
            Spacer(Modifier.width(NethrSpace.sm))
            Text("Open Transfers & Logs", color = NethrColors.TextPrimary)
        }
    }
}

@Composable
internal fun ConnectionHeroCard(
    connectionState: ConnectionUiState,
    devMode: Boolean,
    onDisconnect: () -> Unit,
    onSendFiles: () -> Unit,
    onOpenGestures: () -> Unit
) {
    val isErrorStatus = !connectionState.connected && (
        connectionState.statusMessage.contains("failed", ignoreCase = true) ||
            connectionState.statusMessage.contains("lost", ignoreCase = true)
        )

    val borderColor = when {
        connectionState.connected -> NethrColors.PortalGlow
        isErrorStatus -> NethrColors.ErrorCrimson.copy(alpha = 0.85f)
        else -> NethrColors.BorderActive
    }

    val subtitleText = when {
        connectionState.connected && devMode -> connectionState.transportLabel
        connectionState.connected -> "Active wired USB session"
        devMode -> "Waiting on USB ADB (:55123)"
        else -> "Plug in a USB cable to connect with your PC"
    }

    val detailText = when {
        connectionState.connected -> connectionState.statusMessage
        isErrorStatus -> connectionState.statusMessage
        devMode -> connectionState.statusMessage
        else -> "Keep this app open and click Connect on NethrLink Desktop."
    }

    Surface(
        shape = RoundedCornerShape(NethrSpace.radiusLg),
        color = NethrColors.PortalDeep,
        border = BorderStroke(1.5.dp, borderColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        NetherPortalBackdrop(
            modifier = Modifier.fillMaxWidth(),
            activeGlow = connectionState.connected
        ) {
            Column(
                modifier = Modifier.padding(NethrSpace.lg),
                verticalArrangement = Arrangement.spacedBy(NethrSpace.md)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "WORKSPACE:",
                        style = NethrTypography.portalOverline
                    )
                    StatusPillBadge(
                        label = when {
                            connectionState.connected -> "CONNECTED"
                            isErrorStatus -> "RETRY"
                            else -> "READY"
                        },
                        dotColor = when {
                            connectionState.connected -> NethrColors.SuccessEmerald
                            isErrorStatus -> NethrColors.ErrorCrimson
                            else -> NethrColors.AccentPrimary
                        },
                        textColor = when {
                            connectionState.connected -> NethrColors.SuccessEmerald
                            isErrorStatus -> NethrColors.ErrorCrimson
                            else -> Color.White
                        },
                        borderColor = when {
                            connectionState.connected -> NethrColors.SuccessEmerald.copy(alpha = 0.6f)
                            isErrorStatus -> NethrColors.ErrorCrimson.copy(alpha = 0.6f)
                            else -> NethrColors.BorderActive
                        }
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = when {
                            connectionState.connected && connectionState.peerName.isNotBlank() ->
                                "Connected to ${connectionState.peerName} via USB"
                            connectionState.connected -> "Connected over USB"
                            else -> "Ready for USB Connection"
                        },
                        style = NethrTypography.portalHeadline,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitleText,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            color = NethrColors.TextSecondary,
                            shadow = Shadow(
                                color = Color(0xE005020A),
                                offset = Offset(0f, 2f),
                                blurRadius = 4f
                            )
                        )
                    )
                }

                Text(
                    text = detailText,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontWeight = FontWeight.Medium,
                        color = when {
                            isErrorStatus -> NethrColors.ErrorCrimson
                            connectionState.connected -> NethrColors.SuccessEmerald
                            else -> NethrColors.TextSecondary
                        },
                        shadow = Shadow(
                            color = Color(0xD905020A),
                            offset = Offset(0f, 1.5f),
                            blurRadius = 3f
                        )
                    )
                )

                if (connectionState.connected) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(NethrSpace.sm)
                    ) {
                        Button(
                            onClick = onSendFiles,
                            shape = RoundedCornerShape(NethrSpace.radiusSm),
                            colors = ButtonDefaults.buttonColors(containerColor = NethrColors.AccentBtn),
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                        ) {
                            Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color.White)
                            Spacer(Modifier.width(NethrSpace.xs))
                            Text("Send Files", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = onDisconnect,
                            shape = RoundedCornerShape(NethrSpace.radiusSm),
                            border = BorderStroke(1.dp, NethrColors.ErrorCrimson.copy(alpha = 0.75f)),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = Color(0xB8180B18),
                                contentColor = NethrColors.ErrorCrimson
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                        ) {
                            Icon(Icons.Rounded.LinkOff, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(NethrSpace.xs))
                            Text("Disconnect", fontWeight = FontWeight.Bold)
                        }
                    }
                } else {
                    OutlinedButton(
                        onClick = onOpenGestures,
                        shape = RoundedCornerShape(NethrSpace.radiusSm),
                        border = BorderStroke(1.dp, NethrColors.AccentPrimary.copy(alpha = 0.65f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = Color(0xA6140924),
                            contentColor = Color.White
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.TouchApp, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color.White)
                        Spacer(Modifier.width(NethrSpace.sm))
                        Text("View Controls & Gestures", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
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
        SectionHeader(Icons.Rounded.Folder, "File Sharing", tint = NethrColors.AccentPrimary)
        Text(
            text = "Received files save to Downloads/NethrLink. Share from any app via Android Share -> NethrLink.",
            style = MaterialTheme.typography.bodySmall,
            color = NethrColors.TextSecondary
        )
        Button(
            onClick = onSendFiles,
            enabled = connected,
            shape = RoundedCornerShape(NethrSpace.radiusSm),
            colors = ButtonDefaults.buttonColors(
                containerColor = NethrColors.AccentBtn,
                contentColor = Color.White,
                disabledContainerColor = NethrColors.Surface2,
                disabledContentColor = NethrColors.TextMuted
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
        ) {
            Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(NethrSpace.sm))
            Text(
                if (connected) "Send Files to PC" else "Connect via USB to Send Files",
                fontWeight = FontWeight.SemiBold
            )
        }
        if (transfers.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(NethrSpace.radiusSm),
                color = NethrColors.Surface2,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "No file transfers in this session yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = NethrColors.TextMuted,
                    modifier = Modifier.padding(NethrSpace.md)
                )
            }
        } else {
            transfers.take(6).forEach { tx ->
                Surface(
                    shape = RoundedCornerShape(NethrSpace.radiusSm),
                    color = NethrColors.Surface2,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(NethrSpace.md),
                        verticalArrangement = Arrangement.spacedBy(NethrSpace.xs)
                    ) {
                        val arrow = when {
                            tx.direction == TransferDirection.OUTGOING && tx.completed -> "Sent"
                            tx.direction == TransferDirection.OUTGOING -> "Sending"
                            tx.completed -> "Received"
                            else -> "Incoming"
                        }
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
                            Spacer(Modifier.width(NethrSpace.sm))
                            Text(arrow, style = NethrTypography.mono, color = NethrColors.TextMuted)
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
        shape = RoundedCornerShape(NethrSpace.radiusMd),
        color = NethrColors.Surface1,
        border = BorderStroke(1.dp, NethrColors.BorderSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenQr)
    ) {
        Row(
            modifier = Modifier.padding(NethrSpace.lg),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(NethrSpace.md)
        ) {
            Surface(
                shape = RoundedCornerShape(NethrSpace.radiusSm),
                color = NethrColors.Surface2,
                border = BorderStroke(1.dp, NethrColors.BorderSubtle),
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.QrCode2, contentDescription = null, tint = NethrColors.AccentPrimary, modifier = Modifier.size(20.dp))
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Get NethrLink Desktop", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Open the QR code to download NethrLink for Windows or Linux.",
                    style = MaterialTheme.typography.bodySmall,
                    color = NethrColors.TextSecondary
                )
            }
        }
    }
}
