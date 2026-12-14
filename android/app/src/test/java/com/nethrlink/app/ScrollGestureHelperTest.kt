package com.nethrlink.app

import com.nethrlink.app.accessibility.ScrollGestureHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScrollGestureHelperTest {

    @Test
    fun horizontalSwipeLeftMovesContentRightwardAndRightMovesLeftward() {
        // deltaX = -120 (scroll/swipe left) -> finger drags RIGHT (endX > startX) so content pans right
        val swipeLeft = ScrollGestureHelper.computeSwipeSegment(
            deltaX = -120,
            deltaY = 0,
            pxX = 400f,
            pxY = 600f,
            screenWidth = 800,
            screenHeight = 1340
        )
        assertNotNull(swipeLeft)
        assertTrue("Expected endX (${swipeLeft!!.endX}) > startX (${swipeLeft.startX})", swipeLeft.endX > swipeLeft.startX)
        assertEquals(104f, swipeLeft.endX - swipeLeft.startX, 0.5f)
        assertEquals(swipeLeft.startY, swipeLeft.endY, 0.01f)

        // deltaX = +120 (scroll/swipe right) -> finger drags LEFT (endX < startX) so content pans left
        val swipeRight = ScrollGestureHelper.computeSwipeSegment(
            deltaX = 120,
            deltaY = 0,
            pxX = 400f,
            pxY = 600f,
            screenWidth = 800,
            screenHeight = 1340
        )
        assertNotNull(swipeRight)
        assertTrue("Expected endX (${swipeRight!!.endX}) < startX (${swipeRight.startX})", swipeRight.endX < swipeRight.startX)
        assertEquals(-104f, swipeRight.endX - swipeRight.startX, 0.5f)
    }

    @Test
    fun verticalScrollUpAndDownPreserveNaturalDirection() {
        // deltaY = +120 (wheel up) -> finger drags DOWN (endY > startY) so viewport scrolls up
        val scrollUp = ScrollGestureHelper.computeSwipeSegment(
            deltaX = 0,
            deltaY = 120,
            pxX = 400f,
            pxY = 600f,
            screenWidth = 800,
            screenHeight = 1340
        )
        assertNotNull(scrollUp)
        assertTrue(scrollUp!!.endY > scrollUp.startY)
        assertEquals(128f, scrollUp.endY - scrollUp.startY, 0.5f)

        // deltaY = -120 (wheel down) -> finger drags UP (endY < startY) so viewport scrolls down
        val scrollDown = ScrollGestureHelper.computeSwipeSegment(
            deltaX = 0,
            deltaY = -120,
            pxX = 400f,
            pxY = 600f,
            screenWidth = 800,
            screenHeight = 1340
        )
        assertNotNull(scrollDown)
        assertTrue(scrollDown!!.endY < scrollDown.startY)
        assertEquals(-128f, scrollDown.endY - scrollDown.startY, 0.5f)
    }

    @Test
    fun fineTouchpadTicksProduceSubtleProportionateStepsAndBurstsScaleSmoothly() {
        val subtle = ScrollGestureHelper.computeSwipeSegment(
            deltaX = 0,
            deltaY = 15, // 1/8th notch
            pxX = 400f,
            pxY = 600f,
            screenWidth = 800,
            screenHeight = 1340
        )
        assertNotNull(subtle)
        assertEquals(16f, subtle!!.endY - subtle.startY, 0.5f)

        val oneNotch = ScrollGestureHelper.computeSwipeSegment(
            deltaX = 0,
            deltaY = 120,
            pxX = 400f,
            pxY = 600f,
            screenWidth = 800,
            screenHeight = 1340
        )!!
        val threeNotches = ScrollGestureHelper.computeSwipeSegment(
            deltaX = 0,
            deltaY = 360,
            pxX = 400f,
            pxY = 600f,
            screenWidth = 800,
            screenHeight = 1340
        )!!
        val oneSpan = oneNotch.endY - oneNotch.startY
        val threeSpan = threeNotches.endY - threeNotches.startY
        assertTrue("3-notch burst ($threeSpan) should exceed 1-notch ($oneSpan)", threeSpan > oneSpan)
        assertTrue("3-notch burst ($threeSpan) should scale sub-linearly (< ${oneSpan * 3f})", threeSpan < oneSpan * 3f)
    }

    @Test
    fun scrollAccumulatorAccumulatesMicroTicksAndResetsOnDirectionReversal() {
        val acc = ScrollGestureHelper.ScrollAccumulator()
        // Tiny 1-unit delta (~1.067px) held until >= 2px threshold
        acc.pushCanonicalDelta(0, 1)
        assertNull(acc.consumeStep(minStepPx = 2f))
        acc.pushCanonicalDelta(0, 2)
        val consumed = acc.consumeStep(minStepPx = 2f)
        assertNotNull(consumed)
        assertTrue(consumed!!.second > 3f)

        // Direction reversal discards residual opposite-direction remainder
        acc.pushCanonicalDelta(0, 15) // +16px
        acc.pushCanonicalDelta(0, -15) // reverses to -16px
        val rev = acc.consumeStep(minStepPx = 1f)
        assertNotNull(rev)
        assertEquals(-16f, rev!!.second, 0.5f)
    }

    @Test
    fun continuationDetectsScreenMarginAndTriggersCleanReanchor() {
        val inside = ScrollGestureHelper.computeContinuationSegment(
            curX = 400f,
            curY = 600f,
            deltaPxX = 0f,
            deltaPxY = -40f,
            screenWidth = 800,
            screenHeight = 1340
        )
        assertFalse(inside.outOfBounds)
        assertNotNull(inside.segment)
        assertEquals(560f, inside.segment!!.endY, 0.1f)

        val hitMargin = ScrollGestureHelper.computeContinuationSegment(
            curX = 400f,
            curY = 120f,
            deltaPxX = 0f,
            deltaPxY = -50f, // 120 - 50 = 70 < marginY (~107.2)
            screenWidth = 800,
            screenHeight = 1340
        )
        assertTrue(hitMargin.outOfBounds)
        assertNull(hitMargin.segment)
    }

    @Test
    fun edgeCursorShiftsAnchorInwardSoSwipeNeverCollapsesToZero() {
        // Cursor at far right edge while scrolling left (finger drags right)
        val nearRight = ScrollGestureHelper.computeSwipeSegment(
            deltaX = -120,
            deltaY = 0,
            pxX = 799f,
            pxY = 670f,
            screenWidth = 800,
            screenHeight = 1340
        )
        assertNotNull(nearRight)
        assertEquals(104f, nearRight!!.endX - nearRight.startX, 0.5f)
        assertTrue(nearRight.endX <= 800f - 64f + 0.5f)

        // Cursor at bottom edge while scrolling up (finger drags down)
        val nearBottom = ScrollGestureHelper.computeSwipeSegment(
            deltaX = 0,
            deltaY = 120,
            pxX = 400f,
            pxY = 1339f,
            screenWidth = 800,
            screenHeight = 1340
        )
        assertNotNull(nearBottom)
        assertEquals(128f, nearBottom!!.endY - nearBottom.startY, 0.5f)
    }

    @Test
    fun zeroOrNonFiniteInputsReturnNull() {
        assertNull(ScrollGestureHelper.computeSwipeSegment(0, 0, 400f, 600f, 800, 1340))
        assertNull(ScrollGestureHelper.computeSwipeSegment(120, 0, Float.NaN, 600f, 800, 1340))
        assertNull(ScrollGestureHelper.computeSwipeSegment(0, -120, 400f, Float.POSITIVE_INFINITY, 800, 1340))
    }

    @Test
    fun slowTouchpadScrollMaintainsUnitGainAndStopsCleanlyWithoutFling() {
        val tracker = ScrollGestureHelper.ScrollVelocityTracker()
        var t = 1000L
        repeat(6) {
            // Very slow 4 canonical units (~4.27px) every 20ms => ~0.21 px/ms
            tracker.recordCanonicalSample(deltaX = 0, deltaY = -4, nowMs = t, isDiscreteWheel = false)
            t += 20L
        }
        assertEquals(1.0f, tracker.touchpadAccelerationGain(), 0.01f)
        val (vx, vy) = tracker.computeReleaseVelocity(nowMs = t + 45L, isDiscreteWheel = false)
        val release = ScrollGestureHelper.computeKineticReleaseSegment(
            curX = 400f,
            curY = 700f,
            vxPxPerMs = vx,
            vyPxPerMs = vy,
            screenWidth = 800,
            screenHeight = 1340
        )
        assertNotNull(release)
        assertEquals(0f, release!!.exitSpeedPxPerMs, 0.001f)
        assertEquals(release.segment.startY, release.segment.endY, 0.01f)
    }

    @Test
    fun fastTouchpadFlickAcceleratesAndReleasesWithKineticMomentum() {
        val tracker = ScrollGestureHelper.ScrollVelocityTracker()
        var t = 2000L
        repeat(6) {
            // Brisk flick: -45 canonical units (~48 base px) every 12ms => ~4.0 px/ms
            tracker.recordCanonicalSample(deltaX = 0, deltaY = -45, nowMs = t, isDiscreteWheel = false)
            t += 12L
        }
        assertTrue("Expected acceleration gain > 1.8x, was ${tracker.touchpadAccelerationGain()}", tracker.touchpadAccelerationGain() > 1.8f)

        // Finger lifts 58ms after last sample
        val (vx, vy) = tracker.computeReleaseVelocity(nowMs = t + 46L, isDiscreteWheel = false)
        assertTrue("Expected strong negative vy exit velocity, was $vy", vy < -2.0f)

        val release = ScrollGestureHelper.computeKineticReleaseSegment(
            curX = 400f,
            curY = 700f,
            vxPxPerMs = vx,
            vyPxPerMs = vy,
            screenWidth = 800,
            screenHeight = 1340
        )
        assertNotNull(release)
        assertTrue("Expected moving release segment (endY < startY)", release!!.segment.endY < release.segment.startY)
        assertTrue("Expected high kinetic exit speed (> 2.0 px/ms), was ${release.exitSpeedPxPerMs}", release.exitSpeedPxPerMs > 2.0f)
    }

    @Test
    fun directionReversalImmediatelyResetsVelocityAndAccumulator() {
        val tracker = ScrollGestureHelper.ScrollVelocityTracker()
        val acc = ScrollGestureHelper.ScrollAccumulator()
        var t = 3000L
        repeat(5) {
            tracker.recordCanonicalSample(0, -40, t, isDiscreteWheel = false)
            acc.pushSmoothDelta(0, -40, gain = tracker.touchpadAccelerationGain(), isDiscreteWheel = false)
            t += 12L
        }
        // Sudden reversal upward
        tracker.recordCanonicalSample(0, 30, t, isDiscreteWheel = false)
        acc.pushSmoothDelta(0, 30, gain = tracker.touchpadAccelerationGain(), isDiscreteWheel = false)

        val (_, vy) = tracker.computeReleaseVelocity(nowMs = t + 20L, isDiscreteWheel = false)
        assertTrue("Expected positive vy after reversal, was $vy", vy > 0f)
        val step = acc.consumeStep(minStepPx = 1f)
        assertNotNull(step)
        assertTrue("Expected positive accumulated dy after reversal, was ${step!!.second}", step.second > 0f)
    }

    @Test
    fun mouseWheelStepsAreResponsiveAndAccelerateOnRapidSpins() {
        val tracker = ScrollGestureHelper.ScrollVelocityTracker()
        val acc = ScrollGestureHelper.ScrollAccumulator()

        // Single discrete wheel notch
        tracker.recordCanonicalSample(0, -120, nowMs = 5000L, isDiscreteWheel = true)
        assertEquals(1.0f, tracker.wheelStepGain(), 0.01f)
        acc.pushSmoothDelta(0, -120, gain = tracker.wheelStepGain(), isDiscreteWheel = true)
        val singleStep = acc.consumeStep(minStepPx = 1f)!!
        assertEquals(-156f, singleStep.second, 0.5f)
        val singleDur = ScrollGestureHelper.computeStrokeDurationMs(
            distancePx = 156f,
            isContinuation = false,
            targetSpeedPxPerMs = tracker.computeTargetSwipeSpeedPxPerMs(isDiscreteWheel = true),
            isDiscreteWheel = true
        )
        assertTrue("Mouse wheel stroke duration ($singleDur ms) should feel snappy (<= 64ms)", singleDur <= 64L)

        // Rapid multi-notch wheel spin
        tracker.recordCanonicalSample(0, -120, nowMs = 5060L, isDiscreteWheel = true)
        tracker.recordCanonicalSample(0, -120, nowMs = 5120L, isDiscreteWheel = true)
        tracker.recordCanonicalSample(0, -120, nowMs = 5180L, isDiscreteWheel = true)
        assertTrue("Rapid wheel spin gain should exceed 1.5x, was ${tracker.wheelStepGain()}", tracker.wheelStepGain() > 1.5f)
        val (_, vy) = tracker.computeReleaseVelocity(nowMs = 5230L, isDiscreteWheel = true)
        assertTrue("Rapid wheel spin should release with smooth coast velocity, was $vy", vy < -1.2f)
    }

    @Test
    fun boundaryClippedStepAndReanchorPreserveMomentumNearScreenMargins() {
        val clip = ScrollGestureHelper.computeBoundaryClippedStep(
            curX = 400f,
            curY = 140f,
            deltaPxX = 0f,
            deltaPxY = -120f,
            screenWidth = 800,
            screenHeight = 1340
        )
        assertNotNull(clip.clippedSegment)
        assertTrue("Clipped segment should stop cleanly at safe minY", clip.clippedSegment!!.endY >= 107f)
        assertTrue("Remaining dy should be preserved for post-reanchor continuation", clip.remainingDy < -50f)

        val (_, reanchorY) = ScrollGestureHelper.computeReanchorAnchor(
            anchorX = 400f,
            anchorY = 150f,
            dirDx = 0f,
            dirDy = -120f,
            screenWidth = 800,
            screenHeight = 1340
        )
        assertTrue("Reanchor Y ($reanchorY) should shift away from top margin for generous runway", reanchorY > 500f)
    }

    @Test
    fun momentumPhysicsEngineGlidesContinuouslyAndDecaysExponentially() {
        val engine = ScrollGestureHelper.MomentumPhysicsEngine()

        // Single discrete wheel notch down (-120) -> immediate response + sustained kinetic glide
        engine.pushImpulse(deltaX = 0, deltaY = -120, nowMs = 1000L, isDiscreteWheel = true)
        assertTrue(engine.isActive())

        var totalDy = 0f
        var activeFrames = 0
        var prevSpeed = Float.MAX_VALUE
        for (frame in 1..60) {
            val step = engine.step(0.016667f)
            assertTrue("All glide steps must remain negative (downward), got ${step.dyPx}", step.dyPx <= 0f)
            totalDy += step.dyPx
            val speed = kotlin.math.abs(step.velocityY)
            assertTrue("Velocity must decay monotonically ($speed <= $prevSpeed)", speed <= prevSpeed + 0.01f)
            prevSpeed = speed
            if (step.active) {
                activeFrames++
            } else {
                break
            }
        }
        assertTrue("Expected smooth multi-frame glide (>= 15 frames), got $activeFrames", activeFrames >= 15)
        assertTrue("Expected substantial total scroll (> 140px), got $totalDy", totalDy < -140f)
        assertFalse(engine.isActive())
    }

    @Test
    fun momentumPhysicsEngineReversesInstantlyAndStopsOnInterrupt() {
        val engine = ScrollGestureHelper.MomentumPhysicsEngine()
        var t = 2000L
        repeat(4) {
            engine.pushImpulse(0, -120, t, isDiscreteWheel = true)
            t += 45L
        }
        val (_, downVel) = engine.currentVelocityPxPerSec()
        assertTrue("Expected strong downward velocity, got $downVel", downVel < -500f)

        // Opposite direction impulse immediately cancels prior downward momentum
        engine.pushImpulse(0, 120, t + 20L, isDiscreteWheel = true)
        val (_, upVel) = engine.currentVelocityPxPerSec()
        assertTrue("Expected positive upward velocity immediately on reversal, got $upVel", upVel > 0f)

        // Click / releaseAll interrupt stops physics dead
        engine.stop()
        assertFalse(engine.isActive())
        val step = engine.step(0.016667f)
        assertEquals(0f, step.dyPx, 0.001f)
        assertFalse(step.active)
    }

    @Test
    fun pxToMouseNotchesPreservesCanonicalAxisSigns() {
        // Finger drag down (+156px) -> wheel up (+1.0 vScroll); finger drag left (-128px) -> scroll right (+1.0 hScroll)
        val (hScroll, vScroll) = ScrollGestureHelper.pxToMouseNotches(-128f, 156f, isDiscreteWheel = true)
        assertEquals(1.0f, hScroll, 0.01f)
        assertEquals(1.0f, vScroll, 0.01f)
    }

    @Test
    fun isolatedTouchpadMicroNudgeHasZeroRunawayCoastAndRespectsEdgeMargins() {
        val engine = ScrollGestureHelper.MomentumPhysicsEngine()
        // Single tiny isolated touchpad nudge after idle -> 1:1 direct step with zero coast velocity
        engine.pushImpulse(deltaX = 0, deltaY = -10, nowMs = 5000L, isDiscreteWheel = false)
        assertEquals(Pair(0f, 0f), engine.currentVelocityPxPerSec())
        val step = engine.step(0.016667f)
        assertTrue("Direct nudge should move ~10.67px downward", step.dyPx in -11.5f..-10.0f)
        assertFalse("Isolated micro-nudge must not launch kinetic coast", step.active)
        assertFalse(engine.isActive())

        // Sustained fast touchpad flick builds kinetic momentum
        var t = 6000L
        repeat(5) {
            engine.pushImpulse(deltaX = 0, deltaY = -60, nowMs = t, isDiscreteWheel = false)
            t += 12L
        }
        assertTrue("Fast sustained swipe should activate momentum", engine.isActive())
        val (_, vy) = engine.currentVelocityPxPerSec()
        assertTrue("Expected high negative velocity, got $vy", vy < -1000f)

        // Horizontal swipe near left/right edge clears >= 72px system edge-back gesture zone
        val leftEdge = ScrollGestureHelper.computeSwipeSegment(
            deltaX = -120,
            deltaY = 0,
            pxX = 10f,
            pxY = 600f,
            screenWidth = 800,
            screenHeight = 1340
        )!!
        assertTrue("Horizontal swipe startX (${leftEdge.startX}) must clear 72px edge zone", leftEdge.startX >= 72f)
        val rightEdge = ScrollGestureHelper.computeSwipeSegment(
            deltaX = 120,
            deltaY = 0,
            pxX = 795f,
            pxY = 600f,
            screenWidth = 800,
            screenHeight = 1340
        )!!
        assertTrue("Horizontal swipe startX (${rightEdge.startX}) must clear 72px right edge zone", rightEdge.startX <= 800f - 72f)
    }
}
