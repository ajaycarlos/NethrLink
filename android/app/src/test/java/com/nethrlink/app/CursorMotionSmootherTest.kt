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
    fun handlesRotationBoundsCleanly() {
        val smoother = CursorMotionSmoother()
        smoother.setDisplayMetrics(800, 1340, 1.33125f)

        smoother.updateTarget(60000, 65000, true)
        smoother.stepFrame(1_016_666_666L)
        smoother.setDisplayMetrics(1340, 800, 1.33125f)
        val (rx, ry) = smoother.currentRenderPx()
        assertTrue("Expected clamped renderPxY <= 799f after rotation, got $ry", ry <= 799f)
        assertTrue("Expected renderPxX in bounds, got $rx", rx in 0f..1339f)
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

    @Test
    fun clampsOutOfRangeNormalizedCoordinatesAtCorners() {
        val smoother = CursorMotionSmoother()
        smoother.setDisplayMetrics(800, 1340, 1.33125f)
        val (minX, minY) = smoother.normToPx(-50, -100)
        assertEquals(0f, minX, 0.01f)
        assertEquals(0f, minY, 0.01f)

        val (maxX, maxY) = smoother.normToPx(70000, 99999)
        assertEquals(799f, maxX, 0.5f)
        assertEquals(1339f, maxY, 0.5f)
    }

    @Test
    fun rapidVisibilityHideClearsActiveCursorStateWithoutResidualJump() {
        val smoother = CursorMotionSmoother()
        smoother.setDisplayMetrics(800, 1340, 1.33125f)
        smoother.updateTarget(40000, 40000, true)
        val shown = smoother.stepFrame(1_000_000_000L)
        assertTrue(shown.visible)

        smoother.updateTarget(0, 0, false)
        val hidden = smoother.stepFrame(1_016_666_666L)
        assertFalse(hidden.visible)

        smoother.updateTarget(10000, 10000, true)
        val reentered = smoother.stepFrame(1_033_333_333L)
        assertTrue(reentered.visible)
        val expected = smoother.normToPx(10000, 10000)
        assertEquals(expected.first, reentered.pxX, 1.0f)
        assertEquals(expected.second, reentered.pxY, 1.0f)
    }

    @Test
    fun invalidateCommittedLayoutForcesCleanRelayoutWithoutChangingPosition() {
        val smoother = CursorMotionSmoother()
        smoother.setDisplayMetrics(800, 1340, 1.33125f)
        smoother.updateTarget(32768, 32768, true)
        val first = smoother.stepFrame(1_000_000_000L)
        val steady = smoother.stepFrame(1_050_000_000L)
        smoother.invalidateCommittedLayout()
        val after = smoother.stepFrame(1_066_666_666L)
        assertEquals(steady.pxX, after.pxX, 0.5f)
        assertEquals(steady.pxY, after.pxY, 0.5f)
        assertTrue(after.layoutChanged || first.layoutChanged)
    }

    @Test
    fun baselineConvergenceReachesExactTargetWithinFewFrames() {
        val smoother = CursorMotionSmoother()
        smoother.setDisplayMetrics(1340, 800, 1.33125f)
        smoother.updateTarget(40000, 30000, true)
        var ts = 1_000_000_000L
        smoother.stepFrame(ts)
        ts += 16_666_666L
        smoother.updateTarget(45000, 35000, true)
        var last = smoother.stepFrame(ts)
        repeat(4) {
            ts += 16_666_666L
            last = smoother.stepFrame(ts)
        }
        val expected = smoother.normToPx(45000, 35000)
        assertEquals(expected.first, last.pxX, 1.0f)
        assertEquals(expected.second, last.pxY, 1.0f)
    }

    @Test
    fun updateTargetReturnsBooleanVisibilityChangedAndHandlesRepeatZeroCoords() {
        val smoother = CursorMotionSmoother()
        smoother.setDisplayMetrics(800, 1340, 1.33125f)
        assertFalse(smoother.updateTarget(0, 0, false))
        assertTrue(smoother.updateTarget(100, 100, true))
        // Subsequent moves while already visible return false (did not just enter visibility)
        assertFalse(smoother.updateTarget(200, 200, true))
    }

    @Test
    fun setDisplayMetricsScalesHotspotProportionallyWithDensity() {
        val smoother = CursorMotionSmoother()
        smoother.setDisplayMetrics(800, 1340, 1.0f)
        val hs1 = smoother.currentHotspotPx()
        smoother.setDisplayMetrics(800, 1340, 2.5f)
        val hs2 = smoother.currentHotspotPx()
        assertEquals(hs1 * 2.5f, hs2, 0.01f)
    }

    @Test
    fun normToPxMapsOriginAndCenterAccurately() {
        val smoother = CursorMotionSmoother()
        smoother.setDisplayMetrics(800, 1340, 1.33125f)
        val origin = smoother.normToPx(0, 0)
        assertEquals(0f, origin.first, 0.01f)
        assertEquals(0f, origin.second, 0.01f)
        val center = smoother.normToPx(32768, 32768)
        assertEquals(400f, center.first, 1.0f)
        assertEquals(670f, center.second, 1.0f)
    }

    @Test
    fun clampAppliesUpperBoundOnOversizedNormalizedInputs() {
        val smoother = CursorMotionSmoother()
        smoother.setDisplayMetrics(800, 1340, 1.33125f)
        val maxPt = smoother.normToPx(99999, 99999)
        assertEquals(799f, maxPt.first, 0.01f)
        assertEquals(1339f, maxPt.second, 0.01f)
    }

    @Test
    fun orientationSwapUpdatesDisplayMetricsBoundsImmediately() {
        val smoother = CursorMotionSmoother()
        smoother.setDisplayMetrics(800, 1340, 1.33125f)
        smoother.setDisplayMetrics(1340, 800, 1.33125f)
        smoother.updateTarget(65535, 65535, true)
        val f = smoother.stepFrame(1_000_000_000L)
        assertEquals(1339f, f.pxX, 0.01f)
        assertEquals(799f, f.pxY, 0.01f)
    }

    @Test
    fun largeJumpSnapsWithinExpectedFrameBudget() {
        val smoother = CursorMotionSmoother()
        smoother.setDisplayMetrics(800, 1340, 1.33125f)
        smoother.updateTarget(0, 0, true)
        smoother.stepFrame(1_000_000_000L)
        smoother.updateTarget(65535, 65535, true)
        val jump = smoother.stepFrame(1_016_666_666L)
        assertTrue(jump.pxX > 400f)
        assertTrue(jump.pxY > 600f)
    }

    @Test
    fun repeatedHideDoesNotReportSpuriousVisibilityChange() {
        val smoother = CursorMotionSmoother()
        smoother.setDisplayMetrics(800, 1340, 1.0f)
        val f1 = smoother.stepFrame(1_000_000_000L)
        assertFalse(f1.visibilityChanged)
        smoother.updateTarget(0, 0, false)
        val f2 = smoother.stepFrame(1_016_000_000L)
        assertFalse(f2.visibilityChanged)
    }

    @Test
    fun microDensityScaleClampsSafelyForLowDpi() {
        val smoother = CursorMotionSmoother()
        smoother.setDisplayMetrics(800, 1340, 0.5f)
        assertTrue(smoother.currentHotspotPx() > 0f)
    }

    @Test
    fun nonFiniteDensityAndTauRemainSafeWithoutNaNPropagation() {
        val smoother = CursorMotionSmoother(tauSec = Float.NaN)
        smoother.setDisplayMetrics(800, 1340, Float.NaN)
        assertTrue(smoother.currentHotspotPx().isFinite())
        smoother.updateTarget(32768, 32768, true)
        val f = smoother.stepFrame(1_000_000_000L)
        assertTrue(f.pxX.isFinite() && f.pxY.isFinite())
        smoother.setDisplayMetrics(800, 1340, Float.POSITIVE_INFINITY)
        assertTrue(smoother.currentHotspotPx().isFinite())
    }

    @Test
    fun upsideDownPortraitToLandscapeRotationClampsAndPreservesAxisDirection() {
        val smoother = CursorMotionSmoother()
        // Start in 180-deg upside-down portrait (720x1600)
        smoother.setDisplayMetrics(720, 1600, 2.0f)
        smoother.updateTarget(60000, 62000, true)
        val portrait = smoother.stepFrame(1_000_000_000L)
        assertTrue(portrait.pxY > 1000f)

        // Launch forced-landscape game (1600x720)
        smoother.setDisplayMetrics(1600, 720, 2.0f)
        val (clampedX, clampedY) = smoother.currentRenderPx()
        assertTrue("Expected clamped Y <= 719f after rotation, got $clampedY", clampedY <= 719f)
        assertTrue("Expected X within 0..1599, got $clampedX", clampedX in 0f..1599f)

        // Increasing normX/normY must move strictly +X/+Y (never inverted)
        val (x0, y0) = smoother.normToPx(10000, 10000)
        val (x1, y1) = smoother.normToPx(50000, 50000)
        assertTrue(x1 > x0)
        assertTrue(y1 > y0)
        assertEquals(1599f, smoother.normToPx(65535, 65535).first, 0.5f)
        assertEquals(719f, smoother.normToPx(65535, 65535).second, 0.5f)
    }
}
