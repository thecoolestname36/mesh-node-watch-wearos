// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import io.github.thecoolestname36.meshnode.radio.Mesh
import io.github.thecoolestname36.meshnode.radio.Node
import io.github.thecoolestname36.meshnode.radio.distanceTo
import io.github.thecoolestname36.meshnode.radio.nearestFirst
import io.github.thecoolestname36.meshnode.radio.shown

/** The nodes that the map can show, nearest first, and the way to the channels and to another radio. */
@Composable
fun NodesScreen(
    mesh: Mesh,
    hiddenChannels: Set<Int>,
    now: Int,
    radioName: String?,
    onOpenNode: (Int) -> Unit,
    onOpenChannels: () -> Unit,
    onOpenRadio: (() -> Unit)?,
) {
    val list = rememberTransformingLazyColumnState()
    val shape = rememberTransformationSpec() // rows get smaller towards the round edge
    val nodes = mesh.nearestFirst(mesh.shown(hiddenChannels))
    ScreenScaffold(list) { padding ->
        TransformingLazyColumn(state = list, contentPadding = padding) {
            item {
                ListHeader(Modifier.transformedHeight(this, shape), transformation = SurfaceTransformation(shape)) {
                    Text(if (nodes.isEmpty()) "No nodes" else "Nearest first")
                }
            }
            item {
                val off = mesh.channels.count { it.index in hiddenChannels }
                Button(
                    onClick = onOpenChannels,
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, shape),
                    transformation = SurfaceTransformation(shape),
                    secondaryLabel = if (off > 0) ({ Text("$off not on the map") }) else null,
                    label = { Text("Channels") },
                )
            }
            if (onOpenRadio != null) {
                item {
                    FilledTonalButton(
                        onClick = onOpenRadio,
                        modifier = Modifier.fillMaxWidth().transformedHeight(this, shape),
                        transformation = SurfaceTransformation(shape),
                        secondaryLabel = radioName?.let { { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
                        label = { Text("Radio") },
                    )
                }
            }
            items(nodes, key = { it.num }) { node ->
                FilledTonalButton(
                    onClick = { onOpenNode(node.num) },
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, shape),
                    transformation = SurfaceTransformation(shape),
                    secondaryLabel = { Text(mesh.placeText(node, now)) },
                    label = { Text(node.longName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
        }
    }
}

/** How far a node is and how old that is, as far as it is known. */
private fun Mesh.placeText(node: Node, now: Int): String {
    val fix = node.fix ?: return "${node.shortName}, no position"
    return listOfNotNull(node.shortName, distanceTo(node)?.let(::distanceText), agoText(fix.time, now)).joinToString()
}
