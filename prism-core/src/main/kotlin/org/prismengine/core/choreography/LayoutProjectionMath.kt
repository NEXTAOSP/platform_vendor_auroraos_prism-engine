// SPDX-License-Identifier: Apache-2.0
package org.prismengine.core.choreography

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Mutable 1D spring state supporting continuous velocity handoff on mid-flight interruption.
 */
class SpringState(
    var value: Float,
    var velocity: Float = 0f,
) {
    fun copy(): SpringState = SpringState(value, velocity)
}

/**
 * Exact closed-form analytical damped harmonic oscillator solver.
 *
 * Unlike explicit Euler stepping, this solver is unconditionally stable at any refresh rate
 * (60/90/120/144Hz or dropped frames) and preserves exact position + velocity across
 * target changes when a user interrupts an in-progress transition.
 */
object SpringSolver {
    const val DEFAULT_POS_EPSILON = 0.35f
    const val DEFAULT_VEL_EPSILON = 2.0f

    fun step(
        state: SpringState,
        target: Float,
        tuning: SpringTuning,
        dtSec: Float,
        posEpsilon: Float = DEFAULT_POS_EPSILON,
        velEpsilon: Float = DEFAULT_VEL_EPSILON,
    ): Boolean {
        val dt = dtSec.coerceIn(0f, 0.064f)
        val x0 = state.value - target
        val v0 = state.velocity
        if (abs(x0) <= posEpsilon && abs(v0) <= velEpsilon) {
            state.value = target
            state.velocity = 0f
            return true
        }
        if (dt <= 0f) return false

        val zeta = tuning.safeDamping
        val omega = tuning.omega

        val nextX: Float
        val nextV: Float

        when {
            zeta < 0.9995f -> {
                // Under-damped: smooth overshoot / natural bounce.
                val omegaD = omega * sqrt((1f - zeta * zeta).coerceAtLeast(1e-6f))
                val decay = exp((-zeta * omega * dt).toDouble()).toFloat()
                val cosTerm = cos((omegaD * dt).toDouble()).toFloat()
                val sinTerm = sin((omegaD * dt).toDouble()).toFloat()
                val c1 = x0
                val c2 = (v0 + zeta * omega * x0) / omegaD
                nextX = decay * (c1 * cosTerm + c2 * sinTerm)
                nextV = decay * (
                    (-zeta * omega * c1 + omegaD * c2) * cosTerm +
                        (-zeta * omega * c2 - omegaD * c1) * sinTerm
                    )
            }
            zeta > 1.0005f -> {
                // Over-damped: fast exponential settle without oscillation.
                val root = omega * sqrt((zeta * zeta - 1f).coerceAtLeast(1e-6f))
                val r1 = -zeta * omega + root
                val r2 = -zeta * omega - root
                val denom = (r1 - r2).takeIf { abs(it) > 1e-5f } ?: 1e-5f
                val c1 = (v0 - r2 * x0) / denom
                val c2 = x0 - c1
                val e1 = exp((r1 * dt).toDouble()).toFloat()
                val e2 = exp((r2 * dt).toDouble()).toFloat()
                nextX = c1 * e1 + c2 * e2
                nextV = c1 * r1 * e1 + c2 * r2 * e2
            }
            else -> {
                // Critically damped: fastest non-oscillatory arrival.
                val decay = exp((-omega * dt).toDouble()).toFloat()
                val c1 = x0
                val c2 = v0 + omega * x0
                nextX = decay * (c1 + c2 * dt)
                nextV = decay * (c2 - omega * (c1 + c2 * dt))
            }
        }

        if (!nextX.isFinite() || !nextV.isFinite()) {
            state.value = target
            state.velocity = 0f
            return true
        }

        state.value = target + nextX
        state.velocity = nextV
        if (abs(nextX) <= posEpsilon && abs(nextV) <= velEpsilon) {
            state.value = target
            state.velocity = 0f
            return true
        }
        return false
    }
}

/**
 * Computed GPU layer projection transform that maps a destination composable's natural layout
 * [target] onto the current animated [current] bounding box, plus inverse-scale factors to keep
 * nested text and icons free from aspect-ratio distortion.
 */
data class ProjectionTransform(
    val translationX: Float = 0f,
    val translationY: Float = 0f,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val inverseScaleX: Float = 1f,
    val inverseScaleY: Float = 1f,
    val cornerRadiusPx: Float = 0f,
    val alpha: Float = 1f,
    val progress: Float = 1f,
) {
    companion object {
        val Identity = ProjectionTransform()
    }
}

/**
 * Layout Projection mathematics inspired by Framer Motion / layout-projection and Material ArcMotion.
 */
object LayoutProjectionMath {
    private const val MIN_SCALE = 0.12f
    private const val MAX_SCALE = 6.0f

    /**
     * Projects [target] onto [current] around `TransformOrigin.Center`, returning both the
     * container transform and exact inverse scale factors `(1/scaleX, 1/scaleY)` for children.
     */
    fun project(
        current: Rect,
        target: Rect,
        cornerRadiusPx: Float,
        alpha: Float,
        progress: Float,
        compensateChildren: Boolean = true,
    ): ProjectionTransform {
        val targetW = target.width.coerceAtLeast(1f)
        val targetH = target.height.coerceAtLeast(1f)
        val rawScaleX = (current.width.coerceAtLeast(1f) / targetW).coerceIn(MIN_SCALE, MAX_SCALE)
        val rawScaleY = (current.height.coerceAtLeast(1f) / targetH).coerceIn(MIN_SCALE, MAX_SCALE)
        val dx = current.center.x - target.center.x
        val dy = current.center.y - target.center.y

        // Keep child content aspect ratio undistorted by applying the exact inverse scale.
        val invX = if (compensateChildren) (1f / rawScaleX).coerceIn(1f / MAX_SCALE, 1f / MIN_SCALE) else 1f
        val invY = if (compensateChildren) (1f / rawScaleY).coerceIn(1f / MAX_SCALE, 1f / MIN_SCALE) else 1f

        return ProjectionTransform(
            translationX = if (dx.isFinite()) dx else 0f,
            translationY = if (dy.isFinite()) dy else 0f,
            scaleX = rawScaleX,
            scaleY = rawScaleY,
            inverseScaleX = invX,
            inverseScaleY = invY,
            cornerRadiusPx = cornerRadiusPx.coerceAtLeast(0f),
            alpha = alpha.coerceIn(0f, 1f),
            progress = progress.coerceIn(0f, 1f),
        )
    }

    /**
     * Evaluates a smooth quadratic Bezier perpendicular arc deflection at normalized progress [p].
     * Peaks at `p = 0.5` with `arcCurvature * distance` and vanishes cleanly at `p = 0` and `p = 1`.
     */
    fun arcOffset(
        start: Offset,
        end: Offset,
        progress: Float,
        path: ChoreographyPath,
        curvature: Float,
    ): Offset {
        if (path == ChoreographyPath.Linear || curvature <= 0.001f) return Offset.Zero
        val p = progress.coerceIn(0f, 1f)
        val dx = end.x - start.x
        val dy = end.y - start.y
        val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat()
        if (dist < 12f) return Offset.Zero

        // Perpendicular unit normal
        var nx = -dy / dist
        var ny = dx / dist
        when (path) {
            ChoreographyPath.ArcUp -> if (ny > 0f) { nx = -nx; ny = -ny }
            ChoreographyPath.ArcDown -> if (ny < 0f) { nx = -nx; ny = -ny }
            ChoreographyPath.ArcAuto -> {
                // Favor an upward arc when traveling mostly horizontally, or outward when diagonal.
                if (abs(dx) >= abs(dy)) {
                    if (ny > 0f) { nx = -nx; ny = -ny }
                } else if (nx * (if (dx >= 0f) 1f else -1f) < 0f) {
                    nx = -nx; ny = -ny
                }
            }
            ChoreographyPath.Linear -> return Offset.Zero
        }

        // Quadratic Bezier bulge: 4 * p * (1 - p) peaks at 1.0 when p = 0.5.
        val bulge = 4f * p * (1f - p) * dist * curvature.coerceIn(0f, 0.45f)
        return Offset(nx * bulge, ny * bulge)
    }
}
