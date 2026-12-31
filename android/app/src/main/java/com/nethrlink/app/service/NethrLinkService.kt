package com.nethrlink.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Binder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.Display
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.nethrlink.app.MainActivity
import android.provider.Settings
import com.nethrlink.app.R
import com.nethrlink.app.accessibility.AdbInputBridge
import com.nethrlink.app.accessibility.NethrAccessibilityService
import com.nethrlink.app.net.InputDispatchListener
import com.nethrlink.app.net.NethrClientManager
import com.nethrlink.app.overlay.CursorOverlayController
import com.nethrlink.app.proto.NethrProto
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

class NethrLinkService : Service(), InputDispatchListener {

    companion object {
        const val CHANNEL_ID = "nethrlink_usb_channel"
        const val TRANSFER_CHANNEL_ID = "nethrlink_transfer_channel"
        private const val OBSOLETE_PORTAL_CHANNEL_ID = "nethrlink_portal_channel"
        const val NOTIF_ID = 1001
        const val ACTION_DISCONNECT = "com.nethrlink.app.ACTION_DISCONNECT"
        const val EXTRA_FOREGROUND_REQUIRED = "com.nethrlink.app.EXTRA_FOREGROUND_REQUIRED"
        private const val ACTION_USB_STATE = "android.hardware.usb.action.USB_STATE"
        private const val EXTRA_USB_CONNECTED = "connected"

        internal fun shouldTearDownOnUsbBroadcast(
            previousUsbConnected: Boolean?,
            currentUsbConnected: Boolean,
            sessionActive: Boolean
        ): Boolean =
            (previousUsbConnected == true && !currentUsbConnected) || (sessionActive && !currentUsbConnected)

        @Volatile
        private var activeRef: WeakReference<NethrLinkService>? = null

        fun syncClipboardToDesktop(text: String) {
            if (text.isEmpty()) return
            activeRef?.get()?.syncLocalClipboardIfNew(text)
        }

        fun suppressLocalClipboardSync(durationMs: Long = 900L) {
            val svc = activeRef?.get() ?: return
            svc.suppressLocalClipboardUntilMs =
                maxOf(svc.suppressLocalClipboardUntilMs, SystemClock.elapsedRealtime() + durationMs)
        }
    }

    inner class LocalBinder : Binder() {
        fun getService(): NethrLinkService = this@NethrLinkService
    }

    private val binder = LocalBinder()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val inputEpoch = AtomicLong(1L)
    private val sessionActive = AtomicBoolean(false)
    private val sessionNotifEpoch = AtomicLong(0L)
    lateinit var clientManager: NethrClientManager
        private set

    private var displayManager: DisplayManager? = null
    private var clipboardManager: ClipboardManager? = null
    private var sessionWakeLock: PowerManager.WakeLock? = null
    private val wakeLockLock = Any()
    private var isBound = false
    private var lastUsbConnected: Boolean? = null
    private var usbReceiverRegistered = false

    @Volatile
    private var isServiceDestroyed = false

    @Volatile
    private var lastRemoteClipboardText: String? = null

    @Volatile
    private var lastRemoteClipboardAtMs: Long = 0L

    @Volatile
    private var lastSyncedLocalClipboard: String? = null

    @Volatile
    private var lastRemoteFileUriString: String? = null

    @Volatile
    private var lastRemoteFileAtMs: Long = 0L

    @Volatile
    private var lastSyncedLocalFileUri: String? = null

    private val _cursorStyle = MutableStateFlow(NethrProto.CursorStylePayload())
    val cursorStyle: StateFlow<NethrProto.CursorStylePayload> = _cursorStyle.asStateFlow()

    private fun localCursorOriginId(): String {
        val aid = runCatching {
            Settings.Secure.getString(contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull().orEmpty()
        return if (aid.isNotBlank()) "android-$aid" else "android-${Build.MODEL}"
    }

    private fun persistCursorStyle(style: NethrProto.CursorStylePayload) {
        getSharedPreferences("nethrlink_prefs", Context.MODE_PRIVATE).edit()
            .putInt("cursor_fill_argb", style.fillArgb)
            .putInt("cursor_border_argb", style.borderArgb)
            .putLong("cursor_style_rev", style.revision)
            .putString("cursor_style_origin", style.originId)
            .putString("cursor_style_scope", style.scope)
            .apply()
    }

    private fun loadCursorStyleFromPrefs() {
        val prefs = getSharedPreferences("nethrlink_prefs", Context.MODE_PRIVATE)
        val loaded = NethrProto.CursorStylePayload(
            fillArgb = prefs.getInt("cursor_fill_argb", NethrProto.DEFAULT_CURSOR_FILL_ARGB),
            borderArgb = prefs.getInt("cursor_border_argb", NethrProto.DEFAULT_CURSOR_BORDER_ARGB),
            revision = prefs.getLong("cursor_style_rev", 0L),
            originId = prefs.getString("cursor_style_origin", "").orEmpty(),
            scope = prefs.getString("cursor_style_scope", "global").orEmpty().ifEmpty { "global" }
        )
        _cursorStyle.value = loaded
        CursorOverlayController.setCursorColors(loaded.fillArgb, loaded.borderArgb)
    }

    fun setLocalCursorStyle(fillArgb: Int, borderArgb: Int) {
        val current = _cursorStyle.value
        val nextRev = maxOf(System.currentTimeMillis(), current.revision + 1L)
        val next = NethrProto.CursorStylePayload(
            fillArgb = fillArgb,
            borderArgb = borderArgb,
            revision = nextRev,
            originId = localCursorOriginId(),
            scope = "global"
        )
        _cursorStyle.value = next
        persistCursorStyle(next)
        CursorOverlayController.setCursorColors(next.fillArgb, next.borderArgb)
        if (::clientManager.isInitialized) {
            clientManager.sendCursorStyle(next)
        }
    }

    fun resetLocalCursorStyle() {
        setLocalCursorStyle(NethrProto.DEFAULT_CURSOR_FILL_ARGB, NethrProto.DEFAULT_CURSOR_BORDER_ARGB)
    }

    @Volatile
    private var suppressLocalClipboardUntilMs: Long = 0L

    private var clipboardDebounceRunnable: Runnable? = null

    private val primaryClipListener = ClipboardManager.OnPrimaryClipChangedListener {
        if (isServiceDestroyed) return@OnPrimaryClipChangedListener
        if (SystemClock.elapsedRealtime() < suppressLocalClipboardUntilMs) return@OnPrimaryClipChangedListener
        clipboardDebounceRunnable?.let { mainHandler.removeCallbacks(it) }
        val r = Runnable {
            if (isServiceDestroyed) return@Runnable
            runCatching {
                val cb = clipboardManager ?: return@runCatching
                val primary = cb.primaryClip ?: return@runCatching
                val label = primary.description?.label?.toString()
                if (label == "NethrLinkInput" || label == "NethrLink") return@runCatching
                val item = primary.takeIf { it.itemCount > 0 }?.getItemAt(0) ?: return@runCatching
                val uri = item.uri
                if (uri != null) {
                    val uriStr = uri.toString()
                    val elapsedFile = SystemClock.elapsedRealtime() - lastRemoteFileAtMs
                    if (uriStr == lastRemoteFileUriString && elapsedFile < 3000L) return@runCatching
                    if (uriStr == lastSyncedLocalFileUri) return@runCatching
                    lastSyncedLocalFileUri = uriStr
                    if (::clientManager.isInitialized) {
                        clientManager.sendFileUri(uri, flags = 1)
                    }
                    return@runCatching
                }
                val text = item.coerceToText(this@NethrLinkService)?.toString().orEmpty()
                syncLocalClipboardIfNew(text)
            }
        }
        clipboardDebounceRunnable = r
        mainHandler.postDelayed(r, 140L)
    }

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            if (displayId == Display.DEFAULT_DISPLAY && !isServiceDestroyed) {
                handleLiveDisplayChanged()
            }
        }
    }

    private fun handleLiveDisplayChanged(forceSync: Boolean = false) {
        val changed = CursorOverlayController.onDisplayMetricsChanged()
        if (changed || forceSync) {
            NethrAccessibilityService.current()?.onDisplayGeometryChanged()
        }
        if (::clientManager.isInitialized) {
            clientManager.notifyDisplayMetricsChanged(force = forceSync)
        }
    }

    private val usbStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (isServiceDestroyed || intent?.action != ACTION_USB_STATE) return
            val connected = intent.getBooleanExtra(EXTRA_USB_CONNECTED, false)
            val prev = lastUsbConnected
            lastUsbConnected = connected
            if (shouldTearDownOnUsbBroadcast(prev, connected, sessionActive.get())) {
                Log.i("NethrLinkService", "USB cable unplugged (prev=$prev -> now=$connected); tearing down session")
                if (::clientManager.isInitialized) {
                    clientManager.handleUsbCableUnplugged()
                }
                teardownAfterSessionEnd()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        isServiceDestroyed = false
        activeRef = WeakReference(this)
        displayManager = getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        displayManager?.registerDisplayListener(displayListener, mainHandler)
        clipboardManager = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        runCatching { clipboardManager?.addPrimaryClipChangedListener(primaryClipListener) }
        CursorOverlayController.initialize(applicationContext)
        loadCursorStyleFromPrefs()
        AdbInputBridge.refreshAvailabilityAsync(force = true)
        clientManager = NethrClientManager(applicationContext, this)
        clientManager.startListeners()
        createNotificationChannel()
        registerUsbReceiver()
        // Ensure no stale non-dismissible notification lingers while idle/disconnected.
        demoteAndDismissNotification()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (isServiceDestroyed) return START_NOT_STICKY
        val fgRequired = intent?.getBooleanExtra(EXTRA_FOREGROUND_REQUIRED, false) == true
        if (intent?.action == ACTION_DISCONNECT) {
            if (fgRequired) {
                runCatching { startForeground(NOTIF_ID, buildActiveNotification("Disconnecting...")) }
            }
            disconnectAndDismissNotification()
            if (!isBound) {
                stopSelf()
            }
            return START_NOT_STICKY
        }
        if (::clientManager.isInitialized) {
            clientManager.startListeners()
        }
        if (sessionActive.get() || (::clientManager.isInitialized && clientManager.uiState.value.connected)) {
            val peer = if (::clientManager.isInitialized) clientManager.uiState.value.peerName else ""
            promoteToActiveForeground(peer)
        } else if (fgRequired) {
            // Satisfy startForegroundService contract transiently, then remove immediately while idle.
            runCatching { startForeground(NOTIF_ID, buildActiveNotification("Waiting for USB cable...")) }
            demoteAndDismissNotification()
        } else {
            demoteAndDismissNotification()
        }
        return START_NOT_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        handleLiveDisplayChanged(forceSync = false)
    }

    override fun onBind(intent: Intent?): IBinder {
        isBound = true
        return binder
    }

    override fun onRebind(intent: Intent?) {
        isBound = true
        super.onRebind(intent)
    }

    override fun onUnbind(intent: Intent?): Boolean {
        isBound = false
        return true
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        if (!sessionActive.get()) {
            demoteAndDismissNotification()
            stopSelf()
        }
    }

    override fun onDestroy() {
        isServiceDestroyed = true
        sessionActive.set(false)
        sessionNotifEpoch.incrementAndGet()
        if (activeRef?.get() === this) activeRef = null
        if (usbReceiverRegistered) {
            runCatching { unregisterReceiver(usbStateReceiver) }
            usbReceiverRegistered = false
        }
        runCatching { clipboardManager?.removePrimaryClipChangedListener(primaryClipListener) }
        runCatching { displayManager?.unregisterDisplayListener(displayListener) }
        mainHandler.removeCallbacksAndMessages(null)
        releaseSessionWakeLock()
        demoteAndDismissNotification()
        if (::clientManager.isInitialized) {
            clientManager.stopAll()
        }
        CursorOverlayController.shutdown()
        super.onDestroy()
    }

    fun attachOverlayIfPermitted() {
        CursorOverlayController.rebindIfPermitted(applicationContext)
    }

    fun disconnectFromUi() {
        disconnectAndDismissNotification()
    }

    private fun registerUsbReceiver() {
        if (usbReceiverRegistered) return
        runCatching {
            val sticky = ContextCompat.registerReceiver(
                this,
                usbStateReceiver,
                IntentFilter(ACTION_USB_STATE),
                ContextCompat.RECEIVER_EXPORTED
            )
            usbReceiverRegistered = true
            if (sticky != null) {
                lastUsbConnected = sticky.getBooleanExtra(EXTRA_USB_CONNECTED, false)
            }
        }.onFailure {
            Log.w("NethrLinkService", "Failed to register USB_STATE receiver", it)
        }
    }

    private fun disconnectAndDismissNotification() {
        if (::clientManager.isInitialized) {
            clientManager.disconnect()
        }
        teardownAfterSessionEnd()
    }

    private fun teardownAfterSessionEnd() {
        sessionActive.set(false)
        val epoch = sessionNotifEpoch.incrementAndGet()
        releaseSessionWakeLock()
        AdbInputBridge.resetSession()
        CursorOverlayController.onSessionEnded()
        val dismiss = Runnable {
            if (sessionNotifEpoch.get() != epoch || sessionActive.get()) return@Runnable
            demoteAndDismissNotification()
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            dismiss.run()
        } else {
            mainHandler.post(dismiss)
        }
    }

    private fun promoteToActiveForeground(peerName: String) {
        val text = if (peerName.isNotBlank()) "Connected to $peerName (USB)" else "Connected over USB"
        val epoch = sessionNotifEpoch.get()
        val post = Runnable {
            if (isServiceDestroyed || sessionNotifEpoch.get() != epoch || !sessionActive.get()) return@Runnable
            runCatching {
                startForeground(NOTIF_ID, buildActiveNotification(text))
            }.onFailure {
                Log.w("NethrLinkService", "startForeground failed during active session", it)
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            post.run()
        } else {
            mainHandler.post(post)
        }
    }

    private fun acquireSessionWakeLock() {
        synchronized(wakeLockLock) {
            runCatching {
                if (sessionWakeLock == null) {
                    val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
                    sessionWakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "NethrLink:UsbSession").apply {
                        setReferenceCounted(false)
                    }
                }
                if (sessionWakeLock?.isHeld == false) {
                    sessionWakeLock?.acquire(12L * 60L * 60L * 1000L)
                }
            }.onFailure {
                Log.w("NethrLinkService", "Unable to acquire session wake lock", it)
            }
        }
    }

    private fun releaseSessionWakeLock() {
        synchronized(wakeLockLock) {
            runCatching {
                if (sessionWakeLock?.isHeld == true) {
                    sessionWakeLock?.release()
                }
            }
        }
    }

    private fun demoteAndDismissNotification() {
        runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
        runCatching {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.cancel(NOTIF_ID)
        }
    }

    private fun syncLocalClipboardIfNew(text: String) {
        if (isServiceDestroyed || text.isEmpty()) return
        val now = SystemClock.elapsedRealtime()
        if (now < suppressLocalClipboardUntilMs) return
        val elapsed = now - lastRemoteClipboardAtMs
        if (text == lastRemoteClipboardText && elapsed < 2000L) return
        if (text == lastSyncedLocalClipboard) return
        lastSyncedLocalClipboard = text
        if (::clientManager.isInitialized) {
            clientManager.sendClipboard(text)
        }
    }

    override fun onSessionStarted() {
        inputEpoch.incrementAndGet()
        sessionActive.set(true)
        sessionNotifEpoch.incrementAndGet()
        acquireSessionWakeLock()
        lastRemoteClipboardText = null
        lastRemoteClipboardAtMs = 0L
        lastSyncedLocalClipboard = null
        AdbInputBridge.refreshAvailabilityAsync(force = true)
        CursorOverlayController.resetForNewSession(applicationContext)
        val curStyle = _cursorStyle.value
        CursorOverlayController.setCursorColors(curStyle.fillArgb, curStyle.borderArgb)
        if (curStyle.revision > 0L && ::clientManager.isInitialized) {
            clientManager.sendCursorStyle(curStyle)
        }
        promoteToActiveForeground("")
    }

    override fun onSessionPeerUpdated(peerName: String) {
        if (isServiceDestroyed || !sessionActive.get()) return
        promoteToActiveForeground(peerName)
    }

    override fun onSessionEnded(reason: String) {
        if (isServiceDestroyed) return
        Log.i("NethrLinkService", "USB session ended: $reason")
        teardownAfterSessionEnd()
    }

    override fun onCursorState(normX: Int, normY: Int, visible: Boolean) {
        if (isServiceDestroyed) return
        CursorOverlayController.updateCursorTarget(normX, normY, visible)
        if (visible) {
            val epoch = inputEpoch.get()
            mainHandler.post {
                if (isServiceDestroyed || epoch != inputEpoch.get()) return@post
                val (px, py) = CursorOverlayController.normToPx(normX, normY)
                NethrAccessibilityService.current()?.handlePointerMove(px, py)
            }
        }
    }

    override fun onPointerButton(button: Int, pressed: Boolean, normX: Int, normY: Int) {
        if (isServiceDestroyed) return
        CursorOverlayController.updateCursorTarget(normX, normY, true)
        val epoch = inputEpoch.get()
        mainHandler.post {
            if (isServiceDestroyed || epoch != inputEpoch.get()) return@post
            val (px, py) = CursorOverlayController.normToPx(normX, normY)
            NethrAccessibilityService.current()?.handlePointerButton(button, pressed, px, py)
        }
    }

    /** Forwards canonical desktop scroll deltas (`deltaX`, `deltaY`) to Android touch gesture dispatch. */
    override fun onPointerScroll(deltaX: Int, deltaY: Int, normX: Int, normY: Int) {
        onPointerScroll(deltaX, deltaY, normX, normY, 0)
    }

    override fun onPointerScroll(deltaX: Int, deltaY: Int, normX: Int, normY: Int, flags: Int) {
        val epoch = inputEpoch.get()
        mainHandler.post {
            if (isServiceDestroyed || epoch != inputEpoch.get()) return@post
            val (px, py) = CursorOverlayController.normToPx(normX, normY)
            NethrAccessibilityService.current()?.handleScroll(deltaX, deltaY, px, py, flags)
        }
    }

    override fun onKeyEvent(ev: NethrProto.KeyEventPayload) {
        val epoch = inputEpoch.get()
        mainHandler.post {
            if (isServiceDestroyed || epoch != inputEpoch.get()) return@post
            NethrAccessibilityService.current()?.handleKeyEvent(ev)
        }
    }

    override fun onTextUtf8(text: String) {
        val epoch = inputEpoch.get()
        mainHandler.post {
            if (isServiceDestroyed || epoch != inputEpoch.get()) return@post
            NethrAccessibilityService.current()?.injectText(text)
        }
    }

    override fun onReleaseAll() {
        inputEpoch.incrementAndGet()
        mainHandler.post {
            if (isServiceDestroyed) return@post
            NethrAccessibilityService.current()?.releaseAll()
        }
    }

    override fun onClipboardSync(text: String) {
        if (text.isEmpty()) return
        val epoch = inputEpoch.get()
        mainHandler.post {
            if (isServiceDestroyed || epoch != inputEpoch.get()) return@post
            runCatching {
                val cb = clipboardManager ?: (getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)
                    ?: return@runCatching
                val current = cb.primaryClip?.takeIf { it.itemCount > 0 }
                    ?.getItemAt(0)
                    ?.coerceToText(this)
                    ?.toString()
                if (current == text) {
                    lastRemoteClipboardText = text
                    lastSyncedLocalClipboard = text
                    return@runCatching
                }
                if (text == lastRemoteClipboardText &&
                    (SystemClock.elapsedRealtime() - lastRemoteClipboardAtMs) < 3000L
                ) {
                    return@runCatching
                }
                lastRemoteClipboardText = text
                lastRemoteClipboardAtMs = SystemClock.elapsedRealtime()
                lastSyncedLocalClipboard = text
                cb.setPrimaryClip(ClipData.newPlainText("NethrLink", text))
            }
        }
    }

    override fun onCursorStyle(style: NethrProto.CursorStylePayload) {
        if (isServiceDestroyed) return
        val localId = runCatching {
            Settings.Secure.getString(contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull().orEmpty()
        if (!NethrProto.cursorStyleShouldApply(_cursorStyle.value, style, localId)) return
        _cursorStyle.value = style
        persistCursorStyle(style)
        CursorOverlayController.setCursorColors(style.fillArgb, style.borderArgb)
    }

    override fun onFileReceived(fileName: String, savedUriString: String, isPaste: Boolean) {
        mainHandler.post {
            if (isServiceDestroyed) return@post
            if (isPaste && savedUriString.isNotEmpty()) {
                runCatching {
                    val cb = clipboardManager ?: (getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)
                    lastRemoteFileUriString = savedUriString
                    lastRemoteFileAtMs = SystemClock.elapsedRealtime()
                    lastSyncedLocalFileUri = savedUriString
                    cb?.setPrimaryClip(ClipData.newUri(contentResolver, fileName, Uri.parse(savedUriString)))
                }
            }
            showFileReceivedNotification(fileName)
        }
    }

    private fun showFileReceivedNotification(fileName: String) {
        runCatching {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return@runCatching
            val openIntent = PendingIntent.getActivity(
                this,
                2,
                Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE
            )
            val notif = NotificationCompat.Builder(this, TRANSFER_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_nethrlink)
                .setContentTitle("File Received via NethrLink")
                .setContentText("$fileName saved to Downloads/NethrLink")
                .setAutoCancel(true)
                .setContentIntent(openIntent)
                .build()
            nm.notify((SystemClock.elapsedRealtime() % 10000L).toInt() + 2000, notif)
        }
    }

    private fun createNotificationChannel() {
        val ch = NotificationChannel(
            CHANNEL_ID,
            "NethrLink USB Service",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            setShowBadge(false)
        }
        val txCh = NotificationChannel(
            TRANSFER_CHANNEL_ID,
            "NethrLink File Transfers",
            NotificationManager.IMPORTANCE_DEFAULT
        )
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(ch)
        nm.createNotificationChannel(txCh)
        runCatching { nm.deleteNotificationChannel(OBSOLETE_PORTAL_CHANNEL_ID) }
    }

    private fun buildActiveNotification(content: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val discIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, NethrLinkService::class.java).apply { action = ACTION_DISCONNECT },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_nethrlink)
            .setContentTitle("NethrLink")
            .setContentText(content)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openIntent)
            .addAction(0, "Disconnect", discIntent)
            .build()
    }
}
