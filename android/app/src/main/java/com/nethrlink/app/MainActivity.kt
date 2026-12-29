package com.nethrlink.app

import android.Manifest
import android.app.AppOpsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.nethrlink.app.accessibility.NethrAccessibilityService
import com.nethrlink.app.net.ConnectionUiState
import com.nethrlink.app.net.FileTransferProgress
import com.nethrlink.app.service.NethrLinkService
import com.nethrlink.app.ui.MainScreen
import com.nethrlink.app.ui.NethrLinkTheme
import com.nethrlink.app.ui.OnboardingScreen
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {

    private var linkService by mutableStateOf<NethrLinkService?>(null)
    private var hasOverlay by mutableStateOf(false)
    private var hasAccessibility by mutableStateOf(false)
    private var accessibilityEnabledInSettings by mutableStateOf(false)

    private val fallbackConn = MutableStateFlow(ConnectionUiState())
    private val fallbackTransfers = MutableStateFlow<List<FileTransferProgress>>(emptyList())
    private val pendingShareUris = mutableListOf<Uri>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var appOpsManager: AppOpsManager? = null
    private var overlayOpWatcherRegistered = false

    private val overlayRecheckRunnable = Runnable {
        refreshPermissionsAndOverlay()
    }

    private val overlayOpListener = AppOpsManager.OnOpChangedListener { op, pkg ->
        if (op == AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW && pkg == packageName) {
            mainHandler.post { refreshPermissionsAndOverlay() }
        }
    }

    private val notifPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    private val filePickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (!uris.isNullOrEmpty()) {
            sendOrQueueUris(uris)
        }
    }

    private val serviceConn = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val b = binder as? NethrLinkService.LocalBinder ?: return
            val svc = b.getService()
            linkService = svc
            refreshPermissionsAndOverlay()
            if (pendingShareUris.isNotEmpty()) {
                val batch = pendingShareUris.toList()
                pendingShareUris.clear()
                batch.forEach { svc.clientManager.sendFileUri(it) }
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            linkService = null
        }
    }

    private fun sendOrQueueUris(uris: List<Uri>) {
        val svc = linkService
        if (svc != null) {
            uris.forEach { svc.clientManager.sendFileUri(it) }
        } else {
            pendingShareUris.addAll(uris)
        }
    }

    private fun handleIncomingShareIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            Intent.ACTION_SEND -> {
                @Suppress("DEPRECATION")
                val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                if (uri != null) sendOrQueueUris(listOf(uri))
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                @Suppress("DEPRECATION")
                val list = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
                }
                if (!list.isNullOrEmpty()) sendOrQueueUris(list)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        val svcIntent = Intent(this, NethrLinkService::class.java)
        runCatching { startService(svcIntent) }.recoverCatching {
            ContextCompat.startForegroundService(
                this,
                Intent(svcIntent).putExtra(NethrLinkService.EXTRA_FOREGROUND_REQUIRED, true)
            )
        }
        runCatching { bindService(svcIntent, serviceConn, Context.BIND_AUTO_CREATE) }
        appOpsManager = getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
        handleIncomingShareIntent(intent)

        val prefs = getSharedPreferences("nethrlink_prefs", Context.MODE_PRIVATE)
        val initialOnboardingDone = prefs.getBoolean("onboarding_completed", false)

        val requestOverlayFn = {
            val i = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            runCatching { startActivity(i) }
            Unit
        }
        val requestA11yFn = {
            runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            Unit
        }
        val openAppInfoFn = {
            val i = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", packageName, null)
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { startActivity(i) }
            Unit
        }
        setContent {
            NethrLinkTheme {
                var showOnboarding by remember { mutableStateOf(!initialOnboardingDone) }
                val serviceRunning by NethrAccessibilityService.runningState.collectAsState()
                val effectiveHasAccessibility = hasAccessibility || serviceRunning
                val showRestrictedHint = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                val connState by (linkService?.clientManager?.uiState ?: fallbackConn).collectAsState()
                val transfers by (linkService?.clientManager?.transfers ?: fallbackTransfers).collectAsState()

                LaunchedEffect(hasOverlay, effectiveHasAccessibility, linkService) {
                    if (hasOverlay || effectiveHasAccessibility) {
                        linkService?.attachOverlayIfPermitted()
                    }
                }

                if (showOnboarding) {
                    OnboardingScreen(
                        hasOverlayPermission = hasOverlay,
                        hasAccessibilityPermission = effectiveHasAccessibility,
                        accessibilityEnabledInSettings = accessibilityEnabledInSettings && !effectiveHasAccessibility,
                        showRestrictedSettingsHint = showRestrictedHint,
                        onRequestOverlay = requestOverlayFn,
                        onRequestAccessibility = requestA11yFn,
                        onOpenAppInfo = openAppInfoFn,
                        onFinish = {
                            prefs.edit().putBoolean("onboarding_completed", true).apply()
                            showOnboarding = false
                        }
                    )
                } else {
                    MainScreen(
                        connectionState = connState,
                        transfers = transfers,
                        hasOverlayPermission = hasOverlay,
                        hasAccessibilityPermission = effectiveHasAccessibility,
                        accessibilityEnabledInSettings = accessibilityEnabledInSettings && !effectiveHasAccessibility,
                        showRestrictedSettingsHint = showRestrictedHint,
                        onRequestOverlay = requestOverlayFn,
                        onRequestAccessibility = requestA11yFn,
                        onOpenAppInfo = openAppInfoFn,
                        onDisconnect = {
                            linkService?.disconnectFromUi()
                        },
                        onSendFiles = {
                            filePickerLauncher.launch(arrayOf("*/*"))
                        },
                        onOpenOnboarding = {
                            showOnboarding = true
                        }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingShareIntent(intent)
    }

    private fun refreshPermissionsAndOverlay() {
        val overlayNow = Settings.canDrawOverlays(this)
        val a11yNow = NethrAccessibilityService.isRunning()
        val a11yEnabled = NethrAccessibilityService.isEnabledInSettings(this)
        hasOverlay = overlayNow
        hasAccessibility = a11yNow
        accessibilityEnabledInSettings = a11yEnabled
        if (overlayNow || a11yNow) {
            linkService?.attachOverlayIfPermitted()
        }
    }

    override fun onStart() {
        super.onStart()
        if (!overlayOpWatcherRegistered) {
            runCatching {
                appOpsManager?.startWatchingMode(
                    AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW,
                    packageName,
                    overlayOpListener
                )
                overlayOpWatcherRegistered = true
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionsAndOverlay()
        // Android 10 AppOps overlay toggle can propagate slightly after onResume(); re-check once after 280ms.
        mainHandler.removeCallbacks(overlayRecheckRunnable)
        mainHandler.postDelayed(overlayRecheckRunnable, 280L)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            refreshPermissionsAndOverlay()
        }
    }

    override fun onPause() {
        mainHandler.removeCallbacks(overlayRecheckRunnable)
        super.onPause()
    }

    override fun onStop() {
        if (overlayOpWatcherRegistered) {
            runCatching { appOpsManager?.stopWatchingMode(overlayOpListener) }
            overlayOpWatcherRegistered = false
        }
        super.onStop()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(overlayRecheckRunnable)
        runCatching { unbindService(serviceConn) }
        super.onDestroy()
    }
}
