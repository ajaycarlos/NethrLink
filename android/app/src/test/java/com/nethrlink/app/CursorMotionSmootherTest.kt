package com.nethrlink.app

import com.nethrlink.app.overlay.CursorMotionSmoother
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CursorMotionSmootherTest {

    @Test
    fun coalescesRapidUpdatesAndClampsToDisplayBounds() {
        val smoother = CursorMotionSmoother()
        smoother.setDisplayMetrics(widthPx = 800, heightPx = 1340, displayDensity = 1.5f)

        // Rapid burst of updates before a VSync frame arrives
        smoother.updateTarget(normX = 1000, normY = 2000, visible = true)
        smoother.updateTarget(normX = 3000, normY = 4000, visible = true)
        smoother.updateTarget(normX = 65535, normY = 65535, visible = true)

        val first = smoother.stepFrame(1_000_000_000L)
        assertTrue(first.visible)
        assertTrue(first.layoutChanged)
        // Clamped to (799, 1339) minus hotspot (2.25) -> (797, 1337)
        assertEquals(799f, first.pxX, 0.01f)
        assertEquals(1339f, first.pxY, 0.01f)
        assertEquals(797, first.layoutX)
        assertEquals(1337, first.layoutY)
        assertFalse(first.keepAnimating)

        // Subsequent idle VSync frame with no movement skips layout update
        val idle = smoother.stepFrame(1_016_666_666L)
        assertFalse(idle.layoutChanged)
        assertFalse(idle.keepAnimating)
    }

    @Test
    fun smoothsSmallStepsOverVSyncAndSettlesCleanly() {
        val smoother = CursorMotionSmoother()
        smoother.setDisplayMetrics(widthPx = 1000, heightPx = 1000, displayDensity = 1.0f)

        // Initial visible position at (0, 0)
        smoother.updateTarget(0, 0, true)
        val f0 = smoother.stepFrame(1_000_000_000L)
        assertEquals(0f, f0.pxX, 0.01f)

        // Move 100px right (normX = 6554 -> ~99.9px)
        smoother.updateTarget(6554, 0, true)
        val f1 = smoother.stepFrame(1_008_333_333L) // 8.33ms later (120Hz frame)
        assertTrue(f1.layoutChanged)
        assertTrue("Expected intermediate smoothed position, got ${f1.pxX}", f1.pxX > 40f && f1.pxX < 99.5f)
        assertTrue(f1.keepAnimating)

        // Advance several VSync frames until settled
        var last = f1
        var ts = 1_008_333_333L
        for (i in 1..20) {
            ts += 8_333_333L
            last = smoother.stepFrame(ts)
            if (!last.keepAnimating) break
        }
        assertFalse(last.keepAnimating)
        assertEquals(99.9f, last.pxX, 0.5f)
    }

    @Test
    fun hidesCursorCleanlyOnVisibilityFalse() {
        val smoother = CursorMotionSmoother()
        smoother.setDisplayMetrics(800, 1280, 1.0f)
        smoother.updateTarget(32768, 32768, true)
        val vis = smoother.stepFrame(1_000_000_000L)
        assertTrue(vis.visible)

        smoother.updateTarget(0, 0, false)
        val hidden = smoother.stepFrame(1_016_000_000L)
        assertFalse(hidden.visible)
        assertTrue(hidden.visibilityChanged)
        assertFalse(hidden.keepAnimating)
    }

    @Test
    fun reportsReEntryAndLayoutChangesAcrossRemoteLocalRemoteCycle() {
        val smoother = CursorMotionSmoother()
        smoother.setDisplayMetrics(1200, 2000, 2.0f)

        // 1) First RemoteAndroid entry
        assertTrue(smoother.updateTarget(10000, 20000, true))
        val enter1 = smoother.stepFrame(1_000_000_000L)
        assertTrue(enter1.visible)
        assertTrue(enter1.visibilityChanged)
        assertTrue(enter1.layoutChanged)

        // 2) Return to LocalPc (hide)
        assertFalse(smoother.updateTarget(0, 0, false))
        val exit1 = smoother.stepFrame(1_016_000_000L)
        assertFalse(exit1.visible)
        assertTrue(exit1.visibilityChanged)
        assertFalse(smoother.isTargetVisible())

        // 3) Re-enter RemoteAndroid at the exact same coordinates
        assertTrue(smoother.updateTarget(10000, 20000, true))
        assertTrue(smoother.isTargetVisible())
        val enter2 = smoother.stepFrame(1_032_000_000L)
        assertTrue(enter2.visible)
        assertTrue(enter2.visibilityChanged)
        assertTrue(enter2.layoutChanged)
    }
}
