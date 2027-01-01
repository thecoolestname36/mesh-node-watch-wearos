// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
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
import io.github.thecoolestname36.meshnode.settings.ChosenRadio

/** The chosen radio and whether it is connected, and the way to another one. */
@Composable
fun ConnectScreen(
    mesh: Mesh,
    chosen: ChosenRadio?,
    isDisconnected: Boolean,
    onOpenNode: (Int) -> Unit,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    /** Null where no other radio can be chosen. */
    onOpenRadios: (() -> Unit)?,
) {
    val list = rememberTransformingLazyColumnState()
    val shape = rememberTransformationSpec() // rows get smaller towards the round edge
    ScreenScaffold(list) { padding ->
        TransformingLazyColumn(state = list, contentPadding = padding.belowMenu()) {
            item {
                ListHeader(Modifier.transformedHeight(this, shape), transformation = SurfaceTransformation(shape)) {
                    Text(if (chosen == null) "No radio chosen" else "Connect")
                }
            }
            if (chosen != null) {
                item {
                    FilledTonalButton(
                        border = Look.Outline,
                        onClick = { mesh.own?.let { onOpenNode(it.num) } },
                        modifier = Modifier.fillMaxWidth().transformedHeight(this, shape),
                        transformation = SurfaceTransformation(shape),
                        secondaryLabel = { Text(if (isDisconnected) "Disconnected" else linkText(mesh.link)) },
                        label = { Text(mesh.own?.longName ?: chosen.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    )
                }
                item {
                    Button(
                        onClick = if (isDisconnected) onConnect else onDisconnect,
                        modifier = Modifier.fillMaxWidth().transformedHeight(this, shape),
                        transformation = SurfaceTransformation(shape),
                        secondaryLabel = { Text(if (isDisconnected) "Disconnect your phone first" else "Frees it for your phone") },
                        label = { Text(if (isDisconnected) "Connect" else "Disconnect") },
                    )
                }
            }
            if (onOpenRadios != null) {
                item {
                    FilledTonalButton(
                        border = Look.Outline,
                        onClick = onOpenRadios,
                        modifier = Modifier.fillMaxWidth().transformedHeight(this, shape),
                        transformation = SurfaceTransformation(shape),
                        secondaryLabel = { Text("Switch or pair") },
                        label = { Text(if (chosen == null) "Choose radio" else "Other radios") },
                    )
                }
            }
        }
    }
}
