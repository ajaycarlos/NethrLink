package com.nethrlink.app.accessibility

import kotlin.math.abs

/**
 * Resolves vertical trackpad / mouse-wheel gestures on non-scrollable system surfaces
 * (Home workspace -> Notification Shade / All-Apps drawer, and SystemUI Notification Shade /
 * Quick Settings stage 1 <-> stage 2 <-> collapse) into discrete system actions or touch swipes.
 */
object SystemVerticalSwipeHelper {

    enum class SurfaceContext {
        OTHER,
        SYSTEM_SHADE,
        HOME_WORKSPACE
    }

    enum class ActionType {
        NONE,
        CONSUMED_NOOP,
        OPEN_NOTIFICATIONS,
        EXPAND_QUICK_SETTINGS,
        COLLAPSE_SHADE,
        OPEN_ALL_APPS
    }

    data class SwipeSpec(
        val startX: Float,
        val startY: Float,
        val endX: Float,
        val endY: Float,
        val durationMs: Long
    )

    data class Decision(
        val action: ActionType,
        val swipe: SwipeSpec? = null
    )

    private val KNOWN_LAUNCHER_PACKAGES = setOf(
        "com.sec.android.app.launcher",
        "com.google.android.apps.nexuslauncher",
        "com.android.launcher3",
        "com.android.launcher",
        "com.miui.home",
        "com.oppo.launcher",
        "com.oneplus.launcher",
        "com.huawei.android.launcher"
    )

    private val NON_HOME_LAUNCHER_VIEW_MARKERS = listOf(
        "apps_screen",
        "applist_container",
        "applist_fast_recycler_view",
        "apps_view",
        "all_apps",
        "recentcontainer",
        "tasklistcontainer",
        "taskview",
        "clear_all",
        "clearallcontainer"
    )

    fun isLauncherPackage(packageName: String?, defaultLauncherPackage: String?): Boolean {
        if (packageName.isNullOrBlank()) return false
        return packageName == defaultLauncherPackage || KNOWN_LAUNCHER_PACKAGES.contains(packageName)
    }

    fun isNonHomeLauncherViewId(viewIdResourceName: String?): Boolean {
        if (viewIdResourceName.isNullOrBlank()) return false
        val lower = viewIdResourceName.lowercase()
        return NON_HOME_LAUNCHER_VIEW_MARKERS.any { lower.contains(it) }
    }

    fun classifySurface(
        activeRootPackage: String?,
        activeWindowTitle: String?,
        isSystemShadeWindowVisible: Boolean,
        defaultLauncherPackage: String?,
        hasNonHomeLauncherSurface: Boolean,
        hasVerticalScrollableAtCursor: Boolean
    ): SurfaceContext {
        if (isSystemShadeWindowVisible || activeRootPackage == "com.android.systemui") {
            return SurfaceContext.SYSTEM_SHADE
        }
        if (isLauncherPackage(activeRootPackage, defaultLauncherPackage) &&
            !hasNonHomeLauncherSurface &&
            !hasVerticalScrollableAtCursor
        ) {
            val titleLower = activeWindowTitle?.lowercase().orEmpty()
            if (!titleLower.contains("recent") && !titleLower.contains("overview")) {
                return SurfaceContext.HOME_WORKSPACE
            }
        }
        return SurfaceContext.OTHER
    }

    fun computeSystemSwipe(
        action: ActionType,
        anchorX: Float,
        screenWidth: Int,
        screenHeight: Int
    ): SwipeSpec? {
        if (screenWidth <= 20 || screenHeight <= 20) return null
        val sw = screenWidth.toFloat()
        val sh = screenHeight.toFloat()
        val safeAnchorX = if (anchorX.isFinite()) anchorX else sw * 0.5f
        val shadeX = safeAnchorX.coerceIn(sw * 0.30f, sw * 0.70f)
        val homeX = sw * 0.50f
        return when (action) {
            ActionType.EXPAND_QUICK_SETTINGS -> SwipeSpec(
                startX = shadeX,
                startY = sh * 0.14f,
                endX = shadeX,
                endY = sh * 0.72f,
                durationMs = 150L
            )
            ActionType.COLLAPSE_SHADE -> SwipeSpec(
                startX = shadeX,
                startY = sh * 0.80f,
                endX = shadeX,
                endY = sh * 0.20f,
                durationMs = 150L
            )
            ActionType.OPEN_ALL_APPS -> SwipeSpec(
                startX = homeX,
                startY = sh * 0.72f,
                endX = homeX,
                endY = sh * 0.22f,
                durationMs = 150L
            )
            else -> null
        }
    }

    /**
     * Coalesces continuous trackpad scroll bursts into single discrete system transitions
     * (e.g., Home -> Shade stage 1, Shade stage 1 -> Quick Settings stage 2, stage 2 -> stage 1 -> Home)
     * while clearing burst locks immediately on finger lift (>= [BURST_GAP_MS]) or direction reversal.
     */
    class BurstController(
        private val triggerThresholdUnits: Int = 40,
        private val burstGapMs: Long = 220L,
        private val postTriggerCooldownMs: Long = 320L
    ) {
        private var accumDeltaY = 0
        private var lastInputMs = 0L
        private var lastTriggeredDir = 0
        private var lastTriggerMs = 0L

        fun evaluate(
            surface: SurfaceContext,
            deltaY: Int,
            anchorX: Float,
            screenWidth: Int,
            screenHeight: Int,
            nowMs: Long,
            gestureInFlight: Boolean
        ): Decision {
            if (surface == SurfaceContext.OTHER) {
                resetBurstOnly()
                return Decision(ActionType.NONE)
            }
            if (deltaY == 0) {
                return Decision(ActionType.CONSUMED_NOOP)
            }

            val dir = if (deltaY > 0) 1 else -1
            val reversed = lastTriggeredDir != 0 && dir != lastTriggeredDir
            if (reversed) {
                accumDeltaY = 0
                lastTriggeredDir = 0
            }

            val gapFromInput = if (lastInputMs > 0L && nowMs >= lastInputMs) nowMs - lastInputMs else Long.MAX_VALUE
            val gapFromTrigger = if (lastTriggerMs > 0L && nowMs >= lastTriggerMs) nowMs - lastTriggerMs else Long.MAX_VALUE

            if (gapFromInput >= burstGapMs) {
                accumDeltaY = 0
                lastTriggeredDir = 0
            }
            lastInputMs = nowMs

            if (gestureInFlight) {
                return Decision(ActionType.CONSUMED_NOOP)
            }

            // Suppress follow-up packets from the same continuous swipe burst or animation settle window.
            if (lastTriggeredDir == dir && (gapFromInput < burstGapMs || gapFromTrigger < postTriggerCooldownMs)) {
                return Decision(ActionType.CONSUMED_NOOP)
            }

            if ((deltaY > 0 && accumDeltaY < 0) || (deltaY < 0 && accumDeltaY > 0)) {
                accumDeltaY = 0
            }
            accumDeltaY += deltaY
            if (abs(accumDeltaY) < triggerThresholdUnits) {
                return Decision(ActionType.CONSUMED_NOOP)
            }

            val action = when (surface) {
                SurfaceContext.HOME_WORKSPACE ->
                    if (dir > 0) ActionType.OPEN_NOTIFICATIONS else ActionType.OPEN_ALL_APPS
                SurfaceContext.SYSTEM_SHADE ->
                    if (dir > 0) ActionType.EXPAND_QUICK_SETTINGS else ActionType.COLLAPSE_SHADE
                SurfaceContext.OTHER -> ActionType.NONE
            }
            accumDeltaY = 0
            lastTriggeredDir = dir
            lastTriggerMs = nowMs

            return Decision(
                action = action,
                swipe = computeSystemSwipe(action, anchorX, screenWidth, screenHeight)
            )
        }

        private fun resetBurstOnly() {
            accumDeltaY = 0
            lastInputMs = 0L
        }

        fun reset() {
            accumDeltaY = 0
            lastInputMs = 0L
            lastTriggeredDir = 0
            lastTriggerMs = 0L
        }
    }
}
