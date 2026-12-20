// SPDX-License-Identifier: Apache-2.0
/*
 * Optical kernel derived from Kyant0's AndroidLiquidGlass:
 *     https://github.com/Kyant0/AndroidLiquidGlass
 *     Copyright 2025 Kyant — Licensed under the Apache License, Version 2.0
 */
package org.prismengine.core

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color as AndroidColor
import android.graphics.Outline
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.view.View
import android.view.ViewOutlineProvider
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import java.io.File
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import org.json.JSONObject

private data class PrismUiGlassOptics(
    val enabled: Boolean = true,
    val style: String = "hyperlight",
    val prismUi: Boolean = true,
    val refraction: Float = 0.85f,
    val refractionHeightDp: Float = 22f,
    val depthEffect: Float = 0.45f,
    val blurRadiusDp: Float = 14f,
    val edgeHighlight: Float = 0.50f,
    val chromatic: Float = 0.08f,
    val saturation: Float = 1.35f,
    val lightAngleDeg: Float = 235f,
    val tint: Int? = null,
    val softGlow: Float = 0.25f,
    val brightness: Float = 1.05f,
    val reflection: Float = 0.35f,
    val directionalLight: Float = 0.55f,
    val innerTint: Int? = null,
    val burn: Float = 0.10f,
    val borderThicknessDp: Float = 0.85f,
    val dynamicBorder: Boolean = true,
) {
    val isHyperLight: Boolean get() = style.equals("hyperlight", ignoreCase = true)
}

private const val ACTION_THEME_CHANGED = "org.prismengine.action.THEME_CHANGED"

private val KYANT_COMPOSE_SHADER = """
    uniform shader content;
    uniform float4 geometry;
    uniform float4 optics;
    uniform float4 lightSat;
    uniform float4 tintColor;
    uniform float4 hlCore;
    uniform float4 hlBorder;

    float sdRoundedRect(float2 coord, float2 halfSize, float radius) {
        float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
        float outside = length(max(cornerCoord, 0.0)) - radius;
        float inside = min(max(cornerCoord.x, cornerCoord.y), 0.0);
        return outside + inside;
    }

    float2 gradSdRoundedRect(float2 coord, float2 halfSize, float radius) {
        float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
        float2 sgn = float2(coord.x >= 0.0 ? 1.0 : -1.0, coord.y >= 0.0 ? 1.0 : -1.0);
        if (cornerCoord.x >= 0.0 || cornerCoord.y >= 0.0) {
            float2 clamped = max(cornerCoord, 0.0);
            float len = length(clamped);
            return sgn * (len > 0.0001 ? (clamped / len) : float2(0.0, 1.0));
        } else {
            float gradX = step(cornerCoord.y, cornerCoord.x);
            return sgn * float2(gradX, 1.0 - gradX);
        }
    }

    float circleMap(float x) {
        float c = clamp(x, 0.0, 0.9995);
        return 1.0 - sqrt(1.0 - c * c);
    }

    half4 main(float2 coord) {
        float2 size = geometry.xy;
        float2 halfSize = max(size * 0.5, float2(1.0));
        float radius = min(geometry.z, min(halfSize.x, halfSize.y));
        float refractionHeight = max(geometry.w, 4.0);
        float refractionAmount = optics.x;
        float depthEffect = optics.y;
        float styleMode = optics.z;
        float chromatic = optics.w;
        float2 lightDir = normalize(lightSat.xy);
        float saturation = lightSat.z;
        float brightness = lightSat.w;

        float2 centeredCoord = coord - halfSize;
        float sd = sdRoundedRect(centeredCoord, halfSize, radius);
        if (sd > 1.5) return half4(0.0);
        float insideDist = max(-sd, 0.0);

        float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));
        float2 sdGrad = gradSdRoundedRect(centeredCoord, halfSize, gradRadius);

        half4 color;
        if (-sd >= refractionHeight || abs(refractionAmount) < 0.1) {
            color = content.eval(coord);
        } else {
            float clampedSd = min(sd, 0.0);
            float d = circleMap(1.0 - -clampedSd / refractionHeight) * refractionAmount;
            float centerLen = length(centeredCoord);
            float2 radial = centerLen > 0.001 ? (centeredCoord / centerLen) : float2(0.0, -1.0);
            float2 rawGrad = sdGrad + depthEffect * radial;
            float rawLen = length(rawGrad);
            float2 grad = rawLen > 0.0001 ? (rawGrad / rawLen) : sdGrad;
            float2 refractedCoord = clamp(coord + d * grad, float2(0.0), size - float2(1.0));

            if (chromatic > 0.002 && abs(d) > 0.25) {
                float dispersionIntensity = chromatic * ((centeredCoord.x * centeredCoord.y) / max(halfSize.x * halfSize.y, 1.0));
                float2 disp = d * grad * dispersionIntensity;

                color = half4(0.0);
                half4 red    = content.eval(clamp(refractedCoord + disp, float2(0.0), size - float2(1.0)));
                half4 orange = content.eval(clamp(refractedCoord + disp * (2.0 / 3.0), float2(0.0), size - float2(1.0)));
                half4 yellow = content.eval(clamp(refractedCoord + disp * (1.0 / 3.0), float2(0.0), size - float2(1.0)));
                half4 green  = content.eval(refractedCoord);
                half4 cyan   = content.eval(clamp(refractedCoord - disp * (1.0 / 3.0), float2(0.0), size - float2(1.0)));
                half4 blue   = content.eval(clamp(refractedCoord - disp * (2.0 / 3.0), float2(0.0), size - float2(1.0)));
                half4 purple = content.eval(clamp(refractedCoord - disp, float2(0.0), size - float2(1.0)));

                color.r = (red.r + orange.r + yellow.r) / half(3.5) + purple.r / half(7.0);
                color.g = orange.g / half(7.0) + (yellow.g + green.g + cyan.g) / half(3.5);
                color.b = (cyan.b + blue.b + purple.b) / half(3.0);
                color.a = (red.a + orange.a + yellow.a + green.a + cyan.a + blue.a + purple.a) / half(7.0);
            } else {
                color = content.eval(refractedCoord);
            }
        }

        half lum = dot(color.rgb, half3(0.213, 0.715, 0.072));
        color.rgb = clamp(mix(half3(lum), color.rgb, half(saturation)), half3(0.0), half3(1.0));
        if (styleMode >= 0.5) {
            color.rgb = clamp(color.rgb * half(brightness), half3(0.0), half3(1.0));
            float2 normPos = centeredCoord / max(halfSize, float2(1.0));
            float radialGlow = clamp(1.0 - length(normPos * float2(0.85, 1.0)) * 0.72, 0.0, 1.0);
            color.rgb = clamp(color.rgb + half3(hlCore.x * 0.16 * radialGlow), half3(0.0), half3(1.0));
            float reflGrad = clamp(dot(normPos, -lightDir) * 0.5 + 0.5, 0.0, 1.0);
            color.rgb = clamp(color.rgb + half3(smoothstep(0.35, 1.0, reflGrad) * hlCore.y * 0.22), half3(0.0), half3(1.0));
            color.rgb = mix(color.rgb, tintColor.rgb, half(tintColor.a));
            if (hlCore.w > 0.005) {
                half3 burned = clamp(color.rgb * half(1.0 + hlCore.w * 0.35) + half3(hlCore.w * 0.05), half3(0.0), half3(1.0));
                color.rgb = mix(color.rgb, burned, half(hlCore.w * 0.65));
            }
            float rimMask = 1.0 - smoothstep(0.0, max(hlBorder.y, 1.0) * 1.6, insideDist);
            float dirFactor = hlBorder.z >= 0.5 ? (0.28 + 0.72 * abs(dot(sdGrad, lightDir))) : 0.65;
            color.rgb = clamp(color.rgb + half3(dirFactor * hlCore.z * rimMask * 0.75), half3(0.0), half3(1.0));
        } else {
            color.rgb = mix(color.rgb, tintColor.rgb, half(tintColor.a));
            float rimMask = 1.0 - smoothstep(0.0, 2.0, insideDist);
            float spec = abs(dot(sdGrad, lightDir)) * hlBorder.x * rimMask;
            color.rgb = clamp(color.rgb + half3(spec, spec, spec), half3(0.0), half3(1.0));
        }

        float alpha = 1.0 - smoothstep(-1.0, 0.5, sd);
        float outA = clamp(color.a * alpha, 0.0, 1.0);
        return half4(color.rgb * half(outA), half(outA));
    }
""".trimIndent()

private fun readPrismUiGlass(): PrismUiGlassOptics? {
    val file = listOf(
        File("/data/system/prism/active/glass.json"),
        File("/data/system/prism/active/system/glass.json"),
    ).firstOrNull { it.isFile } ?: return null
    return runCatching {
        val json = JSONObject(file.readText())
        val ov = json.optJSONObject("prismUiOverride")
        fun f(key: String, def: Float, lo: Float, hi: Float): Float {
            val src = if (ov != null && ov.has(key) && !ov.isNull(key)) ov else json
            return src.optDouble(key, def.toDouble()).toFloat().coerceIn(lo, hi)
        }
        val tintRaw = (ov?.optString("tint", "")?.takeIf { it.isNotBlank() }
            ?: json.optString("tint", "")).trim()
        val tint = tintRaw.takeIf { it.isNotEmpty() }?.let { runCatching { AndroidColor.parseColor(it) }.getOrNull() }
        PrismUiGlassOptics(
            enabled = json.optBoolean("enabled", true),
            style = (ov?.optString("style", "")?.takeIf { it.isNotBlank() }
                ?: json.optString("style", "hyperlight")).trim().ifEmpty { "hyperlight" },
            prismUi = json.optBoolean("prismUi", true),
            refraction = f("refraction", 0.85f, 0f, 1f),
            refractionHeightDp = f("refractionHeightDp", 22f, 4f, 64f),
            depthEffect = f("depthEffect", 0.45f, 0f, 1f),
            blurRadiusDp = f("blurRadiusDp", 14f, 0f, 48f),
            edgeHighlight = f("edgeHighlight", 0.50f, 0f, 1f),
            chromatic = f("chromatic", 0.08f, 0f, 0.5f),
            saturation = f("saturation", 1.35f, 0.5f, 2f),
            lightAngleDeg = f("lightAngleDeg", 235f, 0f, 360f),
            tint = tint,
            softGlow = f("softGlow", 0.25f, 0f, 1f),
            brightness = f("brightness", 1.05f, 0.6f, 1.6f),
            reflection = f("reflection", 0.35f, 0f, 1f),
            directionalLight = f("directionalLight", 0.55f, 0f, 1f),
            innerTint = (ov?.optString("innerTint", "")?.takeIf { it.isNotBlank() }
                ?: json.optString("innerTint", "")).trim().takeIf { it.isNotEmpty() }
                ?.let { runCatching { AndroidColor.parseColor(it) }.getOrNull() },
            burn = f("burn", 0.10f, 0f, 1f),
            borderThicknessDp = f("borderThicknessDp", 0.85f, 0.25f, 2.5f),
            dynamicBorder = if (ov != null && ov.has("dynamicBorder") && !ov.isNull("dynamicBorder")) ov.optBoolean("dynamicBorder", true) else json.optBoolean("dynamicBorder", true),
        )
    }.getOrNull()
}

private fun applyBackdropViaReflection(view: View, effect: RenderEffect?): Boolean =
    runCatching {
        val method = View::class.java.getMethod("setBackdropRenderEffect", RenderEffect::class.java)
        method.invoke(view, effect)
        true
    }.getOrDefault(false)

private class PrismGlassBackdropView(context: Context) : View(context) {
    private var optics: PrismUiGlassOptics? = null
    private var cornerRadiusDp: Dp? = null
    private var onUnsupported: (() -> Unit)? = null
    private var cachedShader: RuntimeShader? = null
    private var shaderFailed = false

    init {
        clipToOutline = true
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, outline: Outline) {
                val density = v.resources.displayMetrics.density
                val explicitRadiusPx = cornerRadiusDp?.value?.times(density) ?: -1f
                val maxR = min(v.width, v.height) / 2f
                val r = if (explicitRadiusPx >= 0f) min(explicitRadiusPx, maxR) else maxR
                outline.setRoundRect(0, 0, v.width, v.height, r.coerceAtLeast(0f))
            }
        }
    }

    fun updateParams(opt: PrismUiGlassOptics, cornerRadius: Dp?, unsupportedCallback: () -> Unit) {
        val changed = optics != opt || cornerRadiusDp != cornerRadius
        optics = opt
        cornerRadiusDp = cornerRadius
        onUnsupported = unsupportedCallback
        if (width > 0 && height > 0 && (changed || cachedShader == null)) {
            refresh()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) refresh()
    }

    private fun refresh() {
        val opt = optics ?: return
        if (shaderFailed) return
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val density = resources.displayMetrics.density
        val explicitRadiusPx = cornerRadiusDp?.value?.times(density) ?: -1f
        val minDim = min(w, h)
        val maxR = minDim / 2f
        val r = if (explicitRadiusPx >= 0f) min(explicitRadiusPx, maxR) else maxR
        val shader = cachedShader ?: runCatching { RuntimeShader(KYANT_COMPOSE_SHADER) }
            .onSuccess { cachedShader = it }
            .onFailure {
                shaderFailed = true
                onUnsupported?.invoke()
            }
            .getOrNull() ?: return
        val angleRad = Math.toRadians(opt.lightAngleDeg.toDouble())
        val isHl = opt.isHyperLight
        val activeTint = if (isHl) (opt.innerTint ?: opt.tint) else opt.tint
        val tintA = if (activeTint == null) 0.08f else (AndroidColor.alpha(activeTint) / 255f).coerceIn(0f, 0.45f)
        val tintR = if (activeTint == null) 1f else AndroidColor.red(activeTint) / 255f
        val tintG = if (activeTint == null) 1f else AndroidColor.green(activeTint) / 255f
        val tintB = if (activeTint == null) 1f else AndroidColor.blue(activeTint) / 255f
        val maxRefractH = (minDim * 0.45f).coerceAtLeast(1f)
        val minRefractH = min(6f * density, maxRefractH)
        val refractH = (opt.refractionHeightDp * density).coerceIn(minRefractH, maxRefractH)
        shader.setFloatUniform("geometry", w, h, r.coerceAtLeast(0f), refractH)
        shader.setFloatUniform(
            "optics",
            -(28f * density * opt.refraction).coerceIn(0f, 40f * density),
            opt.depthEffect,
            if (isHl) 1f else 0f,
            opt.chromatic.coerceIn(0f, 0.35f),
        )
        shader.setFloatUniform("lightSat", cos(angleRad).toFloat(), sin(angleRad).toFloat(), opt.saturation, opt.brightness)
        shader.setFloatUniform("tintColor", tintR, tintG, tintB, tintA)
        shader.setFloatUniform("hlCore", opt.softGlow, opt.reflection, opt.directionalLight, opt.burn)
        shader.setFloatUniform("hlBorder", opt.edgeHighlight, opt.borderThicknessDp * density, if (opt.dynamicBorder) 1f else 0f, tintA)
        var effect = RenderEffect.createRuntimeShaderEffect(shader, "content")
        val blurPx = (opt.blurRadiusDp * density).coerceIn(0f, 96f)
        if (blurPx > 0.5f) {
            effect = RenderEffect.createChainEffect(
                effect,
                RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP),
            )
        }
        if (!applyBackdropViaReflection(this, effect)) {
            onUnsupported?.invoke()
        }
        invalidateOutline()
    }
}

/**
 * Renders a Kyant0 liquid-glass container behind Compose content when `system.glass.v1` enables
 * `prismUi`, falling back cleanly to a solid MD3E surface when disabled or unsupported.
 */
@Composable
internal fun PrismGlassCapsuleSurface(
    modifier: Modifier = Modifier,
    shape: Shape = CircleShape,
    cornerRadiusDp: Dp? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val context = LocalContext.current
    var reloadTick by remember { mutableIntStateOf(0) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                reloadTick++
            }
        }
        runCatching {
            context.registerReceiver(receiver, IntentFilter(ACTION_THEME_CHANGED), Context.RECEIVER_EXPORTED)
        }
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
    val optics = remember(reloadTick) { readPrismUiGlass() }
    val glassActive = optics != null && optics.enabled && optics.prismUi
    val colors = MaterialTheme.colorScheme
    if (!glassActive) {
        Surface(
            modifier = modifier,
            shape = shape,
            color = colors.surfaceContainerHigh,
            tonalElevation = 4.dp,
            shadowElevation = 6.dp,
            border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.35f)),
        ) {
            Box(content = content)
        }
        return
    }
    var supported by remember { mutableStateOf(true) }
    if (!supported) {
        Surface(
            modifier = modifier,
            shape = shape,
            color = colors.surfaceContainerHigh,
            tonalElevation = 4.dp,
            shadowElevation = 6.dp,
        ) {
            Box(content = content)
        }
        return
    }
    Box(modifier = modifier) {
        AndroidView(
            modifier = Modifier.matchParentSize(),
            factory = { ctx -> PrismGlassBackdropView(ctx) },
            update = { view ->
                view.updateParams(optics!!, cornerRadiusDp) { supported = false }
            },
        )
        content()
    }
}
