// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.ui

import android.app.RemoteInput
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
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
import io.github.thecoolestname36.meshnode.radio.Chat
import io.github.thecoolestname36.meshnode.radio.Delivery
import io.github.thecoolestname36.meshnode.radio.Mesh
import io.github.thecoolestname36.meshnode.radio.Message
import io.github.thecoolestname36.meshnode.radio.fitMessage
import io.github.thecoolestname36.meshnode.radio.isOwn

/** The channels and the nodes that wrote to us or we to them, each with the last message. */
@Composable
fun ChatsScreen(mesh: Mesh, messages: List<Message>, onOpen: (Chat) -> Unit) {
    // Without a radio the names of the channels are not known, but what was written in them can still be read.
    val channels = mesh.channels.map { Chat.InChannel(it.index) }
        .ifEmpty { messages.map { it.chat }.filterIsInstance<Chat.InChannel>().distinct().sortedBy { it.index } }
    val chats = channels + messages.reversed().map { it.chat }.filterIsInstance<Chat.With>().distinct()
    val list = rememberTransformingLazyColumnState()
    val shape = rememberTransformationSpec() // rows get smaller towards the round edge
    ScreenScaffold(list) { padding ->
        TransformingLazyColumn(state = list, contentPadding = padding) {
            item {
                ListHeader(Modifier.transformedHeight(this, shape), transformation = SurfaceTransformation(shape)) {
                    Text(if (chats.isEmpty()) "No channels yet" else "Chat")
                }
            }
            items(chats) { chat ->
                val name = mesh.nameOf(chat)
                val inChat = messages.filter { it.chat == chat }
                val unread = inChat.count { !it.isRead }
                FilledTonalButton(
                    border = Look.Outline,
                    onClick = { onOpen(chat) },
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, shape),
                    transformation = SurfaceTransformation(shape),
                    secondaryLabel = {
                        val last = inChat.lastOrNull()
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

/** The messages of one chat, the newest at the bottom, and a button to write one. */
@Composable
fun ChatScreen(
    mesh: Mesh,
    chat: Chat,
    messages: List<Message>,
    now: Int,
    onRead: () -> Unit,
    /** Told before and after the input of the watch covers the app. */
    onWriting: (Boolean) -> Unit,
    onSend: (text: String, instead: Message?) -> Unit,
) {
    val name = mesh.nameOf(chat)
    val channel = (chat as? Chat.InChannel)?.let { mesh.channels.find { channel -> channel.index == it.index } }
    val node = (chat as? Chat.With)?.let { mesh.nodes[it.node] }
    val canWrite = channel != null || node?.hasKey == true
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
                    runCatching { input.launch(inputIntent("To $name")) }.onFailure { onWriting(false) }
                },
                buttonSize = EdgeButtonSize.Small,
                enabled = canWrite,
            ) { Text("Write") }
        },
    ) { padding ->
        TransformingLazyColumn(state = list, contentPadding = padding) {
            item {
                ListHeader(Modifier.transformedHeight(this, shape), transformation = SurfaceTransformation(shape)) {
                    Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
            if (node != null && !node.hasKey) {
                item {
                    Text(
                        "Your radio does not know the key of this node yet, so it cannot send it anything in private.",
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).transformedHeight(this, shape),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }

    // Everything that is sent passes here, so that nothing goes out that was heard or typed wrong.
    val fitting = draft?.let(::fitMessage)
    AlertDialog(
        visible = fitting != null && canWrite,
        onDismissRequest = { draft = null },
        title = { Text(if (fitting == draft) "Send to $name?" else "Too long. Send this much?") },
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
        val shape = RoundedCornerShape(16.dp)
        val canRepeat = onClick != null
        val isGreen = message.isOwn && !canRepeat // one that did not get through stands out
        val text = if (isGreen) colors.onPrimary else colors.onSurface
        Column(
            Modifier.fillMaxWidth(0.88f)
                .background(if (isGreen) colors.primary else Color.Black, shape)
                .then(if (isGreen) Modifier else Modifier.border(if (canRepeat) Look.Outline.copy(brush = SolidColor(Look.Warning)) else Look.Outline, shape))
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            Text(
                head,
                color = if (canRepeat) Look.Warning else if (isGreen) text else colors.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall,
            )
            Text(message.text, color = text, style = MaterialTheme.typography.bodyMedium)
        }
    }

private fun Mesh.writerOf(message: Message): String =
    if (message.isOwn) "Me" else nodes[message.from]?.shortName ?: "%08x".format(message.from).takeLast(4)

private fun Mesh.nameOf(chat: Chat): String = when (chat) {
    is Chat.InChannel -> channels.find { it.index == chat.index }?.name ?: "Channel ${chat.index}"
    is Chat.With -> nodes[chat.node]?.longName ?: "!%08x".format(chat.node)
}

private fun deliveryText(delivery: Delivery): String = when (delivery) {
    Delivery.Received -> ""
    Delivery.Sending -> "Sending"
    Delivery.Sent -> "Sent"
    Delivery.Heard -> "Passed on"
    Delivery.Delivered -> "Delivered"
    Delivery.Unconfirmed -> "Not confirmed, tap to repeat"
    Delivery.NotSent -> "Not sent, tap to repeat"
}

/** The input that belongs to the watch: its keyboard, and speech when the watch offers that. */
private fun inputIntent(title: String): Intent = RemoteInputIntentHelper.createActionRemoteInputIntent().also {
    RemoteInputIntentHelper.putRemoteInputsExtra(it, listOf(RemoteInput.Builder(TYPED).setLabel(title).build()))
    RemoteInputIntentHelper.putTitleExtra(it, title)
}

private const val TYPED = "typed"
