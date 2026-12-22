// SPDX-License-Identifier: Apache-2.0
package org.prismengine.core.choreography

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.PI
import kotlin.math.sqrt

/**
 * Runtime debug override configuration used by the Choreography Lab panel (in Settings,
 * Prism Studio, or developer overlays) to hot-switch presets, tune spring physics, adjust
 * arc intensity & stagger base delay, enable slow-motion inspection, and toggle source/target
 * anchor wireframes across both Compose ([PrismChoreographyHost]) and View/Activity
 * ([PrismActivityTransitionBridge]) surfaces.
 */
@Immutable
data class ChoreographyLabConfig(
    val enabled: Boolean = false,
    val presetId: String? = null,
    val stiffness: Float? = null,
    val dampingRatio: Float? = null,
    val arcIntensity: Float? = null,
    val baseDelayMs: Float? = null,
    val slowMotionScale: Float = 1f,
    val showAnchorWireframes: Boolean = false,
) {
    val effectiveSlowMotionScale: Float
        get() = if (enabled) slowMotionScale.coerceIn(MIN_SLOW_MOTION, MAX_SLOW_MOTION) else 1f

    val effectiveShowWireframes: Boolean
        get() = enabled && showAnchorWireframes

    fun effectiveDurationScale(systemAnimatorScale: Float): Float {
        val sys = systemAnimatorScale.coerceAtLeast(0f)
        if (sys <= 0.01f) return 0f
        return (sys * effectiveSlowMotionScale).coerceIn(0.10f, 20f)
    }

    /**
     * Applies active lab overrides deterministically onto [base] without mutating the original
     * recipe. When [enabled] is `false`, returns [base] unchanged.
     */
    fun applyTo(base: ChoreographyRecipe): ChoreographyRecipe {
        if (!enabled) return base

        val presetRecipe = presetId?.trim()?.takeIf { it.isNotEmpty() }?.let {
            ChoreographyPresets.byId(it)
        } ?: base

        // If preset explicitly turns choreography off, respect disabled budget immediately.
        if (!presetRecipe.budget.enabled) {
            return presetRecipe
        }

        val overriddenSprings = applySpringOverrides(presetRecipe.springs)
        val overriddenRules = applyRuleOverrides(presetRecipe.rules)
        val overriddenEnter = applyUnmatchedOverrides(presetRecipe.enterUnmatched)
        val overriddenExitAbove = applyUnmatchedOverrides(presetRecipe.exitAboveTrigger)
        val overriddenExitBelow = applyUnmatchedOverrides(presetRecipe.exitBelowTrigger)

        return presetRecipe.copy(
            springs = overriddenSprings,
            rules = overriddenRules,
            enterUnmatched = overriddenEnter,
            exitAboveTrigger = overriddenExitAbove,
            exitBelowTrigger = overriddenExitBelow,
        )
    }

    private fun applySpringOverrides(
        springs: Map<String, SpringTuning>,
    ): Map<String, SpringTuning> {
        val targetStiffness = stiffness?.takeIf { it.isFinite() }?.coerceIn(MIN_STIFFNESS, MAX_STIFFNESS)
        val targetDamping = dampingRatio?.takeIf { it.isFinite() }?.coerceIn(MIN_DAMPING, MAX_DAMPING)
        if (targetStiffness == null && targetDamping == null) return springs

        val baseHeroStiffness = (springs["hero"] ?: SpringTuning()).stiffness.coerceAtLeast(1f)
        return springs.mapValues { (name, tuning) ->
            val resolvedDamping = targetDamping ?: tuning.dampingRatio
            val resolvedResponse = if (targetStiffness != null) {
                val scaledStiffness = if (name == "hero") {
                    targetStiffness
                } else {
                    val ratio = (tuning.stiffness / baseHeroStiffness).coerceIn(0.45f, 2.2f)
                    (targetStiffness * ratio).coerceIn(MIN_STIFFNESS, MAX_STIFFNESS)
                }
                responseSecFromStiffness(scaledStiffness)
            } else {
                tuning.responseSec
            }
            SpringTuning(
                dampingRatio = resolvedDamping,
                responseSec = resolvedResponse,
            )
        }
    }

    private fun applyRuleOverrides(rules: List<ChoreographyRule>): List<ChoreographyRule> {
        val arc = arcIntensity?.takeIf { it.isFinite() }?.coerceIn(0f, MAX_ARC_INTENSITY) ?: return rules
        return rules.map { rule ->
            val nextPath = when {
                arc <= 0.001f -> ChoreographyPath.Linear
                rule.action.path == ChoreographyPath.Linear && rule.action.mode != MorphMode.TextMorph ->
                    ChoreographyPath.ArcAuto
                else -> rule.action.path
            }
            rule.copy(
                action = rule.action.copy(
                    path = nextPath,
                    arcCurvature = arc,
                ),
            )
        }
    }

    private fun applyUnmatchedOverrides(spec: UnmatchedMotionSpec): UnmatchedMotionSpec {
        val delay = baseDelayMs?.takeIf { it.isFinite() }?.coerceIn(0f, MAX_BASE_DELAY_MS) ?: return spec
        val wrappedDelayExpr: ((ChoreographyEvalContext) -> Float)? = spec.delayMsExpr?.let { orig ->
            { ctx -> (orig(ctx) + delay).coerceIn(0f, 320f) }
        }
        val boostedMax = maxOf(spec.maxDelayMs, delay * 4f).coerceIn(0f, 320f)
        return spec.copy(
            delayMsPerRank = delay.coerceIn(0f, 80f),
            maxDelayMs = boostedMax,
            delayMsExpr = wrappedDelayExpr,
        )
    }

    companion object {
        const val MIN_STIFFNESS = 40f
        const val MAX_STIFFNESS = 2500f
        const val MIN_DAMPING = 0.35f
        const val MAX_DAMPING = 1.35f
        const val MAX_ARC_INTENSITY = 0.45f
        const val MAX_BASE_DELAY_MS = 120f
        const val MIN_SLOW_MOTION = 0.25f
        const val MAX_SLOW_MOTION = 8.0f

        /**
         * Converts spring stiffness `k = omega^2` into `SpringTuning.responseSec = 2*pi / sqrt(k)`.
         */
        fun responseSecFromStiffness(stiffness: Float): Float {
            val safeK = stiffness.coerceIn(MIN_STIFFNESS, MAX_STIFFNESS)
            val omega = sqrt(safeK.toDouble())
            return (2.0 * PI / omega).toFloat().coerceIn(0.10f, 1.25f)
        }
    }
}

/**
 * Process-wide runtime override controller for Choreography Lab.
 *
 * Uses Compose snapshot state ([mutableStateOf]) so Compose hosts ([PrismChoreographyHost])
 * re-read overrides reactively with zero boilerplate, while also notifying non-Compose
 * listeners (such as [PrismActivityTransitionBridge] in traditional Activities).
 */
object PrismChoreographyLab {
    var config: ChoreographyLabConfig by mutableStateOf(ChoreographyLabConfig())
        private set

    private val listeners = CopyOnWriteArrayList<(ChoreographyLabConfig) -> Unit>()

    fun currentConfig(): ChoreographyLabConfig = config

    fun update(transform: (ChoreographyLabConfig) -> ChoreographyLabConfig) {
        val next = transform(config)
        if (next == config) return
        config = next
        for (listener in listeners) {
            listener(next)
        }
    }

    fun setEnabled(enabled: Boolean) = update { it.copy(enabled = enabled) }

    fun setPreset(presetId: String?) = update {
        it.copy(enabled = true, presetId = presetId)
    }

    fun setSpring(stiffness: Float? = config.stiffness, dampingRatio: Float? = config.dampingRatio) =
        update {
            it.copy(
                enabled = true,
                stiffness = stiffness?.coerceIn(ChoreographyLabConfig.MIN_STIFFNESS, ChoreographyLabConfig.MAX_STIFFNESS),
                dampingRatio = dampingRatio?.coerceIn(ChoreographyLabConfig.MIN_DAMPING, ChoreographyLabConfig.MAX_DAMPING),
            )
        }

    fun setArcIntensity(arcIntensity: Float?) = update {
        it.copy(
            enabled = true,
            arcIntensity = arcIntensity?.coerceIn(0f, ChoreographyLabConfig.MAX_ARC_INTENSITY),
        )
    }

    fun setBaseDelayMs(baseDelayMs: Float?) = update {
        it.copy(
            enabled = true,
            baseDelayMs = baseDelayMs?.coerceIn(0f, ChoreographyLabConfig.MAX_BASE_DELAY_MS),
        )
    }

    fun setSlowMotionScale(scale: Float) = update {
        it.copy(
            enabled = true,
            slowMotionScale = scale.coerceIn(ChoreographyLabConfig.MIN_SLOW_MOTION, ChoreographyLabConfig.MAX_SLOW_MOTION),
        )
    }

    fun setShowAnchorWireframes(show: Boolean) = update {
        it.copy(
            enabled = true,
            showAnchorWireframes = show,
        )
    }

    fun reset() {
        val defaultConfig = ChoreographyLabConfig()
        if (config == defaultConfig) return
        config = defaultConfig
        for (listener in listeners) {
            listener(defaultConfig)
        }
    }

    fun resolveRecipe(base: ChoreographyRecipe): ChoreographyRecipe = config.applyTo(base)

    fun addListener(listener: (ChoreographyLabConfig) -> Unit) {
        listeners.addIfAbsent(listener)
    }

    fun removeListener(listener: (ChoreographyLabConfig) -> Unit) {
        listeners.remove(listener)
    }
}
