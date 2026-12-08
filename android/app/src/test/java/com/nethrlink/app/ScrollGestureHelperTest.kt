package com.nethrlink.app

import com.nethrlink.app.accessibility.ScrollGestureHelper
import org.junit.Assert.assertEquals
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
        assertEquals(260f, swipeLeft.endX - swipeLeft.startX, 0.5f)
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
        assertEquals(-260f, swipeRight.endX - swipeRight.startX, 0.5f)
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
        assertEquals(320f, scrollUp.endY - scrollUp.startY, 0.5f)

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
        assertEquals(-320f, scrollDown.endY - scrollDown.startY, 0.5f)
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
        assertEquals(260f, nearRight!!.endX - nearRight.startX, 0.5f)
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
        assertEquals(320f, nearBottom!!.endY - nearBottom.startY, 0.5f)
    }

    @Test
    fun zeroOrNonFiniteInputsReturnNull() {
        assertNull(ScrollGestureHelper.computeSwipeSegment(0, 0, 400f, 600f, 800, 1340))
        assertNull(ScrollGestureHelper.computeSwipeSegment(120, 0, Float.NaN, 600f, 800, 1340))
        assertNull(ScrollGestureHelper.computeSwipeSegment(0, -120, 400f, Float.POSITIVE_INFINITY, 800, 1340))
    }
}
