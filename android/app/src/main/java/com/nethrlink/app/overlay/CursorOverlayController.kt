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
    private var verifyFailures: Int = 0
    @Volatile
    private var unexpectedlyDetached: Boolean = false

    @Volatile
    var fallbackPolicy: OverlayHostPolicy.OverlayFallbackPolicy = OverlayHostPolicy.OverlayFallbackPolicy.AUTO

    @Volatile
    private var cursorFillArgb: Int = Color.WHITE

    @Volatile
    private var cursorBorderArgb: Int = Color.BLACK

    fun currentFillArgb(): Int = cursorFillArgb
    fun currentBorderArgb(): Int = cursorBorderArgb

    fun setCursorColors(fillArgb: Int, borderArgb: Int) {
        cursorFillArgb = fillArgb or 0xFF000000.toInt()
        cursorBorderArgb = if ((borderArgb ushr 24) == 0) Color.TRANSPARENT else (borderArgb or 0xFF000000.toInt())
        val apply = Runnable {
            cursorView?.updateColors(cursorFillArgb, cursorBorderArgb)
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            apply.run()
        } else {
            mainHandler.post(apply)
        }
    }

    fun currentHostMode(): HostMode = hostMode
    @Volatile
    private var intentionalDetach: Boolean = false

    private val attachStateListener = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) {
            if (v === cursorView) {
                unexpectedlyDetached = false
            }
        }

        override fun onViewDetachedFromWindow(v: View) {
            if (v === cursorView && !intentionalDetach) {
                Log.w(TAG, "Cursor overlay unexpectedly detached by WindowManager; scheduling re-bind")
                unexpectedlyDetached = true
                cursorView = null
                overlayParams = null
                activeWindowManager = null
                hostMode = HostMode.NONE
                attachedA11yRef = null
                attachedAtMs = 0L
                smoother.invalidateCommittedLayout()
                if (serviceActive && smoother.isTargetVisible()) {
                    mainHandler.post {
                        if (!serviceActive || !smoother.isTargetVisible()) return@post
                        val (rx, ry) = smoother.currentRenderPx()
                        val hotspot = smoother.currentHotspotPx()
                        ensureBestOverlayHost(
                            initialX = (rx - hotspot).roundToInt(),
                            initialY = (ry - hotspot).roundToInt(),
                            initialVisible = true
                        )
                    }
                }
            }
        }
    }

    private val verifyVisibilityRunnable: Runnable = Runnable {
        if (!serviceActive || !smoother.isTargetVisible()) return@Runnable
        val view = cursorView
        val healthy = isViewHealthyForVisibleDisplay(view)
        if (!healthy) {
            verifyFailures++
            val a11yOk = NethrAccessibilityService.current() != null
            val overlayOk = appContext?.let { Settings.canDrawOverlays(it) } == true
            Log.w(
                TAG,
                "Post-entry cursor visibility check failed (#$verifyFailures): host=$hostMode view=${view != null} " +
                    "attached=${view?.isAttachedToWindow} shown=${view?.isShown} vis=${view?.visibility} " +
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
            if (OverlayHostPolicy.shouldForceApplicationFallback(prevMode, overlayOk, verifyFailures, fallbackPolicy)) {
                accessibilityHostBlocked = true
                attachOverlayInternal(lx, ly, initialVisible = true, forceApplicationOverlay = true)
            } else {
                ensureBestOverlayHost(initialX = lx, initialY = ly, initialVisible = true)
                if (verifyFailures == 1) {
                    mainHandler.removeCallbacks(verifyVisibilityRunnable)
                    mainHandler.postDelayed(verifyVisibilityRunnable, OverlayHostPolicy.VERIFY_DELAY_MS)
                }
            }
        } else {
            verifyFailures = 0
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

    @Volatile
    private var displayRotationDeg = 0

    @Volatile
    private var displayDensityDpi = 240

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
        mainChoreographer?.removeFrameCallback(frameCallback)
        mainHandler.removeCallbacks(frameWatchdogRunnable)
        frameScheduled.set(false)
        onVSyncFrame(System.nanoTime())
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
            verifyFailures = 0
            unexpectedlyDetached = false
            mainChoreographer = Choreographer.getInstance()
            refreshDisplayBounds()
            if (OverlayHostPolicy.shouldAttachWindowOnIdleChange(smoother.isTargetVisible())) {
                val (rx, ry) = smoother.currentRenderPx()
                val hotspot = smoother.currentHotspotPx()
                ensureBestOverlayHost(
                    initialX = (rx - hotspot).roundToInt(),
                    initialY = (ry - hotspot).roundToInt(),
                    initialVisible = true
                )
            } else if (cursorView != null) {
                removeOverlayInternal()
            }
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
            smoother.updateTarget(0, 0, false)
            initialize(appContext!!)
            return
        }
        // Reset target state synchronously on caller thread so FIFO mainHandler ordering matches incoming packets.
        smoother.updateTarget(0, 0, false)
        mainHandler.post {
            if (!serviceActive) return@post
            accessibilityHostBlocked = false
            verifyFailures = 0
            unexpectedlyDetached = false
            mainDispatchPending.set(false)
            mainChoreographer = mainChoreographer ?: Choreographer.getInstance()
            mainChoreographer?.removeFrameCallback(frameCallback)
            mainHandler.removeCallbacks(verifyVisibilityRunnable)
            mainHandler.removeCallbacks(frameWatchdogRunnable)
            mainHandler.removeCallbacks(mainDispatchRunnable)
            refreshDisplayBounds()
            smoother.invalidateCommittedLayout()
            frameScheduled.set(false)
            if (OverlayHostPolicy.shouldAttachWindowOnIdleChange(smoother.isTargetVisible())) {
                val (rx, ry) = smoother.currentRenderPx()
                val hotspot = smoother.currentHotspotPx()
                ensureBestOverlayHost(
                    initialX = (rx - hotspot).roundToInt(),
                    initialY = (ry - hotspot).roundToInt(),
                    initialVisible = true
                )
                scheduleNextChoreographerFrameOnMain()
            } else if (cursorView != null) {
                removeOverlayInternal()
            }
        }
    }

    fun onSessionEnded() {
        smoother.updateTarget(0, 0, false)
        mainHandler.post {
            accessibilityHostBlocked = false
            verifyFailures = 0
            unexpectedlyDetached = false
            mainDispatchPending.set(false)
            frameScheduled.set(false)
            mainHandler.removeCallbacks(verifyVisibilityRunnable)
            mainHandler.removeCallbacks(frameWatchdogRunnable)
            mainHandler.removeCallbacks(mainDispatchRunnable)
            mainChoreographer?.removeFrameCallback(frameCallback)
            if (cursorView != null) {
                removeOverlayInternal()
            }
            smoother.invalidateCommittedLayout()
        }
    }

    fun shutdown() {
        val gen = lifecycleGen.incrementAndGet()
        serviceActive = false
        mainDispatchPending.set(false)
        frameScheduled.set(false)
        smoother.updateTarget(0, 0, false)
        val cleanup = Runnable {
            if (lifecycleGen.get() != gen) return@Runnable
            accessibilityHostBlocked = false
            verifyFailures = 0
            unexpectedlyDetached = false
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
            verifyFailures = 0
            val a11y = NethrAccessibilityService.current()
            val desired = resolveDesiredHostMode(a11y != null)
            val a11yInstanceChanged = a11y != null && attachedA11yRef?.get() !== a11y
            if (!smoother.isTargetVisible()) {
                if (cursorView != null) {
                    removeOverlayInternal()
                    smoother.invalidateCommittedLayout()
                }
                return@post
            }
            if (desired != hostMode || a11yInstanceChanged || !isViewHealthyOrAttaching(cursorView)) {
                val (rx, ry) = smoother.currentRenderPx()
                val hotspot = smoother.currentHotspotPx()
                removeOverlayInternal()
                smoother.invalidateCommittedLayout()
                if (desired != HostMode.NONE) {
                    attachOverlayInternal(
                        initialX = (rx - hotspot).roundToInt(),
                        initialY = (ry - hotspot).roundToInt(),
                        initialVisible = true
                    )
                }
            }
        }
    }

    fun onDisplayMetricsChanged(): Boolean {
        val prevW = screenWidth
        val prevH = screenHeight
        val prevDensity = displayDensity
        val prevDpi = displayDensityDpi
        val prevRot = displayRotationDeg
        // Refresh bounds immediately on the caller thread so normToPx never sees stale pre-rotation dimensions.
        refreshDisplayBounds()
        val changed = prevW != screenWidth ||
            prevH != screenHeight ||
            prevDpi != displayDensityDpi ||
            prevRot != displayRotationDeg ||
            abs(prevDensity - displayDensity) > 0.01f
        val apply = Runnable {
            if (!serviceActive) return@Runnable
            refreshDisplayBounds()
            if (changed) {
                smoother.invalidateCommittedLayout()
            }
            cursorView?.updateDensity(displayDensity)
            overlayParams?.let { params ->
                val sz = cursorSizePx(displayDensity)
                val (rx, ry) = smoother.currentRenderPx()
                val hotspot = smoother.currentHotspotPx()
                val nextX = (rx - hotspot).roundToInt()
                val nextY = (ry - hotspot).roundToInt()
                if (changed || params.width != sz || params.height != sz || params.x != nextX || params.y != nextY) {
                    params.width = sz
                    params.height = sz
                    params.x = nextX
                    params.y = nextY
                    cursorView?.let { v ->
                        runCatching { activeWindowManager?.updateViewLayout(v, params) }
                    }
                }
            }
            if (changed && smoother.isTargetVisible()) {
                requestMainCursorDispatch()
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            apply.run()
        } else {
            mainHandler.post(apply)
        }
        return changed
    }

    fun currentDisplayRotationDeg(): Int = displayRotationDeg

    fun normToPx(normX: Int, normY: Int): Pair<Float, Float> = smoother.normToPx(normX, normY)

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
            mainHandler.postDelayed(verifyVisibilityRunnable, OverlayHostPolicy.VERIFY_DELAY_MS)
        }
        requestMainCursorDispatch()
    }

    fun attachIfPermitted() {
        val ctx = appContext
        if (ctx != null) {
            rebindIfPermitted(ctx)
        }
    }

    fun rebindIfPermitted(context: Context) {
        appContext = context.applicationContext
        if (!serviceActive) {
            initialize(context)
            return
        }
        mainHandler.post {
            if (!serviceActive) return@post
            accessibilityHostBlocked = false
            verifyFailures = 0
            refreshDisplayBounds()
            if (!smoother.isTargetVisible()) {
                if (cursorView != null) {
                    removeOverlayInternal()
                    smoother.invalidateCommittedLayout()
                }
                return@post
            }
            val (rx, ry) = smoother.currentRenderPx()
            val hotspot = smoother.currentHotspotPx()
            ensureBestOverlayHost(
                initialX = (rx - hotspot).roundToInt(),
                initialY = (ry - hotspot).roundToInt(),
                initialVisible = true
            )
            scheduleNextChoreographerFrameOnMain()
        }
    }

    private fun requestMainCursorDispatch() {
        if (!serviceActive) return
        if (Looper.myLooper() == Looper.getMainLooper()) {
            mainDispatchPending.set(false)
            mainChoreographer?.removeFrameCallback(frameCallback)
            mainHandler.removeCallbacks(frameWatchdogRunnable)
            frameScheduled.set(false)
            onVSyncFrame(System.nanoTime())
        } else if (mainDispatchPending.compareAndSet(false, true)) {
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

        val step = smoother.stepFrame(frameTimeNs)
        if (!step.visible) {
            mainChoreographer?.removeFrameCallback(frameCallback)
            mainHandler.removeCallbacks(frameWatchdogRunnable)
            frameScheduled.set(false)
            if (step.visibilityChanged || cursorView != null) {
                mainHandler.removeCallbacks(verifyVisibilityRunnable)
                // Detach cleanly on LocalPc return so the Surface/ViewRootImpl is never left
                // in a stale View.GONE state across RemoteAndroid -> LocalPc -> RemoteAndroid cycles.
                removeOverlayInternal()
                smoother.invalidateCommittedLayout()
            }
            return
        }

        val currentView = cursorView
        val needsFreshAttach = !isViewHealthyOrAttaching(currentView) ||
            shouldUpgradeToAccessibilityHost()

        var attachedThisFrame = false
        if (needsFreshAttach) {
            if (currentView != null) {
                removeOverlayInternal()
                smoother.invalidateCommittedLayout()
            }
            ensureBestOverlayHost(
                initialX = step.layoutX,
                initialY = step.layoutY,
                initialVisible = true
            )
            attachedThisFrame = (cursorView != null)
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

        if (view.visibility != View.VISIBLE || view.alpha < 1.0f) {
            view.visibility = View.VISIBLE
            view.alpha = 1.0f
            view.requestLayout()
            view.invalidate()
        }

        if ((!attachedThisFrame && step.layoutChanged) || sizeChanged) {
            params.x = step.layoutX
            params.y = step.layoutY
            params.alpha = 1.0f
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

        if (step.keepAnimating) {
            scheduleNextChoreographerFrameOnMain()
        }
    }

    private fun shouldUpgradeToAccessibilityHost(): Boolean {
        if (accessibilityHostBlocked) return false
        val a11y = NethrAccessibilityService.current() ?: return false
        return hostMode != HostMode.ACCESSIBILITY_OVERLAY || attachedA11yRef?.get() !== a11y
    }

    private fun isViewHealthyOrAttaching(v: CursorOverlayView?): Boolean =
        OverlayHostPolicy.isViewHealthyOrAttaching(
            hasView = v != null,
            isVisible = v?.visibility == View.VISIBLE,
            isAttached = v?.isAttachedToWindow == true,
            hasWindowToken = v?.windowToken != null,
            hasDisplay = v?.display != null,
            attachedAgeMs = SystemClock.elapsedRealtime() - attachedAtMs,
            unexpectedlyDetached = unexpectedlyDetached
        )

    private fun isViewStaleDetached(): Boolean {
        val v = cursorView
        return OverlayHostPolicy.isViewStaleDetached(
            hasView = v != null,
            isAttached = v?.isAttachedToWindow == true,
            hasWindowToken = v?.windowToken != null,
            attachedAgeMs = SystemClock.elapsedRealtime() - attachedAtMs,
            unexpectedlyDetached = unexpectedlyDetached
        )
    }

    private fun isViewHealthyForVisibleDisplay(v: CursorOverlayView?): Boolean =
        OverlayHostPolicy.isViewHealthyForVisibleDisplay(
            hasView = v != null,
            isAttached = v?.isAttachedToWindow == true,
            hasWindowToken = v?.windowToken != null,
            hasDisplay = v?.display != null,
            isVisible = v?.visibility == View.VISIBLE,
            windowVisible = v?.windowVisibility == View.VISIBLE,
            width = v?.width ?: 0,
            height = v?.height ?: 0,
            unexpectedlyDetached = unexpectedlyDetached
        )

    private fun resolveDesiredHostMode(a11yRunning: Boolean): HostMode {
        val canDraw = appContext?.let { Settings.canDrawOverlays(it) } == true
        return OverlayHostPolicy.resolveDesiredHostMode(a11yRunning, accessibilityHostBlocked, canDraw, fallbackPolicy)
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
        val view = CursorOverlayView(ctx, displayDensity, cursorFillArgb, cursorBorderArgb)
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
            alpha = 1.0f
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        view.visibility = if (initialVisible) View.VISIBLE else View.GONE
        view.alpha = 1.0f
        view.addOnAttachStateChangeListener(attachStateListener)
        val added = runCatching {
            wm.addView(view, params)
        }.onFailure {
            Log.w(TAG, "addView failed for mode=$desiredMode", it)
        }.isSuccess

        if (added) {
            unexpectedlyDetached = false
            activeWindowManager = wm
            cursorView = view
            overlayParams = params
            hostMode = desiredMode
            attachedA11yRef = if (desiredMode == HostMode.ACCESSIBILITY_OVERLAY && a11y != null) WeakReference(a11y) else null
            attachedAtMs = SystemClock.elapsedRealtime()
            if (initialVisible) {
                Log.i(TAG, "Attached cursor overlay mode=$desiredMode pos=($initialX,$initialY) size=$sz")
            }
        } else {
            view.removeOnAttachStateChangeListener(attachStateListener)
        }
        if (!added && desiredMode == HostMode.ACCESSIBILITY_OVERLAY && Settings.canDrawOverlays(ctx)) {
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
                gravity = Gravity.TOP or Gravity.LEFT
                x = initialX
                y = initialY
                alpha = 1.0f
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }
            val fallbackView = CursorOverlayView(appCtx, displayDensity, cursorFillArgb, cursorBorderArgb).apply {
                visibility = if (initialVisible) View.VISIBLE else View.GONE
                alpha = 1.0f
                addOnAttachStateChangeListener(attachStateListener)
            }
            if (runCatching { appWm.addView(fallbackView, fallbackParams) }.isSuccess) {
                unexpectedlyDetached = false
                activeWindowManager = appWm
                cursorView = fallbackView
                overlayParams = fallbackParams
                hostMode = HostMode.APPLICATION_OVERLAY
                attachedA11yRef = null
                attachedAtMs = SystemClock.elapsedRealtime()
            } else {
                fallbackView.removeOnAttachStateChangeListener(attachStateListener)
            }
        }
    }

    private fun removeOverlayInternal() {
        val view = cursorView
        val wm = activeWindowManager
        intentionalDetach = true
        try {
            if (view != null) {
                view.removeOnAttachStateChangeListener(attachStateListener)
            }
            if (view != null && wm != null) {
                if (view.isAttachedToWindow) {
                    runCatching { wm.removeViewImmediate(view) }
                } else {
                    runCatching { wm.removeView(view) }
                }
            }
        } finally {
            intentionalDetach = false
        }
        cursorView = null
        overlayParams = null
        activeWindowManager = null
        hostMode = HostMode.NONE
        attachedA11yRef = null
        attachedAtMs = 0L
        unexpectedlyDetached = false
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
        displayDensityDpi = bounds.densityDpi
        displayRotationDeg = bounds.rotationDeg
        smoother.setDisplayMetrics(screenWidth, screenHeight, displayDensity)
    }

    private fun cursorSizePx(density: Float): Int {
        val safeDensity = if (density.isFinite()) density.coerceAtLeast(1f) else 1f
        return (24f * safeDensity).roundToInt().coerceIn(24, 96)
    }
}

private class CursorOverlayView(
    context: Context,
    initialDensity: Float,
    initialFillArgb: Int = Color.WHITE,
    initialBorderArgb: Int = Color.BLACK
) : View(context) {
    private var density: Float = if (initialDensity.isFinite()) initialDensity.coerceAtLeast(1f) else 1f
    private var fillColor: Int = initialFillArgb
    private var borderColor: Int = initialBorderArgb

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = initialFillArgb
        style = Paint.Style.FILL
    }
    private val outerStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = initialBorderArgb
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val innerStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = initialBorderArgb
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val arrowPath = Path()

    init {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            isForceDarkAllowed = false
        }
        // Prevent OEM/MIUI HWUI Force Dark shaders (e.g. M2006C3LII dark_mode_enable=1) from inverting white fill to black.
        setLayerType(LAYER_TYPE_SOFTWARE, null)
        rebuildPath()
    }

    fun updateColors(newFillArgb: Int, newBorderArgb: Int) {
        if (fillColor != newFillArgb || borderColor != newBorderArgb) {
            fillColor = newFillArgb
            borderColor = newBorderArgb
            fillPaint.color = newFillArgb
            outerStrokePaint.color = newBorderArgb
            innerStrokePaint.color = newBorderArgb
            invalidate()
        }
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
        outerStrokePaint.strokeWidth = 2.8f * d
        innerStrokePaint.strokeWidth = 0.4f * d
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
        if ((borderColor ushr 24) != 0) {
            canvas.drawPath(arrowPath, outerStrokePaint)
        }
        canvas.drawPath(arrowPath, fillPaint)
    }
}
