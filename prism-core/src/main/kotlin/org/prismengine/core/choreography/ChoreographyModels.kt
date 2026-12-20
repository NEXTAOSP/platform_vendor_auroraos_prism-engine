// SPDX-License-Identifier: Apache-2.0
package org.prismengine.core.choreography

import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import kotlin.math.PI

/**
 * Semantic element role used by Prism's automatic layout capture and rule-based matcher.
 */
enum class ChoreographyRole {
    Container,
    Card,
    Row,
    Tile,
    Header,
    Title,
    Subtitle,
    Icon,
    Badge,
    Action,
    Control,
    Hero,
    Overlay,
    Custom,
}

/**
 * Spatial trajectory for matched elements flying between pages or states.
 */
enum class ChoreographyPath {
    Linear,
    ArcUp,
    ArcDown,
    ArcAuto,
}

/**
 * Visual morph strategy applied to a matched `(from -> to)` element pair.
 */
enum class MorphMode {
    LayoutProjection,
    ContainerMorph,
    TextMorph,
    Crossfade,
}

/**
 * Lightweight, immutable geometric & semantic snapshot of one visible element.
 * Captured on-demand right before a transition and on the destination's first layout frame.
 */
@Immutable
data class ElementSnapshot(
    val id: String,
    val pageId: String,
    val role: ChoreographyRole,
    val bounds: Rect,
    val sharedKey: String? = null,
    val cornerRadiusPx: Float = 0f,
    val surfaceColor: Color = Color.Transparent,
    val contentColor: Color = Color.Unspecified,
    val title: String? = null,
    val subtitle: String? = null,
    val iconToken: String? = null,
    val index: Int = 0,
    val count: Int = 1,
    val isTrigger: Boolean = false,
    val parentId: String? = null,
) {
    val width: Float get() = bounds.width.coerceAtLeast(1f)
    val height: Float get() = bounds.height.coerceAtLeast(1f)
    val center: Offset get() = bounds.center
}

/**
 * Immutable capture of a page's visible element layout at a single instant.
 */
@Immutable
data class SceneSnapshot(
    val pageId: String,
    val viewport: Rect,
    val elements: List<ElementSnapshot>,
    val triggerId: String? = null,
    val triggerCenter: Offset? = null,
    val capturedAtMs: Long = 0L,
) {
    fun elementById(id: String): ElementSnapshot? = elements.firstOrNull { it.id == id }
}

/**
 * Folme / Spring physics tuning expressed in designer-friendly `(dampingRatio, responseSec)` units.
 * Converted analytically via `omega = 2*pi / responseSec`, `stiffness = omega^2`.
 */
@Immutable
data class SpringTuning(
    val dampingRatio: Float = 0.86f,
    val responseSec: Float = 0.42f,
) {
    val safeDamping: Float get() = dampingRatio.coerceIn(0.35f, 1.35f)
    val safeResponse: Float get() = responseSec.coerceIn(0.10f, 1.25f)

    val omega: Float get() = (2.0 * PI / safeResponse.toDouble()).toFloat()
    val stiffness: Float get() = omega * omega
    val dampingCoeff: Float get() = 2f * safeDamping * omega

    fun <T> toSpringSpec(visibilityThreshold: T? = null): SpringSpec<T> =
        spring(
            dampingRatio = safeDamping,
            stiffness = stiffness,
            visibilityThreshold = visibilityThreshold,
        )
}

/**
 * Declarative matching predicate evaluated against source or destination [ElementSnapshot]s.
 */
@Immutable
data class ChoreographyPredicate(
    val roles: Set<ChoreographyRole> = emptySet(),
    val requireTrigger: Boolean = false,
    val requireWithinTrigger: Boolean = false,
    val requireHasSharedKey: Boolean = false,
    val requireHasIcon: Boolean = false,
    val requireHasTitle: Boolean = false,
    val idPrefix: String? = null,
) {
    fun matchesSingle(element: ElementSnapshot, triggerId: String?): Boolean {
        if (roles.isNotEmpty() && element.role !in roles) return false
        if (requireTrigger && !element.isTrigger && element.id != triggerId) return false
        if (requireWithinTrigger) {
            val within = element.isTrigger ||
                element.id == triggerId ||
                (triggerId != null && element.parentId == triggerId)
            if (!within) return false
        }
        if (requireHasSharedKey && element.sharedKey.isNullOrBlank()) return false
        if (requireHasIcon && element.iconToken.isNullOrBlank()) return false
        if (requireHasTitle && element.title.isNullOrBlank()) return false
        if (!idPrefix.isNullOrBlank() && !element.id.startsWith(idPrefix)) return false
        return true
    }
}

/**
 * Cross-element relational constraints linking a source element to a candidate destination element.
 */
@Immutable
data class ChoreographyRelation(
    val sameSharedKey: Boolean = false,
    val sameId: Boolean = false,
    val sameIcon: Boolean = false,
    val sameTitle: Boolean = false,
    val sameRole: Boolean = false,
) {
    fun matches(from: ElementSnapshot, to: ElementSnapshot): Boolean {
        if (sameSharedKey) {
            val fk = from.sharedKey?.trim().orEmpty()
            val tk = to.sharedKey?.trim().orEmpty()
            if (fk.isEmpty() || fk != tk) return false
        }
        if (sameId && from.id != to.id) return false
        if (sameIcon) {
            val fi = from.iconToken?.trim().orEmpty()
            val ti = to.iconToken?.trim().orEmpty()
            if (fi.isEmpty() || fi != ti) return false
        }
        if (sameTitle) {
            val ft = from.title?.trim().orEmpty()
            val tt = to.title?.trim().orEmpty()
            if (ft.isEmpty() || !ft.equals(tt, ignoreCase = true)) return false
        }
        if (sameRole && from.role != to.role) return false
        return true
    }
}

/**
 * Action specification executed on a matched `(from -> to)` pair.
 */
@Immutable
data class ChoreographyAction(
    val mode: MorphMode = MorphMode.LayoutProjection,
    val springName: String = "hero",
    val path: ChoreographyPath = ChoreographyPath.ArcAuto,
    val arcCurvature: Float = 0.16f,
    val morphCorner: Boolean = true,
    val morphSurface: Boolean = true,
    val scaleContentCompensated: Boolean = true,
    val shaderName: String? = null,
)

/**
 * Priority-ordered matching rule inside a [ChoreographyRecipe].
 */
@Immutable
data class ChoreographyRule(
    val id: String,
    val priority: Int,
    val from: ChoreographyPredicate = ChoreographyPredicate(),
    val to: ChoreographyPredicate = ChoreographyPredicate(),
    val relation: ChoreographyRelation = ChoreographyRelation(),
    val action: ChoreographyAction = ChoreographyAction(),
)

/**
 * Runtime evaluation context passed to optional programmable MotionVm expressions.
 */
data class ChoreographyEvalContext(
    val index: Int,
    val count: Int,
    val distRank: Int,
    val distNorm: Float,
    val direction: Float,
)

/**
 * Motion behavior for unmatched elements (entering cascade or exiting above/below trigger).
 * Optional expression lambdas allow `prism-runtime` to plug compiled `MotionVm` programs
 * without adding runtime dependencies to `prism-core`.
 */
@Immutable
data class UnmatchedMotionSpec(
    val springName: String = "cascade",
    val translateXDp: Float = 0f,
    val translateYDp: Float = 28f,
    val staggerStepDp: Float = 10f,
    val scaleEdge: Float = 0.96f,
    val alphaEdge: Float = 0f,
    val delayMsPerRank: Float = 16f,
    val maxDelayMs: Float = 96f,
    val translateXExpr: ((ChoreographyEvalContext) -> Float)? = null,
    val translateYExpr: ((ChoreographyEvalContext) -> Float)? = null,
    val delayMsExpr: ((ChoreographyEvalContext) -> Float)? = null,
    val scaleExpr: ((ChoreographyEvalContext) -> Float)? = null,
) {
    fun resolveTranslateXDp(ctx: ChoreographyEvalContext): Float =
        (translateXExpr?.invoke(ctx) ?: (translateXDp * ctx.direction)).coerceIn(-360f, 360f)

    fun resolveTranslateYDp(ctx: ChoreographyEvalContext): Float =
        (translateYExpr?.invoke(ctx) ?: (translateYDp + ctx.distRank * staggerStepDp)).coerceIn(-420f, 420f)

    fun resolveDelayMs(ctx: ChoreographyEvalContext): Float =
        (delayMsExpr?.invoke(ctx) ?: (ctx.distRank * delayMsPerRank)).coerceIn(0f, maxDelayMs.coerceIn(0f, 320f))

    fun resolveScaleEdge(ctx: ChoreographyEvalContext): Float =
        (scaleExpr?.invoke(ctx) ?: scaleEdge).coerceIn(0.65f, 1.25f)
}

/**
 * Performance & safety guardrails enforced by [PrismChoreographerState].
 */
@Immutable
data class ChoreographyBudget(
    val enabled: Boolean = true,
    val maxTrackedElements: Int = 20,
    val maxMorphPairs: Int = 10,
    val captureTimeoutMs: Long = 16L,
    val enableAgslTransitionFx: Boolean = true,
    val respectAnimatorDurationScale: Boolean = true,
)

/**
 * Complete, data-driven transition choreography contract consumed by [PrismChoreographerState].
 * Authored via `.prism` packs (`system/choreography.json` or `apps/<pkg>/choreography.json`)
 * or selected from [ChoreographyPresets].
 */
@Immutable
data class ChoreographyRecipe(
    val presetId: String = "fluid_morph",
    val budget: ChoreographyBudget = ChoreographyBudget(),
    val springs: Map<String, SpringTuning> = defaultSprings(),
    val rules: List<ChoreographyRule> = defaultRules(),
    val enterUnmatched: UnmatchedMotionSpec = UnmatchedMotionSpec(
        springName = "cascade",
        translateXDp = 26f,
        translateYDp = 20f,
        staggerStepDp = 8f,
        scaleEdge = 0.96f,
        alphaEdge = 0f,
        delayMsPerRank = 16f,
        maxDelayMs = 96f,
    ),
    val exitAboveTrigger: UnmatchedMotionSpec = UnmatchedMotionSpec(
        springName = "dismiss",
        translateXDp = -18f,
        translateYDp = -28f,
        staggerStepDp = -8f,
        scaleEdge = 0.97f,
        alphaEdge = 0f,
        delayMsPerRank = 10f,
        maxDelayMs = 60f,
    ),
    val exitBelowTrigger: UnmatchedMotionSpec = UnmatchedMotionSpec(
        springName = "dismiss",
        translateXDp = -18f,
        translateYDp = 32f,
        staggerStepDp = 10f,
        scaleEdge = 0.97f,
        alphaEdge = 0f,
        delayMsPerRank = 10f,
        maxDelayMs = 60f,
    ),
) {
    fun spring(name: String): SpringTuning =
        springs[name] ?: springs["hero"] ?: SpringTuning()

    companion object {
        fun defaultSprings(): Map<String, SpringTuning> = mapOf(
            "hero" to SpringTuning(dampingRatio = 0.86f, responseSec = 0.42f),
            "title" to SpringTuning(dampingRatio = 0.90f, responseSec = 0.36f),
            "cascade" to SpringTuning(dampingRatio = 0.84f, responseSec = 0.44f),
            "dismiss" to SpringTuning(dampingRatio = 0.92f, responseSec = 0.30f),
        )

        fun defaultRules(): List<ChoreographyRule> = listOf(
            // 1. Explicit sharedKey continuity always takes top priority.
            ChoreographyRule(
                id = "explicit_shared_key",
                priority = 100,
                from = ChoreographyPredicate(requireHasSharedKey = true),
                to = ChoreographyPredicate(requireHasSharedKey = true),
                relation = ChoreographyRelation(sameSharedKey = true),
                action = ChoreographyAction(
                    mode = MorphMode.LayoutProjection,
                    springName = "hero",
                    path = ChoreographyPath.ArcAuto,
                    arcCurvature = 0.16f,
                    morphCorner = true,
                    morphSurface = true,
                    scaleContentCompensated = true,
                ),
            ),
            // 2. Clicked trigger card/row/tile morphs seamlessly into the target page's hero/container.
            ChoreographyRule(
                id = "trigger_to_hero",
                priority = 90,
                from = ChoreographyPredicate(
                    roles = setOf(
                        ChoreographyRole.Card,
                        ChoreographyRole.Row,
                        ChoreographyRole.Tile,
                        ChoreographyRole.Action,
                        ChoreographyRole.Hero,
                    ),
                    requireTrigger = true,
                ),
                to = ChoreographyPredicate(
                    roles = setOf(
                        ChoreographyRole.Hero,
                        ChoreographyRole.Container,
                        ChoreographyRole.Card,
                        ChoreographyRole.Overlay,
                    ),
                ),
                action = ChoreographyAction(
                    mode = MorphMode.ContainerMorph,
                    springName = "hero",
                    path = ChoreographyPath.ArcAuto,
                    arcCurvature = 0.18f,
                    morphCorner = true,
                    morphSurface = true,
                    scaleContentCompensated = true,
                ),
            ),
            // 3. Title inside the clicked element flies to the destination header/title.
            ChoreographyRule(
                id = "trigger_title_to_header",
                priority = 85,
                from = ChoreographyPredicate(
                    roles = setOf(ChoreographyRole.Title, ChoreographyRole.Header),
                    requireWithinTrigger = true,
                    requireHasTitle = true,
                ),
                to = ChoreographyPredicate(
                    roles = setOf(ChoreographyRole.Header, ChoreographyRole.Title),
                    requireHasTitle = true,
                ),
                relation = ChoreographyRelation(sameTitle = true),
                action = ChoreographyAction(
                    mode = MorphMode.TextMorph,
                    springName = "title",
                    path = ChoreographyPath.Linear,
                    arcCurvature = 0f,
                    morphCorner = false,
                    morphSurface = false,
                    scaleContentCompensated = true,
                ),
            ),
            // 4. Persistent section header morphs smoothly across sibling pages.
            ChoreographyRule(
                id = "header_continuity",
                priority = 80,
                from = ChoreographyPredicate(roles = setOf(ChoreographyRole.Header)),
                to = ChoreographyPredicate(roles = setOf(ChoreographyRole.Header)),
                relation = ChoreographyRelation(sameRole = true),
                action = ChoreographyAction(
                    mode = MorphMode.TextMorph,
                    springName = "title",
                    path = ChoreographyPath.Linear,
                    arcCurvature = 0f,
                    morphCorner = false,
                    morphSurface = false,
                    scaleContentCompensated = true,
                ),
            ),
            // 5. Same semantic icon token across pages flies with arc continuity.
            ChoreographyRule(
                id = "same_icon_continuity",
                priority = 75,
                from = ChoreographyPredicate(requireHasIcon = true),
                to = ChoreographyPredicate(requireHasIcon = true),
                relation = ChoreographyRelation(sameIcon = true),
                action = ChoreographyAction(
                    mode = MorphMode.LayoutProjection,
                    springName = "hero",
                    path = ChoreographyPath.ArcAuto,
                    arcCurvature = 0.14f,
                    morphCorner = true,
                    morphSurface = true,
                    scaleContentCompensated = true,
                ),
            ),
            // 6. Hero card -> Hero card continuity across top-level tabs.
            ChoreographyRule(
                id = "hero_to_hero",
                priority = 70,
                from = ChoreographyPredicate(roles = setOf(ChoreographyRole.Hero, ChoreographyRole.Custom)),
                to = ChoreographyPredicate(roles = setOf(ChoreographyRole.Hero, ChoreographyRole.Custom)),
                action = ChoreographyAction(
                    mode = MorphMode.ContainerMorph,
                    springName = "hero",
                    path = ChoreographyPath.ArcAuto,
                    arcCurvature = 0.12f,
                    morphCorner = true,
                    morphSurface = true,
                    scaleContentCompensated = true,
                ),
            ),
        )
    }
}

/**
 * Built-in presets ready for immediate use in PrismHost apps and `.prism` packs.
 */
object ChoreographyPresets {
    const val ID_FLUID_MORPH = "fluid_morph"
    const val ID_CRISP_PROJECTION = "crisp_projection"
    const val ID_LIQUID_BREATH = "liquid_breath"
    const val ID_OFF = "off"

    /** Balanced non-linear morph with gentle arc motion and inverse-scale content protection. */
    val FluidMorph: ChoreographyRecipe = ChoreographyRecipe(
        presetId = ID_FLUID_MORPH,
    )

    /** Snappy, low-overshoot layout projection tuned for high-speed productivity navigation. */
    val CrispProjection: ChoreographyRecipe = ChoreographyRecipe(
        presetId = ID_CRISP_PROJECTION,
        springs = mapOf(
            "hero" to SpringTuning(dampingRatio = 0.94f, responseSec = 0.30f),
            "title" to SpringTuning(dampingRatio = 0.96f, responseSec = 0.26f),
            "cascade" to SpringTuning(dampingRatio = 0.93f, responseSec = 0.32f),
            "dismiss" to SpringTuning(dampingRatio = 0.98f, responseSec = 0.22f),
        ),
        enterUnmatched = UnmatchedMotionSpec(
            springName = "cascade",
            translateXDp = 18f,
            translateYDp = 12f,
            staggerStepDp = 5f,
            scaleEdge = 0.98f,
            alphaEdge = 0f,
            delayMsPerRank = 10f,
            maxDelayMs = 60f,
        ),
        exitAboveTrigger = UnmatchedMotionSpec(
            springName = "dismiss",
            translateXDp = -14f,
            translateYDp = -18f,
            staggerStepDp = -5f,
            scaleEdge = 0.98f,
            alphaEdge = 0f,
            delayMsPerRank = 6f,
            maxDelayMs = 36f,
        ),
        exitBelowTrigger = UnmatchedMotionSpec(
            springName = "dismiss",
            translateXDp = -14f,
            translateYDp = 20f,
            staggerStepDp = 6f,
            scaleEdge = 0.98f,
            alphaEdge = 0f,
            delayMsPerRank = 6f,
            maxDelayMs = 36f,
        ),
    )

    /** Expressive under-damped liquid glass choreography with wider stagger and subtle bounce. */
    val LiquidBreath: ChoreographyRecipe = ChoreographyRecipe(
        presetId = ID_LIQUID_BREATH,
        springs = mapOf(
            "hero" to SpringTuning(dampingRatio = 0.78f, responseSec = 0.48f),
            "title" to SpringTuning(dampingRatio = 0.84f, responseSec = 0.40f),
            "cascade" to SpringTuning(dampingRatio = 0.76f, responseSec = 0.50f),
            "dismiss" to SpringTuning(dampingRatio = 0.88f, responseSec = 0.34f),
        ),
        enterUnmatched = UnmatchedMotionSpec(
            springName = "cascade",
            translateXDp = 32f,
            translateYDp = 28f,
            staggerStepDp = 12f,
            scaleEdge = 0.94f,
            alphaEdge = 0f,
            delayMsPerRank = 20f,
            maxDelayMs = 120f,
        ),
        exitAboveTrigger = UnmatchedMotionSpec(
            springName = "dismiss",
            translateXDp = -22f,
            translateYDp = -36f,
            staggerStepDp = -10f,
            scaleEdge = 0.95f,
            alphaEdge = 0f,
            delayMsPerRank = 12f,
            maxDelayMs = 72f,
        ),
        exitBelowTrigger = UnmatchedMotionSpec(
            springName = "dismiss",
            translateXDp = -22f,
            translateYDp = 40f,
            staggerStepDp = 12f,
            scaleEdge = 0.95f,
            alphaEdge = 0f,
            delayMsPerRank = 12f,
            maxDelayMs = 72f,
        ),
    )

    /** Completely disables element choreography with zero frame work. */
    val Off: ChoreographyRecipe = ChoreographyRecipe(
        presetId = ID_OFF,
        budget = ChoreographyBudget(enabled = false),
        rules = emptyList(),
    )

    fun byId(id: String): ChoreographyRecipe = when (id.trim().lowercase()) {
        ID_CRISP_PROJECTION -> CrispProjection
        ID_LIQUID_BREATH -> LiquidBreath
        ID_OFF -> Off
        else -> FluidMorph
    }
}
