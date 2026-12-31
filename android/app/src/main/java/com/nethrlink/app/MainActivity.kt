package com.nethrlink.app

import android.Manifest
import android.app.AppOpsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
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
import com.nethrlink.app.net.FileTransferHelper
import com.nethrlink.app.net.FileTransferProgress
import com.nethrlink.app.net.NethrDiagLog
import com.nethrlink.app.net.TransferHistoryStore
import com.nethrlink.app.overlay.CursorOverlayController
import com.nethrlink.app.overlay.OverlayHostPolicy
import com.nethrlink.app.proto.NethrProto
import com.nethrlink.app.service.NethrLinkService
import com.nethrlink.app.ui.MainScreen
import com.nethrlink.app.ui.NethrLinkTheme
import com.nethrlink.app.ui.OnboardingScreen
import com.nethrlink.app.ui.SetupChecklistState
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {

    private var linkService by mutableStateOf<NethrLinkService?>(null)
    private var hasDeveloperOptions by mutableStateOf(false)
    private var hasUsbDebugging by mutableStateOf(false)
    private var hasOverlay by mutableStateOf(false)
    private var hasAccessibility by mutableStateOf(false)
    private var accessibilityEnabledInSettings by mutableStateOf(false)

    private val fallbackConn = MutableStateFlow(ConnectionUiState())
    private val fallbackTransfers = MutableStateFlow<List<FileTransferProgress>>(emptyList())
    private val fallbackCursorStyle = MutableStateFlow(NethrProto.CursorStylePayload())
    private val pendingShareUris = mutableListOf<Uri>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var appOpsManager: AppOpsManager? = null
    private var overlayOpWatcherRegistered = false
    private var settingsObserverRegistered = false

    private val overlayRecheckRunnable = Runnable {
        refreshPermissionsAndOverlay()
    }

    private val overlayOpListener = AppOpsManager.OnOpChangedListener { op, pkg ->
        if (op == AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW && pkg == packageName) {
            mainHandler.post { refreshPermissionsAndOverlay() }
        }
    }

    private val devSettingsObserver = object : ContentObserver(mainHandler) {
        override fun onChange(selfChange: Boolean) {
            refreshPermissionsAndOverlay()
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
        TransferHistoryStore.ensureLoaded(this)
        val initialOnboardingDone = prefs.getBoolean("onboarding_completed", false)
        val initialDevMode = prefs.getBoolean("dev_mode", false)
        val initialOverlayPolicy = OverlayHostPolicy.OverlayFallbackPolicy.fromPref(
            prefs.getString("overlay_fallback_policy", OverlayHostPolicy.OverlayFallbackPolicy.AUTO.prefValue)
        )
        CursorOverlayController.fallbackPolicy = initialOverlayPolicy
        NethrDiagLog.append("App", "Started NethrLink v11.9.1 (theme=obsidian_portal, devMode=$initialDevMode, overlayPolicy=${initialOverlayPolicy.prefValue})")

        val openAboutDeviceFn = {
            val deviceInfo = Intent(Settings.ACTION_DEVICE_INFO_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val fallbackSettings = Intent(Settings.ACTION_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { startActivity(deviceInfo) }.recoverCatching { startActivity(fallbackSettings) }
            Unit
        }
        val openDeveloperOptionsFn = {
            val devIntent = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val deviceInfo = Intent(Settings.ACTION_DEVICE_INFO_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val fallbackSettings = Intent(Settings.ACTION_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { startActivity(devIntent) }
                .recoverCatching { startActivity(deviceInfo) }
                .recoverCatching { startActivity(fallbackSettings) }
            Unit
        }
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
        val openNotificationSettingsFn = {
            val i = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                }
            } else {
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
            }
            runCatching { startActivity(i) }
            Unit
        }
        setContent {
            var devMode by remember { mutableStateOf(initialDevMode) }
            var overlayFallbackPolicy by remember { mutableStateOf(initialOverlayPolicy) }

            NethrLinkTheme {
                var showOnboarding by remember { mutableStateOf(!initialOnboardingDone) }
                val serviceRunning by NethrAccessibilityService.runningState.collectAsState()
                val effectiveHasAccessibility = hasAccessibility || serviceRunning
                val showRestrictedHint = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                val connState by (linkService?.clientManager?.uiState ?: fallbackConn).collectAsState()
                val transfers by (linkService?.clientManager?.transfers ?: fallbackTransfers).collectAsState()
                val transferHistory by TransferHistoryStore.entries.collectAsState()
                val cursorStyle by (linkService?.cursorStyle ?: fallbackCursorStyle).collectAsState()
                val diagLogs by NethrDiagLog.entries.collectAsState()
                val setupChecklistState = SetupChecklistState(
                    developerOptionsEnabled = hasDeveloperOptions,
                    usbDebuggingEnabled = hasUsbDebugging,
                    overlayGranted = hasOverlay,
                    accessibilityEnabled = effectiveHasAccessibility,
                    connected = connState.connected
                )

                LaunchedEffect(connState.connected, connState.statusMessage) {
                    NethrDiagLog.append(
                        "USB",
                        "connected=${connState.connected} transport=${connState.transportLabel} status=${connState.statusMessage}"
                    )
                }

                LaunchedEffect(hasOverlay, effectiveHasAccessibility, linkService) {
                    if (hasOverlay || effectiveHasAccessibility) {
                        linkService?.attachOverlayIfPermitted()
                    }
                }

                if (showOnboarding) {
                    OnboardingScreen(
                        setupChecklistState = setupChecklistState,
                        accessibilityEnabledInSettings = accessibilityEnabledInSettings && !effectiveHasAccessibility,
                        showRestrictedSettingsHint = showRestrictedHint,
                        onOpenAboutDevice = openAboutDeviceFn,
                        onOpenDeveloperOptions = openDeveloperOptionsFn,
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
                        transferHistory = transferHistory,
                        diagLogs = diagLogs,
                        setupChecklistState = setupChecklistState,
                        accessibilityEnabledInSettings = accessibilityEnabledInSettings && !effectiveHasAccessibility,
                        showRestrictedSettingsHint = showRestrictedHint,
                        devMode = devMode,
                        overlayFallbackPolicy = overlayFallbackPolicy,
                        cursorStyle = cursorStyle,
                        onCursorStyleChange = { fillArgb, borderArgb ->
                            linkService?.setLocalCursorStyle(fillArgb, borderArgb)
                        },
                        onCursorStyleReset = {
                            linkService?.resetLocalCursorStyle()
                        },
                        onDevModeChange = { next ->
                            devMode = next
                            prefs.edit().putBoolean("dev_mode", next).apply()
                            NethrDiagLog.append("Prefs", "Developer Mode set to $next")
                        },
                        onOverlayPolicyChange = { next ->
                            overlayFallbackPolicy = next
                            CursorOverlayController.fallbackPolicy = next
                            prefs.edit().putString("overlay_fallback_policy", next.prefValue).apply()
                            linkService?.attachOverlayIfPermitted()
                            NethrDiagLog.append("Overlay", "Fallback policy set to ${next.label}")
                        },
                        onOpenAboutDevice = openAboutDeviceFn,
                        onOpenDeveloperOptions = openDeveloperOptionsFn,
                        onRequestOverlay = requestOverlayFn,
                        onRequestAccessibility = requestA11yFn,
                        onOpenAppInfo = openAppInfoFn,
                        onOpenNotificationSettings = openNotificationSettingsFn,
                        onDisconnect = {
                            linkService?.disconnectFromUi()
                            NethrDiagLog.append("USB", "User tapped Disconnect")
                        },
                        onSendFiles = {
                            filePickerLauncher.launch(arrayOf("*/*"))
                        },
                        onRevealFile = { tx ->
                            FileTransferHelper.revealReceivedFile(this@MainActivity, tx.savedUriString, tx.fileName)
                        },
                        onOpenFile = { tx ->
                            val opened = FileTransferHelper.openReceivedFile(this@MainActivity, tx.savedUriString, tx.fileName)
                            if (!opened) {
                                Toast.makeText(this@MainActivity, "No app found to open ${tx.fileName}", Toast.LENGTH_SHORT).show()
                            }
                        },
                        onClearTransferHistory = {
                            TransferHistoryStore.clear(this@MainActivity)
                        },
                        onDeleteTransfer = { tx ->
                            Thread {
                                val result = FileTransferHelper.deleteReceivedFile(
                                    this@MainActivity,
                                    tx.savedUriString,
                                    tx.fileName
                                )
                                runOnUiThread {
                                    when (result) {
                                        is FileTransferHelper.DeleteFileResult.Deleted -> {
                                            linkService?.clientManager?.removeTransfer(tx.transferId, tx.direction)
                                            NethrDiagLog.append("Transfer", "Deleted received file: ${tx.fileName}")
                                            Toast.makeText(this@MainActivity, "Deleted ${tx.fileName}", Toast.LENGTH_SHORT).show()
                                        }
                                        is FileTransferHelper.DeleteFileResult.Missing -> {
                                            linkService?.clientManager?.removeTransfer(tx.transferId, tx.direction)
                                            NethrDiagLog.append("Transfer", "Removed missing received entry: ${tx.fileName}")
                                            Toast.makeText(
                                                this@MainActivity,
                                                "Removed entry — ${tx.fileName} was already missing",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                        is FileTransferHelper.DeleteFileResult.Failed -> {
                                            NethrDiagLog.append("Transfer", "Delete failed for ${tx.fileName}: ${result.reason}")
                                            Toast.makeText(
                                                this@MainActivity,
                                                "Could not delete ${tx.fileName}: ${result.reason}",
                                                Toast.LENGTH_LONG
                                            ).show()
                                        }
                                    }
                                }
                            }.start()
                        },
                        onClearLogs = {
                            NethrDiagLog.clear()
                        },
                        onResetPreferences = {
                            devMode = false
                            overlayFallbackPolicy = OverlayHostPolicy.OverlayFallbackPolicy.AUTO
                            CursorOverlayController.fallbackPolicy = OverlayHostPolicy.OverlayFallbackPolicy.AUTO
                            prefs.edit()
                                .putBoolean("dev_mode", false)
                                .putString("overlay_fallback_policy", OverlayHostPolicy.OverlayFallbackPolicy.AUTO.prefValue)
                                .putBoolean("onboarding_completed", false)
                                .apply()
                            NethrDiagLog.append("Prefs", "Local preferences reset to defaults")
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
        val devOptionsNow = runCatching {
            Settings.Global.getInt(contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1
        }.getOrDefault(false)
        val adbNow = runCatching {
            Settings.Global.getInt(contentResolver, Settings.Global.ADB_ENABLED, 0) == 1
        }.getOrDefault(false)
        val overlayNow = Settings.canDrawOverlays(this)
        val a11yNow = NethrAccessibilityService.isRunning()
        val a11yEnabled = NethrAccessibilityService.isEnabledInSettings(this)
        hasDeveloperOptions = devOptionsNow || adbNow
        hasUsbDebugging = adbNow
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
        if (!settingsObserverRegistered) {
            runCatching {
                contentResolver.registerContentObserver(
                    Settings.Global.getUriFor(Settings.Global.DEVELOPMENT_SETTINGS_ENABLED),
                    false,
                    devSettingsObserver
                )
                contentResolver.registerContentObserver(
                    Settings.Global.getUriFor(Settings.Global.ADB_ENABLED),
                    false,
                    devSettingsObserver
                )
                settingsObserverRegistered = true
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
        if (settingsObserverRegistered) {
            runCatching { contentResolver.unregisterContentObserver(devSettingsObserver) }
            settingsObserverRegistered = false
        }
        super.onStop()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(overlayRecheckRunnable)
        runCatching { unbindService(serviceConn) }
        super.onDestroy()
    }
}
