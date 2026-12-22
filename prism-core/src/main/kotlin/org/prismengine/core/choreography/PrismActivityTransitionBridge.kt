// SPDX-License-Identifier: Apache-2.0
package org.prismengine.core.choreography

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.Choreographer
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.window.BackEvent
import android.window.OnBackAnimationCallback
import android.window.OnBackInvokedDispatcher
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Captured source anchor metadata transferred across Activity boundaries (Compose -> View/Fragment
 * or View -> View) so the destination Activity can run a seamless Layout Projection transition.
 */
data class ActivityAnchorPayload(
    val sharedKey: String,
    val sourceBoundsOnScreen: Rect,
    val cornerRadiusPx: Float = 0f,
    val surfaceColorArgb: Int = 0,
    val contentColorArgb: Int = 0,
    val title: String? = null,
    val subtitle: String? = null,
    val iconToken: String? = null,
    val role: ChoreographyRole = ChoreographyRole.Card,
    val sourcePageId: String = "source",
    val navigationDirection: Int = 1,
    val initialVelocityX: Float = 0f,
    val initialVelocityY: Float = 0f,
    val capturedAtMs: Long = 0L,
    val unmatchedSourceSnapshots: List<ElementSnapshot> = emptyList(),
)

/**
 * Lifecycle phase of a cross-Activity [BridgeProjectionSession].
 */
enum class BridgePhase {
    Entering,
    Settled,
    PredictiveBackScrubbing,
    PredictiveBackCancelling,
    PredictiveBackReturning,
    Finished,
}

/**
 * Pure spring flight state for one unmatched View in the destination Activity.
 */
class BridgeUnmatchedFlight(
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
 * Partitions unmatched elements strictly above and below the anchor center and evaluates
 * [UnmatchedMotionSpec] (including compiled `MotionVm` expressions consuming `distRank`,
 * `distNorm`, and `navDir`).
 */
object UnmatchedPartitionPlanner {
    fun plan(
        anchorBounds: Rect,
        viewport: Rect,
        unmatchedElements: List<ElementSnapshot>,
        recipe: ChoreographyRecipe,
        direction: Int = 1,
        isExiting: Boolean = false,
    ): List<UnmatchedElementPlan> {
        if (unmatchedElements.isEmpty() || !recipe.budget.enabled) return emptyList()
        val anchorCenter = anchorBounds.center
        val dirSign = if (direction >= 0) 1f else -1f
        val viewportDiag = hypot(
            viewport.width.coerceAtLeast(1f).toDouble(),
            viewport.height.coerceAtLeast(1f).toDouble(),
        ).toFloat().coerceAtLeast(1f)

        val above = unmatchedElements
            .filter { it.center.y <= anchorCenter.y }
            .sortedBy { abs(anchorCenter.y - it.center.y) }
        val below = unmatchedElements
            .filter { it.center.y > anchorCenter.y }
            .sortedBy { abs(it.center.y - anchorCenter.y) }

        val out = ArrayList<UnmatchedElementPlan>(unmatchedElements.size)

        fun appendPartition(partition: List<ElementSnapshot>, isAbove: Boolean) {
            partition.forEachIndexed { rank, el ->
                val dist = hypot(
                    (el.center.x - anchorCenter.x).toDouble(),
                    (el.center.y - anchorCenter.y).toDouble(),
                ).toFloat()
                val distNorm = (dist / viewportDiag).coerceIn(0f, 1f)
                val ctx = ChoreographyEvalContext(
                    index = el.index,
                    count = el.count.coerceAtLeast(1),
                    distRank = rank,
                    distNorm = distNorm,
                    direction = dirSign,
                )
                val spec = when {
                    isExiting && isAbove -> recipe.exitAboveTrigger
                    isExiting && !isAbove -> recipe.exitBelowTrigger
                    else -> recipe.enterUnmatched
                }
                val rawTx = spec.resolveTranslateXDp(ctx)
                val rawTy = spec.resolveTranslateYDp(ctx)
                // For entering elements without an explicit custom Y expression, split above/below
                // symmetrically around the anchor so top items settle downward and bottom items rise.
                val resolvedTy = if (!isExiting && spec.translateYExpr == null) {
                    if (isAbove) -abs(rawTy) else abs(rawTy)
                } else {
                    rawTy
                }
                out += UnmatchedElementPlan(
                    element = el,
                    spec = spec,
                    spring = recipe.spring(spec.springName),
                    distRank = rank,
                    distNorm = distNorm,
                    delayMs = spec.resolveDelayMs(ctx),
                    translateXDp = rawTx,
                    translateYDp = resolvedTy,
                    scaleEdge = spec.resolveScaleEdge(ctx),
                    alphaEdge = spec.alphaEdge,
                )
            }
        }

        appendPartition(above, isAbove = true)
        appendPartition(below, isAbove = false)
        return out
    }
}

/**
 * Exponential moving average velocity tracker for Predictive Back gestures.
 * Computes smooth instantaneous `(velocityX, velocityY)` in px/s and `progressVelocity` in 1/s
 * for seamless momentum handoff into [SpringSolver] on gesture cancel or commit.
 */
class PredictiveBackVelocityTracker(
    private val smoothingAlpha: Float = 0.35f,
    private val maxVelocityPxPerSec: Float = 4800f,
) {
    private var lastTouchX: Float = 0f
    private var lastTouchY: Float = 0f
    private var lastProgress: Float = 0f
    private var lastTimeNanos: Long = 0L
    private var initialized: Boolean = false

    var velocityX: Float = 0f
        private set
    var velocityY: Float = 0f
        private set
    var progressVelocity: Float = 0f
        private set

    fun reset(touchX: Float, touchY: Float, progress: Float, timestampNanos: Long) {
        lastTouchX = touchX
        lastTouchY = touchY
        lastProgress = progress
        lastTimeNanos = timestampNanos
        velocityX = 0f
        velocityY = 0f
        progressVelocity = 0f
        initialized = true
    }

    fun record(touchX: Float, touchY: Float, progress: Float, timestampNanos: Long) {
        if (!initialized) {
            reset(touchX, touchY, progress, timestampNanos)
            return
        }
        val dtSec = (timestampNanos - lastTimeNanos) / 1_000_000_000f
        if (dtSec <= 1e-4f) return

        val instVx = ((touchX - lastTouchX) / dtSec).coerceIn(-maxVelocityPxPerSec, maxVelocityPxPerSec)
        val instVy = ((touchY - lastTouchY) / dtSec).coerceIn(-maxVelocityPxPerSec, maxVelocityPxPerSec)
        val instVp = ((progress - lastProgress) / dtSec).coerceIn(-12f, 12f)

        velocityX = velocityX * (1f - smoothingAlpha) + instVx * smoothingAlpha
        velocityY = velocityY * (1f - smoothingAlpha) + instVy * smoothingAlpha
        progressVelocity = progressVelocity * (1f - smoothingAlpha) + instVp * smoothingAlpha

        lastTouchX = touchX
        lastTouchY = touchY
        lastProgress = progress
        lastTimeNanos = timestampNanos
    }
}

/**
 * Pure, JVM-testable physics & layout-projection session driving one cross-Activity transition
 * (enter projection, unmatched top/bottom stagger, and Predictive Back velocity-inherited
 * interruption on both cancel and commit).
 */
class BridgeProjectionSession(
    val sourcePayload: ActivityAnchorPayload,
    val targetBoundsOnScreen: Rect,
    val targetCornerRadiusPx: Float,
    val viewport: Rect,
    val recipe: ChoreographyRecipe,
    unmatchedElements: List<ElementSnapshot>,
    private val density: Float,
) {
    var phase: BridgePhase = BridgePhase.Entering
        private set

    private val heroAction: ChoreographyAction =
        recipe.rules.firstOrNull { it.action.mode != MorphMode.TextMorph }?.action
            ?: ChoreographyAction()
    private val heroSpring: SpringTuning = recipe.spring(heroAction.springName)

    val x: SpringState = SpringState(sourcePayload.sourceBoundsOnScreen.center.x, sourcePayload.initialVelocityX)
    val y: SpringState = SpringState(sourcePayload.sourceBoundsOnScreen.center.y, sourcePayload.initialVelocityY)
    val w: SpringState = SpringState(sourcePayload.sourceBoundsOnScreen.width.coerceAtLeast(1f), 0f)
    val h: SpringState = SpringState(sourcePayload.sourceBoundsOnScreen.height.coerceAtLeast(1f), 0f)
    val corner: SpringState = SpringState(sourcePayload.cornerRadiusPx, 0f)
    val progress: SpringState = SpringState(0f, 0f)

    // Root scrub state used during Predictive Back.
    val backProgress: SpringState = SpringState(0f, 0f)
    var backSwipeEdge: Int = 0
        private set
    private val velocityTracker = PredictiveBackVelocityTracker()
    private var backStartTouchY: Float = 0f

    val unmatchedFlights: List<BridgeUnmatchedFlight>

    init {
        val plans = UnmatchedPartitionPlanner.plan(
            anchorBounds = targetBoundsOnScreen,
            viewport = viewport,
            unmatchedElements = unmatchedElements,
            recipe = recipe,
            direction = sourcePayload.navigationDirection,
            isExiting = false,
        )
        unmatchedFlights = plans.map { plan ->
            BridgeUnmatchedFlight(
                plan = plan,
                isEntering = true,
                tx = SpringState(plan.translateXDp * density),
                ty = SpringState(plan.translateYDp * density),
                scale = SpringState(plan.scaleEdge),
                alpha = SpringState(plan.alphaEdge),
            )
        }
    }

    fun currentProjectedRect(): Rect {
        val arc = if (phase == BridgePhase.Entering || phase == BridgePhase.PredictiveBackReturning) {
            val start = if (phase == BridgePhase.PredictiveBackReturning) {
                targetBoundsOnScreen.center
            } else {
                sourcePayload.sourceBoundsOnScreen.center
            }
            val end = if (phase == BridgePhase.PredictiveBackReturning) {
                sourcePayload.sourceBoundsOnScreen.center
            } else {
                targetBoundsOnScreen.center
            }
            LayoutProjectionMath.arcOffset(
                start = start,
                end = end,
                progress = progress.value,
                path = heroAction.path,
                curvature = heroAction.arcCurvature,
            )
        } else {
            Offset.Zero
        }
        val halfW = (w.value * 0.5f).coerceAtLeast(0.5f)
        val halfH = (h.value * 0.5f).coerceAtLeast(0.5f)
        val cx = x.value + arc.x
        val cy = y.value + arc.y
        return Rect(cx - halfW, cy - halfH, cx + halfW, cy + halfH)
    }

    fun currentProjection(): ProjectionTransform {
        val currentRect = currentProjectedRect()
        val p = progress.value.coerceIn(0f, 1f)
        val alpha = when (phase) {
            BridgePhase.PredictiveBackReturning -> (1f - p * 0.85f).coerceIn(0.15f, 1f)
            else -> 1f
        }
        return LayoutProjectionMath.project(
            current = currentRect,
            target = targetBoundsOnScreen,
            cornerRadiusPx = corner.value,
            alpha = alpha,
            progress = p,
            compensateChildren = heroAction.scaleContentCompensated,
        )
    }

    /**
     * Interrupts any in-flight enter projection and begins live Predictive Back scrubbing while
     * preserving the current visual rect and spring velocity.
     */
    fun onPredictiveBackStarted(
        touchX: Float,
        touchY: Float,
        swipeEdge: Int,
        timestampNanos: Long = System.nanoTime(),
    ) {
        if (phase == BridgePhase.Finished) return
        val liveRect = currentProjectedRect()
        x.value = liveRect.center.x
        y.value = liveRect.center.y
        w.value = liveRect.width
        h.value = liveRect.height
        backSwipeEdge = swipeEdge
        backStartTouchY = touchY
        velocityTracker.reset(touchX, touchY, 0f, timestampNanos)
        backProgress.value = 0f
        backProgress.velocity = 0f
        phase = BridgePhase.PredictiveBackScrubbing
    }

    /**
     * Updates live scrub geometry & velocity estimate during a Predictive Back drag.
     */
    fun onPredictiveBackProgressed(
        gestureProgress: Float,
        touchX: Float,
        touchY: Float,
        swipeEdge: Int,
        timestampNanos: Long = System.nanoTime(),
    ) {
        if (phase != BridgePhase.PredictiveBackScrubbing) {
            onPredictiveBackStarted(touchX, touchY, swipeEdge, timestampNanos)
        }
        val clamped = gestureProgress.coerceIn(0f, 1f)
        backSwipeEdge = swipeEdge
        velocityTracker.record(touchX, touchY, clamped, timestampNanos)
        backProgress.value = clamped
        backProgress.velocity = velocityTracker.progressVelocity

        val pull = clamped * 0.28f
        val edgeSign = if (swipeEdge == 0) 1f else -1f
        val dragOffsetY = ((touchY - backStartTouchY) * 0.14f).coerceIn(-64f * density, 64f * density)
        val targetCx = targetBoundsOnScreen.center.x +
            (sourcePayload.sourceBoundsOnScreen.center.x - targetBoundsOnScreen.center.x) * pull +
            edgeSign * clamped * 28f * density
        val targetCy = targetBoundsOnScreen.center.y +
            (sourcePayload.sourceBoundsOnScreen.center.y - targetBoundsOnScreen.center.y) * pull +
            dragOffsetY
        val scrubScale = 1f - clamped * 0.10f

        x.value = targetCx
        y.value = targetCy
        w.value = targetBoundsOnScreen.width * scrubScale
        h.value = targetBoundsOnScreen.height * scrubScale
        corner.value = targetCornerRadiusPx + (28f * density - targetCornerRadiusPx) * clamped
        x.velocity = velocityTracker.velocityX * 0.65f
        y.velocity = velocityTracker.velocityY * 0.65f
    }

    /**
     * Cancels Predictive Back and launches a spring back to the destination resting state,
     * inheriting the exact release velocity.
     */
    fun onPredictiveBackCancelled() {
        if (phase != BridgePhase.PredictiveBackScrubbing) return
        x.velocity = velocityTracker.velocityX * 0.65f
        y.velocity = velocityTracker.velocityY * 0.65f
        backProgress.velocity = velocityTracker.progressVelocity
        phase = BridgePhase.PredictiveBackCancelling
    }

    /**
     * Commits Predictive Back and launches the return Layout Projection flight back to
     * [ActivityAnchorPayload.sourceBoundsOnScreen], inheriting the gesture release velocity.
     */
    fun onPredictiveBackCommitted() {
        val liveRect = currentProjectedRect()
        x.value = liveRect.center.x
        y.value = liveRect.center.y
        w.value = liveRect.width
        h.value = liveRect.height
        if (phase == BridgePhase.PredictiveBackScrubbing) {
            x.velocity = velocityTracker.velocityX * 0.85f
            y.velocity = velocityTracker.velocityY * 0.85f
        }
        progress.value = 0f
        progress.velocity = abs(velocityTracker.progressVelocity).coerceIn(0f, 4f)
        phase = BridgePhase.PredictiveBackReturning
    }

    /**
     * Advances the active phase by [dtSec] scaled by [slowMotionScale].
     * Returns `true` when the active animation has settled or finished.
     */
    fun step(dtSec: Float, slowMotionScale: Float = 1f): Boolean {
        val scaledDt = (dtSec / slowMotionScale.coerceIn(0.25f, 8f)).coerceIn(1f / 240f, 0.05f)
        return when (phase) {
            BridgePhase.Entering -> {
                val sx = SpringSolver.step(x, targetBoundsOnScreen.center.x, heroSpring, scaledDt)
                val sy = SpringSolver.step(y, targetBoundsOnScreen.center.y, heroSpring, scaledDt)
                val sw = SpringSolver.step(w, targetBoundsOnScreen.width, heroSpring, scaledDt)
                val sh = SpringSolver.step(h, targetBoundsOnScreen.height, heroSpring, scaledDt)
                val sc = SpringSolver.step(corner, targetCornerRadiusPx, heroSpring, scaledDt)
                val spr = SpringSolver.step(progress, 1f, heroSpring, scaledDt, posEpsilon = 0.002f, velEpsilon = 0.01f)
                var unmatchedSettled = true
                for (flight in unmatchedFlights) {
                    if (!flight.settled && !flight.step(scaledDt, density)) {
                        unmatchedSettled = false
                    }
                }
                val done = sx && sy && sw && sh && sc && spr && unmatchedSettled
                if (done) phase = BridgePhase.Settled
                done
            }

            BridgePhase.PredictiveBackCancelling -> {
                val sx = SpringSolver.step(x, targetBoundsOnScreen.center.x, heroSpring, scaledDt)
                val sy = SpringSolver.step(y, targetBoundsOnScreen.center.y, heroSpring, scaledDt)
                val sw = SpringSolver.step(w, targetBoundsOnScreen.width, heroSpring, scaledDt)
                val sh = SpringSolver.step(h, targetBoundsOnScreen.height, heroSpring, scaledDt)
                val sc = SpringSolver.step(corner, targetCornerRadiusPx, heroSpring, scaledDt)
                val sb = SpringSolver.step(backProgress, 0f, heroSpring, scaledDt, posEpsilon = 0.002f, velEpsilon = 0.01f)
                val done = sx && sy && sw && sh && sc && sb
                if (done) phase = BridgePhase.Settled
                done
            }

            BridgePhase.PredictiveBackReturning -> {
                val dismissSpring = recipe.spring("dismiss")
                val src = sourcePayload.sourceBoundsOnScreen
                val sx = SpringSolver.step(x, src.center.x, dismissSpring, scaledDt)
                val sy = SpringSolver.step(y, src.center.y, dismissSpring, scaledDt)
                val sw = SpringSolver.step(w, src.width.coerceAtLeast(1f), dismissSpring, scaledDt)
                val sh = SpringSolver.step(h, src.height.coerceAtLeast(1f), dismissSpring, scaledDt)
                val sc = SpringSolver.step(corner, sourcePayload.cornerRadiusPx, dismissSpring, scaledDt)
                val spr = SpringSolver.step(progress, 1f, dismissSpring, scaledDt, posEpsilon = 0.005f, velEpsilon = 0.02f)
                val done = sx && sy && sw && sh && sc && spr
                if (done) phase = BridgePhase.Finished
                done
            }

            BridgePhase.PredictiveBackScrubbing -> false
            BridgePhase.Settled, BridgePhase.Finished -> true
        }
    }
}

/**
 * Handle returned by [PrismActivityTransitionBridge.attachDestination] so host Activities can
 * trigger return choreography programmatically or detach callbacks cleanly in `onDestroy`.
 */
class PrismActivityBridgeHandle internal constructor(
    private val onFinishReturn: () -> Boolean,
    private val onDetach: () -> Unit,
) {
    fun finishWithReturnTransition(): Boolean = onFinishReturn()

    fun detach() = onDetach()
}

/**
 * Cross-Activity / Compose-to-View-and-Fragment choreography bridge (Phase 2).
 */
object PrismActivityTransitionBridge {
    const val EXTRA_PRISM_TRANSITION_TOKEN = "org.prismengine.choreography.TRANSITION_TOKEN"
    const val EXTRA_PRISM_SHARED_KEY = "org.prismengine.choreography.SHARED_KEY"
    const val EXTRA_PRISM_NAV_DIR = "org.prismengine.choreography.NAV_DIR"

    private const val PAYLOAD_TTL_MS = 3_500L
    private const val MAX_PENDING_PAYLOADS = 16

    private val tokenSeq = AtomicLong(1L)
    private val pendingPayloads = ConcurrentHashMap<String, ActivityAnchorPayload>()

    fun suppressSystemActivityTransition(activity: Activity, isOpen: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val overrideType = if (isOpen) {
                Activity.OVERRIDE_TRANSITION_OPEN
            } else {
                Activity.OVERRIDE_TRANSITION_CLOSE
            }
            activity.overrideActivityTransition(overrideType, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            activity.overridePendingTransition(0, 0)
        }
    }

    fun captureViewAnchor(
        view: View,
        sharedKey: String,
        role: ChoreographyRole = ChoreographyRole.Card,
        title: String? = null,
        subtitle: String? = null,
        iconToken: String? = null,
        sourcePageId: String = "view_source",
        navigationDirection: Int = 1,
    ): ActivityAnchorPayload {
        val loc = IntArray(2)
        view.getLocationOnScreen(loc)
        val rect = Rect(
            left = loc[0].toFloat(),
            top = loc[1].toFloat(),
            right = (loc[0] + view.width.coerceAtLeast(1)).toFloat(),
            bottom = (loc[1] + view.height.coerceAtLeast(1)).toFloat(),
        )
        return ActivityAnchorPayload(
            sharedKey = sharedKey,
            sourceBoundsOnScreen = rect,
            cornerRadiusPx = extractCornerRadiusPx(view),
            surfaceColorArgb = extractBackgroundColorArgb(view),
            title = title,
            subtitle = subtitle,
            iconToken = iconToken,
            role = role,
            sourcePageId = sourcePageId,
            navigationDirection = navigationDirection,
            capturedAtMs = SystemClock.uptimeMillis(),
        )
    }

    fun captureComposeAnchor(
        boundsInRoot: Rect,
        rootView: View?,
        sharedKey: String,
        cornerRadiusPx: Float = 0f,
        surfaceColor: Color = Color.Transparent,
        contentColor: Color = Color.Unspecified,
        title: String? = null,
        subtitle: String? = null,
        iconToken: String? = null,
        role: ChoreographyRole = ChoreographyRole.Card,
        sourcePageId: String = "compose_source",
        navigationDirection: Int = 1,
    ): ActivityAnchorPayload {
        val screenRect = if (rootView != null) {
            val loc = IntArray(2)
            rootView.getLocationOnScreen(loc)
            boundsInRoot.translate(loc[0].toFloat(), loc[1].toFloat())
        } else {
            boundsInRoot
        }
        return ActivityAnchorPayload(
            sharedKey = sharedKey,
            sourceBoundsOnScreen = screenRect,
            cornerRadiusPx = cornerRadiusPx,
            surfaceColorArgb = if (surfaceColor.alpha > 0.01f) surfaceColor.toArgb() else 0,
            contentColorArgb = if (contentColor != Color.Unspecified) contentColor.toArgb() else 0,
            title = title,
            subtitle = subtitle,
            iconToken = iconToken,
            role = role,
            sourcePageId = sourcePageId,
            navigationDirection = navigationDirection,
            capturedAtMs = SystemClock.uptimeMillis(),
        )
    }

    fun prepareLaunch(
        sourceActivity: Activity,
        intent: Intent,
        payload: ActivityAnchorPayload,
    ): String {
        pruneExpiredPayloads()
        val token = "prism_tx_${tokenSeq.getAndIncrement()}"
        val stamped = if (payload.capturedAtMs > 0L) payload else payload.copy(capturedAtMs = SystemClock.uptimeMillis())
        pendingPayloads[token] = stamped
        intent.putExtra(EXTRA_PRISM_TRANSITION_TOKEN, token)
        intent.putExtra(EXTRA_PRISM_SHARED_KEY, payload.sharedKey)
        intent.putExtra(EXTRA_PRISM_NAV_DIR, payload.navigationDirection)
        suppressSystemActivityTransition(sourceActivity, isOpen = true)
        return token
    }

    fun launchActivity(
        sourceActivity: Activity,
        intent: Intent,
        payload: ActivityAnchorPayload,
    ) {
        prepareLaunch(sourceActivity, intent, payload)
        sourceActivity.startActivity(intent)
        suppressSystemActivityTransition(sourceActivity, isOpen = true)
    }

    fun attachDestination(
        activity: Activity,
        sharedKey: String? = null,
        targetViewFinder: ((View) -> View?)? = null,
        recipeProvider: () -> ChoreographyRecipe = { ChoreographyPresets.FluidMorph },
        enablePredictiveBack: Boolean = true,
    ): PrismActivityBridgeHandle {
        val intent = activity.intent
        val token = intent?.getStringExtra(EXTRA_PRISM_TRANSITION_TOKEN)
        val resolvedSharedKey = sharedKey ?: intent?.getStringExtra(EXTRA_PRISM_SHARED_KEY)
        val payload = consumePayload(token, resolvedSharedKey)
            ?: return PrismActivityBridgeHandle(onFinishReturn = { false }, onDetach = {})

        val labConfig = PrismChoreographyLab.currentConfig()
        val effectiveRecipe = labConfig.applyTo(recipeProvider())
        val systemScale = readAnimatorScale(activity)
        val effectiveScale = labConfig.effectiveDurationScale(systemScale)
        if (!effectiveRecipe.budget.enabled || effectiveScale <= 0.01f) {
            return PrismActivityBridgeHandle(onFinishReturn = { false }, onDetach = {})
        }

        suppressSystemActivityTransition(activity, isOpen = true)

        val decorView = activity.window?.decorView as? ViewGroup
            ?: return PrismActivityBridgeHandle(onFinishReturn = { false }, onDetach = {})
        val density = activity.resources.displayMetrics.density
        val mainHandler = Handler(Looper.getMainLooper())

        val runner = DestinationBridgeRunner(
            activity = activity,
            decorView = decorView,
            payload = payload,
            recipe = effectiveRecipe,
            labConfig = labConfig,
            systemAnimatorScale = systemScale,
            density = density,
            targetViewFinder = targetViewFinder,
            mainHandler = mainHandler,
            enablePredictiveBack = enablePredictiveBack,
        )
        runner.start()

        return PrismActivityBridgeHandle(
            onFinishReturn = { runner.triggerReturnAndFinish() },
            onDetach = { runner.detach() },
        )
    }

    internal fun consumePayload(token: String?, sharedKey: String?): ActivityAnchorPayload? {
        pruneExpiredPayloads()
        val now = SystemClock.uptimeMillis()
        if (!token.isNullOrBlank()) {
            val hit = pendingPayloads.remove(token)
            if (hit != null && (now - hit.capturedAtMs) <= PAYLOAD_TTL_MS) {
                return hit
            }
        }
        if (!sharedKey.isNullOrBlank()) {
            val matchEntry = pendingPayloads.entries.firstOrNull { (_, v) ->
                v.sharedKey == sharedKey && (now - v.capturedAtMs) <= PAYLOAD_TTL_MS
            }
            if (matchEntry != null) {
                return pendingPayloads.remove(matchEntry.key)
            }
        }
        return null
    }

    private fun pruneExpiredPayloads() {
        val now = SystemClock.uptimeMillis()
        val iter = pendingPayloads.entries.iterator()
        while (iter.hasNext()) {
            val entry = iter.next()
            if ((now - entry.value.capturedAtMs) > PAYLOAD_TTL_MS || pendingPayloads.size > MAX_PENDING_PAYLOADS) {
                iter.remove()
            }
        }
    }

    private fun extractCornerRadiusPx(view: View): Float {
        val bg = view.background
        if (bg is GradientDrawable) {
            return runCatching { bg.cornerRadius }.getOrDefault(0f).coerceAtLeast(0f)
        }
        return 0f
    }

    private fun extractBackgroundColorArgb(view: View): Int {
        return when (val bg = view.background) {
            is ColorDrawable -> bg.color
            is GradientDrawable -> runCatching { bg.color?.defaultColor ?: 0 }.getOrDefault(0)
            else -> 0
        }
    }

    private fun readAnimatorScale(context: Context): Float =
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            )
        }.getOrDefault(1f)
}

private class DestinationBridgeRunner(
    private val activity: Activity,
    private val decorView: ViewGroup,
    private val payload: ActivityAnchorPayload,
    private val recipe: ChoreographyRecipe,
    private val labConfig: ChoreographyLabConfig,
    private val systemAnimatorScale: Float,
    private val density: Float,
    private val targetViewFinder: ((View) -> View?)?,
    private val mainHandler: Handler,
    private val enablePredictiveBack: Boolean,
) : Choreographer.FrameCallback {

    private var anchorView: View? = null
    private var unmatchedViews: Map<String, View> = emptyMap()
    private var session: BridgeProjectionSession? = null
    private var overlayView: BridgeOverlayView? = null
    private var preDrawListener: ViewTreeObserver.OnPreDrawListener? = null
    private var timeoutRunnable: Runnable? = null
    private var frameLoopRunning: Boolean = false
    private var lastFrameNanos: Long = 0L
    private var detached: Boolean = false
    private var backCallback: Any? = null

    fun start() {
        val contentRoot = decorView.findViewById<View>(android.R.id.content) ?: decorView
        val vto = decorView.viewTreeObserver
        val listener = object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                removePreDrawListener()
                if (!detached) {
                    beginEnterProjection(contentRoot)
                }
                return true
            }
        }
        preDrawListener = listener
        vto.addOnPreDrawListener(listener)

        val timeoutMs = recipe.budget.captureTimeoutMs.coerceIn(16L, 64L)
        val guard = Runnable {
            if (preDrawListener != null) {
                removePreDrawListener()
                if (!detached) beginEnterProjection(contentRoot)
            }
        }
        timeoutRunnable = guard
        mainHandler.postDelayed(guard, timeoutMs)

        if (enablePredictiveBack) {
            registerPredictiveBack()
        }
    }

    private fun removePreDrawListener() {
        timeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        timeoutRunnable = null
        val listener = preDrawListener ?: return
        preDrawListener = null
        val vto = decorView.viewTreeObserver
        if (vto.isAlive) {
            vto.removeOnPreDrawListener(listener)
        }
    }

    private fun beginEnterProjection(contentRoot: View) {
        val resolvedAnchor = resolveTargetAnchor(contentRoot)
        anchorView = resolvedAnchor

        val decorLoc = IntArray(2)
        decorView.getLocationOnScreen(decorLoc)
        val viewport = Rect(
            left = decorLoc[0].toFloat(),
            top = decorLoc[1].toFloat(),
            right = (decorLoc[0] + decorView.width.coerceAtLeast(1)).toFloat(),
            bottom = (decorLoc[1] + decorView.height.coerceAtLeast(1)).toFloat(),
        )

        val targetBounds = if (resolvedAnchor != null && resolvedAnchor.width > 0 && resolvedAnchor.height > 0) {
            screenRectOf(resolvedAnchor)
        } else {
            viewport
        }
        val targetCorner = (resolvedAnchor?.background as? GradientDrawable)?.let {
            runCatching { it.cornerRadius }.getOrDefault(0f)
        } ?: 0f

        val unmatchedMap = LinkedHashMap<String, View>()
        val unmatchedSnapshots = collectUnmatchedViews(
            root = contentRoot,
            anchor = resolvedAnchor,
            viewport = viewport,
            maxElements = recipe.budget.maxTrackedElements.coerceIn(4, 32),
            outViews = unmatchedMap,
        )
        unmatchedViews = unmatchedMap

        val created = BridgeProjectionSession(
            sourcePayload = payload,
            targetBoundsOnScreen = targetBounds,
            targetCornerRadiusPx = targetCorner,
            viewport = viewport,
            recipe = recipe,
            unmatchedElements = unmatchedSnapshots,
            density = density,
        )
        session = created

        ensureOverlay(decorLoc[0].toFloat(), decorLoc[1].toFloat())
        applyCurrentTransforms()
        startFrameLoop()
    }

    private fun resolveTargetAnchor(contentRoot: View): View? {
        targetViewFinder?.invoke(contentRoot)?.let { return it }
        if (payload.sharedKey.isNotBlank()) {
            findByTransitionName(contentRoot, payload.sharedKey)?.let { return it }
        }
        return (contentRoot as? ViewGroup)?.getChildAt(0) ?: contentRoot
    }

    private fun findByTransitionName(view: View, key: String): View? {
        if (view.transitionName == key) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                val found = findByTransitionName(view.getChildAt(i), key)
                if (found != null) return found
            }
        }
        return null
    }

    private fun collectUnmatchedViews(
        root: View,
        anchor: View?,
        viewport: Rect,
        maxElements: Int,
        outViews: MutableMap<String, View>,
    ): List<ElementSnapshot> {
        val result = ArrayList<ElementSnapshot>()
        val queue = ArrayDeque<View>()
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                queue.addLast(root.getChildAt(i))
            }
        }
        var idx = 0
        while (queue.isNotEmpty() && result.size < maxElements) {
            val v = queue.removeFirst()
            if (v === anchor || v.visibility != View.VISIBLE || v.width <= 0 || v.height <= 0) continue
            val r = screenRectOf(v)
            if (!r.overlaps(viewport)) continue
            val isFullScreenWrapper = v is ViewGroup &&
                v.childCount > 1 &&
                r.width >= viewport.width * 0.85f &&
                r.height >= viewport.height * 0.65f
            if (isFullScreenWrapper) {
                for (i in 0 until v.childCount) {
                    queue.addLast(v.getChildAt(i))
                }
                continue
            }
            val id = "dest_view_${idx++}"
            outViews[id] = v
            result += ElementSnapshot(
                id = id,
                pageId = "dest",
                role = ChoreographyRole.Row,
                bounds = r,
                index = result.size,
                count = maxElements,
            )
        }
        return result
    }

    private fun ensureOverlay(decorOffsetX: Float, decorOffsetY: Float) {
        if (overlayView != null) return
        val overlay = BridgeOverlayView(activity, decorOffsetX, decorOffsetY, density)
        decorView.addView(
            overlay,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
        )
        overlayView = overlay
    }

    private fun startFrameLoop() {
        if (frameLoopRunning || detached) return
        frameLoopRunning = true
        lastFrameNanos = 0L
        Choreographer.getInstance().postFrameCallback(this)
    }

    private fun stopFrameLoop() {
        if (!frameLoopRunning) return
        frameLoopRunning = false
        Choreographer.getInstance().removeFrameCallback(this)
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (detached) {
            frameLoopRunning = false
            return
        }
        val activeSession = session ?: run {
            frameLoopRunning = false
            return
        }
        val dtSec = if (lastFrameNanos == 0L) {
            1f / 120f
        } else {
            ((frameTimeNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(1f / 240f, 0.05f)
        }
        lastFrameNanos = frameTimeNanos

        val liveLab = PrismChoreographyLab.currentConfig()
        val effectiveSlowMo = (systemAnimatorScale.coerceAtLeast(0.1f) * liveLab.effectiveSlowMotionScale)
            .coerceIn(0.25f, 8f)
        val settled = activeSession.step(dtSec, slowMotionScale = effectiveSlowMo)
        applyCurrentTransforms()

        if (settled) {
            frameLoopRunning = false
            when (activeSession.phase) {
                BridgePhase.Settled -> {
                    resetViewTransforms()
                    removeOverlay()
                }
                BridgePhase.Finished -> {
                    removeOverlay()
                    PrismActivityTransitionBridge.suppressSystemActivityTransition(activity, isOpen = false)
                    if (!activity.isFinishing && !activity.isDestroyed) {
                        activity.finish()
                        PrismActivityTransitionBridge.suppressSystemActivityTransition(activity, isOpen = false)
                    }
                }
                else -> Unit
            }
        } else {
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    private fun applyCurrentTransforms() {
        val activeSession = session ?: return
        val proj = activeSession.currentProjection()
        val target = anchorView
        if (target != null) {
            target.pivotX = target.width * 0.5f
            target.pivotY = target.height * 0.5f
            target.translationX = proj.translationX
            target.translationY = proj.translationY
            target.scaleX = proj.scaleX
            target.scaleY = proj.scaleY
            target.alpha = proj.alpha

            if (target is ViewGroup && (abs(proj.inverseScaleX - 1f) > 0.002f || abs(proj.inverseScaleY - 1f) > 0.002f)) {
                for (i in 0 until target.childCount) {
                    val child = target.getChildAt(i)
                    child.pivotX = child.width * 0.5f
                    child.pivotY = child.height * 0.5f
                    child.scaleX = proj.inverseScaleX
                    child.scaleY = proj.inverseScaleY
                }
            }
        }

        if (activeSession.phase == BridgePhase.Entering) {
            for (flight in activeSession.unmatchedFlights) {
                val view = unmatchedViews[flight.plan.element.id] ?: continue
                view.translationX = flight.tx.value
                view.translationY = flight.ty.value
                val s = flight.scale.value.coerceIn(0.5f, 1.5f)
                view.scaleX = s
                view.scaleY = s
                view.alpha = flight.alpha.value.coerceIn(0f, 1f)
            }
        }

        val showWireframes = PrismChoreographyLab.currentConfig().effectiveShowWireframes || labConfig.effectiveShowWireframes
        overlayView?.updateState(
            sourceRect = activeSession.sourcePayload.sourceBoundsOnScreen,
            targetRect = activeSession.targetBoundsOnScreen,
            liveRect = activeSession.currentProjectedRect(),
            cornerRadiusPx = activeSession.corner.value,
            surfaceColorArgb = activeSession.sourcePayload.surfaceColorArgb,
            progress = activeSession.progress.value,
            showWireframes = showWireframes,
            isReturning = activeSession.phase == BridgePhase.PredictiveBackReturning,
        )
    }

    private fun resetViewTransforms() {
        val target = anchorView
        if (target != null) {
            target.translationX = 0f
            target.translationY = 0f
            target.scaleX = 1f
            target.scaleY = 1f
            target.alpha = 1f
            if (target is ViewGroup) {
                for (i in 0 until target.childCount) {
                    val child = target.getChildAt(i)
                    child.scaleX = 1f
                    child.scaleY = 1f
                }
            }
        }
        for (view in unmatchedViews.values) {
            view.translationX = 0f
            view.translationY = 0f
            view.scaleX = 1f
            view.scaleY = 1f
            view.alpha = 1f
        }
    }

    private fun removeOverlay() {
        val ov = overlayView ?: return
        overlayView = null
        decorView.removeView(ov)
    }

    fun triggerReturnAndFinish(): Boolean {
        val activeSession = session ?: return false
        if (detached || activeSession.phase == BridgePhase.Finished) return false
        val decorLoc = IntArray(2)
        decorView.getLocationOnScreen(decorLoc)
        ensureOverlay(decorLoc[0].toFloat(), decorLoc[1].toFloat())
        activeSession.onPredictiveBackCommitted()
        startFrameLoop()
        return true
    }

    private fun registerPredictiveBack() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
        val callback = object : OnBackAnimationCallback {
            override fun onBackStarted(backEvent: BackEvent) {
                val activeSession = session ?: return
                stopFrameLoop()
                val decorLoc = IntArray(2)
                decorView.getLocationOnScreen(decorLoc)
                ensureOverlay(decorLoc[0].toFloat(), decorLoc[1].toFloat())
                activeSession.onPredictiveBackStarted(
                    touchX = backEvent.touchX,
                    touchY = backEvent.touchY,
                    swipeEdge = backEvent.swipeEdge,
                    timestampNanos = System.nanoTime(),
                )
                applyCurrentTransforms()
            }

            override fun onBackProgressed(backEvent: BackEvent) {
                val activeSession = session ?: return
                activeSession.onPredictiveBackProgressed(
                    gestureProgress = backEvent.progress,
                    touchX = backEvent.touchX,
                    touchY = backEvent.touchY,
                    swipeEdge = backEvent.swipeEdge,
                    timestampNanos = System.nanoTime(),
                )
                applyCurrentTransforms()
            }

            override fun onBackCancelled() {
                val activeSession = session ?: return
                activeSession.onPredictiveBackCancelled()
                startFrameLoop()
            }

            override fun onBackInvoked() {
                if (!triggerReturnAndFinish()) {
                    activity.finish()
                }
            }
        }
        backCallback = callback
        runCatching {
            activity.onBackInvokedDispatcher.registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                callback,
            )
        }
    }

    fun detach() {
        detached = true
        removePreDrawListener()
        stopFrameLoop()
        resetViewTransforms()
        removeOverlay()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val cb = backCallback as? OnBackAnimationCallback
            if (cb != null) {
                runCatching { activity.onBackInvokedDispatcher.unregisterOnBackInvokedCallback(cb) }
            }
        }
        backCallback = null
    }

    private fun screenRectOf(view: View): Rect {
        val loc = IntArray(2)
        view.getLocationOnScreen(loc)
        return Rect(
            left = loc[0].toFloat(),
            top = loc[1].toFloat(),
            right = (loc[0] + view.width.coerceAtLeast(1)).toFloat(),
            bottom = (loc[1] + view.height.coerceAtLeast(1)).toFloat(),
        )
    }
}

private class BridgeOverlayView(
    context: Context,
    private val decorOffsetX: Float,
    private val decorOffsetY: Float,
    density: Float,
) : View(context) {
    private var sourceRect: Rect? = null
    private var targetRect: Rect? = null
    private var liveRect: Rect? = null
    private var cornerRadiusPx: Float = 0f
    private var surfaceColorArgb: Int = 0
    private var progress: Float = 0f
    private var showWireframes: Boolean = false
    private var isReturning: Boolean = false

    private val tmpRectF = RectF()
    private val ghostPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val sourceStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
        color = AndroidColor.argb(220, 0, 229, 255)
        pathEffect = DashPathEffect(floatArrayOf(10f * density, 6f * density), 0f)
    }
    private val targetStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
        color = AndroidColor.argb(220, 118, 255, 3)
        pathEffect = DashPathEffect(floatArrayOf(10f * density, 6f * density), 0f)
    }
    private val liveStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f * density
        color = AndroidColor.argb(240, 255, 64, 129)
    }
    private val trajectoryPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
        color = AndroidColor.argb(200, 255, 215, 64)
    }

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun updateState(
        sourceRect: Rect,
        targetRect: Rect,
        liveRect: Rect,
        cornerRadiusPx: Float,
        surfaceColorArgb: Int,
        progress: Float,
        showWireframes: Boolean,
        isReturning: Boolean,
    ) {
        this.sourceRect = sourceRect
        this.targetRect = targetRect
        this.liveRect = liveRect
        this.cornerRadiusPx = cornerRadiusPx
        this.surfaceColorArgb = surfaceColorArgb
        this.progress = progress
        this.showWireframes = showWireframes
        this.isReturning = isReturning
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val live = liveRect ?: return
        val p = progress.coerceIn(0f, 1f)
        val ghostAlpha = if (isReturning) p else (1f - p)
        if (surfaceColorArgb != 0 && ghostAlpha > 0.02f) {
            val baseAlpha = AndroidColor.alpha(surfaceColorArgb)
            val resolvedAlpha = (baseAlpha * ghostAlpha * 0.72f).toInt().coerceIn(0, 255)
            ghostPaint.color = AndroidColor.argb(
                resolvedAlpha,
                AndroidColor.red(surfaceColorArgb),
                AndroidColor.green(surfaceColorArgb),
                AndroidColor.blue(surfaceColorArgb),
            )
            setLocalRectF(live)
            canvas.drawRoundRect(tmpRectF, cornerRadiusPx, cornerRadiusPx, ghostPaint)
        }

        if (!showWireframes) return
        sourceRect?.let { src ->
            setLocalRectF(src)
            canvas.drawRoundRect(tmpRectF, 8f, 8f, sourceStrokePaint)
        }
        targetRect?.let { dst ->
            setLocalRectF(dst)
            canvas.drawRoundRect(tmpRectF, 8f, 8f, targetStrokePaint)
        }
        if (sourceRect != null && targetRect != null) {
            val sc = sourceRect!!.center
            val dc = targetRect!!.center
            canvas.drawLine(
                sc.x - decorOffsetX,
                sc.y - decorOffsetY,
                dc.x - decorOffsetX,
                dc.y - decorOffsetY,
                trajectoryPaint,
            )
        }
        setLocalRectF(live)
        canvas.drawRoundRect(tmpRectF, cornerRadiusPx, cornerRadiusPx, liveStrokePaint)
    }

    private fun setLocalRectF(rect: Rect) {
        tmpRectF.set(
            rect.left - decorOffsetX,
            rect.top - decorOffsetY,
            rect.right - decorOffsetX,
            rect.bottom - decorOffsetY,
        )
    }
}
