package com.nethrlink.app.accessibility

import kotlin.math.abs

/**
 * Resolves two-finger trackpad swipe-up gestures originating on Android's bottom navigation
 * or gesture bar cleanly into `GLOBAL_ACTION_HOME`, preventing no-ops or accidental long-presses.
 */
object NavBarGestureHelper {

    enum class ActionType {
        NONE,
        CONSUMED_NOOP,
        GO_HOME
    }

    fun computeNavBarZoneHeightPx(
        screenHeight: Int,
        density: Float,
        navInsetBottomPx: Int = 0,
        mandatoryGestureBottomPx: Int = 0,
        resourceNavHeightPx: Int = 0,
        isSideOnlyNavBar: Boolean = false
    ): Float {
        if (screenHeight <= 20 || isSideOnlyNavBar) return 0f
        val d = density.coerceAtLeast(1f)
        val basePx = maxOf(
            navInsetBottomPx.toFloat(),
            mandatoryGestureBottomPx.toFloat(),
            resourceNavHeightPx.toFloat(),
            48f * d
        )
        val maxAllowed = (screenHeight * 0.14f).coerceAtLeast(48f * d).coerceAtMost(screenHeight * 0.25f)
        return basePx.coerceAtMost(maxAllowed)
    }

    fun isInBottomNavBar(
        pxY: Float,
        screenHeight: Int,
        navBarZoneHeightPx: Float
    ): Boolean {
        if (!pxY.isFinite() || screenHeight <= 20 || navBarZoneHeightPx <= 0f) return false
        return pxY >= (screenHeight.toFloat() - navBarZoneHeightPx)
    }

    class BurstController(
        private val triggerThresholdUnits: Int = 28,
        private val burstGapMs: Long = 240L,
        private val postTriggerCooldownMs: Long = 380L
    ) {
        private var accumUpUnits: Int = 0
        private var lastInputMs: Long = 0L
        private var lastTriggerMs: Long = 0L
        private var triggeredThisBurst: Boolean = false

        fun isWithinPostHomeCooldown(nowMs: Long): Boolean =
            lastTriggerMs > 0L && nowMs >= lastTriggerMs && (nowMs - lastTriggerMs) < postTriggerCooldownMs

        fun evaluate(
            inNavBar: Boolean,
            isSystemShadeOpen: Boolean,
            deltaX: Int,
            deltaY: Int,
            nowMs: Long
        ): ActionType {
            if (!inNavBar || isSystemShadeOpen) {
                resetBurstOnly()
                return ActionType.NONE
            }

            // Only intercept vertical upward swipes (deltaY < 0, |deltaY| >= |deltaX|);
            // leave horizontal swipes and downward content scrolls untouched.
            if (deltaY >= 0 || abs(deltaY) < abs(deltaX)) {
                if (deltaY > 0) {
                    resetBurstOnly()
                    triggeredThisBurst = false
                }
                return ActionType.NONE
            }

            val gapFromInput = if (lastInputMs > 0L && nowMs >= lastInputMs) nowMs - lastInputMs else Long.MAX_VALUE
            val gapFromTrigger = if (lastTriggerMs > 0L && nowMs >= lastTriggerMs) nowMs - lastTriggerMs else Long.MAX_VALUE

            if (gapFromInput >= burstGapMs) {
                accumUpUnits = 0
                triggeredThisBurst = false
            }
            lastInputMs = nowMs

            if (triggeredThisBurst && (gapFromInput < burstGapMs || gapFromTrigger < postTriggerCooldownMs)) {
                return ActionType.CONSUMED_NOOP
            }
            if (isWithinPostHomeCooldown(nowMs)) {
                return ActionType.CONSUMED_NOOP
            }

            accumUpUnits += -deltaY
            if (accumUpUnits < triggerThresholdUnits) {
                return ActionType.CONSUMED_NOOP
            }

            accumUpUnits = 0
            triggeredThisBurst = true
            lastTriggerMs = nowMs
            return ActionType.GO_HOME
        }

        private fun resetBurstOnly() {
            accumUpUnits = 0
            lastInputMs = 0L
        }

        fun reset() {
            accumUpUnits = 0
            lastInputMs = 0L
            lastTriggerMs = 0L
            triggeredThisBurst = false
        }
    }
}
