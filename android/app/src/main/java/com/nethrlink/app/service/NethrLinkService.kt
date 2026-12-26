package com.nethrlink.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Binder
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Display
import androidx.core.app.NotificationCompat
import com.nethrlink.app.MainActivity
import com.nethrlink.app.R
import com.nethrlink.app.accessibility.AdbInputBridge
import com.nethrlink.app.accessibility.NethrAccessibilityService
import com.nethrlink.app.net.InputDispatchListener
import com.nethrlink.app.net.NethrClientManager
import com.nethrlink.app.overlay.CursorOverlayController
import com.nethrlink.app.proto.NethrProto
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicLong

class NethrLinkService : Service(), InputDispatchListener {

    companion object {
        const val CHANNEL_ID = "nethrlink_usb_channel"
        const val TRANSFER_CHANNEL_ID = "nethrlink_transfer_channel"
        const val NOTIF_ID = 1001
        const val ACTION_DISCONNECT = "com.nethrlink.app.ACTION_DISCONNECT"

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
    lateinit var clientManager: NethrClientManager
        private set

    private var displayManager: DisplayManager? = null
    private var clipboardManager: ClipboardManager? = null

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
                if (primary.description?.label?.toString() == "NethrLinkInput") return@runCatching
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
                CursorOverlayController.onDisplayMetricsChanged()
                if (::clientManager.isInitialized) {
                    clientManager.notifyDisplayMetricsChanged()
                }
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
        AdbInputBridge.refreshAvailabilityAsync(force = true)
        clientManager = NethrClientManager(applicationContext, this)
        clientManager.startListeners()
        createNotificationChannel()
        runCatching {
            startForeground(NOTIF_ID, buildNotification("Waiting for PC connection..."))
        }.onFailure {
            Log.w("NethrLinkService", "startForeground failed", it)
        }
        attachOverlayIfPermitted()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (isServiceDestroyed) return START_NOT_STICKY
        if (intent?.action == ACTION_DISCONNECT) {
            if (::clientManager.isInitialized) {
                clientManager.disconnect()
            }
            updateNotification("Disconnected")
        } else {
            runCatching {
                startForeground(NOTIF_ID, buildNotification("Waiting for PC connection..."))
            }
            if (::clientManager.isInitialized) {
                clientManager.startListeners()
            }
        }
        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        CursorOverlayController.onDisplayMetricsChanged()
        if (::clientManager.isInitialized) {
            clientManager.notifyDisplayMetricsChanged()
        }
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onDestroy() {
        isServiceDestroyed = true
        if (activeRef?.get() === this) activeRef = null
        runCatching { clipboardManager?.removePrimaryClipChangedListener(primaryClipListener) }
        runCatching { displayManager?.unregisterDisplayListener(displayListener) }
        mainHandler.removeCallbacksAndMessages(null)
        if (::clientManager.isInitialized) {
            clientManager.stopAll()
        }
        CursorOverlayController.shutdown()
        super.onDestroy()
    }

    fun attachOverlayIfPermitted() {
        CursorOverlayController.attachIfPermitted()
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
        lastRemoteClipboardText = null
        lastRemoteClipboardAtMs = 0L
        lastSyncedLocalClipboard = null
        AdbInputBridge.refreshAvailabilityAsync(force = true)
        CursorOverlayController.resetForNewSession(applicationContext)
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
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("File Received via NethrLink")
                .setContentText("$fileName saved to Downloads/NethrLink")
                .setAutoCancel(true)
                .setContentIntent(openIntent)
                .build()
            nm.notify((SystemClock.elapsedRealtime() % 10000L).toInt() + 2000, notif)
        }
    }

    private fun updateNotification(text: String) {
        runCatching {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.notify(NOTIF_ID, buildNotification(text))
        }
    }

    private fun createNotificationChannel() {
        val ch = NotificationChannel(
            CHANNEL_ID,
            "NethrLink USB Service",
            NotificationManager.IMPORTANCE_LOW
        )
        val txCh = NotificationChannel(
            TRANSFER_CHANNEL_ID,
            "NethrLink File Transfers",
            NotificationManager.IMPORTANCE_DEFAULT
        )
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(ch)
        nm.createNotificationChannel(txCh)
    }

    private fun buildNotification(content: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        val discIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, NethrLinkService::class.java).apply { action = ACTION_DISCONNECT },
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("NethrLink")
            .setContentText(content)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, "Disconnect", discIntent)
            .build()
    }
}
