package com.nethrlink.app.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Path
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import android.os.SystemClock
import android.provider.Settings
import android.text.InputType
import android.util.Log
import android.view.Choreographer
import android.view.Display
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.nethrlink.app.overlay.CursorOverlayController
import com.nethrlink.app.overlay.DisplayBoundsHelper
import com.nethrlink.app.proto.NethrProto
import com.nethrlink.app.service.NethrLinkService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference
import java.util.ArrayDeque
import java.util.concurrent.atomic.AtomicLong

class NethrAccessibilityService : AccessibilityService() {

    companion object {
        private const val TAG = "NethrAccessibilitySvc"

        @Volatile
        private var instanceRef: WeakReference<NethrAccessibilityService>? = null

        private val _runningState = MutableStateFlow(false)
        val runningState: StateFlow<Boolean> = _runningState.asStateFlow()

        fun current(): NethrAccessibilityService? = instanceRef?.get()
        fun isRunning(): Boolean = current() != null

        fun isEnabledInSettings(context: Context): Boolean {
            val enabled = runCatching {
                Settings.Secure.getString(
                    context.contentResolver,
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
                )
            }.getOrNull()
            return isEnabledInSettingsString(
                enabledServices = enabled,
                packageName = context.packageName,
                serviceClassName = NethrAccessibilityService::class.java.name
            )
        }

        internal fun isEnabledInSettingsString(
            enabledServices: String?,
            packageName: String,
            serviceClassName: String
        ): Boolean {
            if (enabledServices.isNullOrBlank()) return false
            val targetShort = if (serviceClassName.startsWith("$packageName.")) {
                serviceClassName.removePrefix(packageName)
            } else {
                serviceClassName
            }
            return enabledServices.split(':').any { rawEntry ->
                val entry = rawEntry.trim()
                val slashIdx = entry.indexOf('/')
                if (slashIdx <= 0 || slashIdx == entry.lastIndex) return@any false
                val pkg = entry.substring(0, slashIdx)
                val cls = entry.substring(slashIdx + 1)
                if (pkg != packageName) return@any false
                cls == serviceClassName || cls == targetShort ||
                    (cls.startsWith(".") && "$pkg$cls" == serviceClassName)
            }
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val undoHistory = TextEditHelper.UndoHistory()
    private val inputEpoch = AtomicLong(1L)
    private var displayManager: DisplayManager? = null
    private var lastDisplayWidthPx = 0
    private var lastDisplayHeightPx = 0
    private var lastDisplayDensityDpi = 0
    private var lastDisplayRotationDeg = -1
    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            if (displayId == Display.DEFAULT_DISPLAY) {
                onDisplayGeometryChanged()
            }
        }
    }

    private data class QueuedPointerTap(
        val downX: Float,
        val downY: Float,
        var latestX: Float,
        var latestY: Float,
        var released: Boolean = false,
        var upX: Float = downX,
        var upY: Float = downY
    )

    private var adbPointerDown = false
    private var dragActive = false
    private var dragEngaged = false
    private var pointerStrokeEpoch = 0L
    private var activePointerStroke: GestureDescription.StrokeDescription? = null
    private var pointerStrokeInFlight = false
    private var pointerReleaseInFlight = false
    private var pointerPendingRelease = false
    private val pendingPointerQueue = ArrayDeque<QueuedPointerTap>(4)
    private var dragStartX = 0f
    private var dragStartY = 0f
    private var dragLastDispatchedX = 0f
    private var dragLastDispatchedY = 0f
    private var dragLatestX = 0f
    private var dragLatestY = 0f
    private var dragHasPendingMove = false
    private val pointerHoldKeepaliveRunnable = Runnable {
        if (isRunning() && dragActive && !pointerStrokeInFlight && activePointerStroke != null) {
            pumpPointerStroke(keepalive = true)
        }
    }
    private var altTabCycleActive = false

    private var multiFingerEpoch = 0L
    private var multiFingerInFlight = false
    private val multiFingerAccumulator = MultiFingerGestureHelper.MultiFingerAccumulator()

    private val systemVerticalSwipeController = SystemVerticalSwipeHelper.BurstController()
    private val navBarGestureController = NavBarGestureHelper.BurstController()
    private var systemVerticalSwipeEpoch = 0L
    private var systemVerticalSwipeInFlight = false
    private var cachedDefaultLauncherPkg: String? = null

    private val scrollAccumulator = ScrollGestureHelper.ScrollAccumulator()
    private val adbScrollAccumulator = ScrollGestureHelper.ScrollAccumulator()
    private val scrollVelocityTracker = ScrollGestureHelper.ScrollVelocityTracker()
    private val momentumEngine = ScrollGestureHelper.MomentumPhysicsEngine()
    private var scrollGestureEpoch = 0L
    private var activeScrollStroke: GestureDescription.StrokeDescription? = null
    private var scrollStrokeInFlight = false
    private var pendingScrollReanchor = false
    private var pendingIdleScrollRelease = false
    private var scrollIsDiscreteWheel = false
    private var scrollIsHorizontalDominant = false
    private var scrollCurX = 0f
    private var scrollCurY = 0f
    private var lastScrollAnchorX = 0f
    private var lastScrollAnchorY = 0f
    private var lastScrollInputDeltaX = 0
    private var lastScrollInputDeltaY = 0
    private var scrollStrokeStartedAtMs = 0L
    private var scrollLastPumpNs = 0L
    private var lastScrollStrokeMovedAtMs = 0L
    private val scrollIdleReleaseRunnable = Runnable {
        if (!isRunning()) return@Runnable
        pendingIdleScrollRelease = true
        if (!scrollStrokeInFlight && activeScrollStroke != null) {
            releaseScrollGesture(reanchorAfter = false, preserveMomentum = false)
        }
    }
    private var adbScrollFrameScheduled = false
    private var adbLastScrollFrameNs = 0L
    private val adbScrollFrameCallback = Choreographer.FrameCallback { frameTimeNs ->
        adbScrollFrameScheduled = false
        stepAdbScrollFrame(frameTimeNs)
    }

    private data class SetTextOutcome(
        val performed: Boolean,
        val refreshed: Boolean,
        val refreshedText: String?
    )

    private data class UnverifiedSetTextBatch(
        val targetKey: String,
        val windowId: Int,
        val baseText: String,
        val bufferedText: String,
        val epoch: Long
    )

    private var editSession: TextEditHelper.EditSessionState? = null
    private val setTextIgnoredTargets = HashSet<String>()
    private var lastFocusedNodeSig: String? = null
    private var savedClipboardBeforeFallback: ClipData? = null
    private var clipboardRestoreRunnable: Runnable? = null
    private var unverifiedBatch: UnverifiedSetTextBatch? = null
    private var verifySetTextRunnable: Runnable? = null

    private fun clearOptimisticEditState(resetFallbackState: Boolean = false) {
        editSession = null
        verifySetTextRunnable?.let { mainHandler.removeCallbacks(it) }
        verifySetTextRunnable = null
        unverifiedBatch = null
        if (resetFallbackState) {
            setTextIgnoredTargets.clear()
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instanceRef = WeakReference(this)
        _runningState.value = true
        val b = DisplayBoundsHelper.getRealDisplayBounds(this)
        lastDisplayWidthPx = b.widthPx
        lastDisplayHeightPx = b.heightPx
        lastDisplayDensityDpi = b.densityDpi
        lastDisplayRotationDeg = b.rotationDeg
        displayManager = getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        runCatching { displayManager?.registerDisplayListener(displayListener, mainHandler) }
        CursorOverlayController.onAccessibilityHostChanged()
        AdbInputBridge.refreshAvailabilityAsync(force = true)
    }

    override fun onUnbind(intent: Intent?): Boolean {
        runCatching { displayManager?.unregisterDisplayListener(displayListener) }
        displayManager = null
        if (current() === this) {
            instanceRef = null
            _runningState.value = false
        }
        AdbInputBridge.resetSession()
        releaseAll()
        CursorOverlayController.onAccessibilityHostChanged()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        runCatching { displayManager?.unregisterDisplayListener(displayListener) }
        displayManager = null
        if (current() === this) {
            instanceRef = null
            _runningState.value = false
        }
        AdbInputBridge.resetSession()
        releaseAll()
        CursorOverlayController.onAccessibilityHostChanged()
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val ev = event ?: return
        when (ev.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                lastFocusedNodeSig = null
                clearOptimisticEditState(resetFallbackState = true)
            }
            AccessibilityEvent.TYPE_VIEW_CLICKED -> {
                val src = runCatching { ev.source }.getOrNull()
                val srcSig = src?.let { runCatching { nodeSignature(it) }.getOrNull() }
                val changedNode = srcSig != null && srcSig != lastFocusedNodeSig
                if (changedNode) {
                    lastFocusedNodeSig = srcSig
                }
                clearOptimisticEditState(resetFallbackState = changedNode)
                if (src != null && isTextInputCandidate(src)) {
                    seedPlaceholderSessionIfEmpty(src)
                }
            }
            AccessibilityEvent.TYPE_VIEW_FOCUSED -> {
                val src = runCatching { ev.source }.getOrNull()
                val srcSig = src?.let { runCatching { nodeSignature(it) }.getOrNull() }
                val active = editSession
                val windowChanged = active != null && ev.windowId != active.windowId
                val nodeChanged = srcSig != null && srcSig != lastFocusedNodeSig
                if (srcSig != null) {
                    lastFocusedNodeSig = srcSig
                }
                if (windowChanged || nodeChanged) {
                    clearOptimisticEditState(resetFallbackState = true)
                }
                if (src != null && isTextInputCandidate(src) && editSession == null) {
                    seedPlaceholderSessionIfEmpty(src)
                }
            }
        }
    }
    override fun onInterrupt() = Unit

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        onDisplayGeometryChanged(forceReset = true)
    }

    fun onDisplayGeometryChanged(forceReset: Boolean = false) {
        val b = DisplayBoundsHelper.getRealDisplayBounds(this)
        val changed = b.widthPx != lastDisplayWidthPx ||
            b.heightPx != lastDisplayHeightPx ||
            b.densityDpi != lastDisplayDensityDpi ||
            b.rotationDeg != lastDisplayRotationDeg
        lastDisplayWidthPx = b.widthPx
        lastDisplayHeightPx = b.heightPx
        lastDisplayDensityDpi = b.densityDpi
        lastDisplayRotationDeg = b.rotationDeg
        if (!changed && !forceReset) return
        val reset = Runnable {
            cancelActiveScrollGesture()
            cancelActiveMultiFingerGesture()
            navBarGestureController.reset()
            lastScrollInputDeltaX = 0
            lastScrollInputDeltaY = 0
            lastScrollAnchorX = 0f
            lastScrollAnchorY = 0f
            if (adbPointerDown) {
                adbPointerDown = false
                AdbInputBridge.dispatchPointerEvent("CANCEL", dragLastDispatchedX, dragLastDispatchedY) {}
            }
            // Cancel without synthetic UP so stale pre-rotation coordinates never trigger a tap in the rotated app.
            cancelActivePointerStroke(emitUp = false)
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            reset.run()
        } else {
            mainHandler.post(reset)
        }
    }

    private fun realDisplaySize(): Pair<Int, Int> {
        val b = DisplayBoundsHelper.getRealDisplayBounds(this)
        return Pair(b.widthPx, b.heightPx)
    }

    private fun displayDensity(): Float =
        DisplayBoundsHelper.getRealDisplayBounds(this).density.coerceAtLeast(1f)

    private fun computeNavBarZoneHeightPx(screenHeight: Int, density: Float): Float {
        var navBottom = 0
        var mandatoryBottom = 0
        var sideOnlyNav = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                val wm = getSystemService(Context.WINDOW_SERVICE) as? WindowManager
                val wi = wm?.maximumWindowMetrics?.windowInsets
                if (wi != null) {
                    val nav = wi.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars())
                    val mand = wi.getInsetsIgnoringVisibility(WindowInsets.Type.mandatorySystemGestures())
                    navBottom = nav.bottom
                    mandatoryBottom = mand.bottom
                    sideOnlyNav = nav.bottom == 0 && (nav.left > 0 || nav.right > 0) && mand.bottom == 0
                }
            }
        }
        val resId = resources.getIdentifier("navigation_bar_height", "dimen", "android")
        val resNavPx = if (resId > 0) runCatching { resources.getDimensionPixelSize(resId) }.getOrDefault(0) else 0
        return NavBarGestureHelper.computeNavBarZoneHeightPx(
            screenHeight = screenHeight,
            density = density,
            navInsetBottomPx = navBottom,
            mandatoryGestureBottomPx = mandatoryBottom,
            resourceNavHeightPx = resNavPx,
            isSideOnlyNavBar = sideOnlyNav
        )
    }

    private fun isSystemShadeCurrentlyOpen(screenHeight: Int): Boolean {
        val activeRoot = runCatching { rootInActiveWindow }.getOrNull()
        if (activeRoot?.packageName?.toString() == "com.android.systemui") return true
        val shadeRect = Rect()
        val allWindows = runCatching { windows }.getOrNull().orEmpty()
        return allWindows.any { w ->
            if (w.type != AccessibilityWindowInfo.TYPE_SYSTEM) return@any false
            val pkg = runCatching { w.root?.packageName?.toString() }.getOrNull()
            if (pkg != "com.android.systemui") return@any false
            runCatching { w.getBoundsInScreen(shadeRect) }
            shadeRect.height() > screenHeight * 0.25f && (w.isFocused || w.isActive)
        }
    }

    private fun tryHandleNavBarSwipeUp(
        deltaX: Int,
        deltaY: Int,
        sx: Float,
        sy: Float,
        nowMs: Long
    ): Boolean {
        val (_, sh) = realDisplaySize()
        val density = displayDensity()
        val zonePx = computeNavBarZoneHeightPx(sh, density)
        val inNavBar = NavBarGestureHelper.isInBottomNavBar(sy, sh, zonePx)
        val shadeOpen = if (inNavBar) isSystemShadeCurrentlyOpen(sh) else false
        return when (navBarGestureController.evaluate(inNavBar, shadeOpen, deltaX, deltaY, nowMs)) {
            NavBarGestureHelper.ActionType.NONE -> false
            NavBarGestureHelper.ActionType.CONSUMED_NOOP -> true
            NavBarGestureHelper.ActionType.GO_HOME -> {
                cancelActiveScrollGesture()
                multiFingerAccumulator.reset()
                runCatching { performGlobalAction(GLOBAL_ACTION_HOME) }
                true
            }
        }
    }

    private fun scrollFactorsPx(): Pair<Float, Float> {
        val fallback = 64f * displayDensity()
        val vc = runCatching { ViewConfiguration.get(this) }.getOrNull()
        val vx = if (vc != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vc.scaledHorizontalScrollFactor.takeIf { it.isFinite() && it >= 16f } ?: fallback
        } else {
            fallback
        }
        val vy = if (vc != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vc.scaledVerticalScrollFactor.takeIf { it.isFinite() && it >= 16f } ?: fallback
        } else {
            fallback
        }
        return Pair(vx, vy)
    }

    private fun scrollBreakinPx(): Float {
        val slop = runCatching { ViewConfiguration.get(this).scaledTouchSlop }.getOrDefault(12)
        return kotlin.math.max(16f, slop * 1.15f)
    }

    private fun clampScreenX(pxX: Float): Float {
        val (w, _) = realDisplaySize()
        val maxW = (w - 1).coerceAtLeast(1).toFloat()
        return pxX.coerceIn(0f, maxW)
    }

    private fun clampScreenY(pxY: Float): Float {
        val (_, h) = realDisplaySize()
        val maxH = (h - 1).coerceAtLeast(1).toFloat()
        return pxY.coerceIn(0f, maxH)
    }

    private fun dragSlopPx(): Float =
        kotlin.math.min(8f, displayDensity() * 3f).coerceAtLeast(3f)

    fun handlePointerButton(button: Int, pressed: Boolean, pxX: Float, pxY: Float) {
        if (!isRunning() || !pxX.isFinite() || !pxY.isFinite()) return
        val sx = clampScreenX(pxX)
        val sy = clampScreenY(pxY)

        if (button in 2..5 && pressed) {
            cancelActiveScrollGesture()
            cancelActiveMultiFingerGesture()
            if (adbPointerDown) {
                adbPointerDown = false
                AdbInputBridge.dispatchPointerEvent("CANCEL", dragLastDispatchedX, dragLastDispatchedY) {}
            }
            cancelActivePointerStroke(emitUp = false)
            val globalAction = when (button) {
                2 -> GLOBAL_ACTION_BACK
                3 -> GLOBAL_ACTION_RECENTS
                4 -> GLOBAL_ACTION_BACK
                else -> GLOBAL_ACTION_HOME
            }
            runCatching { performGlobalAction(globalAction) }
            return
        }

        if (button == 1) {
            if (pressed) {
                cancelActiveScrollGesture()
                cancelActiveMultiFingerGesture()
                clearOptimisticEditState(resetFallbackState = true)
                if (AdbInputBridge.isPointerInjectionActive()) {
                    cancelActivePointerStroke(emitUp = false)
                    adbPointerDown = true
                    dragStartX = sx
                    dragStartY = sy
                    dragLastDispatchedX = sx
                    dragLastDispatchedY = sy
                    dragLatestX = sx
                    dragLatestY = sy
                    val epoch = inputEpoch.get()
                    if (AdbInputBridge.dispatchPointerEvent("DOWN", sx, sy) {
                            mainHandler.post {
                                if (epoch == inputEpoch.get() && isRunning()) {
                                    adbPointerDown = false
                                    handlePointerButtonAccessibility(true, sx, sy)
                                }
                            }
                        }
                    ) {
                        return
                    }
                    adbPointerDown = false
                }
                handlePointerButtonAccessibility(true, sx, sy)
            } else if (adbPointerDown) {
                adbPointerDown = false
                val dist = kotlin.math.hypot((sx - dragStartX).toDouble(), (sy - dragStartY).toDouble()).toFloat()
                val releaseX = if (dist < dragSlopPx()) dragStartX else sx
                val releaseY = if (dist < dragSlopPx()) dragStartY else sy
                val epoch = inputEpoch.get()
                if (AdbInputBridge.dispatchPointerEvent("UP", releaseX, releaseY) {
                        mainHandler.post {
                            if (epoch == inputEpoch.get() && isRunning()) {
                                handlePointerButtonAccessibility(false, releaseX, releaseY)
                            }
                        }
                    }
                ) {
                    return
                }
            } else {
                handlePointerButtonAccessibility(false, sx, sy)
            }
        }
    }

    private fun handlePointerButtonAccessibility(pressed: Boolean, sx: Float, sy: Float) {
        if (pressed) {
            if (activePointerStroke != null || pointerStrokeInFlight || pointerReleaseInFlight || pointerPendingRelease) {
                // Queue rapid clicks/double-clicks behind any active or finishing gesture so Android
                // never receives an overlapping ACTION_DOWN that cancels Click 1's UP event.
                if (pendingPointerQueue.size < 4) {
                    pendingPointerQueue.addLast(QueuedPointerTap(sx, sy, sx, sy))
                }
                return
            }
            beginPointerPress(sx, sy)
        } else if (pendingPointerQueue.isNotEmpty()) {
            val tail = pendingPointerQueue.last()
            if (!tail.released) {
                tail.released = true
                tail.upX = sx
                tail.upY = sy
            }
        } else if (dragActive || activePointerStroke != null) {
            dragActive = false
            mainHandler.removeCallbacks(pointerHoldKeepaliveRunnable)
            val dist = kotlin.math.hypot((sx - dragStartX).toDouble(), (sy - dragStartY).toDouble()).toFloat()
            if (!dragEngaged && dist < dragSlopPx()) {
                dragLatestX = dragStartX
                dragLatestY = dragStartY
            } else {
                dragLatestX = sx
                dragLatestY = sy
            }
            pointerPendingRelease = true
            if (!pointerStrokeInFlight) {
                if (activePointerStroke != null) {
                    pumpPointerStroke(keepalive = false)
                } else {
                    val fallback = Path().apply {
                        moveTo(dragStartX, dragStartY)
                        lineTo(dragLatestX, dragLatestY)
                    }
                    dispatchStroke(fallback, if (dist < dragSlopPx()) 20L else 85L)
                    pointerPendingRelease = false
                }
            }
        }
    }

    private fun beginPointerPress(sx: Float, sy: Float) {
        pointerStrokeEpoch++
        dragActive = true
        dragEngaged = false
        pointerPendingRelease = false
        pointerReleaseInFlight = false
        dragHasPendingMove = false
        dragStartX = sx
        dragStartY = sy
        dragLastDispatchedX = sx
        dragLastDispatchedY = sy
        dragLatestX = sx
        dragLatestY = sy
        startPointerDownStroke(sx, sy)
    }

    fun handlePointerMove(pxX: Float, pxY: Float) {
        if (!isRunning() || !pxX.isFinite() || !pxY.isFinite()) return
        val sx = clampScreenX(pxX)
        val sy = clampScreenY(pxY)
        if (adbPointerDown) {
            if (AdbInputBridge.isPointerInjectionActive()) {
                val distFromStart = kotlin.math.hypot((sx - dragStartX).toDouble(), (sy - dragStartY).toDouble()).toFloat()
                if (!dragEngaged && distFromStart < dragSlopPx()) {
                    return
                }
                dragEngaged = true
                val moved = kotlin.math.hypot(
                    (sx - dragLastDispatchedX).toDouble(),
                    (sy - dragLastDispatchedY).toDouble()
                )
                if (moved >= 0.5) {
                    dragLastDispatchedX = sx
                    dragLastDispatchedY = sy
                    AdbInputBridge.dispatchPointerEvent("MOVE", sx, sy) {}
                }
                return
            }
            adbPointerDown = false
        }
        if (pendingPointerQueue.isNotEmpty()) {
            val tail = pendingPointerQueue.last()
            if (!tail.released) {
                tail.latestX = sx
                tail.latestY = sy
            }
        }
        if (dragActive) {
            val distFromStart = kotlin.math.hypot((sx - dragStartX).toDouble(), (sy - dragStartY).toDouble()).toFloat()
            if (!dragEngaged) {
                if (distFromStart < dragSlopPx()) {
                    return
                }
                dragEngaged = true
            }
            dragLatestX = sx
            dragLatestY = sy
            val moved = kotlin.math.hypot(
                (sx - dragLastDispatchedX).toDouble(),
                (sy - dragLastDispatchedY).toDouble()
            )
            if (moved >= 0.75) {
                dragHasPendingMove = true
                if (!pointerStrokeInFlight && activePointerStroke != null) {
                    mainHandler.removeCallbacks(pointerHoldKeepaliveRunnable)
                    pumpPointerStroke(keepalive = false)
                }
            }
        }
    }

    private fun startPointerDownStroke(sx: Float, sy: Float) {
        val epoch = pointerStrokeEpoch
        val path = Path().apply {
            moveTo(sx, sy)
            lineTo(sx, sy)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 10L, true)
        activePointerStroke = stroke
        pointerStrokeInFlight = true
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        val ok = runCatching {
            dispatchGesture(
                gesture,
                object : GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        if (epoch != pointerStrokeEpoch) return
                        pointerStrokeInFlight = false
                        onPointerStrokeStepCompleted()
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        if (epoch != pointerStrokeEpoch) return
                        resetPointerStrokeState()
                    }
                },
                mainHandler
            )
        }.getOrDefault(false)
        if (!ok) {
            resetPointerStrokeState()
        }
    }

    private fun pumpPointerStroke(keepalive: Boolean) {
        val active = activePointerStroke ?: return
        if (pointerStrokeInFlight) return

        val epoch = pointerStrokeEpoch
        val releaseNow = pointerPendingRelease
        val targetX = dragLatestX
        val targetY = dragLatestY
        val path = Path().apply {
            moveTo(dragLastDispatchedX, dragLastDispatchedY)
            lineTo(targetX, targetY)
        }
        val willContinue = !releaseNow
        val durationMs = when {
            releaseNow -> 10L
            keepalive -> 8L
            else -> 10L
        }
        val nextStroke = runCatching {
            active.continueStroke(path, 0L, durationMs, willContinue)
        }.getOrNull()
        if (nextStroke == null) {
            resetPointerStrokeState()
            return
        }

        dragHasPendingMove = false
        dragLastDispatchedX = targetX
        dragLastDispatchedY = targetY
        pointerStrokeInFlight = true
        pointerReleaseInFlight = releaseNow
        if (releaseNow) {
            pointerPendingRelease = false
            activePointerStroke = null
        } else {
            activePointerStroke = nextStroke
        }

        val gesture = GestureDescription.Builder().addStroke(nextStroke).build()
        val ok = runCatching {
            dispatchGesture(
                gesture,
                object : GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        if (epoch != pointerStrokeEpoch) return
                        pointerStrokeInFlight = false
                        if (willContinue) {
                            onPointerStrokeStepCompleted()
                        } else {
                            pointerReleaseInFlight = false
                            dispatchQueuedPointerPressIfAny()
                        }
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        if (epoch != pointerStrokeEpoch) return
                        resetPointerStrokeState()
                    }
                },
                mainHandler
            )
        }.getOrDefault(false)
        if (!ok) {
            resetPointerStrokeState()
        }
    }

    private fun dispatchQueuedPointerPressIfAny() {
        val next = if (pendingPointerQueue.isNotEmpty()) pendingPointerQueue.removeFirst() else null
        if (next == null) return
        beginPointerPress(next.downX, next.downY)
        if (next.released) {
            dragActive = false
            val dist = kotlin.math.hypot((next.upX - next.downX).toDouble(), (next.upY - next.downY).toDouble()).toFloat()
            if (dist < dragSlopPx()) {
                dragLatestX = next.downX
                dragLatestY = next.downY
            } else {
                dragEngaged = true
                dragLatestX = next.upX
                dragLatestY = next.upY
            }
            pointerPendingRelease = true
        } else {
            val dist = kotlin.math.hypot((next.latestX - next.downX).toDouble(), (next.latestY - next.downY).toDouble()).toFloat()
            if (dist >= dragSlopPx()) {
                dragEngaged = true
                dragLatestX = next.latestX
                dragLatestY = next.latestY
                dragHasPendingMove = true
            }
        }
    }

    private fun onPointerStrokeStepCompleted() {
        if (pointerPendingRelease && activePointerStroke != null) {
            pumpPointerStroke(keepalive = false)
        } else if (dragActive && dragHasPendingMove && activePointerStroke != null) {
            pumpPointerStroke(keepalive = false)
        } else if (dragActive && activePointerStroke != null) {
            mainHandler.removeCallbacks(pointerHoldKeepaliveRunnable)
            mainHandler.postDelayed(pointerHoldKeepaliveRunnable, 120L)
        }
    }

    private fun cancelActivePointerStroke(emitUp: Boolean) {
        mainHandler.removeCallbacks(pointerHoldKeepaliveRunnable)
        pendingPointerQueue.clear()
        if (emitUp && activePointerStroke != null) {
            dragActive = false
            pointerPendingRelease = true
            if (!pointerStrokeInFlight) {
                pumpPointerStroke(keepalive = false)
            }
            return
        }
        pointerStrokeEpoch++
        resetPointerStrokeState()
    }

    private fun resetPointerStrokeState() {
        mainHandler.removeCallbacks(pointerHoldKeepaliveRunnable)
        dragActive = false
        dragEngaged = false
        activePointerStroke = null
        pointerStrokeInFlight = false
        pointerReleaseInFlight = false
        pointerPendingRelease = false
        pendingPointerQueue.clear()
        dragHasPendingMove = false
    }

    fun handleScroll(deltaX: Int, deltaY: Int, pxX: Float, pxY: Float, flags: Int = 0) {
        if (!isRunning() || dragActive || adbPointerDown) return
        if (!pxX.isFinite() || !pxY.isFinite()) return
        if (deltaX == 0 && deltaY == 0) return

        val nowMs = SystemClock.elapsedRealtime()
        val isDiscreteWheel = (flags and NethrProto.SCROLL_FLAG_DISCRETE_WHEEL) != 0
        val isPinchZoom = (flags and NethrProto.SCROLL_FLAG_PINCH_ZOOM) != 0
        val isTwoFinger = (flags and NethrProto.SCROLL_FLAG_TWO_FINGER) != 0
        val sx = clampScreenX(pxX)
        val sy = clampScreenY(pxY)

        if (isPinchZoom) {
            cancelActiveScrollGesture()
            if (deltaY != 0) {
                multiFingerAccumulator.push(
                    mode = MultiFingerGestureHelper.MultiFingerMode.PINCH,
                    deltaX = 0,
                    deltaY = deltaY,
                    pxX = sx,
                    pxY = sy,
                    isDiscreteWheel = isDiscreteWheel
                )
                pumpMultiFingerGesture()
            }
            return
        }
        if (tryHandleNavBarSwipeUp(deltaX, deltaY, sx, sy, nowMs)) {
            return
        }
        if (isTwoFinger) {
            cancelActiveScrollGesture()
            multiFingerAccumulator.push(
                mode = MultiFingerGestureHelper.MultiFingerMode.TWO_FINGER,
                deltaX = deltaX,
                deltaY = deltaY,
                pxX = sx,
                pxY = sy,
                isDiscreteWheel = isDiscreteWheel
            )
            pumpMultiFingerGesture()
            return
        }

        val activeVerticalSpeed = kotlin.math.abs(momentumEngine.currentVelocityPxPerSec().second)
        val isHorizontalDominant = if (adbScrollFrameScheduled && activeVerticalSpeed > 150f && kotlin.math.abs(deltaX) < 12) {
            false
        } else {
            kotlin.math.abs(deltaX) > kotlin.math.abs(deltaY)
        }
        scrollIsDiscreteWheel = isDiscreteWheel
        lastScrollAnchorX = sx
        lastScrollAnchorY = sy
        val prevDeltaY = lastScrollInputDeltaY
        lastScrollInputDeltaX = deltaX
        lastScrollInputDeltaY = deltaY
        val activeVelY = momentumEngine.currentVelocityPxPerSec().second
        val reversedY = (deltaY > 0 && (prevDeltaY < 0 || activeVelY < -20f)) ||
            (deltaY < 0 && (prevDeltaY > 0 || activeVelY > 20f))
        if (reversedY) {
            adbScrollAccumulator.clearAxis(clearY = true)
            scrollAccumulator.clearAxis(clearY = true)
            AdbInputBridge.clearVerticalScrollBacklog()
        }

        if (!isHorizontalDominant && tryHandleSystemVerticalScroll(deltaY, lastScrollAnchorX, lastScrollAnchorY, nowMs)) {
            return
        }

        if (AdbInputBridge.isBridgeActiveCached() && !isHorizontalDominant) {
            if (activeScrollStroke != null || scrollStrokeInFlight) {
                scrollGestureEpoch++
                mainHandler.removeCallbacks(scrollIdleReleaseRunnable)
                activeScrollStroke = null
                scrollStrokeInFlight = false
                pendingScrollReanchor = false
                pendingIdleScrollRelease = false
                scrollIsHorizontalDominant = false
                scrollAccumulator.reset()
            }
            val effectiveDeltaX = if (kotlin.math.abs(deltaX) <= kotlin.math.abs(deltaY) / 2) 0 else deltaX
            momentumEngine.pushImpulse(effectiveDeltaX, deltaY, nowMs, isDiscreteWheel)
            scheduleAdbScrollFrame()
            return
        }

        if (isHorizontalDominant) {
            cancelAdbScrollStream()
        }
        scrollIsHorizontalDominant = isHorizontalDominant
        val effectiveDeltaY = if (isHorizontalDominant && kotlin.math.abs(deltaY) <= kotlin.math.abs(deltaX) / 2) {
            0
        } else {
            deltaY
        }

        scrollVelocityTracker.recordCanonicalSample(deltaX, effectiveDeltaY, nowMs, isDiscreteWheel)
        val baseGain = if (isDiscreteWheel) {
            scrollVelocityTracker.wheelStepGain()
        } else {
            scrollVelocityTracker.touchpadAccelerationGain()
        }
        val gain = if (isHorizontalDominant) baseGain * 1.45f else baseGain
        scrollAccumulator.pushSmoothDelta(deltaX, effectiveDeltaY, gain = gain, isDiscreteWheel = isDiscreteWheel)
        if (activeScrollStroke != null && !scrollStrokeInFlight &&
            lastScrollStrokeMovedAtMs > 0L && (nowMs - lastScrollStrokeMovedAtMs) >= 240L
        ) {
            // Release stalled slow/stationary touch strokes before Android's 400ms long-press threshold.
            releaseScrollGesture(reanchorAfter = false, preserveMomentum = false)
        }
        if (activeScrollStroke == null || scrollStrokeInFlight || scrollAccumulator.hasPending(0.4f)) {
            pendingIdleScrollRelease = false
            mainHandler.removeCallbacks(scrollIdleReleaseRunnable)
            val baseTimeoutMs = scrollVelocityTracker.computeIdleTimeoutMs(isDiscreteWheel)
            val idleTimeoutMs = if (isHorizontalDominant) minOf(baseTimeoutMs, 62L) else baseTimeoutMs
            mainHandler.postDelayed(
                scrollIdleReleaseRunnable,
                idleTimeoutMs
            )
        }

        if (!scrollStrokeInFlight) {
            pumpScrollGesture()
        }
    }

    private fun scheduleAdbScrollFrame() {
        if (!isRunning() || adbScrollFrameScheduled) return
        adbScrollFrameScheduled = true
        Choreographer.getInstance().postFrameCallback(adbScrollFrameCallback)
    }

    private fun stepAdbScrollFrame(frameTimeNs: Long) {
        if (!isRunning() || dragActive || adbPointerDown) {
            adbLastScrollFrameNs = 0L
            return
        }
        val dtSec = if (adbLastScrollFrameNs <= 0L || frameTimeNs <= adbLastScrollFrameNs) {
            0.016667f
        } else {
            ((frameTimeNs - adbLastScrollFrameNs) / 1_000_000_000.0).toFloat().coerceIn(0.001f, 0.05f)
        }
        adbLastScrollFrameNs = frameTimeNs

        val (factorX, factorY) = scrollFactorsPx()
        val phys = momentumEngine.step(dtSec, SystemClock.elapsedRealtime())
        adbScrollAccumulator.pushPixelDelta(phys.dxPx, phys.dyPx)
        val step = adbScrollAccumulator.consumeQuantizedMouseScroll(
            verticalFactorPx = factorY,
            horizontalFactorPx = factorX,
            isDiscreteWheel = scrollIsDiscreteWheel,
            maxAndroidPxPerStep = 64
        )
        if (step != null) {
            val epoch = scrollGestureEpoch
            val dispatched = AdbInputBridge.dispatchScroll(
                lastScrollAnchorX,
                lastScrollAnchorY,
                step.hScroll,
                step.vScroll,
                applyVerticalDamping = false
            ) {
                mainHandler.post {
                    if (epoch != scrollGestureEpoch || !isRunning()) return@post
                    adbScrollFrameScheduled = false
                    adbLastScrollFrameNs = 0L
                    scrollAccumulator.pushPixelDelta(step.emittedPxX, step.emittedPxY)
                    if (!scrollStrokeInFlight) {
                        pumpScrollGesture()
                    }
                }
            }
            if (!dispatched) {
                adbLastScrollFrameNs = 0L
                scrollAccumulator.pushPixelDelta(step.emittedPxX, step.emittedPxY)
                if (!scrollStrokeInFlight) {
                    pumpScrollGesture()
                }
                return
            }
        }

        if (phys.active || adbScrollAccumulator.hasQuantizedMouseScroll(factorY, factorX, scrollIsDiscreteWheel)) {
            scheduleAdbScrollFrame()
        } else {
            adbLastScrollFrameNs = 0L
        }
    }

    private fun cancelActiveMultiFingerGesture() {
        multiFingerEpoch++
        multiFingerInFlight = false
        multiFingerAccumulator.reset()
    }

    private fun pumpMultiFingerGesture() {
        if (!isRunning() || multiFingerInFlight) return
        val next = multiFingerAccumulator.consumeIfReady(minUnits = 15) ?: return
        val (sw, sh) = realDisplaySize()
        val spec = when (next.first) {
            MultiFingerGestureHelper.MultiFingerMode.PINCH ->
                MultiFingerGestureHelper.computePinchZoom(
                    centerX = multiFingerAccumulator.anchorX,
                    centerY = multiFingerAccumulator.anchorY,
                    deltaY = next.third,
                    screenWidth = sw,
                    screenHeight = sh,
                    density = displayDensity(),
                    isDiscreteWheel = multiFingerAccumulator.discreteWheel
                )
            MultiFingerGestureHelper.MultiFingerMode.TWO_FINGER ->
                MultiFingerGestureHelper.computeTwoFingerPan(
                    centerX = multiFingerAccumulator.anchorX,
                    centerY = multiFingerAccumulator.anchorY,
                    deltaX = next.second,
                    deltaY = next.third,
                    screenWidth = sw,
                    screenHeight = sh,
                    density = displayDensity(),
                    isDiscreteWheel = multiFingerAccumulator.discreteWheel
                )
            MultiFingerGestureHelper.MultiFingerMode.NONE -> null
        } ?: return
        dispatchMultiFingerGesture(spec)
    }

    private fun dispatchMultiFingerGesture(spec: MultiFingerGestureHelper.DualStrokeSpec) {
        if (!isRunning()) return
        val path1 = Path().apply {
            moveTo(spec.start1X, spec.start1Y)
            lineTo(spec.end1X, spec.end1Y)
        }
        val path2 = Path().apply {
            moveTo(spec.start2X, spec.start2Y)
            lineTo(spec.end2X, spec.end2Y)
        }
        val epoch = multiFingerEpoch
        multiFingerInFlight = true
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path1, 0L, spec.durationMs))
            .addStroke(GestureDescription.StrokeDescription(path2, 0L, spec.durationMs))
            .build()
        val ok = runCatching {
            dispatchGesture(
                gesture,
                object : GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        if (epoch != multiFingerEpoch) return
                        multiFingerInFlight = false
                        pumpMultiFingerGesture()
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        if (epoch != multiFingerEpoch) return
                        multiFingerInFlight = false
                    }
                },
                mainHandler
            )
        }.getOrDefault(false)
        if (!ok && epoch == multiFingerEpoch) {
            multiFingerInFlight = false
        }
    }

    private fun resolveDefaultLauncherPackage(): String? {
        cachedDefaultLauncherPkg?.let { return it }
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val pkg = runCatching {
            packageManager.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
        }.getOrNull()
        if (!pkg.isNullOrBlank()) {
            cachedDefaultLauncherPkg = pkg
        }
        return pkg
    }

    private fun hasNonHomeLauncherMarker(root: AccessibilityNodeInfo): Boolean {
        val queue = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
        queue.addLast(Pair(root, 0))
        var visited = 0
        while (queue.isNotEmpty() && visited < InputTargetSelector.MAX_TRAVERSE_NODES) {
            val (node, depth) = queue.removeFirst()
            visited++
            if (!node.isVisibleToUser) continue
            if (SystemVerticalSwipeHelper.isNonHomeLauncherViewId(node.viewIdResourceName)) {
                return true
            }
            if (depth >= InputTargetSelector.MAX_TRAVERSE_DEPTH) continue
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.addLast(Pair(it, depth + 1)) }
            }
        }
        return false
    }

    private fun hasVerticallyScrollableAt(root: AccessibilityNodeInfo, x: Int, y: Int): Boolean {
        val rect = Rect()
        val queue = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
        queue.addLast(Pair(root, 0))
        var visited = 0
        val scrollUpId = AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP.id
        val scrollDownId = AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN.id
        while (queue.isNotEmpty() && visited < InputTargetSelector.MAX_TRAVERSE_NODES) {
            val (node, depth) = queue.removeFirst()
            visited++
            if (!node.isVisibleToUser) continue
            runCatching { node.getBoundsInScreen(rect) }
            if (!rect.contains(x, y)) continue
            if (supportsAction(node, scrollUpId) || supportsAction(node, scrollDownId)) {
                return true
            }
            if (depth >= InputTargetSelector.MAX_TRAVERSE_DEPTH) continue
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.addLast(Pair(it, depth + 1)) }
            }
        }
        return false
    }

    private fun resolveSystemVerticalSurface(pxX: Float, pxY: Float): SystemVerticalSwipeHelper.SurfaceContext {
        val (_, sh) = realDisplaySize()
        val activeRoot = runCatching { rootInActiveWindow }.getOrNull()
        val activePkg = activeRoot?.packageName?.toString()
        val allWindows = runCatching { windows }.getOrNull().orEmpty()
        val activeWin = allWindows.firstOrNull { it.isActive || it.isFocused }
        val activeTitle = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            activeWin?.title?.toString()
        } else {
            null
        }
        val shadeWinRect = Rect()
        val isShadeWinVisible = allWindows.any { w ->
            if (w.type != AccessibilityWindowInfo.TYPE_SYSTEM) return@any false
            if (!w.isFocused && !w.isActive) return@any false
            runCatching { w.getBoundsInScreen(shadeWinRect) }
            if (shadeWinRect.height() <= sh * 0.25f) return@any false
            val pkg = runCatching { w.root?.packageName?.toString() }.getOrNull()
            pkg == "com.android.systemui"
        }
        val launcherPkg = resolveDefaultLauncherPackage()
        var hasNonHomeSurface = false
        var hasVerticalScrollable = false
        if (activeRoot != null && !isShadeWinVisible && activePkg != "com.android.systemui") {
            if (SystemVerticalSwipeHelper.isLauncherPackage(activePkg, launcherPkg)) {
                hasNonHomeSurface = hasNonHomeLauncherMarker(activeRoot)
                if (!hasNonHomeSurface) {
                    hasVerticalScrollable = hasVerticallyScrollableAt(activeRoot, pxX.toInt(), pxY.toInt())
                }
            }
        }
        return SystemVerticalSwipeHelper.classifySurface(
            activeRootPackage = activePkg,
            activeWindowTitle = activeTitle,
            isSystemShadeWindowVisible = isShadeWinVisible,
            defaultLauncherPackage = launcherPkg,
            hasNonHomeLauncherSurface = hasNonHomeSurface,
            hasVerticalScrollableAtCursor = hasVerticalScrollable
        )
    }

    private fun tryHandleSystemVerticalScroll(
        deltaY: Int,
        pxX: Float,
        pxY: Float,
        nowMs: Long
    ): Boolean {
        val surface = resolveSystemVerticalSurface(pxX, pxY)
        if (surface == SystemVerticalSwipeHelper.SurfaceContext.HOME_WORKSPACE &&
            deltaY < 0 &&
            navBarGestureController.isWithinPostHomeCooldown(nowMs)
        ) {
            return true
        }
        val (sw, sh) = realDisplaySize()
        val decision = systemVerticalSwipeController.evaluate(
            surface = surface,
            deltaY = deltaY,
            anchorX = pxX,
            screenWidth = sw,
            screenHeight = sh,
            nowMs = nowMs,
            gestureInFlight = systemVerticalSwipeInFlight
        )
        when (decision.action) {
            SystemVerticalSwipeHelper.ActionType.NONE -> return false
            SystemVerticalSwipeHelper.ActionType.CONSUMED_NOOP -> return true
            SystemVerticalSwipeHelper.ActionType.OPEN_NOTIFICATIONS -> {
                cancelAdbScrollStream()
                runCatching { performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS) }
                return true
            }
            SystemVerticalSwipeHelper.ActionType.EXPAND_QUICK_SETTINGS,
            SystemVerticalSwipeHelper.ActionType.COLLAPSE_SHADE,
            SystemVerticalSwipeHelper.ActionType.OPEN_ALL_APPS -> {
                cancelAdbScrollStream()
                val spec = decision.swipe ?: return true
                dispatchSystemVerticalSwipe(spec)
                return true
            }
        }
    }

    private fun dispatchSystemVerticalSwipe(spec: SystemVerticalSwipeHelper.SwipeSpec) {
        if (!isRunning()) return
        val path = Path().apply {
            moveTo(spec.startX, spec.startY)
            lineTo(spec.endX, spec.endY)
        }
        val epoch = ++systemVerticalSwipeEpoch
        systemVerticalSwipeInFlight = true
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, spec.durationMs))
            .build()
        val ok = runCatching {
            dispatchGesture(
                gesture,
                object : GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        if (epoch == systemVerticalSwipeEpoch) {
                            systemVerticalSwipeInFlight = false
                        }
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        if (epoch == systemVerticalSwipeEpoch) {
                            systemVerticalSwipeInFlight = false
                        }
                    }
                },
                mainHandler
            )
        }.getOrDefault(false)
        if (!ok && epoch == systemVerticalSwipeEpoch) {
            systemVerticalSwipeInFlight = false
        }
    }

    private fun cancelAdbScrollStream() {
        if (adbScrollFrameScheduled) {
            runCatching { Choreographer.getInstance().removeFrameCallback(adbScrollFrameCallback) }
            adbScrollFrameScheduled = false
        }
        adbLastScrollFrameNs = 0L
        momentumEngine.stop()
        adbScrollAccumulator.reset()
    }

    private fun cancelActiveScrollGesture() {
        scrollGestureEpoch++
        systemVerticalSwipeEpoch++
        systemVerticalSwipeInFlight = false
        systemVerticalSwipeController.reset()
        mainHandler.removeCallbacks(scrollIdleReleaseRunnable)
        cancelAdbScrollStream()
        scrollLastPumpNs = 0L
        lastScrollStrokeMovedAtMs = 0L
        scrollVelocityTracker.reset()
        scrollAccumulator.reset()
        activeScrollStroke = null
        scrollStrokeInFlight = false
        pendingScrollReanchor = false
        pendingIdleScrollRelease = false
        scrollIsDiscreteWheel = false
        scrollIsHorizontalDominant = false
    }

    private fun pumpScrollGesture() {
        if (!isRunning() || scrollStrokeInFlight) return
        val (sw, sh) = realDisplaySize()
        val density = displayDensity()

        val existing = activeScrollStroke
        if (existing != null &&
            (SystemClock.elapsedRealtime() - scrollStrokeStartedAtMs) > 12000L
        ) {
            releaseScrollGesture(reanchorAfter = true, preserveMomentum = true)
            return
        }

        val minStep = if (existing == null) 1.2f else 0.4f
        val step = scrollAccumulator.consumeStep(minStepPx = minStep)
        if (step == null) {
            if (existing != null && pendingIdleScrollRelease) {
                releaseScrollGesture(reanchorAfter = false, preserveMomentum = false)
            }
            return
        }
        val rawDx = step.first
        val rawDy = step.second

        val seg: ScrollGestureHelper.SwipeSegment
        val isContinuation: Boolean
        var willContinue = true
        var reanchorAfterThisStroke = false

        if (existing == null) {
            isContinuation = false
            val (bx, by) = ScrollGestureHelper.applyTouchSlopBreakin(rawDx, rawDy, scrollBreakinPx())
            val isHorizStart = kotlin.math.abs(rawDx) > kotlin.math.abs(rawDy)
            val (anchorX, anchorY) = if (pendingScrollReanchor) {
                ScrollGestureHelper.computeReanchorAnchor(lastScrollAnchorX, lastScrollAnchorY, rawDx, rawDy, sw, sh, density)
            } else if (isHorizStart) {
                ScrollGestureHelper.computeReanchorAnchor(lastScrollAnchorX, lastScrollAnchorY, rawDx, 0f, sw, sh, density)
            } else {
                Pair(lastScrollAnchorX, lastScrollAnchorY)
            }
            pendingScrollReanchor = false
            seg = ScrollGestureHelper.computeSwipeSegmentFromPx(
                rawDx = bx,
                rawDy = by,
                pxX = anchorX,
                pxY = anchorY,
                screenWidth = sw,
                screenHeight = sh,
                density = density
            ) ?: return
            scrollStrokeStartedAtMs = SystemClock.elapsedRealtime()
        } else {
            val cont = ScrollGestureHelper.computeContinuationSegment(
                curX = scrollCurX,
                curY = scrollCurY,
                deltaPxX = rawDx,
                deltaPxY = rawDy,
                screenWidth = sw,
                screenHeight = sh,
                density = density
            )
            if (cont.outOfBounds) {
                val clipped = ScrollGestureHelper.computeBoundaryClippedStep(
                    curX = scrollCurX,
                    curY = scrollCurY,
                    deltaPxX = rawDx,
                    deltaPxY = rawDy,
                    screenWidth = sw,
                    screenHeight = sh,
                    density = density
                )
                if (scrollIsHorizontalDominant) {
                    scrollAccumulator.reset()
                    if (clipped.clippedSegment != null) {
                        seg = clipped.clippedSegment
                        isContinuation = true
                        willContinue = false
                        reanchorAfterThisStroke = false
                    } else {
                        releaseScrollGesture(reanchorAfter = false, preserveMomentum = false)
                        return
                    }
                } else {
                    scrollAccumulator.pushPixelDelta(clipped.remainingDx, clipped.remainingDy)
                    if (clipped.clippedSegment != null) {
                        seg = clipped.clippedSegment
                        isContinuation = true
                        willContinue = false
                        reanchorAfterThisStroke = true
                    } else {
                        releaseScrollGesture(reanchorAfter = true, preserveMomentum = true)
                        return
                    }
                }
            } else {
                seg = cont.segment ?: return
                isContinuation = true
            }
        }

        val dist = kotlin.math.hypot(
            (seg.endX - seg.startX).toDouble(),
            (seg.endY - seg.startY).toDouble()
        ).toFloat()
        if (existing == null || dist >= 1.5f) {
            lastScrollStrokeMovedAtMs = SystemClock.elapsedRealtime()
        }
        val targetSpeedPxPerMs = scrollVelocityTracker.computeTargetSwipeSpeedPxPerMs(scrollIsDiscreteWheel)
        val durationMs = ScrollGestureHelper.computeStrokeDurationMs(
            distancePx = dist,
            isContinuation = isContinuation,
            targetSpeedPxPerMs = targetSpeedPxPerMs,
            isDiscreteWheel = scrollIsDiscreteWheel
        )
        val path = Path().apply {
            moveTo(seg.startX, seg.startY)
            lineTo(seg.endX, seg.endY)
        }
        val stroke = if (existing == null) {
            GestureDescription.StrokeDescription(path, 0L, durationMs, willContinue)
        } else {
            runCatching { existing.continueStroke(path, 0L, durationMs, willContinue) }.getOrNull()
                ?: run {
                    activeScrollStroke = null
                    GestureDescription.StrokeDescription(path, 0L, durationMs, willContinue)
                }
        }

        val epoch = scrollGestureEpoch
        scrollStrokeInFlight = true
        if (!willContinue) {
            activeScrollStroke = null
            pendingScrollReanchor = reanchorAfterThisStroke
        }
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        val ok = runCatching {
            dispatchGesture(
                gesture,
                object : GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        if (epoch != scrollGestureEpoch) return
                        scrollStrokeInFlight = false
                        activeScrollStroke = if (willContinue) stroke else null
                        scrollCurX = seg.endX
                        scrollCurY = seg.endY
                        if (scrollAccumulator.hasPending(0.4f)) {
                            pumpScrollGesture()
                        } else if (pendingIdleScrollRelease && activeScrollStroke != null) {
                            releaseScrollGesture(reanchorAfter = false, preserveMomentum = false)
                        } else if (activeScrollStroke == null && !pendingScrollReanchor) {
                            scrollLastPumpNs = 0L
                        }
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        if (epoch != scrollGestureEpoch) return
                        scrollStrokeInFlight = false
                        activeScrollStroke = null
                        pendingScrollReanchor = false
                        pendingIdleScrollRelease = false
                        scrollLastPumpNs = 0L
                        scrollVelocityTracker.reset()
                    }
                },
                mainHandler
            )
        }.getOrDefault(false)

        if (!ok) {
            scrollStrokeInFlight = false
            activeScrollStroke = null
            pendingScrollReanchor = false
            pendingIdleScrollRelease = false
            scrollLastPumpNs = 0L
            tryAccessibilityNodeScrollFallback(
                lastScrollAnchorX,
                lastScrollAnchorY,
                lastScrollInputDeltaX,
                lastScrollInputDeltaY
            )
        }
    }

    private fun releaseScrollGesture(reanchorAfter: Boolean = false, preserveMomentum: Boolean = false) {
        val active = activeScrollStroke ?: return
        if (scrollStrokeInFlight) {
            pendingScrollReanchor = pendingScrollReanchor || reanchorAfter
            pendingIdleScrollRelease = true
            return
        }
        val (sw, sh) = realDisplaySize()
        val density = displayDensity()
        val nowMs = SystemClock.elapsedRealtime()
        val (vxPxPerMs, vyPxPerMs) = scrollVelocityTracker.computeReleaseVelocity(nowMs, scrollIsDiscreteWheel)
        val release = ScrollGestureHelper.computeKineticReleaseSegment(
            curX = scrollCurX,
            curY = scrollCurY,
            vxPxPerMs = vxPxPerMs,
            vyPxPerMs = vyPxPerMs,
            screenWidth = sw,
            screenHeight = sh,
            density = density
        ) ?: run {
            activeScrollStroke = null
            pendingScrollReanchor = false
            pendingIdleScrollRelease = false
            if (!preserveMomentum) {
                scrollVelocityTracker.reset()
                scrollLastPumpNs = 0L
            }
            return
        }

        val epoch = scrollGestureEpoch
        val releasePath = Path().apply {
            moveTo(release.segment.startX, release.segment.startY)
            lineTo(release.segment.endX, release.segment.endY)
        }
        val releaseStroke = runCatching {
            active.continueStroke(releasePath, 0L, release.durationMs, false)
        }.getOrNull()
        if (releaseStroke == null) {
            activeScrollStroke = null
            pendingScrollReanchor = false
            pendingIdleScrollRelease = false
            if (!preserveMomentum) {
                scrollVelocityTracker.reset()
                scrollLastPumpNs = 0L
            }
            return
        }
        scrollStrokeInFlight = true
        activeScrollStroke = null
        lastScrollStrokeMovedAtMs = 0L
        pendingIdleScrollRelease = false
        val shouldReanchor = reanchorAfter || pendingScrollReanchor
        pendingScrollReanchor = shouldReanchor
        val gesture = GestureDescription.Builder().addStroke(releaseStroke).build()
        val ok = runCatching {
            dispatchGesture(
                gesture,
                object : GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        if (epoch != scrollGestureEpoch) return
                        scrollStrokeInFlight = false
                        scrollCurX = release.segment.endX
                        scrollCurY = release.segment.endY
                        if (scrollAccumulator.hasPending(0.4f)) {
                            pumpScrollGesture()
                        } else {
                            pendingScrollReanchor = false
                            scrollLastPumpNs = 0L
                            if (!preserveMomentum) {
                                scrollVelocityTracker.reset()
                            }
                        }
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        if (epoch != scrollGestureEpoch) return
                        scrollStrokeInFlight = false
                        activeScrollStroke = null
                        pendingScrollReanchor = false
                        pendingIdleScrollRelease = false
                        scrollLastPumpNs = 0L
                        scrollVelocityTracker.reset()
                    }
                },
                mainHandler
            )
        }.getOrDefault(false)
        if (!ok) {
            scrollStrokeInFlight = false
            activeScrollStroke = null
            pendingScrollReanchor = false
            pendingIdleScrollRelease = false
            scrollLastPumpNs = 0L
            scrollVelocityTracker.reset()
        }
    }

    private fun tryAccessibilityNodeScrollFallback(
        pxX: Float,
        pxY: Float,
        deltaX: Int,
        deltaY: Int
    ): Boolean {
        val ix = pxX.toInt()
        val iy = pxY.toInt()
        val roots = mutableListOf<AccessibilityNodeInfo>()
        runCatching { rootInActiveWindow }?.getOrNull()?.let { roots.add(it) }
        runCatching { windows }.getOrNull()?.forEach { w ->
            if (w.type != AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY) {
                runCatching { w.root }.getOrNull()?.let { roots.add(it) }
            }
        }
        for (root in roots) {
            val target = findDeepestScrollableAt(root, ix, iy) ?: continue
            var performed = false
            if (kotlin.math.abs(deltaY) >= kotlin.math.abs(deltaX) && deltaY != 0) {
                val up = deltaY > 0
                val dirAction = if (up) {
                    AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP.id
                } else {
                    AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN.id
                }
                val stdAction = if (up) {
                    AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
                } else {
                    AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                }
                if (supportsAction(target, dirAction)) {
                    performed = runCatching { target.performAction(dirAction) }.getOrDefault(false)
                }
                if (!performed && supportsAction(target, stdAction)) {
                    performed = runCatching { target.performAction(stdAction) }.getOrDefault(false)
                }
            } else if (deltaX != 0) {
                val left = deltaX < 0
                val dirAction = if (left) {
                    AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_LEFT.id
                } else {
                    AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_RIGHT.id
                }
                val stdAction = if (left) {
                    AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
                } else {
                    AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                }
                if (supportsAction(target, dirAction)) {
                    performed = runCatching { target.performAction(dirAction) }.getOrDefault(false)
                }
                if (!performed && supportsAction(target, stdAction)) {
                    performed = runCatching { target.performAction(stdAction) }.getOrDefault(false)
                }
            }
            if (performed) return true
        }
        return false
    }

    private fun findDeepestScrollableAt(root: AccessibilityNodeInfo, x: Int, y: Int): AccessibilityNodeInfo? {
        val rect = Rect()
        val queue = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
        queue.addLast(Pair(root, 0))
        var best: AccessibilityNodeInfo? = null
        var bestArea = Long.MAX_VALUE
        var visited = 0
        while (queue.isNotEmpty() && visited < InputTargetSelector.MAX_TRAVERSE_NODES) {
            val (node, depth) = queue.removeFirst()
            visited++
            if (!node.isVisibleToUser) continue
            runCatching { node.getBoundsInScreen(rect) }
            if (!rect.contains(x, y)) continue
            val canScroll = node.isScrollable ||
                supportsAction(node, AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) ||
                supportsAction(node, AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
            if (canScroll) {
                val area = rect.width().toLong() * rect.height().toLong()
                if (area in 1 until bestArea) {
                    bestArea = area
                    best = node
                }
            }
            if (depth >= InputTargetSelector.MAX_TRAVERSE_DEPTH) continue
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.addLast(Pair(it, depth + 1)) }
            }
        }
        return best
    }

    fun handleKeyEvent(ev: NethrProto.KeyEventPayload) {
        if (!isRunning()) return
        if (ev.keyCode <= 0 && !KeyShortcutMapper.isPrintableCodePoint(ev.unicodeCp)) return

        val epoch = inputEpoch.get()
        if (AdbInputBridge.dispatchKeyEvent(ev) {
                mainHandler.post {
                    if (epoch == inputEpoch.get()) {
                        handleKeyEventAccessibility(ev)
                    }
                }
            }
        ) {
            return
        }

        handleKeyEventAccessibility(ev)
    }

    fun injectText(text: String) {
        if (!isRunning() || text.isEmpty()) return
        val filtered = buildString(text.length) {
            for (cp in text.codePoints().toArray()) {
                if (cp == '\n'.code || cp == '\t'.code || KeyShortcutMapper.isPrintableCodePoint(cp)) {
                    appendCodePoint(cp)
                }
            }
        }
        if (filtered.isEmpty()) return

        val epoch = inputEpoch.get()
        if (AdbInputBridge.dispatchText(filtered) {
                mainHandler.post {
                    if (epoch == inputEpoch.get()) {
                        insertTextAtCaret(filtered)
                    }
                }
            }
        ) {
            return
        }

        insertTextAtCaret(filtered)
    }

    private fun handleKeyEventAccessibility(ev: NethrProto.KeyEventPayload) {
        if (!isRunning()) return

        if (!ev.pressed) {
            if (ev.keyCode == KeyShortcutMapper.HidKey.LEFT_ALT ||
                ev.keyCode == KeyShortcutMapper.HidKey.RIGHT_ALT ||
                (ev.modifiers and KeyShortcutMapper.MOD_ALT) == 0
            ) {
                altTabCycleActive = false
            }
            return
        }

        if ((ev.modifiers and KeyShortcutMapper.MOD_ALT) == 0) {
            altTabCycleActive = false
        }

        val action = KeyShortcutMapper.resolveAccessibilityAction(ev)
        val shift = (ev.modifiers and KeyShortcutMapper.MOD_SHIFT) != 0
        val ctrl = (ev.modifiers and KeyShortcutMapper.MOD_CTRL) != 0

        when (action) {
            KeyShortcutMapper.AccessibilityAction.NONE -> Unit
            KeyShortcutMapper.AccessibilityAction.BACK -> {
                altTabCycleActive = false
                runCatching { performGlobalAction(GLOBAL_ACTION_BACK) }
            }
            KeyShortcutMapper.AccessibilityAction.HOME -> {
                altTabCycleActive = false
                runCatching { performGlobalAction(GLOBAL_ACTION_HOME) }
            }
            KeyShortcutMapper.AccessibilityAction.NOTIFICATIONS -> {
                altTabCycleActive = false
                runCatching { performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS) }
            }
            KeyShortcutMapper.AccessibilityAction.QUICK_SETTINGS -> {
                altTabCycleActive = false
                runCatching { performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS) }
            }
            KeyShortcutMapper.AccessibilityAction.RECENTS -> {
                if (!altTabCycleActive) {
                    altTabCycleActive = true
                    runCatching { performGlobalAction(GLOBAL_ACTION_RECENTS) }
                } else {
                    advanceRecentsSelection(reverse = shift)
                }
            }
            KeyShortcutMapper.AccessibilityAction.SELECT_ALL -> selectAllFocusedNode()
            KeyShortcutMapper.AccessibilityAction.COPY -> copyFocusedNode()
            KeyShortcutMapper.AccessibilityAction.CUT -> cutFocusedNode()
            KeyShortcutMapper.AccessibilityAction.PASTE -> pasteFocusedNode()
            KeyShortcutMapper.AccessibilityAction.UNDO -> undoFocusedNode()
            KeyShortcutMapper.AccessibilityAction.BACKSPACE -> backspaceFocusedNode()
            KeyShortcutMapper.AccessibilityAction.FORWARD_DELETE -> deleteForwardFocusedNode()
            KeyShortcutMapper.AccessibilityAction.ENTER -> performEnterOnFocusedNode(shift = shift)
            KeyShortcutMapper.AccessibilityAction.TAB -> handleTabFocusedNode(reverse = shift)
            KeyShortcutMapper.AccessibilityAction.NAV_LEFT,
            KeyShortcutMapper.AccessibilityAction.NAV_RIGHT,
            KeyShortcutMapper.AccessibilityAction.NAV_HOME,
            KeyShortcutMapper.AccessibilityAction.NAV_END -> {
                navigateCaretHorizontal(action, shift = shift, ctrl = ctrl)
            }
            KeyShortcutMapper.AccessibilityAction.NAV_UP -> {
                navigateCaretVertical(forward = false, extendSelection = shift)
            }
            KeyShortcutMapper.AccessibilityAction.NAV_DOWN -> {
                navigateCaretVertical(forward = true, extendSelection = shift)
            }
            KeyShortcutMapper.AccessibilityAction.INSERT_TEXT -> {
                val ch = when {
                    KeyShortcutMapper.isPrintableCodePoint(ev.unicodeCp) ->
                        runCatching { String(Character.toChars(ev.unicodeCp)) }.getOrNull()
                    ev.keyCode == KeyShortcutMapper.HidKey.SPACE -> " "
                    else -> null
                }
                if (!ch.isNullOrEmpty()) {
                    insertTextAtCaret(ch)
                }
            }
        }
    }

    fun releaseAll() {
        inputEpoch.incrementAndGet()
        if (adbPointerDown) {
            adbPointerDown = false
            AdbInputBridge.dispatchPointerEvent("CANCEL", dragLastDispatchedX, dragLastDispatchedY) {}
        }
        cancelActiveMultiFingerGesture()
        navBarGestureController.reset()
        cancelActiveScrollGesture()
        cancelActivePointerStroke(emitUp = true)
        clipboardRestoreRunnable?.let { mainHandler.removeCallbacks(it) }
        clipboardRestoreRunnable = null
        verifySetTextRunnable?.let { mainHandler.removeCallbacks(it) }
        verifySetTextRunnable = null
        savedClipboardBeforeFallback = null
        unverifiedBatch = null
        altTabCycleActive = false
        lastFocusedNodeSig = null
        clearOptimisticEditState(resetFallbackState = true)
        undoHistory.clear()
    }

    private fun dispatchStroke(path: Path, durationMs: Long) {
        runCatching {
            val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceAtLeast(1L))
            val gesture = GestureDescription.Builder().addStroke(stroke).build()
            dispatchGesture(gesture, null, null)
        }
    }

    private fun supportsAction(node: AccessibilityNodeInfo, actionId: Int): Boolean =
        runCatching { node.actionList.any { it.id == actionId } }.getOrDefault(false)

    private fun nodeSignature(node: AccessibilityNodeInfo): String {
        val id = node.viewIdResourceName
        if (!id.isNullOrEmpty()) {
            return "${node.className ?: ""}@$id"
        }
        val rect = Rect()
        runCatching { node.getBoundsInScreen(rect) }
        return "${node.className ?: ""}@${rect.left},${rect.top}"
    }

    private fun nodeTargetKey(node: AccessibilityNodeInfo): String =
        "${node.windowId}|${node.packageName ?: ""}|${nodeSignature(node)}"

    private fun toDescriptor(node: AccessibilityNodeInfo): InputTargetSelector.NodeDescriptor {
        val supportsImeEnter = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            supportsAction(node, AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
        val hint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) node.hintText?.toString() else null
        return InputTargetSelector.NodeDescriptor(
            isEnabled = node.isEnabled,
            isEditable = node.isEditable,
            isFocused = node.isFocused,
            isFocusable = node.isFocusable,
            isAccessibilityFocused = node.isAccessibilityFocused,
            isVisibleToUser = node.isVisibleToUser,
            supportsSetText = supportsAction(node, AccessibilityNodeInfo.ACTION_SET_TEXT),
            supportsPaste = supportsAction(node, AccessibilityNodeInfo.ACTION_PASTE),
            supportsImeEnter = supportsImeEnter,
            inputType = node.inputType,
            className = node.className?.toString(),
            packageName = node.packageName?.toString(),
            viewIdResourceName = node.viewIdResourceName,
            hintText = hint
        )
    }

    private fun isTextInputCandidate(node: AccessibilityNodeInfo): Boolean =
        InputTargetSelector.isTextInputCandidate(toDescriptor(node))

    private fun findBestDescendantInput(
        root: AccessibilityNodeInfo,
        requireFocused: Boolean
    ): AccessibilityNodeInfo? {
        val queue = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
        queue.addLast(Pair(root, 0))
        var visited = 0
        var bestNode: AccessibilityNodeInfo? = null
        var bestScore = -1

        while (queue.isNotEmpty() && visited < InputTargetSelector.MAX_TRAVERSE_NODES) {
            val (node, depth) = queue.removeFirst()
            visited++

            val score = InputTargetSelector.scoreCandidate(toDescriptor(node), requireFocused)
            if (score > bestScore) {
                bestScore = score
                bestNode = node
            }

            if (depth >= InputTargetSelector.MAX_TRAVERSE_DEPTH) continue
            val count = node.childCount
            for (i in 0 until count) {
                val child = node.getChild(i) ?: continue
                queue.addLast(Pair(child, depth + 1))
            }
        }
        return bestNode
    }

    private fun resolveInputFromFocus(
        focus: AccessibilityNodeInfo?,
        allowUnfocusedFallback: Boolean
    ): AccessibilityNodeInfo? {
        if (focus == null) return null
        runCatching { focus.refresh() }
        val desc = toDescriptor(focus)
        if (InputTargetSelector.isDirectEditable(desc)) return focus

        // Prefer an inner focused editable field (e.g., Compose EditText at depth 47 or WebView <input>)
        // over an outer focus container such as AndroidComposeView or WebView.
        findBestDescendantInput(focus, requireFocused = true)?.let { return it }

        if (allowUnfocusedFallback) {
            if (InputTargetSelector.isTextInputCandidate(desc)) return focus
            return findBestDescendantInput(focus, requireFocused = false)
        }
        return null
    }

    private fun findFocusedInput(): AccessibilityNodeInfo? {
        val primaryRoot = runCatching { rootInActiveWindow }.getOrNull()
        val primaryFocus = runCatching { primaryRoot?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) }.getOrNull()
        resolveInputFromFocus(primaryFocus, allowUnfocusedFallback = false)?.let { return it }

        val rawWindows = runCatching { windows }.getOrNull()
        val prioritizedWindows = if (rawWindows != null) {
            val descriptors = rawWindows.mapIndexed { idx, w ->
                InputTargetSelector.WindowDescriptor(
                    index = idx,
                    windowId = w.id,
                    type = w.type,
                    isFocused = w.isFocused,
                    isActive = w.isActive
                )
            }
            InputTargetSelector.prioritizeWindows(
                windows = descriptors,
                accessibilityOverlayType = AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY,
                inputMethodType = AccessibilityWindowInfo.TYPE_INPUT_METHOD
            ).map { rawWindows[it.index] }
        } else {
            emptyList()
        }

        for (w in prioritizedWindows) {
            val wRoot = runCatching { w.root }.getOrNull() ?: continue
            val focus = runCatching { wRoot.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) }.getOrNull()
            resolveInputFromFocus(focus, allowUnfocusedFallback = false)?.let { return it }
            findBestDescendantInput(wRoot, requireFocused = true)?.let { return it }
        }

        if (primaryRoot != null) {
            findBestDescendantInput(primaryRoot, requireFocused = true)?.let { return it }
        }

        resolveInputFromFocus(primaryFocus, allowUnfocusedFallback = true)?.let { return it }

        for (w in prioritizedWindows) {
            val wRoot = runCatching { w.root }.getOrNull() ?: continue
            val focus = runCatching { wRoot.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) }.getOrNull()
            resolveInputFromFocus(focus, allowUnfocusedFallback = true)?.let { return it }
        }

        val a11yFocus = runCatching { primaryRoot?.findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY) }.getOrNull()
        if (a11yFocus != null && isTextInputCandidate(a11yFocus)) {
            return a11yFocus
        }

        AdbInputBridge.refreshAvailabilityAsync(force = false)
        return null
    }

    private fun findBestActionTarget(): AccessibilityNodeInfo? {
        findFocusedInput()?.let { return it }
        runCatching { rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY) }
            .getOrNull()
            ?.let { return it }
        return runCatching { rootInActiveWindow }.getOrNull()
    }

    private fun detectNodePlaceholder(node: AccessibilityNodeInfo): String? {
        val hint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) node.hintText?.toString() else null
        val isHint = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && node.isShowingHintText
        return TextEditHelper.detectPlaceholderText(
            rawText = node.text?.toString(),
            hintText = hint,
            isShowingHint = isHint,
            selStart = node.textSelectionStart,
            selEnd = node.textSelectionEnd,
            session = editSession,
            windowId = node.windowId,
            viewIdResourceName = node.viewIdResourceName,
            nodeSignature = nodeSignature(node),
            isEditable = node.isEditable,
            isFocused = node.isFocused,
            supportsSetSelection = supportsAction(node, AccessibilityNodeInfo.ACTION_SET_SELECTION)
        )
    }

    private fun seedPlaceholderSessionIfEmpty(node: AccessibilityNodeInfo) {
        val placeholder = detectNodePlaceholder(node) ?: return
        editSession = TextEditHelper.EditSessionState(
            windowId = node.windowId,
            viewIdResourceName = node.viewIdResourceName,
            preText = "",
            committedText = "",
            caretPos = 0,
            updatedAtMs = SystemClock.elapsedRealtime(),
            nodeSignature = nodeSignature(node),
            placeholderText = placeholder
        )
    }

    private fun getEditableText(node: AccessibilityNodeInfo): String {
        val hint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) node.hintText?.toString() else null
        val isHint = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && node.isShowingHintText
        return TextEditHelper.extractEffectiveEditableText(
            rawText = node.text?.toString(),
            hintText = hint,
            isShowingHint = isHint,
            selStart = node.textSelectionStart,
            selEnd = node.textSelectionEnd,
            session = editSession,
            windowId = node.windowId,
            viewIdResourceName = node.viewIdResourceName,
            nodeSignature = nodeSignature(node),
            isEditable = node.isEditable,
            isFocused = node.isFocused,
            supportsSetSelection = supportsAction(node, AccessibilityNodeInfo.ACTION_SET_SELECTION)
        )
    }

    private fun resolveLiveTextAndSelection(node: AccessibilityNodeInfo): Triple<String, Int, Int> {
        val rawStr = node.text?.toString().orEmpty()
        val liveText = getEditableText(node)
        val hintWasStripped = liveText.isEmpty() && rawStr.isNotEmpty()
        val liveStart = if (hintWasStripped) 0 else node.textSelectionStart
        val liveEnd = if (hintWasStripped) 0 else node.textSelectionEnd
        val now = SystemClock.elapsedRealtime()
        val sig = nodeSignature(node)
        val isBrowser = TextEditHelper.isBrowserLikeInput(
            packageName = node.packageName?.toString(),
            viewIdResourceName = node.viewIdResourceName
        )
        val resolved = TextEditHelper.resolveEffectiveEditState(
            liveText = liveText,
            liveStart = liveStart,
            liveEnd = liveEnd,
            windowId = node.windowId,
            viewIdResourceName = node.viewIdResourceName,
            session = editSession,
            nowMs = now,
            isBrowserInput = isBrowser,
            nodeSignature = sig
        )
        val curSession = editSession
        if (curSession != null &&
            curSession.windowId == node.windowId &&
            resolved.first == liveText &&
            resolved.second == liveStart &&
            resolved.third == liveEnd &&
            liveText != curSession.committedText &&
            liveText != curSession.preText
        ) {
            clearOptimisticEditState()
        }
        return resolved
    }

    private fun applySetTextAndSelection(
        node: AccessibilityNodeInfo,
        currentText: String,
        newText: String,
        selStart: Int,
        selEnd: Int
    ): SetTextOutcome {
        if (currentText != newText) {
            val textArgs = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, newText)
            }
            if (!runCatching { node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, textArgs) }.getOrDefault(false)) {
                return SetTextOutcome(performed = false, refreshed = false, refreshedText = null)
            }
        }
        val refreshed = runCatching { node.refresh() }.getOrDefault(false)
        val refreshedText = if (refreshed) getEditableText(node) else null
        val skipSel = TextEditHelper.shouldSkipPostSetSelection(
            refreshedText = refreshedText,
            intendedText = newText,
            intendedSelStart = selStart,
            intendedSelEnd = selEnd,
            refreshedSelStart = node.textSelectionStart,
            refreshedSelEnd = node.textSelectionEnd
        )
        if (!skipSel) {
            val selArgs = Bundle().apply {
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, selStart)
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, selEnd)
            }
            runCatching { node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, selArgs) }
        }
        return SetTextOutcome(performed = true, refreshed = refreshed, refreshedText = refreshedText)
    }

    private fun recordEditSession(
        node: AccessibilityNodeInfo,
        preText: String,
        committedText: String,
        caretPos: Int,
        placeholderText: String? = null
    ) {
        val sig = nodeSignature(node)
        val preservedPlaceholder = placeholderText ?: editSession
            ?.takeIf { it.windowId == node.windowId && it.nodeSignature == sig }
            ?.placeholderText
        editSession = TextEditHelper.EditSessionState(
            windowId = node.windowId,
            viewIdResourceName = node.viewIdResourceName,
            preText = preText,
            committedText = committedText,
            caretPos = caretPos,
            updatedAtMs = SystemClock.elapsedRealtime(),
            nodeSignature = sig,
            placeholderText = preservedPlaceholder
        )
    }

    private fun insertTextAtCaret(text: String) {
        if (text.isEmpty()) return
        val node = findFocusedInput()
        if (node == null) {
            val rootPkg = runCatching { rootInActiveWindow?.packageName }.getOrNull()
            Log.w(TAG, "insertTextAtCaret dropped len=${text.length}: no focused input node found (pkg=$rootPkg)")
            return
        }

        val detectedPlaceholder = detectNodePlaceholder(node)
        val targetKey = nodeTargetKey(node)
        val supportsSetText = supportsAction(node, AccessibilityNodeInfo.ACTION_SET_TEXT)
        val supportsPaste = supportsAction(node, AccessibilityNodeInfo.ACTION_PASTE)
        val hasInputHint = node.inputType != InputType.TYPE_NULL ||
            InputTargetSelector.isLikelyInputClassName(node.className?.toString())
        val strategy = TextEditHelper.chooseTextInjectionStrategy(
            isEditable = node.isEditable,
            supportsSetText = supportsSetText,
            supportsPaste = supportsPaste,
            isFocused = node.isFocused,
            setTextKnownIgnored = setTextIgnoredTargets.contains(targetKey),
            hasInputHint = hasInputHint
        )

        if (strategy == TextEditHelper.TextInjectionStrategy.SET_TEXT) {
            val (existing, rawStart, rawEnd) = resolveLiveTextAndSelection(node)
            val edit = TextEditHelper.insertAtSelection(existing, rawStart, rawEnd, text)
            val outcome = applySetTextAndSelection(node, existing, edit.newText, edit.cursorStart, edit.cursorEnd)

            if (outcome.performed) {
                undoHistory.push(
                    TextEditHelper.UndoSnapshot(
                        windowId = node.windowId,
                        previousText = existing,
                        selStart = rawStart,
                        selEnd = rawEnd
                    )
                )
                recordEditSession(node, existing, edit.newText, edit.cursorEnd, detectedPlaceholder)

                if (TextEditHelper.shouldVerifySetTextAsync(
                        performReturned = true,
                        refreshed = outcome.refreshed,
                        refreshedText = outcome.refreshedText,
                        preText = existing,
                        intendedText = edit.newText,
                        supportsPaste = supportsPaste
                    )
                ) {
                    scheduleSilentSetTextVerification(targetKey, node.windowId, existing, text)
                } else {
                    verifySetTextRunnable?.let { mainHandler.removeCallbacks(it) }
                    verifySetTextRunnable = null
                    unverifiedBatch = null
                }
                return
            }

            setTextIgnoredTargets.add(targetKey)
            Log.w(
                TAG,
                "ACTION_SET_TEXT rejected by pkg=${node.packageName} cls=${node.className}; falling back to paste"
            )
        }

        clearOptimisticEditState()
        if (strategy != TextEditHelper.TextInjectionStrategy.NONE) {
            pasteTextFallback(node, text)
        }
    }

    private fun scheduleSilentSetTextVerification(
        targetKey: String,
        windowId: Int,
        preText: String,
        insertedText: String
    ) {
        val epoch = inputEpoch.get()
        val prev = unverifiedBatch
        val batch = if (prev != null &&
            prev.epoch == epoch &&
            prev.targetKey == targetKey &&
            prev.windowId == windowId
        ) {
            prev.copy(bufferedText = prev.bufferedText + insertedText)
        } else {
            UnverifiedSetTextBatch(
                targetKey = targetKey,
                windowId = windowId,
                baseText = preText,
                bufferedText = insertedText,
                epoch = epoch
            )
        }
        unverifiedBatch = batch
        verifySetTextRunnable?.let { mainHandler.removeCallbacks(it) }

        val check = Runnable {
            verifySetTextRunnable = null
            val activeBatch = unverifiedBatch ?: return@Runnable
            unverifiedBatch = null
            if (activeBatch.epoch != inputEpoch.get()) return@Runnable
            val currentNode = findFocusedInput() ?: return@Runnable
            if (currentNode.windowId != activeBatch.windowId ||
                nodeTargetKey(currentNode) != activeBatch.targetKey
            ) {
                return@Runnable
            }
            runCatching { currentNode.refresh() }
            val liveAfter = getEditableText(currentNode)
            if (liveAfter == activeBatch.baseText) {
                Log.w(
                    TAG,
                    "ACTION_SET_TEXT silently ignored by pkg=${currentNode.packageName} cls=${currentNode.className}; " +
                        "pasting buffered len=${activeBatch.bufferedText.length}"
                )
                setTextIgnoredTargets.add(activeBatch.targetKey)
                clearOptimisticEditState()
                pasteTextFallback(currentNode, activeBatch.bufferedText)
            }
        }
        verifySetTextRunnable = check
        mainHandler.postDelayed(check, 75L)
    }

    private fun captureClipboardForTemporaryAction(cb: ClipboardManager) {
        clipboardRestoreRunnable?.let { mainHandler.removeCallbacks(it) }
        clipboardRestoreRunnable = null
        NethrLinkService.suppressLocalClipboardSync(1200L)
        if (savedClipboardBeforeFallback == null) {
            val cur = runCatching { cb.primaryClip }.getOrNull()
            if (cur != null && cur.description?.label?.toString() != "NethrLinkInput") {
                savedClipboardBeforeFallback = cur
            }
        }
    }

    private fun scheduleClipboardRestore(cb: ClipboardManager) {
        val clipToRestore = savedClipboardBeforeFallback ?: return
        clipboardRestoreRunnable?.let { mainHandler.removeCallbacks(it) }
        val r = Runnable {
            clipboardRestoreRunnable = null
            savedClipboardBeforeFallback = null
            runCatching {
                NethrLinkService.suppressLocalClipboardSync(1200L)
                cb.setPrimaryClip(clipToRestore)
            }
        }
        clipboardRestoreRunnable = r
        mainHandler.postDelayed(r, 260L)
    }

    private fun performPasteWithAncestors(node: AccessibilityNodeInfo): Boolean {
        if (!node.isFocused) {
            runCatching { node.performAction(AccessibilityNodeInfo.ACTION_FOCUS) }
        }
        if (runCatching { node.performAction(AccessibilityNodeInfo.ACTION_PASTE) }.getOrDefault(false)) {
            return true
        }
        var current: AccessibilityNodeInfo? = runCatching { node.parent }.getOrNull()
        var hops = 0
        while (current != null && hops < 3) {
            if (current.isEnabled && supportsAction(current, AccessibilityNodeInfo.ACTION_PASTE)) {
                if (runCatching { current.performAction(AccessibilityNodeInfo.ACTION_PASTE) }.getOrDefault(false)) {
                    return true
                }
            }
            current = runCatching { current.parent }.getOrNull()
            hops++
        }
        return false
    }

    private fun pasteTextFallback(node: AccessibilityNodeInfo, text: String): Boolean {
        val cb = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
        captureClipboardForTemporaryAction(cb)

        val clip = ClipData.newPlainText("NethrLinkInput", text).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                description.extras = PersistableBundle().apply {
                    putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                }
            }
        }
        val clipSet = runCatching { cb.setPrimaryClip(clip) }.isSuccess
        if (!clipSet) {
            Log.w(TAG, "pasteTextFallback failed to set clipboard for pkg=${node.packageName}")
            scheduleClipboardRestore(cb)
            return false
        }

        if (detectNodePlaceholder(node) != null &&
            supportsAction(node, AccessibilityNodeInfo.ACTION_SET_SELECTION)
        ) {
            val rawLen = node.text?.length ?: 0
            if (rawLen > 0) {
                val selArgs = Bundle().apply {
                    putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, 0)
                    putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, rawLen)
                }
                runCatching { node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, selArgs) }
            }
        }

        val pasted = performPasteWithAncestors(node)
        if (!pasted) {
            Log.w(
                TAG,
                "ACTION_PASTE fallback failed on pkg=${node.packageName} cls=${node.className} " +
                    "editable=${node.isEditable} focused=${node.isFocused}"
            )
        }
        scheduleClipboardRestore(cb)
        return pasted
    }

    private fun cutSelectionRangeFallback(
        node: AccessibilityNodeInfo,
        selStart: Int,
        selEnd: Int
    ): Boolean {
        if (selEnd <= selStart) return false
        if (!supportsAction(node, AccessibilityNodeInfo.ACTION_SET_SELECTION) ||
            !supportsAction(node, AccessibilityNodeInfo.ACTION_CUT)
        ) {
            return false
        }
        val selArgs = Bundle().apply {
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, selStart)
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, selEnd)
        }
        if (!runCatching { node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, selArgs) }.getOrDefault(false)) {
            return false
        }
        val refreshed = runCatching { node.refresh() }.getOrDefault(false)
        if (refreshed && node.textSelectionStart == node.textSelectionEnd) {
            return false
        }
        val cb = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        if (cb != null) captureClipboardForTemporaryAction(cb)
        val cutOk = runCatching { node.performAction(AccessibilityNodeInfo.ACTION_CUT) }.getOrDefault(false)
        if (cb != null) scheduleClipboardRestore(cb)
        return cutOk
    }

    private fun applyDeleteOrCutFallback(
        node: AccessibilityNodeInfo,
        existing: String,
        rawStart: Int,
        rawEnd: Int,
        edit: TextEditHelper.EditResult,
        cutStart: Int,
        cutEnd: Int
    ) {
        val targetKey = nodeTargetKey(node)
        if (!setTextIgnoredTargets.contains(targetKey)) {
            val outcome = applySetTextAndSelection(node, existing, edit.newText, edit.cursorStart, edit.cursorEnd)
            if (outcome.performed) {
                undoHistory.push(
                    TextEditHelper.UndoSnapshot(
                        windowId = node.windowId,
                        previousText = existing,
                        selStart = rawStart,
                        selEnd = rawEnd
                    )
                )
                recordEditSession(node, existing, edit.newText, edit.cursorEnd)
                return
            }
            setTextIgnoredTargets.add(targetKey)
        }

        clearOptimisticEditState()
        cutSelectionRangeFallback(node, cutStart, cutEnd)
    }

    private fun backspaceFocusedNode() {
        val node = findFocusedInput() ?: return
        val (existing, rawStart, rawEnd) = resolveLiveTextAndSelection(node)
        val edit = TextEditHelper.backspaceAtSelection(existing, rawStart, rawEnd)
        if (!edit.changed) return

        val (normStart, normEnd) = TextEditHelper.normalizeSelection(existing.length, rawStart, rawEnd)
        val cutStart = if (normStart != normEnd) normStart else edit.cursorStart
        applyDeleteOrCutFallback(node, existing, rawStart, rawEnd, edit, cutStart, normEnd)
    }

    private fun deleteForwardFocusedNode() {
        val node = findFocusedInput() ?: return
        val (existing, rawStart, rawEnd) = resolveLiveTextAndSelection(node)
        val edit = TextEditHelper.deleteForwardAtSelection(existing, rawStart, rawEnd)
        if (!edit.changed) return

        val (normStart, normEnd) = TextEditHelper.normalizeSelection(existing.length, rawStart, rawEnd)
        val cutEnd = if (normStart != normEnd) {
            normEnd
        } else {
            val step = if (normEnd + 1 < existing.length &&
                Character.isSurrogatePair(existing[normEnd], existing[normEnd + 1])
            ) {
                2
            } else {
                1
            }
            (normEnd + step).coerceAtMost(existing.length)
        }
        applyDeleteOrCutFallback(node, existing, rawStart, rawEnd, edit, normStart, cutEnd)
    }

    private fun selectAllFocusedNode() {
        val node = findFocusedInput() ?: return
        clearOptimisticEditState()
        val len = getEditableText(node).length
        val args = Bundle().apply {
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, 0)
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, len)
        }
        node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, args)
    }

    private fun copyFocusedNode() {
        val node = findBestActionTarget() ?: return
        val fallbackSelected = TextEditHelper.extractSelectedText(
            getEditableText(node),
            node.textSelectionStart,
            node.textSelectionEnd
        )
        if (node.performAction(AccessibilityNodeInfo.ACTION_COPY)) {
            scheduleClipboardSyncToDesktop(fallbackSelected)
        }
    }

    private fun cutFocusedNode() {
        val node = findFocusedInput() ?: return
        clearOptimisticEditState()
        val existing = getEditableText(node)
        val fallbackSelected = TextEditHelper.extractSelectedText(
            existing,
            node.textSelectionStart,
            node.textSelectionEnd
        )
        undoHistory.push(
            TextEditHelper.UndoSnapshot(
                windowId = node.windowId,
                previousText = existing,
                selStart = node.textSelectionStart,
                selEnd = node.textSelectionEnd
            )
        )
        if (node.performAction(AccessibilityNodeInfo.ACTION_CUT)) {
            scheduleClipboardSyncToDesktop(fallbackSelected)
        }
    }

    private fun pasteFocusedNode() {
        val node = findFocusedInput() ?: return
        clearOptimisticEditState()
        val existing = getEditableText(node)
        undoHistory.push(
            TextEditHelper.UndoSnapshot(
                windowId = node.windowId,
                previousText = existing,
                selStart = node.textSelectionStart,
                selEnd = node.textSelectionEnd
            )
        )
        node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
    }

    private fun undoFocusedNode() {
        val node = findFocusedInput() ?: return
        clearOptimisticEditState()
        val snap = undoHistory.popForWindow(node.windowId) ?: return
        val (s, e) = TextEditHelper.normalizeSelection(snap.previousText.length, snap.selStart, snap.selEnd)
        applySetTextAndSelection(node, getEditableText(node), snap.previousText, s, e)
    }

    private fun scheduleClipboardSyncToDesktop(fallbackSelected: String = "") {
        mainHandler.postDelayed({
            runCatching {
                val cb = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                val clipText = cb?.primaryClip?.takeIf { it.itemCount > 0 }
                    ?.getItemAt(0)
                    ?.coerceToText(this)
                    ?.toString()
                    .orEmpty()
                val textToSync = clipText.ifEmpty { fallbackSelected }
                if (textToSync.isNotEmpty()) {
                    NethrLinkService.syncClipboardToDesktop(textToSync)
                }
            }
        }, 60L)
    }

    private fun performEnterOnFocusedNode(shift: Boolean = false) {
        val node = findFocusedInput() ?: return
        clearOptimisticEditState()
        val supportsImeEnter = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            supportsAction(node, AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
        val resolution = TextEditHelper.resolveEnterAction(
            shift = shift,
            isMultiLine = node.isMultiLine,
            supportsImeEnter = supportsImeEnter
        )
        if (resolution == TextEditHelper.EnterResolution.INSERT_NEWLINE) {
            insertTextAtCaret("\n")
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val imeActionId = AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id
            if (runCatching { node.performAction(imeActionId) }.getOrDefault(false)) {
                return
            }
            var ancestor: AccessibilityNodeInfo? = runCatching { node.parent }.getOrNull()
            var hops = 0
            while (ancestor != null && hops < 2) {
                if (ancestor.isEnabled && supportsAction(ancestor, imeActionId)) {
                    if (runCatching { ancestor.performAction(imeActionId) }.getOrDefault(false)) {
                        return
                    }
                }
                ancestor = runCatching { ancestor.parent }.getOrNull()
                hops++
            }
        }
        if (node.isMultiLine) {
            insertTextAtCaret("\n")
        }
    }

    private fun handleTabFocusedNode(reverse: Boolean) {
        clearOptimisticEditState()
        val node = findFocusedInput()
        if (node != null && node.isMultiLine && !reverse) {
            insertTextAtCaret("\t")
            return
        }
        val root = runCatching { rootInActiveWindow }.getOrNull() ?: return
        val focusables = mutableListOf<AccessibilityNodeInfo>()
        collectFocusableNodes(root, focusables)
        if (focusables.isEmpty()) return
        val currentIdx = focusables.indexOfFirst { it.isFocused }
        val nextIdx = if (currentIdx < 0) {
            0
        } else if (reverse) {
            (currentIdx - 1 + focusables.size) % focusables.size
        } else {
            (currentIdx + 1) % focusables.size
        }
        focusables[nextIdx].performAction(AccessibilityNodeInfo.ACTION_FOCUS)
    }

    private fun collectFocusableNodes(root: AccessibilityNodeInfo, out: MutableList<AccessibilityNodeInfo>) {
        val queue = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
        queue.addLast(Pair(root, 0))
        var visited = 0
        while (queue.isNotEmpty() && visited < InputTargetSelector.MAX_TRAVERSE_NODES) {
            val (node, depth) = queue.removeFirst()
            visited++
            if (!node.isVisibleToUser) continue
            if (node.isFocusable && isTextInputCandidate(node)) {
                out.add(node)
            }
            if (depth >= InputTargetSelector.MAX_TRAVERSE_DEPTH) continue
            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                queue.addLast(Pair(child, depth + 1))
            }
        }
    }

    private fun navigateCaretHorizontal(
        action: KeyShortcutMapper.AccessibilityAction,
        shift: Boolean,
        ctrl: Boolean
    ) {
        val node = findFocusedInput() ?: return
        clearOptimisticEditState()
        val text = getEditableText(node)
        val (newStart, newEnd) = TextEditHelper.computeCaretNavigation(
            text = text,
            rawStart = node.textSelectionStart,
            rawEnd = node.textSelectionEnd,
            action = action,
            shift = shift,
            ctrl = ctrl
        )
        val args = Bundle().apply {
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, newStart)
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, newEnd)
        }
        node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, args)
    }

    private fun navigateCaretVertical(forward: Boolean, extendSelection: Boolean) {
        val node = findFocusedInput() ?: return
        clearOptimisticEditState()
        val args = Bundle().apply {
            putInt(
                AccessibilityNodeInfo.ACTION_ARGUMENT_MOVEMENT_GRANULARITY_INT,
                AccessibilityNodeInfo.MOVEMENT_GRANULARITY_LINE
            )
            putBoolean(AccessibilityNodeInfo.ACTION_ARGUMENT_EXTEND_SELECTION_BOOLEAN, extendSelection)
        }
        val act = if (forward) {
            AccessibilityNodeInfo.ACTION_NEXT_AT_MOVEMENT_GRANULARITY
        } else {
            AccessibilityNodeInfo.ACTION_PREVIOUS_AT_MOVEMENT_GRANULARITY
        }
        node.performAction(act, args)
    }

    private fun advanceRecentsSelection(reverse: Boolean) {
        val root = runCatching { rootInActiveWindow }.getOrNull()
        val scrollable = root?.let { findFirstScrollable(it) }
        if (scrollable != null) {
            val act = if (reverse) {
                AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            } else {
                AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
            }
            if (scrollable.performAction(act)) return
        }
        runCatching { performGlobalAction(GLOBAL_ACTION_RECENTS) }
    }

    private fun findFirstScrollable(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val queue = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
        queue.addLast(Pair(root, 0))
        var visited = 0
        while (queue.isNotEmpty() && visited < InputTargetSelector.MAX_TRAVERSE_NODES) {
            val (node, depth) = queue.removeFirst()
            visited++
            if (node.isScrollable && node.isVisibleToUser) return node
            if (depth >= InputTargetSelector.MAX_TRAVERSE_DEPTH) continue
            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                queue.addLast(Pair(child, depth + 1))
            }
        }
        return null
    }
}
