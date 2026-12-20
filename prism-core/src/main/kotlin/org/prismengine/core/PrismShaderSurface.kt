// SPDX-License-Identifier: Apache-2.0
package org.prismengine.core

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import java.util.concurrent.ConcurrentHashMap

/**
 * Sandboxed AGSL shader surface for `.prism` packs (`shaders/<name>.agsl`).
 *
 * AGSL runs strictly on GPU pixel shading with zero filesystem/network/system access, keeping
 * PrismEngine's no-DEX/no-SO security boundary intact. Any compilation or uniform failure is
 * cached and silently degrades to standard zero-capture rendering.
 */
internal object PrismAgslCache {
    private const val MAX_ENTRIES = 32
    private val failedHashes = ConcurrentHashMap<Int, Boolean>()

    fun compile(source: String): RuntimeShader? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        val key = source.hashCode()
        if (failedHashes.containsKey(key)) return null
        return runCatching {
            RuntimeShader(source)
        }.onFailure {
            if (failedHashes.size < MAX_ENTRIES) failedHashes[key] = true
        }.getOrNull()
    }
}

@Composable
internal fun Modifier.prismAgslEffect(
    shaderName: String?,
    resourceLoader: (String) -> ByteArray?,
    cornerDp: Float,
    press: Float = 0f,
    accentColor: Color = Color.Unspecified,
): Modifier {
    if (shaderName.isNullOrBlank() || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return this
    val source = remember(shaderName, resourceLoader) {
        resourceLoader("shaders/$shaderName.agsl")?.decodeToString()
    } ?: return this
    val shader = remember(source) { PrismAgslCache.compile(source) } ?: return this

    val hasResolution = remember(source) { UNIFORM_RESOLUTION.containsMatchIn(source) }
    val hasCorner = remember(source) { UNIFORM_CORNER.containsMatchIn(source) }
    val hasPress = remember(source) { UNIFORM_PRESS.containsMatchIn(source) }
    val hasAccent = remember(source) { UNIFORM_ACCENT.containsMatchIn(source) }
    val density = LocalDensity.current
    val cornerPx = with(density) { cornerDp.coerceAtLeast(0f).dp.toPx() }
    var size by remember { mutableStateOf(IntSize.Zero) }

    return this
        .onSizeChanged { size = it }
        .graphicsLayer {
            if (size.width <= 0 || size.height <= 0) return@graphicsLayer
            if (hasResolution) {
                runCatching { shader.setFloatUniform("resolution", size.width.toFloat(), size.height.toFloat()) }
            }
            if (hasCorner) {
                runCatching { shader.setFloatUniform("corner", cornerPx) }
            }
            if (hasPress) {
                runCatching { shader.setFloatUniform("press", press) }
            }
            if (hasAccent && accentColor != Color.Unspecified) {
                runCatching {
                    shader.setFloatUniform(
                        "accentColor",
                        accentColor.red,
                        accentColor.green,
                        accentColor.blue,
                        accentColor.alpha,
                    )
                }
            }
            runCatching {
                renderEffect = RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
            }
        }
}

private val UNIFORM_RESOLUTION = Regex("""\buniform\s+\w+\s+resolution\b""")
private val UNIFORM_CORNER = Regex("""\buniform\s+\w+\s+corner\b""")
private val UNIFORM_PRESS = Regex("""\buniform\s+\w+\s+press\b""")
private val UNIFORM_ACCENT = Regex("""\buniform\s+\w+\s+accentColor\b""")
