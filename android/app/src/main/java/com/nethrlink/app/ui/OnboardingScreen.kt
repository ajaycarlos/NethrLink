package com.nethrlink.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Usb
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nethrlink.app.R
import kotlinx.coroutines.launch

@Composable
fun OnboardingScreen(
    setupChecklistState: SetupChecklistState,
    accessibilityEnabledInSettings: Boolean = false,
    showRestrictedSettingsHint: Boolean = true,
    onOpenAboutDevice: () -> Unit = {},
    onOpenDeveloperOptions: () -> Unit = {},
    onRequestOverlay: () -> Unit,
    onRequestAccessibility: () -> Unit,
    onOpenAppInfo: () -> Unit = {},
    onFinish: () -> Unit
) {
    val pageCount = 4
    val pagerState = rememberPagerState(pageCount = { pageCount })
    val scope = rememberCoroutineScope()

    Scaffold(
        containerColor = NethrColors.CanvasBg,
        contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    ) { padding ->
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
                    .padding(horizontal = NethrSpace.xl, vertical = NethrSpace.lg),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(NethrSpace.sm)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_nethrlink_logo),
                            contentDescription = "NethrLink",
                            modifier = Modifier
                                .size(24.dp)
                                .clip(RoundedCornerShape(6.dp))
                        )
                        Text(
                            text = "NethrLink Setup",
                            style = MaterialTheme.typography.titleMedium,
                            color = NethrColors.TextSecondary
                        )
                    }
                    TextButton(onClick = onFinish) {
                        Text("Skip", color = NethrColors.TextMuted)
                    }
                }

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
                            .padding(vertical = NethrSpace.sm),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        when (page) {
                            0 -> WelcomeStep()
                            1 -> InstallDesktopStep()
                            2 -> GuidedSetupStep(
                                state = setupChecklistState,
                                accessibilityEnabledInSettings = accessibilityEnabledInSettings,
                                showRestrictedSettingsHint = showRestrictedSettingsHint,
                                onOpenAboutDevice = onOpenAboutDevice,
                                onOpenDeveloperOptions = onOpenDeveloperOptions,
                                onRequestOverlay = onRequestOverlay,
                                onRequestAccessibility = onRequestAccessibility,
                                onOpenAppInfo = onOpenAppInfo
                            )
                            3 -> ConnectStep(allReady = setupChecklistState.allReady)
                        }
                    }
                }

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(NethrSpace.lg)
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
                                    .padding(horizontal = NethrSpace.xs)
                                    .height(4.dp)
                                    .width(if (selected) 24.dp else 8.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(
                                        if (selected) NethrColors.AccentPrimary else NethrColors.Surface3
                                    )
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(NethrSpace.md)
                    ) {
                        if (pagerState.currentPage > 0) {
                            OutlinedButton(
                                onClick = {
                                    scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
                                },
                                shape = RoundedCornerShape(NethrSpace.radiusSm),
                                border = BorderStroke(1.dp, NethrColors.BorderSubtle),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp)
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
                            shape = RoundedCornerShape(NethrSpace.radiusSm),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = NethrColors.AccentBtn,
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .weight(if (pagerState.currentPage > 0) 1.6f else 1f)
                                .height(46.dp)
                        ) {
                            Text(
                                text = if (isLast) "Open Dashboard" else "Continue",
                                fontWeight = FontWeight.SemiBold
                            )
                            if (!isLast) {
                                Spacer(Modifier.width(NethrSpace.sm))
                                Icon(
                                    Icons.AutoMirrored.Rounded.ArrowForward,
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
        verticalArrangement = Arrangement.spacedBy(NethrSpace.lg),
        modifier = Modifier.fillMaxWidth()
    ) {
        Image(
            painter = painterResource(id = R.drawable.ic_nethrlink_logo),
            contentDescription = "NethrLink",
            modifier = Modifier
                .size(72.dp)
                .clip(RoundedCornerShape(NethrSpace.radiusLg))
        )

        Text(
            text = "Welcome to NethrLink",
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center
        )
        Text(
            text = "Use your computer's mouse, keyboard, and clipboard seamlessly on this Android device over a wired USB cable.",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center
        )

        Column(verticalArrangement = Arrangement.spacedBy(NethrSpace.sm), modifier = Modifier.fillMaxWidth()) {
            FeatureHighlightRow(
                icon = Icons.Rounded.TouchApp,
                title = "Natural Cursor & Scroll",
                subtitle = "Glide off your PC monitor edge to tap, drag, scroll smoothly, and type."
            )
            FeatureHighlightRow(
                icon = Icons.Rounded.Usb,
                title = "Direct Wired USB Link",
                subtitle = "Plug in a USB cable with USB Debugging enabled for instant response."
            )
        }
    }
}

@Composable
private fun InstallDesktopStep() {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(NethrSpace.md),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = "Step 1: Install on Your PC",
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center
        )
        Text(
            text = "NethrLink pairs your Android device with NethrLink Desktop on Windows or Linux.",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center
        )
        ReleasesQrCard(
            qrSize = 180.dp,
            title = "Download NethrLink Desktop",
            subtitle = "Scan this QR code with your phone or open the link on your computer to download the installer."
        )
    }
}

@Composable
private fun GuidedSetupStep(
    state: SetupChecklistState,
    accessibilityEnabledInSettings: Boolean,
    showRestrictedSettingsHint: Boolean,
    onOpenAboutDevice: () -> Unit,
    onOpenDeveloperOptions: () -> Unit,
    onRequestOverlay: () -> Unit,
    onRequestAccessibility: () -> Unit,
    onOpenAppInfo: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(NethrSpace.md),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = "Step 2: Device Setup",
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center
        )
        Text(
            text = "Follow each check below. Status updates automatically when you return from Android Settings.",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center
        )
        GuidedSetupChecklistCard(
            state = state,
            accessibilityEnabledInSettings = accessibilityEnabledInSettings,
            showRestrictedSettingsHint = showRestrictedSettingsHint,
            onOpenAboutDevice = onOpenAboutDevice,
            onOpenDeveloperOptions = onOpenDeveloperOptions,
            onRequestOverlay = onRequestOverlay,
            onRequestAccessibility = onRequestAccessibility,
            onOpenAppInfo = onOpenAppInfo,
            collapsibleWhenReady = false
        )
    }
}

@Composable
private fun ConnectStep(allReady: Boolean) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(NethrSpace.lg),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = if (allReady) "Step 3: Ready to Connect!" else "Step 3: Connect via USB",
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center
        )
        Text(
            text = if (allReady) {
                "All device permissions and USB debugging checks passed. Plug in your cable and click Connect in NethrLink Desktop."
            } else {
                "Open NethrLink Desktop on your computer, link via USB cable, and finish any remaining checklist steps on Home."
            },
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center
        )

        Surface(
            shape = RoundedCornerShape(NethrSpace.radiusLg),
            color = NethrColors.Surface1,
            border = BorderStroke(
                1.dp,
                if (allReady) NethrColors.SuccessEmerald.copy(alpha = 0.5f) else NethrColors.BorderSubtle
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(NethrSpace.lg),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(NethrSpace.md)
            ) {
                Icon(
                    imageVector = if (allReady) Icons.Rounded.CheckCircle else Icons.Rounded.Usb,
                    contentDescription = null,
                    tint = NethrColors.SuccessEmerald
                )
                Column {
                    Text(
                        if (allReady) "Ready for Wired Connection" else "Wired USB Cable",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        "On Desktop, drag the connected device block to the side where your physical device sits for natural cursor crossing.",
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
        shape = RoundedCornerShape(NethrSpace.radiusMd),
        color = NethrColors.Surface1,
        border = BorderStroke(1.dp, NethrColors.BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(NethrSpace.lg),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(NethrSpace.md)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(NethrSpace.radiusSm))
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
