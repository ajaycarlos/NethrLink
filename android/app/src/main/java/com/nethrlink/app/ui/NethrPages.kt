package com.nethrlink.app.ui

import android.graphics.Bitmap
import android.os.Build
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
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import com.nethrlink.app.proto.NethrProto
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
import androidx.compose.material.icons.rounded.History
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
import com.nethrlink.app.net.TransferHistoryEntry
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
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
    TRANSFERS("Transfers", "Transfers", Icons.Rounded.Folder, true),
    INPUT("Input & Gestures", "Input", Icons.Rounded.TouchApp, true),
    CURSOR("Cursor", "Cursor", Icons.Rounded.Mouse, false),
    SETTINGS("Settings", "Settings", Icons.Rounded.Settings, true),
    PRIVACY("Privacy Policy", "Privacy", Icons.Rounded.PrivacyTip, false),
    ABOUT("About", "About", Icons.Rounded.Info, false);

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
            verticalAlignment = Alignment.CenterVertically
        ) {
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
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val bounds = remember(
        connectionState.connected,
        configuration.orientation,
        configuration.screenWidthDp,
        configuration.screenHeightDp,
        configuration.densityDpi
    ) {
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
                        text = if (connectionState.connected && connectionState.peerName.isNotBlank()) {
                            "${connectionState.peerName} <-> ${Build.MODEL} (${bounds.widthPx}x${bounds.heightPx})"
                        } else {
                            "PC Host <-> ${Build.MODEL} (${bounds.widthPx}x${bounds.heightPx})"
                        },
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
    isTallTablet: Boolean,
    cursorStyle: NethrProto.CursorStylePayload = NethrProto.CursorStylePayload(),
    onNavigate: (NethrPage) -> Unit = {}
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
                    "Input Service",
                    if (hasAccessibilityPermission) "Active" else "Not Enabled"
                )
                MetricLine(
                    "Fast Input Bridge",
                    if (adbDaemonReady) "Online" else "Standby (Touch fallback)"
                )
            }
            Text(
                "Smooth scrolling, edge navigation, and keyboard shortcuts adapt automatically to your apps.",
                style = MaterialTheme.typography.bodySmall,
                color = NethrColors.TextSecondary
            )
            HorizontalDivider(color = NethrColors.BorderSubtle)
            OutlinedButton(
                onClick = { onNavigate(NethrPage.CURSOR) },
                shape = RoundedCornerShape(NethrSpace.radiusSm),
                border = BorderStroke(1.dp, NethrColors.BorderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(Color(cursorStyle.fillArgb))
                        .border(1.5.dp, Color(cursorStyle.borderArgb), CircleShape)
                )
                Spacer(Modifier.width(NethrSpace.sm))
                Text("Customize Cursor Color", color = NethrColors.TextPrimary, fontWeight = FontWeight.SemiBold)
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
                    .fillMaxHeight(),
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
    transferHistory: List<TransferHistoryEntry> = emptyList(),
    diagLogs: List<String>,
    hasOverlayPermission: Boolean,
    hasAccessibilityPermission: Boolean,
    devMode: Boolean,
    isTwoPane: Boolean,
    isTallTablet: Boolean,
    onSendFiles: () -> Unit,
    onRevealFile: (FileTransferProgress) -> Unit = {},
    onOpenFile: (FileTransferProgress) -> Unit = {},
    onDeleteTransfer: (FileTransferProgress) -> Unit = {},
    onClearTransferHistory: () -> Unit = {},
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
            MetricLine("Input Relay (:55129)", if (daemonActive) "Online" else "Standby")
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
                .then(if (transfers.size > 4) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .padding(horizontal = if (isTallTablet) NethrSpace.xl else NethrSpace.lg, vertical = NethrSpace.md),
            verticalArrangement = Arrangement.spacedBy(NethrSpace.lg)
        ) {
            FileTransferCard(
                connected = connectionState.connected,
                transfers = transfers,
                transferHistory = transferHistory,
                onSendFiles = onSendFiles,
                onRevealFile = onRevealFile,
                onOpenFile = onOpenFile,
                onDeleteTransfer = onDeleteTransfer,
                onClearTransferHistory = onClearTransferHistory
            )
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
                FileTransferCard(
                    connected = connectionState.connected,
                    transfers = transfers,
                    transferHistory = transferHistory,
                    onSendFiles = onSendFiles,
                    onRevealFile = onRevealFile,
                    onOpenFile = onOpenFile,
                    onDeleteTransfer = onDeleteTransfer,
                    onClearTransferHistory = onClearTransferHistory
                )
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
            FileTransferCard(
                connected = connectionState.connected,
                transfers = transfers,
                transferHistory = transferHistory,
                onSendFiles = onSendFiles,
                onRevealFile = onRevealFile,
                onOpenFile = onOpenFile,
                onDeleteTransfer = onDeleteTransfer,
                onClearTransferHistory = onClearTransferHistory
            )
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
            FileTransferCard(
                connected = connectionState.connected,
                transfers = transfers,
                transferHistory = transferHistory,
                onSendFiles = onSendFiles,
                onRevealFile = onRevealFile,
                onOpenFile = onOpenFile,
                onDeleteTransfer = onDeleteTransfer,
                onClearTransferHistory = onClearTransferHistory
            )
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
            text = { Text("This turns off Developer Mode, sets the pointer overlay back to Auto, and shows the Setup Guide again.") },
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
                    textColor = NethrColors.AccentPrimary,
                    borderColor = NethrColors.BorderActive
                )
            }
            Text(
                "Dark interface tuned for comfortable side-by-side PC and tablet use.",
                style = MaterialTheme.typography.bodySmall,
                color = NethrColors.TextSecondary
            )
            HorizontalDivider(color = NethrColors.BorderSubtle)
            OutlinedButton(
                onClick = { onNavigate(NethrPage.CURSOR) },
                shape = RoundedCornerShape(NethrSpace.radiusSm),
                border = BorderStroke(1.dp, NethrColors.BorderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.Mouse, contentDescription = null, modifier = Modifier.size(16.dp), tint = NethrColors.AccentPrimary)
                Spacer(Modifier.width(NethrSpace.sm))
                Text("Cursor Color & Preview", color = NethrColors.TextPrimary)
            }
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
                            "Show connection ports, background service details, logs, and overlay options.",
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
                    Text("Open Connection & Session Logs", color = NethrColors.TextPrimary)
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
                Text("Notifications", color = NethrColors.TextPrimary)
            }
            OutlinedButton(
                onClick = onOpenOnboarding,
                shape = RoundedCornerShape(NethrSpace.radiusSm),
                border = BorderStroke(1.dp, NethrColors.BorderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.AutoMirrored.Rounded.HelpOutline, contentDescription = null, modifier = Modifier.size(18.dp), tint = NethrColors.TextPrimary)
                Spacer(Modifier.width(NethrSpace.sm))
                Text("Setup Guide", color = NethrColors.TextPrimary)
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
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(NethrSpace.md)
            ) {
                ThemeInfoCard()
                DeveloperModeCard()
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(NethrSpace.md)
            ) {
                ServiceAndPrivacyCard()
                if (devMode) {
                    OverlayPolicyCard()
                }
            }
        }
    } else if (isTallTablet) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = NethrSpace.xl, vertical = NethrSpace.lg),
            verticalArrangement = Arrangement.spacedBy(NethrSpace.md)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(NethrSpace.md)
            ) {
                ThemeInfoCard()
                DeveloperModeCard()
                if (devMode) {
                    OverlayPolicyCard()
                }
                ServiceAndPrivacyCard()
            }
            NethrCard {
                MetricLine("App Version", "NethrLink ${NethrLinks.APP_VERSION}")
                MetricLine("Storage", "Saved only on this device (no cloud sync)")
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
internal fun AboutPageContent(
    devMode: Boolean,
    isTwoPane: Boolean,
    isTallTablet: Boolean,
    onOpenQr: () -> Unit,
    onOpenOnboarding: () -> Unit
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
                        .size(44.dp)
                        .clip(RoundedCornerShape(NethrSpace.radiusSm))
                )
                Column {
                    Text("NethrLink", style = MaterialTheme.typography.titleMedium)
                    Text("Version ${NethrLinks.APP_VERSION} · Wired USB Companion", style = MaterialTheme.typography.bodySmall)
                }
            }
            MetricLine("Version", NethrLinks.APP_VERSION)
            MetricLine(
                "Connection",
                if (devMode) "USB Cable (port 55123)" else "Wired USB Cable"
            )
            MetricLine("Maintainer", "ajaycarlos")
            OutlinedButton(
                onClick = onOpenQr,
                shape = RoundedCornerShape(NethrSpace.radiusSm),
                border = BorderStroke(1.dp, NethrColors.BorderActive),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.QrCode2, contentDescription = null, modifier = Modifier.size(16.dp), tint = NethrColors.AccentPrimary)
                Spacer(Modifier.width(NethrSpace.xs))
                Text("Get Desktop App QR", color = NethrColors.TextPrimary)
            }
        }
    }

    @Composable
    fun PlatformGuideCard() {
        NethrCard {
            SectionHeader(Icons.Rounded.Usb, "Quick USB Setup Guide")
            Text("First-Time USB Setup", style = MaterialTheme.typography.labelLarge, color = NethrColors.TextPrimary)
            Text(
                "Turn on USB debugging, allow the pointer overlay, and enable NethrLink Input Service. The active notification clears as soon as you disconnect.",
                style = MaterialTheme.typography.bodySmall,
                color = NethrColors.TextSecondary
            )
            HorizontalDivider(color = NethrColors.BorderSubtle)
            Text("Android 13 and Newer", style = MaterialTheme.typography.labelLarge, color = NethrColors.TextPrimary)
            Text(
                "If Android blocks Accessibility for a manually installed app, open App Info, tap the top-right menu, and choose Allow restricted settings.",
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
                Text("Open Guided Setup", color = NethrColors.TextPrimary)
            }
        }
    }

    @Composable
    fun LicensesCard() {
        NethrCard {
            SectionHeader(Icons.Rounded.Info, "Open-Source Libraries", tint = NethrColors.TextSecondary)
            Text(
                "Built with Jetpack Compose, Kotlin, ZXing QR, SDL2, and Dear ImGui under open-source licenses.",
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
                Text("View Source on GitHub", color = NethrColors.TextPrimary)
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
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(NethrSpace.md)
            ) {
                VersionCard()
                LicensesCard()
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(NethrSpace.md)
            ) {
                PlatformGuideCard()
            }
        }
    } else if (isTallTablet) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = NethrSpace.xl, vertical = NethrSpace.lg),
            verticalArrangement = Arrangement.spacedBy(NethrSpace.md)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(NethrSpace.md)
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
    isTwoPane: Boolean,
    isTallTablet: Boolean,
    onResetPreferences: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val uriHandler = LocalUriHandler.current
    var copiedPolicy by remember { mutableStateOf(false) }

    val summaryText = remember {
        """
        NethrLink Privacy Policy (Effective December 30, 2026)
        1. Wired USB Only: Runs directly between your computer and Android device over USB. No cloud servers, ads, or analytics.
        2. Accessibility Permission: Turns cursor moves, clicks, scrolls, and typing from your computer into Android actions. Never reads or sends screen contents or passwords.
        3. Screen Overlay Permission: Used only to draw the mouse cursor icon over apps.
        4. Clipboard & Files: Clipboard sync runs only during an active connection when enabled. Received files save to Downloads/NethrLink.
        5. Local Storage: Settings and recent logs stay on this device and can be reset anytime.
        6. Maintainer: ajaycarlos (${NethrLinks.MAINTAINER_EMAIL}) - ${NethrLinks.PRIVACY_POLICY_URL}
        """.trimIndent()
    }

    @Composable
    fun PolicyHeaderCard() {
        NethrCard(borderColor = NethrColors.SuccessEmerald.copy(alpha = 0.45f)) {
            SectionHeader(Icons.Rounded.PrivacyTip, "Privacy Policy", tint = NethrColors.SuccessEmerald)
            Text(
                "Wired USB Only · No Cloud Servers · No Tracking or Ads",
                style = MaterialTheme.typography.labelLarge,
                color = NethrColors.SuccessEmerald
            )
            Text("Effective December 30, 2026 · NethrLink ${NethrLinks.APP_VERSION}", style = MaterialTheme.typography.bodySmall)
        }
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
                    Text("View Online", color = NethrColors.TextPrimary)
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

    if (isTwoPane) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = NethrSpace.xl, vertical = NethrSpace.md),
            horizontalArrangement = Arrangement.spacedBy(NethrSpace.lg)
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(NethrSpace.md)
            ) {
                PolicyHeaderCard()
                PolicyCard(
                    Icons.Rounded.Usb,
                    "1. Wired USB Connection Only",
                    "NethrLink talks only over your local USB cable. It never connects to cloud servers, requires an account, or uses analytics SDKs."
                )
                PolicyCard(
                    Icons.Rounded.Shield,
                    "2. Input & Pointer Permissions",
                    "Accessibility turns PC pointer moves, clicks, scrolls, and typing into local taps and swipes without reading passwords. Screen overlay draws only the cursor."
                )
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(NethrSpace.md)
            ) {
                PolicyCard(
                    Icons.Rounded.Folder,
                    "3. Clipboard & File Storage",
                    "Clipboard syncs only while connected when turned on from Desktop. Incoming files save locally to Downloads/NethrLink and settings stay on this device."
                )
                PolicyCard(
                    Icons.Rounded.Info,
                    "4. Maintainer",
                    "Maintainer: ajaycarlos (${NethrLinks.MAINTAINER_EMAIL})\nRepository: ${NethrLinks.REPOSITORY_URL}"
                )
                PolicyActionsCard()
            }
        }
    } else if (isTallTablet) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = NethrSpace.xl, vertical = NethrSpace.md),
            verticalArrangement = Arrangement.spacedBy(NethrSpace.md)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(NethrSpace.md)
            ) {
                PolicyHeaderCard()
                PolicyCard(
                    Icons.Rounded.Usb,
                    "1. Wired USB Connection Only",
                    "NethrLink talks only over your local USB cable. It never connects to cloud servers, requires an account, or uses analytics SDKs."
                )
                PolicyCard(
                    Icons.Rounded.Shield,
                    "2. Input & Pointer Permissions",
                    "Accessibility turns PC pointer moves, clicks, scrolls, and typing into local taps and swipes without reading passwords. Screen overlay draws only the cursor."
                )
                PolicyCard(
                    Icons.Rounded.Folder,
                    "3. Clipboard & File Storage",
                    "Clipboard syncs only while connected when turned on from Desktop. Incoming files save locally to Downloads/NethrLink and settings stay on this device."
                )
                PolicyCard(
                    Icons.Rounded.Info,
                    "4. Maintainer",
                    "Maintainer: ajaycarlos (${NethrLinks.MAINTAINER_EMAIL})\nRepository: ${NethrLinks.REPOSITORY_URL}"
                )
            }
            PolicyActionsCard()
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = NethrSpace.lg, vertical = NethrSpace.md),
            verticalArrangement = Arrangement.spacedBy(NethrSpace.md)
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(NethrSpace.md)
            ) {
                PolicyHeaderCard()
                PolicyCard(
                    Icons.Rounded.Usb,
                    "1. Wired USB Connection Only",
                    "NethrLink talks only over your local USB cable. It never connects to cloud servers, requires an account, or uses analytics SDKs."
                )
                PolicyCard(
                    Icons.Rounded.Shield,
                    "2. Input & Pointer Permissions",
                    "Accessibility turns PC pointer moves, clicks, scrolls, and typing into local taps and swipes without reading passwords. Screen overlay draws only the cursor."
                )
                PolicyCard(
                    Icons.Rounded.Folder,
                    "3. Clipboard & File Storage",
                    "Clipboard syncs only while connected when turned on from Desktop. Incoming files save locally to Downloads/NethrLink and settings stay on this device."
                )
                PolicyCard(
                    Icons.Rounded.Info,
                    "4. Maintainer",
                    "Maintainer: ajaycarlos (${NethrLinks.MAINTAINER_EMAIL})\nRepository: ${NethrLinks.REPOSITORY_URL}"
                )
            }
            PolicyActionsCard()
        }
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
        SectionHeader(Icons.Rounded.Code, "Service Internals")
        MetricLine("USB Session", if (connected) "Active" else "Standby")
        MetricLine("Loopback Port", ":55123 (127.0.0.1)")
        MetricLine("Input Relay (:55129)", if (adbBridgeActive) "Online" else "Standby")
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
    val localDeviceName = Build.MODEL?.takeIf { it.isNotBlank() } ?: "Android Device"
    val isConnectingStatus = !connectionState.connected && (
        connectionState.transportLabel.contains("Reconnect", ignoreCase = true) ||
            connectionState.statusMessage.contains("Connecting", ignoreCase = true)
        )
    val isErrorStatus = !connectionState.connected && (
        connectionState.statusMessage.contains("failed", ignoreCase = true) ||
            connectionState.statusMessage.contains("error", ignoreCase = true) ||
            connectionState.statusMessage.contains("lost", ignoreCase = true)
        )

    val borderColor = when {
        connectionState.connected -> NethrColors.PortalGlow
        isErrorStatus -> NethrColors.ErrorCrimson.copy(alpha = 0.85f)
        isConnectingStatus -> NethrColors.WarningAmber.copy(alpha = 0.8f)
        else -> NethrColors.BorderActive
    }

    val subtitleText = when {
        connectionState.connected && devMode -> "$localDeviceName · ${connectionState.transportLabel}"
        connectionState.connected -> "$localDeviceName · Active wired USB session"
        isConnectingStatus -> "$localDeviceName · Linking over USB"
        devMode -> "$localDeviceName · Waiting on USB (:55123)"
        else -> "$localDeviceName · Plug in a USB cable to connect with your PC"
    }

    val detailText = when {
        connectionState.connected -> connectionState.statusMessage
        isErrorStatus || isConnectingStatus -> connectionState.statusMessage
        devMode -> connectionState.statusMessage
        else -> "Keep this app open and click Connect in NethrLink Desktop."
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
                Text(
                    text = "WORKSPACE · ${localDeviceName.uppercase()}",
                    style = NethrTypography.portalOverline
                )

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = when {
                            connectionState.connected && connectionState.peerName.isNotBlank() ->
                                "Connected to ${connectionState.peerName}"
                            connectionState.connected -> "$localDeviceName Connected"
                            isConnectingStatus -> "Connecting to Desktop..."
                            isErrorStatus -> "USB Connection Error"
                            else -> "Disconnected"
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

private fun formatBytesShort(bytes: Long): String = when {
    bytes >= 1024L * 1024L * 1024L -> "%.2f GB".format(bytes / (1024.0 * 1024.0 * 1024.0))
    bytes >= 1024L * 1024L -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
    bytes >= 1024L -> "%.1f KB".format(bytes / 1024.0)
    else -> "$bytes B"
}

@Composable
internal fun CursorPageContent(
    cursorStyle: NethrProto.CursorStylePayload,
    connected: Boolean,
    isTallTablet: Boolean,
    onCursorStyleChange: (fillArgb: Int, borderArgb: Int) -> Unit,
    onCursorStyleReset: () -> Unit
) {
    val fillPresets = remember {
        listOf(
            0xFFFFFFFF.toInt() to "White",
            0xFF38BDF8.toInt() to "Cyan",
            0xFFC084FC.toInt() to "Lavender",
            0xFF34D399.toInt() to "Emerald",
            0xFFFBBF24.toInt() to "Amber",
            0xFFFB7185.toInt() to "Rose",
            0xFF18181B.toInt() to "Obsidian"
        )
    }
    val borderPresets = remember {
        listOf(
            0xFF000000.toInt() to "Black",
            0xFFFFFFFF.toInt() to "White",
            0xFF4C1D95.toInt() to "Violet",
            0x00000000 to "None"
        )
    }

    @Composable
    fun CursorPreviewBox(bg: Color, label: String, modifier: Modifier = Modifier) {
        Column(
            modifier = modifier
                .clip(RoundedCornerShape(NethrSpace.radiusSm))
                .background(bg)
                .border(1.dp, NethrColors.BorderSubtle, RoundedCornerShape(NethrSpace.radiusSm))
                .padding(vertical = NethrSpace.lg),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(NethrSpace.xs)
        ) {
            Canvas(modifier = Modifier.size(48.dp)) {
                val s = size.minDimension / 24f
                val path = Path().apply {
                    moveTo(1.5f * s, 1.5f * s)
                    lineTo(1.5f * s, 18.0f * s)
                    lineTo(5.8f * s, 14.2f * s)
                    lineTo(9.2f * s, 20.5f * s)
                    lineTo(11.8f * s, 19.2f * s)
                    lineTo(8.4f * s, 12.8f * s)
                    lineTo(14.0f * s, 12.8f * s)
                    close()
                }
                if ((cursorStyle.borderArgb ushr 24) != 0) {
                    drawPath(
                        path = path,
                        color = Color(cursorStyle.borderArgb),
                        style = Stroke(width = 2.8f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }
                drawPath(path = path, color = Color(cursorStyle.fillArgb))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (bg == Color.White) Color(0xFF18181B) else NethrColors.TextSecondary
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = if (isTallTablet) NethrSpace.xl else NethrSpace.lg, vertical = NethrSpace.md),
        verticalArrangement = Arrangement.spacedBy(NethrSpace.lg)
    ) {
        NethrCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SectionHeader(Icons.Rounded.Mouse, "Cursor Appearance")
                TextButton(onClick = onCursorStyleReset) {
                    Text("Reset Default", color = NethrColors.AccentPrimary, fontWeight = FontWeight.SemiBold)
                }
            }
            Text(
                text = "Changes sync automatically with NethrLink Desktop (last-writer-wins). Default is White fill with Black outline.",
                style = MaterialTheme.typography.bodySmall,
                color = NethrColors.TextSecondary
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(NethrSpace.md)
            ) {
                CursorPreviewBox(Color(0xFF09090B), "Dark Surface", Modifier.weight(1f))
                CursorPreviewBox(Color.White, "Light Surface", Modifier.weight(1f))
            }
            Text(
                text = if (connected) "Sync: Live over USB · rev ${cursorStyle.revision}" else "Sync: Saved locally · syncs on connect",
                style = NethrTypography.mono,
                color = if (connected) NethrColors.SuccessEmerald else NethrColors.TextMuted
            )
        }

        NethrCard {
            SectionHeader(Icons.Rounded.Tune, "Fill Color")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(NethrSpace.sm)
            ) {
                fillPresets.forEach { (argb, name) ->
                    val selected = cursorStyle.fillArgb == argb
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(NethrSpace.radiusSm))
                            .clickable { onCursorStyleChange(argb, cursorStyle.borderArgb) }
                            .padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color(argb))
                                .border(
                                    width = if (selected) 3.dp else 1.dp,
                                    color = if (selected) NethrColors.AccentPrimary else NethrColors.BorderSubtle,
                                    shape = CircleShape
                                )
                        )
                        Text(
                            text = name,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) NethrColors.TextPrimary else NethrColors.TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            HorizontalDivider(color = NethrColors.BorderSubtle)
            SectionHeader(Icons.Rounded.Layers, "Outline Color")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(NethrSpace.sm)
            ) {
                borderPresets.forEach { (argb, name) ->
                    val selected = cursorStyle.borderArgb == argb
                    Surface(
                        shape = RoundedCornerShape(NethrSpace.radiusSm),
                        color = if (selected) NethrColors.Surface3 else NethrColors.Surface2,
                        border = BorderStroke(
                            if (selected) 2.dp else 1.dp,
                            if (selected) NethrColors.AccentPrimary else NethrColors.BorderSubtle
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onCursorStyleChange(cursorStyle.fillArgb, argb) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = NethrSpace.sm, vertical = NethrSpace.sm),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(16.dp)
                                    .clip(CircleShape)
                                    .background(if ((argb ushr 24) == 0) Color.Transparent else Color(argb))
                                    .border(1.dp, NethrColors.TextMuted, CircleShape)
                            )
                            Text(
                                text = name,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) NethrColors.TextPrimary else NethrColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatHistoryDate(epochMs: Long): String {
    if (epochMs <= 0L) return "--"
    val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
    return fmt.format(Date(epochMs))
}

@Composable
internal fun FileTransferCard(
    connected: Boolean,
    transfers: List<FileTransferProgress>,
    transferHistory: List<TransferHistoryEntry> = emptyList(),
    onSendFiles: () -> Unit,
    onRevealFile: (FileTransferProgress) -> Unit = {},
    onOpenFile: (FileTransferProgress) -> Unit = {},
    onDeleteTransfer: (FileTransferProgress) -> Unit = {},
    onClearTransferHistory: () -> Unit = {}
) {
    var filterTab by remember { mutableStateOf(0) } // 0 = All, 1 = Sent, 2 = Received
    var showHistoryDialog by remember { mutableStateOf(false) }
    var historyFilter by remember { mutableStateOf(0) } // 0 = All, 1 = Sent, 2 = Received
    val sentList = remember(transfers) { transfers.filter { it.direction == TransferDirection.OUTGOING } }
    val recvList = remember(transfers) { transfers.filter { it.direction == TransferDirection.INCOMING } }
    val sentBytes = remember(sentList) { sentList.sumOf { it.bytesTransferred } }
    val recvBytes = remember(recvList) { recvList.sumOf { it.bytesTransferred } }
    val filtered = when (filterTab) {
        1 -> sentList
        2 -> recvList
        else -> transfers
    }

    if (showHistoryDialog) {
        val histFiltered = remember(transferHistory, historyFilter) {
            when (historyFilter) {
                1 -> transferHistory.filter { it.direction == TransferDirection.OUTGOING }
                2 -> transferHistory.filter { it.direction == TransferDirection.INCOMING }
                else -> transferHistory
            }
        }
        AlertDialog(
            onDismissRequest = { showHistoryDialog = false },
            containerColor = NethrColors.Surface1,
            titleContentColor = NethrColors.TextPrimary,
            textContentColor = NethrColors.TextSecondary,
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(NethrSpace.sm)
                ) {
                    Icon(Icons.Rounded.History, contentDescription = null, tint = NethrColors.AccentPrimary, modifier = Modifier.size(20.dp))
                    Text("Transfer History", fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(NethrSpace.sm)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(NethrSpace.xs)
                    ) {
                        listOf(
                            0 to "All (${transferHistory.size})",
                            1 to "Sent",
                            2 to "Recv"
                        ).forEach { (idx, lbl) ->
                            val active = historyFilter == idx
                            Surface(
                                shape = RoundedCornerShape(NethrSpace.radiusSm),
                                color = if (active) NethrColors.AccentBtn else NethrColors.Surface2,
                                border = BorderStroke(1.dp, if (active) NethrColors.AccentPrimary else NethrColors.BorderSubtle),
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(NethrSpace.radiusSm))
                                    .clickable { historyFilter = idx }
                            ) {
                                Text(
                                    text = lbl,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (active) Color.White else NethrColors.TextSecondary,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                    modifier = Modifier.padding(vertical = 6.dp)
                                )
                            }
                        }
                    }
                    if (histFiltered.isEmpty()) {
                        Text(
                            "No transfer history recorded yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = NethrColors.TextMuted,
                            modifier = Modifier.padding(vertical = NethrSpace.md)
                        )
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 320.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(NethrSpace.xs)
                        ) {
                            histFiltered.forEach { h ->
                                Surface(
                                    shape = RoundedCornerShape(NethrSpace.radiusSm),
                                    color = NethrColors.Surface2,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = NethrSpace.sm, vertical = NethrSpace.xs),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = h.fileName,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = NethrColors.TextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Spacer(Modifier.width(NethrSpace.xs))
                                            val tag = if (!h.completed) "FAIL" else if (h.direction == TransferDirection.OUTGOING) "SENT" else "RECV"
                                            Text(
                                                text = tag,
                                                style = NethrTypography.mono,
                                                color = when {
                                                    !h.completed -> NethrColors.ErrorCrimson
                                                    h.direction == TransferDirection.OUTGOING -> NethrColors.AccentPrimary
                                                    else -> NethrColors.SuccessEmerald
                                                }
                                            )
                                        }
                                        Text(
                                            text = "${formatHistoryDate(h.timestampMs)} · ${h.deviceName} · ${formatBytesShort(h.totalBytes)}",
                                            style = NethrTypography.mono,
                                            color = NethrColors.TextMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            dismissButton = {
                if (transferHistory.isNotEmpty()) {
                    TextButton(onClick = onClearTransferHistory) {
                        Text("Clear", color = NethrColors.TextSecondary)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showHistoryDialog = false }) {
                    Text("Close", color = NethrColors.AccentPrimary, fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    NethrCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SectionHeader(Icons.Rounded.Folder, "File Sharing", tint = NethrColors.AccentPrimary)
            IconButton(
                onClick = { showHistoryDialog = true },
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.History,
                    contentDescription = "Transfer history",
                    tint = NethrColors.TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Text(
            text = "Received files save to Downloads/NethrLink. Tap a received item to open its folder.",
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
        if (transfers.isNotEmpty()) {
            Text(
                text = "Sent: ${sentList.size} (${formatBytesShort(sentBytes)}) · Received: ${recvList.size} (${formatBytesShort(recvBytes)})",
                style = NethrTypography.mono,
                color = NethrColors.TextMuted
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(NethrSpace.xs)
        ) {
            listOf(
                0 to "All (${transfers.size})",
                1 to "Sent (${sentList.size})",
                2 to "Received (${recvList.size})"
            ).forEach { (idx, label) ->
                val active = filterTab == idx
                Surface(
                    shape = RoundedCornerShape(NethrSpace.radiusSm),
                    color = if (active) NethrColors.AccentBtn else NethrColors.Surface2,
                    border = BorderStroke(1.dp, if (active) NethrColors.AccentPrimary else NethrColors.BorderSubtle),
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(NethrSpace.radiusSm))
                        .clickable { filterTab = idx }
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (active) Color.White else NethrColors.TextSecondary,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        maxLines = 1,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = NethrSpace.sm, vertical = 8.dp)
                    )
                }
            }
        }
        if (filtered.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(NethrSpace.radiusSm),
                color = NethrColors.Surface2,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = when (filterTab) {
                        1 -> "No sent files in this session yet."
                        2 -> "No received files in this session yet."
                        else -> "No file transfers in this session yet."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = NethrColors.TextMuted,
                    modifier = Modifier.padding(NethrSpace.md)
                )
            }
        } else {
            filtered.forEach { tx ->
                val canReveal = tx.direction == TransferDirection.INCOMING && tx.completed
                Surface(
                    shape = RoundedCornerShape(NethrSpace.radiusSm),
                    color = NethrColors.Surface2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(NethrSpace.radiusSm))
                        .then(if (canReveal) Modifier.clickable { onRevealFile(tx) } else Modifier)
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
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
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
                            if (canReveal) {
                                Spacer(Modifier.width(NethrSpace.xs))
                                IconButton(
                                    onClick = { onOpenFile(tx) },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                        contentDescription = "Open received file",
                                        tint = NethrColors.TextSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { onDeleteTransfer(tx) },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Delete received file",
                                        tint = NethrColors.TextSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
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
                        val detail = buildString {
                            append(tx.message)
                            if (tx.totalBytes > 0L) {
                                append(" · ")
                                append(formatBytesShort(tx.bytesTransferred))
                                append(" / ")
                                append(formatBytesShort(tx.totalBytes))
                            }
                        }
                        Text(
                            text = detail,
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
