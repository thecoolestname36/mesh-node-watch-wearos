// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.ui

import android.app.RemoteInput
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import androidx.wear.input.RemoteInputIntentHelper
import io.github.thecoolestname36.meshnode.radio.Delivery
import io.github.thecoolestname36.meshnode.radio.Mesh
import io.github.thecoolestname36.meshnode.radio.MeshChannel
import io.github.thecoolestname36.meshnode.radio.Message
import io.github.thecoolestname36.meshnode.radio.fitMessage

/** The channels, each with its last message. */
@Composable
fun ChatsScreen(mesh: Mesh, messages: List<Message>, onOpen: (channel: Int) -> Unit) {
    // Without a radio the names of the channels are not known, but what was written in them can still be read.
    val channels = mesh.channels.map { it.index to it.name }
        .ifEmpty { messages.map { it.channel }.distinct().sorted().map { it to "Channel $it" } }
    val list = rememberTransformingLazyColumnState()
    val shape = rememberTransformationSpec() // rows get smaller towards the round edge
    ScreenScaffold(list) { padding ->
        TransformingLazyColumn(state = list, contentPadding = padding) {
            item {
                ListHeader(Modifier.transformedHeight(this, shape), transformation = SurfaceTransformation(shape)) {
                    Text(if (channels.isEmpty()) "No channels yet" else "Chat")
                }
            }
            items(channels, key = { (index, _) -> index }) { (index, name) ->
                val inChannel = messages.filter { it.channel == index }
                val unread = inChannel.count { !it.isRead }
                FilledTonalButton(
                    onClick = { onOpen(index) },
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, shape),
                    transformation = SurfaceTransformation(shape),
                    secondaryLabel = {
                        val last = inChannel.lastOrNull()
                        Text(
                            if (last == null) "No messages" else "${mesh.writerOf(last)}: ${last.text}",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    label = { Text(if (unread > 0) "$name, $unread new" else name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
        }
    }
}

/** The messages of one channel, the newest at the bottom, and a button to write one. [channel] is null while the radio has not told it. */
@Composable
fun ChatScreen(
    mesh: Mesh,
    index: Int,
    channel: MeshChannel?,
    messages: List<Message>,
    now: Int,
    onRead: () -> Unit,
    /** Told before and after the input of the watch covers the app. */
    onWriting: (Boolean) -> Unit,
    onSend: (text: String, instead: Message?) -> Unit,
) {
    val list = rememberTransformingLazyColumnState(initialAnchorItemIndex = messages.size) // the header is item 0
    val shape = rememberTransformationSpec()
    var draft by rememberSaveable { mutableStateOf<String?>(null) }
    var again by remember { mutableStateOf<Message?>(null) } // the message that the draft takes the place of

    LaunchedEffect(messages.lastOrNull()?.id) {
        onRead()
        if (messages.isNotEmpty()) list.animateScrollToItem(messages.size)
    }
    val input = rememberLauncherForActivityResult(StartActivityForResult()) { result ->
        onWriting(false)
        val typed = result.data?.let { RemoteInput.getResultsFromIntent(it)?.getCharSequence(TYPED) }?.toString()?.trim()
        if (!typed.isNullOrEmpty()) {
            again = null
            draft = typed
        }
    }
    ScreenScaffold(
        list,
        edgeButton = {
            EdgeButton(
                onClick = {
                    onWriting(true)
                    runCatching { input.launch(inputIntent("To ${channel?.name}")) }.onFailure { onWriting(false) }
                },
                buttonSize = EdgeButtonSize.Small,
                enabled = channel != null,
            ) { Text("Write") }
        },
    ) { padding ->
        TransformingLazyColumn(state = list, contentPadding = padding) {
            item {
                ListHeader(Modifier.transformedHeight(this, shape), transformation = SurfaceTransformation(shape)) {
                    Text(channel?.name ?: "Channel $index", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            items(messages) { message ->
                val canRepeat = message.delivery == Delivery.NotSent || message.delivery == Delivery.Unconfirmed
                Bubble(
                    message,
                    head = if (message.isOwn) deliveryText(message.delivery) else "${mesh.writerOf(message)}, ${agoText(message.time, now)}",
                    onClick = if (canRepeat) {
                        {
                            again = message
                            draft = message.text
                        }
                    } else {
                        null
                    },
                    modifier = Modifier.transformedHeight(this, shape),
                )
            }
        }
    }

    // Everything that is sent passes here, so that nothing goes out that was heard or typed wrong.
    val fitting = draft?.let(::fitMessage)
    AlertDialog(
        visible = fitting != null && channel != null,
        onDismissRequest = { draft = null },
        title = { Text(if (fitting == draft) "Send to ${channel?.name}?" else "Too long. Send this much?") },
        text = {
            Text(
                if (channel?.hasPrivateKey == false) "$fitting\n\nEverybody can read this channel." else fitting.orEmpty(),
                textAlign = TextAlign.Center,
            )
        },
        confirmButton = {
            AlertDialogDefaults.ConfirmButton(onClick = {
                fitting?.let { onSend(it, again) }
                draft = null
            })
        },
    )
}

@Composable
private fun Bubble(message: Message, head: String, onClick: (() -> Unit)?, modifier: Modifier) =
    Box(modifier.fillMaxWidth().padding(vertical = 2.dp), contentAlignment = if (message.isOwn) Alignment.CenterEnd else Alignment.CenterStart) {
        val colors = MaterialTheme.colorScheme
        Column(
            Modifier.fillMaxWidth(0.88f)
                .background(if (message.isOwn) colors.primaryContainer else colors.surfaceContainer, RoundedCornerShape(16.dp))
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            Text(
                head,
                color = if (onClick != null) colors.error else colors.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall,
            )
            Text(message.text, style = MaterialTheme.typography.bodyMedium)
        }
    }

private val Message.isOwn get() = delivery != Delivery.Received

private fun Mesh.writerOf(message: Message): String =
    if (message.isOwn) "Me" else nodes[message.from]?.shortName ?: "%08x".format(message.from).takeLast(4)

private fun deliveryText(delivery: Delivery): String = when (delivery) {
    Delivery.Received -> ""
    Delivery.Sending -> "Sending"
    Delivery.Sent -> "Sent"
    Delivery.Heard -> "Passed on"
    Delivery.Unconfirmed -> "Not confirmed, tap to repeat"
    Delivery.NotSent -> "Not sent, tap to repeat"
}

/** The input that belongs to the watch: its keyboard, and speech when the watch offers that. */
private fun inputIntent(title: String): Intent = RemoteInputIntentHelper.createActionRemoteInputIntent().also {
    RemoteInputIntentHelper.putRemoteInputsExtra(it, listOf(RemoteInput.Builder(TYPED).setLabel(title).build()))
    RemoteInputIntentHelper.putTitleExtra(it, title)
}

private const val TYPED = "typed"
