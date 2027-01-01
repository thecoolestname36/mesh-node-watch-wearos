// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.Dialog
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.RadioButton
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.SwitchButton
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TextButton
import androidx.wear.compose.material3.TextButtonDefaults
import androidx.wear.compose.material3.lazy.TransformationSpec
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import io.github.thecoolestname36.meshnode.radio.Chat
import io.github.thecoolestname36.meshnode.radio.Link
import io.github.thecoolestname36.meshnode.radio.Mesh
import io.github.thecoolestname36.meshnode.radio.NEVER
import io.github.thecoolestname36.meshnode.radio.PUSHPIN
import io.github.thecoolestname36.meshnode.radio.Pin
import io.github.thecoolestname36.meshnode.radio.bearingTo
import io.github.thecoolestname36.meshnode.radio.canRepeat
import io.github.thecoolestname36.meshnode.radio.distanceTo
import io.github.thecoolestname36.meshnode.radio.emojiOf
import io.github.thecoolestname36.meshnode.radio.expires
import io.github.thecoolestname36.meshnode.radio.fitDescription
import io.github.thecoolestname36.meshnode.radio.fitName
import io.github.thecoolestname36.meshnode.radio.isFor
import io.github.thecoolestname36.meshnode.radio.isOwn
import org.meshtastic.proto.Waypoint

/** One waypoint, and what can be done with it. */
@Composable
fun WaypointScreen(
    mesh: Mesh,
    pin: Pin,
    now: Int,
    onEdit: () -> Unit,
    onSendAgain: () -> Unit,
    onDeleteForMe: () -> Unit,
    onDeleteForEveryone: () -> Unit,
) {
    val list = rememberTransformingLazyColumnState()
    val shape = rememberTransformationSpec()
    val canChange = pin.waypoint.isFor(mesh.ownNum)
    val where = mesh.nameOf(pin.chat)
    var isAsking by rememberSaveable { mutableStateOf<String?>(null) }
    ScreenScaffold(list) { padding ->
        TransformingLazyColumn(state = list, contentPadding = padding.aboveMenu()) {
            item { ListHeader { Text("${pin.emoji} ${pin.waypoint.name.ifBlank { "Waypoint" }}", textAlign = TextAlign.Center) } }
            if (pin.waypoint.description.isNotBlank()) {
                item {
                    Text(
                        pin.waypoint.description,
                        Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            items(mesh.factsOf(pin, now)) { (name, value) ->
                Column(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(name, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                    Text(value, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                }
            }
            if (pin.delivery.canRepeat) item { Centred("Send again", shape) { isAsking = AGAIN } }
            if (canChange) item { Centred("Edit", shape, isMain = !pin.delivery.canRepeat, onClick = onEdit) }
            if (canChange && mesh.link == Link.Connected) item { Centred("Delete for everyone", shape, isMain = false) { isAsking = EVERYONE } }
            item { Centred("Delete for me", shape, isMain = false) { isAsking = ME } }
        }
    }
    AlertDialog(
        visible = isAsking != null,
        onDismissRequest = { isAsking = null },
        title = { Text(if (isAsking == AGAIN) "Send to $where?" else "Delete waypoint?") },
        text = {
            val text = when (isAsking) {
                AGAIN -> "${pin.emoji} ${pin.waypoint.name}" + publicWarning(mesh, pin.chat)
                EVERYONE -> "For everybody in $where."
                else -> "Only on this watch."
            }
            Text(text, textAlign = TextAlign.Center)
        },
        confirmButton = {
            Confirm {
                val what = isAsking
                isAsking = null
                when (what) {
                    AGAIN -> onSendAgain()
                    EVERYONE -> onDeleteForEveryone()
                    ME -> onDeleteForMe()
                }
            }
        },
    )
}

/** Waypoints at one spot, which the map cannot show apart. */
@Composable
fun PinsScreen(pins: List<Pin>, now: Int, onOpen: (Pin) -> Unit) {
    val list = rememberTransformingLazyColumnState()
    val shape = rememberTransformationSpec()
    ScreenScaffold(list) { padding ->
        TransformingLazyColumn(state = list, contentPadding = padding.aboveMenu()) {
            item { ListHeader { Text("${pins.size} at this place") } }
            items(pins, key = { it.key }) { pin ->
                Field("${pin.emoji} ${pin.waypoint.name.ifBlank { "Waypoint" }}", agoText(pin.time, now), shape) { onOpen(pin) }
            }
        }
    }
}

private fun Mesh.factsOf(pin: Pin, now: Int): List<Pair<String, String>> {
    val place = pin.place
    val distance = place?.let { distanceTo(it) }?.let { "${distanceText(it)} ${compassText(bearingTo(place)!!)}" }
    return listOfNotNull(
        "Distance" to (distance ?: "Not known"),
        "From" to (if (pin.isOwn) "Me" else nodes[pin.from]?.longName ?: shortNameOf(pin.from)) + ", ${agoText(pin.time, now)}",
        "Shared with" to nameOf(pin.chat),
        if (pin.isOwn) "Status" to deliveryText(pin.delivery, pin.chat is Chat.With) else null,
        "Expires" to expiryText(pin.waypoint, now),
        when (val owner = pin.waypoint.locked_to) {
            0 -> null
            ownNum -> "Locked" to "To me"
            else -> "Locked" to "To ${shortNameOf(owner)}"
        },
    )
}

/**
 * Makes a waypoint, or changes one.
 *
 * @param pin the one to change, which goes to those who have it already, or null for a new one
 * @param start what it is at first
 * @param channel the channel for a new one until the user chooses, by index, or null as long as the radio has not told any
 */
@Composable
fun EditWaypointScreen(
    mesh: Mesh,
    pin: Pin?,
    start: Waypoint,
    channel: Int?,
    now: Int,
    onWriting: (Boolean) -> Unit,
    onSend: (Chat, Waypoint) -> Unit,
) {
    val list = rememberTransformingLazyColumnState()
    val shape = rememberTransformationSpec()
    var draft by rememberSaveable(stateSaver = WaypointSaver) { mutableStateOf(start) }
    var chosen by rememberSaveable { mutableStateOf<Int?>(null) }
    val target = chosen ?: channel
    var field by rememberSaveable { mutableStateOf(NAME) } // what is being typed
    var choosing by rememberSaveable { mutableStateOf<String?>(null) }
    var isAsking by rememberSaveable { mutableStateOf(false) }
    fun change(with: Waypoint.Builder.() -> Unit) {
        draft = draft.newBuilder().apply(with).build()
    }
    val input = rememberTextInput(onWriting) { typed ->
        when (field) {
            NAME -> change { name = fitName(typed) }
            ABOUT -> change { description = fitDescription(typed) }
            ICON -> change { icon = typed.codePointAt(0) }
        }
    }
    val chat = pin?.chat ?: target?.let(Chat::InChannel)
    ScreenScaffold(list) { padding ->
        TransformingLazyColumn(state = list, contentPadding = padding.aboveMenu()) {
            item { ListHeader { Text(if (pin == null) "New waypoint" else "Edit waypoint") } }
            item {
                Field("Name", draft.name.ifEmpty { "None yet" }, shape) {
                    field = NAME
                    input("Name")
                }
            }
            item { Field("Icon", emojiOf(draft.icon), shape) { choosing = ICON } }
            item {
                Field("Description", draft.description.ifEmpty { "None" }, shape) {
                    field = ABOUT
                    input("Description")
                }
            }
            // The input of the watch gives back no empty text.
            if (draft.description.isNotEmpty()) item { Centred("Remove description", shape, isMain = false) { change { description = "" } } }
            item { Field("Expires", expiryText(draft, now), shape) { choosing = EXPIRES } }
            item {
                val isLocked = draft.locked_to != 0
                SwitchButton(
                    checked = isLocked,
                    onCheckedChange = { change { locked_to = if (it) mesh.ownNum ?: 0 else 0 } },
                    enabled = mesh.ownNum != null,
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, shape),
                    transformation = SurfaceTransformation(shape).let { if (isLocked) it else Outlined(it) },
                    secondaryLabel = { Text(if (isLocked) "Only I can change it" else "Anybody can change it") },
                    label = { Text("Locked") },
                )
            }
            // A change goes to those who have the waypoint already, and to nobody else.
            if (pin == null) item { Field("Share with", chat?.let(mesh::nameOf) ?: "No channels yet", shape) { choosing = CHANNEL } }
            item { Centred("Send", shape, isEnabled = draft.name.isNotBlank() && chat != null) {
                    chosen = target // what the question names stays
                    isAsking = true
                } }
        }
    }
    Dialog(visible = choosing != null, onDismissRequest = { choosing = null }) {
        var last by rememberSaveable { mutableStateOf(ICON) } // still to be seen while the dialog goes away
        choosing?.let { last = it }
        when (last) {
            ICON -> Icons(
                onPick = {
                    change { icon = it }
                    choosing = null
                },
                onOther = {
                    choosing = null
                    field = ICON
                    input("Emoji")
                },
            )

            EXPIRES -> Choice("Expires", EXPIRIES.map { it.first }, isOn = { it == 0 && !draft.expires }) { place ->
                val hours = EXPIRIES[place].second
                change { expire = if (hours == null) NEVER else now + hours * 3600 }
                choosing = null
            }

            CHANNEL -> Choice("Share with", mesh.channels.map { it.name + if (it.hasPrivateKey) "" else " (public)" }, isOn = { mesh.channels[it].index == target }) { place ->
                chosen = mesh.channels[place].index
                choosing = null
            }
        }
    }
    AlertDialog(
        visible = isAsking && chat != null,
        onDismissRequest = { isAsking = false },
        title = { Text("Send to ${chat?.let(mesh::nameOf)}?") },
        text = { Text("${emojiOf(draft.icon)} ${draft.name}" + (chat?.let { publicWarning(mesh, it) } ?: ""), textAlign = TextAlign.Center) },
        confirmButton = {
            Confirm {
                if (isAsking && chat != null) onSend(chat, draft) // not again while the dialog goes away
                isAsking = false
            }
        },
    )
}

private fun publicWarning(mesh: Mesh, chat: Chat) =
    if (chat is Chat.InChannel && mesh.channels.find { it.index == chat.index }?.hasPrivateKey == false) {
        "\n\nEverybody can see this place."
    } else {
        ""
    }

/** Something that can be changed, with what it is now. */
@Composable
private fun TransformingLazyColumnItemScope.Field(name: String, value: String, shape: TransformationSpec, onClick: () -> Unit) = FilledTonalButton(
    border = Look.Outline,
    onClick = onClick,
    modifier = Modifier.fillMaxWidth().transformedHeight(this, shape),
    transformation = SurfaceTransformation(shape),
    secondaryLabel = { Text(value, maxLines = 2, overflow = TextOverflow.Ellipsis) },
    label = { Text(name) },
)

@Composable
private fun TransformingLazyColumnItemScope.Centred(
    text: String,
    shape: TransformationSpec,
    isMain: Boolean = true,
    isEnabled: Boolean = true,
    onClick: () -> Unit,
) {
    val modifier = Modifier.fillMaxWidth().transformedHeight(this, shape)
    val label = @Composable { Text(text, Modifier.fillMaxWidth(), textAlign = TextAlign.Center) }
    if (isMain) {
        Button(onClick, modifier, enabled = isEnabled, transformation = SurfaceTransformation(shape)) { label() }
    } else {
        FilledTonalButton(onClick, modifier, border = Look.Outline, transformation = SurfaceTransformation(shape)) { label() }
    }
}

@Composable
private fun Icons(onPick: (Int) -> Unit, onOther: () -> Unit) {
    val list = rememberTransformingLazyColumnState()
    val shape = rememberTransformationSpec()
    ScreenScaffold(list) { padding ->
        TransformingLazyColumn(state = list, contentPadding = padding) {
            items(ICONS.chunked(3)) { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
                    row.forEach { icon ->
                        TextButton(
                            onClick = { onPick(icon) },
                            modifier = Modifier.size(width = 56.dp, height = 48.dp),
                            colors = TextButtonDefaults.filledTonalTextButtonColors(),
                            border = Look.Outline,
                        ) { Text(emojiOf(icon), style = MaterialTheme.typography.titleLarge) }
                    }
                }
            }
            item { Centred("Other", shape, isMain = false, onClick = onOther) }
        }
    }
}

@Composable
private fun Choice(title: String, names: List<String>, isOn: (Int) -> Boolean, onPick: (Int) -> Unit) {
    val list = rememberTransformingLazyColumnState()
    val shape = rememberTransformationSpec()
    ScreenScaffold(list) { padding ->
        TransformingLazyColumn(state = list, contentPadding = padding) {
            item { ListHeader { Text(title) } }
            items(names.indices.toList()) { place ->
                RadioButton(
                    selected = isOn(place),
                    onSelect = { onPick(place) },
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, shape),
                    transformation = SurfaceTransformation(shape).let { if (isOn(place)) it else Outlined(it) },
                    label = { Text(names[place]) },
                )
            }
        }
    }
}

private val WaypointSaver = Saver<Waypoint, ByteArray>(save = { Waypoint.ADAPTER.encode(it) }, restore = { Waypoint.ADAPTER.decode(it) })

private const val NAME = "name"
private const val ABOUT = "description"
private const val ICON = "icon"
private const val EXPIRES = "expires"
private const val CHANNEL = "channel"

private const val AGAIN = "again"
private const val EVERYONE = "everyone"
private const val ME = "me"

/** How many hours from now. The official app offers any date, which is a lot to turn on a watch, and begins with eight hours. */
private val EXPIRIES = listOf("Never" to null, "1 hour" to 1, "4 hours" to 4, "8 hours" to 8, "1 day" to 24, "1 week" to 168)

/** A pin, flags, a house, a tent, a car, water, food, first aid, danger, a skull, a question, a star. */
private val ICONS = listOf(PUSHPIN, 0x1F6A9, 0x1F3C1, 0x1F3E0, 0x26FA, 0x1F697, 0x1F4A7, 0x1F354, 0x1F691, 0x26A0, 0x1F480, 0x2B50)
