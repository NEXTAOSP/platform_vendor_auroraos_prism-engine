// SPDX-License-Identifier: Apache-2.0
package org.prismengine.runtime

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prismengine.core.choreography.ChoreographyEvalContext
import org.prismengine.core.choreography.ChoreographyPath
import org.prismengine.core.choreography.ChoreographyPresets
import org.prismengine.core.choreography.ChoreographyRole
import org.prismengine.core.choreography.ElementMatcherEngine
import org.prismengine.core.choreography.ElementSnapshot
import org.prismengine.core.choreography.LayoutProjectionMath
import org.prismengine.core.choreography.MorphMode
import org.prismengine.core.choreography.SceneSnapshot
import org.prismengine.core.choreography.SpringSolver
import org.prismengine.core.choreography.SpringState
import org.prismengine.core.choreography.SpringTuning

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
}
