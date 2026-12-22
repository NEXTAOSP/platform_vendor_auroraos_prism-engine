// SPDX-License-Identifier: Apache-2.0
package org.prismengine.core

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.prismengine.core.choreography.LocalPrismChoreographyRecipe

/**
 * Progressive-disclosure card for Prism hosts (Settings, Prism Studio, SystemUI):
 * - Outer simple layer exposes a primary toggle and/or compact preset chips for quick control.
 * - Tapping the card header opens a dedicated advanced page ([onOpenAdvanced]) or toggles
 *   inline [advancedContent] when [expanded] is controlled by the caller.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PrismProgressiveCard(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    summaryBadge: String? = null,
    iconToken: String? = null,
    iconContent: (@Composable () -> Unit)? = null,
    checked: Boolean? = null,
    onCheckedChange: ((Boolean) -> Unit)? = null,
    enabled: Boolean = true,
    presets: List<String> = emptyList(),
    selectedPresetIndex: Int = -1,
    onSelectPreset: ((Int) -> Unit)? = null,
    onOpenAdvanced: (() -> Unit)? = null,
    expanded: Boolean = false,
    advancedContent: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val appearance = LocalPrismAppearance.current
    val recipe = LocalPrismRecipe.current
    val choreography = LocalPrismChoreographyRecipe.current
    val colors = MaterialTheme.colorScheme
    val corner = appearance.corner.dp
    val shape = RoundedCornerShape(corner)
    val isAngular = recipe.controls == ControlStyle.AngularFlat
    val sizeSpring = remember(choreography) {
        choreography.spring("hero").toSpringSpec<IntSize>()
    }
    val fadeSpring = remember(choreography) {
        choreography.spring("title").toSpringSpec<Float>()
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = sizeSpring),
        shape = shape,
        color = if (isAngular) colors.surface else colors.surfaceBright,
        contentColor = colors.onSurface,
        border = if (isAngular) {
            BorderStroke(1.5.dp, colors.outlineVariant)
        } else {
            BorderStroke(0.5.dp, colors.outlineVariant.copy(alpha = 0.35f))
        },
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            val headerClickable = onOpenAdvanced != null
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 68.dp)
                    .then(
                        if (headerClickable) {
                            Modifier.clickable(
                                enabled = enabled,
                                role = Role.Button,
                                onClick = onOpenAdvanced!!,
                            )
                        } else {
                            Modifier
                        },
                    )
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (iconContent != null) {
                    Box(
                        modifier = Modifier.size(40.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        iconContent()
                    }
                } else {
                    val resolvedIcon = resolvePrismIcon(iconToken)
                    if (resolvedIcon != null) {
                        Text(
                            text = resolvedIcon.text,
                            fontSize = 22.sp,
                            fontFamily = resolvedIcon.fontFamily,
                            color = colors.primary,
                            maxLines = 1,
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = appearance.text.apply(title, TextScope.Title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Medium,
                            color = colors.onSurface.copy(alpha = if (enabled) 1f else 0.45f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (!summaryBadge.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = colors.secondaryContainer,
                                contentColor = colors.onSecondaryContainer,
                            ) {
                                Text(
                                    text = appearance.text.apply(summaryBadge, TextScope.Value),
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = appearance.text.apply(subtitle, TextScope.Subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant.copy(alpha = if (enabled) 1f else 0.45f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                if (checked != null && onCheckedChange != null) {
                    if (headerClickable) {
                        Box(
                            Modifier
                                .width(1.dp)
                                .height(32.dp)
                                .background(colors.outlineVariant),
                        )
                    }
                    val useNativeExpressive =
                        recipe.controlRecipe == null && recipe.controls == ControlStyle.Expressive
                    if (useNativeExpressive) {
                        Switch(
                            checked = checked,
                            onCheckedChange = onCheckedChange,
                            enabled = enabled,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = colors.onPrimary,
                                checkedTrackColor = colors.primary,
                                checkedBorderColor = colors.primary,
                                uncheckedThumbColor = colors.outline,
                                uncheckedTrackColor = colors.surfaceContainerHighest,
                                uncheckedBorderColor = colors.outline,
                            ),
                        )
                    } else {
                        val effectiveRecipe =
                            recipe.controlRecipe ?: ControlRecipe.fromStyle(recipe.controls)
                        val switchInteraction = remember { MutableInteractionSource() }
                        val pressed by switchInteraction.collectIsPressedAsState()
                        Box(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .toggleable(
                                    value = checked,
                                    enabled = enabled,
                                    role = Role.Switch,
                                    interactionSource = switchInteraction,
                                    onValueChange = onCheckedChange,
                                )
                                .semantics { contentDescription = title }
                                .padding(horizontal = 4.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            ParametricSwitch(
                                checked = checked,
                                enabled = enabled,
                                recipe = effectiveRecipe.switch,
                                pressed = pressed,
                            )
                        }
                    }
                } else if (headerClickable) {
                    val chevron = resolvePrismIcon("chevron_right")
                    Text(
                        text = chevron?.text ?: "›",
                        fontSize = 20.sp,
                        fontFamily = chevron?.fontFamily,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }

            if (presets.isNotEmpty() && onSelectPreset != null) {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    presets.forEachIndexed { index, label ->
                        val selected = index == selectedPresetIndex
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectPreset(index) },
                            enabled = enabled && (checked != false),
                            label = {
                                Text(
                                    text = appearance.text.apply(label, TextScope.Value),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            shape = RoundedCornerShape(if (isAngular) 0.dp else 999.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = colors.primaryContainer,
                                selectedLabelColor = colors.onPrimaryContainer,
                            ),
                        )
                    }
                }
            }

            if (advancedContent != null) {
                AnimatedVisibility(
                    visible = expanded,
                    enter = fadeIn(animationSpec = fadeSpring) + expandVertically(animationSpec = sizeSpring),
                    exit = fadeOut(animationSpec = fadeSpring) + shrinkVertically(animationSpec = sizeSpring),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Spacer(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(colors.outlineVariant.copy(alpha = 0.45f)),
                        )
                        advancedContent()
                    }
                }
            }
        }
    }
}
