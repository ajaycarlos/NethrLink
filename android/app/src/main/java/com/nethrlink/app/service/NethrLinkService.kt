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
import android.os.Binder
import android.os.Handler
import android.os.IBinder
import android.os.Looper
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

class NethrLinkService : Service(), InputDispatchListener {

    companion object {
        const val CHANNEL_ID = "nethrlink_portal_channel"
        const val NOTIF_ID = 1001
        const val ACTION_DISCONNECT = "com.nethrlink.app.ACTION_DISCONNECT"

        @Volatile
        private var activeRef: WeakReference<NethrLinkService>? = null

        fun syncClipboardToDesktop(text: String) {
            activeRef?.get()?.let { svc ->
                if (svc::clientManager.isInitialized) {
                    svc.clientManager.sendClipboard(text)
                }
            }
        }
    }

    inner class LocalBinder : Binder() {
        fun getService(): NethrLinkService = this@NethrLinkService
    }

    private val binder = LocalBinder()
    private val mainHandler = Handler(Looper.getMainLooper())
    lateinit var clientManager: NethrClientManager
        private set

    private var displayManager: DisplayManager? = null

    @Volatile
    private var isServiceDestroyed = false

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

    override fun onCursorState(normX: Int, normY: Int, visible: Boolean) {
        if (isServiceDestroyed) return
        CursorOverlayController.updateCursorTarget(normX, normY, visible)
    }

    override fun onPointerButton(button: Int, pressed: Boolean, normX: Int, normY: Int) {
        mainHandler.post {
            if (isServiceDestroyed) return@post
            val (px, py) = CursorOverlayController.normToPx(normX, normY)
            NethrAccessibilityService.current()?.handlePointerButton(button, pressed, px, py)
        }
    }

    override fun onPointerScroll(deltaX: Int, deltaY: Int, normX: Int, normY: Int) {
        mainHandler.post {
            if (isServiceDestroyed) return@post
            val (px, py) = CursorOverlayController.normToPx(normX, normY)
            NethrAccessibilityService.current()?.handleScroll(deltaX, deltaY, px, py)
        }
    }

    override fun onKeyEvent(ev: NethrProto.KeyEventPayload) {
        mainHandler.post {
            if (isServiceDestroyed) return@post
            NethrAccessibilityService.current()?.handleKeyEvent(ev)
        }
    }

    override fun onReleaseAll() {
        mainHandler.post {
            if (isServiceDestroyed) return@post
            NethrAccessibilityService.current()?.releaseAll()
        }
    }

    override fun onClipboardSync(text: String) {
        mainHandler.post {
            if (isServiceDestroyed) return@post
            runCatching {
                val cb = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cb?.setPrimaryClip(ClipData.newPlainText("NethrLink", text))
            }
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
            "NethrLink Portal Service",
            NotificationManager.IMPORTANCE_LOW
        )
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(ch)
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
            .setContentTitle("NethrLink Portal")
            .setContentText(content)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, "Disconnect", discIntent)
            .build()
    }
}
