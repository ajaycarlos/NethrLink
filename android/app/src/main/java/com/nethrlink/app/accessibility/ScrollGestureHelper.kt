package com.nethrlink.app.accessibility

import kotlin.math.abs

/**
 * Computes Android touch-gesture swipe endpoints from canonical desktop scroll deltas.
 *
 * Canonical scroll sign convention (120 units = 1 notch):
 * - [deltaX] < 0 (scroll left / swipe left) -> finger drags RIGHT (+dx) so content pans rightward.
 * - [deltaX] > 0 (scroll right / swipe right) -> finger drags LEFT (-dx) so content pans leftward.
 * - [deltaY] > 0 (wheel up / scroll up) -> finger drags DOWN (+dy) so content pans downward (viewport up).
 * - [deltaY] < 0 (wheel down / scroll down) -> finger drags UP (-dy) so content pans upward (viewport down).
 */
object ScrollGestureHelper {

    data class SwipeSegment(
        val startX: Float,
        val startY: Float,
        val endX: Float,
        val endY: Float
    )

    private const val NOTCH_UNITS = 120f
    private const val HORIZONTAL_SWIPE_PX_PER_NOTCH = 260f
    private const val VERTICAL_SWIPE_PX_PER_NOTCH = 320f

    fun computeSwipeSegment(
        deltaX: Int,
        deltaY: Int,
        pxX: Float,
        pxY: Float,
        screenWidth: Int,
        screenHeight: Int
    ): SwipeSegment? {
        if (deltaX == 0 && deltaY == 0) return null
        if (!pxX.isFinite() || !pxY.isFinite() || screenWidth <= 20 || screenHeight <= 20) return null

        val marginX = (screenWidth * 0.08f).coerceIn(48f, 96f).coerceAtMost(screenWidth / 3f)
        val marginY = (screenHeight * 0.08f).coerceIn(64f, 140f).coerceAtMost(screenHeight / 3f)
        val minX = marginX
        val maxX = (screenWidth - marginX).coerceAtLeast(minX + 1f)
        val minY = marginY
        val maxY = (screenHeight - marginY).coerceAtLeast(minY + 1f)

        // Negate deltaX so scroll-left (deltaX < 0) drags finger rightward (+dx), panning content right.
        val rawDx = -(deltaX.toFloat() / NOTCH_UNITS) * HORIZONTAL_SWIPE_PX_PER_NOTCH
        val rawDy = (deltaY.toFloat() / NOTCH_UNITS) * VERTICAL_SWIPE_PX_PER_NOTCH

        val (startX, endX) = fitAxisSpan(pxX, rawDx, minX, maxX)
        val (startY, endY) = fitAxisSpan(pxY, rawDy, minY, maxY)
        if (abs(endX - startX) < 1f && abs(endY - startY) < 1f) return null
        return SwipeSegment(startX, startY, endX, endY)
    }

    private fun fitAxisSpan(anchor: Float, delta: Float, minBound: Float, maxBound: Float): Pair<Float, Float> {
        val span = maxBound - minBound
        val clampedDelta = delta.coerceIn(-span, span)
        var start = anchor.coerceIn(minBound, maxBound)
        var end = start + clampedDelta
        if (end < minBound) {
            start = (start + (minBound - end)).coerceIn(minBound, maxBound)
            end = minBound
        } else if (end > maxBound) {
            start = (start - (end - maxBound)).coerceIn(minBound, maxBound)
            end = maxBound
        }
        return Pair(start, end)
    }
}
