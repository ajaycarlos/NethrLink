package com.nethrlink.app

import com.nethrlink.app.overlay.CursorOverlayController
import com.nethrlink.app.overlay.OverlayHostPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayHostPolicyTest {

    @Test
    fun resolvesAccessibilityWhenRunningAndNotBlockedElseApplicationOverlay() {
        assertEquals(
            CursorOverlayController.HostMode.ACCESSIBILITY_OVERLAY,
            OverlayHostPolicy.resolveDesiredHostMode(
                a11yRunning = true,
                a11yHostBlocked = false,
                canDrawOverlays = true
            )
        )
        assertEquals(
            CursorOverlayController.HostMode.APPLICATION_OVERLAY,
            OverlayHostPolicy.resolveDesiredHostMode(
                a11yRunning = true,
                a11yHostBlocked = true,
                canDrawOverlays = true
            )
        )
        assertEquals(
            CursorOverlayController.HostMode.APPLICATION_OVERLAY,
            OverlayHostPolicy.resolveDesiredHostMode(
                a11yRunning = false,
                a11yHostBlocked = false,
                canDrawOverlays = true
            )
        )
        assertEquals(
            CursorOverlayController.HostMode.NONE,
            OverlayHostPolicy.resolveDesiredHostMode(
                a11yRunning = false,
                a11yHostBlocked = false,
                canDrawOverlays = false
            )
        )
    }

    @Test
    fun unexpectedDetachmentMarksViewUnhealthyImmediatelyWithinGraceWindow() {
        assertTrue(
            OverlayHostPolicy.isViewHealthyOrAttaching(
                hasView = true,
                isVisible = true,
                isAttached = false,
                hasWindowToken = false,
                hasDisplay = false,
                attachedAgeMs = 50L,
                unexpectedlyDetached = false
            )
        )
        assertFalse(
            OverlayHostPolicy.isViewHealthyOrAttaching(
                hasView = true,
                isVisible = true,
                isAttached = false,
                hasWindowToken = false,
                hasDisplay = false,
                attachedAgeMs = 50L,
                unexpectedlyDetached = true
            )
        )
        assertFalse(
            OverlayHostPolicy.isViewHealthyOrAttaching(
                hasView = true,
                isVisible = true,
                isAttached = false,
                hasWindowToken = true,
                hasDisplay = true,
                attachedAgeMs = 400L,
                unexpectedlyDetached = false
            )
        )
        assertTrue(
            OverlayHostPolicy.isViewStaleDetached(
                hasView = true,
                isAttached = true,
                hasWindowToken = true,
                attachedAgeMs = 10L,
                unexpectedlyDetached = true
            )
        )
    }

    @Test
    fun requiresTwoVerifyFailuresBeforeBlockingAccessibilityOverlay() {
        assertFalse(
            OverlayHostPolicy.shouldForceApplicationFallback(
                previousMode = CursorOverlayController.HostMode.ACCESSIBILITY_OVERLAY,
                canDrawOverlays = true,
                consecutiveVerifyFailures = 1
            )
        )
        assertTrue(
            OverlayHostPolicy.shouldForceApplicationFallback(
                previousMode = CursorOverlayController.HostMode.ACCESSIBILITY_OVERLAY,
                canDrawOverlays = true,
                consecutiveVerifyFailures = 2
            )
        )
        assertFalse(
            OverlayHostPolicy.shouldForceApplicationFallback(
                previousMode = CursorOverlayController.HostMode.ACCESSIBILITY_OVERLAY,
                canDrawOverlays = false,
                consecutiveVerifyFailures = 3
            )
        )
    }

    @Test
    fun neverAttachesHiddenOverlayWindowWhenTargetIsNotVisible() {
        assertFalse(OverlayHostPolicy.shouldAttachWindowOnIdleChange(targetVisible = false))
        assertTrue(OverlayHostPolicy.shouldAttachWindowOnIdleChange(targetVisible = true))
        assertTrue(
            OverlayHostPolicy.isViewHealthyForVisibleDisplay(
                hasView = true,
                isAttached = true,
                hasWindowToken = true,
                hasDisplay = true,
                isVisible = true,
                windowVisible = true,
                width = 32,
                height = 32,
                unexpectedlyDetached = false
            )
        )
        assertFalse(
            OverlayHostPolicy.isViewHealthyForVisibleDisplay(
                hasView = true,
                isAttached = true,
                hasWindowToken = true,
                hasDisplay = true,
                isVisible = true,
                windowVisible = true,
                width = 0,
                height = 0,
                unexpectedlyDetached = false
            )
        )
    }

    @Test
    fun accessibilityOnlyFallbackPolicyBlocksApplicationOverlayFallback() {
        assertEquals(
            CursorOverlayController.HostMode.NONE,
            OverlayHostPolicy.resolveDesiredHostMode(
                a11yRunning = false,
                a11yHostBlocked = false,
                canDrawOverlays = true,
                fallbackPolicy = OverlayHostPolicy.OverlayFallbackPolicy.ACCESSIBILITY_ONLY
            )
        )
        assertFalse(
            OverlayHostPolicy.shouldForceApplicationFallback(
                previousMode = CursorOverlayController.HostMode.ACCESSIBILITY_OVERLAY,
                canDrawOverlays = true,
                consecutiveVerifyFailures = 3,
                fallbackPolicy = OverlayHostPolicy.OverlayFallbackPolicy.ACCESSIBILITY_ONLY
            )
        )
        assertEquals(
            OverlayHostPolicy.OverlayFallbackPolicy.AUTO,
            OverlayHostPolicy.OverlayFallbackPolicy.fromPref("unknown")
        )
        assertEquals(
            OverlayHostPolicy.OverlayFallbackPolicy.ACCESSIBILITY_ONLY,
            OverlayHostPolicy.OverlayFallbackPolicy.fromPref("accessibility_only")
        )
    }
}
