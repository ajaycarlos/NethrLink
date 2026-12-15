package com.nethrlink.app.overlay

import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Thread-safe, display-VSync cursor state & micro-smoothing filter.
 * Decouples incoming pointer packets from WindowManager layout updates and eliminates
 * discrete packet step-judder without introducing noticeable cursor lag.
 */
class CursorMotionSmoother(
    private val tauSec: Float = 0.0065f,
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

    private var renderPxX = 0f
    private var renderPxY = 0f
    private var lastFrameTimeNs = 0L

    private var lastCommittedVisible = false
    private var lastCommittedLayoutX = Int.MIN_VALUE
    private var lastCommittedLayoutY = Int.MIN_VALUE
    private var forceLayoutEmit = false

    fun setDisplayMetrics(widthPx: Int, heightPx: Int, displayDensity: Float) {
        synchronized(lock) {
            val newW = widthPx.coerceAtLeast(2)
            val newH = heightPx.coerceAtLeast(2)
            val newD = displayDensity.coerceAtLeast(1f)
            val changed = (newW != screenWidth || newH != screenHeight || kotlin.math.abs(newD - density) > 0.005f)
            screenWidth = newW
            screenHeight = newH
            density = newD
            hotspotPx = 1.5f * density
            val maxX = (screenWidth - 1).toFloat()
            val maxY = (screenHeight - 1).toFloat()
            targetPxX = targetPxX.coerceIn(0f, maxX)
            targetPxY = targetPxY.coerceIn(0f, maxY)
            renderPxX = renderPxX.coerceIn(0f, maxX)
            renderPxY = renderPxY.coerceIn(0f, maxY)
            if (changed && targetVisible) {
                forceLayoutEmit = true
            }
        }
    }

    fun currentHotspotPx(): Float = synchronized(lock) { hotspotPx }

    fun currentRenderPx(): Pair<Float, Float> = synchronized(lock) { Pair(renderPxX, renderPxY) }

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
    fun updateTarget(normX: Int, normY: Int, visible: Boolean): Boolean {
        synchronized(lock) {
            if (!visible) {
                targetVisible = false
                hasTargetSample = false
                lastFrameTimeNs = 0L
                forceLayoutEmit = false
                return false
            }
            val enteredVisible = !targetVisible
            val (px, py) = normToPxLocked(normX, normY)
            targetPxX = px
            targetPxY = py
            if (!targetVisible || !hasTargetSample) {
                renderPxX = px
                renderPxY = py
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

    /**
     * Immediately snaps the rendered cursor to [normX]/[normY] (or the current target if null)
     * so click/scroll dispatch and visual arrow tip are pixel-aligned with zero lag.
     */
    fun snapToTarget(normX: Int? = null, normY: Int? = null): FrameResult? {
        synchronized(lock) {
            if (!targetVisible) return null
            if (normX != null && normY != null) {
                val (px, py) = normToPxLocked(normX, normY)
                targetPxX = px
                targetPxY = py
            }
            val maxX = (screenWidth - 1).toFloat()
            val maxY = (screenHeight - 1).toFloat()
            renderPxX = targetPxX.coerceIn(0f, maxX)
            renderPxY = targetPxY.coerceIn(0f, maxY)
            hasTargetSample = true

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

            return FrameResult(
                visible = true,
                layoutX = layoutX,
                layoutY = layoutY,
                pxX = renderPxX,
                pxY = renderPxY,
                layoutChanged = layoutChanged,
                visibilityChanged = visChanged,
                keepAnimating = false
            )
        }
    }

    fun stepFrame(frameTimeNs: Long): FrameResult {
        synchronized(lock) {
            if (!targetVisible) {
                val visChanged = lastCommittedVisible
                lastCommittedVisible = false
                lastCommittedLayoutX = Int.MIN_VALUE
                lastCommittedLayoutY = Int.MIN_VALUE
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
                0.016f
            } else {
                ((frameTimeNs - lastFrameTimeNs) / 1_000_000_000.0).toFloat().coerceIn(0.001f, 0.05f)
            }
            lastFrameTimeNs = frameTimeNs

            val dx = targetPxX - renderPxX
            val dy = targetPxY - renderPxY
            val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat()

            if (dist > snapJumpThresholdPx || dist <= settleEpsilonPx || tauSec <= 0f) {
                renderPxX = targetPxX
                renderPxY = targetPxY
            } else {
                val alpha = (1.0 - exp((-dtSec / tauSec).toDouble())).toFloat().coerceIn(0.15f, 1.0f)
                renderPxX += dx * alpha
                renderPxY += dy * alpha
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
