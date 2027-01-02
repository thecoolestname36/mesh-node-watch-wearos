// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.RadioButton
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SwitchButton
import androidx.wear.compose.material3.Text
import io.github.thecoolestname36.meshnode.BuildConfig
import io.github.thecoolestname36.meshnode.radio.MaxAge
import io.github.thecoolestname36.meshnode.radio.Mesh

/** The settings of this app. Those of the radio are for the official app. */
@Composable
fun SettingsScreen(
    mesh: Mesh,
    hidden: Set<Int>,
    maxAge: MaxAge,
    showsWaypoints: Boolean,
    onOpenAge: () -> Unit,
    onOpenChannels: () -> Unit,
    onShowWaypoints: (Boolean) -> Unit,
    automaticMaps: Boolean,
    onAutomaticMaps: (Boolean) -> Unit,
    /** How many were downloaded. */
    maps: Int,
    /** Of all of them, in bytes. Null until the watch has looked. */
    mapSize: Long?,
    onDeleteMaps: () -> Unit,
) {
    val list = rememberTransformingLazyColumnState()
    var isAsking by rememberSaveable { mutableStateOf(false) }
    ScreenScaffold(list) { padding ->
        TransformingLazyColumn(state = list, contentPadding = padding.aboveMenu()) {
            item {
                ListHeader { Text("Settings") }
            }
            item {
                FilledTonalButton(
                    border = Look.Outline,
                    onClick = onOpenAge,
                    modifier = Modifier.fillMaxWidth(),
                    secondaryLabel = { Text(maxAgeText(maxAge)) },
                    label = { Text("Positions from") },
                )
            }
            item {
                val off = mesh.channels.count { it.index in hidden }
                FilledTonalButton(
                    border = Look.Outline,
                    onClick = onOpenChannels,
                    modifier = Modifier.fillMaxWidth(),
                    secondaryLabel = { Text(if (off == 0) "All shown" else if (off == 1) "1 channel off" else "$off channels off") },
                    label = { Text("Channels on map") },
                )
            }
            item {
                SwitchButton(
                    checked = showsWaypoints,
                    onCheckedChange = onShowWaypoints,
                    modifier = Modifier.fillMaxWidth().outlinedUnless(showsWaypoints),
                    label = { Text("Show waypoints") },
                )
            }
            item {
                SwitchButton(
                    checked = automaticMaps,
                    onCheckedChange = onAutomaticMaps,
                    modifier = Modifier.fillMaxWidth().outlinedUnless(automaticMaps),
                    label = { Text("Download maps automatically") },
                )
            }
            item {
                FilledTonalButton(
                    border = Look.Outline,
                    onClick = { isAsking = true },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = maps > 0,
                    secondaryLabel = { Text(mapsText(maps, mapSize)) },
                    label = { Text("Delete downloaded maps") },
                )
            }
            item {
                Text(
                    "Mesh Node, ${BuildConfig.VERSION_NAME}",
                    Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
    AlertDialog(
        transformationSpec = NoShrinking,
        visible = isAsking,
        onDismissRequest = { isAsking = false },
        title = { Text("Delete all maps?") },
        text = {
            val again = if (automaticMaps) "The area on the map will download again." else "You can download them again."
            Text(again, textAlign = TextAlign.Center)
        },
        confirmButton = {
            Confirm {
                isAsking = false
                onDeleteMaps()
            }
        },
    )
}

/** How old a position may be to show on the map. */
@Composable
fun AgeScreen(maxAge: MaxAge, onPick: (MaxAge) -> Unit) {
    val list = rememberTransformingLazyColumnState()
    ScreenScaffold(list) { padding ->
        TransformingLazyColumn(state = list, contentPadding = padding.aboveMenu()) {
            item {
                ListHeader { Text("Positions from") }
            }
            items(MaxAge.entries) { age ->
                val isOn = age == maxAge
                RadioButton(
                    selected = isOn,
                    onSelect = { onPick(age) },
                    modifier = Modifier.fillMaxWidth().outlinedUnless(isOn),
                    label = { Text(maxAgeText(age)) },
                )
            }
        }
    }
}
