package com.nethrlink.app.accessibility

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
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

    /**
     * Physics-based kinetic scroll integrator inspired by Momentum Mouse (`inertia_logic.c`)
     * and AOSP `OverScroller`. Accumulates incoming wheel/touchpad impulses into continuous
     * pixel velocity and integrates exact analytical exponential friction decay so scrolling
     * glides seamlessly without abrupt mid-gesture stops.
     */
    class MomentumPhysicsEngine(
        private val wheelFriction: Float = 4.6f,
        private val touchpadFriction: Float = 4.0f,
        private val maxVelocityPxPerSec: Float = 3600f,
        private val stopThresholdPxPerSec: Float = 48f
    ) {
        data class PhysicsStep(
            val dxPx: Float,
            val dyPx: Float,
            val velocityX: Float,
            val velocityY: Float,
            val active: Boolean
        )

        private var velX = 0f
        private var velY = 0f
        private var pendingDirectX = 0f
        private var pendingDirectY = 0f
        private var lastInputMs = 0L
        private var lastSignX = 0
        private var lastSignY = 0
        private var consecutiveCount = 0
        private var discreteMode = false
        private var coastEngaged = false
        private var active = false

        fun isActive(): Boolean = active || abs(pendingDirectX) >= 0.25f || abs(pendingDirectY) >= 0.25f

        fun currentVelocityPxPerSec(): Pair<Float, Float> = Pair(velX, velY)

        fun pushImpulse(
            deltaX: Int,
            deltaY: Int,
            nowMs: Long,
            isDiscreteWheel: Boolean
        ) {
            if (deltaX == 0 && deltaY == 0) return
            val pxPerNotchX = if (isDiscreteWheel) WHEEL_HORIZONTAL_PX_PER_NOTCH else HORIZONTAL_SWIPE_PX_PER_NOTCH
            val pxPerNotchY = if (isDiscreteWheel) WHEEL_VERTICAL_PX_PER_NOTCH else VERTICAL_SWIPE_PX_PER_NOTCH
            val baseDx = -(deltaX.toFloat() / NOTCH_UNITS) * pxPerNotchX
            val baseDy = (deltaY.toFloat() / NOTCH_UNITS) * pxPerNotchY
            pushPixelImpulse(baseDx, baseDy, nowMs, isDiscreteWheel)
        }

        fun pushPixelImpulse(
            baseDx: Float,
            baseDy: Float,
            nowMs: Long,
            isDiscreteWheel: Boolean
        ) {
            if (!baseDx.isFinite() || !baseDy.isFinite()) return
            if (baseDx == 0f && baseDy == 0f) return

            val revX = (baseDx > 0f && velX < 0f) || (baseDx < 0f && velX > 0f)
            val revY = (baseDy > 0f && velY < 0f) || (baseDy < 0f && velY > 0f)
            if (revX) {
                velX = 0f
                pendingDirectX = 0f
            }
            if (revY) {
                velY = 0f
                pendingDirectY = 0f
            }
            if (revX || revY) {
                consecutiveCount = 0
                coastEngaged = false
            }

            val signX = if (baseDx > 0f) 1 else if (baseDx < 0f) -1 else 0
            val signY = if (baseDy > 0f) 1 else if (baseDy < 0f) -1 else 0
            val dtMs = if (lastInputMs > 0L && nowMs >= lastInputMs) (nowMs - lastInputMs) else Long.MAX_VALUE
            if (dtMs <= 240L && signX == lastSignX && signY == lastSignY) {
                consecutiveCount = (consecutiveCount + 1).coerceAtMost(10)
            } else {
                consecutiveCount = 1
            }
            lastSignX = signX
            lastSignY = signY

            if (isDiscreteWheel) {
                val burstMult = (1.0f + (consecutiveCount - 1) * 0.16f).coerceAtMost(2.10f)
                pendingDirectX += baseDx * 0.22f * burstMult
                pendingDirectY += baseDy * 0.22f * burstMult
                val impulseVx = baseDx * 3.8f * burstMult
                val impulseVy = baseDy * 3.8f * burstMult
                velX += impulseVx
                velY += impulseVy
                coastEngaged = true
            } else {
                val dtSec = if (lastInputMs > 0L && nowMs > lastInputMs && dtMs <= 220L) {
                    (dtMs.coerceIn(8L, 80L)).toFloat() / 1000f
                } else {
                    0.024f
                }
                val instVx = baseDx / dtSec
                val speedX = abs(instVx)
                val gainX = if (speedX <= 350f) {
                    1.0f
                } else if (speedX <= 3500f) {
                    val t = ((speedX - 350f) / 3150f).coerceIn(0f, 1f)
                    val smooth = t * t * (3f - 2f * t)
                    1.0f + smooth * 0.85f
                } else {
                    1.85f
                }

                // Vertical trackpad uses 1:1 micro-ticks paired with natural logarithmic delta & gain
                // compression so rapid continuous sweeps never surge out of control.
                val dampedDy = dampedVerticalPixelDelta(baseDy)
                val instVy = dampedDy / dtSec
                val gainY = verticalLogVelocityGain(abs(instVy))

                pendingDirectX += baseDx * gainX
                pendingDirectY = (pendingDirectY + dampedDy * gainY)
                    .coerceIn(-MAX_VERTICAL_DIRECT_STEP_PX, MAX_VERTICAL_DIRECT_STEP_PX)

                coastEngaged = false
                val isSingleFastFlickX = abs(baseDx) >= 42f && speedX >= 260f
                if (speedX < 260f || ((dtMs > 220L || consecutiveCount < 2) && !isSingleFastFlickX)) {
                    velX = 0f
                } else if (dtMs > 220L || consecutiveCount < 2) {
                    velX = instVx * gainX * 0.65f
                } else {
                    velX = velX * 0.30f + instVx * gainX * 0.70f
                }

                val isSingleFastFlickY = abs(dampedDy) >= 38f && abs(instVy) >= 260f
                if (abs(instVy) < 260f || ((dtMs > 220L || consecutiveCount < 2) && !isSingleFastFlickY)) {
                    velY = 0f
                } else if (dtMs > 220L || consecutiveCount < 2) {
                    velY = instVy * gainY * 0.60f
                } else {
                    var velocity = velY * 0.35f + instVy * gainY * 0.65f
                    if (consecutiveCount >= 3 || abs(velocity) > 1050f) {
                        velocity = velocity * VERTICAL_SURGE_FRICTION
                    }
                    velY = velocity
                }
                velY = velY.coerceIn(
                    -MAX_VERTICAL_TOUCHPAD_VELOCITY_PX_PER_SEC,
                    MAX_VERTICAL_TOUCHPAD_VELOCITY_PX_PER_SEC
                )
            }

            val speed = hypot(velX.toDouble(), velY.toDouble()).toFloat()
            if (speed > maxVelocityPxPerSec && speed > 0f) {
                val s = maxVelocityPxPerSec / speed
                velX *= s
                velY *= s
            }

            lastInputMs = nowMs
            discreteMode = isDiscreteWheel
            active = hypot(velX.toDouble(), velY.toDouble()).toFloat() >= stopThresholdPxPerSec
        }

        fun step(dtSec: Float, nowMs: Long = 0L): PhysicsStep {
            val dt = if (dtSec.isFinite()) dtSec.coerceIn(0.001f, 0.05f) else 0.016667f
            val directX = pendingDirectX
            val directY = pendingDirectY
            pendingDirectX = 0f
            pendingDirectY = 0f

            if (!active) {
                return PhysicsStep(directX, directY, 0f, 0f, active = false)
            }

            val hasDirect = abs(directX) >= 0.05f || abs(directY) >= 0.05f
            if (!discreteMode && hasDirect) {
                // Active finger-drag tracking this frame: emit direct displacement without
                // double-counting coast velocity, keeping coast primed for immediate handoff.
                coastEngaged = false
                return PhysicsStep(
                    dxPx = directX,
                    dyPx = directY,
                    velocityX = velX,
                    velocityY = velY,
                    active = true
                )
            }

            // For continuous touchpad swipes, defer coasting briefly across <12ms inter-poll jitter
            // so direct tracking and coast velocity never double-count or hitch for multiple frames.
            if (!discreteMode && !coastEngaged) {
                val idleMs = if (nowMs > 0L && lastInputMs > 0L) (nowMs - lastInputMs) else 20L
                if (idleMs < 12L) {
                    return PhysicsStep(
                        dxPx = directX,
                        dyPx = directY,
                        velocityX = velX,
                        velocityY = velY,
                        active = true
                    )
                }
                coastEngaged = true
            }

            val frictionX = if (discreteMode) wheelFriction else touchpadFriction
            val decayX = exp((-frictionX * dt).toDouble()).toFloat()
            val integralX = if (frictionX > 1e-4f) (1f - decayX) / frictionX else dt

            val decayY: Float
            val integralY: Float
            if (discreteMode) {
                decayY = decayX
                integralY = integralX
            } else {
                // Continuous vertical touchpad coast applies progressive 0.78x per-frame damping
                // scaled smoothly across refresh intervals so vertical flings decelerate naturally.
                decayY = VERTICAL_COAST_FRICTION.toDouble().pow((dt * 60f).toDouble()).toFloat()
                integralY = (1f - decayY) / TOUCHPAD_VERTICAL_COAST_FRICTION_PER_SEC
            }

            val glideDx = velX * integralX
            val glideDy = velY * integralY

            velX *= decayX
            velY *= decayY

            if (hypot(velX.toDouble(), velY.toDouble()).toFloat() < stopThresholdPxPerSec) {
                velX = 0f
                velY = 0f
                coastEngaged = false
                active = false
            }

            return PhysicsStep(
                dxPx = directX + glideDx,
                dyPx = directY + glideDy,
                velocityX = velX,
                velocityY = velY,
                active = active
            )
        }

        fun stop() {
            velX = 0f
            velY = 0f
            pendingDirectX = 0f
            pendingDirectY = 0f
            lastInputMs = 0L
            lastSignX = 0
            lastSignY = 0
            consecutiveCount = 0
            coastEngaged = false
            active = false
        }
    }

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
            val baseDy = (deltaY.toFloat() / NOTCH_UNITS) * pxPerNotchY
            val rawDy = (if (isDiscreteWheel) baseDy else dampedVerticalPixelDelta(baseDy)) * safeGain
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

        data class QuantizedScrollStep(
            val hScroll: Float,
            val vScroll: Float,
            val emittedPxX: Float,
            val emittedPxY: Float
        )

        fun clearAxis(clearX: Boolean = false, clearY: Boolean = false) {
            if (clearX) remPxX = 0f
            if (clearY) remPxY = 0f
        }

        private data class ScrollQuantums(
            val factorX: Float,
            val factorY: Float,
            val quantumX: Float,
            val quantumY: Float
        )

        private fun scrollQuantums(
            verticalFactorPx: Float,
            horizontalFactorPx: Float,
            isDiscreteWheel: Boolean
        ): ScrollQuantums {
            val factorX = if (horizontalFactorPx.isFinite() && horizontalFactorPx >= 16f) horizontalFactorPx else 64f
            val factorY = if (verticalFactorPx.isFinite() && verticalFactorPx >= 16f) verticalFactorPx else 64f
            val pxPerNotchX = if (isDiscreteWheel) WHEEL_HORIZONTAL_PX_PER_NOTCH else HORIZONTAL_SWIPE_PX_PER_NOTCH
            val pxPerNotchY = if (isDiscreteWheel) WHEEL_VERTICAL_PX_PER_NOTCH else VERTICAL_SWIPE_PX_PER_NOTCH
            return ScrollQuantums(factorX, factorY, pxPerNotchX / factorX, pxPerNotchY / factorY)
        }

        fun hasQuantizedMouseScroll(
            verticalFactorPx: Float,
            horizontalFactorPx: Float,
            isDiscreteWheel: Boolean
        ): Boolean {
            val q = scrollQuantums(verticalFactorPx, horizontalFactorPx, isDiscreteWheel)
            return abs(remPxX) >= q.quantumX || abs(remPxY) >= q.quantumY
        }

        /**
         * Emits integer Android scroll-factor pixels for `ACTION_SCROLL` (`View.onGenericMotionEvent`
         * truncates `vscroll * factor` toward zero), capping per-frame emission to [maxAndroidPxPerStep]
         * while retaining sub-pixel and excess remainders for smooth multi-frame VSYNC delivery.
         */
        fun consumeQuantizedMouseScroll(
            verticalFactorPx: Float,
            horizontalFactorPx: Float,
            isDiscreteWheel: Boolean,
            maxAndroidPxPerStep: Int = 64
        ): QuantizedScrollStep? {
            val q = scrollQuantums(verticalFactorPx, horizontalFactorPx, isDiscreteWheel)
            val maxPx = maxAndroidPxPerStep.coerceAtLeast(1)

            val androidPxX = (remPxX / q.quantumX).toInt().coerceIn(-maxPx, maxPx)
            val androidPxY = (remPxY / q.quantumY).toInt().coerceIn(-maxPx, maxPx)
            if (androidPxX == 0 && androidPxY == 0) return null

            val consumedX = androidPxX * q.quantumX
            val consumedY = androidPxY * q.quantumY
            remPxX -= consumedX
            remPxY -= consumedY

            val hScroll = if (androidPxX != 0) {
                val signX = if (androidPxX > 0) 1f else -1f
                -(androidPxX.toFloat() + signX * 0.04f) / q.factorX
            } else {
                0f
            }
            val vScroll = if (androidPxY != 0) {
                val signY = if (androidPxY > 0) 1f else -1f
                (androidPxY.toFloat() + signY * 0.04f) / q.factorY
            } else {
                0f
            }
            return QuantizedScrollStep(hScroll, vScroll, consumedX, consumedY)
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
            return verticalLogVelocityGain(speed * 1000f)
        }

        fun wheelStepGain(): Float {
            if (wheelBurstCount <= 1) return 1.0f
            return (1.0f + (wheelBurstCount - 1) * 0.18f).coerceAtMost(2.05f)
        }

        fun computeTargetSwipeSpeedPxPerMs(isDiscreteWheel: Boolean): Float {
            if (isDiscreteWheel) {
                val gain = wheelStepGain()
                val baseSpeed = if (wheelBurstCount <= 1) 1.45f else 1.85f
                return (baseSpeed * gain).coerceIn(1.35f, 3.6f)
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
                // Single isolated mouse wheel detent stops precisely without coasting;
                // rapid consecutive spins release with smooth kinetic momentum.
                if (wheelBurstCount <= 1) return Pair(0f, 0f)
                val burstBoost = wheelStepGain()
                val dirMag = hypot(emaVx.toDouble(), emaVy.toDouble()).toFloat()
                if (dirMag < 0.01f) {
                    val last = samples.last()
                    val lastMag = hypot(last.dxPx.toDouble(), last.dyPx.toDouble()).toFloat()
                    if (lastMag < 1f) return Pair(0f, 0f)
                    val targetSpeed = 0.72f * burstBoost
                    rawVx = (last.dxPx / lastMag) * targetSpeed
                    rawVy = (last.dyPx / lastMag) * targetSpeed
                } else {
                    val targetSpeed = (0.72f * burstBoost + dirMag * 0.25f).coerceIn(0.65f, 3.2f)
                    rawVx = (emaVx / dirMag) * targetSpeed
                    rawVy = (emaVy / dirMag) * targetSpeed
                }
            } else {
                // Single isolated micro-nudge must stop 1:1 with zero kinetic fling.
                if (samples.size < 2) return Pair(0f, 0f)
                val last = samples.last()
                val prev = samples[samples.size - 2]
                val tailDt = (last.tMs - prev.tMs).coerceAtLeast(8L).toFloat()
                val tailSpeed = hypot(last.dxPx.toDouble(), last.dyPx.toDouble()).toFloat() / tailDt
                if (tailSpeed < 0.30f) return Pair(0f, 0f)

                val gain = touchpadAccelerationGain()
                rawVx = emaVx * gain
                val verticalSpeed = abs(emaVy)
                val verticalDamp = if (verticalSpeed > 0.35f) VERTICAL_SURGE_FRICTION else 1.0f
                rawVy = (emaVy * gain * verticalDamp).coerceIn(
                    -MAX_VERTICAL_RELEASE_SPEED_PX_PER_MS,
                    MAX_VERTICAL_RELEASE_SPEED_PX_PER_MS
                )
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
            return if (speed >= 1.2f) 58L else 120L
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
    private const val WHEEL_HORIZONTAL_PX_PER_NOTCH = 72f
    private const val WHEEL_VERTICAL_PX_PER_NOTCH = 84f
    private const val BURST_EXPONENT = 0.82
    private const val TOUCH_SLOP_BREAKIN_PX = 16f
    private const val MIN_FLING_EXIT_SPEED_PX_PER_MS = 0.45f
    private const val MAX_RELEASE_SPEED_PX_PER_MS = 2.65f
    private const val MAX_VERTICAL_RELEASE_SPEED_PX_PER_MS = 1.85f
    private const val VERTICAL_SURGE_FRICTION = 0.78f
    private const val VERTICAL_COAST_FRICTION = 0.78f
    private const val TOUCHPAD_VERTICAL_COAST_FRICTION_PER_SEC = 14.9076f
    private const val MAX_VERTICAL_TOUCHPAD_VELOCITY_PX_PER_SEC = 2150f
    private const val MAX_VERTICAL_DIRECT_STEP_PX = 76f
    private const val RELEASE_STROKE_DURATION_MS = 22L
    private const val ZERO_FLING_RELEASE_HOLD_MS = 52L

    /**
     * Preserves 1:1 fingertip pacing for fine/short vertical trackpad ticks while smoothly
     * compressing sudden large bursts along a natural logarithmic curve.
     */
    fun dampedVerticalPixelDelta(rawDy: Float): Float {
        if (!rawDy.isFinite() || rawDy == 0f) return 0f
        val mag = abs(rawDy)
        if (mag <= 24f) return rawDy
        val sign = if (rawDy > 0f) 1f else -1f
        return sign * (24f + 22f * ln(1f + (mag - 24f) / 22f))
    }

    /**
     * Logarithmic speed gain curve for continuous trackpad motion: strictly 1:1 at low speeds
     * and smoothly capped below runaway thresholds during rapid sweeps.
     */
    fun verticalLogVelocityGain(speedPxPerSec: Float): Float {
        if (!speedPxPerSec.isFinite() || speedPxPerSec <= 340f) return 1.0f
        return (1.0f + 0.16f * ln(1f + (speedPxPerSec - 340f) / 480f)).coerceAtMost(1.38f)
    }

    fun pxToMouseNotches(dxPx: Float, dyPx: Float, isDiscreteWheel: Boolean): Pair<Float, Float> {
        val pxPerNotchX = if (isDiscreteWheel) WHEEL_HORIZONTAL_PX_PER_NOTCH else HORIZONTAL_SWIPE_PX_PER_NOTCH
        val pxPerNotchY = if (isDiscreteWheel) WHEEL_VERTICAL_PX_PER_NOTCH else VERTICAL_SWIPE_PX_PER_NOTCH
        val hScroll = if (dxPx.isFinite() && pxPerNotchX > 0f) -dxPx / pxPerNotchX else 0f
        val vScroll = if (dyPx.isFinite() && pxPerNotchY > 0f) dyPx / pxPerNotchY else 0f
        return Pair(hScroll, vScroll)
    }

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
        screenHeight: Int,
        density: Float = 1f
    ): SwipeSegment? {
        if (deltaX == 0 && deltaY == 0) return null
        val rawDx = -scaleAxisPx(deltaX, HORIZONTAL_SWIPE_PX_PER_NOTCH)
        val rawDy = scaleAxisPx(deltaY, VERTICAL_SWIPE_PX_PER_NOTCH)
        return computeSwipeSegmentFromPx(rawDx, rawDy, pxX, pxY, screenWidth, screenHeight, density)
    }

    fun computeSwipeSegmentFromPx(
        rawDx: Float,
        rawDy: Float,
        pxX: Float,
        pxY: Float,
        screenWidth: Int,
        screenHeight: Int,
        density: Float = 1f
    ): SwipeSegment? {
        if (!rawDx.isFinite() || !rawDy.isFinite() ||
            !pxX.isFinite() || !pxY.isFinite() ||
            screenWidth <= 20 || screenHeight <= 20
        ) {
            return null
        }

        val (minX, maxX, minY, maxY) = safeBounds(screenWidth, screenHeight, density, hasHorizontal = abs(rawDx) > 0.1f)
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
        screenHeight: Int,
        density: Float = 1f
    ): ContinuationResult {
        if (!curX.isFinite() || !curY.isFinite() ||
            !deltaPxX.isFinite() || !deltaPxY.isFinite() ||
            screenWidth <= 20 || screenHeight <= 20
        ) {
            return ContinuationResult(null, outOfBounds = true)
        }
        val (minX, maxX, minY, maxY) = safeBounds(screenWidth, screenHeight, density, hasHorizontal = abs(deltaPxX) > 0.1f)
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
        screenHeight: Int,
        density: Float = 1f
    ): BoundaryClipResult {
        if (!curX.isFinite() || !curY.isFinite() ||
            !deltaPxX.isFinite() || !deltaPxY.isFinite() ||
            screenWidth <= 20 || screenHeight <= 20
        ) {
            return BoundaryClipResult(null, deltaPxX, deltaPxY)
        }
        val (minX, maxX, minY, maxY) = safeBounds(screenWidth, screenHeight, density, hasHorizontal = abs(deltaPxX) > 0.1f)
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
        screenHeight: Int,
        density: Float = 1f
    ): Pair<Float, Float> {
        if (screenWidth <= 20 || screenHeight <= 20) return Pair(anchorX, anchorY)
        val (minX, maxX, minY, maxY) = safeBounds(screenWidth, screenHeight, density, hasHorizontal = abs(dirDx) > 0.1f)
        val spanX = maxX - minX
        val spanY = maxY - minY
        var x = anchorX.coerceIn(minX, maxX)
        var y = anchorY.coerceIn(minY, maxY)
        if (dirDx > 0f && (maxX - x) < spanX * 0.35f) {
            x = (x - spanX * 0.50f).coerceIn(minX, maxX)
        } else if (dirDx < 0f && (x - minX) < spanX * 0.35f) {
            x = (x + spanX * 0.50f).coerceIn(minX, maxX)
        }
        if (dirDy > 0f && (maxY - y) < spanY * 0.35f) {
            y = (y - spanY * 0.50f).coerceIn(minY, maxY)
        } else if (dirDy < 0f && (y - minY) < spanY * 0.35f) {
            y = (y + spanY * 0.50f).coerceIn(minY, maxY)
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
        screenHeight: Int,
        density: Float = 1f
    ): KineticReleaseSegment? {
        if (!curX.isFinite() || !curY.isFinite() ||
            !vxPxPerMs.isFinite() || !vyPxPerMs.isFinite() ||
            screenWidth <= 20 || screenHeight <= 20
        ) {
            return null
        }
        val (minX, maxX, minY, maxY) = safeBounds(screenWidth, screenHeight, density, hasHorizontal = abs(vxPxPerMs) > 0.05f)
        val clampedCurX = curX.coerceIn(minX, maxX)
        val clampedCurY = curY.coerceIn(minY, maxY)

        val speed = hypot(vxPxPerMs.toDouble(), vyPxPerMs.toDouble()).toFloat()
        if (speed < MIN_FLING_EXIT_SPEED_PX_PER_MS) {
            return KineticReleaseSegment(
                segment = SwipeSegment(clampedCurX, clampedCurY, clampedCurX, clampedCurY),
                durationMs = ZERO_FLING_RELEASE_HOLD_MS,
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
                durationMs = ZERO_FLING_RELEASE_HOLD_MS,
                exitSpeedPxPerMs = 0f
            )
        }

        val durationMs = (actualDist / clampedSpeed).toLong().coerceIn(14L, 26L)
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

    private fun safeBounds(
        screenWidth: Int,
        screenHeight: Int,
        density: Float = 1f,
        hasHorizontal: Boolean = true
    ): Bounds {
        // Keep horizontal swipes clear of Android >= 48dp system back-gesture edges and Samsung Edge Panel handles.
        val d = density.coerceAtLeast(1f)
        val rawMarginX = if (hasHorizontal) {
            kotlin.math.max(screenWidth * 0.09f, 56f * d).coerceAtLeast(72f)
        } else {
            kotlin.math.max(screenWidth * 0.04f, 24f * d)
        }
        val marginX = rawMarginX.coerceAtMost(screenWidth / 3f)
        val marginY = kotlin.math.max(screenHeight * 0.08f, 48f * d).coerceIn(64f, kotlin.math.max(64f, screenHeight / 3f))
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
