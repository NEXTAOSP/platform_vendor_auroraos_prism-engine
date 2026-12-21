// SPDX-License-Identifier: Apache-2.0
package org.prismengine.runtime

import androidx.compose.animation.core.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.prismengine.core.*
import kotlin.math.abs
import kotlin.math.roundToInt

class ProgrammableArchetype(
    private val pack: PrismPack,
    packageName: String? = null,
) : PrismArchetype {
    private val slice = pack.resolveForApp(packageName)
    override val recipe = slice.layout

    @Composable
    override fun Render(shell: PrismShell, modifier: Modifier) {
        val duration = slice.motion.timing.durationMs
        val opening = remember(recipe.shell, pack.manifest.id) { Animatable(0f) }
        LaunchedEffect(opening) {
            opening.animateTo(1f, tween(duration, easing = LinearEasing))
        }
        val entrance = remember(opening) { { opening.value } }
        val effects = remember(slice.motion, slice.appearance, entrance) {
            GraphEffects(slice.motion, slice.appearance, entrance)
        }
        val resourceLoader = remember(pack) { { name: String -> pack.resource(name) } }
        PrismRecipeSurface(
            shell = shell,
            recipe = recipe,
            appearance = slice.appearance,
            modifier = modifier,
            effects = effects,
            resourceLoader = resourceLoader,
            choreography = slice.choreography,
        )
    }
}

fun PackSnapshot.archetype(packageName: String? = null): PrismArchetype =
    pack?.let { ProgrammableArchetype(it, packageName) } ?: BaselineMd3eArchetype

private class PointerMotion {
    var x by mutableFloatStateOf(0f)
    var y by mutableFloatStateOf(0f)
    var dx by mutableFloatStateOf(0f)
    var dy by mutableFloatStateOf(0f)
    var vx by mutableFloatStateOf(0f)
    var vy by mutableFloatStateOf(0f)
    var down by mutableStateOf(false)
    var moved by mutableStateOf(false)
}

private class GraphEffects(
    private val motion: CompiledMotion, private val appearance: PrismAppearance, private val entrance: () -> Float,
) : RecipeEffects {
    override val clipsShape = motion.graph.maps(TransformChannel.Shape)

    @Composable
    override fun Modifier.transform(
        node: PrismNode, placement: NodePosition, progress: PageProgress?, interaction: MutableInteractionSource?,
    ): Modifier {
        val graph = motion.graph
        val pointer = remember(node.id) { PointerMotion() }
        val workspace = remember { MotionWorkspace() }
        val pressed = interaction?.collectIsPressedAsState()
        val pointerEnabled = when (node) {
            is PrismNode.Toggle -> node.enabled
            is PrismNode.Action -> node.enabled
            is PrismNode.Slider -> node.enabled
            is PrismNode.Choice -> node.enabled
            is PrismNode.Metric -> false
            is PrismNode.Custom -> false
        }
        val press by animateFloatAsState(
            if (pointerEnabled && !pointer.moved && (pointer.down || pressed?.value == true)) 1f else 0f,
            remember(motion.pressEase, motion.pressDuration) { tween(motion.pressDuration, easing = motion.pressEase.asEasing()) },
        )
        val selected by animateFloatAsState(
            if ((node as? PrismNode.Toggle)?.checked == true) 1f else 0f,
            remember(motion.selectEase, motion.selectDuration) { tween(motion.selectDuration, easing = motion.selectEase.asEasing()) },
        )
        val delayFraction = remember(motion.stagger, placement) {
            writePosition(workspace, placement)
            (motion.stagger.delayMs(workspace) / motion.timing.durationMs).coerceIn(0f, .78f)
        }
        val amplitude = remember(motion.stagger, placement) { motion.stagger.amplitude(workspace) }
        val corners = if (clipsShape) remember(appearance) {
            Array(49) { index ->
                val weight = index / 48f
                RoundedCornerShape((appearance.corner * (1f - weight) + appearance.tilePressedCorner * weight).dp)
            }
        } else null
        return then(if (pointerEnabled) Modifier.trackPointer(pointer) else Modifier).graphicsLayer {
            val offset = progress?.offset() ?: 0f
            val departing = progress?.departing() == true
            val entering = if (departing) entrance() else minOf(entrance(), 1f - abs(offset).coerceIn(0f, 1f))
            val exiting = if (departing) abs(offset).coerceIn(0f, 1f) else 0f
            val enter = ((entering - delayFraction) / (1f - delayFraction)).coerceIn(0f, 1f)
            val exit = ((exiting - delayFraction * .35f) / (1f - delayFraction * .35f)).coerceIn(0f, 1f)
            writePosition(workspace, placement)
            workspace[MotionInput.PointerX] = pointer.x
            workspace[MotionInput.PointerY] = pointer.y
            workspace[MotionInput.Press] = press
            workspace[MotionInput.Checked] = selected
            workspace[MotionInput.DragX] = pointer.dx
            workspace[MotionInput.DragY] = pointer.dy
            workspace[MotionInput.VelocityX] = pointer.vx
            workspace[MotionInput.VelocityY] = pointer.vy
            workspace[MotionInput.Time] = enter
            workspace[MotionInput.Enter] = 1f - (1f - motion.easeIn.evaluate(workspace)) * amplitude
            workspace[MotionInput.Time] = exit
            workspace[MotionInput.Exit] = motion.easeOut.evaluate(workspace) * amplitude
            workspace[MotionInput.Time] = entering
            translationX = graph.evaluate(TransformChannel.TranslationX, workspace) * density
            translationY = graph.evaluate(TransformChannel.TranslationY, workspace) * density
            scaleX = graph.evaluate(TransformChannel.ScaleX, workspace)
            scaleY = graph.evaluate(TransformChannel.ScaleY, workspace)
            alpha = graph.evaluate(TransformChannel.Alpha, workspace)
            cameraDistance = graph.evaluate(TransformChannel.CameraDistance, workspace) * density
            rotationX = graph.evaluate(TransformChannel.RotationX, workspace)
            rotationY = graph.evaluate(TransformChannel.RotationY, workspace)
            rotationZ = graph.evaluate(TransformChannel.RotationZ, workspace)
            transformOrigin = TransformOrigin(
                graph.evaluate(TransformChannel.OriginX, workspace), graph.evaluate(TransformChannel.OriginY, workspace),
            )
            compositingStrategy = CompositingStrategy.ModulateAlpha
            if (corners != null) {
                shape = corners[(graph.evaluate(TransformChannel.Shape, workspace) * 48f).roundToInt()]
                clip = true
            }
        }
    }

    @Composable
    override fun Tile(
        node: PrismNode, position: NodePosition, front: @Composable () -> Unit, back: @Composable () -> Unit,
    ) {
        val timer = motion.timing
        val flipX = motion.graph.maps(TransformChannel.FlipX)
        val flipY = motion.graph.maps(TransformChannel.FlipY)
        if (timer.livePeriodMs == 0 || (!flipX && !flipY)) {
            front()
            return
        }
        val phase = remember(node.id) { Animatable(0f) }
        val flip = remember { MotionWorkspace() }
        val curve = remember(motion.easeIn) { motion.easeIn.asEasing() }
        val startDelay = remember(motion.stagger, position) {
            writePosition(flip, position)
            motion.stagger.delayMs(flip).toLong()
        }
        LaunchedEffect(phase, timer, curve, startDelay) {
            delay(timer.livePeriodMs / 2L + startDelay)
            while (true) {
                phase.animateTo(1f, tween(timer.liveDurationMs, easing = curve))
                delay(timer.livePeriodMs / 2L)
                phase.animateTo(0f, tween(timer.liveDurationMs, easing = curve))
                delay(timer.livePeriodMs / 2L)
            }
        }
        val showFront by remember { derivedStateOf { phase.value < .5f } }
        Box(Modifier.fillMaxSize().graphicsLayer {
            flip[MotionInput.Live] = phase.value
            alpha = if (phase.value < .5f) 1f else 0f
            if (flipX) rotationX = motion.graph.evaluate(TransformChannel.FlipX, flip)
            if (flipY) rotationY = motion.graph.evaluate(TransformChannel.FlipY, flip)
            cameraDistance = motion.graph.evaluate(TransformChannel.CameraDistance, flip) * density
            compositingStrategy = CompositingStrategy.ModulateAlpha
        }.then(if (showFront) Modifier else Modifier.semantics { hideFromAccessibility() })) { front() }
        val backWorkspace = remember { MotionWorkspace() }
        SideEffect { writePosition(backWorkspace, position) }
        Box(Modifier.fillMaxSize().graphicsLayer {
            backWorkspace[MotionInput.Live] = phase.value
            alpha = if (phase.value >= .5f) 1f else 0f
            if (flipX) rotationX = motion.graph.evaluate(TransformChannel.FlipX, backWorkspace) - 180f
            if (flipY) rotationY = motion.graph.evaluate(TransformChannel.FlipY, backWorkspace) - 180f
            cameraDistance = motion.graph.evaluate(TransformChannel.CameraDistance, backWorkspace) * density
            compositingStrategy = CompositingStrategy.ModulateAlpha
        }.semantics { hideFromAccessibility() }) { back() }
    }
}

private fun writePosition(workspace: MotionWorkspace, position: NodePosition) {
    workspace[MotionInput.Index] = position.index.toFloat()
    workspace[MotionInput.Count] = position.count.toFloat()
    workspace[MotionInput.Row] = position.row.toFloat()
    workspace[MotionInput.Column] = position.column.toFloat()
}

private fun Modifier.trackPointer(state: PointerMotion) = pointerInput(state) {
    val tracker = VelocityTracker()
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val origin = down.position
        state.x = normalizedTouch(origin.x, size.width)
        state.y = normalizedTouch(origin.y, size.height)
        state.dx = 0f
        state.dy = 0f
        state.vx = 0f
        state.vy = 0f
        state.moved = false
        state.down = true
        tracker.resetTracking()
        tracker.addPosition(down.uptimeMillis, origin)
        try {
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                val delta = change.position - origin
                if (delta != Offset.Zero) {
                    state.dx = delta.x / size.width.coerceAtLeast(1)
                    state.dy = delta.y / size.height.coerceAtLeast(1)
                    tracker.addPosition(change.uptimeMillis, change.position)
                    val velocity = tracker.calculateVelocity()
                    state.vx = velocity.x / size.width.coerceAtLeast(1)
                    state.vy = velocity.y / size.height.coerceAtLeast(1)
                    if (delta.getDistanceSquared() > viewConfiguration.touchSlop * viewConfiguration.touchSlop) state.moved = true
                }
            } while (change.pressed)
        } finally {
            state.down = false
            state.dx = 0f
            state.dy = 0f
            state.vx = 0f
            state.vy = 0f
        }
    }
}

private fun MotionProgram.asEasing(): Easing {
    val workspace = MotionWorkspace()
    return Easing { time ->
        workspace[MotionInput.Time] = time
        evaluate(workspace).coerceIn(0f, 1f)
    }
}
