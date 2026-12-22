// SPDX-License-Identifier: Apache-2.0
package org.prismengine.runtime

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prismengine.core.choreography.ActivityAnchorPayload
import org.prismengine.core.choreography.BridgePhase
import org.prismengine.core.choreography.BridgeProjectionSession
import org.prismengine.core.choreography.ChoreographyEvalContext
import org.prismengine.core.choreography.ChoreographyLabConfig
import org.prismengine.core.choreography.ChoreographyPath
import org.prismengine.core.choreography.ChoreographyPresets
import org.prismengine.core.choreography.ChoreographyRole
import org.prismengine.core.choreography.ElementMatcherEngine
import org.prismengine.core.choreography.ElementSnapshot
import org.prismengine.core.choreography.LayoutProjectionMath
import org.prismengine.core.choreography.MorphMode
import org.prismengine.core.choreography.PrismChoreographyLab
import org.prismengine.core.choreography.SceneSnapshot
import org.prismengine.core.choreography.SpringSolver
import org.prismengine.core.choreography.SpringState
import org.prismengine.core.choreography.SpringTuning
import org.prismengine.core.choreography.UnmatchedPartitionPlanner

class ChoreographyEngineTest {

    @Test
    fun springSolverConvergesAcrossAllDampingRegimesAndPreservesInterruptionVelocity() {
        val regimes = listOf(
            SpringTuning(dampingRatio = 0.72f, responseSec = 0.42f), // under-damped
            SpringTuning(dampingRatio = 1.00f, responseSec = 0.36f), // critically damped
            SpringTuning(dampingRatio = 1.25f, responseSec = 0.34f), // over-damped
        )
        for (tuning in regimes) {
            val state = SpringState(0f, 0f)
            var settled = false
            repeat(240) {
                if (SpringSolver.step(state, 400f, tuning, 1f / 120f)) {
                    settled = true
                }
            }
            assertTrue("Spring $tuning failed to settle", settled)
            assertEquals(400f, state.value, 0.5f)
            assertEquals(0f, state.velocity, 0.1f)
        }

        // Mid-flight interruption: reverse target while carrying positive momentum.
        val moving = SpringState(0f, 0f)
        val tuning = SpringTuning(dampingRatio = 0.86f, responseSec = 0.40f)
        repeat(10) { SpringSolver.step(moving, 500f, tuning, 1f / 120f) }
        val midPos = moving.value
        val midVel = moving.velocity
        assertTrue(midPos > 20f && midVel > 100f)

        // Immediately redirect back to 0 without resetting velocity: first step must continue
        // smoothly from midPos (no jump) and eventually settle at 0.
        SpringSolver.step(moving, 0f, tuning, 1f / 120f)
        assertTrue(moving.value > midPos * 0.8f)
        var settledBack = false
        repeat(300) {
            if (SpringSolver.step(moving, 0f, tuning, 1f / 120f)) settledBack = true
        }
        assertTrue(settledBack)
        assertEquals(0f, moving.value, 0.5f)
    }

    @Test
    fun layoutProjectionCompensatesChildScaleAndArcVanishesAtEndpoints() {
        val current = Rect(40f, 80f, 240f, 180f) // 200x100
        val target = Rect(0f, 0f, 400f, 800f)    // 400x800
        val proj = LayoutProjectionMath.project(
            current = current,
            target = target,
            cornerRadiusPx = 24f,
            alpha = 0.9f,
            progress = 0.5f,
            compensateChildren = true,
        )
        assertEquals(0.5f, proj.scaleX, 0.001f)
        assertEquals(0.125f, proj.scaleY, 0.001f)
        assertEquals(1f, proj.scaleX * proj.inverseScaleX, 0.01f)
        assertEquals(1f, proj.scaleY * proj.inverseScaleY, 0.01f)

        val start = Offset(100f, 100f)
        val end = Offset(500f, 700f)
        assertEquals(Offset.Zero, LayoutProjectionMath.arcOffset(start, end, 0f, ChoreographyPath.ArcAuto, 0.2f))
        assertEquals(Offset.Zero, LayoutProjectionMath.arcOffset(start, end, 1f, ChoreographyPath.ArcAuto, 0.2f))
        val midArc = LayoutProjectionMath.arcOffset(start, end, 0.5f, ChoreographyPath.ArcAuto, 0.2f)
        assertTrue(midArc.getDistance() > 50f)
    }

    @Test
    fun matcherPrioritizesSharedKeyAndTriggerAndPartitionsUnmatchedAroundTrigger() {
        val viewport = Rect(0f, 0f, 1080f, 2400f)
        val from = SceneSnapshot(
            pageId = "home",
            viewport = viewport,
            triggerId = "home/row_net",
            triggerCenter = Offset(540f, 600f),
            elements = listOf(
                ElementSnapshot("home/header", "home", ChoreographyRole.Header, Rect(32f, 100f, 400f, 180f), title = "主页"),
                ElementSnapshot("home/top_row", "home", ChoreographyRole.Row, Rect(32f, 240f, 1048f, 360f), index = 0, count = 4),
                ElementSnapshot("home/row_net", "home", ChoreographyRole.Row, Rect(32f, 540f, 1048f, 660f), isTrigger = true, index = 1, count = 4),
                ElementSnapshot("home/shared_pill", "home", ChoreographyRole.Badge, Rect(800f, 560f, 960f, 640f), sharedKey = "status_pill", index = 2, count = 4),
                ElementSnapshot("home/bottom_row", "home", ChoreographyRole.Row, Rect(32f, 900f, 1048f, 1020f), index = 3, count = 4),
            ),
        )
        val to = SceneSnapshot(
            pageId = "detail",
            viewport = viewport,
            elements = listOf(
                ElementSnapshot("detail/header", "detail", ChoreographyRole.Header, Rect(32f, 100f, 500f, 180f), title = "网络详情"),
                ElementSnapshot("detail/hero", "detail", ChoreographyRole.Hero, Rect(32f, 220f, 1048f, 560f), index = 0, count = 3),
                ElementSnapshot("detail/pill", "detail", ChoreographyRole.Badge, Rect(80f, 260f, 260f, 320f), sharedKey = "status_pill", index = 1, count = 3),
                ElementSnapshot("detail/extra", "detail", ChoreographyRole.Row, Rect(32f, 620f, 1048f, 760f), index = 2, count = 3),
            ),
        )

        val plan = ElementMatcherEngine.plan(from, to, ChoreographyPresets.FluidMorph, direction = 1)
        assertEquals(3, plan.pairs.size)
        assertEquals("explicit_shared_key", plan.pairs[0].ruleId)
        assertEquals("home/shared_pill", plan.pairs[0].from.id)
        assertEquals("detail/pill", plan.pairs[0].to.id)

        assertEquals("trigger_to_hero", plan.pairs[1].ruleId)
        assertEquals("home/row_net", plan.pairs[1].from.id)
        assertEquals("detail/hero", plan.pairs[1].to.id)

        assertEquals("header_continuity", plan.pairs[2].ruleId)

        // Remaining unmatched source rows split above vs below trigger center (y=600).
        val aboveExit = plan.exiting.first { it.element.id == "home/top_row" }
        val belowExit = plan.exiting.first { it.element.id == "home/bottom_row" }
        assertTrue(aboveExit.translateYDp < 0f)
        assertTrue(belowExit.translateYDp > 0f)

        assertEquals(1, plan.entering.size)
        assertEquals("detail/extra", plan.entering[0].element.id)
    }

    @Test
    fun contractCompilesMotionVmExpressionsAndValidatesShaders() {
        val raw = """
            {
              "version": 1,
              "preset": "crisp_projection",
              "parameters": { "stepY": 14.0, "baseDelay": 12.0 },
              "springs": {
                "custom_fly": { "dampingRatio": 0.80, "responseSec": 0.38 }
              },
              "appendRules": [
                {
                  "id": "card_sweep",
                  "priority": 95,
                  "from": { "roles": ["card"], "requireTrigger": true },
                  "to": { "roles": ["hero"] },
                  "action": {
                    "mode": "container_morph",
                    "spring": "custom_fly",
                    "path": "arc_up",
                    "arcCurvature": 0.22,
                    "shader": "morph_sweep"
                  }
                }
              ],
              "enterUnmatched": {
                "spring": "cascade",
                "translateYExpr": "24 + distRank * stepY",
                "delayMsExpr": "clamp(distNorm * 80 + baseDelay, 0, 120)",
                "translateXExpr": "20 * navDir"
              }
            }
        """.trimIndent()

        val element = PackJson.parseToJsonElement(raw)
        val contract = PackJson.decodeStrict<ChoreographyContract>(element)
        val resources = mapOf("shaders/morph_sweep.agsl" to "half4 main(float2 c){return half4(1);}".toByteArray())
        val recipe = contract.compile(resources)

        assertEquals(ChoreographyPresets.ID_CRISP_PROJECTION, recipe.presetId)
        val customRule = recipe.rules.first { it.id == "card_sweep" }
        assertEquals(MorphMode.ContainerMorph, customRule.action.mode)
        assertEquals(ChoreographyPath.ArcUp, customRule.action.path)
        assertEquals("morph_sweep", customRule.action.shaderName)

        val ctx = ChoreographyEvalContext(index = 2, count = 5, distRank = 3, distNorm = 0.5f, direction = -1f)
        assertEquals(24f + 3f * 14f, recipe.enterUnmatched.resolveTranslateYDp(ctx), 0.01f)
        assertEquals(52f, recipe.enterUnmatched.resolveDelayMs(ctx), 0.01f)
        assertEquals(-20f, recipe.enterUnmatched.resolveTranslateXDp(ctx), 0.01f)

        // Missing referenced shader must be rejected at pack compile time.
        var threwMissingShader = false
        try {
            contract.compile(emptyMap())
        } catch (_: IllegalArgumentException) {
            threwMissingShader = true
        }
        assertTrue(threwMissingShader)
        assertFalse(recipe.rules.isEmpty())
    }

    @Test
    fun choreographyLabOverridesHotSwitchPresetSpringsArcDelayAndSlowMotion() {
        PrismChoreographyLab.reset()
        try {
            val base = ChoreographyPresets.FluidMorph
            // Disabled lab config leaves recipe untouched.
            assertEquals(base, PrismChoreographyLab.resolveRecipe(base))

            // Hot-switch preset + tune stiffness, dampingRatio, arcIntensity, baseDelayMs, slowMo, wireframes.
            PrismChoreographyLab.setPreset(ChoreographyPresets.ID_LIQUID_BREATH)
            PrismChoreographyLab.setSpring(stiffness = 600f, dampingRatio = 0.75f)
            PrismChoreographyLab.setArcIntensity(0.32f)
            PrismChoreographyLab.setBaseDelayMs(24f)
            PrismChoreographyLab.setSlowMotionScale(3.5f)
            PrismChoreographyLab.setShowAnchorWireframes(true)

            val tuned = PrismChoreographyLab.resolveRecipe(base)
            assertEquals(ChoreographyPresets.ID_LIQUID_BREATH, tuned.presetId)
            assertEquals(600f, tuned.spring("hero").stiffness, 2.0f)
            assertEquals(0.75f, tuned.spring("hero").dampingRatio, 0.001f)
            assertTrue(tuned.rules.all { it.action.arcCurvature in 0.31f..0.33f })

            val ctx = ChoreographyEvalContext(index = 1, count = 4, distRank = 2, distNorm = 0.4f, direction = 1f)
            assertEquals(48f, tuned.enterUnmatched.resolveDelayMs(ctx), 0.1f)
            assertEquals(3.5f, PrismChoreographyLab.currentConfig().effectiveSlowMotionScale, 0.001f)
            assertEquals(3.5f, PrismChoreographyLab.currentConfig().effectiveDurationScale(1f), 0.001f)
            assertTrue(PrismChoreographyLab.currentConfig().effectiveShowWireframes)

            // Setting preset to "off" disables budget immediately.
            PrismChoreographyLab.setPreset(ChoreographyPresets.ID_OFF)
            assertFalse(PrismChoreographyLab.resolveRecipe(base).budget.enabled)

            // Zero arc collapses paths to Linear.
            val linearOnly = ChoreographyLabConfig(enabled = true, arcIntensity = 0f).applyTo(base)
            assertTrue(linearOnly.rules.all { it.action.path == ChoreographyPath.Linear })
        } finally {
            PrismChoreographyLab.reset()
        }
    }

    @Test
    fun bridgeUnmatchedPartitionRespectsMotionVmDistRankDistNormNavDir() {
        val raw = """
            {
              "version": 1,
              "preset": "fluid_morph",
              "parameters": { "step": 15.0 },
              "enterUnmatched": {
                "spring": "cascade",
                "translateXExpr": "24 * navDir",
                "translateYExpr": "18 + distRank * step",
                "delayMsExpr": "clamp(distNorm * 100, 0, 120)"
              }
            }
        """.trimIndent()
        val recipe = PackJson.decodeStrict<ChoreographyContract>(PackJson.parseToJsonElement(raw)).compile()
        val viewport = Rect(0f, 0f, 1080f, 2400f)
        val anchor = Rect(40f, 800f, 1040f, 1000f) // center.y = 900
        val unmatched = listOf(
            ElementSnapshot("above_far", "dest", ChoreographyRole.Row, Rect(40f, 200f, 1040f, 320f), index = 0, count = 4),
            ElementSnapshot("above_near", "dest", ChoreographyRole.Row, Rect(40f, 600f, 1040f, 720f), index = 1, count = 4),
            ElementSnapshot("below_near", "dest", ChoreographyRole.Row, Rect(40f, 1100f, 1040f, 1220f), index = 2, count = 4),
            ElementSnapshot("below_far", "dest", ChoreographyRole.Row, Rect(40f, 1700f, 1040f, 1820f), index = 3, count = 4),
        )

        val plansForward = UnmatchedPartitionPlanner.plan(anchor, viewport, unmatched, recipe, direction = 1, isExiting = false)
        assertEquals(4, plansForward.size)
        val aboveNear = plansForward.first { it.element.id == "above_near" }
        val aboveFar = plansForward.first { it.element.id == "above_far" }
        val belowNear = plansForward.first { it.element.id == "below_near" }
        val belowFar = plansForward.first { it.element.id == "below_far" }

        assertEquals(0, aboveNear.distRank)
        assertEquals(1, aboveFar.distRank)
        assertEquals(0, belowNear.distRank)
        assertEquals(1, belowFar.distRank)
        assertTrue(aboveFar.distNorm > aboveNear.distNorm)
        assertTrue(belowFar.distNorm > belowNear.distNorm)
        assertTrue(belowFar.delayMs > belowNear.delayMs)
        assertEquals(24f, belowNear.translateXDp, 0.01f)
        assertEquals(18f + 15f, belowFar.translateYDp, 0.01f)

        // Reverse navDir flips horizontal direction cleanly.
        val plansBack = UnmatchedPartitionPlanner.plan(anchor, viewport, unmatched, recipe, direction = -1, isExiting = false)
        assertEquals(-24f, plansBack.first { it.element.id == "below_near" }.translateXDp, 0.01f)
    }

    @Test
    fun bridgeProjectionAndPredictiveBackVelocityInheritanceOnCancelAndCommit() {
        val viewport = Rect(0f, 0f, 1080f, 2400f)
        val sourceRect = Rect(48f, 640f, 520f, 880f)
        val targetRect = Rect(0f, 120f, 1080f, 1600f)
        val payload = ActivityAnchorPayload(
            sharedKey = "domain_appearance",
            sourceBoundsOnScreen = sourceRect,
            cornerRadiusPx = 48f,
            navigationDirection = 1,
        )

        // 1. Slow-motion comparison: 4x slow-mo advances less far in 6 frames than 1x real-time.
        val fastSession = BridgeProjectionSession(payload, targetRect, 0f, viewport, ChoreographyPresets.FluidMorph, emptyList(), density = 3f)
        val slowSession = BridgeProjectionSession(payload, targetRect, 0f, viewport, ChoreographyPresets.FluidMorph, emptyList(), density = 3f)
        repeat(6) {
            fastSession.step(1f / 120f, slowMotionScale = 1f)
            slowSession.step(1f / 120f, slowMotionScale = 4f)
        }
        assertTrue(fastSession.progress.value > slowSession.progress.value)
        val midProj = fastSession.currentProjection()
        assertEquals(1f, midProj.scaleX * midProj.inverseScaleX, 0.02f)
        assertEquals(1f, midProj.scaleY * midProj.inverseScaleY, 0.02f)

        // 2. Predictive Back mid-flight interruption -> cancel inherits velocity & settles cleanly.
        val t0 = 1_000_000_000L
        fastSession.onPredictiveBackStarted(touchX = 40f, touchY = 900f, swipeEdge = 0, timestampNanos = t0)
        assertEquals(BridgePhase.PredictiveBackScrubbing, fastSession.phase)
        fastSession.onPredictiveBackProgressed(0.18f, touchX = 160f, touchY = 920f, swipeEdge = 0, timestampNanos = t0 + 16_000_000L)
        fastSession.onPredictiveBackProgressed(0.36f, touchX = 300f, touchY = 950f, swipeEdge = 0, timestampNanos = t0 + 32_000_000L)
        assertTrue(fastSession.x.velocity > 100f)

        fastSession.onPredictiveBackCancelled()
        assertEquals(BridgePhase.PredictiveBackCancelling, fastSession.phase)
        assertTrue(fastSession.x.velocity > 100f)
        var cancelledSettled = false
        repeat(320) {
            if (fastSession.step(1f / 120f)) cancelledSettled = true
        }
        assertTrue(cancelledSettled)
        assertEquals(BridgePhase.Settled, fastSession.phase)
        assertEquals(targetRect.center.x, fastSession.x.value, 1.0f)

        // 3. Predictive Back commit inherits velocity and flies back to sourceRect.
        fastSession.onPredictiveBackStarted(touchX = 40f, touchY = 900f, swipeEdge = 0, timestampNanos = t0 + 100_000_000L)
        fastSession.onPredictiveBackProgressed(0.42f, touchX = 280f, touchY = 860f, swipeEdge = 0, timestampNanos = t0 + 120_000_000L)
        fastSession.onPredictiveBackCommitted()
        assertEquals(BridgePhase.PredictiveBackReturning, fastSession.phase)
        assertTrue(fastSession.x.velocity > 100f)
        var returned = false
        repeat(320) {
            if (fastSession.step(1f / 120f)) returned = true
        }
        assertTrue(returned)
        assertEquals(BridgePhase.Finished, fastSession.phase)
        assertEquals(sourceRect.center.x, fastSession.x.value, 1.5f)
        assertEquals(sourceRect.center.y, fastSession.y.value, 1.5f)
    }
}
