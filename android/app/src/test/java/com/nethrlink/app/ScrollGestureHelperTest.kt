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
        assertTrue("Expected logarithmic damped gain in 1.15..1.42x, was ${tracker.touchpadAccelerationGain()}", tracker.touchpadAccelerationGain() in 1.15f..1.42f)

        // Finger lifts 58ms after last sample
        val (vx, vy) = tracker.computeReleaseVelocity(nowMs = t + 46L, isDiscreteWheel = false)
        assertTrue("Expected natural negative vy exit velocity, was $vy", vy in -2.30f..-1.20f)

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
        assertTrue("Expected natural kinetic exit speed in 1.10..2.35 px/ms, was ${release.exitSpeedPxPerMs}", release.exitSpeedPxPerMs in 1.10f..2.35f)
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
        // Sudden reversal upward clears downward velocity without launching a single-sample fling
        tracker.recordCanonicalSample(0, 30, t, isDiscreteWheel = false)
        acc.pushSmoothDelta(0, 30, gain = tracker.touchpadAccelerationGain(), isDiscreteWheel = false)

        val (_, vySingleRev) = tracker.computeReleaseVelocity(nowMs = t + 20L, isDiscreteWheel = false)
        assertEquals("Single reversal sample should stop prior downward velocity at 0", 0f, vySingleRev, 0.001f)
        // Second sample in upward direction establishes real upward momentum
        tracker.recordCanonicalSample(0, 30, t + 12L, isDiscreteWheel = false)
        val (_, vy) = tracker.computeReleaseVelocity(nowMs = t + 32L, isDiscreteWheel = false)
        assertTrue("Expected positive vy after reversal continuation, was $vy", vy > 0f)
        val step = acc.consumeStep(minStepPx = 1f)
        assertNotNull(step)
        assertTrue("Expected positive accumulated dy after reversal, was ${step!!.second}", step.second > 0f)
    }

    @Test
    fun mouseWheelStepsAreControlledAndAccelerateOnRapidSpins() {
        val tracker = ScrollGestureHelper.ScrollVelocityTracker()
        val acc = ScrollGestureHelper.ScrollAccumulator()

        // Single discrete wheel notch stays in ~40-90px precision band with zero coast fling
        tracker.recordCanonicalSample(0, -120, nowMs = 5000L, isDiscreteWheel = true)
        assertEquals(1.0f, tracker.wheelStepGain(), 0.01f)
        acc.pushSmoothDelta(0, -120, gain = tracker.wheelStepGain(), isDiscreteWheel = true)
        val singleStep = acc.consumeStep(minStepPx = 1f)!!
        assertEquals(-84f, singleStep.second, 0.5f)
        val singleDur = ScrollGestureHelper.computeStrokeDurationMs(
            distancePx = 84f,
            isContinuation = false,
            targetSpeedPxPerMs = tracker.computeTargetSwipeSpeedPxPerMs(isDiscreteWheel = true),
            isDiscreteWheel = true
        )
        assertTrue("Mouse wheel stroke duration ($singleDur ms) should feel snappy (<= 64ms)", singleDur <= 64L)
        val (_, singleVy) = tracker.computeReleaseVelocity(nowMs = 5040L, isDiscreteWheel = true)
        assertEquals("Single isolated wheel notch must not launch kinetic fling", 0f, singleVy, 0.001f)

        // Rapid multi-notch wheel spin
        tracker.recordCanonicalSample(0, -120, nowMs = 5060L, isDiscreteWheel = true)
        tracker.recordCanonicalSample(0, -120, nowMs = 5120L, isDiscreteWheel = true)
        tracker.recordCanonicalSample(0, -120, nowMs = 5180L, isDiscreteWheel = true)
        assertTrue("Rapid wheel spin gain should exceed 1.4x, was ${tracker.wheelStepGain()}", tracker.wheelStepGain() > 1.4f)
        val (_, vy) = tracker.computeReleaseVelocity(nowMs = 5230L, isDiscreteWheel = true)
        assertTrue("Rapid wheel spin should release with smooth coast velocity, was $vy", vy < -1.0f)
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
            val step = engine.step(0.016667f, nowMs = 1000L + frame * 17L)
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
        assertTrue("Expected smooth multi-frame glide (>= 10 frames), got $activeFrames", activeFrames >= 10)
        assertTrue("Expected controlled total scroll (> 65px), got $totalDy", totalDy < -65f)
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
        // Finger drag down (+84px) -> wheel up (+1.0 vScroll); finger drag left (-72px) -> scroll right (+1.0 hScroll)
        val (hScroll, vScroll) = ScrollGestureHelper.pxToMouseNotches(-72f, 84f, isDiscreteWheel = true)
        assertEquals(1.0f, hScroll, 0.01f)
        assertEquals(1.0f, vScroll, 0.01f)
    }

    @Test
    fun isolatedTouchpadMicroNudgeHasZeroRunawayCoastAndRespectsEdgeMargins() {
        val engine = ScrollGestureHelper.MomentumPhysicsEngine()
        // Single tiny isolated touchpad nudge after idle -> 1:1 direct step with zero coast velocity
        engine.pushImpulse(deltaX = 0, deltaY = -10, nowMs = 5000L, isDiscreteWheel = false)
        assertEquals(Pair(0f, 0f), engine.currentVelocityPxPerSec())
        val step = engine.step(0.016667f, nowMs = 5016L)
        assertTrue("Direct nudge should move ~10.67px downward", step.dyPx in -11.5f..-10.0f)
        assertFalse("Isolated micro-nudge must not launch kinetic coast", step.active)
        assertFalse(engine.isActive())

        // Sustained fast touchpad flick applies logarithmic delta & velocity damping without runaway surging
        var t = 6000L
        var activeStep: ScrollGestureHelper.MomentumPhysicsEngine.PhysicsStep? = null
        repeat(5) {
            engine.pushImpulse(deltaX = 0, deltaY = -60, nowMs = t, isDiscreteWheel = false)
            activeStep = engine.step(0.012f, nowMs = t)
            t += 12L
        }
        assertTrue("Fast sustained swipe should activate momentum", engine.isActive())
        assertTrue("Expected smooth per-frame step in -96..-45px (non-runaway), got ${activeStep!!.dyPx}", activeStep!!.dyPx in -96.0f..-45.0f)
        val (_, vy) = engine.currentVelocityPxPerSec()
        assertTrue("Expected smooth high velocity in -3250..-1400 px/s, got $vy", vy in -3250f..-1400f)
        val liftStep = engine.step(0.016f, nowMs = t + 50L)
        assertTrue("Coast should engage smoothly after finger lift without lockup or runaway, got $liftStep", liftStep.dyPx in -62f..-24f && liftStep.active)

        // Horizontal swipe near left/right edge clears >= 56dp system edge-back gesture zone at high DPI too
        val leftEdge = ScrollGestureHelper.computeSwipeSegment(
            deltaX = -120,
            deltaY = 0,
            pxX = 10f,
            pxY = 600f,
            screenWidth = 800,
            screenHeight = 1340,
            density = 2.0f
        )!!
        assertTrue("Horizontal swipe startX (${leftEdge.startX}) must clear 56dp (112px) edge zone", leftEdge.startX >= 112f)
        val rightEdge = ScrollGestureHelper.computeSwipeSegment(
            deltaX = 120,
            deltaY = 0,
            pxX = 795f,
            pxY = 600f,
            screenWidth = 800,
            screenHeight = 1340,
            density = 2.0f
        )!!
        assertTrue("Horizontal swipe startX (${rightEdge.startX}) must clear 56dp (112px) right edge zone", rightEdge.startX <= 800f - 112f)
    }

    @Test
    fun diagonal2DScrollAndZeroFlingReleaseHoldPreservePrecision() {
        val diag = ScrollGestureHelper.computeSwipeSegment(
            deltaX = -60,
            deltaY = -60,
            pxX = 400f,
            pxY = 600f,
            screenWidth = 800,
            screenHeight = 1340,
            density = 1.33125f
        )!!
        assertTrue("Expected combined +X and -Y drag", diag.endX > diag.startX && diag.endY < diag.startY)

        // Zero-fling lift must hold >= 44ms (> AOSP 40ms ASSUME_POINTER_STOPPED_TIME)
        val releaseHold = ScrollGestureHelper.computeKineticReleaseSegment(
            curX = 400f,
            curY = 600f,
            vxPxPerMs = 0f,
            vyPxPerMs = 0f,
            screenWidth = 800,
            screenHeight = 1340,
            density = 1.33125f
        )!!
        assertEquals(0f, releaseHold.exitSpeedPxPerMs, 0.001f)
        assertTrue("Zero-fling release hold (${releaseHold.durationMs}ms) must exceed 40ms VelocityTracker horizon", releaseHold.durationMs >= 44L)
    }

    @Test
    fun discreteWheelGainAndTouchpadGainStayPositiveAndBounded() {
        val tracker = ScrollGestureHelper.ScrollVelocityTracker()
        var now = 1000L
        repeat(6) {
            tracker.recordCanonicalSample(0, -120, now, isDiscreteWheel = true)
            now += 35L
        }
        val wheelGain = tracker.wheelStepGain()
        assertTrue("Wheel gain ($wheelGain) must stay finite and in [0.5, 4.0]", wheelGain in 0.5f..4.0f)

        tracker.reset()
        repeat(6) {
            tracker.recordCanonicalSample(0, -45, now, isDiscreteWheel = false)
            now += 16L
        }
        val touchGain = tracker.touchpadAccelerationGain()
        assertTrue("Touchpad gain ($touchGain) must stay finite and in [0.5, 4.0]", touchGain in 0.5f..4.0f)
    }

    @Test
    fun discreteWheelIdleTimeoutVsTouchpadIdleTimeout() {
        val tracker = ScrollGestureHelper.ScrollVelocityTracker()
        val wheelTimeout = tracker.computeIdleTimeoutMs(isDiscreteWheel = true)
        val touchpadTimeout = tracker.computeIdleTimeoutMs(isDiscreteWheel = false)
        assertEquals(55L, wheelTimeout)
        assertTrue(touchpadTimeout >= wheelTimeout)
    }

    @Test
    fun wheelVelocityTrackerResetsConsecutiveStreakWhenDirectionReverses() {
        val tracker = ScrollGestureHelper.ScrollVelocityTracker()
        tracker.recordCanonicalSample(0, -120, 1000L, isDiscreteWheel = true)
        tracker.recordCanonicalSample(0, -120, 1030L, isDiscreteWheel = true)
        val rampUp = tracker.wheelStepGain()
        tracker.recordCanonicalSample(0, 120, 1055L, isDiscreteWheel = true)
        val reversed = tracker.wheelStepGain()
        assertTrue("Reversal should step back down ($reversed <= $rampUp)", reversed <= rampUp)
    }

    @Test
    fun scrollAccumulatorPreservesFractionalSubPixelRemainders() {
        val acc = ScrollGestureHelper.ScrollAccumulator()
        // Tiny sub-threshold deltas must accumulate until crossing minStepPx
        acc.pushPixelDelta(0f, -0.3f)
        assertEquals(null, acc.consumeStep(minStepPx = 1.0f))
        acc.pushPixelDelta(0f, -0.9f)
        val step = acc.consumeStep(minStepPx = 1.0f)
        assertTrue("Accumulated delta should emit once >= 1.0px", step != null && step.second <= -1.0f)
    }

    @Test
    fun computeSwipeSegmentReturnsNullForZeroOrTinyScrollDeltas() {
        assertEquals(null, ScrollGestureHelper.computeSwipeSegment(0, 0, 400f, 600f, 800, 1340, 1.5f))
        assertEquals(null, ScrollGestureHelper.computeSwipeSegmentFromPx(0f, 0f, 400f, 600f, 800, 1340, 1.5f))
    }

    @Test
    fun computeStrokeDurationClampsSmoothlyBetweenFastAndSlowSwipes() {
        val shortDur = ScrollGestureHelper.computeStrokeDurationMs(8f, isContinuation = true, targetSpeedPxPerMs = 2.0f, isDiscreteWheel = false)
        val longDur = ScrollGestureHelper.computeStrokeDurationMs(400f, isContinuation = false, targetSpeedPxPerMs = 0.5f, isDiscreteWheel = true)
        assertTrue(shortDur in 4L..300L)
        assertTrue(longDur >= shortDur)
    }

    @Test
    fun momentumPhysicsEngineCancelsHorizontalVelocityOnImmediateReversal() {
        val engine = ScrollGestureHelper.MomentumPhysicsEngine()
        var t = 1000L
        repeat(5) {
            engine.pushImpulse(deltaX = -90, deltaY = 0, nowMs = t, isDiscreteWheel = false)
            t += 16L
        }
        val (vx1, _) = engine.currentVelocityPxPerSec()
        assertTrue("Expected positive horizontal drag velocity, got $vx1", vx1 > 100f)

        engine.pushImpulse(deltaX = 120, deltaY = 0, nowMs = t + 16L, isDiscreteWheel = false)
        val (vx2, _) = engine.currentVelocityPxPerSec()
        assertTrue("Horizontal velocity should reverse cleanly ($vx2 <= $vx1)", vx2 < vx1)
    }

    @Test
    fun horizontalSwipeNearLeftEdgeShiftsStartInwardPast48dp() {
        val seg = ScrollGestureHelper.computeSwipeSegment(
            deltaX = 120,
            deltaY = 0,
            pxX = 8f,
            pxY = 670f,
            screenWidth = 800,
            screenHeight = 1340,
            density = 1.33125f
        )!!
        val minMargin48dp = 48f * 1.33125f
        assertTrue(seg.endX >= minMargin48dp)
        assertTrue(seg.startX > seg.endX)
    }

    @Test
    fun horizontalSwipeNearRightEdgeShiftsStartInwardPast48dp() {
        val seg = ScrollGestureHelper.computeSwipeSegment(
            deltaX = -120,
            deltaY = 0,
            pxX = 795f,
            pxY = 670f,
            screenWidth = 800,
            screenHeight = 1340,
            density = 1.33125f
        )!!
        val maxSafe = 800f - 48f * 1.33125f
        assertTrue(seg.endX <= maxSafe)
        assertTrue(seg.endX > seg.startX)
    }

    @Test
    fun horizontalReanchorShiftsInwardWhenCursorFacesLeftWall() {
        val (ax, ay) = ScrollGestureHelper.computeReanchorAnchor(
            anchorX = 110f,
            anchorY = 670f,
            dirDx = -200f,
            dirDy = 0f,
            screenWidth = 800,
            screenHeight = 1340,
            density = 1.33125f
        )
        assertTrue("Expected reanchorX ($ax) shifted rightward for left-drag runway", ax > 350f)
        assertEquals(670f, ay, 1f)
    }

    @Test
    fun horizontalReanchorShiftsInwardWhenCursorFacesRightWall() {
        val (ax, _) = ScrollGestureHelper.computeReanchorAnchor(
            anchorX = 690f,
            anchorY = 670f,
            dirDx = 200f,
            dirDy = 0f,
            screenWidth = 800,
            screenHeight = 1340,
            density = 1.33125f
        )
        assertTrue("Expected reanchorX ($ax) shifted leftward for right-drag runway", ax < 450f)
    }

    @Test
    fun horizontalBoundaryClipPreservesMarginAndTracksRemainder() {
        val clip = ScrollGestureHelper.computeBoundaryClippedStep(
            curX = 130f,
            curY = 670f,
            deltaPxX = -140f,
            deltaPxY = 0f,
            screenWidth = 800,
            screenHeight = 1340,
            density = 1.33125f
        )
        assertNotNull(clip.clippedSegment)
        assertTrue(clip.clippedSegment!!.endX >= 72f)
        assertTrue(clip.remainingDx < 0f)
    }

    @Test
    fun horizontalKineticReleaseSegmentRespectsSafeBoundsAndSpeedCap() {
        val release = ScrollGestureHelper.computeKineticReleaseSegment(
            curX = 400f,
            curY = 670f,
            vxPxPerMs = -4.5f,
            vyPxPerMs = 0f,
            screenWidth = 800,
            screenHeight = 1340,
            density = 1.33125f
        )!!
        assertTrue(release.segment.endX < release.segment.startX)
        assertTrue(release.exitSpeedPxPerMs in 2.0f..3.0f)
    }

    @Test
    fun horizontalContinuationDetectsOutOfBoundsAtRightEdge() {
        val res = ScrollGestureHelper.computeContinuationSegment(
            curX = 700f,
            curY = 670f,
            deltaPxX = 60f,
            deltaPxY = 0f,
            screenWidth = 800,
            screenHeight = 1340,
            density = 1.33125f
        )
        assertTrue(res.outOfBounds)
        assertNull(res.segment)
    }

    @Test
    fun horizontalMomentumEngineTracksFastSwipeAndDecaysAfterLift() {
        val engine = ScrollGestureHelper.MomentumPhysicsEngine()
        var t = 1000L
        repeat(5) {
            engine.pushImpulse(deltaX = 60, deltaY = 0, nowMs = t, isDiscreteWheel = false)
            engine.step(0.012f, nowMs = t)
            t += 12L
        }
        val (vx, vy) = engine.currentVelocityPxPerSec()
        assertTrue("Expected negative vx for +deltaX swipe, got $vx", vx < -500f)
        assertEquals(0f, vy, 0.01f)
        val coast = engine.step(0.016f, nowMs = t + 50L)
        assertTrue(coast.dxPx < 0f && coast.active)
    }

    @Test
    fun horizontalAccumulatorReversesCleanlyOnSignFlip() {
        val acc = ScrollGestureHelper.ScrollAccumulator()
        acc.pushSmoothDelta(deltaX = 60, deltaY = 0, gain = 1.45f, isDiscreteWheel = false)
        acc.pushSmoothDelta(deltaX = -45, deltaY = 0, gain = 1.45f, isDiscreteWheel = false)
        val step = acc.consumeStep(minStepPx = 1f)!!
        assertTrue("Expected positive touch dx after negative deltaX reversal, got ${step.first}", step.first > 0f)
    }

    @Test
    fun pxToMouseNotchesConvertsBothDirectionsSymmetrically() {
        val (hRight, _) = ScrollGestureHelper.pxToMouseNotches(-104f, 0f, isDiscreteWheel = false)
        val (hLeft, _) = ScrollGestureHelper.pxToMouseNotches(104f, 0f, isDiscreteWheel = false)
        assertEquals(1.0f, hRight, 0.01f)
        assertEquals(-1.0f, hLeft, 0.01f)
    }

    @Test
    fun touchSlopBreakinPreservesPureHorizontalDirection() {
        val (bxLeft, byLeft) = ScrollGestureHelper.applyTouchSlopBreakin(-20f, 0f)
        assertTrue(bxLeft < -30f)
        assertEquals(0f, byLeft, 0.001f)
        val (bxRight, byRight) = ScrollGestureHelper.applyTouchSlopBreakin(20f, 0f)
        assertTrue(bxRight > 30f)
        assertEquals(0f, byRight, 0.001f)
    }

    @Test
    fun scaleAxisPxScalesHorizontalNotchesSubLinearlyPastOneNotch() {
        val one = ScrollGestureHelper.scaleAxisPx(120, 104f)
        val four = ScrollGestureHelper.scaleAxisPx(480, 104f)
        assertEquals(104f, one, 0.1f)
        assertTrue(four > one * 2f && four < one * 4f)
    }

    @Test
    fun momentumPhysicsEngineHandsOffFromDragToCoastWithoutMultiFrameHitch() {
        val engine = ScrollGestureHelper.MomentumPhysicsEngine()
        var t = 1000L
        repeat(4) {
            engine.pushImpulse(deltaX = 0, deltaY = -45, nowMs = t, isDiscreteWheel = false)
            val drag = engine.step(0.016667f, nowMs = t)
            assertTrue("Active drag step should move downward", drag.dyPx < -30f)
            t += 16L
        }
        // Very next 60Hz frame (16ms after last input, well below old 44ms dead zone) must coast immediately
        val firstCoast = engine.step(0.016667f, nowMs = t)
        assertTrue("Expected immediate coast handoff at +16ms without zero-frame hitch, got $firstCoast", firstCoast.dyPx < -15f && firstCoast.active)
    }

    @Test
    fun momentumPhysicsEnginePreservesMomentumOnSingleFastFlickWhileStoppingMicroNudges() {
        val engine = ScrollGestureHelper.MomentumPhysicsEngine()
        // Strong single-packet flick (~64px base >= 42px) retains kinetic glide
        engine.pushImpulse(deltaX = 0, deltaY = -60, nowMs = 2000L, isDiscreteWheel = false)
        assertTrue("Strong single flick should stay active for smooth coast", engine.isActive())
        val (_, vy) = engine.currentVelocityPxPerSec()
        assertTrue("Expected negative coast velocity on fast flick, got $vy", vy < -500f)

        // Small single micro-nudge still stops 1:1 with zero coast
        engine.stop()
        engine.pushImpulse(deltaX = 0, deltaY = -10, nowMs = 3000L, isDiscreteWheel = false)
        assertEquals(Pair(0f, 0f), engine.currentVelocityPxPerSec())
        val nudgeStep = engine.step(0.016667f, nowMs = 3016L)
        assertFalse("Micro-nudge must not launch coast", nudgeStep.active)
        assertFalse(engine.isActive())
    }

    @Test
    fun quantizedMouseScrollPreservesSubPixelRemainderAndCapsSingleFrameJumps() {
        val acc = ScrollGestureHelper.ScrollAccumulator()
        val factor = 85.2f // SM-X115 64dp * 1.33125

        // Sub-pixel input (< 1.502 physics px) stays buffered until crossing 1 full Android pixel
        acc.pushPixelDelta(0f, -0.9f)
        assertNull(acc.consumeQuantizedMouseScroll(factor, factor, isDiscreteWheel = false))
        acc.pushPixelDelta(0f, -0.9f) // total -1.8px -> 1 Android px (-1.502px consumed, -0.298px retained)
        val first = acc.consumeQuantizedMouseScroll(factor, factor, isDiscreteWheel = false)
        assertNotNull(first)
        assertEquals(-1, (first!!.vScroll * factor).toInt())

        // Large single burst is capped per frame and drains smoothly without losing pixels
        acc.clearAxis(clearY = true)
        acc.pushPixelDelta(0f, -240f) // ~159.7 Android px
        var totalAndroidPx = 0
        var frames = 0
        while (true) {
            val step = acc.consumeQuantizedMouseScroll(factor, factor, isDiscreteWheel = false, maxAndroidPxPerStep = 64) ?: break
            val framePx = (step.vScroll * factor).toInt()
            assertTrue("Single-frame step ($framePx) must respect 64px cap", framePx in -64..-1)
            totalAndroidPx += framePx
            frames++
        }
        assertTrue("Burst should distribute smoothly over >= 2 frames, took $frames", frames >= 2)
        assertEquals(-159, totalAndroidPx)
    }

    @Test
    fun verticalScrollPreservesOneToOneMicroTicksAndSmoothlyCoastsDownFlicks() {
        // Low-speed / short ticks preserve 1:1 fingertip pacing
        assertEquals(-12f, ScrollGestureHelper.dampedVerticalPixelDelta(-12f), 0.001f)
        assertEquals(24f, ScrollGestureHelper.dampedVerticalPixelDelta(24f), 0.001f)
        assertEquals(1.0f, ScrollGestureHelper.verticalLogVelocityGain(220f), 0.001f)

        // Rapid bursts compress logarithmically and never exceed 1.42x gain
        val compressed = ScrollGestureHelper.dampedVerticalPixelDelta(-240f)
        assertTrue("Expected large spike compressed smoothly into -100..-60px, got $compressed", compressed in -100f..-60f)
        assertTrue(ScrollGestureHelper.verticalLogVelocityGain(6000f) <= 1.42f)

        // Continuous vertical coast keeps smooth 0.944x decay per 60Hz tick (stronger flick coast without lockup)
        val engine = ScrollGestureHelper.MomentumPhysicsEngine()
        var t = 1000L
        repeat(8) {
            engine.pushImpulse(deltaX = 0, deltaY = -90, nowMs = t, isDiscreteWheel = false)
            engine.step(0.016667f, nowMs = t)
            t += 16L
        }
        val (_, peakVy) = engine.currentVelocityPxPerSec()
        assertTrue("Continuous swipe velocity ($peakVy) must sustain momentum without exceeding 3250 px/s", kotlin.math.abs(peakVy) in 2000f..3250f)

        val frame1 = engine.step(0.016667f, nowMs = t + 16L)
        val frame2 = engine.step(0.016667f, nowMs = t + 33L)
        assertEquals(frame1.velocityY * 0.944f, frame2.velocityY, 1.5f)
        // Sustained coast distance stays strong (~650-950px) without runaway overscroll
        var totalCoastDy = kotlin.math.abs(frame1.dyPx) + kotlin.math.abs(frame2.dyPx)
        var coastT = t + 50L
        repeat(45) {
            val step = engine.step(0.016667f, nowMs = coastT)
            totalCoastDy += kotlin.math.abs(step.dyPx)
            coastT += 16L
        }
        assertTrue("Coast distance ($totalCoastDy px) should coast briskly without runaway overscroll", totalCoastDy in 500f..1100f)

        // Fast flick reversal clears prior negative direct/coast momentum without opposite leak
        engine.pushImpulse(deltaX = 0, deltaY = 30, nowMs = coastT + 10L, isDiscreteWheel = false)
        val revStep = engine.step(0.016667f, nowMs = coastT + 10L)
        assertTrue("Fast flick reversal must emit zero residual downward scroll, got ${revStep.dyPx}", revStep.dyPx >= 0f)
    }
}
