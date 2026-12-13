package com.nethrlink.app.overlay

import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Thread-safe, display-VSync cursor state & critically damped spring interpolator.
 * Decouples incoming pointer packets from WindowManager layout updates and provides
 * C1-continuous, overshoot-free tracking aligned strictly to Choreographer VSync frames.
 */
class CursorMotionSmoother(
    private val omegaRadPerSec: Float = 200f,
    private val snapJumpThresholdPx: Float = 260f,
    private val settleEpsilonPx: Float = 0.35f
) {
    data class FrameResult(
        val visible: Boolean,
        val layoutX: Int,
        val layoutY: Int,
        val pxX: Float,
        val pxY: Float,
        val layoutChanged: Boolean,
        val visibilityChanged: Boolean,
        val keepAnimating: Boolean
    )

    private val lock = Any()

    private var screenWidth = 1080
    private var screenHeight = 2400
    private var density = 1.5f
    private var hotspotPx = 2.25f

    private var targetVisible = false
    private var targetPxX = 0f
    private var targetPxY = 0f
    private var hasTargetSample = false
    private var lastSourceTimestampUs = 0L

    private var renderPxX = 0f
    private var renderPxY = 0f
    private var velPxX = 0f
    private var velPxY = 0f
    private var lastFrameTimeNs = 0L

    private var lastCommittedVisible = false
    private var lastCommittedLayoutX = Int.MIN_VALUE
    private var lastCommittedLayoutY = Int.MIN_VALUE
    private var forceLayoutEmit = false

    fun setDisplayMetrics(widthPx: Int, heightPx: Int, displayDensity: Float) {
        synchronized(lock) {
            screenWidth = widthPx.coerceAtLeast(2)
            screenHeight = heightPx.coerceAtLeast(2)
            density = displayDensity.coerceAtLeast(1f)
            hotspotPx = 1.5f * density
            val maxX = (screenWidth - 1).toFloat()
            val maxY = (screenHeight - 1).toFloat()
            targetPxX = targetPxX.coerceIn(0f, maxX)
            targetPxY = targetPxY.coerceIn(0f, maxY)
            renderPxX = renderPxX.coerceIn(0f, maxX)
            renderPxY = renderPxY.coerceIn(0f, maxY)
        }
    }

    fun currentHotspotPx(): Float = synchronized(lock) { hotspotPx }

    fun currentRenderPx(): Pair<Float, Float> = synchronized(lock) { Pair(renderPxX, renderPxY) }

    fun currentVelocityPxPerSec(): Pair<Float, Float> = synchronized(lock) { Pair(velPxX, velPxY) }

    fun isTargetVisible(): Boolean = synchronized(lock) { targetVisible }

    fun normToPx(normX: Int, normY: Int): Pair<Float, Float> = synchronized(lock) {
        normToPxLocked(normX, normY)
    }

    private fun normToPxLocked(normX: Int, normY: Int): Pair<Float, Float> {
        val w = (screenWidth - 1).coerceAtLeast(1)
        val h = (screenHeight - 1).coerceAtLeast(1)
        val px = (normX.coerceIn(0, 65535).toFloat() / 65535f) * w
        val py = (normY.coerceIn(0, 65535).toFloat() / 65535f) * h
        return Pair(px, py)
    }

    /**
     * Updates the cursor target. Returns `true` when transitioning from hidden to visible
     * (i.e. entering `RemoteAndroid`).
     */
    fun updateTarget(
        normX: Int,
        normY: Int,
        visible: Boolean,
        sourceTimestampUs: Long = 0L
    ): Boolean {
        synchronized(lock) {
            if (!visible) {
                targetVisible = false
                hasTargetSample = false
                lastSourceTimestampUs = 0L
                velPxX = 0f
                velPxY = 0f
                lastFrameTimeNs = 0L
                forceLayoutEmit = false
                return false
            }
            if (sourceTimestampUs > 0L && lastSourceTimestampUs > 0L && sourceTimestampUs < lastSourceTimestampUs) {
                // Out-of-order stale UDP packet; ignore position regression
                return false
            }
            if (sourceTimestampUs > 0L) {
                lastSourceTimestampUs = sourceTimestampUs
            }

            val enteredVisible = !targetVisible
            val (px, py) = normToPxLocked(normX, normY)
            targetPxX = px
            targetPxY = py
            if (!targetVisible || !hasTargetSample) {
                renderPxX = px
                renderPxY = py
                velPxX = 0f
                velPxY = 0f
                hasTargetSample = true
                lastFrameTimeNs = 0L
                forceLayoutEmit = true
            }
            targetVisible = true
            return enteredVisible
        }
    }

    fun invalidateCommittedLayout() {
        synchronized(lock) {
            lastCommittedLayoutX = Int.MIN_VALUE
            lastCommittedLayoutY = Int.MIN_VALUE
            lastCommittedVisible = false
            forceLayoutEmit = true
        }
    }

    fun stepFrame(frameTimeNs: Long): FrameResult {
        synchronized(lock) {
            if (!targetVisible) {
                val visChanged = lastCommittedVisible
                lastCommittedVisible = false
                lastCommittedLayoutX = Int.MIN_VALUE
                lastCommittedLayoutY = Int.MIN_VALUE
                velPxX = 0f
                velPxY = 0f
                lastFrameTimeNs = 0L
                return FrameResult(
                    visible = false,
                    layoutX = 0,
                    layoutY = 0,
                    pxX = renderPxX,
                    pxY = renderPxY,
                    layoutChanged = false,
                    visibilityChanged = visChanged,
                    keepAnimating = false
                )
            }

            val dtSec = if (lastFrameTimeNs <= 0L || frameTimeNs <= lastFrameTimeNs) {
                0.016667f
            } else {
                ((frameTimeNs - lastFrameTimeNs) / 1_000_000_000.0).toFloat().coerceIn(0.001f, 0.05f)
            }
            lastFrameTimeNs = frameTimeNs

            val dx = targetPxX - renderPxX
            val dy = targetPxY - renderPxY
            val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat()

            if (dist > snapJumpThresholdPx || dist <= settleEpsilonPx || omegaRadPerSec <= 0f) {
                renderPxX = targetPxX
                renderPxY = targetPxY
                velPxX = 0f
                velPxY = 0f
            } else {
                // Exact analytical critically damped spring integration with overshoot clamp
                val expFactor = exp((-omegaRadPerSec * dtSec).toDouble()).toFloat()

                val errX = renderPxX - targetPxX
                val tempX = (velPxX + omegaRadPerSec * errX) * dtSec
                var nextX = targetPxX + (errX + tempX) * expFactor
                var nextVx = (velPxX - omegaRadPerSec * tempX) * expFactor
                if ((errX > 0f && nextX < targetPxX) || (errX < 0f && nextX > targetPxX)) {
                    nextX = targetPxX
                    nextVx = 0f
                }

                val errY = renderPxY - targetPxY
                val tempY = (velPxY + omegaRadPerSec * errY) * dtSec
                var nextY = targetPxY + (errY + tempY) * expFactor
                var nextVy = (velPxY - omegaRadPerSec * tempY) * expFactor
                if ((errY > 0f && nextY < targetPxY) || (errY < 0f && nextY > targetPxY)) {
                    nextY = targetPxY
                    nextVy = 0f
                }

                renderPxX = nextX
                renderPxY = nextY
                velPxX = nextVx
                velPxY = nextVy
            }

            val maxX = (screenWidth - 1).toFloat()
            val maxY = (screenHeight - 1).toFloat()
            renderPxX = renderPxX.coerceIn(0f, maxX)
            renderPxY = renderPxY.coerceIn(0f, maxY)

            val layoutX = (renderPxX - hotspotPx).roundToInt()
            val layoutY = (renderPxY - hotspotPx).roundToInt()

            val visChanged = !lastCommittedVisible
            val layoutChanged = forceLayoutEmit ||
                visChanged ||
                layoutX != lastCommittedLayoutX ||
                layoutY != lastCommittedLayoutY

            forceLayoutEmit = false
            lastCommittedVisible = true
            lastCommittedLayoutX = layoutX
            lastCommittedLayoutY = layoutY

            val remDist = hypot((targetPxX - renderPxX).toDouble(), (targetPxY - renderPxY).toDouble()).toFloat()
            val keepAnimating = remDist > settleEpsilonPx

            return FrameResult(
                visible = true,
                layoutX = layoutX,
                layoutY = layoutY,
                pxX = renderPxX,
                pxY = renderPxY,
                layoutChanged = layoutChanged,
                visibilityChanged = visChanged,
                keepAnimating = keepAnimating
            )
        }
    }
}
