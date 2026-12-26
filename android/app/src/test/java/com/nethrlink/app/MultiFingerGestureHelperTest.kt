package com.nethrlink.app

import com.nethrlink.app.accessibility.MultiFingerGestureHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class MultiFingerGestureHelperTest {

    @Test
    fun pinchZoomSpreadsOutwardOnPositiveDeltaAndPinchesInwardOnNegativeDelta() {
        val zoomIn = MultiFingerGestureHelper.computePinchZoom(
            centerX = 670f,
            centerY = 400f,
            deltaY = 120,
            screenWidth = 1340,
            screenHeight = 800,
            density = 1.5f,
            isDiscreteWheel = true
        )
        assertNotNull(zoomIn)
        val inStartDist = hypot((zoomIn!!.start2X - zoomIn.start1X).toDouble(), (zoomIn.start2Y - zoomIn.start1Y).toDouble())
        val inEndDist = hypot((zoomIn.end2X - zoomIn.end1X).toDouble(), (zoomIn.end2Y - zoomIn.end1Y).toDouble())
        assertTrue("Expected positive deltaY to spread fingers outward ($inStartDist -> $inEndDist)", inEndDist > inStartDist + 15.0)

        val zoomOut = MultiFingerGestureHelper.computePinchZoom(
            centerX = 670f,
            centerY = 400f,
            deltaY = -120,
            screenWidth = 1340,
            screenHeight = 800,
            density = 1.5f,
            isDiscreteWheel = true
        )
        assertNotNull(zoomOut)
        val outStartDist = hypot((zoomOut!!.start2X - zoomOut.start1X).toDouble(), (zoomOut.start2Y - zoomOut.start1Y).toDouble())
        val outEndDist = hypot((zoomOut.end2X - zoomOut.end1X).toDouble(), (zoomOut.end2Y - zoomOut.end1Y).toDouble())
        assertTrue("Expected negative deltaY to pinch fingers inward ($outStartDist -> $outEndDist)", outEndDist < outStartDist - 15.0)
    }

    @Test
    fun pinchZoomStaysClampedWithinSafeEdgeMarginsAtScreenCorners() {
        val margin = MultiFingerGestureHelper.safeMarginPx(800, 1340, 1.5f)
        val spec = MultiFingerGestureHelper.computePinchZoom(
            centerX = 5f,
            centerY = 5f,
            deltaY = 240,
            screenWidth = 800,
            screenHeight = 1340,
            density = 1.5f,
            isDiscreteWheel = false
        )
        assertNotNull(spec)
        assertTrue(spec!!.start1X >= margin && spec.end1X >= margin)
        assertTrue(spec.start1Y >= margin && spec.end1Y >= margin)
        assertTrue(spec.start2X <= 799f - margin && spec.end2X <= 799f - margin)
        assertTrue(spec.start2Y <= 1339f - margin && spec.end2Y <= 1339f - margin)
    }

    @Test
    fun twoFingerPanMovesBothFingersInParallelAndRespectsCanonicalDirection() {
        val panDown = MultiFingerGestureHelper.computeTwoFingerPan(
            centerX = 500f,
            centerY = 600f,
            deltaX = 0,
            deltaY = -120,
            screenWidth = 1340,
            screenHeight = 800,
            density = 1.5f,
            isDiscreteWheel = true
        )
        assertNotNull(panDown)
        val dy1 = panDown!!.end1Y - panDown.start1Y
        val dy2 = panDown.end2Y - panDown.start2Y
        assertTrue("Negative deltaY scrolls viewport down (fingers drag up)", dy1 < -20f && dy2 < -20f)
        assertEquals(dy1, dy2, 0.5f)
        val sep = hypot((panDown.start2X - panDown.start1X).toDouble(), (panDown.start2Y - panDown.start1Y).toDouble())
        assertTrue("Expected two fingers clearly separated perpendicular to motion", sep >= 30.0)
    }

    @Test
    fun zeroDeltasReturnNullWithoutDispatch() {
        assertNull(MultiFingerGestureHelper.computePinchZoom(300f, 300f, 0, 800, 1340, 1.5f, true))
        assertNull(MultiFingerGestureHelper.computeTwoFingerPan(300f, 300f, 0, 0, 800, 1340, 1.5f, true))
    }

    @Test
    fun twoFingerPanRespectsHorizontalDirectionsAndEdgeMargins() {
        val margin = MultiFingerGestureHelper.safeMarginPx(1340, 800, 1.5f)
        val panLeft = MultiFingerGestureHelper.computeTwoFingerPan(
            centerX = 10f,
            centerY = 400f,
            deltaX = -120,
            deltaY = 0,
            screenWidth = 1340,
            screenHeight = 800,
            density = 1.5f,
            isDiscreteWheel = true
        )!!
        assertTrue(panLeft.end1X > panLeft.start1X)
        assertTrue(panLeft.start1X >= margin && panLeft.start2X >= margin)
        assertTrue(panLeft.end1X <= 1339f - margin && panLeft.end2X <= 1339f - margin)
    }

    @Test
    fun pinchZoomHandlesSmallTouchpadStepsWithShorterGestureDuration() {
        val wheelZoom = MultiFingerGestureHelper.computePinchZoom(670f, 400f, 120, 1340, 800, 1.5f, isDiscreteWheel = true)!!
        val touchZoom = MultiFingerGestureHelper.computePinchZoom(670f, 400f, 40, 1340, 800, 1.5f, isDiscreteWheel = false)!!
        assertTrue(touchZoom.durationMs < wheelZoom.durationMs)
    }

    @Test
    fun twoFingerPanRejectsTooSmallScreenDimensionsSafely() {
        assertNull(MultiFingerGestureHelper.computePinchZoom(2f, 2f, 120, 4, 4, 1f, true))
        assertNull(MultiFingerGestureHelper.computeTwoFingerPan(2f, 2f, 0, -120, 4, 4, 1f, true))
        assertNull(MultiFingerGestureHelper.computePinchZoom(Float.NaN, 100f, 120, 800, 1340, 1.5f, true))
    }

    @Test
    fun pinchZoomClampsExcessiveNotchDeltaToVisibleSafeSpan() {
        val margin = MultiFingerGestureHelper.safeMarginPx(800, 1340, 1.5f)
        val bigZoom = MultiFingerGestureHelper.computePinchZoom(400f, 670f, 2400, 800, 1340, 1.5f, true)!!
        assertTrue(bigZoom.end1X >= margin && bigZoom.end2X <= 799f - margin)
        assertTrue(bigZoom.end1Y >= margin && bigZoom.end2Y <= 1339f - margin)
    }

    @Test
    fun twoFingerPanUsesParallelOffsetsPerpendicularToMotionAxis() {
        val pan = MultiFingerGestureHelper.computeTwoFingerPan(
            centerX = 670f,
            centerY = 400f,
            deltaX = 0,
            deltaY = 120,
            screenWidth = 1340,
            screenHeight = 800,
            density = 1.5f,
            isDiscreteWheel = false
        )!!
        assertTrue(pan.start1X != pan.start2X)
        assertEquals(pan.end1X - pan.start1X, pan.end2X - pan.start2X, 0.5f)
        assertEquals(pan.end1Y - pan.start1Y, pan.end2Y - pan.start2Y, 0.5f)
    }

    @Test
    fun pinchZoomUsesCloserCenterOffsetsWhenInsideMiddleViewport() {
        val p = MultiFingerGestureHelper.computePinchZoom(400f, 670f, -120, 800, 1340, 1.5f, true)!!
        val startMidX = (p.start1X + p.start2X) * 0.5f
        val startMidY = (p.start1Y + p.start2Y) * 0.5f
        assertEquals(400f, startMidX, 2.0f)
        assertEquals(670f, startMidY, 2.0f)
    }

    @Test
    fun pinchZoomFingersMoveAlongOppositeDiagonalVectors() {
        val pinch = MultiFingerGestureHelper.computePinchZoom(500f, 500f, 120, 1000, 1000, 1.0f, true)!!
        val dx1 = pinch.end1X - pinch.start1X
        val dy1 = pinch.end1Y - pinch.start1Y
        val dx2 = pinch.end2X - pinch.start2X
        val dy2 = pinch.end2Y - pinch.start2Y
        assertEquals(-dx1, dx2, 0.5f)
        assertEquals(-dy1, dy2, 0.5f)
    }

    @Test
    fun multiFingerAccumulatorCoalescesMicroStepsAndResetsOnReversalOrModeSwitch() {
        val acc = MultiFingerGestureHelper.MultiFingerAccumulator()
        acc.push(MultiFingerGestureHelper.MultiFingerMode.PINCH, 0, 8, 400f, 600f, isDiscreteWheel = false)
        assertNull(acc.consumeIfReady(minUnits = 15))
        acc.push(MultiFingerGestureHelper.MultiFingerMode.PINCH, 0, 10, 402f, 604f, isDiscreteWheel = false)
        val zoomIn = acc.consumeIfReady(minUnits = 15)
        assertNotNull(zoomIn)
        assertEquals(MultiFingerGestureHelper.MultiFingerMode.PINCH, zoomIn!!.first)
        assertEquals(18, zoomIn.third)

        // Direction reversal clears opposite remainder immediately
        acc.push(MultiFingerGestureHelper.MultiFingerMode.PINCH, 0, 10, 400f, 600f, isDiscreteWheel = false)
        acc.push(MultiFingerGestureHelper.MultiFingerMode.PINCH, 0, -20, 400f, 600f, isDiscreteWheel = false)
        val zoomOut = acc.consumeIfReady(minUnits = 15)
        assertNotNull(zoomOut)
        assertEquals(-20, zoomOut!!.third)

        // Switching to two-finger pan discards any leftover pinch delta
        acc.push(MultiFingerGestureHelper.MultiFingerMode.PINCH, 0, 10, 400f, 600f, isDiscreteWheel = false)
        acc.push(MultiFingerGestureHelper.MultiFingerMode.TWO_FINGER, -30, 0, 420f, 620f, isDiscreteWheel = false)
        val pan = acc.consumeIfReady(minUnits = 15)
        assertNotNull(pan)
        assertEquals(MultiFingerGestureHelper.MultiFingerMode.TWO_FINGER, pan!!.first)
        assertEquals(-30, pan.second)
        assertEquals(0, pan.third)
    }

    @Test
    fun twoFingerPanPositiveDeltaXDragsFingersLeftwardWithinBounds() {
        val margin = MultiFingerGestureHelper.safeMarginPx(800, 1340, 1.33125f)
        val pan = MultiFingerGestureHelper.computeTwoFingerPan(
            centerX = 400f,
            centerY = 670f,
            deltaX = 120,
            deltaY = 0,
            screenWidth = 800,
            screenHeight = 1340,
            density = 1.33125f,
            isDiscreteWheel = false
        )!!
        assertTrue(pan.end1X < pan.start1X && pan.end2X < pan.start2X)
        assertTrue(pan.end1X >= margin && pan.end2X >= margin)
    }

    @Test
    fun twoFingerPanSeparatesFingersVerticallyDuringHorizontalMotion() {
        val pan = MultiFingerGestureHelper.computeTwoFingerPan(
            centerX = 400f,
            centerY = 670f,
            deltaX = -120,
            deltaY = 0,
            screenWidth = 800,
            screenHeight = 1340,
            density = 1.33125f,
            isDiscreteWheel = false
        )!!
        assertEquals(pan.start1X, pan.start2X, 0.5f)
        assertTrue(kotlin.math.abs(pan.start2Y - pan.start1Y) > 20f)
    }

    @Test
    fun twoFingerAccumulatorCoalescesHorizontalMicroTicks() {
        val acc = MultiFingerGestureHelper.MultiFingerAccumulator()
        acc.push(MultiFingerGestureHelper.MultiFingerMode.TWO_FINGER, 6, 0, 400f, 670f, false)
        assertNull(acc.consumeIfReady(minUnits = 15))
        acc.push(MultiFingerGestureHelper.MultiFingerMode.TWO_FINGER, 12, 0, 400f, 670f, false)
        val res = acc.consumeIfReady(minUnits = 15)!!
        assertEquals(18, res.second)
        assertEquals(0, res.third)
    }

    @Test
    fun twoFingerAccumulatorClearsHorizontalRemainderOnReversal() {
        val acc = MultiFingerGestureHelper.MultiFingerAccumulator()
        acc.push(MultiFingerGestureHelper.MultiFingerMode.TWO_FINGER, 20, 0, 400f, 670f, false)
        acc.push(MultiFingerGestureHelper.MultiFingerMode.TWO_FINGER, -18, 0, 400f, 670f, false)
        val res = acc.consumeIfReady(minUnits = 15)!!
        assertEquals(-18, res.second)
    }

    @Test
    fun twoFingerAccumulatorResetClearsPendingState() {
        val acc = MultiFingerGestureHelper.MultiFingerAccumulator()
        acc.push(MultiFingerGestureHelper.MultiFingerMode.TWO_FINGER, 40, 0, 400f, 670f, false)
        acc.reset()
        assertEquals(MultiFingerGestureHelper.MultiFingerMode.NONE, acc.activeMode)
        assertNull(acc.consumeIfReady(minUnits = 1))
    }

    @Test
    fun safeMarginPxCapsAtFourteenPercentOnCompactDisplays() {
        val m = MultiFingerGestureHelper.safeMarginPx(200, 300, 4.0f)
        assertEquals(28f, m, 0.5f)
    }

    @Test
    fun twoFingerPanRejectsNonFiniteCenterCoordinates() {
        assertNull(MultiFingerGestureHelper.computeTwoFingerPan(Float.NaN, 400f, 120, 0, 800, 1340, 1.5f, false))
        assertNull(MultiFingerGestureHelper.computeTwoFingerPan(400f, Float.POSITIVE_INFINITY, 120, 0, 800, 1340, 1.5f, false))
    }

    @Test
    fun pinchZoomRejectsTinyPositiveOrNegativeScreenHeights() {
        assertNull(MultiFingerGestureHelper.computePinchZoom(100f, 100f, 120, 800, 3, 1.5f, true))
        assertNull(MultiFingerGestureHelper.computePinchZoom(100f, 100f, -120, 0, 800, 1.5f, true))
    }
}
