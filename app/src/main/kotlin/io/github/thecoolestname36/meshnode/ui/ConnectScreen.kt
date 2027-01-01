// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ProgressIndicatorDefaults
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import io.github.thecoolestname36.meshnode.radio.Link
import io.github.thecoolestname36.meshnode.settings.ChosenRadio

/** The radios that the user added, each with its connection, and the way to add one. */
@Composable
fun ConnectScreen(
    radios: List<ChosenRadio>,
    linkOf: (ChosenRadio) -> Link,
    onOpen: (ChosenRadio) -> Unit,
    /** Null where none can be added. */
    onAdd: (() -> Unit)?,
) {
    val list = rememberTransformingLazyColumnState()
    val shape = rememberTransformationSpec() // rows get smaller towards the round edge
    ScreenScaffold(list) { padding ->
        TransformingLazyColumn(state = list, contentPadding = padding.aboveMenu()) {
            item {
                ListHeader(Modifier.transformedHeight(this, shape), transformation = SurfaceTransformation(shape)) {
                    Text(if (radios.isEmpty()) "No radios yet" else "Radios")
                }
            }
            items(radios, key = { it.address }) { radio ->
                val link = linkOf(radio)
                FilledTonalButton(
                    border = Look.Outline,
                    onClick = { onOpen(radio) },
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, shape),
                    transformation = SurfaceTransformation(shape),
                    icon = { LinkSign(link) },
                    secondaryLabel = { Text(linkText(link)) },
                    label = { Text(radio.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
            if (onAdd != null) {
                item {
                    Button(
                        onClick = onAdd,
                        modifier = Modifier.fillMaxWidth().transformedHeight(this, shape),
                        transformation = SurfaceTransformation(shape),
                    ) { Text("Add radio", Modifier.fillMaxWidth(), textAlign = TextAlign.Center) }
                }
            }
        }
    }
}

/** One radio: its connection, and what can be done with it. */
@Composable
fun OneRadioScreen(
    radio: ChosenRadio,
    link: Link,
    /** Whether the app is connected to it, or trying to be. */
    isInUse: Boolean,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    /** Null while the radio has not told who it is. */
    onOpenNode: (() -> Unit)?,
    onRemove: () -> Unit,
) {
    val list = rememberTransformingLazyColumnState()
    val shape = rememberTransformationSpec()
    var isAsking by rememberSaveable { mutableStateOf(false) }
    ScreenScaffold(list) { padding ->
        TransformingLazyColumn(state = list, contentPadding = padding.aboveMenu()) {
            item {
                ListHeader(Modifier.transformedHeight(this, shape), transformation = SurfaceTransformation(shape)) {
                    Text(radio.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            item {
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 6.dp).transformedHeight(this, shape),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LinkSign(link)
                    Text(linkText(link), color = link.colour)
                }
            }
            item {
                Button(
                    onClick = if (isInUse) onDisconnect else onConnect,
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, shape),
                    transformation = SurfaceTransformation(shape),
                ) { Text(if (isInUse) "Disconnect" else "Connect", Modifier.fillMaxWidth(), textAlign = TextAlign.Center) }
            }
            if (onOpenNode != null) {
                item {
                    FilledTonalButton(
                        border = Look.Outline,
                        onClick = onOpenNode,
                        modifier = Modifier.fillMaxWidth().transformedHeight(this, shape),
                        transformation = SurfaceTransformation(shape),
                    ) { Text("Details", Modifier.fillMaxWidth(), textAlign = TextAlign.Center) }
                }
            }
            item {
                FilledTonalButton(
                    border = Look.Outline,
                    onClick = { isAsking = true },
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, shape),
                    transformation = SurfaceTransformation(shape),
                ) { Text("Remove", Modifier.fillMaxWidth(), textAlign = TextAlign.Center) }
            }
        }
    }
    AlertDialog(
        visible = isAsking,
        onDismissRequest = { isAsking = false },
        title = { Text("Remove ${radio.name}?") },
        text = { Text("This deletes its messages from this watch.", textAlign = TextAlign.Center) },
        confirmButton = {
            Confirm(onClick = {
                isAsking = false
                onRemove()
            })
        },
    )
}

/** The icon of the connection, or a ring that turns for as long as it is being made. */
@Composable
private fun LinkSign(link: Link) {
    if (link == Link.Connected || link == Link.NotConnected) {
        Icon(painterResource(link.icon), null, Modifier.size(20.dp), link.colour)
    } else {
        CircularProgressIndicator(
            Modifier.size(20.dp),
            ProgressIndicatorDefaults.colors(indicatorColor = link.colour, trackColor = Look.Colours.outlineVariant),
            strokeWidth = 3.dp,
        )
    }
}
