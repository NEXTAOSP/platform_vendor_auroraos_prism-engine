// SPDX-License-Identifier: Apache-2.0
package org.prismengine.core

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import org.prismengine.core.choreography.ChoreographyRole
import org.prismengine.core.choreography.LocalPrismChoreographer
import org.prismengine.core.choreography.prismChoreographyChild
import org.prismengine.core.choreography.prismChoreographyElement

data class NodePosition(val index: Int, val count: Int, val row: Int, val column: Int)

interface PageProgress {
    fun offset(): Float
    fun departing(): Boolean
}

interface RecipeEffects {
    val clipsShape: Boolean get() = false

    @Composable
    fun Modifier.transform(
        node: PrismNode, placement: NodePosition, progress: PageProgress?, interaction: MutableInteractionSource?,
    ): Modifier = this

    @Composable
    fun Tile(
        node: PrismNode, position: NodePosition, front: @Composable () -> Unit, back: @Composable () -> Unit,
    ) = front()
}

object ExpressiveEffects : RecipeEffects

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SemanticNode(
    node: PrismNode, tree: SlotTree, appearance: PrismAppearance, modifier: Modifier,
    position: NodePosition, progress: PageProgress?, effects: RecipeEffects,
    tile: Boolean = false, shape: RoundedCornerShape = RoundedCornerShape(appearance.corner.dp),
    controlStyle: ControlStyle = ControlStyle.Expressive,
    controlRecipe: ControlRecipe? = null,
    surfaceShader: String? = null,
    resourceLoader: (String) -> ByteArray? = { null },
    pageId: String = "root",
    ghostSurfaceColor: Color = Color.Transparent,
    cornerRadiusDp: Float = appearance.corner,
) {
    val interaction = if (node is PrismNode.Action || node is PrismNode.Toggle) remember { MutableInteractionSource() } else null
    val checked = (node as? PrismNode.Toggle)?.checked == true
    val colors = MaterialTheme.colorScheme
    val choreographer = LocalPrismChoreographer.current
    val elementId = "$pageId/${node.id}"
    val rootFill = (tree as? SlotTree.Branch)?.fill ?: SlotFill.None
    val background = slotColor(rootFill, checked, colors) ?: if (tile) colors.surface else Color.Transparent
    val effectiveGhostSurface = if (background.alpha > 0.01f) background else ghostSurfaceColor
    val content = when (rootFill) {
        SlotFill.Accent -> colors.onPrimary
        SlotFill.CheckedAccent -> if (checked) colors.onPrimary else colors.onSurface
        else -> colors.onSurface
    }
    val elementRole = when {
        node is PrismNode.Custom && position.index == 0 -> ChoreographyRole.Hero
        node is PrismNode.Custom -> ChoreographyRole.Custom
        tile -> ChoreographyRole.Tile
        node is PrismNode.Action -> ChoreographyRole.Action
        node is PrismNode.Toggle -> ChoreographyRole.Row
        else -> ChoreographyRole.Card
    }
    val actions = remember(node) {
        (node as? PrismNode.Toggle)?.onSecondaryDetail?.let { detail ->
            listOf(CustomAccessibilityAction("详情") { detail(); true })
        }.orEmpty()
    }
    val pressedForShader = if (surfaceShader != null && interaction != null) {
        if (interaction.collectIsPressedAsState().value) 1f else 0f
    } else {
        0f
    }
    val trackedModifier = modifier.prismChoreographyElement(
        id = elementId,
        pageId = pageId,
        role = elementRole,
        sharedKey = node.label.sharedKey,
        title = node.title,
        subtitle = node.label.subtitle,
        iconToken = node.label.icon,
        cornerRadiusDp = cornerRadiusDp,
        surfaceColor = effectiveGhostSurface,
        contentColor = content,
        index = position.index,
        count = position.count,
    )
    val transform = with(effects) { trackedModifier.transform(node, position, progress, interaction) }
    val base = if (node is PrismNode.Custom && !tile) {
        transform
    } else {
        transform.then(if (effects.clipsShape) Modifier else Modifier.clip(shape))
            .background(background)
            .prismAgslEffect(surfaceShader, resourceLoader, appearance.corner, pressedForShader, colors.primary)
            .heightIn(min = if (tile) 48.dp else 72.dp)
    }
    val dualTargetToggle = !tile && node is PrismNode.Toggle && node.onSecondaryDetail != null
    val semanticModifier = when {
        node is PrismNode.Action -> base.clickable(
            interactionSource = interaction, indication = ripple(), enabled = node.enabled,
            role = Role.Button, onClick = {
                choreographer?.markTrigger(pageId, elementId)
                node.invoke()
            },
        )
        dualTargetToggle -> base.clickable(
            interactionSource = interaction, indication = ripple(), enabled = true,
            role = Role.Button, onClick = {
                choreographer?.markTrigger(pageId, elementId)
                (node as PrismNode.Toggle).onSecondaryDetail!!()
            },
        )
        node is PrismNode.Toggle -> base.toggleable(
            value = node.checked, enabled = node.enabled, role = Role.Switch,
            interactionSource = interaction, indication = ripple(), onValueChange = {
                choreographer?.markTrigger(pageId, elementId)
                node.onChange(it)
            },
        ).semantics {
            if (actions.isNotEmpty()) customActions = actions
        }
        else -> base
    }
    val merge = node !is PrismNode.Custom && node.kind != NodeKind.Slider && node.kind != NodeKind.Choice && !dualTargetToggle
    CompositionLocalProvider(LocalContentColor provides content) {
        Box(semanticModifier.semantics(mergeDescendants = merge) {
            traversalIndex = position.index.toFloat()
            if (merge) {
                contentDescription = node.title
                val metric = node.liveTile?.metric
                val value = node.displayValue()
                stateDescription = when {
                    node is PrismNode.Toggle -> if (node.checked) "已开启" else "已关闭"
                    value != null -> value
                    else -> metric.orEmpty()
                }
                if (node.label.subtitle != null) contentDescription = "${node.title}，${node.label.subtitle}"
            }
        }) {
            val front: @Composable () -> Unit = {
                if (node is PrismNode.Custom) {
                    Box(Modifier.fillMaxWidth().prismChoreographyChild(pageId, elementId)) {
                        node.content()
                    }
                } else {
                    RenderSlot(
                        tree, node, appearance, controlStyle, controlRecipe,
                        Modifier.fillMaxWidth().then(if (tile) Modifier.fillMaxHeight() else Modifier),
                        root = true,
                        dualTargetToggle = dualTargetToggle,
                        tile = tile,
                        pageId = pageId,
                        parentElementId = elementId,
                    )
                }
            }
            val metric = node.liveTile?.metric
            if (tile && !metric.isNullOrBlank()) {
                effects.Tile(node, position, front) {
                    Column(
                        Modifier.fillMaxSize().padding(12.dp).clearAndSetSemantics {},
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(appearance.text.apply(node.title, TextScope.Title), style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(appearance.text.apply(metric, TextScope.Value), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 2)
                    }
                }
            } else front()
        }
    }
}

@Composable
private fun RenderSlot(
    slot: SlotTree, node: PrismNode, appearance: PrismAppearance, controlStyle: ControlStyle,
    controlRecipe: ControlRecipe?,
    modifier: Modifier, root: Boolean = false, dualTargetToggle: Boolean = false,
    tile: Boolean = false,
    pageId: String = "root",
    parentElementId: String = "",
) {
    if (slot is SlotTree.Leaf) {
        SemanticLeaf(slot, node, appearance, controlStyle, controlRecipe, modifier, dualTargetToggle, tile, pageId, parentElementId)
        return
    }
    slot as SlotTree.Branch
    val checked = (node as? PrismNode.Toggle)?.checked == true
    val colors = MaterialTheme.colorScheme
    val fill = if (root) null else slotColor(slot.fill, checked, colors)
    val box = modifier.then(if (fill != null) Modifier.background(fill) else Modifier).padding(slot.padding.dp)
    when (slot.container) {
        SlotContainer.Row -> Row(box, horizontalArrangement = Arrangement.spacedBy(slot.gap.dp), verticalAlignment = Alignment.CenterVertically) {
            slot.children.forEach { child ->
                RenderSlot(
                    child, node, appearance, controlStyle, controlRecipe,
                    if (child.weight > 0f) Modifier.weight(child.weight) else Modifier,
                    dualTargetToggle = dualTargetToggle,
                    tile = tile,
                    pageId = pageId,
                    parentElementId = parentElementId,
                )
            }
        }
        SlotContainer.Column -> Column(box, verticalArrangement = Arrangement.spacedBy(slot.gap.dp)) {
            slot.children.forEach { child ->
                RenderSlot(
                    child, node, appearance, controlStyle, controlRecipe,
                    if (child.weight > 0f) Modifier.weight(child.weight) else Modifier,
                    dualTargetToggle = dualTargetToggle,
                    tile = tile,
                    pageId = pageId,
                    parentElementId = parentElementId,
                )
            }
        }
        SlotContainer.Box, SlotContainer.LayeredTile -> Box(box) {
            slot.children.forEach { child ->
                RenderSlot(
                    child, node, appearance, controlStyle, controlRecipe,
                    Modifier.align(child.alignment.composeAlignment()),
                    dualTargetToggle = dualTargetToggle,
                    tile = tile,
                    pageId = pageId,
                    parentElementId = parentElementId,
                )
            }
        }
    }
}

private fun SlotAlignment.composeAlignment(): Alignment = when (this) {
    SlotAlignment.TopStart -> Alignment.TopStart
    SlotAlignment.TopEnd -> Alignment.TopEnd
    SlotAlignment.Center -> Alignment.Center
    SlotAlignment.BottomStart -> Alignment.BottomStart
    SlotAlignment.BottomEnd -> Alignment.BottomEnd
}

private fun slotColor(fill: SlotFill, checked: Boolean, colors: ColorScheme): Color? = when (fill) {
    SlotFill.None -> null
    SlotFill.Surface -> colors.surface
    SlotFill.Accent -> colors.primary
    SlotFill.CheckedAccent -> if (checked) colors.primary else colors.surface
}

@Composable
private fun SemanticLeaf(
    slot: SlotTree.Leaf, node: PrismNode, appearance: PrismAppearance, controlStyle: ControlStyle,
    controlRecipe: ControlRecipe?,
    modifier: Modifier,
    dualTargetToggle: Boolean = false,
    tile: Boolean = false,
    pageId: String = "root",
    parentElementId: String = "",
) {
    val compensated = if (parentElementId.isNotEmpty()) {
        modifier.prismChoreographyChild(pageId, parentElementId)
    } else {
        modifier
    }
    val contentModifier = if (node.kind == NodeKind.Slider || node.kind == NodeKind.Choice || dualTargetToggle) compensated
        else compensated.clearAndSetSemantics {}
    val style = when (slot.slot) {
        SlotKind.Title -> if (controlStyle != ControlStyle.AngularFlat) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall
        SlotKind.Subtitle -> if (controlStyle != ControlStyle.AngularFlat) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodySmall
        SlotKind.Value, SlotKind.Metric, SlotKind.Badge -> MaterialTheme.typography.labelMedium
        else -> MaterialTheme.typography.bodyMedium
    }
    val secondaryColor = MaterialTheme.colorScheme.onSurfaceVariant
    when (slot.slot) {
        SlotKind.Icon -> {
            val minSlotSize = (if (slot.size > 0f) slot.size else 24f).dp
            val customIcon = node.iconContent
            if (customIcon != null) {
                val maxSlotSize = if (tile) maxOf(minSlotSize, 36.dp) else maxOf(minSlotSize, 44.dp)
                Box(
                    contentModifier.sizeIn(
                        minWidth = minSlotSize,
                        minHeight = minSlotSize,
                        maxWidth = maxSlotSize,
                        maxHeight = maxSlotSize,
                    ),
                    contentAlignment = Alignment.Center,
                ) {
                    customIcon()
                }
            } else {
                val icon = resolvePrismIcon(node.label.icon)
                if (icon != null) {
                    Text(
                        icon.text,
                        contentModifier,
                        fontSize = (if (slot.size > 0f) slot.size else 22f).sp,
                        maxLines = 1,
                        fontFamily = icon.fontFamily,
                    )
                }
            }
        }
        SlotKind.Title -> Text(appearance.text.apply(node.title, TextScope.Title), contentModifier, style = style, maxLines = slot.maxLines, overflow = TextOverflow.Ellipsis)
        SlotKind.Subtitle -> node.label.subtitle
            ?.takeIf { it.isNotBlank() && !it.equals(node.title, ignoreCase = true) }
            ?.let {
                Text(appearance.text.apply(it, TextScope.Subtitle), contentModifier, style = style, color = secondaryColor, maxLines = slot.maxLines, overflow = TextOverflow.Ellipsis)
            }
        SlotKind.Value -> node.displayValue()
            ?.takeIf { it.isNotBlank() && !it.equals(node.label.subtitle, ignoreCase = true) && !it.equals(node.title, ignoreCase = true) }
            ?.let {
                Text(appearance.text.apply(it, TextScope.Value), contentModifier, style = style, color = secondaryColor, maxLines = slot.maxLines, overflow = TextOverflow.Ellipsis)
            }
        SlotKind.Metric -> node.liveTile?.metric
            ?.takeIf { it.isNotBlank() && !it.equals(node.label.subtitle, ignoreCase = true) && !it.equals(node.title, ignoreCase = true) }
            ?.let {
                Text(appearance.text.apply(it, TextScope.Value), contentModifier, style = style, color = secondaryColor, maxLines = slot.maxLines, overflow = TextOverflow.Ellipsis)
            }
        SlotKind.Badge -> (node as? PrismNode.Toggle)?.let {
            Text(appearance.text.apply(if (it.checked) "开" else "关", TextScope.Value), contentModifier, style = style, maxLines = 1)
        }
        SlotKind.Control -> {
            val useNativeExpressive = controlRecipe == null && controlStyle == ControlStyle.Expressive
            when (node) {
                is PrismNode.Toggle -> {
                    if (useNativeExpressive) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (dualTargetToggle) {
                                Spacer(Modifier.width(16.dp))
                                Box(
                                    Modifier
                                        .width(1.dp)
                                        .height(40.dp)
                                        .clip(RoundedCornerShape(1.dp))
                                        .background(MaterialTheme.colorScheme.outlineVariant)
                                )
                                Spacer(Modifier.width(16.dp))
                            }
                            UwuNativeMd3eSwitch(
                                checked = node.checked,
                                onCheckedChange = if (dualTargetToggle) node.onChange else null,
                                enabled = node.enabled,
                                modifier = contentModifier,
                            )
                        }
                    } else {
                        val effectiveRecipe = controlRecipe ?: ControlRecipe.fromStyle(controlStyle)
                        val toggleInteraction = if (dualTargetToggle) remember { MutableInteractionSource() } else null
                        val toggleModifier = if (dualTargetToggle) {
                            contentModifier
                                .heightIn(min = 48.dp)
                                .toggleable(
                                    value = node.checked,
                                    enabled = node.enabled,
                                    role = Role.Switch,
                                    interactionSource = toggleInteraction,
                                    indication = ripple(bounded = false),
                                    onValueChange = node.onChange,
                                )
                                .padding(horizontal = 4.dp)
                        } else {
                            contentModifier
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (dualTargetToggle && controlStyle != ControlStyle.AngularFlat) {
                                Box(
                                    Modifier
                                        .padding(end = 12.dp)
                                        .width(1.dp)
                                        .height(32.dp)
                                        .background(MaterialTheme.colorScheme.outlineVariant)
                                )
                            }
                            val switchPressed = toggleInteraction?.collectIsPressedAsState()?.value == true
                            Box(toggleModifier, contentAlignment = Alignment.Center) {
                                ParametricSwitch(
                                    checked = node.checked,
                                    enabled = node.enabled,
                                    recipe = effectiveRecipe.switch,
                                    pressed = switchPressed,
                                )
                            }
                        }
                    }
                }
                is PrismNode.Slider -> {
                    if (useNativeExpressive) {
                        Slider(
                            value = node.value,
                            onValueChange = node.onChange,
                            valueRange = node.range,
                            enabled = node.enabled,
                            modifier = compensated,
                        )
                    } else {
                        val effectiveRecipe = controlRecipe ?: ControlRecipe.fromStyle(controlStyle)
                        ParametricSlider(node, effectiveRecipe.slider, compensated)
                    }
                }
                is PrismNode.Choice -> {
                    if (useNativeExpressive) {
                        ChoiceControl(node, appearance, compensated)
                    } else {
                        val effectiveRecipe = controlRecipe ?: ControlRecipe.fromStyle(controlStyle)
                        ParametricChoiceControl(node, appearance, effectiveRecipe.choice, compensated)
                    }
                }
                else -> Unit
            }
        }
    }
}

private fun PrismNode.displayValue(): String? = when (this) {
    is PrismNode.Action -> value
    is PrismNode.Metric -> value
    is PrismNode.Slider -> "${(value * 100).toInt() / 100f} $unit".trimEnd()
    is PrismNode.Choice -> options.getOrNull(selected)
    is PrismNode.Toggle -> null
    is PrismNode.Custom -> null
}

/** Stock uwuAOSP Plus MD3E Switch matching `SettingsSwitch.kt` verbatim. */
@Composable
internal fun UwuNativeMd3eSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        enabled = enabled,
        modifier = modifier,
        colors = SwitchDefaults.colors(
            checkedThumbColor = colors.onPrimary,
            checkedTrackColor = colors.primary,
            checkedBorderColor = colors.primary,
            uncheckedThumbColor = colors.outline,
            uncheckedTrackColor = colors.surfaceContainerHighest,
            uncheckedBorderColor = colors.outline,
            checkedIconColor = colors.primary,
            uncheckedIconColor = colors.surfaceContainerHighest,
        ),
        thumbContent = {
            val iconColor = LocalContentColor.current
            Canvas(Modifier.size(SwitchDefaults.IconSize)) {
                val stroke = size.minDimension * 0.14f
                if (checked) {
                    drawLine(
                        color = iconColor,
                        start = Offset(size.width * 0.22f, size.height * 0.52f),
                        end = Offset(size.width * 0.43f, size.height * 0.72f),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        color = iconColor,
                        start = Offset(size.width * 0.43f, size.height * 0.72f),
                        end = Offset(size.width * 0.80f, size.height * 0.30f),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round,
                    )
                } else {
                    drawLine(
                        color = iconColor,
                        start = Offset(size.width * 0.28f, size.height * 0.28f),
                        end = Offset(size.width * 0.72f, size.height * 0.72f),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        color = iconColor,
                        start = Offset(size.width * 0.72f, size.height * 0.28f),
                        end = Offset(size.width * 0.28f, size.height * 0.72f),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round,
                    )
                }
            }
        },
    )
}

@Composable
private fun ChoiceControl(node: PrismNode.Choice, appearance: PrismAppearance, modifier: Modifier) {
    var expanded by rememberSaveable(node.id) { mutableStateOf(false) }
    val selected = node.options.getOrNull(node.selected).orEmpty()
    Box(modifier) {
        OutlinedButton(
            onClick = { expanded = true }, enabled = node.enabled,
            modifier = Modifier.semantics { contentDescription = node.title; stateDescription = selected },
        ) { Text(appearance.text.apply(selected, TextScope.Value), maxLines = 1, overflow = TextOverflow.Ellipsis) }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            Column(Modifier.selectableGroup()) {
                node.options.forEachIndexed { index, option ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .selectable(index == node.selected, role = Role.RadioButton, onClick = {
                                expanded = false
                                node.onSelect(index)
                            }).padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        RadioButton(selected = index == node.selected, onClick = null)
                        Text(appearance.text.apply(option, TextScope.Value))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SemanticOverlay(overlay: PrismOverlay?, recipe: LayoutRecipe, appearance: PrismAppearance) {
    if (overlay == null) return
    if (recipe.overlays == OverlayStyle.FullBleedBand) {
        FullBleedBandOverlay(overlay, recipe, appearance)
        return
    }
    when (overlay) {
        is PrismOverlay.Dialog -> AlertDialog(
            onDismissRequest = overlay.onDismiss, title = { Text(appearance.text.apply(overlay.title, TextScope.Title)) },
            text = { Text(appearance.text.apply(overlay.message, TextScope.Subtitle)) },
            confirmButton = { TextButton(onClick = overlay.onDismiss) { Text(appearance.text.apply("关闭", TextScope.Button)) } },
        )
        is PrismOverlay.Sheet -> ModalBottomSheet(onDismissRequest = overlay.onDismiss) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding()) {
                Text(appearance.text.apply(overlay.title, TextScope.Title), Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.headlineSmall)
                RenderSection(
                    PrismSection("overlay", overlay.title, "", listOf(overlay.collection)),
                    recipe, appearance, ExpressiveEffects, Modifier.weight(1f, fill = false),
                )
            }
        }
        is PrismOverlay.Menu -> Dialog(onDismissRequest = overlay.onDismiss) {
            Surface(shape = RoundedCornerShape(appearance.corner.dp), modifier = Modifier.imePadding()) {
                Column(Modifier.padding(12.dp)) {
                    Text(appearance.text.apply(overlay.title, TextScope.Title), Modifier.padding(12.dp), style = MaterialTheme.typography.titleLarge)
                    overlay.actions.forEachIndexed { index, action ->
                        SemanticNode(
                            action, recipe.slots.getValue(action.kind), appearance, Modifier.fillMaxWidth(),
                            NodePosition(index, overlay.actions.size, index, 0), null, ExpressiveEffects,
                            controlStyle = recipe.controls,
                            controlRecipe = recipe.controlRecipe,
                            pageId = "overlay-menu",
                        )
                    }
                }
            }
        }
        is PrismOverlay.TextInput -> {
            var text by rememberSaveable(overlay.title) { mutableStateOf(overlay.value) }
            AlertDialog(
                onDismissRequest = overlay.onDismiss, title = { Text(appearance.text.apply(overlay.title, TextScope.Title)) },
                text = {
                    OutlinedTextField(
                        value = text,
                        onValueChange = { if (it.length <= 120) text = it },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().imePadding(),
                        label = { Text(appearance.text.apply(overlay.title, TextScope.Title)) },
                    )
                },
                confirmButton = { TextButton(onClick = { overlay.onSave(text) }) { Text(appearance.text.apply("保存", TextScope.Button)) } },
                dismissButton = { TextButton(onClick = overlay.onDismiss) { Text(appearance.text.apply("取消", TextScope.Button)) } },
            )
        }
    }
}
