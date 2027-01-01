// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import io.github.thecoolestname36.meshnode.BuildConfig
import io.github.thecoolestname36.meshnode.radio.MaxAge
import io.github.thecoolestname36.meshnode.radio.Mesh

/** The settings of this app. Those of the radio are for the official app. */
@Composable
fun SettingsScreen(mesh: Mesh, hidden: Set<Int>, maxAge: MaxAge, onMaxAge: (MaxAge) -> Unit, onOpenChannels: () -> Unit) {
    val list = rememberTransformingLazyColumnState()
    val shape = rememberTransformationSpec() // rows get smaller towards the round edge
    ScreenScaffold(list) { padding ->
        TransformingLazyColumn(state = list, contentPadding = padding.belowMenu()) {
            item {
                ListHeader(Modifier.transformedHeight(this, shape), transformation = SurfaceTransformation(shape)) { Text("Settings") }
            }
            item {
                // Each press takes the next one: there are only five.
                FilledTonalButton(
                    border = Look.Outline,
                    onClick = { onMaxAge(MaxAge.entries[(maxAge.ordinal + 1) % MaxAge.entries.size]) },
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, shape),
                    transformation = SurfaceTransformation(shape),
                    secondaryLabel = { Text(maxAgeText(maxAge)) },
                    label = { Text("Positions from") },
                )
            }
            item {
                val off = mesh.channels.count { it.index in hidden }
                FilledTonalButton(
                    border = Look.Outline,
                    onClick = onOpenChannels,
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, shape),
                    transformation = SurfaceTransformation(shape),
                    secondaryLabel = { Text(if (off == 0) "All shown" else if (off == 1) "1 channel off" else "$off channels off") },
                    label = { Text("Channels on map") },
                )
            }
            item {
                Text(
                    "Mesh Node, ${BuildConfig.VERSION_NAME}",
                    Modifier.fillMaxWidth().padding(vertical = 8.dp).transformedHeight(this, shape),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}
