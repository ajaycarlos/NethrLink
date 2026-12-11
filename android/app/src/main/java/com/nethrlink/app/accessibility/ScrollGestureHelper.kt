package com.nethrlink.app.accessibility

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.pow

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

    data class ContinuationResult(
        val segment: SwipeSegment?,
        val outOfBounds: Boolean
    )

    class ScrollAccumulator {
        private var remPxX = 0f
        private var remPxY = 0f

        fun pushCanonicalDelta(deltaX: Int, deltaY: Int) {
            val rawDx = -scaleAxisPx(deltaX, HORIZONTAL_SWIPE_PX_PER_NOTCH)
            val rawDy = scaleAxisPx(deltaY, VERTICAL_SWIPE_PX_PER_NOTCH)
            pushPixelDelta(rawDx, rawDy)
        }

        fun pushPixelDelta(dx: Float, dy: Float) {
            if (!dx.isFinite() || !dy.isFinite()) return
            if ((dx > 0f && remPxX < 0f) || (dx < 0f && remPxX > 0f)) {
                remPxX = 0f
            }
            if ((dy > 0f && remPxY < 0f) || (dy < 0f && remPxY > 0f)) {
                remPxY = 0f
            }
            remPxX += dx
            remPxY += dy
        }

        fun hasPending(minStepPx: Float = 1f): Boolean =
            abs(remPxX) >= minStepPx || abs(remPxY) >= minStepPx

        fun consumeStep(minStepPx: Float = 1f): Pair<Float, Float>? {
            if (!hasPending(minStepPx)) return null
            val out = Pair(remPxX, remPxY)
            remPxX = 0f
            remPxY = 0f
            return out
        }

        fun reset() {
            remPxX = 0f
            remPxY = 0f
        }
    }

    private const val NOTCH_UNITS = 120f
    private const val HORIZONTAL_SWIPE_PX_PER_NOTCH = 104f
    private const val VERTICAL_SWIPE_PX_PER_NOTCH = 128f
    private const val BURST_EXPONENT = 0.82
    private const val TOUCH_SLOP_BREAKIN_PX = 12f

    fun scaleAxisPx(units: Int, pxPerNotch: Float): Float {
        if (units == 0) return 0f
        val sign = if (units > 0) 1f else -1f
        val notches = abs(units.toFloat()) / NOTCH_UNITS
        val mag = if (notches <= 1f) {
            notches * pxPerNotch
        } else {
            pxPerNotch * notches.toDouble().pow(BURST_EXPONENT).toFloat()
        }
        return sign * mag
    }

    fun applyTouchSlopBreakin(dx: Float, dy: Float, breakinPx: Float = TOUCH_SLOP_BREAKIN_PX): Pair<Float, Float> {
        val len = hypot(dx.toDouble(), dy.toDouble()).toFloat()
        if (len < 0.25f || breakinPx <= 0f) return Pair(dx, dy)
        val scale = (len + breakinPx) / len
        return Pair(dx * scale, dy * scale)
    }

    fun computeSwipeSegment(
        deltaX: Int,
        deltaY: Int,
        pxX: Float,
        pxY: Float,
        screenWidth: Int,
        screenHeight: Int
    ): SwipeSegment? {
        if (deltaX == 0 && deltaY == 0) return null
        val rawDx = -scaleAxisPx(deltaX, HORIZONTAL_SWIPE_PX_PER_NOTCH)
        val rawDy = scaleAxisPx(deltaY, VERTICAL_SWIPE_PX_PER_NOTCH)
        return computeSwipeSegmentFromPx(rawDx, rawDy, pxX, pxY, screenWidth, screenHeight)
    }

    fun computeSwipeSegmentFromPx(
        rawDx: Float,
        rawDy: Float,
        pxX: Float,
        pxY: Float,
        screenWidth: Int,
        screenHeight: Int
    ): SwipeSegment? {
        if (!rawDx.isFinite() || !rawDy.isFinite() ||
            !pxX.isFinite() || !pxY.isFinite() ||
            screenWidth <= 20 || screenHeight <= 20
        ) {
            return null
        }

        val (minX, maxX, minY, maxY) = safeBounds(screenWidth, screenHeight)
        val (startX, endX) = fitAxisSpan(pxX, rawDx, minX, maxX)
        val (startY, endY) = fitAxisSpan(pxY, rawDy, minY, maxY)
        if (abs(endX - startX) < 0.5f && abs(endY - startY) < 0.5f) return null
        return SwipeSegment(startX, startY, endX, endY)
    }

    fun computeContinuationSegment(
        curX: Float,
        curY: Float,
        deltaPxX: Float,
        deltaPxY: Float,
        screenWidth: Int,
        screenHeight: Int
    ): ContinuationResult {
        if (!curX.isFinite() || !curY.isFinite() ||
            !deltaPxX.isFinite() || !deltaPxY.isFinite() ||
            screenWidth <= 20 || screenHeight <= 20
        ) {
            return ContinuationResult(null, outOfBounds = true)
        }
        val (minX, maxX, minY, maxY) = safeBounds(screenWidth, screenHeight)
        val nextX = curX + deltaPxX
        val nextY = curY + deltaPxY
        if (nextX < minX || nextX > maxX || nextY < minY || nextY > maxY) {
            return ContinuationResult(null, outOfBounds = true)
        }
        if (abs(deltaPxX) < 0.5f && abs(deltaPxY) < 0.5f) {
            return ContinuationResult(null, outOfBounds = false)
        }
        return ContinuationResult(SwipeSegment(curX, curY, nextX, nextY), outOfBounds = false)
    }

    fun computeStrokeDurationMs(distancePx: Float, isContinuation: Boolean): Long {
        if (isContinuation) {
            return (30L + (distancePx * 0.08f).toLong()).coerceIn(30L, 52L)
        }
        return (95L + (distancePx * 0.14f).toLong()).coerceIn(95L, 165L)
    }

    private data class Bounds(val minX: Float, val maxX: Float, val minY: Float, val maxY: Float)

    private fun safeBounds(screenWidth: Int, screenHeight: Int): Bounds {
        val marginX = (screenWidth * 0.08f).coerceIn(48f, 96f).coerceAtMost(screenWidth / 3f)
        val marginY = (screenHeight * 0.08f).coerceIn(64f, 140f).coerceAtMost(screenHeight / 3f)
        val minX = marginX
        val maxX = (screenWidth - marginX).coerceAtLeast(minX + 1f)
        val minY = marginY
        val maxY = (screenHeight - marginY).coerceAtLeast(minY + 1f)
        return Bounds(minX, maxX, minY, maxY)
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
