// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.TransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import io.github.thecoolestname36.meshnode.radio.MaxAge
import io.github.thecoolestname36.meshnode.radio.Mesh
import io.github.thecoolestname36.meshnode.radio.Node
import io.github.thecoolestname36.meshnode.radio.distanceTo
import io.github.thecoolestname36.meshnode.radio.nearestFirst
import io.github.thecoolestname36.meshnode.radio.onMap
import io.github.thecoolestname36.meshnode.radio.shown
import io.github.thecoolestname36.meshnode.radio.stacks

/** The nodes that the map can show, nearest first, and the way to what the map shows and to another radio. */
@Composable
fun NodesScreen(
    mesh: Mesh,
    hiddenChannels: Set<Int>,
    maxAge: MaxAge,
    now: Int,
    radioName: String?,
    onOpenNode: (Int) -> Unit,
    onOpenFilter: () -> Unit,
    onOpenRadio: (() -> Unit)?,
) {
    val list = rememberTransformingLazyColumnState()
    val shape = rememberTransformationSpec() // rows get smaller towards the round edge
    val nodes = mesh.nearestFirst(mesh.shown(hiddenChannels))
    ScreenScaffold(list) { padding ->
        TransformingLazyColumn(state = list, contentPadding = padding) {
            item {
                ListHeader(Modifier.transformedHeight(this, shape), transformation = SurfaceTransformation(shape)) {
                    // Without an own place no distance is known.
                    Text(if (nodes.isEmpty()) "No nodes" else if (mesh.own?.fix != null) "Nearest first" else "Last heard first")
                }
            }
            item {
                val off = mesh.channels.count { it.index in hiddenChannels }
                val offText = if (off == 0) "" else if (off == 1) ", 1 channel off" else ", $off channels off"
                Button(
                    onClick = onOpenFilter,
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, shape),
                    transformation = SurfaceTransformation(shape),
                    secondaryLabel = { Text(maxAgeText(maxAge) + offText) },
                    label = { Text("Show on map") },
                )
            }
            if (onOpenRadio != null) {
                item {
                    FilledTonalButton(
                        border = Look.Outline,
                        onClick = onOpenRadio,
                        modifier = Modifier.fillMaxWidth().transformedHeight(this, shape),
                        transformation = SurfaceTransformation(shape),
                        secondaryLabel = radioName?.let { { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
                        label = { Text("Radio") },
                    )
                }
            }
            items(nodes, key = { it.num }) { node ->
                NodeButton(mesh, node, now, shape, onOpenNode)
            }
        }
    }
}

/** The nodes at the spot of node [num], which the map cannot show apart. The own one can be among them. */
@Composable
fun PlaceScreen(mesh: Mesh, num: Int, hiddenChannels: Set<Int>, maxAge: MaxAge, now: Int, onOpenNode: (Int) -> Unit) {
    val list = rememberTransformingLazyColumnState()
    val shape = rememberTransformationSpec()
    val spot = mesh.stacks(mesh.onMap(hiddenChannels, maxAge, now)).find { stack -> stack.members.any { it.num == num } }
    val nodes = spot?.members.orEmpty().sortedByDescending { it.fix?.time }
    ScreenScaffold(list) { padding ->
        TransformingLazyColumn(state = list, contentPadding = padding) {
            item {
                ListHeader(Modifier.transformedHeight(this, shape), transformation = SurfaceTransformation(shape)) {
                    Text("${nodes.size} at this place")
                }
            }
            items(nodes, key = { it.num }) { node -> NodeButton(mesh, node, now, shape, onOpenNode) }
        }
    }
}

@Composable
private fun TransformingLazyColumnItemScope.NodeButton(mesh: Mesh, node: Node, now: Int, shape: TransformationSpec, onOpen: (Int) -> Unit) =
    FilledTonalButton(
        border = Look.Outline,
        onClick = { onOpen(node.num) },
        modifier = Modifier.fillMaxWidth().transformedHeight(this, shape),
        transformation = SurfaceTransformation(shape),
        secondaryLabel = { Text(mesh.placeText(node, now)) },
        label = { Text(node.longName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
    )

/** How far a node is and how old that is, as far as it is known. */
private fun Mesh.placeText(node: Node, now: Int): String {
    val fix = node.fix ?: return "${node.shortName}, no position"
    val distance = if (node.num == ownNum) null else distanceTo(node)
    return listOfNotNull(node.shortName, distance?.let(::distanceText), agoText(fix.time, now)).joinToString()
}
