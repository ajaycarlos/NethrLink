package com.nethrlink.app.ui

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.QrCode2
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nethrlink.app.net.ConnectionUiState
import com.nethrlink.app.net.FileTransferProgress
import com.nethrlink.app.overlay.OverlayHostPolicy

@Composable
fun MainScreen(
    connectionState: ConnectionUiState,
    transfers: List<FileTransferProgress> = emptyList(),
    diagLogs: List<String> = emptyList(),
    hasOverlayPermission: Boolean,
    hasAccessibilityPermission: Boolean,
    accessibilityEnabledInSettings: Boolean = false,
    showRestrictedSettingsHint: Boolean = true,
    themeMode: ThemeMode = ThemeMode.DARK,
    overlayFallbackPolicy: OverlayHostPolicy.OverlayFallbackPolicy = OverlayHostPolicy.OverlayFallbackPolicy.AUTO,
    onThemeModeChange: (ThemeMode) -> Unit = {},
    onOverlayPolicyChange: (OverlayHostPolicy.OverlayFallbackPolicy) -> Unit = {},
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
    var currentPage by rememberSaveable { mutableStateOf(NethrPage.BRIDGE) }
    var previousPrimaryPage by rememberSaveable { mutableStateOf(NethrPage.BRIDGE) }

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
                    showBackArrow = false,
                    connected = connectionState.connected,
                    reconnecting = connectionState.transportLabel.contains("Reconnect", ignoreCase = true),
                    onBack = {},
                    onShowDesktopQr = { showDesktopQrDialog = true },
                    onOpenAbout = { navigateTo(NethrPage.ABOUT) },
                    onOpenPrivacy = { navigateTo(NethrPage.PRIVACY) }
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
                                .padding(vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            NethrPage.entries.forEach { page ->
                                NavigationRailItem(
                                    selected = currentPage == page,
                                    onClick = { navigateTo(page) },
                                    icon = { Icon(page.icon, contentDescription = page.title) },
                                    label = { Text(page.shortLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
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
                            hasOverlayPermission = hasOverlayPermission,
                            hasAccessibilityPermission = hasAccessibilityPermission,
                            accessibilityEnabledInSettings = accessibilityEnabledInSettings,
                            showRestrictedSettingsHint = showRestrictedSettingsHint,
                            themeMode = themeMode,
                            overlayFallbackPolicy = overlayFallbackPolicy,
                            isTwoPane = isTwoPane,
                            isTallTablet = isTallTablet,
                            onThemeModeChange = onThemeModeChange,
                            onOverlayPolicyChange = onOverlayPolicyChange,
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
                        showBackArrow = !currentPage.inCompactBottomBar,
                        connected = connectionState.connected,
                        reconnecting = connectionState.transportLabel.contains("Reconnect", ignoreCase = true),
                        onBack = { currentPage = previousPrimaryPage },
                        onShowDesktopQr = { showDesktopQrDialog = true },
                        onOpenAbout = { navigateTo(NethrPage.ABOUT) },
                        onOpenPrivacy = { navigateTo(NethrPage.PRIVACY) }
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
                                NavigationBarItem(
                                    selected = currentPage == page,
                                    onClick = { navigateTo(page) },
                                    icon = { Icon(page.icon, contentDescription = page.title) },
                                    label = { Text(page.shortLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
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
                        hasOverlayPermission = hasOverlayPermission,
                        hasAccessibilityPermission = hasAccessibilityPermission,
                        accessibilityEnabledInSettings = accessibilityEnabledInSettings,
                        showRestrictedSettingsHint = showRestrictedSettingsHint,
                        themeMode = themeMode,
                        overlayFallbackPolicy = overlayFallbackPolicy,
                        isTwoPane = false,
                        isTallTablet = false,
                        onThemeModeChange = onThemeModeChange,
                        onOverlayPolicyChange = onOverlayPolicyChange,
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
    hasOverlayPermission: Boolean,
    hasAccessibilityPermission: Boolean,
    accessibilityEnabledInSettings: Boolean,
    showRestrictedSettingsHint: Boolean,
    themeMode: ThemeMode,
    overlayFallbackPolicy: OverlayHostPolicy.OverlayFallbackPolicy,
    isTwoPane: Boolean,
    isTallTablet: Boolean,
    onThemeModeChange: (ThemeMode) -> Unit,
    onOverlayPolicyChange: (OverlayHostPolicy.OverlayFallbackPolicy) -> Unit,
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
            hasOverlayPermission = hasOverlayPermission,
            hasAccessibilityPermission = hasAccessibilityPermission,
            accessibilityEnabledInSettings = accessibilityEnabledInSettings,
            showRestrictedSettingsHint = showRestrictedSettingsHint,
            isTwoPane = isTwoPane,
            isTallTablet = isTallTablet,
            onRequestOverlay = onRequestOverlay,
            onRequestAccessibility = onRequestAccessibility,
            onOpenAppInfo = onOpenAppInfo,
            onDisconnect = onDisconnect,
            onOpenQr = onOpenQr,
            onNavigate = onNavigate
        )
        NethrPage.DISPLAYS -> DisplaysPageContent(
            connectionState = connectionState,
            hasOverlayPermission = hasOverlayPermission,
            hasAccessibilityPermission = hasAccessibilityPermission,
            overlayFallbackPolicy = overlayFallbackPolicy,
            isTwoPane = isTwoPane,
            isTallTablet = isTallTablet,
            onNavigate = onNavigate
        )
        NethrPage.INPUT -> InputGesturesPageContent(
            hasAccessibilityPermission = hasAccessibilityPermission,
            isTwoPane = isTwoPane,
            isTallTablet = isTallTablet
        )
        NethrPage.TRANSFERS -> TransfersDiagnosticsPageContent(
            connectionState = connectionState,
            transfers = transfers,
            diagLogs = diagLogs,
            hasOverlayPermission = hasOverlayPermission,
            hasAccessibilityPermission = hasAccessibilityPermission,
            isTwoPane = isTwoPane,
            isTallTablet = isTallTablet,
            onSendFiles = onSendFiles,
            onClearLogs = onClearLogs
        )
        NethrPage.SETTINGS -> SettingsPageContent(
            themeMode = themeMode,
            overlayFallbackPolicy = overlayFallbackPolicy,
            isTwoPane = isTwoPane,
            isTallTablet = isTallTablet,
            onThemeModeChange = onThemeModeChange,
            onOverlayPolicyChange = onOverlayPolicyChange,
            onOpenNotificationSettings = onOpenNotificationSettings,
            onOpenOnboarding = onOpenOnboarding,
            onResetPreferences = onResetPreferences,
            onNavigate = onNavigate
        )
        NethrPage.ABOUT -> AboutHelpPageContent(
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
    showBackArrow: Boolean,
    connected: Boolean,
    reconnecting: Boolean,
    onBack: () -> Unit,
    onShowDesktopQr: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenPrivacy: () -> Unit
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
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                if (showBackArrow) {
                    IconButton(onClick = onBack, modifier = Modifier.size(36.dp)) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = NethrColors.TextPrimary
                        )
                    }
                } else {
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
                }
                Column {
                    Text(
                        text = if (currentPage == NethrPage.BRIDGE) "NethrLink" else currentPage.title,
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
                horizontalArrangement = Arrangement.spacedBy(2.dp)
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
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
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
                    Icon(Icons.Default.QrCode2, contentDescription = "Get Desktop App QR", tint = NethrColors.TextSecondary)
                }
                IconButton(onClick = onOpenAbout) {
                    Icon(Icons.AutoMirrored.Filled.HelpOutline, contentDescription = "About & Help", tint = NethrColors.TextSecondary)
                }
                IconButton(onClick = onOpenPrivacy) {
                    Icon(Icons.Default.PrivacyTip, contentDescription = "Privacy Policy", tint = NethrColors.TextSecondary)
                }
            }
        }
    }
}
