// SPDX-License-Identifier: Apache-2.0
package org.prismengine.runtime

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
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
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun springSolverConvergesAcrossAllDampingRegimesAndPreservesVelocity() {
        val regimes = listOf(
            SpringTuning(dampingRatio = 0.72f, responseSec = 0.36f),
            SpringTuning(dampingRatio = 1.00f, responseSec = 0.32f),
            SpringTuning(dampingRatio = 1.25f, responseSec = 0.40f),
        )
        for (tuning in regimes) {
            val state = SpringState(value = 0f, velocity = 120f)
            var settled = false
            repeat(180) {
                if (!settled) {
                    settled = SpringSolver.step(state, target = 300f, tuning = tuning, dtSec = 1f / 120f)
                }
            }
            assertTrue("Expected spring to settle for $tuning", settled)
            assertEquals(300f, state.value, 0.5f)
            assertEquals(0f, state.velocity, 2.5f)
        }

        // Mid-flight interruption must keep positive momentum moving forward before reversing.
        val moving = SpringState(value = 100f, velocity = 800f)
        SpringSolver.step(moving, target = 0f, tuning = SpringTuning(0.86f, 0.42f), dtSec = 1f / 120f)
        assertTrue("Expected velocity carryover past 100 on first frame", moving.value > 100f)
    }

    @Test
    fun layoutProjectionInverseScalePreventsDistortionAndArcVanishesAtEndpoints() {
        val current = Rect(left = 40f, top = 80f, right = 240f, bottom = 180f) // 200x100
        val target = Rect(left = 0f, top = 0f, right = 400f, bottom = 800f) // 400x800
        val proj = LayoutProjectionMath.project(
            current = current,
            target = target,
            cornerRadiusPx = 24f,
            alpha = 0.8f,
            progress = 0.5f,
            compensateChildren = true,
        )
        assertEquals(1f, proj.scaleX * proj.inverseScaleX, 0.001f)
        assertEquals(1f, proj.scaleY * proj.inverseScaleY, 0.001f)

        val start = Offset(100f, 500f)
        val end = Offset(500f, 200f)
        assertEquals(Offset.Zero, LayoutProjectionMath.arcOffset(start, end, 0f, ChoreographyPath.ArcAuto, 0.16f))
        assertEquals(Offset.Zero, LayoutProjectionMath.arcOffset(start, end, 1f, ChoreographyPath.ArcAuto, 0.16f))
        val mid = LayoutProjectionMath.arcOffset(start, end, 0.5f, ChoreographyPath.ArcAuto, 0.16f)
        assertTrue("Expected non-zero perpendicular arc deflection at midpoint", mid.getDistance() > 20f)
    }

    @Test
    fun matcherPrioritizesSharedKeyTriggerAndPartitionsUnmatchedElements() {
        val viewport = Rect(0f, 0f, 1080f, 2400f)
        val from = SceneSnapshot(
            pageId = "home",
            viewport = viewport,
            triggerId = "card_wifi",
            triggerCenter = Offset(540f, 600f),
            elements = listOf(
                ElementSnapshot("above", "home", ChoreographyRole.Row, Rect(40f, 200f, 1040f, 360f), index = 0, count = 4),
                ElementSnapshot("card_wifi", "home", ChoreographyRole.Card, Rect(40f, 520f, 1040f, 680f), sharedKey = "wifi_hero", iconToken = "wifi", index = 1, count = 4, isTrigger = true),
                ElementSnapshot("title_wifi", "home", ChoreographyRole.Title, Rect(120f, 560f, 520f, 620f), title = "Network", parentId = "card_wifi", index = 2, count = 4),
                ElementSnapshot("below", "home", ChoreographyRole.Row, Rect(40f, 900f, 1040f, 1060f), index = 3, count = 4),
            ),
        )
        val to = SceneSnapshot(
            pageId = "detail",
            viewport = viewport,
            elements = listOf(
                ElementSnapshot("detail_header", "detail", ChoreographyRole.Header, Rect(40f, 120f, 600f, 220f), title = "Network", index = 0, count = 3),
                ElementSnapshot("detail_hero", "detail", ChoreographyRole.Hero, Rect(40f, 280f, 1040f, 620f), sharedKey = "wifi_hero", iconToken = "wifi", index = 1, count = 3),
                ElementSnapshot("detail_item", "detail", ChoreographyRole.Row, Rect(40f, 700f, 1040f, 840f), index = 2, count = 3),
            ),
        )
        val plan = ElementMatcherEngine.plan(from, to, ChoreographyPresets.FluidMorph, direction = 1)
        val wifiPair = plan.pairs.first { it.from.id == "card_wifi" }
        assertEquals("detail_hero", wifiPair.to.id)
        assertEquals("explicit_shared_key", wifiPair.ruleId)

        val titlePair = plan.pairs.first { it.from.id == "title_wifi" }
        assertEquals("detail_header", titlePair.to.id)
        assertEquals(MorphMode.TextMorph, titlePair.action.mode)

        val exitingAbove = plan.exiting.first { it.element.id == "above" }
        val exitingBelow = plan.exiting.first { it.element.id == "below" }
        assertTrue(exitingAbove.translateYDp < 0f)
        assertTrue(exitingBelow.translateYDp > 0f)
        assertEquals(listOf("detail_item"), plan.entering.map { it.element.id })
    }

    @Test
    fun choreographyContractCompilesMotionVmExpressionsAndRoundTripsInPackIo() {
        val choreographyJson = """
            {
              "version": 1,
              "preset": "custom",
              "parameters": { "step": 14 },
              "springs": {
                "hero": { "dampingRatio": 0.80, "responseSec": 0.45 }
              },
              "rules": [
                {
                  "id": "shared_hero",
                  "priority": 100,
                  "from": { "requireHasSharedKey": true },
                  "to": { "requireHasSharedKey": true },
                  "relation": { "sameSharedKey": true },
                  "action": {
                    "mode": "containerMorph",
                    "spring": "hero",
                    "path": "arcAuto",
                    "shader": "morph_sheen"
                  }
                }
              ],
              "enterUnmatched": {
                "spring": "cascade",
                "translateYExpr": "20 + distRank * step",
                "delayMsExpr": "clamp(distRank * 18, 0, 90)"
              }
            }
        """.trimIndent()
        val settingsOverrideJson = """
            { "version": 1, "preset": "crisp_projection" }
        """.trimIndent()
        val shaderBytes = "half4 main(float2 p) { return half4(1.0); }".toByteArray()
        val manifest = """
            {
              "id": "choreo-demo",
              "name": "Choreography Demo",
              "version": 1,
              "engineMinVersion": 1,
              "capabilities": ["archetype.layout.v1", "motion.vm.v1", "system.choreography.v1"],
              "author": "NEXTAOSP",
              "license": "Apache-2.0"
            }
        """.trimIndent()
        val archetype = """
            {
              "shell": "floating_capsule",
              "collection": "grouped_cards",
              "slots": {
                "Toggle": { "type": "Row", "children": [{ "type": "@Title" }] },
                "Action": { "type": "Row", "children": [{ "type": "@Title" }] },
                "Slider": { "type": "Row", "children": [{ "type": "@Title" }, { "type": "@Control" }] },
                "Choice": { "type": "Row", "children": [{ "type": "@Title" }, { "type": "@Control" }] },
                "Metric": { "type": "Row", "children": [{ "type": "@Title" }] }
              }
            }
        """.trimIndent()

        val packFile = folder.newFile("choreo.prism")
        ZipOutputStream(packFile.outputStream()).use { zip ->
            fun add(name: String, bytes: ByteArray) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
            add("manifest.json", manifest.toByteArray())
            add("archetype.json", archetype.toByteArray())
            add("tokens.json", "{}".toByteArray())
            add("motion.json", "{}".toByteArray())
            add("properties.json", "[]".toByteArray())
            add("shaders/morph_sheen.agsl", shaderBytes)
            add("system/choreography.json", choreographyJson.toByteArray())
            add("apps/com.android.settings/choreography.json", settingsOverrideJson.toByteArray())
        }

        val pack = PackIo.read(packFile)
        assertEquals("custom", pack.choreography.presetId)
        assertEquals("morph_sheen", pack.choreography.rules.single().action.shaderName)
        val ctx = ChoreographyEvalContext(index = 2, count = 5, distRank = 3, distNorm = 0.5f, direction = 1f)
        assertEquals(62f, pack.choreography.enterUnmatched.resolveTranslateYDp(ctx), 0.01f)
        assertEquals(54f, pack.choreography.enterUnmatched.resolveDelayMs(ctx), 0.01f)

        val settingsSlice = pack.resolveForApp("com.android.settings")
        assertEquals("crisp_projection", settingsSlice.choreography.presetId)

        val rewritten = File(folder.newFolder(), "rewritten.prism")
        PackIo.write(pack, rewritten)
        val reloaded = PackIo.read(rewritten)
        assertTrue(pack.matches(reloaded))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnknownSpringReferenceInChoreographyRule() {
        val obj = PackJson.parseToJsonElement(
            """
            {
              "version": 1,
              "preset": "custom",
              "rules": [
                { "id": "bad", "action": { "spring": "nonexistent" } }
              ]
            }
            """.trimIndent(),
        ).jsonObject
        compileChoreography(PackJson.decodeStrict(obj))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsMissingShaderResourceInChoreographyRule() {
        val obj = PackJson.parseToJsonElement(
            """
            {
              "version": 1,
              "preset": "custom",
              "rules": [
                { "id": "missing_fx", "action": { "shader": "absent_shader" } }
              ]
            }
            """.trimIndent(),
        ).jsonObject
        compileChoreography(PackJson.decodeStrict(obj), resources = emptyMap())
    }
}
