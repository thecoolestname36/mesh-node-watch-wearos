// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.ui

import androidx.compose.runtime.Composable
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import io.github.thecoolestname36.meshnode.radio.Mesh

/** Everything the radio told, as plain text. */
@Composable
fun MeshList(mesh: Mesh) {
    val list = rememberTransformingLazyColumnState()
    ScreenScaffold(scrollState = list) { padding ->
        TransformingLazyColumn(state = list, contentPadding = padding) {
            item { ListHeader { Text(mesh.link.name) } }
            items(mesh.channels) { Text("${it.index} ${it.name} private=${it.hasPrivateKey} location=${it.location}") }
            item { ListHeader { Text("${mesh.nodes.size} nodes") } }
            items(mesh.nodes.values.toList()) { Text("${it.shortName} ${it.longName}") }
        }
    }
}
