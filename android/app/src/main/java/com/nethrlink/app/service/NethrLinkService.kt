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
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.os.Binder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.DisplayMetrics
import android.util.Log
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import kotlin.math.roundToInt
import androidx.core.app.NotificationCompat
import com.nethrlink.app.MainActivity
import com.nethrlink.app.R
import com.nethrlink.app.accessibility.NethrAccessibilityService
import com.nethrlink.app.net.InputDispatchListener
import com.nethrlink.app.net.NethrClientManager
import com.nethrlink.app.proto.NethrProto

class NethrLinkService : Service(), InputDispatchListener {

    companion object {
        const val CHANNEL_ID = "nethrlink_portal_channel"
        const val NOTIF_ID = 1001
        const val ACTION_DISCONNECT = "com.nethrlink.app.ACTION_DISCONNECT"
    }

    inner class LocalBinder : Binder() {
        fun getService(): NethrLinkService = this@NethrLinkService
    }

    private val binder = LocalBinder()
    private val mainHandler = Handler(Looper.getMainLooper())
    lateinit var clientManager: NethrClientManager
        private set

    private var windowManager: WindowManager? = null
    private var displayManager: DisplayManager? = null
    private var cursorView: CursorOverlayView? = null
    private var overlayParams: WindowManager.LayoutParams? = null
    private var cursorVisible = false

    @Volatile
    private var screenWidth = 1080

    @Volatile
    private var screenHeight = 2400

    @Volatile
    private var displayDensity = 1.5f

    @Volatile
    private var isServiceDestroyed = false

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            if (displayId == Display.DEFAULT_DISPLAY && !isServiceDestroyed) {
                refreshDisplayBounds()
                if (::clientManager.isInitialized) {
                    clientManager.notifyDisplayMetricsChanged()
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        isServiceDestroyed = false
        windowManager = getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        displayManager = getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        displayManager?.registerDisplayListener(displayListener, mainHandler)
        refreshDisplayBounds()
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
        refreshDisplayBounds()
        cursorView?.updateDensity(displayDensity)
        overlayParams?.let { p ->
            val sz = cursorSizePx(displayDensity)
            if (p.width != sz || p.height != sz) {
                p.width = sz
                p.height = sz
                cursorView?.let { v ->
                    runCatching { windowManager?.updateViewLayout(v, p) }
                }
            }
        }
        if (::clientManager.isInitialized) {
            clientManager.notifyDisplayMetricsChanged()
        }
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onDestroy() {
        isServiceDestroyed = true
        runCatching { displayManager?.unregisterDisplayListener(displayListener) }
        mainHandler.removeCallbacksAndMessages(null)
        if (::clientManager.isInitialized) {
            clientManager.stopAll()
        }
        removeOverlay()
        super.onDestroy()
    }

    private fun cursorSizePx(density: Float): Int =
        (24f * density.coerceAtLeast(1f)).roundToInt().coerceIn(24, 96)

    private fun cursorHotspotPx(density: Float): Float =
        1.5f * density.coerceAtLeast(1f)

    fun attachOverlayIfPermitted(
        initialX: Int = 0,
        initialY: Int = 0,
        initialVisible: Boolean = false
    ) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { attachOverlayIfPermitted(initialX, initialY, initialVisible) }
            return
        }
        if (isServiceDestroyed) return
        if (!Settings.canDrawOverlays(this)) return
        if (cursorView != null) return
        val wm = windowManager ?: return

        refreshDisplayBounds()
        val sz = cursorSizePx(displayDensity)
        val view = CursorOverlayView(this, displayDensity)
        val params = WindowManager.LayoutParams(
            sz,
            sz,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else
                @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = initialX
            y = initialY
        }
        view.visibility = if (initialVisible) View.VISIBLE else View.GONE
        val added = runCatching {
            wm.addView(view, params)
        }.onFailure {
            Log.w("NethrLinkService", "WindowManager.addView failed", it)
        }.isSuccess

        if (added) {
            cursorView = view
            overlayParams = params
        }
    }

    private fun removeOverlay() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { removeOverlay() }
            return
        }
        cursorView?.let { v ->
            if (v.isAttachedToWindow) {
                runCatching { windowManager?.removeViewImmediate(v) }
            } else {
                runCatching { windowManager?.removeView(v) }
            }
        }
        cursorView = null
        overlayParams = null
        cursorVisible = false
    }

    private fun refreshDisplayBounds() {
        val wm = windowManager ?: return
        runCatching {
            displayDensity = resources.displayMetrics.density.coerceAtLeast(1f)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val bounds = wm.currentWindowMetrics.bounds
                if (bounds.width() > 0) screenWidth = bounds.width()
                if (bounds.height() > 0) screenHeight = bounds.height()
            } else {
                val dm = DisplayMetrics()
                @Suppress("DEPRECATION")
                wm.defaultDisplay?.getRealMetrics(dm)
                if (dm.widthPixels > 0) screenWidth = dm.widthPixels
                if (dm.heightPixels > 0) screenHeight = dm.heightPixels
                if (dm.density > 0f) displayDensity = dm.density
            }
        }
    }

    private fun normToPx(normX: Int, normY: Int): Pair<Float, Float> {
        val w = (screenWidth - 1).coerceAtLeast(1)
        val h = (screenHeight - 1).coerceAtLeast(1)
        val px = ((normX.coerceIn(0, 65535).toFloat() / 65535f) * w)
        val py = ((normY.coerceIn(0, 65535).toFloat() / 65535f) * h)
        return Pair(px, py)
    }

    override fun onCursorState(normX: Int, normY: Int, visible: Boolean) {
        mainHandler.post {
            if (isServiceDestroyed) return@post
            if (!visible) {
                cursorVisible = false
                cursorView?.visibility = View.GONE
                return@post
            }
            if (!cursorVisible) {
                refreshDisplayBounds()
            }
            val (px, py) = normToPx(normX, normY)
            val hotspot = cursorHotspotPx(displayDensity)
            val targetX = (px - hotspot).roundToInt()
            val targetY = (py - hotspot).roundToInt()

            if (cursorView == null) {
                attachOverlayIfPermitted(initialX = targetX, initialY = targetY, initialVisible = true)
            }
            val activeView = cursorView ?: return@post
            val activeParams = overlayParams ?: return@post
            val sizePx = cursorSizePx(displayDensity)
            if (activeParams.width != sizePx || activeParams.height != sizePx) {
                activeParams.width = sizePx
                activeParams.height = sizePx
                activeView.updateDensity(displayDensity)
            }
            activeParams.x = targetX
            activeParams.y = targetY
            activeView.visibility = View.VISIBLE
            cursorVisible = true

            val updated = runCatching {
                windowManager?.updateViewLayout(activeView, activeParams)
            }.isSuccess
            if (!updated) {
                removeOverlay()
                attachOverlayIfPermitted(initialX = targetX, initialY = targetY, initialVisible = true)
                cursorVisible = (cursorView != null)
            }
            NethrAccessibilityService.current()?.handlePointerMove(px, py)
        }
    }

    override fun onPointerButton(button: Int, pressed: Boolean, normX: Int, normY: Int) {
        mainHandler.post {
            if (isServiceDestroyed) return@post
            val (px, py) = normToPx(normX, normY)
            NethrAccessibilityService.current()?.handlePointerButton(button, pressed, px, py)
        }
    }

    override fun onPointerScroll(deltaX: Int, deltaY: Int, normX: Int, normY: Int) {
        mainHandler.post {
            if (isServiceDestroyed) return@post
            val (px, py) = normToPx(normX, normY)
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

private class CursorOverlayView(context: Context, initialDensity: Float) : View(context) {
    private var density: Float = initialDensity.coerceAtLeast(1f)

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }
    private val outerStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#1A1025")
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val accentStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#C850FF")
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val arrowPath = Path()

    init {
        rebuildPath()
    }

    fun updateDensity(newDensity: Float) {
        val d = newDensity.coerceAtLeast(1f)
        if (kotlin.math.abs(d - density) > 0.01f) {
            density = d
            rebuildPath()
            invalidate()
        }
    }

    private fun rebuildPath() {
        val d = density
        outerStrokePaint.strokeWidth = 2.4f * d
        accentStrokePaint.strokeWidth = 0.9f * d
        arrowPath.reset()
        arrowPath.moveTo(1.5f * d, 1.5f * d)
        arrowPath.lineTo(1.5f * d, 18.0f * d)
        arrowPath.lineTo(5.8f * d, 14.2f * d)
        arrowPath.lineTo(9.2f * d, 20.5f * d)
        arrowPath.lineTo(11.8f * d, 19.2f * d)
        arrowPath.lineTo(8.4f * d, 12.8f * d)
        arrowPath.lineTo(14.0f * d, 12.8f * d)
        arrowPath.close()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawPath(arrowPath, outerStrokePaint)
        canvas.drawPath(arrowPath, fillPaint)
        canvas.drawPath(arrowPath, accentStrokePaint)
    }
}
