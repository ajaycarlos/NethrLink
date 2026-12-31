package com.nethrlink.app.ui

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nethrlink.app.R
import com.nethrlink.app.net.ConnectionUiState
import com.nethrlink.app.net.FileTransferProgress
import com.nethrlink.app.net.TransferHistoryEntry
import com.nethrlink.app.overlay.OverlayHostPolicy
import com.nethrlink.app.proto.NethrProto

private data class LiveAndroidStatus(
    val label: String,
    val textColor: Color,
    val borderColor: Color
)

@Composable
private fun resolveAndroidLiveStatus(connectionState: ConnectionUiState): LiveAndroidStatus {
    val isConnecting = !connectionState.connected &&
        (connectionState.transportLabel.contains("Reconnect", ignoreCase = true) ||
            connectionState.statusMessage.contains("Connecting", ignoreCase = true))
    val isError = !connectionState.connected &&
        (connectionState.statusMessage.contains("failed", ignoreCase = true) ||
            connectionState.statusMessage.contains("error", ignoreCase = true) ||
            connectionState.statusMessage.contains("lost", ignoreCase = true))
    return when {
        connectionState.connected -> LiveAndroidStatus(
            label = "CONNECTED",
            textColor = NethrColors.SuccessEmerald,
            borderColor = NethrColors.SuccessEmerald.copy(alpha = 0.55f)
        )
        isConnecting -> LiveAndroidStatus(
            label = "CONNECTING",
            textColor = NethrColors.WarningAmber,
            borderColor = NethrColors.WarningAmber.copy(alpha = 0.55f)
        )
        isError -> LiveAndroidStatus(
            label = "ERROR",
            textColor = NethrColors.ErrorCrimson,
            borderColor = NethrColors.ErrorCrimson.copy(alpha = 0.55f)
        )
        else -> LiveAndroidStatus(
            label = "DISCONNECTED",
            textColor = NethrColors.TextSecondary,
            borderColor = NethrColors.BorderSubtle
        )
    }
}

@Composable
fun MainScreen(
    connectionState: ConnectionUiState,
    transfers: List<FileTransferProgress> = emptyList(),
    transferHistory: List<TransferHistoryEntry> = emptyList(),
    diagLogs: List<String> = emptyList(),
    setupChecklistState: SetupChecklistState,
    accessibilityEnabledInSettings: Boolean = false,
    showRestrictedSettingsHint: Boolean = true,
    devMode: Boolean = false,
    initialPage: NethrPage = NethrPage.BRIDGE,
    overlayFallbackPolicy: OverlayHostPolicy.OverlayFallbackPolicy = OverlayHostPolicy.OverlayFallbackPolicy.AUTO,
    cursorStyle: NethrProto.CursorStylePayload = NethrProto.CursorStylePayload(),
    onCursorStyleChange: (Int, Int) -> Unit = { _, _ -> },
    onCursorStyleReset: () -> Unit = {},
    onDevModeChange: (Boolean) -> Unit = {},
    onOverlayPolicyChange: (OverlayHostPolicy.OverlayFallbackPolicy) -> Unit = {},
    onOpenAboutDevice: () -> Unit = {},
    onOpenDeveloperOptions: () -> Unit = {},
    onRequestOverlay: () -> Unit,
    onRequestAccessibility: () -> Unit,
    onOpenAppInfo: () -> Unit = {},
    onOpenNotificationSettings: () -> Unit = {},
    onDisconnect: () -> Unit,
    onSendFiles: () -> Unit = {},
    onRevealFile: (FileTransferProgress) -> Unit = {},
    onOpenFile: (FileTransferProgress) -> Unit = {},
    onDeleteTransfer: (FileTransferProgress) -> Unit = {},
    onClearTransferHistory: () -> Unit = {},
    onClearLogs: () -> Unit = {},
    onResetPreferences: () -> Unit = {},
    onOpenOnboarding: () -> Unit = {}
) {
    var showDesktopQrDialog by remember { mutableStateOf(false) }
    var currentPage by rememberSaveable(initialPage) { mutableStateOf(initialPage) }
    var previousPrimaryPage by rememberSaveable(initialPage) {
        mutableStateOf(if (initialPage.inCompactBottomBar) initialPage else NethrPage.BRIDGE)
    }

    fun navigateTo(target: NethrPage) {
        if (currentPage.inCompactBottomBar) {
            previousPrimaryPage = currentPage
        }
        currentPage = target
    }

    if (showDesktopQrDialog) {
        DesktopDownloadQrDialog(onDismiss = { showDesktopQrDialog = false })
    }

    val safeInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    val liveStatus = resolveAndroidLiveStatus(connectionState)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(NethrColors.CanvasBg)
    ) {
        val isTabletRail = maxWidth >= 600.dp
        val isTwoPane = maxWidth >= 840.dp
        val isTallTablet = isTabletRail && !isTwoPane

        if (isTabletRail) {
            Column(modifier = Modifier.fillMaxSize()) {
                NethrTopBar(
                    currentPage = currentPage,
                    devMode = devMode,
                    showBackArrow = false,
                    showCompactHelpShortcut = false,
                    onBack = {},
                    onShowDesktopQr = { showDesktopQrDialog = true },
                    onOpenAbout = { navigateTo(NethrPage.ABOUT) }
                )
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .windowInsetsPadding(safeInsets.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                ) {
                    val railWidth = if (isTwoPane) 224.dp else 196.dp
                    Surface(
                        color = NethrColors.Surface1,
                        contentColor = NethrColors.TextPrimary,
                        modifier = Modifier
                            .width(railWidth)
                            .fillMaxHeight()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = NethrSpace.md, vertical = NethrSpace.md),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "PORTAL NAVIGATION",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 0.7.sp
                                ),
                                color = NethrColors.TextMuted,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = NethrSpace.xs, vertical = NethrSpace.xs)
                            )

                            NethrPage.entries.forEach { page ->
                                val selected = currentPage == page
                                val label = page.navTitle(devMode)
                                Surface(
                                    shape = RoundedCornerShape(NethrSpace.radiusSm),
                                    color = if (selected) NethrColors.Surface3 else Color.Transparent,
                                    border = if (selected) BorderStroke(1.dp, NethrColors.BorderActive) else null,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(42.dp)
                                        .clip(RoundedCornerShape(NethrSpace.radiusSm))
                                        .clickable { navigateTo(page) }
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(horizontal = NethrSpace.sm),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(NethrSpace.sm)
                                    ) {
                                        Icon(
                                            imageVector = page.icon,
                                            contentDescription = label,
                                            tint = if (selected) NethrColors.AccentPrimary else NethrColors.TextSecondary,
                                            modifier = Modifier.size(19.dp)
                                        )
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelLarge.copy(
                                                fontSize = 14.5.sp,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold
                                            ),
                                            color = if (selected) NethrColors.TextPrimary else NethrColors.TextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }

                            Spacer(Modifier.weight(1f))
                            HorizontalDivider(color = NethrColors.BorderSubtle)
                            Spacer(Modifier.height(NethrSpace.xs))

                            // Bottom-left device status under PORTAL NAVIGATION rail
                            StatusPillBadge(
                                label = liveStatus.label,
                                textColor = liveStatus.textColor,
                                borderColor = liveStatus.borderColor
                            )
                            Text(
                                text = if (connectionState.connected && connectionState.peerName.isNotBlank()) {
                                    "${Build.MODEL} <-> ${connectionState.peerName}"
                                } else {
                                    Build.MODEL
                                },
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                                color = NethrColors.TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    VerticalDivider(thickness = 1.dp, color = NethrColors.BorderSubtle)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        RenderActivePage(
                            page = currentPage,
                            connectionState = connectionState,
                            transfers = transfers,
                            transferHistory = transferHistory,
                            diagLogs = diagLogs,
                            setupChecklistState = setupChecklistState,
                            accessibilityEnabledInSettings = accessibilityEnabledInSettings,
                            showRestrictedSettingsHint = showRestrictedSettingsHint,
                            devMode = devMode,
                            overlayFallbackPolicy = overlayFallbackPolicy,
                            cursorStyle = cursorStyle,
                            onCursorStyleChange = onCursorStyleChange,
                            onCursorStyleReset = onCursorStyleReset,
                            isTwoPane = isTwoPane,
                            isTallTablet = isTallTablet,
                            onDevModeChange = onDevModeChange,
                            onOverlayPolicyChange = onOverlayPolicyChange,
                            onOpenAboutDevice = onOpenAboutDevice,
                            onOpenDeveloperOptions = onOpenDeveloperOptions,
                            onRequestOverlay = onRequestOverlay,
                            onRequestAccessibility = onRequestAccessibility,
                            onOpenAppInfo = onOpenAppInfo,
                            onOpenNotificationSettings = onOpenNotificationSettings,
                            onDisconnect = onDisconnect,
                            onSendFiles = onSendFiles,
                            onRevealFile = onRevealFile,
                            onOpenFile = onOpenFile,
                            onDeleteTransfer = onDeleteTransfer,
                            onClearTransferHistory = onClearTransferHistory,
                            onClearLogs = onClearLogs,
                            onResetPreferences = onResetPreferences,
                            onOpenOnboarding = onOpenOnboarding,
                            onOpenQr = { showDesktopQrDialog = true },
                            onNavigate = ::navigateTo
                        )
                    }
                }
            }
        } else {
            Scaffold(
                containerColor = NethrColors.CanvasBg,
                contentWindowInsets = safeInsets,
                topBar = {
                    NethrTopBar(
                        currentPage = currentPage,
                        devMode = devMode,
                        showBackArrow = !currentPage.inCompactBottomBar,
                        showCompactHelpShortcut = true,
                        onBack = { currentPage = previousPrimaryPage },
                        onShowDesktopQr = { showDesktopQrDialog = true },
                        onOpenAbout = { navigateTo(NethrPage.ABOUT) }
                    )
                },
                bottomBar = {
                    Surface(
                        color = NethrColors.Surface1,
                        border = BorderStroke(1.dp, NethrColors.BorderSubtle)
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            // Centered compact status strip placed cleanly above the bottom navigation bar
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = NethrSpace.md, vertical = NethrSpace.xs),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(NethrSpace.sm, Alignment.CenterHorizontally)
                            ) {
                                StatusPillBadge(
                                    label = liveStatus.label,
                                    textColor = liveStatus.textColor,
                                    borderColor = liveStatus.borderColor
                                )
                                Text(
                                    text = if (connectionState.connected && connectionState.peerName.isNotBlank()) {
                                        "${Build.MODEL} <-> ${connectionState.peerName}"
                                    } else {
                                        Build.MODEL
                                    },
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                                    color = NethrColors.TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                            }
                            HorizontalDivider(color = NethrColors.BorderSubtle)
                            NavigationBar(
                                containerColor = NethrColors.Surface1,
                                contentColor = NethrColors.TextPrimary,
                                tonalElevation = 0.dp
                            ) {
                                NethrPage.entries.filter { it.inCompactBottomBar }.forEach { page ->
                                    val label = page.navShortLabel(devMode)
                                    NavigationBarItem(
                                        selected = currentPage == page,
                                        onClick = { navigateTo(page) },
                                        icon = { Icon(page.icon, contentDescription = page.navTitle(devMode)) },
                                        label = {
                                            Text(
                                                label,
                                                fontSize = 12.sp,
                                                fontWeight = if (currentPage == page) FontWeight.Bold else FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = NethrColors.AccentPrimary,
                                            selectedTextColor = NethrColors.AccentPrimary,
                                            indicatorColor = NethrColors.Surface2,
                                            unselectedIconColor = NethrColors.TextSecondary,
                                            unselectedTextColor = NethrColors.TextSecondary
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            ) { padding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                ) {
                    RenderActivePage(
                        page = currentPage,
                        connectionState = connectionState,
                        transfers = transfers,
                        transferHistory = transferHistory,
                        diagLogs = diagLogs,
                        setupChecklistState = setupChecklistState,
                        accessibilityEnabledInSettings = accessibilityEnabledInSettings,
                        showRestrictedSettingsHint = showRestrictedSettingsHint,
                        devMode = devMode,
                        overlayFallbackPolicy = overlayFallbackPolicy,
                        cursorStyle = cursorStyle,
                        onCursorStyleChange = onCursorStyleChange,
                        onCursorStyleReset = onCursorStyleReset,
                        isTwoPane = false,
                        isTallTablet = false,
                        onDevModeChange = onDevModeChange,
                        onOverlayPolicyChange = onOverlayPolicyChange,
                        onOpenAboutDevice = onOpenAboutDevice,
                        onOpenDeveloperOptions = onOpenDeveloperOptions,
                        onRequestOverlay = onRequestOverlay,
                        onRequestAccessibility = onRequestAccessibility,
                        onOpenAppInfo = onOpenAppInfo,
                        onOpenNotificationSettings = onOpenNotificationSettings,
                        onDisconnect = onDisconnect,
                        onSendFiles = onSendFiles,
                        onRevealFile = onRevealFile,
                        onOpenFile = onOpenFile,
                        onDeleteTransfer = onDeleteTransfer,
                        onClearTransferHistory = onClearTransferHistory,
                        onClearLogs = onClearLogs,
                        onResetPreferences = onResetPreferences,
                        onOpenOnboarding = onOpenOnboarding,
                        onOpenQr = { showDesktopQrDialog = true },
                        onNavigate = ::navigateTo
                    )
                }
            }
        }
    }
}

@Composable
private fun RenderActivePage(
    page: NethrPage,
    connectionState: ConnectionUiState,
    transfers: List<FileTransferProgress>,
    transferHistory: List<TransferHistoryEntry>,
    diagLogs: List<String>,
    setupChecklistState: SetupChecklistState,
    accessibilityEnabledInSettings: Boolean,
    showRestrictedSettingsHint: Boolean,
    devMode: Boolean,
    overlayFallbackPolicy: OverlayHostPolicy.OverlayFallbackPolicy,
    cursorStyle: NethrProto.CursorStylePayload,
    onCursorStyleChange: (Int, Int) -> Unit,
    onCursorStyleReset: () -> Unit,
    isTwoPane: Boolean,
    isTallTablet: Boolean,
    onDevModeChange: (Boolean) -> Unit,
    onOverlayPolicyChange: (OverlayHostPolicy.OverlayFallbackPolicy) -> Unit,
    onOpenAboutDevice: () -> Unit,
    onOpenDeveloperOptions: () -> Unit,
    onRequestOverlay: () -> Unit,
    onRequestAccessibility: () -> Unit,
    onOpenAppInfo: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onDisconnect: () -> Unit,
    onSendFiles: () -> Unit,
    onRevealFile: (FileTransferProgress) -> Unit,
    onOpenFile: (FileTransferProgress) -> Unit,
    onDeleteTransfer: (FileTransferProgress) -> Unit,
    onClearTransferHistory: () -> Unit,
    onClearLogs: () -> Unit,
    onResetPreferences: () -> Unit,
    onOpenOnboarding: () -> Unit,
    onOpenQr: () -> Unit,
    onNavigate: (NethrPage) -> Unit
) {
    when (page) {
        NethrPage.BRIDGE -> BridgePageContent(
            connectionState = connectionState,
            setupChecklistState = setupChecklistState,
            accessibilityEnabledInSettings = accessibilityEnabledInSettings,
            showRestrictedSettingsHint = showRestrictedSettingsHint,
            devMode = devMode,
            isTwoPane = isTwoPane,
            isTallTablet = isTallTablet,
            onOpenAboutDevice = onOpenAboutDevice,
            onOpenDeveloperOptions = onOpenDeveloperOptions,
            onRequestOverlay = onRequestOverlay,
            onRequestAccessibility = onRequestAccessibility,
            onOpenAppInfo = onOpenAppInfo,
            onDisconnect = onDisconnect,
            onSendFiles = onSendFiles,
            onOpenQr = onOpenQr,
            onNavigate = onNavigate
        )
        NethrPage.DISPLAYS -> DisplaysPageContent(
            connectionState = connectionState,
            hasOverlayPermission = setupChecklistState.overlayGranted,
            hasAccessibilityPermission = setupChecklistState.accessibilityEnabled,
            overlayFallbackPolicy = overlayFallbackPolicy,
            devMode = devMode,
            isTwoPane = isTwoPane,
            isTallTablet = isTallTablet,
            onNavigate = onNavigate
        )
        NethrPage.TRANSFERS -> TransfersDiagnosticsPageContent(
            connectionState = connectionState,
            transfers = transfers,
            transferHistory = transferHistory,
            diagLogs = diagLogs,
            hasOverlayPermission = setupChecklistState.overlayGranted,
            hasAccessibilityPermission = setupChecklistState.accessibilityEnabled,
            devMode = devMode,
            isTwoPane = isTwoPane,
            isTallTablet = isTallTablet,
            onSendFiles = onSendFiles,
            onRevealFile = onRevealFile,
            onOpenFile = onOpenFile,
            onDeleteTransfer = onDeleteTransfer,
            onClearTransferHistory = onClearTransferHistory,
            onClearLogs = onClearLogs
        )
        NethrPage.INPUT -> InputGesturesPageContent(
            hasAccessibilityPermission = setupChecklistState.accessibilityEnabled,
            devMode = devMode,
            isTwoPane = isTwoPane,
            isTallTablet = isTallTablet,
            cursorStyle = cursorStyle,
            onNavigate = onNavigate
        )
        NethrPage.CURSOR -> CursorPageContent(
            cursorStyle = cursorStyle,
            connected = connectionState.connected,
            isTallTablet = isTallTablet,
            onCursorStyleChange = onCursorStyleChange,
            onCursorStyleReset = onCursorStyleReset
        )
        NethrPage.SETTINGS -> SettingsPageContent(
            devMode = devMode,
            overlayFallbackPolicy = overlayFallbackPolicy,
            isTwoPane = isTwoPane,
            isTallTablet = isTallTablet,
            onDevModeChange = onDevModeChange,
            onOverlayPolicyChange = onOverlayPolicyChange,
            onOpenNotificationSettings = onOpenNotificationSettings,
            onOpenOnboarding = onOpenOnboarding,
            onResetPreferences = onResetPreferences,
            onNavigate = onNavigate
        )
        NethrPage.PRIVACY -> PrivacyPolicyPageContent(
            isTwoPane = isTwoPane,
            isTallTablet = isTallTablet,
            onResetPreferences = onResetPreferences
        )
        NethrPage.ABOUT -> AboutPageContent(
            devMode = devMode,
            isTwoPane = isTwoPane,
            isTallTablet = isTallTablet,
            onOpenQr = onOpenQr,
            onOpenOnboarding = onOpenOnboarding
        )
    }
}

@Composable
private fun NethrTopBar(
    currentPage: NethrPage,
    devMode: Boolean,
    showBackArrow: Boolean,
    showCompactHelpShortcut: Boolean,
    onBack: () -> Unit,
    onShowDesktopQr: () -> Unit,
    onOpenAbout: () -> Unit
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
                .padding(horizontal = NethrSpace.lg, vertical = NethrSpace.sm),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(NethrSpace.md),
                modifier = Modifier.weight(1f)
            ) {
                if (showBackArrow) {
                    IconButton(onClick = onBack, modifier = Modifier.size(36.dp)) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = NethrColors.TextPrimary
                        )
                    }
                } else {
                    Image(
                        painter = painterResource(id = R.drawable.ic_nethrlink_logo),
                        contentDescription = "NethrLink",
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(NethrSpace.radiusSm))
                    )
                }
                Column {
                    Text(
                        text = if (currentPage == NethrPage.BRIDGE) "NethrLink" else currentPage.navTitle(devMode),
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Wired USB Input Bridge",
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(NethrSpace.xs)
            ) {
                IconButton(onClick = onShowDesktopQr) {
                    Icon(Icons.Rounded.QrCode2, contentDescription = "Get Desktop App QR", tint = NethrColors.TextSecondary)
                }
                if (showCompactHelpShortcut) {
                    IconButton(onClick = onOpenAbout) {
                        Icon(Icons.AutoMirrored.Rounded.HelpOutline, contentDescription = "About", tint = NethrColors.TextSecondary)
                    }
                }
            }
        }
    }
}
