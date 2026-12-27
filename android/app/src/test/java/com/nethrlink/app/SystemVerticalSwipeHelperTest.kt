package com.nethrlink.app

import com.nethrlink.app.accessibility.SystemVerticalSwipeHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SystemVerticalSwipeHelperTest {

    @Test
    fun classifySurfaceIdentifiesShadeHomeAndOtherCorrectly() {
        assertEquals(
            SystemVerticalSwipeHelper.SurfaceContext.SYSTEM_SHADE,
            SystemVerticalSwipeHelper.classifySurface(
                activeRootPackage = "com.android.systemui",
                activeWindowTitle = null,
                isSystemShadeWindowVisible = true,
                defaultLauncherPackage = "com.sec.android.app.launcher",
                hasNonHomeLauncherSurface = false,
                hasVerticalScrollableAtCursor = false
            )
        )

        assertEquals(
            SystemVerticalSwipeHelper.SurfaceContext.HOME_WORKSPACE,
            SystemVerticalSwipeHelper.classifySurface(
                activeRootPackage = "com.sec.android.app.launcher",
                activeWindowTitle = "One UI Home",
                isSystemShadeWindowVisible = false,
                defaultLauncherPackage = "com.sec.android.app.launcher",
                hasNonHomeLauncherSurface = false,
                hasVerticalScrollableAtCursor = false
            )
        )

        assertEquals(
            SystemVerticalSwipeHelper.SurfaceContext.OTHER,
            SystemVerticalSwipeHelper.classifySurface(
                activeRootPackage = "com.sec.android.app.launcher",
                activeWindowTitle = "One UI Home",
                isSystemShadeWindowVisible = false,
                defaultLauncherPackage = "com.sec.android.app.launcher",
                hasNonHomeLauncherSurface = true,
                hasVerticalScrollableAtCursor = false
            )
        )

        assertEquals(
            SystemVerticalSwipeHelper.SurfaceContext.OTHER,
            SystemVerticalSwipeHelper.classifySurface(
                activeRootPackage = "com.sec.android.app.launcher",
                activeWindowTitle = "Recent apps",
                isSystemShadeWindowVisible = false,
                defaultLauncherPackage = "com.sec.android.app.launcher",
                hasNonHomeLauncherSurface = false,
                hasVerticalScrollableAtCursor = false
            )
        )

        assertEquals(
            SystemVerticalSwipeHelper.SurfaceContext.OTHER,
            SystemVerticalSwipeHelper.classifySurface(
                activeRootPackage = "com.whatsapp",
                activeWindowTitle = "WhatsApp",
                isSystemShadeWindowVisible = false,
                defaultLauncherPackage = "com.sec.android.app.launcher",
                hasNonHomeLauncherSurface = false,
                hasVerticalScrollableAtCursor = true
            )
        )
    }

    @Test
    fun homeWorkspaceTriggersNotificationShadeOncePerSwipeBurstAndAllAppsOnSwipeUp() {
        val ctrl = SystemVerticalSwipeHelper.BurstController()

        val firstDown = ctrl.evaluate(
            surface = SystemVerticalSwipeHelper.SurfaceContext.HOME_WORKSPACE,
            deltaY = 120,
            anchorX = 400f,
            screenWidth = 800,
            screenHeight = 1340,
            nowMs = 1000L,
            gestureInFlight = false
        )
        assertEquals(SystemVerticalSwipeHelper.ActionType.OPEN_NOTIFICATIONS, firstDown.action)

        // Follow-up packets from the same continuous swipe (even after Shade opens) must not jump to QS stage 2.
        val sameSwipeShade = ctrl.evaluate(
            surface = SystemVerticalSwipeHelper.SurfaceContext.SYSTEM_SHADE,
            deltaY = 120,
            anchorX = 400f,
            screenWidth = 800,
            screenHeight = 1340,
            nowMs = 1040L,
            gestureInFlight = false
        )
        assertEquals(SystemVerticalSwipeHelper.ActionType.CONSUMED_NOOP, sameSwipeShade.action)

        // After finger lift (>= 220ms gap), a second swipe down expands full Quick Settings (stage 2).
        val secondDown = ctrl.evaluate(
            surface = SystemVerticalSwipeHelper.SurfaceContext.SYSTEM_SHADE,
            deltaY = 120,
            anchorX = 60f,
            screenWidth = 800,
            screenHeight = 1340,
            nowMs = 1350L,
            gestureInFlight = false
        )
        assertEquals(SystemVerticalSwipeHelper.ActionType.EXPAND_QUICK_SETTINGS, secondDown.action)
        assertNotNull(secondDown.swipe)
        assertTrue(secondDown.swipe!!.startY <= 1340f * 0.18f)
        assertTrue(secondDown.swipe!!.endY > secondDown.swipe!!.startY + 400f)
        // Shade X must stay centered inside tablet shade panel [0.30*w, 0.70*w] even if cursor is near edge.
        assertTrue(secondDown.swipe!!.startX >= 240f && secondDown.swipe!!.startX <= 560f)

        // Immediate direction reversal (swipe up) collapses shade without waiting for burst gap.
        val swipeUpCollapse = ctrl.evaluate(
            surface = SystemVerticalSwipeHelper.SurfaceContext.SYSTEM_SHADE,
            deltaY = -120,
            anchorX = 400f,
            screenWidth = 800,
            screenHeight = 1340,
            nowMs = 1480L,
            gestureInFlight = false
        )
        assertEquals(SystemVerticalSwipeHelper.ActionType.COLLAPSE_SHADE, swipeUpCollapse.action)
        assertNotNull(swipeUpCollapse.swipe)
        assertTrue(swipeUpCollapse.swipe!!.endY < swipeUpCollapse.swipe!!.startY - 400f)

        // Home swipe up opens All-Apps drawer.
        val homeUp = ctrl.evaluate(
            surface = SystemVerticalSwipeHelper.SurfaceContext.HOME_WORKSPACE,
            deltaY = -120,
            anchorX = 400f,
            screenWidth = 800,
            screenHeight = 1340,
            nowMs = 2000L,
            gestureInFlight = false
        )
        assertEquals(SystemVerticalSwipeHelper.ActionType.OPEN_ALL_APPS, homeUp.action)
        assertNotNull(homeUp.swipe)
        assertTrue(homeUp.swipe!!.endY < homeUp.swipe!!.startY - 400f)
    }

    @Test
    fun regularAppsReturnNoneAndLeaveNormalScrollPathUntouched() {
        val ctrl = SystemVerticalSwipeHelper.BurstController()
        val res = ctrl.evaluate(
            surface = SystemVerticalSwipeHelper.SurfaceContext.OTHER,
            deltaY = -120,
            anchorX = 400f,
            screenWidth = 800,
            screenHeight = 1340,
            nowMs = 5000L,
            gestureInFlight = false
        )
        assertEquals(SystemVerticalSwipeHelper.ActionType.NONE, res.action)
    }
}
