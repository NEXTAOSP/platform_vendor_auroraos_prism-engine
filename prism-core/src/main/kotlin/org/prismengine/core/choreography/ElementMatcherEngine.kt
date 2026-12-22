// SPDX-License-Identifier: Apache-2.0
package org.prismengine.core.choreography

import androidx.compose.ui.geometry.Offset
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/**
 * A resolved `(from -> to)` shared/morphing element pair produced by [ElementMatcherEngine].
 */
data class MatchedMorphPair(
    val from: ElementSnapshot,
    val to: ElementSnapshot,
    val ruleId: String,
    val action: ChoreographyAction,
    val spring: SpringTuning,
)

/**
 * Planned motion for an unmatched exiting or entering element.
 */
data class UnmatchedElementPlan(
    val element: ElementSnapshot,
    val spec: UnmatchedMotionSpec,
    val spring: SpringTuning,
    val distRank: Int,
    val distNorm: Float,
    val delayMs: Float,
    val translateXDp: Float,
    val translateYDp: Float,
    val scaleEdge: Float,
    val alphaEdge: Float,
)

/**
 * Complete deterministic transition plan between two [SceneSnapshot]s.
 */
data class ChoreographyPlan(
    val fromPageId: String,
    val toPageId: String,
    val direction: Int,
    val pairs: List<MatchedMorphPair>,
    val exiting: List<UnmatchedElementPlan>,
    val entering: List<UnmatchedElementPlan>,
) {
    val isEmpty: Boolean get() = pairs.isEmpty() && exiting.isEmpty() && entering.isEmpty()
}

/**
 * Pure, deterministic rule-based element matcher.
 *
 * Evaluates a [ChoreographyRecipe]'s priority-ordered rules against `(from, to)` snapshots,
 * resolves ties by geometric coherence (distance + size ratio), and assigns coordinated
 * exit/enter stagger plans to all remaining unmatched elements.
 */
object ElementMatcherEngine {

    fun plan(
        from: SceneSnapshot,
        to: SceneSnapshot,
        recipe: ChoreographyRecipe,
        direction: Int = 1,
    ): ChoreographyPlan {
        if (!recipe.budget.enabled || (from.elements.isEmpty() && to.elements.isEmpty())) {
            return ChoreographyPlan(from.pageId, to.pageId, direction, emptyList(), emptyList(), emptyList())
        }

        val dirSign = if (direction >= 0) 1f else -1f
        val maxPairs = recipe.budget.maxMorphPairs.coerceIn(0, 32)
        val claimedFrom = HashSet<String>()
        val claimedTo = HashSet<String>()
        val pairs = mutableListOf<MatchedMorphPair>()

        val sortedRules = recipe.rules.sortedByDescending { it.priority }
        val viewportDiag = hypot(
            max(from.viewport.width, to.viewport.width).coerceAtLeast(1f).toDouble(),
            max(from.viewport.height, to.viewport.height).coerceAtLeast(1f).toDouble(),
        ).toFloat().coerceAtLeast(1f)

        for (rule in sortedRules) {
            if (pairs.size >= maxPairs) break
            val fromCandidates = from.elements.filter {
                it.id !in claimedFrom && rule.from.matchesSingle(it, from.triggerId)
            }
            if (fromCandidates.isEmpty()) continue
            val toCandidates = to.elements.filter {
                it.id !in claimedTo && rule.to.matchesSingle(it, to.triggerId)
            }
            if (toCandidates.isEmpty()) continue

            // Score all valid pairs for this rule and greedily pick best non-overlapping matches.
            data class ScoredCandidate(val f: ElementSnapshot, val t: ElementSnapshot, val score: Float)
            val scored = mutableListOf<ScoredCandidate>()
            for (f in fromCandidates) {
                for (t in toCandidates) {
                    if (!rule.relation.matches(f, t)) continue
                    val score = coherenceScore(f, t, viewportDiag)
                    scored += ScoredCandidate(f, t, score)
                }
            }
            scored.sortByDescending { it.score }

            for (cand in scored) {
                if (pairs.size >= maxPairs) break
                if (cand.f.id in claimedFrom || cand.t.id in claimedTo) continue
                claimedFrom += cand.f.id
                claimedTo += cand.t.id
                pairs += MatchedMorphPair(
                    from = cand.f,
                    to = cand.t,
                    ruleId = rule.id,
                    action = rule.action,
                    spring = recipe.spring(rule.action.springName),
                )
            }
        }

        // Compute anchor points for coordinated unmatched exit & enter choreography.
        val exitAnchor = from.triggerCenter
            ?: pairs.firstOrNull()?.from?.center
            ?: from.viewport.center
        val enterAnchor = pairs.firstOrNull()?.to?.center
            ?: Offset(to.viewport.left + to.viewport.width * 0.5f, to.viewport.top)

        val unmatchedFrom = from.elements.filter { it.id !in claimedFrom }
        val exiting = buildExitingPlans(unmatchedFrom, exitAnchor, viewportDiag, recipe, dirSign)

        val unmatchedTo = to.elements.filter { it.id !in claimedTo }
        val entering = buildEnteringPlans(unmatchedTo, enterAnchor, viewportDiag, recipe, dirSign)

        return ChoreographyPlan(
            fromPageId = from.pageId,
            toPageId = to.pageId,
            direction = direction,
            pairs = pairs,
            exiting = exiting,
            entering = entering,
        )
    }

    private fun coherenceScore(from: ElementSnapshot, to: ElementSnapshot, viewportDiag: Float): Float {
        var score = 0f
        if (!from.sharedKey.isNullOrBlank() && from.sharedKey == to.sharedKey) score += 100f
        if (from.isTrigger) score += 30f
        if (from.role == to.role) score += 16f
        if (!from.iconToken.isNullOrBlank() && from.iconToken == to.iconToken) score += 18f
        if (!from.title.isNullOrBlank() && from.title.equals(to.title, ignoreCase = true)) score += 22f

        val dist = hypot(
            (from.center.x - to.center.x).toDouble(),
            (from.center.y - to.center.y).toDouble(),
        ).toFloat()
        val distNorm = (dist / viewportDiag).coerceIn(0f, 1.5f)
        score -= distNorm * 14f

        val areaFrom = (from.width * from.height).coerceAtLeast(1f)
        val areaTo = (to.width * to.height).coerceAtLeast(1f)
        val areaRatio = max(areaFrom / areaTo, areaTo / areaFrom).coerceAtMost(20f)
        score -= (areaRatio - 1f) * 0.5f

        return score
    }

    private fun buildExitingPlans(
        elements: List<ElementSnapshot>,
        anchor: Offset,
        viewportDiag: Float,
        recipe: ChoreographyRecipe,
        dirSign: Float,
    ): List<UnmatchedElementPlan> {
        if (elements.isEmpty()) return emptyList()
        val above = elements.filter { it.center.y <= anchor.y }
            .sortedBy { abs(anchor.y - it.center.y) }
        val below = elements.filter { it.center.y > anchor.y }
            .sortedBy { abs(it.center.y - anchor.y) }

        val out = ArrayList<UnmatchedElementPlan>(elements.size)
        above.forEachIndexed { rank, el ->
            val distNorm = (hypot((el.center.x - anchor.x).toDouble(), (el.center.y - anchor.y).toDouble()).toFloat() / viewportDiag)
                .coerceIn(0f, 1f)
            val ctx = ChoreographyEvalContext(el.index, el.count.coerceAtLeast(1), rank, distNorm, dirSign)
            val spec = recipe.exitAboveTrigger
            out += UnmatchedElementPlan(
                element = el,
                spec = spec,
                spring = recipe.spring(spec.springName),
                distRank = rank,
                distNorm = distNorm,
                delayMs = spec.resolveDelayMs(ctx),
                translateXDp = spec.resolveTranslateXDp(ctx),
                translateYDp = spec.resolveTranslateYDp(ctx),
                scaleEdge = spec.resolveScaleEdge(ctx),
                alphaEdge = spec.alphaEdge,
            )
        }
        below.forEachIndexed { rank, el ->
            val distNorm = (hypot((el.center.x - anchor.x).toDouble(), (el.center.y - anchor.y).toDouble()).toFloat() / viewportDiag)
                .coerceIn(0f, 1f)
            val ctx = ChoreographyEvalContext(el.index, el.count.coerceAtLeast(1), rank, distNorm, dirSign)
            val spec = recipe.exitBelowTrigger
            out += UnmatchedElementPlan(
                element = el,
                spec = spec,
                spring = recipe.spring(spec.springName),
                distRank = rank,
                distNorm = distNorm,
                delayMs = spec.resolveDelayMs(ctx),
                translateXDp = spec.resolveTranslateXDp(ctx),
                translateYDp = spec.resolveTranslateYDp(ctx),
                scaleEdge = spec.resolveScaleEdge(ctx),
                alphaEdge = spec.alphaEdge,
            )
        }
        return out
    }

    private fun buildEnteringPlans(
        elements: List<ElementSnapshot>,
        anchor: Offset,
        viewportDiag: Float,
        recipe: ChoreographyRecipe,
        dirSign: Float,
    ): List<UnmatchedElementPlan> {
        if (elements.isEmpty()) return emptyList()
        val ordered = elements.sortedBy {
            hypot((it.center.x - anchor.x).toDouble(), (it.center.y - anchor.y).toDouble())
        }
        val spec = recipe.enterUnmatched
        val spring = recipe.spring(spec.springName)
        return ordered.mapIndexed { rank, el ->
            val distNorm = (hypot((el.center.x - anchor.x).toDouble(), (el.center.y - anchor.y).toDouble()).toFloat() / viewportDiag)
                .coerceIn(0f, 1f)
            val ctx = ChoreographyEvalContext(el.index, el.count.coerceAtLeast(1), rank, distNorm, dirSign)
            UnmatchedElementPlan(
                element = el,
                spec = spec,
                spring = spring,
                distRank = rank,
                distNorm = distNorm,
                delayMs = spec.resolveDelayMs(ctx),
                translateXDp = spec.resolveTranslateXDp(ctx),
                translateYDp = spec.resolveTranslateYDp(ctx),
                scaleEdge = spec.resolveScaleEdge(ctx),
                alphaEdge = spec.alphaEdge,
            )
        }
    }
}
