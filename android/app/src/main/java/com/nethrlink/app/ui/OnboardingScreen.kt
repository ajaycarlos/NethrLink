package com.nethrlink.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
fun OnboardingScreen(
    hasOverlayPermission: Boolean,
    hasAccessibilityPermission: Boolean,
    accessibilityEnabledInSettings: Boolean = false,
    showRestrictedSettingsHint: Boolean = true,
    onRequestOverlay: () -> Unit,
    onRequestAccessibility: () -> Unit,
    onOpenAppInfo: () -> Unit = {},
    onScanQrAndFinish: () -> Unit,
    onFinish: () -> Unit
) {
    val pageCount = 4
    val pagerState = rememberPagerState(pageCount = { pageCount })
    val scope = rememberCoroutineScope()

    Scaffold(containerColor = NethrColors.CanvasBg) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 580.dp)
                    .fillMaxSize()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Top Skip bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "NethrLink Setup",
                        style = MaterialTheme.typography.titleMedium,
                        color = NethrColors.TextSecondary
                    )
                    TextButton(onClick = onFinish) {
                        Text("Skip", color = NethrColors.TextMuted)
                    }
                }

                // Pager Content
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) { page ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        when (page) {
                            0 -> WelcomeStep()
                            1 -> InstallDesktopStep()
                            2 -> PermissionsStep(
                                hasOverlayPermission = hasOverlayPermission,
                                hasAccessibilityPermission = hasAccessibilityPermission,
                                accessibilityEnabledInSettings = accessibilityEnabledInSettings,
                                showRestrictedSettingsHint = showRestrictedSettingsHint,
                                onRequestOverlay = onRequestOverlay,
                                onRequestAccessibility = onRequestAccessibility,
                                onOpenAppInfo = onOpenAppInfo
                            )
                            3 -> ConnectStep(onScanQrAndFinish = onScanQrAndFinish)
                        }
                    }
                }

                // Bottom Dots + Back / Next / Get Started
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        repeat(pageCount) { idx ->
                            val selected = pagerState.currentPage == idx
                            Box(
                                modifier = Modifier
                                    .padding(horizontal = 4.dp)
                                    .height(8.dp)
                                    .width(if (selected) 24.dp else 8.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (selected) NethrColors.AccentViolet else NethrColors.Surface3
                                    )
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (pagerState.currentPage > 0) {
                            OutlinedButton(
                                onClick = {
                                    scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
                                },
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, NethrColors.BorderSubtle),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                            ) {
                                Text("Back", color = NethrColors.TextPrimary)
                            }
                        }

                        val isLast = pagerState.currentPage == pageCount - 1
                        Button(
                            onClick = {
                                if (isLast) {
                                    onFinish()
                                } else {
                                    scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isLast) NethrColors.SuccessEmerald else NethrColors.AccentViolet,
                                contentColor = if (isLast) NethrColors.CanvasBg else Color.White
                            ),
                            modifier = Modifier
                                .weight(if (pagerState.currentPage > 0) 1.6f else 1f)
                                .height(48.dp)
                        ) {
                            Text(
                                text = if (isLast) "Open Dashboard" else "Continue",
                                fontWeight = FontWeight.SemiBold
                            )
                            if (!isLast) {
                                Spacer(Modifier.width(8.dp))
                                Icon(
                                    Icons.AutoMirrored.Filled.ArrowForward,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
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
private fun WelcomeStep() {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .size(88.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(
                    Brush.linearGradient(
                        listOf(NethrColors.AccentViolet, NethrColors.AccentMagenta)
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Devices,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(44.dp)
            )
        }

        Text(
            text = "Welcome to NethrLink",
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center
        )
        Text(
            text = "Use your computer's mouse, keyboard, and clipboard seamlessly on this Android device—over Wi-Fi or USB.",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center
        )

        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            FeatureHighlightRow(
                icon = Icons.Default.TouchApp,
                title = "Natural Cursor & Scroll",
                subtitle = "Glide off your PC monitor edge to tap, drag, scroll smoothly, and type."
            )
            FeatureHighlightRow(
                icon = Icons.Default.Wifi,
                title = "Encrypted Wi-Fi or Instant USB",
                subtitle = "Pair wirelessly with a QR code or plug in via USB cable."
            )
        }
    }
}

@Composable
private fun InstallDesktopStep() {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = "Step 1: Install on Your PC",
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center
        )
        Text(
            text = "NethrLink pairs your Android device with the NethrLink Desktop app on Windows or Linux.",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center
        )
        ReleasesQrCard(
            qrSize = 180.dp,
            title = "Download NethrLink Desktop",
            subtitle = "Scan this QR code with your phone or open the releases page on your PC to grab the installer."
        )
    }
}

@Composable
private fun PermissionsStep(
    hasOverlayPermission: Boolean,
    hasAccessibilityPermission: Boolean,
    accessibilityEnabledInSettings: Boolean,
    showRestrictedSettingsHint: Boolean,
    onRequestOverlay: () -> Unit,
    onRequestAccessibility: () -> Unit,
    onOpenAppInfo: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = "Step 2: Enable Control",
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center
        )
        Text(
            text = "Grant these two Android permissions so NethrLink can show your pointer and translate clicks, scrolls, and typing.",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center
        )

        PermissionActionCard(
            icon = Icons.Default.Layers,
            title = "Cursor Pointer Overlay",
            description = "Allows the cursor arrow to appear cleanly above any app you use.",
            granted = hasOverlayPermission,
            actionLabel = "Allow Display Over Apps",
            onAction = onRequestOverlay
        )

        PermissionActionCard(
            icon = Icons.Default.AccessibilityNew,
            title = "Input Control Service",
            description = "Enable NethrLink Input Portal in Accessibility so clicks, gestures, and keys work.",
            granted = hasAccessibilityPermission,
            actionLabel = "Open Accessibility",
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
private fun ConnectStep(onScanQrAndFinish: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = "Step 3: Connect to Your PC",
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center
        )
        Text(
            text = "Open NethrLink Desktop on your computer and link over the same Wi-Fi network or a USB cable.",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center
        )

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
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Default.Wifi, contentDescription = null, tint = NethrColors.AccentMagenta)
                    Column {
                        Text("Wireless (Wi-Fi)", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Click \"Pair Wi-Fi\" on your PC and scan the QR code or enter the 6-digit PIN.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                Button(
                    onClick = onScanQrAndFinish,
                    colors = ButtonDefaults.buttonColors(containerColor = NethrColors.AccentViolet),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                ) {
                    Icon(Icons.Default.QrCodeScanner, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Scan Desktop Pairing QR", fontWeight = FontWeight.SemiBold)
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = NethrColors.Surface1,
            border = BorderStroke(1.dp, NethrColors.BorderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Default.Usb, contentDescription = null, tint = NethrColors.SuccessEmerald)
                Column {
                    Text("Wired (USB Cable)", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Turn on USB Debugging in Developer Options, plug in your cable, and click Connect on Desktop.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}

@Composable
private fun FeatureHighlightRow(
    icon: ImageVector,
    title: String,
    subtitle: String
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = NethrColors.Surface1,
        border = BorderStroke(1.dp, NethrColors.BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(NethrColors.Surface2),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = NethrColors.SuccessEmerald)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun PermissionActionCard(
    icon: ImageVector,
    title: String,
    description: String,
    granted: Boolean,
    actionLabel: String,
    onAction: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = NethrColors.Surface1,
        border = BorderStroke(
            1.dp,
            if (granted) NethrColors.SuccessEmerald.copy(alpha = 0.5f) else NethrColors.BorderSubtle
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        icon,
                        contentDescription = null,
                        tint = if (granted) NethrColors.SuccessEmerald else NethrColors.WarningAmber
                    )
                    Text(title, style = MaterialTheme.typography.titleMedium)
                }
                if (granted) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            Icons.Default.CheckCircle,
                            contentDescription = "Granted",
                            tint = NethrColors.SuccessEmerald,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            "Ready",
                            style = MaterialTheme.typography.labelMedium,
                            color = NethrColors.SuccessEmerald
                        )
                    }
                }
            }
            Text(description, style = MaterialTheme.typography.bodySmall, color = NethrColors.TextSecondary)
            if (!granted) {
                Button(
                    onClick = onAction,
                    colors = ButtonDefaults.buttonColors(containerColor = NethrColors.AccentViolet),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(actionLabel, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
