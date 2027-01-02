// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SwitchButton
import androidx.wear.compose.material3.SwitchButtonDefaults
import androidx.wear.compose.material3.Text
import io.github.thecoolestname36.meshnode.radio.LocationSharing
import io.github.thecoolestname36.meshnode.radio.Mesh
import io.github.thecoolestname36.meshnode.radio.MeshChannel

/** A switch for each of the radio's channels: whether the map and the node list show who reports there. */
@Composable
fun FilterScreen(
    mesh: Mesh,
    hidden: Set<Int>,
    onShow: (channel: Int, shown: Boolean) -> Unit,
    onShowAll: () -> Unit,
) {
    val list = rememberTransformingLazyColumnState()
    ScreenScaffold(list) { padding ->
        TransformingLazyColumn(state = list, contentPadding = padding.aboveMenu()) {
            item {
                ListHeader {
                    Text("Channels on map")
                }
            }
            items(mesh.channels, key = { it.index }) { channel ->
                val isOn = channel.index !in hidden
                SwitchButton(
                    checked = isOn,
                    onCheckedChange = { onShow(channel.index, it) },
                    modifier = Modifier.fillMaxWidth().outlinedUnless(isOn),
                    secondaryLabel = { Text(about(channel)) },
                    label = { Text(channel.name) },
                )
            }
            if (mesh.channels.any { it.index in hidden }) {
                item {
                    Button(
                        onClick = onShowAll,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("All channels") }
                }
            }
        }
    }
}

/** Off, a switch is black like the rows of other lists. Unlike those it takes no outline itself. */
@Composable
internal fun Modifier.outlinedUnless(isOn: Boolean) = if (isOn) this else border(Look.Outline, SwitchButtonDefaults.switchButtonShape)

private fun about(channel: MeshChannel): String {
    val key = if (channel.hasPrivateKey) "Private key" else "Public key"
    return key + when (channel.location) {
        LocationSharing.Precise -> ", precise location on"
        LocationSharing.Approximate -> ", approximate location"
        LocationSharing.Off -> ", location off"
    }
}
