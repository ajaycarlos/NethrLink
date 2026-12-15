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

    @Test
    fun tracksLiveCoordinatesAcrossMultipleReEntryCyclesAndRapidTransitions() {
        val smoother = CursorMotionSmoother()
        smoother.setDisplayMetrics(800, 1340, 1.5f)
        var ts = 1_000_000_000L

        // Cycle 1..4: enter, move across screen, exit to LocalPc, re-enter
        for (cycle in 1..4) {
            val entryNormY = (cycle * 10000).coerceAtMost(65535)
            assertTrue("Cycle $cycle should report entry", smoother.updateTarget(1000, entryNormY, true))
            val fEntry = smoother.stepFrame(ts)
            ts += 16_666_666L
            assertTrue(fEntry.visible)
            assertTrue("Cycle $cycle entry must emit layoutChanged", fEntry.layoutChanged)

            // Move cursor across tablet and verify layout coordinates track live movement
            assertFalse(smoother.updateTarget(45000, entryNormY, true))
            val fMove = smoother.stepFrame(ts)
            ts += 16_666_666L
            assertTrue(fMove.visible)
            assertTrue(fMove.layoutChanged)
            assertTrue("Expected cursor to move right on cycle $cycle, got ${fMove.pxX}", fMove.pxX > 500f)

            // Exit to LocalPc
            assertFalse(smoother.updateTarget(0, 0, false))
            val fExit = smoother.stepFrame(ts)
            ts += 16_666_666L
            assertFalse(fExit.visible)
            assertTrue(fExit.visibilityChanged)
        }

        // Rapid LocalPc -> RemoteAndroid transition before stepFrame runs for the hidden state
        assertTrue(smoother.updateTarget(20000, 20000, true))
        val fVis = smoother.stepFrame(ts)
        ts += 16_666_666L
        assertTrue(fVis.visible)
        assertFalse(smoother.updateTarget(0, 0, false))
        // Re-enter immediately at the same normX/normY before stepFrame processes hidden
        assertTrue(smoother.updateTarget(20000, 20000, true))
        val fRapid = smoother.stepFrame(ts)
        assertTrue(fRapid.visible)
        assertTrue("Rapid re-entry must still emit layoutChanged", fRapid.layoutChanged)
    }

    @Test
    fun snapToTargetAlignsVisualHotspotImmediatelyAndHandlesRotationBounds() {
        val smoother = CursorMotionSmoother()
        smoother.setDisplayMetrics(800, 1340, 1.33125f)

        smoother.updateTarget(10000, 10000, true)
        smoother.stepFrame(1_000_000_000L)

        // Move target slightly and snap immediately for a click
        smoother.updateTarget(12000, 14000, true)
        val snapped = smoother.snapToTarget(12500, 14500)!!
        assertTrue(snapped.visible)
        assertFalse(snapped.keepAnimating)
        val (expectedX, expectedY) = smoother.normToPx(12500, 14500)
        assertEquals(expectedX, snapped.pxX, 0.01f)
        assertEquals(expectedY, snapped.pxY, 0.01f)

        // Rotate display to landscape (1340x800) while cursor is near bottom of portrait
        smoother.updateTarget(60000, 65000, true)
        smoother.stepFrame(1_016_666_666L)
        smoother.setDisplayMetrics(1340, 800, 1.33125f)
        val (rx, ry) = smoother.currentRenderPx()
        assertTrue("Expected clamped renderPxY <= 799f after rotation, got $ry", ry <= 799f)
        assertTrue("Expected renderPxX in bounds, got $rx", rx in 0f..1339f)
        val afterRot = smoother.stepFrame(1_033_333_333L)
        assertTrue("Metrics change while visible must emit layoutChanged", afterRot.layoutChanged)
    }

    @Test
    fun tracksMicroMovementsWithoutOvershootAndSurvivesTenRapidReEntries() {
        val smoother = CursorMotionSmoother()
        smoother.setDisplayMetrics(800, 1340, 1.33125f)
        var ts = 2_000_000_000L

        // 10 rapid PC <-> SM-X115 cycles
        for (i in 1..10) {
            assertTrue("Cycle $i entry", smoother.updateTarget(500 + i * 100, 20000, true))
            val enter = smoother.stepFrame(ts)
            ts += 16_666_666L
            assertTrue(enter.visible)
            assertTrue(enter.layoutChanged)

            assertFalse(smoother.updateTarget(0, 0, false))
            val exit = smoother.stepFrame(ts)
            ts += 16_666_666L
            assertFalse(exit.visible)
            assertTrue(exit.visibilityChanged)
        }

        // Micro 1-3px movements from (400, 670)
        smoother.updateTarget(32768, 32768, true)
        val base = smoother.stepFrame(ts)
        ts += 16_666_666L
        // +164 normX (~2.0px right on 800px width)
        smoother.updateTarget(32932, 32768, true)
        val micro1 = smoother.stepFrame(ts)
        ts += 16_666_666L
        assertTrue("Micro move should advance monotonically without overshoot", micro1.pxX > base.pxX && micro1.pxX <= 402.5f)
        val micro2 = smoother.stepFrame(ts)
        assertEquals(smoother.normToPx(32932, 32768).first, micro2.pxX, 0.4f)
    }
}
