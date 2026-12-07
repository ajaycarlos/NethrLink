package com.nethrlink.app.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.DisplayMetrics
import android.util.Log
import android.view.Choreographer
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import com.nethrlink.app.accessibility.NethrAccessibilityService
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Coordinates the single NethrLink cursor overlay window across host layers and drives
 * VSync-paced updates via Choreographer.
 *
 * When [NethrAccessibilityService] is bound, the overlay attaches to its WindowManager with
 * [WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY] so the cursor remains visible above
 * system dialogs, Quick Settings, and the notification shade. Otherwise it falls back to
 * [WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY] when overlay permission is granted.
 */
object CursorOverlayController {

    private const val TAG = "CursorOverlayController"

    enum class HostMode {
        NONE,
        APPLICATION_OVERLAY,
        ACCESSIBILITY_OVERLAY
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val smoother = CursorMotionSmoother()
    private val frameScheduled = AtomicBoolean(false)

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var serviceActive: Boolean = false

    @Volatile
    private var mainChoreographer: Choreographer? = null

    private var activeWindowManager: WindowManager? = null
    private var cursorView: CursorOverlayView? = null
    private var overlayParams: WindowManager.LayoutParams? = null
    private var hostMode: HostMode = HostMode.NONE

    @Volatile
    private var screenWidth = 1080

    @Volatile
    private var screenHeight = 2400

    @Volatile
    private var displayDensity = 1.5f

    private val frameCallback = Choreographer.FrameCallback { frameTimeNs ->
        frameScheduled.set(false)
        onVSyncFrame(frameTimeNs)
    }

    fun initialize(context: Context) {
        appContext = context.applicationContext
        serviceActive = true
        if (Looper.myLooper() == Looper.getMainLooper()) {
            mainChoreographer = Choreographer.getInstance()
            refreshDisplayBounds()
            ensureBestOverlayHost(initialVisible = false)
        } else {
            mainHandler.post {
                mainChoreographer = Choreographer.getInstance()
                refreshDisplayBounds()
                ensureBestOverlayHost(initialVisible = false)
            }
        }
    }

    fun shutdown() {
        serviceActive = false
        frameScheduled.set(false)
        mainHandler.post {
            mainChoreographer?.removeFrameCallback(frameCallback)
            removeOverlayInternal()
        }
    }

    fun onAccessibilityHostChanged() {
        if (!serviceActive) return
        mainHandler.post {
            if (!serviceActive) return@post
            val a11yRunning = NethrAccessibilityService.current() != null
            val desired = resolveDesiredHostMode(a11yRunning)
            if (desired != hostMode) {
                val wasVisible = cursorView?.visibility == View.VISIBLE
                val (rx, ry) = smoother.currentRenderPx()
                val hotspot = smoother.currentHotspotPx()
                removeOverlayInternal()
                smoother.invalidateCommittedLayout()
                if (desired != HostMode.NONE) {
                    attachOverlayInternal(
                        initialX = (rx - hotspot).roundToInt(),
                        initialY = (ry - hotspot).roundToInt(),
                        initialVisible = wasVisible
                    )
                }
            }
        }
    }

    fun onDisplayMetricsChanged() {
        mainHandler.post {
            if (!serviceActive) return@post
            refreshDisplayBounds()
            cursorView?.updateDensity(displayDensity)
            overlayParams?.let { params ->
                val sz = cursorSizePx(displayDensity)
                if (params.width != sz || params.height != sz) {
                    params.width = sz
                    params.height = sz
                    cursorView?.let { v ->
                        runCatching { activeWindowManager?.updateViewLayout(v, params) }
                    }
                }
            }
        }
    }

    fun normToPx(normX: Int, normY: Int): Pair<Float, Float> = smoother.normToPx(normX, normY)

    fun updateCursorTarget(normX: Int, normY: Int, visible: Boolean) {
        if (!serviceActive) return
        smoother.updateTarget(normX, normY, visible)
        scheduleNextFrame()
    }

    fun attachIfPermitted() {
        if (!serviceActive) return
        mainHandler.post {
            if (!serviceActive) return@post
            ensureBestOverlayHost(initialVisible = false)
        }
    }

    private fun scheduleNextFrame() {
        if (!serviceActive) return
        if (frameScheduled.compareAndSet(false, true)) {
            val ch = mainChoreographer
            if (ch != null) {
                ch.postFrameCallback(frameCallback)
            } else {
                mainHandler.post {
                    if (!serviceActive) {
                        frameScheduled.set(false)
                        return@post
                    }
                    val inst = mainChoreographer ?: Choreographer.getInstance().also { mainChoreographer = it }
                    inst.postFrameCallback(frameCallback)
                }
            }
        }
    }

    private fun onVSyncFrame(frameTimeNs: Long) {
        if (!serviceActive) return

        val step = smoother.stepFrame(frameTimeNs)
        if (!step.visible) {
            if (step.visibilityChanged) {
                cursorView?.visibility = View.GONE
            }
            return
        }

        if (cursorView == null || shouldUpgradeToAccessibilityHost()) {
            ensureBestOverlayHost(
                initialX = step.layoutX,
                initialY = step.layoutY,
                initialVisible = true
            )
        }

        val view = cursorView ?: return
        val params = overlayParams ?: return
        val wm = activeWindowManager ?: return

        val sz = cursorSizePx(displayDensity)
        var sizeChanged = false
        if (params.width != sz || params.height != sz) {
            params.width = sz
            params.height = sz
            view.updateDensity(displayDensity)
            sizeChanged = true
        }

        if (step.visibilityChanged && view.visibility != View.VISIBLE) {
            view.visibility = View.VISIBLE
        }

        if (step.layoutChanged || sizeChanged) {
            params.x = step.layoutX
            params.y = step.layoutY
            val updated = runCatching {
                wm.updateViewLayout(view, params)
            }.isSuccess
            if (!updated) {
                removeOverlayInternal()
                smoother.invalidateCommittedLayout()
                attachOverlayInternal(step.layoutX, step.layoutY, initialVisible = true)
            }
        }

        NethrAccessibilityService.current()?.handlePointerMove(step.pxX, step.pxY)

        if (step.keepAnimating) {
            scheduleNextFrame()
        }
    }

    private fun shouldUpgradeToAccessibilityHost(): Boolean {
        return hostMode != HostMode.ACCESSIBILITY_OVERLAY && NethrAccessibilityService.current() != null
    }

    private fun resolveDesiredHostMode(a11yRunning: Boolean): HostMode {
        if (a11yRunning) return HostMode.ACCESSIBILITY_OVERLAY
        val ctx = appContext ?: return HostMode.NONE
        return if (Settings.canDrawOverlays(ctx)) HostMode.APPLICATION_OVERLAY else HostMode.NONE
    }

    private fun ensureBestOverlayHost(
        initialX: Int = 0,
        initialY: Int = 0,
        initialVisible: Boolean = false
    ) {
        val a11yRunning = NethrAccessibilityService.current() != null
        val desired = resolveDesiredHostMode(a11yRunning)
        if (desired == HostMode.NONE) {
            if (cursorView != null) removeOverlayInternal()
            return
        }
        if (cursorView != null && hostMode == desired) {
            return
        }
        if (cursorView != null) {
            removeOverlayInternal()
        }
        attachOverlayInternal(initialX, initialY, initialVisible)
    }

    private fun attachOverlayInternal(initialX: Int, initialY: Int, initialVisible: Boolean) {
        if (cursorView != null) return
        val a11y = NethrAccessibilityService.current()
        val ctx = a11y ?: appContext ?: return
        val desiredMode: HostMode
        val wm: WindowManager?
        val windowType: Int

        if (a11y != null) {
            desiredMode = HostMode.ACCESSIBILITY_OVERLAY
            wm = a11y.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            windowType = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        } else {
            if (!Settings.canDrawOverlays(ctx)) return
            desiredMode = HostMode.APPLICATION_OVERLAY
            wm = ctx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            windowType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            }
        }
        if (wm == null) return

        refreshDisplayBounds(wm, ctx)
        val sz = cursorSizePx(displayDensity)
        val view = CursorOverlayView(ctx, displayDensity)
        val params = WindowManager.LayoutParams(
            sz,
            sz,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = initialX
            y = initialY
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        view.visibility = if (initialVisible) View.VISIBLE else View.GONE
        val added = runCatching {
            wm.addView(view, params)
        }.onFailure {
            Log.w(TAG, "addView failed for mode=$desiredMode", it)
        }.isSuccess

        if (added) {
            activeWindowManager = wm
            cursorView = view
            overlayParams = params
            hostMode = desiredMode
        } else if (desiredMode == HostMode.ACCESSIBILITY_OVERLAY && Settings.canDrawOverlays(ctx)) {
            // Fallback to APPLICATION_OVERLAY if Accessibility WindowManager rejects addView
            val appCtx = appContext ?: return
            val appWm = appCtx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
            val fallbackType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            }
            val fallbackParams = WindowManager.LayoutParams(
                sz,
                sz,
                fallbackType,
                params.flags,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = initialX
                y = initialY
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }
            val fallbackView = CursorOverlayView(appCtx, displayDensity).apply {
                visibility = if (initialVisible) View.VISIBLE else View.GONE
            }
            if (runCatching { appWm.addView(fallbackView, fallbackParams) }.isSuccess) {
                activeWindowManager = appWm
                cursorView = fallbackView
                overlayParams = fallbackParams
                hostMode = HostMode.APPLICATION_OVERLAY
            }
        }
    }

    private fun removeOverlayInternal() {
        val view = cursorView
        val wm = activeWindowManager
        if (view != null && wm != null) {
            if (view.isAttachedToWindow) {
                runCatching { wm.removeViewImmediate(view) }
            } else {
                runCatching { wm.removeView(view) }
            }
        }
        cursorView = null
        overlayParams = null
        activeWindowManager = null
        hostMode = HostMode.NONE
    }

    private fun refreshDisplayBounds(
        wmOverride: WindowManager? = activeWindowManager,
        ctxOverride: Context? = appContext
    ) {
        val ctx = ctxOverride ?: return
        val wm = wmOverride ?: (ctx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager) ?: return
        runCatching {
            displayDensity = ctx.resources.displayMetrics.density.coerceAtLeast(1f)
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
            smoother.setDisplayMetrics(screenWidth, screenHeight, displayDensity)
        }
    }

    private fun cursorSizePx(density: Float): Int =
        (24f * density.coerceAtLeast(1f)).roundToInt().coerceIn(24, 96)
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
        if (abs(d - density) > 0.01f) {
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
