// SPDX-License-Identifier: Apache-2.0
package org.prismengine.core.choreography

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.prismengine.core.prismAgslEffect

/**
 * Active [ChoreographyRecipe] provided by [org.prismengine.core.PrismHost] or overridden by an app/pack.
 */
val LocalPrismChoreographyRecipe = staticCompositionLocalOf { ChoreographyPresets.FluidMorph }

/**
 * Optional local preset override allowing an app or debug panel to override the pack's choreography.
 * When `null` (default), the active `.prism` pack's choreography (or [ChoreographyPresets.FluidMorph]) is used.
 */
val LocalPrismChoreographyOverride = staticCompositionLocalOf<ChoreographyRecipe?> { null }

/**
 * Active [PrismChoreographerState] attached to the enclosing [PrismChoreographyHost].
 */
val LocalPrismChoreographer = staticCompositionLocalOf<PrismChoreographerState?> { null }

internal data class TrackedElement(
    var snapshot: ElementSnapshot,
    var lastUpdatedMs: Long,
)

internal class ActiveMorphFlight(
    val pair: MatchedMorphPair,
    val x: SpringState,
    val y: SpringState,
    val w: SpringState,
    val h: SpringState,
    val corner: SpringState,
    val progress: SpringState,
    val startCenter: Offset,
    val endCenter: Offset,
    var settled: Boolean = false,
) {
    fun currentRect(arcOffset: Offset): Rect {
        val halfW = (w.value * 0.5f).coerceAtLeast(0.5f)
        val halfH = (h.value * 0.5f).coerceAtLeast(0.5f)
        val cx = x.value + arcOffset.x
        val cy = y.value + arcOffset.y
        return Rect(cx - halfW, cy - halfH, cx + halfW, cy + halfH)
    }

    fun liveArcOffset(): Offset = LayoutProjectionMath.arcOffset(
        start = startCenter,
        end = endCenter,
        progress = progress.value,
        path = pair.action.path,
        curvature = pair.action.arcCurvature,
    )

    fun step(dtSec: Float): Boolean {
        val sp = pair.spring
        val sx = SpringSolver.step(x, pair.to.center.x, sp, dtSec)
        val sy = SpringSolver.step(y, pair.to.center.y, sp, dtSec)
        val sw = SpringSolver.step(w, pair.to.width, sp, dtSec)
        val sh = SpringSolver.step(h, pair.to.height, sp, dtSec)
        val sc = SpringSolver.step(corner, pair.to.cornerRadiusPx, sp, dtSec)
        val spr = SpringSolver.step(progress, 1f, sp, dtSec, posEpsilon = 0.002f, velEpsilon = 0.01f)
        settled = sx && sy && sw && sh && sc && spr
        return settled
    }
}

internal class ActiveUnmatchedFlight(
    val plan: UnmatchedElementPlan,
    val isEntering: Boolean,
    val tx: SpringState,
    val ty: SpringState,
    val scale: SpringState,
    val alpha: SpringState,
    var elapsedMs: Float = 0f,
    var settled: Boolean = false,
) {
    fun step(dtSec: Float, density: Float): Boolean {
        elapsedMs += dtSec * 1000f
        if (elapsedMs < plan.delayMs) return false
        val targetTx = if (isEntering) 0f else plan.translateXDp * density
        val targetTy = if (isEntering) 0f else plan.translateYDp * density
        val targetScale = if (isEntering) 1f else plan.scaleEdge
        val targetAlpha = if (isEntering) 1f else plan.alphaEdge
        val sp = plan.spring
        val s1 = SpringSolver.step(tx, targetTx, sp, dtSec)
        val s2 = SpringSolver.step(ty, targetTy, sp, dtSec)
        val s3 = SpringSolver.step(scale, targetScale, sp, dtSec, posEpsilon = 0.001f, velEpsilon = 0.01f)
        val s4 = SpringSolver.step(alpha, targetAlpha, sp, dtSec, posEpsilon = 0.005f, velEpsilon = 0.02f)
        settled = s1 && s2 && s3 && s4
        return settled
    }
}

/**
 * Coordinates automatic element layout tracking, trigger capture, rule-based matching, and
 * interruptible non-linear Layout Projection animations across pages inside a Prism host.
 *
 * Frame updates bump [frameTick] which is read exclusively inside `graphicsLayer {}` and overlay
 * `Canvas {}` scopes — never triggering Compose recomposition or relayout during animation.
 */
@Stable
class PrismChoreographerState(
    internal var recipe: ChoreographyRecipe,
    private val density: Float,
    private val animatorScaleProvider: () -> Float,
) {
    internal var frameTick by mutableLongStateOf(0L)
        private set

    internal var activeOverlayShader: String? = null
        private set

    private var rootBounds: Rect = Rect.Zero
    private val trackedByPage = HashMap<String, HashMap<String, TrackedElement>>()

    private var lastTriggerId: String? = null
    private var lastTriggerPageId: String? = null
    private var lastTriggerCenter: Offset? = null
    private var lastTriggerAtMs: Long = 0L

    private val activeMorphs = HashMap<String, ActiveMorphFlight>() // keyed by to.id
    private val activeEnters = HashMap<String, ActiveUnmatchedFlight>() // keyed by element.id
    internal val activeExits = ArrayList<ActiveUnmatchedFlight>()
    internal val activeGhostMorphs = ArrayList<ActiveMorphFlight>()
    internal val activeMorphFlights: Collection<ActiveMorphFlight> get() = activeMorphs.values
    internal var slowMotionScale: Float = 1f
    internal var showAnchorWireframes: Boolean = false

    private var activeTargetPageId: String? = null
    private var animationJob: Job? = null

    fun updateRecipe(next: ChoreographyRecipe) {
        recipe = next
        if (!next.budget.enabled) {
            cancelAll()
        }
    }

    internal fun updateRootCoordinates(coords: LayoutCoordinates) {
        if (!coords.isAttached) return
        val size = coords.size
        val pos = coords.positionInRoot()
        rootBounds = Rect(pos.x, pos.y, pos.x + size.width, pos.y + size.height)
    }

    fun registerElement(snapshot: ElementSnapshot) {
        if (!recipe.budget.enabled) return
        val pageMap = trackedByPage.getOrPut(snapshot.pageId) { HashMap() }
        val existing = pageMap[snapshot.id]
        val now = SystemClock.uptimeMillis()
        if (existing != null) {
            existing.snapshot = snapshot
            existing.lastUpdatedMs = now
        } else {
            pageMap[snapshot.id] = TrackedElement(snapshot, now)
        }
    }

    fun unregisterElement(pageId: String, id: String) {
        trackedByPage[pageId]?.remove(id)
    }

    fun markTrigger(pageId: String, id: String) {
        lastTriggerPageId = pageId
        lastTriggerId = id
        lastTriggerCenter = trackedByPage[pageId]?.get(id)?.snapshot?.center
        lastTriggerAtMs = SystemClock.uptimeMillis()
    }

    /**
     * Captures a bounded snapshot of visible elements on [pageId], incorporating live in-flight
     * positions if an active transition is currently animating on that page.
     */
    fun captureSnapshot(pageId: String): SceneSnapshot {
        val now = SystemClock.uptimeMillis()
        val viewport = rootBounds
        val maxElements = recipe.budget.maxTrackedElements.coerceIn(4, 64)
        val raw = trackedByPage[pageId]?.values.orEmpty()

        val recentTriggerId = if (lastTriggerPageId == pageId && (now - lastTriggerAtMs) <= 2500L) {
            lastTriggerId
        } else {
            null
        }

        val visible = raw.asSequence()
            .map { it.snapshot }
            .filter { el ->
                el.bounds.width > 0.5f && el.bounds.height > 0.5f &&
                    (viewport == Rect.Zero || el.bounds.overlaps(viewport))
            }
            .map { el ->
                // If this element is mid-flight, capture its live visual rect so interruption is continuous.
                val liveFlight = if (activeTargetPageId == pageId) activeMorphs[el.id] else null
                val resolvedBounds = liveFlight?.currentRect(liveFlight.liveArcOffset()) ?: el.bounds
                val resolvedCorner = liveFlight?.corner?.value ?: el.cornerRadiusPx
                el.copy(
                    bounds = resolvedBounds,
                    cornerRadiusPx = resolvedCorner,
                    isTrigger = el.id == recentTriggerId,
                )
            }
            .sortedWith(
                compareByDescending<ElementSnapshot> { it.isTrigger }
                    .thenByDescending { !it.sharedKey.isNullOrBlank() }
                    .thenBy { it.role != ChoreographyRole.Header && it.role != ChoreographyRole.Hero }
                    .thenBy { it.bounds.top }
            )
            .take(maxElements)
            .toList()

        val triggerCenter = visible.firstOrNull { it.isTrigger }?.center
            ?: if (recentTriggerId != null) lastTriggerCenter else null

        return SceneSnapshot(
            pageId = pageId,
            viewport = viewport,
            elements = visible,
            triggerId = recentTriggerId,
            triggerCenter = triggerCenter,
            capturedAtMs = now,
        )
    }

    /**
     * Initiates a rule-driven non-linear transition from [fromPageId] to [toPageId].
     * Safe to call repeatedly mid-flight: active spring velocities are preserved seamlessly.
     */
    fun beginTransition(
        scope: CoroutineScope,
        fromPageId: String,
        toPageId: String,
        direction: Int = 1,
    ) {
        if (fromPageId == toPageId) return
        if (!recipe.budget.enabled) return
        val durationScale = if (recipe.budget.respectAnimatorDurationScale) {
            animatorScaleProvider().coerceAtLeast(0f)
        } else {
            1f
        }
        if (durationScale <= 0.01f) {
            cancelAll()
            return
        }

        // Snapshot live velocities before cancelling the previous frame loop.
        val inheritedMorphs = HashMap<String, ActiveMorphFlight>(activeMorphs)
        val fromSnapshot = captureSnapshot(fromPageId)
        animationJob?.cancel()

        animationJob = scope.launch {
            // Wait up to 2 vsync frames for destination page elements to complete first layout.
            val deadlineMs = SystemClock.uptimeMillis() + recipe.budget.captureTimeoutMs.coerceIn(4L, 64L)
            var toSnapshot = captureSnapshot(toPageId)
            var attempts = 0
            while (toSnapshot.elements.isEmpty() && attempts < 3 && SystemClock.uptimeMillis() <= deadlineMs) {
                withFrameNanos { }
                toSnapshot = captureSnapshot(toPageId)
                attempts++
            }
            if (toSnapshot.elements.isEmpty()) {
                clearActive()
                return@launch
            }

            val plan = ElementMatcherEngine.plan(fromSnapshot, toSnapshot, recipe, direction)
            if (plan.isEmpty) {
                clearActive()
                return@launch
            }

            installPlan(plan, inheritedMorphs)
            runSpringLoop(durationScale)
        }
    }

    private fun installPlan(
        plan: ChoreographyPlan,
        inheritedMorphs: Map<String, ActiveMorphFlight>,
    ) {
        activeMorphs.clear()
        activeEnters.clear()
        activeExits.clear()
        activeGhostMorphs.clear()
        activeTargetPageId = plan.toPageId
        activeOverlayShader = null

        for (pair in plan.pairs) {
            val prev = inheritedMorphs[pair.from.id]
            val startCenter = pair.from.center
            val flight = ActiveMorphFlight(
                pair = pair,
                x = SpringState(startCenter.x, prev?.x?.velocity ?: 0f),
                y = SpringState(startCenter.y, prev?.y?.velocity ?: 0f),
                w = SpringState(pair.from.width, prev?.w?.velocity ?: 0f),
                h = SpringState(pair.from.height, prev?.h?.velocity ?: 0f),
                corner = SpringState(pair.from.cornerRadiusPx, prev?.corner?.velocity ?: 0f),
                progress = SpringState(0f, 0f),
                startCenter = startCenter,
                endCenter = pair.to.center,
            )
            activeMorphs[pair.to.id] = flight
            if (pair.action.mode == MorphMode.ContainerMorph || pair.action.morphSurface) {
                activeGhostMorphs += flight
            }
            if (activeOverlayShader == null && recipe.budget.enableAgslTransitionFx && !pair.action.shaderName.isNullOrBlank()) {
                activeOverlayShader = pair.action.shaderName
            }
        }

        for (enter in plan.entering) {
            val startTx = enter.translateXDp * density
            val startTy = enter.translateYDp * density
            activeEnters[enter.element.id] = ActiveUnmatchedFlight(
                plan = enter,
                isEntering = true,
                tx = SpringState(startTx),
                ty = SpringState(startTy),
                scale = SpringState(enter.scaleEdge),
                alpha = SpringState(enter.alphaEdge),
            )
        }

        for (exit in plan.exiting) {
            activeExits += ActiveUnmatchedFlight(
                plan = exit,
                isEntering = false,
                tx = SpringState(0f),
                ty = SpringState(0f),
                scale = SpringState(1f),
                alpha = SpringState(1f),
            )
        }
        frameTick++
    }

    private suspend fun runSpringLoop(durationScale: Float) {
        var lastNanos = 0L
        while (true) {
            val done = withFrameNanos { nowNanos ->
                val rawDt = if (lastNanos == 0L) 1f / 120f else (nowNanos - lastNanos) / 1_000_000_000f
                lastNanos = nowNanos
                val effectiveScale = (durationScale * slowMotionScale.coerceIn(0.25f, 8f)).coerceIn(0.10f, 20f)
                val dtSec = (rawDt / effectiveScale).coerceIn(1f / 240f, 0.05f)

                var allSettled = true
                for (flight in activeMorphs.values) {
                    if (!flight.settled && !flight.step(dtSec)) allSettled = false
                }
                for (enter in activeEnters.values) {
                    if (!enter.settled && !enter.step(dtSec, density)) allSettled = false
                }
                for (exit in activeExits) {
                    if (!exit.settled && !exit.step(dtSec, density)) allSettled = false
                }
                frameTick++
                allSettled
            }
            if (done) {
                clearActive()
                break
            }
        }
    }

    internal fun liveProjectionFor(pageId: String, id: String): ProjectionTransform? {
        if (activeTargetPageId != pageId) return null
        val morph = activeMorphs[id]
        if (morph != null) {
            val currentRect = morph.currentRect(morph.liveArcOffset())
            val targetRect = trackedByPage[pageId]?.get(id)?.snapshot?.bounds ?: morph.pair.to.bounds
            val p = morph.progress.value.coerceIn(0f, 1f)
            val contentAlpha = if (morph.pair.action.mode == MorphMode.ContainerMorph) {
                ((p - 0.12f) / 0.88f).coerceIn(0f, 1f)
            } else {
                1f
            }
            return LayoutProjectionMath.project(
                current = currentRect,
                target = targetRect,
                cornerRadiusPx = morph.corner.value,
                alpha = contentAlpha,
                progress = p,
                compensateChildren = morph.pair.action.scaleContentCompensated,
            )
        }
        val enter = activeEnters[id]
        if (enter != null) {
            val s = enter.scale.value.coerceIn(0.5f, 1.5f)
            return ProjectionTransform(
                translationX = enter.tx.value,
                translationY = enter.ty.value,
                scaleX = s,
                scaleY = s,
                inverseScaleX = 1f,
                inverseScaleY = 1f,
                alpha = enter.alpha.value.coerceIn(0f, 1f),
                progress = enter.alpha.value.coerceIn(0f, 1f),
            )
        }
        return null
    }

    internal fun parentInverseScaleFor(pageId: String, parentId: String): Pair<Float, Float>? {
        if (activeTargetPageId != pageId) return null
        val morph = activeMorphs[parentId] ?: return null
        if (!morph.pair.action.scaleContentCompensated) return null
        val currentRect = morph.currentRect(morph.liveArcOffset())
        val targetRect = trackedByPage[pageId]?.get(parentId)?.snapshot?.bounds ?: morph.pair.to.bounds
        val proj = LayoutProjectionMath.project(
            current = currentRect,
            target = targetRect,
            cornerRadiusPx = morph.corner.value,
            alpha = 1f,
            progress = morph.progress.value,
            compensateChildren = true,
        )
        return proj.inverseScaleX to proj.inverseScaleY
    }

    internal val hasActiveOverlayWork: Boolean
        get() = activeGhostMorphs.isNotEmpty() || activeExits.isNotEmpty() || (showAnchorWireframes && activeMorphs.isNotEmpty())

    fun cancelAll() {
        animationJob?.cancel()
        animationJob = null
        clearActive()
    }

    private fun clearActive() {
        activeMorphs.clear()
        activeEnters.clear()
        activeExits.clear()
        activeGhostMorphs.clear()
        activeTargetPageId = null
        activeOverlayShader = null
        frameTick++
    }
}

/**
 * Root container hosting automatic Prism layout choreography & its top-level morph overlay.
 * Installed automatically by `PrismRecipeSurface` so every `PrismHost` app benefits with zero changes.
 */
@Composable
fun PrismChoreographyHost(
    recipe: ChoreographyRecipe = LocalPrismChoreographyRecipe.current,
    resourceLoader: (String) -> ByteArray? = { null },
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val overrideRecipe = LocalPrismChoreographyOverride.current
    val labConfig = PrismChoreographyLab.config
    val baseRecipe = overrideRecipe ?: recipe
    val effectiveRecipe = remember(baseRecipe, labConfig) {
        labConfig.applyTo(baseRecipe)
    }
    val context = LocalContext.current
    val density = LocalDensity.current.density

    val choreographer = remember(density, context) {
        PrismChoreographerState(
            recipe = effectiveRecipe,
            density = density,
            animatorScaleProvider = { readSystemAnimatorDurationScale(context) },
        )
    }
    LaunchedEffect(effectiveRecipe, labConfig) {
        choreographer.slowMotionScale = labConfig.effectiveSlowMotionScale
        choreographer.showAnchorWireframes = labConfig.effectiveShowWireframes
        choreographer.updateRecipe(effectiveRecipe)
    }
    DisposableEffect(choreographer) {
        onDispose { choreographer.cancelAll() }
    }

    CompositionLocalProvider(
        LocalPrismChoreographer provides choreographer,
        LocalPrismChoreographyRecipe provides effectiveRecipe,
    ) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .onGloballyPositioned { coords -> choreographer.updateRootCoordinates(coords) },
        ) {
            content()
            PrismChoreographyOverlay(
                choreographer = choreographer,
                resourceLoader = resourceLoader,
            )
        }
    }
}

/**
 * Tracks a composable's geometry & semantic attributes and applies live non-linear Layout Projection
 * transforms during page transitions without triggering recomposition.
 */
@Composable
fun Modifier.prismChoreographyElement(
    id: String,
    pageId: String,
    role: ChoreographyRole,
    sharedKey: String? = null,
    title: String? = null,
    subtitle: String? = null,
    iconToken: String? = null,
    cornerRadiusDp: Float = 0f,
    surfaceColor: Color = Color.Transparent,
    contentColor: Color = Color.Unspecified,
    index: Int = 0,
    count: Int = 1,
    parentId: String? = null,
): Modifier {
    val choreographer = LocalPrismChoreographer.current ?: return this
    val density = LocalDensity.current.density
    val cornerPx = cornerRadiusDp.coerceAtLeast(0f) * density

    DisposableEffect(choreographer, pageId, id) {
        onDispose { choreographer.unregisterElement(pageId, id) }
    }

    return this
        .onGloballyPositioned { coords ->
            if (!coords.isAttached) return@onGloballyPositioned
            val pos = coords.positionInRoot()
            val sz = coords.size
            if (sz.width <= 0 || sz.height <= 0) return@onGloballyPositioned
            choreographer.registerElement(
                ElementSnapshot(
                    id = id,
                    pageId = pageId,
                    role = role,
                    bounds = Rect(pos.x, pos.y, pos.x + sz.width, pos.y + sz.height),
                    sharedKey = sharedKey,
                    cornerRadiusPx = cornerPx,
                    surfaceColor = surfaceColor,
                    contentColor = contentColor,
                    title = title,
                    subtitle = subtitle,
                    iconToken = iconToken,
                    index = index,
                    count = count,
                    parentId = parentId,
                ),
            )
        }
        .graphicsLayer {
            // Read frameTick inside graphicsLayer so only the GPU draw layer invalidates per frame.
            @Suppress("UNUSED_VARIABLE")
            val tick = choreographer.frameTick
            val proj = choreographer.liveProjectionFor(pageId, id) ?: return@graphicsLayer
            translationX = proj.translationX
            translationY = proj.translationY
            scaleX = proj.scaleX
            scaleY = proj.scaleY
            alpha = proj.alpha
            transformOrigin = TransformOrigin.Center
            compositingStrategy = CompositingStrategy.ModulateAlpha
            if (proj.cornerRadiusPx > 0.5f) {
                shape = RoundedCornerShape(proj.cornerRadiusPx)
                clip = true
            }
        }
}

/**
 * Applies exact inverse-scale compensation to child content (text / icons) inside a morphing
 * parent container so typography and glyphs never stretch when aspect ratios change.
 */
@Composable
fun Modifier.prismChoreographyChild(
    pageId: String,
    parentId: String,
): Modifier {
    val choreographer = LocalPrismChoreographer.current ?: return this
    return this.graphicsLayer {
        @Suppress("UNUSED_VARIABLE")
        val tick = choreographer.frameTick
        val inv = choreographer.parentInverseScaleFor(pageId, parentId) ?: return@graphicsLayer
        scaleX = inv.first
        scaleY = inv.second
        transformOrigin = TransformOrigin.Center
    }
}

/**
 * Top-level unclipped morph overlay drawing departing surface ghosts & container crossfades
 * above all page boundaries so morphing elements are never clipped by scroll containers.
 */
@Composable
private fun PrismChoreographyOverlay(
    choreographer: PrismChoreographerState,
    resourceLoader: (String) -> ByteArray?,
) {
    val shaderName = choreographer.activeOverlayShader
    val baseModifier = Modifier
        .fillMaxSize()
        .let { m ->
            if (!shaderName.isNullOrBlank()) {
                m.prismAgslEffect(
                    shaderName = shaderName,
                    resourceLoader = resourceLoader,
                    cornerDp = 24f,
                    press = 1f,
                )
            } else {
                m
            }
        }

    Canvas(modifier = baseModifier) {
        @Suppress("UNUSED_VARIABLE")
        val tick = choreographer.frameTick
        if (!choreographer.hasActiveOverlayWork) return@Canvas

        // 1. Departing unmatched elements glide smoothly away from trigger point.
        for (exit in choreographer.activeExits) {
            val a = exit.alpha.value.coerceIn(0f, 1f)
            if (a <= 0.01f) continue
            val srcColor = exit.plan.element.surfaceColor
            if (srcColor.alpha <= 0.01f) continue
            val b = exit.plan.element.bounds
            val s = exit.scale.value.coerceIn(0.5f, 1.5f)
            val w = b.width * s
            val h = b.height * s
            val left = b.center.x - w * 0.5f + exit.tx.value
            val top = b.center.y - h * 0.5f + exit.ty.value
            val r = exit.plan.element.cornerRadiusPx.coerceAtLeast(0f) * s
            drawRoundRect(
                color = srcColor.copy(alpha = (srcColor.alpha * a * 0.65f).coerceIn(0f, 1f)),
                topLeft = Offset(left, top),
                size = Size(w, h),
                cornerRadius = CornerRadius(r, r),
            )
        }

        // 2. Matched container surface morphs bridge source -> destination surface color & corner.
        for (flight in choreographer.activeGhostMorphs) {
            val p = flight.progress.value.coerceIn(0f, 1f)
            val ghostAlpha = (1f - p).coerceIn(0f, 1f)
            if (ghostAlpha <= 0.01f) continue
            val fromColor = flight.pair.from.surfaceColor
            val toColor = flight.pair.to.surfaceColor
            if (fromColor.alpha <= 0.01f && toColor.alpha <= 0.01f) continue
            val blended = lerp(
                if (fromColor.alpha > 0.01f) fromColor else toColor,
                if (toColor.alpha > 0.01f) toColor else fromColor,
                p,
            )
            val rect = flight.currentRect(flight.liveArcOffset())
            val r = flight.corner.value.coerceAtLeast(0f)
            drawRoundRect(
                color = blended.copy(alpha = (blended.alpha * ghostAlpha * 0.85f).coerceIn(0f, 1f)),
                topLeft = rect.topLeft,
                size = rect.size,
                cornerRadius = CornerRadius(r, r),
            )
            // Subtle edge highlight during container morph peak (0 < p < 1).
            val rimAlpha = (4f * p * (1f - p) * 0.22f).coerceIn(0f, 0.25f)
            if (rimAlpha > 0.01f) {
                drawRoundRect(
                    color = Color.White.copy(alpha = rimAlpha),
                    topLeft = rect.topLeft,
                    size = rect.size,
                    cornerRadius = CornerRadius(r, r),
                    style = Stroke(width = 1.dp.toPx()),
                )
            }
        }

        // 3. Choreography Lab debug wireframes: source (cyan), target (lime), live (magenta), arc line.
        if (choreographer.showAnchorWireframes) {
            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(10.dp.toPx(), 6.dp.toPx()), 0f)
            val strokeThin = Stroke(width = 1.5.dp.toPx(), pathEffect = dashEffect)
            val strokeLive = Stroke(width = 2.dp.toPx())
            for (flight in choreographer.activeMorphFlights) {
                val src = flight.pair.from.bounds
                val dst = flight.pair.to.bounds
                val live = flight.currentRect(flight.liveArcOffset())
                val r = flight.corner.value.coerceAtLeast(0f)
                drawRoundRect(
                    color = Color(0xDD00E5FF),
                    topLeft = src.topLeft,
                    size = src.size,
                    cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx()),
                    style = strokeThin,
                )
                drawRoundRect(
                    color = Color(0xDD76FF03),
                    topLeft = dst.topLeft,
                    size = dst.size,
                    cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx()),
                    style = strokeThin,
                )
                drawLine(
                    color = Color(0xCCFFD740),
                    start = src.center,
                    end = dst.center,
                    strokeWidth = 1.5.dp.toPx(),
                )
                drawRoundRect(
                    color = Color(0xEEFF4081),
                    topLeft = live.topLeft,
                    size = live.size,
                    cornerRadius = CornerRadius(r, r),
                    style = strokeLive,
                )
            }
        }
    }
}

private fun readSystemAnimatorDurationScale(context: Context): Float =
    runCatching {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        )
    }.getOrDefault(1f)
