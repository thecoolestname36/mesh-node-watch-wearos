// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import io.github.thecoolestname36.meshnode.radio.Mesh
import io.github.thecoolestname36.meshnode.radio.Node
import io.github.thecoolestname36.meshnode.radio.bearingTo
import io.github.thecoolestname36.meshnode.radio.distanceTo
import java.util.Locale

/** What the radio knows about one node. */
@Composable
fun NodeScreen(mesh: Mesh, num: Int, now: Int, onWrite: () -> Unit, onRequestInfo: () -> Unit) {
    val list = rememberTransformingLazyColumnState()
    val node = mesh.nodes[num]
    ScreenScaffold(list) { padding ->
        TransformingLazyColumn(state = list, contentPadding = padding.aboveMenu()) {
            item { ListHeader { Text(node?.longName ?: "Gone from the radio", textAlign = TextAlign.Center) } }
            items(node?.let { mesh.facts(it, now) }.orEmpty()) { (name, value) ->
                Column(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(name, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                    Text(value, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                }
            }
            if (node != null && num != mesh.ownNum) {
                item { Button(onWrite, Modifier.fillMaxWidth()) { Text("Direct messages") } }
                item { FilledTonalButton(onRequestInfo, Modifier.fillMaxWidth(), border = Look.Outline) { Text("Request user info") } }
            }
        }
    }
}

private fun Mesh.facts(node: Node, now: Int): List<Pair<String, String>> {
    val isOwn = node.num == ownNum
    val distance = distanceTo(node)?.let { "${distanceText(it)} ${compassText(bearingTo(node)!!)}" }
    return listOfNotNull(
        "Short name" to node.shortName,
        if (isOwn) null else "Distance" to (distance ?: "Not known"),
        "Position" to (node.fix?.let { agoText(it.time, now) } ?: "None"),
        node.fix?.within?.let { "Approximate" to "Within ${distanceText(it)}" },
        courseOf(node)?.let { "Moving" to courseText(it) },
        if (isFromBefore) null else "Battery" to when { // not kept
            node.battery?.pluggedIn == true -> "Plugged in"
            else -> node.battery?.percent?.let { "$it%" } ?: "Not shared"
        },
        if (isOwn) null else "Signal" to signalText(node),
        if (isOwn) null else "Hops" to hopsText(node),
        if (isOwn) null else "Last heard" to agoText(node.lastHeard, now),
    )
}

/** The radio measures the signal of the last radio on the way, so it says something about a node only without hops. */
private fun signalText(node: Node): String = when {
    node.hopsAway == null && !node.viaMqtt -> "Not known"
    node.hopsAway == 0 && !node.viaMqtt -> String.format(Locale.US, "%.1f dB SNR", node.snr)
    else -> "Not direct"
}

private fun hopsText(node: Node): String = when {
    node.viaMqtt -> "Over the internet"
    node.hopsAway == null -> "Not known"
    node.hopsAway == 0 -> "Direct"
    else -> node.hopsAway.toString()
}
