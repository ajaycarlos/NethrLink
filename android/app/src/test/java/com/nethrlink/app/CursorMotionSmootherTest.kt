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
    fun criticallyDampedSpringNeverOvershootsAndPreservesVelocityAcrossMissedFrames() {
        val smoother = CursorMotionSmoother()
        smoother.setDisplayMetrics(widthPx = 800, heightPx = 1340, displayDensity = 1.33f)

        // Enter at (100px)
        smoother.updateTarget(normX = 8200, normY = 32768, visible = true, sourceTimestampUs = 10_000L)
        val f0 = smoother.stepFrame(1_000_000_000L)
        var prevX = f0.pxX
        var tsNs = 1_000_000_000L
        var tsUs = 10_000L

        // Stream steady motion over 5 60Hz VSync frames (~16.67ms apart), then skip 1 packet
        // (simulating Wi-Fi jitter) and verify the cursor continues gliding monotonically.
        for (frame in 1..5) {
            tsNs += 16_666_667L
            tsUs += 16_667L
            smoother.updateTarget(normX = 8200 + frame * 1200, normY = 32768, visible = true, sourceTimestampUs = tsUs)
            val f = smoother.stepFrame(tsNs)
            assertTrue("Frame $frame must advance monotonically (${f.pxX} > $prevX)", f.pxX > prevX)
            prevX = f.pxX
        }
        val (targetX, _) = smoother.normToPx(8200 + 5 * 1200, 32768)
        assertTrue("Spring should have non-zero momentum after continuous sweep", smoother.currentVelocityPxPerSec().first > 50f)

        // Stop sending updates -> spring settles onto targetX without ever overshooting past targetX
        var settled = false
        for (frame in 1..15) {
            tsNs += 16_666_667L
            val f = smoother.stepFrame(tsNs)
            assertTrue("Cursor must never overshoot target ($targetX): got ${f.pxX}", f.pxX <= targetX + 0.05f)
            assertTrue("Cursor must not regress backward: ${f.pxX} >= $prevX", f.pxX >= prevX - 0.01f)
            prevX = f.pxX
            if (!f.keepAnimating) {
                settled = true
                break
            }
        }
        assertTrue("Cursor should settle cleanly after stopping", settled)
        assertEquals(targetX, prevX, 0.5f)
    }

    @Test
    fun ignoresOutOfOrderOlderUdpTimestamps() {
        val smoother = CursorMotionSmoother()
        smoother.setDisplayMetrics(800, 1340, 1.5f)

        smoother.updateTarget(10000, 10000, true, sourceTimestampUs = 100_000L)
        smoother.stepFrame(1_000_000_000L)

        // Newer packet at 120ms -> 20000
        smoother.updateTarget(20000, 10000, true, sourceTimestampUs = 120_000L)
        // Out-of-order delayed packet from 110ms -> 12000 must be ignored
        smoother.updateTarget(12000, 10000, true, sourceTimestampUs = 110_000L)

        val f = smoother.stepFrame(1_016_666_667L)
        val (expectedMinX, _) = smoother.normToPx(15000, 10000)
        assertTrue("Target must remain at newer packet (20000), got pxX=${f.pxX}", f.pxX > expectedMinX)
    }
}
