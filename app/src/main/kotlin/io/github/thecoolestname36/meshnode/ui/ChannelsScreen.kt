// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.SwitchButton
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import io.github.thecoolestname36.meshnode.radio.LocationSharing
import io.github.thecoolestname36.meshnode.radio.Mesh
import io.github.thecoolestname36.meshnode.radio.MeshChannel

/** The radio's channels, and a switch for each that says whether the map and the node list show it. */
@Composable
fun ChannelsScreen(mesh: Mesh, hidden: Set<Int>, onShow: (channel: Int, shown: Boolean) -> Unit, onShowAll: () -> Unit) {
    val list = rememberTransformingLazyColumnState()
    val shape = rememberTransformationSpec() // rows get smaller towards the round edge
    ScreenScaffold(list) { padding ->
        TransformingLazyColumn(state = list, contentPadding = padding) {
            item {
                ListHeader(Modifier.transformedHeight(this, shape), transformation = SurfaceTransformation(shape)) {
                    Text(if (mesh.channels.isEmpty()) "No channels yet" else "Show on map")
                }
            }
            items(mesh.channels, key = { it.index }) { channel ->
                SwitchButton(
                    checked = channel.index !in hidden,
                    onCheckedChange = { onShow(channel.index, it) },
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, shape),
                    transformation = SurfaceTransformation(shape),
                    secondaryLabel = { Text(about(channel)) },
                    label = { Text(channel.name) },
                )
            }
            if (mesh.channels.any { it.index in hidden }) {
                item {
                    Button(
                        onClick = onShowAll,
                        modifier = Modifier.fillMaxWidth().transformedHeight(this, shape),
                        transformation = SurfaceTransformation(shape),
                    ) { Text("Show all") }
                }
            }
        }
    }
}

private fun about(channel: MeshChannel): String {
    val key = if (channel.hasPrivateKey) "Private key" else "Public key"
    return key + when (channel.location) {
        LocationSharing.Precise -> ", precise location on"
        LocationSharing.Approximate -> ", approximate location"
        LocationSharing.Off -> ", location off"
    }
}
