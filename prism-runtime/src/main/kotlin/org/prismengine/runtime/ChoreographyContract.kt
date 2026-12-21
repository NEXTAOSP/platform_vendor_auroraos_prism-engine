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

private val CHOREOGRAPHY_ID = Regex("[a-z][a-z0-9_-]{0,47}")
private val CHOREOGRAPHY_SHADER = Regex("[a-z0-9_-]{1,48}")
private val CHOREOGRAPHY_PARAM_NAME = Regex("[a-zA-Z_][a-zA-Z_0-9]*")
private val CHOREOGRAPHY_PRESETS = setOf(
    ChoreographyPresets.ID_FLUID_MORPH,
    ChoreographyPresets.ID_CRISP_PROJECTION,
    ChoreographyPresets.ID_LIQUID_BREATH,
    ChoreographyPresets.ID_OFF,
    "custom",
)

private val choreographyWorkspaces: ThreadLocal<MotionWorkspace> =
    ThreadLocal.withInitial { MotionWorkspace() }

@Serializable
data class ChoreographySpringContract(
    val dampingRatio: Float = 0.86f,
    val responseSec: Float = 0.42f,
) {
    fun compile(name: String): SpringTuning {
        require(dampingRatio.isFinite() && dampingRatio in 0.35f..1.35f) {
            "choreography spring '$name' dampingRatio out of range (0.35..1.35)"
        }
        require(responseSec.isFinite() && responseSec in 0.10f..1.25f) {
            "choreography spring '$name' responseSec out of range (0.10..1.25)"
        }
        return SpringTuning(dampingRatio = dampingRatio, responseSec = responseSec)
    }
}

@Serializable
data class ChoreographyPredicateContract(
    val roles: List<String> = emptyList(),
    val requireTrigger: Boolean = false,
    val requireWithinTrigger: Boolean = false,
    val requireHasSharedKey: Boolean = false,
    val requireHasIcon: Boolean = false,
    val requireHasTitle: Boolean = false,
    val idPrefix: String? = null,
) {
    fun compile(ruleId: String): ChoreographyPredicate {
        require(roles.size <= 16) { "choreography rule '$ruleId' has too many roles" }
        val parsedRoles = roles.map { parseChoreographyRole(it, ruleId) }.toSet()
        idPrefix?.let {
            require(it.length in 1..64) { "choreography rule '$ruleId' idPrefix length invalid" }
        }
        return ChoreographyPredicate(
            roles = parsedRoles,
            requireTrigger = requireTrigger,
            requireWithinTrigger = requireWithinTrigger,
            requireHasSharedKey = requireHasSharedKey,
            requireHasIcon = requireHasIcon,
            requireHasTitle = requireHasTitle,
            idPrefix = idPrefix,
        )
    }
}

@Serializable
data class ChoreographyRelationContract(
    val sameSharedKey: Boolean = false,
    val sameId: Boolean = false,
    val sameIcon: Boolean = false,
    val sameTitle: Boolean = false,
    val sameRole: Boolean = false,
) {
    fun compile(): ChoreographyRelation = ChoreographyRelation(
        sameSharedKey = sameSharedKey,
        sameId = sameId,
        sameIcon = sameIcon,
        sameTitle = sameTitle,
        sameRole = sameRole,
    )
}

@Serializable
data class ChoreographyActionContract(
    val mode: String = "layout_projection",
    val spring: String = "hero",
    val path: String = "arc_auto",
    val arcCurvature: Float = 0.16f,
    val morphCorner: Boolean = true,
    val morphSurface: Boolean = true,
    val scaleContentCompensated: Boolean = true,
    val shader: String? = null,
) {
    fun compile(
        ruleId: String,
        springs: Map<String, SpringTuning>,
        resources: Map<String, ByteArray>,
    ): ChoreographyAction {
        val parsedMode = parseMorphMode(mode, ruleId)
        val parsedPath = parseChoreographyPath(path, ruleId)
        require(spring in springs) {
            "choreography rule '$ruleId' references unknown spring '$spring'"
        }
        require(arcCurvature.isFinite() && arcCurvature in 0f..0.45f) {
            "choreography rule '$ruleId' arcCurvature out of range (0..0.45)"
        }
        shader?.let { s ->
            require(CHOREOGRAPHY_SHADER.matches(s)) {
                "choreography rule '$ruleId' invalid shader name: $s"
            }
            val resourcePath = "shaders/$s.agsl"
            require(resourcePath in resources) {
                "choreography rule '$ruleId' missing referenced shader: $resourcePath"
            }
        }
        return ChoreographyAction(
            mode = parsedMode,
            springName = spring,
            path = parsedPath,
            arcCurvature = arcCurvature,
            morphCorner = morphCorner,
            morphSurface = morphSurface,
            scaleContentCompensated = scaleContentCompensated,
            shaderName = shader,
        )
    }
}

@Serializable
data class ChoreographyRuleContract(
    val id: String,
    val priority: Int = 50,
    val from: ChoreographyPredicateContract = ChoreographyPredicateContract(),
    val to: ChoreographyPredicateContract = ChoreographyPredicateContract(),
    val relation: ChoreographyRelationContract = ChoreographyRelationContract(),
    val action: ChoreographyActionContract = ChoreographyActionContract(),
) {
    fun compile(
        springs: Map<String, SpringTuning>,
        resources: Map<String, ByteArray>,
    ): ChoreographyRule {
        require(CHOREOGRAPHY_ID.matches(id)) { "Invalid choreography rule id: $id" }
        require(priority in 0..1000) { "choreography rule '$id' priority out of range (0..1000)" }
        return ChoreographyRule(
            id = id,
            priority = priority,
            from = from.compile(id),
            to = to.compile(id),
            relation = relation.compile(),
            action = action.compile(id, springs, resources),
        )
    }
}

@Serializable
data class UnmatchedMotionContract(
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
) {
    fun compile(
        label: String,
        springs: Map<String, SpringTuning>,
        parameters: Map<String, Float>,
    ): UnmatchedMotionSpec {
        require(spring in springs) { "choreography.$label references unknown spring '$spring'" }
        require(translateXDp.isFinite() && translateXDp in -360f..360f) {
            "choreography.$label.translateXDp out of range"
        }
        require(translateYDp.isFinite() && translateYDp in -420f..420f) {
            "choreography.$label.translateYDp out of range"
        }
        require(staggerStepDp.isFinite() && staggerStepDp in -80f..80f) {
            "choreography.$label.staggerStepDp out of range"
        }
        require(scaleEdge.isFinite() && scaleEdge in 0.65f..1.25f) {
            "choreography.$label.scaleEdge out of range"
        }
        require(alphaEdge.isFinite() && alphaEdge in 0f..1f) {
            "choreography.$label.alphaEdge out of range"
        }
        require(delayMsPerRank.isFinite() && delayMsPerRank in 0f..80f) {
            "choreography.$label.delayMsPerRank out of range"
        }
        require(maxDelayMs.isFinite() && maxDelayMs in 0f..320f) {
            "choreography.$label.maxDelayMs out of range"
        }

        val txProg = translateXExpr?.let { compileChoreographyExpr(it, parameters) }
        val tyProg = translateYExpr?.let { compileChoreographyExpr(it, parameters) }
        val delayProg = delayMsExpr?.let { compileChoreographyExpr(it, parameters) }
        val scaleProg = scaleExpr?.let { compileChoreographyExpr(it, parameters) }

        return UnmatchedMotionSpec(
            springName = spring,
            translateXDp = translateXDp,
            translateYDp = translateYDp,
            staggerStepDp = staggerStepDp,
            scaleEdge = scaleEdge,
            alphaEdge = alphaEdge,
            delayMsPerRank = delayMsPerRank,
            maxDelayMs = maxDelayMs,
            translateXExpr = txProg,
            translateYExpr = tyProg,
            delayMsExpr = delayProg,
            scaleExpr = scaleProg,
        )
    }
}

@Serializable
data class ChoreographyBudgetContract(
    val enabled: Boolean = true,
    val maxTrackedElements: Int = 20,
    val maxMorphPairs: Int = 10,
    val captureTimeoutMs: Long = 16L,
    val enableAgslTransitionFx: Boolean = true,
    val respectAnimatorDurationScale: Boolean = true,
) {
    fun compile(): ChoreographyBudget {
        require(maxTrackedElements in 4..64) { "choreography.budget.maxTrackedElements out of range (4..64)" }
        require(maxMorphPairs in 0..32) { "choreography.budget.maxMorphPairs out of range (0..32)" }
        require(captureTimeoutMs in 4L..64L) { "choreography.budget.captureTimeoutMs out of range (4..64)" }
        return ChoreographyBudget(
            enabled = enabled,
            maxTrackedElements = maxTrackedElements,
            maxMorphPairs = maxMorphPairs,
            captureTimeoutMs = captureTimeoutMs,
            enableAgslTransitionFx = enableAgslTransitionFx,
            respectAnimatorDurationScale = respectAnimatorDurationScale,
        )
    }
}

/**
 * Declarative, programmable choreography contract compiled from `system/choreography.json`
 * or `apps/<packageName>/choreography.json` inside a `.prism` archive.
 *
 * Authors may start from a built-in [preset] (`fluid_morph`, `crisp_projection`, `liquid_breath`,
 * `off`, or `custom`), override specific [springs] or [budget], append extra matching rules via
 * [appendRules], or replace the entire [rules] pipeline and attach MotionVm expressions to
 * unmatched element exits/entrances.
 */
@Serializable
data class ChoreographyContract(
    val version: Int = 1,
    val preset: String = ChoreographyPresets.ID_FLUID_MORPH,
    val parameters: Map<String, Float> = emptyMap(),
    val budget: ChoreographyBudgetContract? = null,
    val springs: Map<String, ChoreographySpringContract> = emptyMap(),
    val rules: List<ChoreographyRuleContract>? = null,
    val appendRules: List<ChoreographyRuleContract> = emptyList(),
    val enterUnmatched: UnmatchedMotionContract? = null,
    val exitAboveTrigger: UnmatchedMotionContract? = null,
    val exitBelowTrigger: UnmatchedMotionContract? = null,
) {
    fun compile(resources: Map<String, ByteArray> = emptyMap()): ChoreographyRecipe {
        require(version == 1) { "Unsupported choreography contract version: $version" }
        val normalizedPreset = preset.trim().lowercase()
        require(normalizedPreset in CHOREOGRAPHY_PRESETS) {
            "Unknown choreography preset: $preset"
        }
        require(parameters.size <= 32) { "Too many choreography parameters (max 32)" }
        for ((k, v) in parameters) {
            require(CHOREOGRAPHY_PARAM_NAME.matches(k) && MotionInput.entries.none { it.symbol == k }) {
                "Invalid choreography parameter name: $k"
            }
            require(v.isFinite() && v in -100_000f..100_000f) {
                "choreography parameter '$k' out of range"
            }
        }

        val base = ChoreographyPresets.byId(normalizedPreset)
        require(springs.size <= 16) { "Too many choreography springs (max 16)" }
        val compiledSprings = LinkedHashMap(base.springs)
        for ((name, spec) in springs) {
            require(CHOREOGRAPHY_ID.matches(name)) { "Invalid choreography spring name: $name" }
            compiledSprings[name] = spec.compile(name)
        }

        val compiledBudget = budget?.compile() ?: base.budget

        val baseRules = if (rules != null) {
            require(rules.size <= 32) { "Too many choreography rules (max 32)" }
            rules.map { it.compile(compiledSprings, resources) }
        } else {
            base.rules
        }
        require(baseRules.size + appendRules.size <= 32) {
            "Combined choreography rules exceed limit (max 32)"
        }
        val extraRules = appendRules.map { it.compile(compiledSprings, resources) }
        val mergedRules = (baseRules + extraRules)
        require(mergedRules.map { it.id }.distinct().size == mergedRules.size) {
            "Duplicate choreography rule id"
        }

        return ChoreographyRecipe(
            presetId = normalizedPreset,
            budget = compiledBudget,
            springs = compiledSprings,
            rules = mergedRules,
            enterUnmatched = enterUnmatched?.compile("enterUnmatched", compiledSprings, parameters)
                ?: base.enterUnmatched,
            exitAboveTrigger = exitAboveTrigger?.compile("exitAboveTrigger", compiledSprings, parameters)
                ?: base.exitAboveTrigger,
            exitBelowTrigger = exitBelowTrigger?.compile("exitBelowTrigger", compiledSprings, parameters)
                ?: base.exitBelowTrigger,
        )
    }
}

private fun compileChoreographyExpr(
    expression: String,
    parameters: Map<String, Float>,
): (ChoreographyEvalContext) -> Float {
    val program = MotionProgram.compile(expression, parameters)
    return { ctx ->
        val ws = choreographyWorkspaces.get()!!
        ws[MotionInput.Time] = ctx.distNorm
        ws[MotionInput.Index] = ctx.index.toFloat()
        ws[MotionInput.Count] = ctx.count.toFloat()
        ws[MotionInput.DistRank] = ctx.distRank.toFloat()
        ws[MotionInput.DistNorm] = ctx.distNorm
        ws[MotionInput.NavDir] = ctx.direction
        program.evaluate(ws)
    }
}

private fun parseChoreographyRole(raw: String, ruleId: String): ChoreographyRole {
    val key = raw.trim().lowercase().replace("_", "").replace("-", "")
    return when (key) {
        "container", "pagecontainer" -> ChoreographyRole.Container
        "card", "herocard" -> ChoreographyRole.Card
        "row" -> ChoreographyRole.Row
        "tile" -> ChoreographyRole.Tile
        "header", "topbartitle", "headertitle" -> ChoreographyRole.Header
        "title" -> ChoreographyRole.Title
        "subtitle" -> ChoreographyRole.Subtitle
        "icon" -> ChoreographyRole.Icon
        "badge" -> ChoreographyRole.Badge
        "action" -> ChoreographyRole.Action
        "control" -> ChoreographyRole.Control
        "hero" -> ChoreographyRole.Hero
        "overlay", "sheet", "dialog" -> ChoreographyRole.Overlay
        "custom" -> ChoreographyRole.Custom
        else -> error("Unknown choreography role '$raw' in rule '$ruleId'")
    }
}

private fun parseMorphMode(raw: String, ruleId: String): MorphMode {
    return when (raw.trim().lowercase().replace("-", "_")) {
        "layout_projection", "layoutprojection" -> MorphMode.LayoutProjection
        "container_morph", "containermorph" -> MorphMode.ContainerMorph
        "text_morph", "textmorph" -> MorphMode.TextMorph
        "crossfade" -> MorphMode.Crossfade
        else -> error("Unknown choreography morph mode '$raw' in rule '$ruleId'")
    }
}

private fun parseChoreographyPath(raw: String, ruleId: String): ChoreographyPath {
    return when (raw.trim().lowercase().replace("-", "_")) {
        "linear" -> ChoreographyPath.Linear
        "arc_up", "arcup" -> ChoreographyPath.ArcUp
        "arc_down", "arcdown" -> ChoreographyPath.ArcDown
        "arc_auto", "arcauto", "arc" -> ChoreographyPath.ArcAuto
        else -> error("Unknown choreography path '$raw' in rule '$ruleId'")
    }
}
