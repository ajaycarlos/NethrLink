package com.nethrlink.app.accessibility

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Computes geometry for multi-finger Accessibility gestures (two-finger pinch-to-zoom and
 * parallel two-finger pan/scroll) clamped cleanly inside system edge-gesture margins.
 */
object MultiFingerGestureHelper {

    data class DualStrokeSpec(
        val start1X: Float,
        val start1Y: Float,
        val end1X: Float,
        val end1Y: Float,
        val start2X: Float,
        val start2Y: Float,
        val end2X: Float,
        val end2Y: Float,
        val durationMs: Long
    )

    enum class MultiFingerMode {
        NONE,
        PINCH,
        TWO_FINGER
    }

    /**
     * Coalesces rapid `Ctrl+Scroll` (pinch) and `Alt+Scroll` (two-finger pan) events while a
     * dual-stroke gesture is in flight so sub-threshold touchpad ticks are preserved and direction
     * reversals reset residual opposite-direction deltas immediately.
     */
    class MultiFingerAccumulator {
        var activeMode: MultiFingerMode = MultiFingerMode.NONE
            private set
        private var pendingDx: Int = 0
        private var pendingDy: Int = 0
        var anchorX: Float = 0f
            private set
        var anchorY: Float = 0f
            private set
        var discreteWheel: Boolean = false
            private set

        fun push(
            mode: MultiFingerMode,
            deltaX: Int,
            deltaY: Int,
            pxX: Float,
            pxY: Float,
            isDiscreteWheel: Boolean
        ) {
            if (mode == MultiFingerMode.NONE) return
            if (!pxX.isFinite() || !pxY.isFinite()) return
            if (deltaX == 0 && deltaY == 0) return

            if (activeMode != mode) {
                pendingDx = 0
                pendingDy = 0
                activeMode = mode
            }
            if ((deltaX > 0 && pendingDx < 0) || (deltaX < 0 && pendingDx > 0)) {
                pendingDx = 0
            }
            if ((deltaY > 0 && pendingDy < 0) || (deltaY < 0 && pendingDy > 0)) {
                pendingDy = 0
            }
            pendingDx = (pendingDx + deltaX).coerceIn(-2400, 2400)
            pendingDy = (pendingDy + deltaY).coerceIn(-2400, 2400)
            anchorX = pxX
            anchorY = pxY
            discreteWheel = isDiscreteWheel
        }

        fun consumeIfReady(minUnits: Int = 15): Triple<MultiFingerMode, Int, Int>? {
            return when (activeMode) {
                MultiFingerMode.NONE -> null
                MultiFingerMode.PINCH -> {
                    if (abs(pendingDy) < minUnits) return null
                    val dy = pendingDy
                    pendingDx = 0
                    pendingDy = 0
                    Triple(MultiFingerMode.PINCH, 0, dy)
                }
                MultiFingerMode.TWO_FINGER -> {
                    if (abs(pendingDx) < minUnits && abs(pendingDy) < minUnits) return null
                    val dx = pendingDx
                    val dy = pendingDy
                    pendingDx = 0
                    pendingDy = 0
                    Triple(MultiFingerMode.TWO_FINGER, dx, dy)
                }
            }
        }

        fun hasPending(minUnits: Int = 15): Boolean = when (activeMode) {
            MultiFingerMode.NONE -> false
            MultiFingerMode.PINCH -> abs(pendingDy) >= minUnits
            MultiFingerMode.TWO_FINGER -> abs(pendingDx) >= minUnits || abs(pendingDy) >= minUnits
        }

        fun reset() {
            activeMode = MultiFingerMode.NONE
            pendingDx = 0
            pendingDy = 0
        }
    }

    fun safeMarginPx(screenWidth: Int, screenHeight: Int, density: Float): Float {
        val d = density.coerceAtLeast(1f)
        val desired = 24f * d
        val maxSafe = minOf(screenWidth, screenHeight) * 0.14f
        return desired.coerceAtMost(maxSafe).coerceAtLeast(12f)
    }

    /**
     * Generates symmetric two-finger diagonal pinch strokes centered near ([centerX], [centerY]).
     * Positive [deltaY] zooms in (fingers spread outward); negative [deltaY] zooms out (fingers pinch inward).
     */
    fun computePinchZoom(
        centerX: Float,
        centerY: Float,
        deltaY: Int,
        screenWidth: Int,
        screenHeight: Int,
        density: Float,
        isDiscreteWheel: Boolean
    ): DualStrokeSpec? {
        if (deltaY == 0 || screenWidth <= 4 || screenHeight <= 4) return null
        if (!centerX.isFinite() || !centerY.isFinite()) return null

        val d = density.coerceAtLeast(1f)
        val margin = safeMarginPx(screenWidth, screenHeight, d)
        val minX = margin
        val maxX = (screenWidth - 1f - margin).coerceAtLeast(minX + 8f)
        val minY = margin
        val maxY = (screenHeight - 1f - margin).coerceAtLeast(minY + 8f)

        val cx = centerX.coerceIn(minX + 20f * d, maxX - 20f * d)
        val cy = centerY.coerceIn(minY + 20f * d, maxY - 20f * d)

        val baseRadius = 26f * d
        val magnitude = (abs(deltaY) / 120f).coerceIn(0.25f, 3.0f)
        val travel = (if (isDiscreteWheel) 46f * d else 34f * d) * magnitude
        val maxHalfW = minOf(cx - minX, maxX - cx).coerceAtLeast(baseRadius + 8f)
        val maxHalfH = minOf(cy - minY, maxY - cy).coerceAtLeast(baseRadius + 8f)
        val angleRad = Math.toRadians(35.0)
        val cosA = cos(angleRad).toFloat()
        val sinA = sin(angleRad).toFloat()
        val maxRadial = minOf(maxHalfW / cosA, maxHalfH / sinA)

        val innerR = baseRadius.coerceAtMost(maxRadial * 0.45f).coerceAtLeast(10f)
        val outerR = (innerR + travel).coerceAtMost(maxRadial).coerceAtLeast(innerR + 14f)

        val (startR, endR) = if (deltaY > 0) {
            innerR to outerR
        } else {
            outerR to innerR
        }

        val s1x = (cx - cosA * startR).coerceIn(minX, maxX)
        val s1y = (cy - sinA * startR).coerceIn(minY, maxY)
        val e1x = (cx - cosA * endR).coerceIn(minX, maxX)
        val e1y = (cy - sinA * endR).coerceIn(minY, maxY)

        val s2x = (cx + cosA * startR).coerceIn(minX, maxX)
        val s2y = (cy + sinA * startR).coerceIn(minY, maxY)
        val e2x = (cx + cosA * endR).coerceIn(minX, maxX)
        val e2y = (cy + sinA * endR).coerceIn(minY, maxY)

        val d1 = hypot((e1x - s1x).toDouble(), (e1y - s1y).toDouble())
        val d2 = hypot((e2x - s2x).toDouble(), (e2y - s2y).toDouble())
        if (d1 < 6.0 || d2 < 6.0) return null

        val durationMs = if (isDiscreteWheel) 115L else 70L
        return DualStrokeSpec(s1x, s1y, e1x, e1y, s2x, s2y, e2x, e2y, durationMs)
    }

    /**
     * Generates two parallel finger strokes separated perpendicular to the scroll vector.
     * Follows the canonical ScrollGestureHelper sign convention (touch drag opposite viewport scroll).
     */
    fun computeTwoFingerPan(
        centerX: Float,
        centerY: Float,
        deltaX: Int,
        deltaY: Int,
        screenWidth: Int,
        screenHeight: Int,
        density: Float,
        isDiscreteWheel: Boolean
    ): DualStrokeSpec? {
        if ((deltaX == 0 && deltaY == 0) || screenWidth <= 4 || screenHeight <= 4) return null
        if (!centerX.isFinite() || !centerY.isFinite()) return null

        val d = density.coerceAtLeast(1f)
        val margin = safeMarginPx(screenWidth, screenHeight, d)
        val minX = margin
        val maxX = (screenWidth - 1f - margin).coerceAtLeast(minX + 8f)
        val minY = margin
        val maxY = (screenHeight - 1f - margin).coerceAtLeast(minY + 8f)

        val pxPerNotch = if (isDiscreteWheel) 76f * d else 52f * d
        val rawTouchDx = -(deltaX / 120f) * pxPerNotch
        val rawTouchDy = (deltaY / 120f) * pxPerNotch
        val maxPan = minOf(screenWidth, screenHeight) * 0.35f
        val moveLen = hypot(rawTouchDx.toDouble(), rawTouchDy.toDouble()).toFloat()
        if (moveLen < 4f) return null
        val scale = if (moveLen > maxPan) maxPan / moveLen else 1f
        val moveX = rawTouchDx * scale
        val moveY = rawTouchDy * scale

        val ux = moveX / moveLen
        val uy = moveY / moveLen
        val halfSpread = 22f * d
        val perpX = -uy * halfSpread
        val perpY = ux * halfSpread

        val baseX = centerX.coerceIn(minX + halfSpread, maxX - halfSpread)
        val baseY = centerY.coerceIn(minY + halfSpread, maxY - halfSpread)

        val s1x = (baseX + perpX).coerceIn(minX, maxX)
        val s1y = (baseY + perpY).coerceIn(minY, maxY)
        val e1x = (s1x + moveX).coerceIn(minX, maxX)
        val e1y = (s1y + moveY).coerceIn(minY, maxY)

        val s2x = (baseX - perpX).coerceIn(minX, maxX)
        val s2y = (baseY - perpY).coerceIn(minY, maxY)
        val e2x = (s2x + moveX).coerceIn(minX, maxX)
        val e2y = (s2y + moveY).coerceIn(minY, maxY)

        val d1 = hypot((e1x - s1x).toDouble(), (e1y - s1y).toDouble())
        val d2 = hypot((e2x - s2x).toDouble(), (e2y - s2y).toDouble())
        if (d1 < 4.0 || d2 < 4.0) return null

        val durationMs = if (isDiscreteWheel) 110L else 68L
        return DualStrokeSpec(s1x, s1y, e1x, e1y, s2x, s2y, e2x, e2y, durationMs)
    }
}
