// SPDX-License-Identifier: Apache-2.0
package org.prismengine.core

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable

enum class CollectionRole { PrimaryControls, Commands, Details }
enum class NodeKind { Toggle, Action, Slider, Choice, Metric }
enum class TileSpan(val columns: Int, val rows: Int) {
    Unit(1, 1), Wide(2, 1), Strip(4, 1), Square(2, 2), Banner(4, 2),
}

@Immutable
data class LiveTileMeta(val preferredSpan: TileSpan? = null, val metric: String? = null)

@Immutable
data class NodeLabel(
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val icon: String? = null,
    val sharedKey: String? = null,
)

@Stable
sealed class PrismNode(
    val label: NodeLabel,
    val kind: NodeKind,
    val liveTile: LiveTileMeta?,
    val iconContent: (@Composable () -> Unit)? = null,
) {
    val id get() = label.id
    val title get() = label.title

    class Toggle(
        label: NodeLabel, val checked: Boolean, val onChange: (Boolean) -> Unit,
        liveTile: LiveTileMeta? = null, val onSecondaryDetail: (() -> Unit)? = null,
        val enabled: Boolean = true,
        iconContent: (@Composable () -> Unit)? = null,
    ) : PrismNode(label, NodeKind.Toggle, liveTile, iconContent)

    class Action(
        label: NodeLabel, val invoke: () -> Unit, val value: String? = null,
        liveTile: LiveTileMeta? = null, val enabled: Boolean = true,
        iconContent: (@Composable () -> Unit)? = null,
    ) : PrismNode(label, NodeKind.Action, liveTile, iconContent)

    class Slider(
        label: NodeLabel, val value: Float, val range: ClosedFloatingPointRange<Float>,
        val onChange: (Float) -> Unit, val unit: String = "", val steps: Int = 0,
        val onFinished: (() -> Unit)? = null, val enabled: Boolean = true,
    ) : PrismNode(label, NodeKind.Slider, null)

    class Choice(
        label: NodeLabel, val options: List<String>, val selected: Int,
        val onSelect: (Int) -> Unit, val enabled: Boolean = true,
    ) : PrismNode(label, NodeKind.Choice, null)

    class Metric(label: NodeLabel, val value: String, liveTile: LiveTileMeta? = null) :
        PrismNode(label, NodeKind.Metric, liveTile)

    class Custom(
        label: NodeLabel,
        liveTile: LiveTileMeta? = LiveTileMeta(TileSpan.Banner),
        val content: @Composable () -> Unit,
    ) : PrismNode(label, NodeKind.Metric, liveTile)
}

@Stable
data class PrismCollection(
    val id: String, val title: String?, val nodes: List<PrismNode>,
    val role: CollectionRole = CollectionRole.PrimaryControls,
)

@Stable
data class PrismSection(
    val id: String, val title: String, val icon: String, val collections: List<PrismCollection>,
)

@Stable
sealed interface PrismOverlay {
    val title: String
    val onDismiss: () -> Unit

    data class Dialog(
        override val title: String, val message: String, override val onDismiss: () -> Unit,
    ) : PrismOverlay

    data class Sheet(
        override val title: String, val collection: PrismCollection, override val onDismiss: () -> Unit,
    ) : PrismOverlay

    data class Menu(
        override val title: String, val actions: List<PrismNode.Action>, override val onDismiss: () -> Unit,
    ) : PrismOverlay

    data class TextInput(
        override val title: String, val value: String, val onSave: (String) -> Unit,
        override val onDismiss: () -> Unit,
    ) : PrismOverlay
}

@Stable
data class PrismShell(
    val title: String,
    val sections: List<PrismSection>,
    val selectedSection: String,
    val onSelectSection: (String) -> Unit,
    val commands: List<PrismNode.Action> = emptyList(),
    val overlay: PrismOverlay? = null,
)
