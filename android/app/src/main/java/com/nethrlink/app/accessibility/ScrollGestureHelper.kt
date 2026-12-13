package com.nethrlink.app.accessibility

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.pow

/**
 * Computes Android touch-gesture swipe endpoints, velocity curves, and kinetic release segments
 * from canonical desktop scroll deltas.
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

    data class KineticReleaseSegment(
        val segment: SwipeSegment,
        val durationMs: Long,
        val exitSpeedPxPerMs: Float
    )

    data class BoundaryClipResult(
        val clippedSegment: SwipeSegment?,
        val remainingDx: Float,
        val remainingDy: Float
    )

    class ScrollAccumulator {
        private var remPxX = 0f
        private var remPxY = 0f

        fun pushCanonicalDelta(deltaX: Int, deltaY: Int) {
            val rawDx = -scaleAxisPx(deltaX, HORIZONTAL_SWIPE_PX_PER_NOTCH)
            val rawDy = scaleAxisPx(deltaY, VERTICAL_SWIPE_PX_PER_NOTCH)
            pushPixelDelta(rawDx, rawDy)
        }

        fun pushSmoothDelta(
            deltaX: Int,
            deltaY: Int,
            gain: Float = 1f,
            isDiscreteWheel: Boolean = false
        ) {
            val safeGain = if (gain.isFinite()) gain.coerceIn(0.5f, 3.0f) else 1f
            val pxPerNotchX = if (isDiscreteWheel) WHEEL_HORIZONTAL_PX_PER_NOTCH else HORIZONTAL_SWIPE_PX_PER_NOTCH
            val pxPerNotchY = if (isDiscreteWheel) WHEEL_VERTICAL_PX_PER_NOTCH else VERTICAL_SWIPE_PX_PER_NOTCH
            val rawDx = -(deltaX.toFloat() / NOTCH_UNITS) * pxPerNotchX * safeGain
            val rawDy = (deltaY.toFloat() / NOTCH_UNITS) * pxPerNotchY * safeGain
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

    /**
     * Tracks scroll input velocity over a sliding time window to power both smooth acceleration
     * during continuous movement and authentic kinetic fling velocity on finger lift.
     */
    class ScrollVelocityTracker {
        private data class Sample(
            val tMs: Long,
            var dxPx: Float,
            var dyPx: Float
        )

        private val samples = ArrayDeque<Sample>(24)
        private var lastEventMs = 0L
        private var lastWheelEventMs = 0L
        private var wheelBurstCount = 0
        private var lastWheelSignX = 0
        private var lastWheelSignY = 0
        private var emaVx = 0f
        private var emaVy = 0f

        fun recordCanonicalSample(
            deltaX: Int,
            deltaY: Int,
            nowMs: Long,
            isDiscreteWheel: Boolean
        ) {
            val pxPerNotchX = if (isDiscreteWheel) WHEEL_HORIZONTAL_PX_PER_NOTCH else HORIZONTAL_SWIPE_PX_PER_NOTCH
            val pxPerNotchY = if (isDiscreteWheel) WHEEL_VERTICAL_PX_PER_NOTCH else VERTICAL_SWIPE_PX_PER_NOTCH
            val baseDx = -(deltaX.toFloat() / NOTCH_UNITS) * pxPerNotchX
            val baseDy = (deltaY.toFloat() / NOTCH_UNITS) * pxPerNotchY
            recordSample(baseDx, baseDy, nowMs, isDiscreteWheel)
        }

        fun recordSample(
            baseDxPx: Float,
            baseDyPx: Float,
            nowMs: Long,
            isDiscreteWheel: Boolean
        ) {
            if (!baseDxPx.isFinite() || !baseDyPx.isFinite()) return

            if (lastEventMs > 0L && (nowMs - lastEventMs) > SESSION_GAP_MS) {
                samples.clear()
                emaVx = 0f
                emaVy = 0f
            }

            val revX = (baseDxPx > 0f && emaVx < 0f) || (baseDxPx < 0f && emaVx > 0f)
            val revY = (baseDyPx > 0f && emaVy < 0f) || (baseDyPx < 0f && emaVy > 0f)
            if (revX) {
                emaVx = 0f
                for (s in samples) s.dxPx = 0f
            }
            if (revY) {
                emaVy = 0f
                for (s in samples) s.dyPx = 0f
            }
            if ((revX && baseDyPx == 0f) || (revY && baseDxPx == 0f)) {
                samples.clear()
            }

            if (isDiscreteWheel) {
                val signX = if (baseDxPx > 0f) 1 else if (baseDxPx < 0f) -1 else 0
                val signY = if (baseDyPx > 0f) 1 else if (baseDyPx < 0f) -1 else 0
                val dtWheel = nowMs - lastWheelEventMs
                if (lastWheelEventMs > 0L && dtWheel in 0L..WHEEL_BURST_WINDOW_MS &&
                    signX == lastWheelSignX && signY == lastWheelSignY
                ) {
                    wheelBurstCount = (wheelBurstCount + 1).coerceAtMost(8)
                } else {
                    wheelBurstCount = 1
                }
                lastWheelEventMs = nowMs
                lastWheelSignX = signX
                lastWheelSignY = signY
            } else if ((nowMs - lastWheelEventMs) > WHEEL_BURST_WINDOW_MS) {
                wheelBurstCount = 0
            }

            val tail = samples.lastOrNull()
            if (tail != null && nowMs <= tail.tMs) {
                tail.dxPx += baseDxPx
                tail.dyPx += baseDyPx
            } else {
                if (samples.size >= MAX_SAMPLES) {
                    samples.removeFirst()
                }
                samples.addLast(Sample(nowMs, baseDxPx, baseDyPx))
            }

            while (samples.size > 1 && (nowMs - samples.first().tMs) > VELOCITY_WINDOW_MS) {
                samples.removeFirst()
            }
            lastEventMs = nowMs

            val instVx: Float
            val instVy: Float
            if (samples.size >= 2) {
                val spanMs = (samples.last().tMs - samples.first().tMs).coerceAtLeast(12L).toFloat()
                var sumDx = 0f
                var sumDy = 0f
                for (i in 1 until samples.size) {
                    sumDx += samples[i].dxPx
                    sumDy += samples[i].dyPx
                }
                instVx = sumDx / spanMs
                instVy = sumDy / spanMs
            } else {
                val singleVx = baseDxPx / SINGLE_SAMPLE_INTERVAL_MS
                val singleVy = baseDyPx / SINGLE_SAMPLE_INTERVAL_MS
                if (!isDiscreteWheel) {
                    val mag = hypot(singleVx.toDouble(), singleVy.toDouble()).toFloat()
                    val cap = 0.75f
                    if (mag > cap && mag > 0f) {
                        val s = cap / mag
                        instVx = singleVx * s
                        instVy = singleVy * s
                    } else {
                        instVx = singleVx
                        instVy = singleVy
                    }
                } else {
                    instVx = singleVx
                    instVy = singleVy
                }
            }

            emaVx = if (emaVx == 0f) instVx else (emaVx * 0.35f + instVx * 0.65f)
            emaVy = if (emaVy == 0f) instVy else (emaVy * 0.35f + instVy * 0.65f)
        }

        fun currentBaseSpeedPxPerMs(): Float =
            hypot(emaVx.toDouble(), emaVy.toDouble()).toFloat()

        fun touchpadAccelerationGain(): Float {
            val speed = currentBaseSpeedPxPerMs()
            if (speed <= 0.35f) return 1.0f
            if (speed <= 3.5f) {
                val t = ((speed - 0.35f) / (3.5f - 0.35f)).coerceIn(0f, 1f)
                val smooth = t * t * (3f - 2f * t)
                return 1.0f + smooth * 1.30f
            }
            return 2.30f + ((speed - 3.5f) * 0.08f).coerceAtMost(0.35f)
        }

        fun wheelStepGain(): Float {
            if (wheelBurstCount <= 1) return 1.0f
            return (1.0f + (wheelBurstCount - 1) * 0.20f).coerceAtMost(2.15f)
        }

        fun computeTargetSwipeSpeedPxPerMs(isDiscreteWheel: Boolean): Float {
            if (isDiscreteWheel) {
                val gain = wheelStepGain()
                return (2.2f * gain).coerceIn(2.0f, 5.5f)
            }
            return (currentBaseSpeedPxPerMs() * touchpadAccelerationGain()).coerceIn(0.25f, MAX_RELEASE_SPEED_PX_PER_MS)
        }

        fun computeReleaseVelocity(nowMs: Long, isDiscreteWheel: Boolean): Pair<Float, Float> {
            if (samples.isEmpty() || lastEventMs <= 0L) return Pair(0f, 0f)
            val idleAgeMs = (nowMs - lastEventMs).coerceAtLeast(0L)
            if (idleAgeMs > MAX_IDLE_FOR_RELEASE_MS) return Pair(0f, 0f)

            val rawVx: Float
            val rawVy: Float
            if (isDiscreteWheel) {
                val burstBoost = wheelStepGain()
                val dirMag = hypot(emaVx.toDouble(), emaVy.toDouble()).toFloat()
                if (dirMag < 0.01f) {
                    val last = samples.last()
                    val lastMag = hypot(last.dxPx.toDouble(), last.dyPx.toDouble()).toFloat()
                    if (lastMag < 1f) return Pair(0f, 0f)
                    val targetSpeed = 0.85f * burstBoost
                    rawVx = (last.dxPx / lastMag) * targetSpeed
                    rawVy = (last.dyPx / lastMag) * targetSpeed
                } else {
                    val targetSpeed = (0.85f * burstBoost + dirMag * 0.35f).coerceIn(0.75f, 3.8f)
                    rawVx = (emaVx / dirMag) * targetSpeed
                    rawVy = (emaVy / dirMag) * targetSpeed
                }
            } else {
                val gain = touchpadAccelerationGain()
                rawVx = emaVx * gain
                rawVy = emaVy * gain
            }

            // Preserve full swipe exit velocity across the short finger-lift detection window (~60-75ms),
            // and decay smoothly only if the user held still before lifting.
            val decay = if (idleAgeMs <= 75L) {
                1.0f
            } else {
                exp(-(idleAgeMs - 75L).toDouble() / 95.0).toFloat().coerceIn(0f, 1f)
            }
            var outVx = rawVx * decay
            var outVy = rawVy * decay
            val speed = hypot(outVx.toDouble(), outVy.toDouble()).toFloat()
            if (speed > MAX_RELEASE_SPEED_PX_PER_MS && speed > 0f) {
                val s = MAX_RELEASE_SPEED_PX_PER_MS / speed
                outVx *= s
                outVy *= s
            }
            return Pair(outVx, outVy)
        }

        fun computeIdleTimeoutMs(isDiscreteWheel: Boolean): Long {
            if (isDiscreteWheel) return 55L
            val speed = currentBaseSpeedPxPerMs()
            return if (speed >= 1.2f) 58L else 85L
        }

        fun reset() {
            samples.clear()
            lastEventMs = 0L
            lastWheelEventMs = 0L
            wheelBurstCount = 0
            lastWheelSignX = 0
            lastWheelSignY = 0
            emaVx = 0f
            emaVy = 0f
        }

        companion object {
            private const val MAX_SAMPLES = 24
            private const val VELOCITY_WINDOW_MS = 85L
            private const val SESSION_GAP_MS = 220L
            private const val WHEEL_BURST_WINDOW_MS = 180L
            private const val SINGLE_SAMPLE_INTERVAL_MS = 28f
            private const val MAX_IDLE_FOR_RELEASE_MS = 260L
        }
    }

    private const val NOTCH_UNITS = 120f
    private const val HORIZONTAL_SWIPE_PX_PER_NOTCH = 104f
    private const val VERTICAL_SWIPE_PX_PER_NOTCH = 128f
    private const val WHEEL_HORIZONTAL_PX_PER_NOTCH = 128f
    private const val WHEEL_VERTICAL_PX_PER_NOTCH = 156f
    private const val BURST_EXPONENT = 0.82
    private const val TOUCH_SLOP_BREAKIN_PX = 12f
    private const val MIN_FLING_EXIT_SPEED_PX_PER_MS = 0.32f
    private const val MAX_RELEASE_SPEED_PX_PER_MS = 7.5f
    private const val RELEASE_STROKE_DURATION_MS = 24L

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

    fun computeBoundaryClippedStep(
        curX: Float,
        curY: Float,
        deltaPxX: Float,
        deltaPxY: Float,
        screenWidth: Int,
        screenHeight: Int
    ): BoundaryClipResult {
        if (!curX.isFinite() || !curY.isFinite() ||
            !deltaPxX.isFinite() || !deltaPxY.isFinite() ||
            screenWidth <= 20 || screenHeight <= 20
        ) {
            return BoundaryClipResult(null, deltaPxX, deltaPxY)
        }
        val (minX, maxX, minY, maxY) = safeBounds(screenWidth, screenHeight)
        val tx = when {
            deltaPxX > 0f -> ((maxX - curX) / deltaPxX).coerceIn(0f, 1f)
            deltaPxX < 0f -> ((minX - curX) / deltaPxX).coerceIn(0f, 1f)
            else -> 1f
        }
        val ty = when {
            deltaPxY > 0f -> ((maxY - curY) / deltaPxY).coerceIn(0f, 1f)
            deltaPxY < 0f -> ((minY - curY) / deltaPxY).coerceIn(0f, 1f)
            else -> 1f
        }
        val t = min(tx, ty)
        val stepDx = deltaPxX * t
        val stepDy = deltaPxY * t
        val stepLen = hypot(stepDx.toDouble(), stepDy.toDouble()).toFloat()
        if (stepLen < 4f) {
            return BoundaryClipResult(null, deltaPxX, deltaPxY)
        }
        return BoundaryClipResult(
            clippedSegment = SwipeSegment(curX, curY, curX + stepDx, curY + stepDy),
            remainingDx = deltaPxX - stepDx,
            remainingDy = deltaPxY - stepDy
        )
    }

    fun computeReanchorAnchor(
        anchorX: Float,
        anchorY: Float,
        dirDx: Float,
        dirDy: Float,
        screenWidth: Int,
        screenHeight: Int
    ): Pair<Float, Float> {
        if (screenWidth <= 20 || screenHeight <= 20) return Pair(anchorX, anchorY)
        val (minX, maxX, minY, maxY) = safeBounds(screenWidth, screenHeight)
        val spanX = maxX - minX
        val spanY = maxY - minY
        var x = anchorX.coerceIn(minX, maxX)
        var y = anchorY.coerceIn(minY, maxY)
        if (dirDx > 0f && (maxX - x) < spanX * 0.35f) {
            x = (x - spanX * 0.45f).coerceIn(minX, maxX)
        } else if (dirDx < 0f && (x - minX) < spanX * 0.35f) {
            x = (x + spanX * 0.45f).coerceIn(minX, maxX)
        }
        if (dirDy > 0f && (maxY - y) < spanY * 0.35f) {
            y = (y - spanY * 0.45f).coerceIn(minY, maxY)
        } else if (dirDy < 0f && (y - minY) < spanY * 0.35f) {
            y = (y + spanY * 0.45f).coerceIn(minY, maxY)
        }
        return Pair(x, y)
    }

    /**
     * Computes a kinetic release stroke (`willContinue = false`) that exits at the tracked swipe
     * velocity so Android's `VelocityTracker` and `OverScroller` coast smoothly instead of braking dead.
     */
    fun computeKineticReleaseSegment(
        curX: Float,
        curY: Float,
        vxPxPerMs: Float,
        vyPxPerMs: Float,
        screenWidth: Int,
        screenHeight: Int
    ): KineticReleaseSegment? {
        if (!curX.isFinite() || !curY.isFinite() ||
            !vxPxPerMs.isFinite() || !vyPxPerMs.isFinite() ||
            screenWidth <= 20 || screenHeight <= 20
        ) {
            return null
        }
        val (minX, maxX, minY, maxY) = safeBounds(screenWidth, screenHeight)
        val clampedCurX = curX.coerceIn(minX, maxX)
        val clampedCurY = curY.coerceIn(minY, maxY)

        val speed = hypot(vxPxPerMs.toDouble(), vyPxPerMs.toDouble()).toFloat()
        if (speed < MIN_FLING_EXIT_SPEED_PX_PER_MS) {
            return KineticReleaseSegment(
                segment = SwipeSegment(clampedCurX, clampedCurY, clampedCurX, clampedCurY),
                durationMs = 16L,
                exitSpeedPxPerMs = 0f
            )
        }

        val clampedSpeed = speed.coerceAtMost(MAX_RELEASE_SPEED_PX_PER_MS)
        val dirX = vxPxPerMs / speed
        val dirY = vyPxPerMs / speed
        val desiredDx = dirX * clampedSpeed * RELEASE_STROKE_DURATION_MS
        val desiredDy = dirY * clampedSpeed * RELEASE_STROKE_DURATION_MS

        val tx = when {
            desiredDx > 0f -> ((maxX - clampedCurX) / desiredDx).coerceIn(0f, 1f)
            desiredDx < 0f -> ((minX - clampedCurX) / desiredDx).coerceIn(0f, 1f)
            else -> 1f
        }
        val ty = when {
            desiredDy > 0f -> ((maxY - clampedCurY) / desiredDy).coerceIn(0f, 1f)
            desiredDy < 0f -> ((minY - clampedCurY) / desiredDy).coerceIn(0f, 1f)
            else -> 1f
        }
        val t = min(tx, ty)
        val endX = clampedCurX + desiredDx * t
        val endY = clampedCurY + desiredDy * t
        val actualDist = hypot((endX - clampedCurX).toDouble(), (endY - clampedCurY).toDouble()).toFloat()
        if (actualDist < 4f) {
            return KineticReleaseSegment(
                segment = SwipeSegment(clampedCurX, clampedCurY, clampedCurX, clampedCurY),
                durationMs = 12L,
                exitSpeedPxPerMs = 0f
            )
        }

        val durationMs = (actualDist / clampedSpeed).toLong().coerceIn(14L, 28L)
        return KineticReleaseSegment(
            segment = SwipeSegment(clampedCurX, clampedCurY, endX, endY),
            durationMs = durationMs,
            exitSpeedPxPerMs = actualDist / durationMs.toFloat()
        )
    }

    fun computeStrokeDurationMs(distancePx: Float, isContinuation: Boolean): Long =
        computeStrokeDurationMs(distancePx, isContinuation, targetSpeedPxPerMs = 0f, isDiscreteWheel = false)

    fun computeStrokeDurationMs(
        distancePx: Float,
        isContinuation: Boolean,
        targetSpeedPxPerMs: Float,
        isDiscreteWheel: Boolean = false
    ): Long {
        if (targetSpeedPxPerMs.isFinite() && targetSpeedPxPerMs > 0.1f && distancePx > 0.5f) {
            val speedDuration = (distancePx / targetSpeedPxPerMs).toLong()
            return if (isContinuation) {
                speedDuration.coerceIn(16L, 38L)
            } else if (isDiscreteWheel) {
                speedDuration.coerceIn(36L, 62L)
            } else {
                speedDuration.coerceIn(24L, 56L)
            }
        }
        if (isContinuation) {
            return (16L + (distancePx * 0.05f).toLong()).coerceIn(16L, 38L)
        }
        if (isDiscreteWheel) {
            return (38L + (distancePx * 0.06f).toLong()).coerceIn(38L, 64L)
        }
        return (26L + (distancePx * 0.08f).toLong()).coerceIn(26L, 58L)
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
