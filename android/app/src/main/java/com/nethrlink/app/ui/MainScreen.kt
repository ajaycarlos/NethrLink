package com.nethrlink.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nethrlink.app.R
import com.nethrlink.app.net.ConnectionUiState
import com.nethrlink.app.net.FileTransferProgress
import com.nethrlink.app.overlay.OverlayHostPolicy

@Composable
fun MainScreen(
    connectionState: ConnectionUiState,
    transfers: List<FileTransferProgress> = emptyList(),
    diagLogs: List<String> = emptyList(),
    setupChecklistState: SetupChecklistState,
    accessibilityEnabledInSettings: Boolean = false,
    showRestrictedSettingsHint: Boolean = true,
    devMode: Boolean = false,
    initialPage: NethrPage = NethrPage.BRIDGE,
    overlayFallbackPolicy: OverlayHostPolicy.OverlayFallbackPolicy = OverlayHostPolicy.OverlayFallbackPolicy.AUTO,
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
                    connected = connectionState.connected,
                    reconnecting = connectionState.transportLabel.contains("Reconnect", ignoreCase = true),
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
                    NavigationRail(
                        containerColor = NethrColors.Surface1,
                        contentColor = NethrColors.TextPrimary,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState())
                                .padding(vertical = NethrSpace.sm),
                            verticalArrangement = Arrangement.spacedBy(NethrSpace.xs)
                        ) {
                            NethrPage.entries.forEach { page ->
                                val label = page.navShortLabel(devMode)
                                NavigationRailItem(
                                    selected = currentPage == page,
                                    onClick = { navigateTo(page) },
                                    icon = { Icon(page.icon, contentDescription = page.navTitle(devMode)) },
                                    label = {
                                        Text(
                                            label,
                                            fontWeight = if (currentPage == page) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    colors = NavigationRailItemDefaults.colors(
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
                            diagLogs = diagLogs,
                            setupChecklistState = setupChecklistState,
                            accessibilityEnabledInSettings = accessibilityEnabledInSettings,
                            showRestrictedSettingsHint = showRestrictedSettingsHint,
                            devMode = devMode,
                            overlayFallbackPolicy = overlayFallbackPolicy,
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
                        connected = connectionState.connected,
                        reconnecting = connectionState.transportLabel.contains("Reconnect", ignoreCase = true),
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
                        diagLogs = diagLogs,
                        setupChecklistState = setupChecklistState,
                        accessibilityEnabledInSettings = accessibilityEnabledInSettings,
                        showRestrictedSettingsHint = showRestrictedSettingsHint,
                        devMode = devMode,
                        overlayFallbackPolicy = overlayFallbackPolicy,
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
    diagLogs: List<String>,
    setupChecklistState: SetupChecklistState,
    accessibilityEnabledInSettings: Boolean,
    showRestrictedSettingsHint: Boolean,
    devMode: Boolean,
    overlayFallbackPolicy: OverlayHostPolicy.OverlayFallbackPolicy,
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
        NethrPage.INPUT -> InputGesturesPageContent(
            hasAccessibilityPermission = setupChecklistState.accessibilityEnabled,
            devMode = devMode,
            isTwoPane = isTwoPane,
            isTallTablet = isTallTablet
        )
        NethrPage.TRANSFERS -> TransfersDiagnosticsPageContent(
            connectionState = connectionState,
            transfers = transfers,
            diagLogs = diagLogs,
            hasOverlayPermission = setupChecklistState.overlayGranted,
            hasAccessibilityPermission = setupChecklistState.accessibilityEnabled,
            devMode = devMode,
            isTwoPane = isTwoPane,
            isTallTablet = isTallTablet,
            onSendFiles = onSendFiles,
            onClearLogs = onClearLogs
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
        NethrPage.ABOUT -> AboutHelpPageContent(
            devMode = devMode,
            isTwoPane = isTwoPane,
            isTallTablet = isTallTablet,
            onOpenQr = onOpenQr,
            onOpenOnboarding = onOpenOnboarding,
            onOpenPrivacy = { onNavigate(NethrPage.PRIVACY) }
        )
        NethrPage.PRIVACY -> PrivacyPolicyPageContent(
            isTallTablet = isTallTablet,
            onResetPreferences = onResetPreferences
        )
    }
}

@Composable
private fun NethrTopBar(
    currentPage: NethrPage,
    devMode: Boolean,
    showBackArrow: Boolean,
    showCompactHelpShortcut: Boolean,
    connected: Boolean,
    reconnecting: Boolean,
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
            // Approved placement: top-left brand slot (avoids cutout/action crowding on top-right)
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
                            .size(32.dp)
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
                val statusColor = when {
                    connected -> NethrColors.SuccessEmerald
                    reconnecting -> NethrColors.WarningAmber
                    else -> NethrColors.TextMuted
                }
                val statusLabel = when {
                    connected -> "CONNECTED"
                    reconnecting -> "SYNCING"
                    else -> "STANDBY"
                }
                Surface(
                    shape = RoundedCornerShape(NethrSpace.radiusSm),
                    color = NethrColors.Surface2,
                    border = BorderStroke(1.dp, if (connected) NethrColors.SuccessEmerald.copy(alpha = 0.5f) else NethrColors.BorderSubtle)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = NethrSpace.sm, vertical = NethrSpace.xs),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(NethrSpace.xs)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(statusColor)
                        )
                        Text(
                            text = statusLabel,
                            style = NethrTypography.statusBadge,
                            color = if (connected) NethrColors.SuccessEmerald else NethrColors.TextSecondary
                        )
                    }
                }

                IconButton(onClick = onShowDesktopQr) {
                    Icon(Icons.Rounded.QrCode2, contentDescription = "Get Desktop App QR", tint = NethrColors.TextSecondary)
                }
                if (showCompactHelpShortcut) {
                    IconButton(onClick = onOpenAbout) {
                        Icon(Icons.AutoMirrored.Rounded.HelpOutline, contentDescription = "About & Help", tint = NethrColors.TextSecondary)
                    }
                }
            }
        }
    }
}
