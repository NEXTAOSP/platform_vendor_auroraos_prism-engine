// SPDX-License-Identifier: Apache-2.0
package org.prismengine.runtime

import kotlinx.serialization.Serializable
import org.prismengine.core.choreography.ChoreographyAction
import org.prismengine.core.choreography.ChoreographyBudget
import org.prismengine.core.choreography.ChoreographyEvalContext
import org.prismengine.core.choreography.ChoreographyPath
import org.prismengine.core.choreography.ChoreographyPredicate
import org.prismengine.core.choreography.ChoreographyPresets
import org.prismengine.core.choreography.ChoreographyRecipe
import org.prismengine.core.choreography.ChoreographyRelation
import org.prismengine.core.choreography.ChoreographyRole
import org.prismengine.core.choreography.ChoreographyRule
import org.prismengine.core.choreography.MorphMode
import org.prismengine.core.choreography.SpringTuning
import org.prismengine.core.choreography.UnmatchedMotionSpec

/**
 * Serializable `.prism` contract compiled from `system/choreography.json` (capability
 * `system.choreography.v1`) or `apps/<packageName>/choreography.json`.
 *
 * Authors may pick a built-in [preset] (`fluid_morph`, `crisp_projection`, `liquid_breath`,
 * `off`, or `custom`) and sparsely override springs, rules, budget, and `MotionVm` expressions.
 */
@Serializable
data class SystemChoreographySpec(
    val version: Int = 1,
    val preset: String = ChoreographyPresets.ID_FLUID_MORPH,
    val parameters: Map<String, Float> = emptyMap(),
    val budget: ChoreographyBudgetSpec? = null,
    val springs: Map<String, SpringTuningSpec>? = null,
    val rules: List<ChoreographyRuleSpec>? = null,
    val enterUnmatched: UnmatchedMotionContractSpec? = null,
    val exitAboveTrigger: UnmatchedMotionContractSpec? = null,
    val exitBelowTrigger: UnmatchedMotionContractSpec? = null,
)

@Serializable
data class ChoreographyBudgetSpec(
    val enabled: Boolean = true,
    val maxTrackedElements: Int = 20,
    val maxMorphPairs: Int = 10,
    val captureTimeoutMs: Long = 16L,
    val enableAgslTransitionFx: Boolean = true,
    val respectAnimatorDurationScale: Boolean = true,
)

@Serializable
data class SpringTuningSpec(
    val dampingRatio: Float = 0.86f,
    val responseSec: Float = 0.42f,
)

@Serializable
data class ChoreographyPredicateSpec(
    val roles: List<String> = emptyList(),
    val requireTrigger: Boolean = false,
    val requireWithinTrigger: Boolean = false,
    val requireHasSharedKey: Boolean = false,
    val requireHasIcon: Boolean = false,
    val requireHasTitle: Boolean = false,
    val idPrefix: String? = null,
)

@Serializable
data class ChoreographyRelationSpec(
    val sameSharedKey: Boolean = false,
    val sameId: Boolean = false,
    val sameIcon: Boolean = false,
    val sameTitle: Boolean = false,
    val sameRole: Boolean = false,
)

@Serializable
data class ChoreographyActionSpec(
    val mode: String = "layoutProjection",
    val spring: String = "hero",
    val path: String = "arcAuto",
    val arcCurvature: Float = 0.16f,
    val morphCorner: Boolean = true,
    val morphSurface: Boolean = true,
    val scaleContentCompensated: Boolean = true,
    val shader: String? = null,
)

@Serializable
data class ChoreographyRuleSpec(
    val id: String,
    val priority: Int = 50,
    val from: ChoreographyPredicateSpec = ChoreographyPredicateSpec(),
    val to: ChoreographyPredicateSpec = ChoreographyPredicateSpec(),
    val relation: ChoreographyRelationSpec = ChoreographyRelationSpec(),
    val action: ChoreographyActionSpec = ChoreographyActionSpec(),
)

@Serializable
data class UnmatchedMotionContractSpec(
    val spring: String = "cascade",
    val translateXDp: Float = 0f,
    val translateYDp: Float = 28f,
    val staggerStepDp: Float = 10f,
    val scaleEdge: Float = 0.96f,
    val alphaEdge: Float = 0f,
    val delayMsPerRank: Float = 16f,
    val maxDelayMs: Float = 96f,
    val translateXExpr: String? = null,
    val translateYExpr: String? = null,
    val delayMsExpr: String? = null,
    val scaleExpr: String? = null,
)

private val CHOREOGRAPHY_PRESETS = setOf(
    ChoreographyPresets.ID_FLUID_MORPH,
    ChoreographyPresets.ID_CRISP_PROJECTION,
    ChoreographyPresets.ID_LIQUID_BREATH,
    ChoreographyPresets.ID_OFF,
    "custom",
)
private val CHOREOGRAPHY_ID = Regex("[a-zA-Z0-9_-]{1,48}")
private val SPRING_KEY = Regex("[a-zA-Z_][a-zA-Z0-9_-]{0,31}")
private val PARAM_KEY = Regex("[a-zA-Z_][a-zA-Z_0-9]*")
private val CHOREOGRAPHY_SHADER_NAME = Regex("[a-z0-9_-]{1,48}")

/**
 * Validates [spec] strictly against safety/performance bounds and compiles optional `MotionVm`
 * expressions into a runtime [ChoreographyRecipe].
 */
fun compileChoreography(
    spec: SystemChoreographySpec,
    resources: Map<String, ByteArray>? = null,
): ChoreographyRecipe {
    require(spec.version == 1) { "Unsupported choreography version: ${spec.version}" }
    val presetKey = spec.preset.trim().lowercase()
    require(presetKey in CHOREOGRAPHY_PRESETS) { "Unknown choreography preset: ${spec.preset}" }

    require(spec.parameters.size <= 32) { "Too many choreography parameters (max 32)" }
    spec.parameters.forEach { (key, value) ->
        require(PARAM_KEY.matches(key) && MotionInput.entries.none { it.symbol == key }) {
            "Invalid choreography parameter name: $key"
        }
        require(value.isFinite() && value in -100_000f..100_000f) {
            "Choreography parameter out of range: $key"
        }
    }

    val base = if (presetKey == "custom") ChoreographyPresets.FluidMorph else ChoreographyPresets.byId(presetKey)

    val budget = spec.budget?.let { b ->
        require(b.maxTrackedElements in 4..64) { "choreography.budget.maxTrackedElements out of range" }
        require(b.maxMorphPairs in 0..32) { "choreography.budget.maxMorphPairs out of range" }
        require(b.captureTimeoutMs in 4L..64L) { "choreography.budget.captureTimeoutMs out of range" }
        ChoreographyBudget(
            enabled = b.enabled,
            maxTrackedElements = b.maxTrackedElements,
            maxMorphPairs = b.maxMorphPairs,
            captureTimeoutMs = b.captureTimeoutMs,
            enableAgslTransitionFx = b.enableAgslTransitionFx,
            respectAnimatorDurationScale = b.respectAnimatorDurationScale,
        )
    } ?: base.budget

    val compiledSprings = spec.springs?.let { map ->
        require(map.size <= 16) { "Too many choreography springs (max 16)" }
        map.mapValues { (name, s) ->
            require(SPRING_KEY.matches(name)) { "Invalid choreography spring key: $name" }
            require(s.dampingRatio.isFinite() && s.dampingRatio in 0.35f..1.35f) {
                "choreography.springs.$name.dampingRatio out of range"
            }
            require(s.responseSec.isFinite() && s.responseSec in 0.10f..1.25f) {
                "choreography.springs.$name.responseSec out of range"
            }
            SpringTuning(dampingRatio = s.dampingRatio, responseSec = s.responseSec)
        }
    }.orEmpty()
    val effectiveSprings = base.springs + compiledSprings

    fun requireSpring(name: String, label: String): String {
        require(name in effectiveSprings) { "$label references unknown spring: $name" }
        return name
    }

    val rules = spec.rules?.let { list ->
        require(list.size <= 32) { "Too many choreography rules (max 32)" }
        val seenIds = mutableSetOf<String>()
        list.map { rule ->
            require(CHOREOGRAPHY_ID.matches(rule.id)) { "Invalid choreography rule id: ${rule.id}" }
            require(seenIds.add(rule.id)) { "Duplicate choreography rule id: ${rule.id}" }
            require(rule.priority in 0..1000) { "choreography.rules.${rule.id}.priority out of range" }
            val action = compileAction(rule.action, rule.id, resources, ::requireSpring)
            ChoreographyRule(
                id = rule.id,
                priority = rule.priority,
                from = compilePredicate(rule.from, "choreography.rules.${rule.id}.from"),
                to = compilePredicate(rule.to, "choreography.rules.${rule.id}.to"),
                relation = ChoreographyRelation(
                    sameSharedKey = rule.relation.sameSharedKey,
                    sameId = rule.relation.sameId,
                    sameIcon = rule.relation.sameIcon,
                    sameTitle = rule.relation.sameTitle,
                    sameRole = rule.relation.sameRole,
                ),
                action = action,
            )
        }
    } ?: base.rules

    val enterUnmatched = spec.enterUnmatched?.let {
        compileUnmatched(it, "choreography.enterUnmatched", spec.parameters, ::requireSpring)
    } ?: base.enterUnmatched
    val exitAbove = spec.exitAboveTrigger?.let {
        compileUnmatched(it, "choreography.exitAboveTrigger", spec.parameters, ::requireSpring)
    } ?: base.exitAboveTrigger
    val exitBelow = spec.exitBelowTrigger?.let {
        compileUnmatched(it, "choreography.exitBelowTrigger", spec.parameters, ::requireSpring)
    } ?: base.exitBelowTrigger

    return ChoreographyRecipe(
        presetId = presetKey,
        budget = budget,
        springs = effectiveSprings,
        rules = rules,
        enterUnmatched = enterUnmatched,
        exitAboveTrigger = exitAbove,
        exitBelowTrigger = exitBelow,
    )
}

private fun compilePredicate(spec: ChoreographyPredicateSpec, label: String): ChoreographyPredicate {
    require(spec.roles.size <= ChoreographyRole.entries.size) { "$label has too many roles" }
    val roles = spec.roles.map { raw ->
        ChoreographyRole.entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) }
            ?: error("$label unknown role: $raw")
    }.toSet()
    spec.idPrefix?.let {
        require(it.length <= 64) { "$label.idPrefix too long" }
    }
    return ChoreographyPredicate(
        roles = roles,
        requireTrigger = spec.requireTrigger,
        requireWithinTrigger = spec.requireWithinTrigger,
        requireHasSharedKey = spec.requireHasSharedKey,
        requireHasIcon = spec.requireHasIcon,
        requireHasTitle = spec.requireHasTitle,
        idPrefix = spec.idPrefix?.takeIf { it.isNotBlank() },
    )
}

private fun compileAction(
    spec: ChoreographyActionSpec,
    ruleId: String,
    resources: Map<String, ByteArray>?,
    requireSpring: (String, String) -> String,
): ChoreographyAction {
    val label = "choreography.rules.$ruleId.action"
    val mode = parseMorphMode(spec.mode, label)
    val path = parseChoreographyPath(spec.path, label)
    require(spec.arcCurvature.isFinite() && spec.arcCurvature in 0f..0.45f) {
        "$label.arcCurvature out of range"
    }
    val shader = spec.shader?.trim()?.takeIf { it.isNotEmpty() }
    if (shader != null) {
        require(CHOREOGRAPHY_SHADER_NAME.matches(shader)) { "$label.shader invalid name: $shader" }
        if (resources != null) {
            val pathKey = "shaders/$shader.agsl"
            require(pathKey in resources) { "$label.shader missing pack resource: $pathKey" }
        }
    }
    return ChoreographyAction(
        mode = mode,
        springName = requireSpring(spec.spring, label),
        path = path,
        arcCurvature = spec.arcCurvature,
        morphCorner = spec.morphCorner,
        morphSurface = spec.morphSurface,
        scaleContentCompensated = spec.scaleContentCompensated,
        shaderName = shader,
    )
}

private fun compileUnmatched(
    spec: UnmatchedMotionContractSpec,
    label: String,
    parameters: Map<String, Float>,
    requireSpring: (String, String) -> String,
): UnmatchedMotionSpec {
    require(spec.translateXDp.isFinite() && spec.translateXDp in -360f..360f) { "$label.translateXDp out of range" }
    require(spec.translateYDp.isFinite() && spec.translateYDp in -420f..420f) { "$label.translateYDp out of range" }
    require(spec.staggerStepDp.isFinite() && spec.staggerStepDp in -120f..120f) { "$label.staggerStepDp out of range" }
    require(spec.scaleEdge.isFinite() && spec.scaleEdge in 0.65f..1.25f) { "$label.scaleEdge out of range" }
    require(spec.alphaEdge.isFinite() && spec.alphaEdge in 0f..1f) { "$label.alphaEdge out of range" }
    require(spec.delayMsPerRank.isFinite() && spec.delayMsPerRank in 0f..120f) { "$label.delayMsPerRank out of range" }
    require(spec.maxDelayMs.isFinite() && spec.maxDelayMs in 0f..320f) { "$label.maxDelayMs out of range" }
    return UnmatchedMotionSpec(
        springName = requireSpring(spec.spring, label),
        translateXDp = spec.translateXDp,
        translateYDp = spec.translateYDp,
        staggerStepDp = spec.staggerStepDp,
        scaleEdge = spec.scaleEdge,
        alphaEdge = spec.alphaEdge,
        delayMsPerRank = spec.delayMsPerRank,
        maxDelayMs = spec.maxDelayMs,
        translateXExpr = compileChoreographyExpr(spec.translateXExpr, parameters, "$label.translateXExpr"),
        translateYExpr = compileChoreographyExpr(spec.translateYExpr, parameters, "$label.translateYExpr"),
        delayMsExpr = compileChoreographyExpr(spec.delayMsExpr, parameters, "$label.delayMsExpr"),
        scaleExpr = compileChoreographyExpr(spec.scaleExpr, parameters, "$label.scaleExpr"),
    )
}

private fun compileChoreographyExpr(
    raw: String?,
    parameters: Map<String, Float>,
    label: String,
): ((ChoreographyEvalContext) -> Float)? {
    val expr = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    require(expr.length <= 512) { "$label expression too long (max 512)" }
    val program = MotionProgram.compile(expr, parameters)
    val workspaceLocal = ThreadLocal.withInitial { MotionWorkspace() }
    return { ctx ->
        val ws = workspaceLocal.get()!!
        ws[MotionInput.Time] = 0f
        ws[MotionInput.Index] = ctx.index.toFloat()
        ws[MotionInput.Count] = ctx.count.toFloat()
        ws[MotionInput.DistRank] = ctx.distRank.toFloat()
        ws[MotionInput.DistNorm] = ctx.distNorm
        ws[MotionInput.Direction] = ctx.direction
        val value = program.evaluate(ws)
        if (value.isFinite()) value else 0f
    }
}

private fun parseMorphMode(raw: String, label: String): MorphMode =
    when (raw.trim().lowercase()) {
        "layoutprojection", "layout_projection" -> MorphMode.LayoutProjection
        "containermorph", "container_morph" -> MorphMode.ContainerMorph
        "textmorph", "text_morph" -> MorphMode.TextMorph
        "crossfade" -> MorphMode.Crossfade
        else -> error("$label unknown morph mode: $raw")
    }

private fun parseChoreographyPath(raw: String, label: String): ChoreographyPath =
    when (raw.trim().lowercase()) {
        "linear" -> ChoreographyPath.Linear
        "arcup", "arc_up" -> ChoreographyPath.ArcUp
        "arcdown", "arc_down" -> ChoreographyPath.ArcDown
        "arcauto", "arc_auto", "arc" -> ChoreographyPath.ArcAuto
        else -> error("$label unknown path: $raw")
    }
