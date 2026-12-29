package com.nethrlink.app

import com.nethrlink.app.accessibility.NavBarGestureHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NavBarGestureHelperTest {

    @Test
    fun computesNavBarZoneAcrossGestureThreeButtonAndSideOnlyLayouts() {
        // SM-X115 portrait gesture mode: 800x1340, density 1.33125, navInset=20 -> 48dp = 63.9px
        val smZone = NavBarGestureHelper.computeNavBarZoneHeightPx(
            screenHeight = 1340,
            density = 1.33125f,
            navInsetBottomPx = 20,
            mandatoryGestureBottomPx = 43,
            resourceNavHeightPx = 64
        )
        assertEquals(64f, smZone, 1f)
        assertTrue(NavBarGestureHelper.isInBottomNavBar(1330f, 1340, smZone))
        assertTrue(NavBarGestureHelper.isInBottomNavBar(1276f, 1340, smZone))
        assertFalse(NavBarGestureHelper.isInBottomNavBar(1200f, 1340, smZone))

        // Side-only 3-button nav in phone landscape disables bottom interception
        val sideZone = NavBarGestureHelper.computeNavBarZoneHeightPx(
            screenHeight = 1080,
            density = 3.0f,
            navInsetBottomPx = 0,
            mandatoryGestureBottomPx = 0,
            resourceNavHeightPx = 144,
            isSideOnlyNavBar = true
        )
        assertEquals(0f, sideZone, 0.01f)
        assertFalse(NavBarGestureHelper.isInBottomNavBar(1070f, 1080, sideZone))
    }

    @Test
    fun swipeUpOnNavBarMapsToHomeOnceAndSuppressesFollowUpSpillover() {
        val ctrl = NavBarGestureHelper.BurstController()

        // Quick swipe up on nav bar
        val first = ctrl.evaluate(
            inNavBar = true,
            isSystemShadeOpen = false,
            deltaX = 0,
            deltaY = -90,
            nowMs = 1000L
        )
        assertEquals(NavBarGestureHelper.ActionType.GO_HOME, first)
        assertTrue(ctrl.isWithinPostHomeCooldown(1120L))

        // Follow-up ticks in same swipe burst must be consumed without double-triggering
        val second = ctrl.evaluate(
            inNavBar = true,
            isSystemShadeOpen = false,
            deltaX = 0,
            deltaY = -90,
            nowMs = 1030L
        )
        assertEquals(NavBarGestureHelper.ActionType.CONSUMED_NOOP, second)

        // New swipe after burst gap + cooldown triggers cleanly again
        val nextSwipe = ctrl.evaluate(
            inNavBar = true,
            isSystemShadeOpen = false,
            deltaX = 0,
            deltaY = -90,
            nowMs = 1500L
        )
        assertEquals(NavBarGestureHelper.ActionType.GO_HOME, nextSwipe)
    }

    @Test
    fun slowHeldUpwardTicksAccumulateWithoutFallingBackToTouchHold() {
        val ctrl = NavBarGestureHelper.BurstController()

        // Slow tick #1 below threshold -> consumed as noop (no touch-hold stroke dispatched)
        assertEquals(
            NavBarGestureHelper.ActionType.CONSUMED_NOOP,
            ctrl.evaluate(inNavBar = true, isSystemShadeOpen = false, deltaX = 0, deltaY = -15, nowMs = 2000L)
        )
        // Slow tick #2 crosses threshold -> GO_HOME
        assertEquals(
            NavBarGestureHelper.ActionType.GO_HOME,
            ctrl.evaluate(inNavBar = true, isSystemShadeOpen = false, deltaX = 0, deltaY = -15, nowMs = 2140L)
        )
    }

    @Test
    fun shadeOpenDownwardHorizontalAndContentSwipesYieldToNormalHandlers() {
        val ctrl = NavBarGestureHelper.BurstController()

        // Shade open -> let SystemVerticalSwipeHelper collapse shade
        assertEquals(
            NavBarGestureHelper.ActionType.NONE,
            ctrl.evaluate(inNavBar = true, isSystemShadeOpen = true, deltaX = 0, deltaY = -90, nowMs = 3000L)
        )
        // Downward swipe -> NONE
        assertEquals(
            NavBarGestureHelper.ActionType.NONE,
            ctrl.evaluate(inNavBar = true, isSystemShadeOpen = false, deltaX = 0, deltaY = 90, nowMs = 3100L)
        )
        // Horizontal swipe on nav bar -> NONE (safe-bounds horizontal scroll handles it)
        assertEquals(
            NavBarGestureHelper.ActionType.NONE,
            ctrl.evaluate(inNavBar = true, isSystemShadeOpen = false, deltaX = -90, deltaY = 0, nowMs = 3200L)
        )
        // Inside content -> NONE
        assertEquals(
            NavBarGestureHelper.ActionType.NONE,
            ctrl.evaluate(inNavBar = false, isSystemShadeOpen = false, deltaX = 0, deltaY = -90, nowMs = 3300L)
        )
    }
}
