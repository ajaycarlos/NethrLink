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
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.Choreographer
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import com.nethrlink.app.accessibility.NethrAccessibilityService
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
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
    private val mainDispatchPending = AtomicBoolean(false)
    private val immediateDispatchPending = AtomicBoolean(false)
    private val frameScheduled = AtomicBoolean(false)
    private val lifecycleGen = AtomicLong(0L)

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
    private var attachedA11yRef: WeakReference<NethrAccessibilityService>? = null
    private var attachedAtMs: Long = 0L
    private var lastVerifiedEntryLogMs: Long = 0L
    private var accessibilityHostBlocked: Boolean = false

    private val verifyVisibilityRunnable = Runnable {
        if (!serviceActive || !smoother.isTargetVisible()) return@Runnable
        val view = cursorView
        val healthy = isViewHealthyForVisibleDisplay(view)
        if (!healthy) {
            val a11yOk = NethrAccessibilityService.current() != null
            val overlayOk = appContext?.let { Settings.canDrawOverlays(it) } == true
            Log.w(
                TAG,
                "Post-entry cursor visibility check failed: host=$hostMode view=${view != null} " +
                    "attached=${view?.isAttachedToWindow} drawn=${view?.isCursorDrawn()} vis=${view?.visibility} " +
                    "winVis=${view?.windowVisibility} size=${view?.width}x${view?.height} " +
                    "a11y=$a11yOk overlayPerm=$overlayOk; forcing re-attach"
            )
            val (rx, ry) = smoother.currentRenderPx()
            val hotspot = smoother.currentHotspotPx()
            val lx = (rx - hotspot).roundToInt()
            val ly = (ry - hotspot).roundToInt()
            val prevMode = hostMode
            removeOverlayInternal()
            smoother.invalidateCommittedLayout()
            if (prevMode == HostMode.ACCESSIBILITY_OVERLAY && overlayOk) {
                accessibilityHostBlocked = true
                attachOverlayInternal(lx, ly, initialVisible = true, forceApplicationOverlay = true)
            } else {
                ensureBestOverlayHost(initialX = lx, initialY = ly, initialVisible = true)
            }
        } else {
            Log.i(
                TAG,
                "Verified cursor visible on RemoteAndroid: host=$hostMode " +
                    "attached=${view?.isAttachedToWindow} winVis=${view?.windowVisibility} " +
                    "size=${view?.width}x${view?.height}"
            )
        }
    }

    @Volatile
    private var screenWidth = 1080

    @Volatile
    private var screenHeight = 2400

    @Volatile
    private var displayDensity = 1.5f

    private val frameCallback = Choreographer.FrameCallback { frameTimeNs ->
        mainHandler.removeCallbacks(frameWatchdogRunnable)
        frameScheduled.set(false)
        onVSyncFrame(frameTimeNs)
    }

    private val frameWatchdogRunnable = Runnable {
        if (!serviceActive) {
            frameScheduled.set(false)
            return@Runnable
        }
        if (frameScheduled.compareAndSet(true, false)) {
            onVSyncFrame(System.nanoTime())
        }
    }

    private val mainDispatchRunnable = Runnable {
        mainDispatchPending.set(false)
        if (!serviceActive) return@Runnable
        if (immediateDispatchPending.getAndSet(false) || cursorView == null || !smoother.isTargetVisible()) {
            mainChoreographer?.removeFrameCallback(frameCallback)
            mainHandler.removeCallbacks(frameWatchdogRunnable)
            frameScheduled.set(false)
            onVSyncFrame(System.nanoTime())
        } else {
            scheduleNextChoreographerFrameOnMain()
        }
    }

    fun initialize(context: Context) {
        appContext = context.applicationContext
        val gen = lifecycleGen.incrementAndGet()
        serviceActive = true
        mainDispatchPending.set(false)
        frameScheduled.set(false)
        val setup = Runnable {
            if (!serviceActive || lifecycleGen.get() != gen) return@Runnable
            accessibilityHostBlocked = false
            mainChoreographer = Choreographer.getInstance()
            refreshDisplayBounds()
            ensureBestOverlayHost(initialVisible = false)
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            setup.run()
        } else {
            mainHandler.post(setup)
        }
    }

    fun resetForNewSession(context: Context? = null) {
        context?.let { appContext = it.applicationContext }
        if (!serviceActive && appContext != null) {
            initialize(appContext!!)
            return
        }
        mainHandler.post {
            if (!serviceActive) return@post
            accessibilityHostBlocked = false
            mainDispatchPending.set(false)
            mainChoreographer = mainChoreographer ?: Choreographer.getInstance()
            mainChoreographer?.removeFrameCallback(frameCallback)
            mainHandler.removeCallbacks(frameWatchdogRunnable)
            mainHandler.removeCallbacks(mainDispatchRunnable)
            refreshDisplayBounds()
            smoother.invalidateCommittedLayout()
            frameScheduled.set(false)
            val wantVisible = smoother.isTargetVisible()
            val (rx, ry) = smoother.currentRenderPx()
            val hotspot = smoother.currentHotspotPx()
            ensureBestOverlayHost(
                initialX = (rx - hotspot).roundToInt(),
                initialY = (ry - hotspot).roundToInt(),
                initialVisible = wantVisible
            )
            if (wantVisible) {
                scheduleNextChoreographerFrameOnMain()
            }
        }
    }

    fun shutdown() {
        val gen = lifecycleGen.incrementAndGet()
        serviceActive = false
        mainDispatchPending.set(false)
        frameScheduled.set(false)
        val cleanup = Runnable {
            if (lifecycleGen.get() != gen) return@Runnable
            accessibilityHostBlocked = false
            mainHandler.removeCallbacks(verifyVisibilityRunnable)
            mainHandler.removeCallbacks(frameWatchdogRunnable)
            mainHandler.removeCallbacks(mainDispatchRunnable)
            mainChoreographer?.removeFrameCallback(frameCallback)
            removeOverlayInternal()
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            cleanup.run()
        } else {
            mainHandler.post(cleanup)
        }
    }

    fun onAccessibilityHostChanged() {
        if (!serviceActive) return
        mainHandler.post {
            if (!serviceActive) return@post
            accessibilityHostBlocked = false
            val a11y = NethrAccessibilityService.current()
            val desired = resolveDesiredHostMode(a11y != null)
            val a11yInstanceChanged = a11y != null && attachedA11yRef?.get() !== a11y
            if (desired != hostMode || a11yInstanceChanged) {
                val wasVisible = smoother.isTargetVisible()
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
            if (smoother.isTargetVisible()) {
                smoother.invalidateCommittedLayout()
                onVSyncFrame(System.nanoTime())
            }
        }
    }

    fun normToPx(normX: Int, normY: Int): Pair<Float, Float> = smoother.normToPx(normX, normY)

    fun snapTo(normX: Int, normY: Int): Pair<Float, Float> {
        if (!serviceActive || Looper.myLooper() != Looper.getMainLooper()) {
            return smoother.normToPx(normX, normY)
        }
        val snapped = smoother.snapToTarget(normX, normY) ?: return smoother.normToPx(normX, normY)
        if (cursorView == null || !isViewHealthyOrAttaching(cursorView) || shouldUpgradeToAccessibilityHost()) {
            if (cursorView != null) {
                removeOverlayInternal()
                smoother.invalidateCommittedLayout()
            }
            refreshDisplayBounds()
            ensureBestOverlayHost(
                initialX = snapped.layoutX,
                initialY = snapped.layoutY,
                initialVisible = true
            )
        }
        applyVisibleFrame(snapped)
        return Pair(snapped.pxX, snapped.pxY)
    }

    fun updateCursorTarget(normX: Int, normY: Int, visible: Boolean) {
        if (!serviceActive) return
        val enteredRemote = smoother.updateTarget(normX, normY, visible)
        if (!visible) {
            mainHandler.removeCallbacks(verifyVisibilityRunnable)
        } else if (enteredRemote) {
            val now = SystemClock.elapsedRealtime()
            if (now - lastVerifiedEntryLogMs > 150L) {
                lastVerifiedEntryLogMs = now
                Log.i(
                    TAG,
                    "RemoteAndroid entry: norm=($normX,$normY) host=$hostMode " +
                        "hasView=${cursorView != null} attached=${cursorView?.isAttachedToWindow}"
                )
            }
            mainHandler.removeCallbacks(verifyVisibilityRunnable)
            mainHandler.postDelayed(verifyVisibilityRunnable, 90L)
        }
        requestMainCursorDispatch(immediate = enteredRemote || !visible || cursorView == null)
    }

    fun attachIfPermitted() {
        if (!serviceActive) return
        mainHandler.post {
            if (!serviceActive) return@post
            ensureBestOverlayHost(initialVisible = false)
        }
    }

    private fun requestMainCursorDispatch(immediate: Boolean = false) {
        if (!serviceActive) return
        if (immediate) {
            immediateDispatchPending.set(true)
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            if (immediate || immediateDispatchPending.getAndSet(false) || cursorView == null || !smoother.isTargetVisible()) {
                mainDispatchPending.set(false)
                mainChoreographer?.removeFrameCallback(frameCallback)
                mainHandler.removeCallbacks(frameWatchdogRunnable)
                frameScheduled.set(false)
                onVSyncFrame(System.nanoTime())
            } else {
                scheduleNextChoreographerFrameOnMain()
            }
        } else if ((immediate || !frameScheduled.get()) && mainDispatchPending.compareAndSet(false, true)) {
            mainHandler.post(mainDispatchRunnable)
        }
    }

    private fun scheduleNextChoreographerFrameOnMain() {
        if (!serviceActive) return
        if (frameScheduled.compareAndSet(false, true)) {
            val ch = mainChoreographer ?: Choreographer.getInstance().also { mainChoreographer = it }
            ch.postFrameCallback(frameCallback)
            mainHandler.removeCallbacks(frameWatchdogRunnable)
            mainHandler.postDelayed(frameWatchdogRunnable, 34L)
        }
    }

    private fun onVSyncFrame(frameTimeNs: Long) {
        if (!serviceActive) return

        val needsFreshAttachBeforeStep = !isViewHealthyOrAttaching(cursorView) ||
            shouldUpgradeToAccessibilityHost()
        if (needsFreshAttachBeforeStep && smoother.isTargetVisible()) {
            refreshDisplayBounds()
        }

        val step = smoother.stepFrame(frameTimeNs)
        if (!step.visible) {
            mainChoreographer?.removeFrameCallback(frameCallback)
            mainHandler.removeCallbacks(frameWatchdogRunnable)
            frameScheduled.set(false)
            if (step.visibilityChanged || cursorView != null) {
                mainHandler.removeCallbacks(verifyVisibilityRunnable)
                // Keep the overlay window attached and transparent (alpha=0, cursorDrawn=false)
                // to avoid SurfaceFlinger / AccessibilityManagerService addView churn across rapid re-entry.
                hideOverlayWithoutDetach()
                smoother.invalidateCommittedLayout()
            }
            return
        }

        val currentView = cursorView
        val needsFreshAttach = !isViewHealthyOrAttaching(currentView) ||
            shouldUpgradeToAccessibilityHost()

        if (needsFreshAttach) {
            if (currentView != null) {
                removeOverlayInternal()
                smoother.invalidateCommittedLayout()
            }
            refreshDisplayBounds()
            ensureBestOverlayHost(
                initialX = step.layoutX,
                initialY = step.layoutY,
                initialVisible = true
            )
            cursorView?.invalidate()
        }

        applyVisibleFrame(step, skipMoveIfJustAttached = needsFreshAttach && cursorView != null)

        NethrAccessibilityService.current()?.handlePointerMove(step.pxX, step.pxY)

        if (step.keepAnimating) {
            scheduleNextChoreographerFrameOnMain()
        }
    }

    private fun hideOverlayWithoutDetach() {
        val view = cursorView ?: return
        val params = overlayParams ?: return
        val wm = activeWindowManager ?: return

        view.setCursorDrawn(false)
        view.alpha = 0f
        if (params.alpha != 0f) {
            params.alpha = 0f
            val updated = runCatching {
                wm.updateViewLayout(view, params)
            }.isSuccess
            if (!updated) {
                removeOverlayInternal()
            }
        }
    }

    private fun targetWindowAlpha(mode: HostMode): Float =
        if (mode == HostMode.APPLICATION_OVERLAY && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            0.80f
        } else {
            1.0f
        }

    private fun applyVisibleFrame(
        step: CursorMotionSmoother.FrameResult,
        skipMoveIfJustAttached: Boolean = false
    ) {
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

        val desiredAlpha = targetWindowAlpha(hostMode)
        val alphaChanged = abs(params.alpha - desiredAlpha) > 0.01f
        val drawnChanged = !view.isCursorDrawn()

        view.setCursorDrawn(true)
        if (view.visibility != View.VISIBLE || view.alpha < 1.0f || drawnChanged) {
            view.visibility = View.VISIBLE
            view.alpha = 1.0f
            view.invalidate()
        }

        if ((!skipMoveIfJustAttached && step.layoutChanged) || sizeChanged || alphaChanged || drawnChanged) {
            params.x = step.layoutX
            params.y = step.layoutY
            params.alpha = desiredAlpha
            val updated = runCatching {
                wm.updateViewLayout(view, params)
            }.isSuccess
            if (!updated) {
                Log.w(TAG, "updateViewLayout failed; re-attaching cursor overlay")
                removeOverlayInternal()
                smoother.invalidateCommittedLayout()
                attachOverlayInternal(step.layoutX, step.layoutY, initialVisible = true)
            }
        }
    }

    private fun shouldUpgradeToAccessibilityHost(): Boolean {
        if (accessibilityHostBlocked) return false
        val a11y = NethrAccessibilityService.current() ?: return false
        return hostMode != HostMode.ACCESSIBILITY_OVERLAY || attachedA11yRef?.get() !== a11y
    }

    private fun isViewHealthyOrAttaching(v: CursorOverlayView?): Boolean {
        if (v == null || v.visibility != View.VISIBLE) return false
        val ageMs = SystemClock.elapsedRealtime() - attachedAtMs
        if (ageMs > 350L && (!v.isAttachedToWindow || v.windowToken == null || v.display == null)) {
            return false
        }
        return true
    }

    private fun isViewStaleDetached(): Boolean {
        val v = cursorView ?: return false
        return !v.isAttachedToWindow && (SystemClock.elapsedRealtime() - attachedAtMs) > 350L
    }

    private fun isViewHealthyForVisibleDisplay(v: CursorOverlayView?): Boolean {
        if (v == null) return false
        if (!v.isAttachedToWindow || v.windowToken == null || v.display == null) return false
        if (v.visibility != View.VISIBLE || v.windowVisibility != View.VISIBLE) return false
        if (!v.isCursorDrawn() || (overlayParams?.alpha ?: 0f) <= 0.05f) return false
        if (v.width <= 0 || v.height <= 0) return false
        return true
    }

    private fun resolveDesiredHostMode(a11yRunning: Boolean): HostMode {
        if (a11yRunning && !accessibilityHostBlocked) return HostMode.ACCESSIBILITY_OVERLAY
        val ctx = appContext ?: return HostMode.NONE
        return if (Settings.canDrawOverlays(ctx)) HostMode.APPLICATION_OVERLAY else HostMode.NONE
    }

    private fun ensureBestOverlayHost(
        initialX: Int = 0,
        initialY: Int = 0,
        initialVisible: Boolean = false
    ) {
        val a11y = NethrAccessibilityService.current()
        val desired = resolveDesiredHostMode(a11y != null)
        if (desired == HostMode.NONE) {
            if (cursorView != null) removeOverlayInternal()
            return
        }
        val sameA11y = (desired != HostMode.ACCESSIBILITY_OVERLAY) || (attachedA11yRef?.get() === a11y)
        if (cursorView != null && hostMode == desired && sameA11y && !isViewStaleDetached()) {
            return
        }
        if (cursorView != null) {
            removeOverlayInternal()
        }
        attachOverlayInternal(
            initialX = initialX,
            initialY = initialY,
            initialVisible = initialVisible,
            forceApplicationOverlay = (desired == HostMode.APPLICATION_OVERLAY)
        )
    }

    private fun attachOverlayInternal(
        initialX: Int,
        initialY: Int,
        initialVisible: Boolean,
        forceApplicationOverlay: Boolean = false
    ) {
        if (cursorView != null) return
        val a11y = if (forceApplicationOverlay) null else NethrAccessibilityService.current()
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
        val view = CursorOverlayView(ctx, displayDensity, initialVisible)
        val initialAlpha = if (initialVisible) targetWindowAlpha(desiredMode) else 0f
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
            gravity = Gravity.TOP or Gravity.LEFT
            x = initialX
            y = initialY
            alpha = initialAlpha
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        view.visibility = View.VISIBLE
        view.alpha = if (initialVisible) 1.0f else 0f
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
            attachedA11yRef = if (desiredMode == HostMode.ACCESSIBILITY_OVERLAY && a11y != null) WeakReference(a11y) else null
            attachedAtMs = SystemClock.elapsedRealtime()
            if (initialVisible) {
                Log.i(TAG, "Attached cursor overlay mode=$desiredMode pos=($initialX,$initialY) size=$sz")
            }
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
            val fallbackAlpha = if (initialVisible) targetWindowAlpha(HostMode.APPLICATION_OVERLAY) else 0f
            val fallbackParams = WindowManager.LayoutParams(
                sz,
                sz,
                fallbackType,
                params.flags,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.LEFT
                x = initialX
                y = initialY
                alpha = fallbackAlpha
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }
            val fallbackView = CursorOverlayView(appCtx, displayDensity, initialVisible).apply {
                visibility = View.VISIBLE
                alpha = if (initialVisible) 1.0f else 0f
            }
            if (runCatching { appWm.addView(fallbackView, fallbackParams) }.isSuccess) {
                activeWindowManager = appWm
                cursorView = fallbackView
                overlayParams = fallbackParams
                hostMode = HostMode.APPLICATION_OVERLAY
                attachedA11yRef = null
                attachedAtMs = SystemClock.elapsedRealtime()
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
        attachedA11yRef = null
        attachedAtMs = 0L
    }

    private fun refreshDisplayBounds(
        wmOverride: WindowManager? = activeWindowManager,
        ctxOverride: Context? = appContext
    ) {
        val ctx = ctxOverride ?: return
        val bounds = DisplayBoundsHelper.getRealDisplayBounds(ctx, wmOverride)
        screenWidth = bounds.widthPx
        screenHeight = bounds.heightPx
        displayDensity = bounds.density
        smoother.setDisplayMetrics(screenWidth, screenHeight, displayDensity)
    }

    private fun cursorSizePx(density: Float): Int =
        (24f * density.coerceAtLeast(1f)).roundToInt().coerceIn(24, 96)
}

private class CursorOverlayView(
    context: Context,
    initialDensity: Float,
    initialCursorDrawn: Boolean = false
) : View(context) {
    private var density: Float = initialDensity.coerceAtLeast(1f)
    @Volatile
    private var cursorDrawn: Boolean = initialCursorDrawn

    fun isCursorDrawn(): Boolean = cursorDrawn

    fun setCursorDrawn(drawn: Boolean) {
        if (cursorDrawn != drawn) {
            cursorDrawn = drawn
            invalidate()
        }
    }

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
        if (!cursorDrawn) return
        canvas.drawPath(arrowPath, outerStrokePaint)
        canvas.drawPath(arrowPath, fillPaint)
        canvas.drawPath(arrowPath, accentStrokePaint)
    }
}
