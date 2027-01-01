// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.ui

import android.app.RemoteInput
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.Dialog
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TextButton
import androidx.wear.compose.material3.TextButtonDefaults
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import androidx.wear.input.RemoteInputIntentHelper
import io.github.thecoolestname36.meshnode.radio.Chat
import io.github.thecoolestname36.meshnode.radio.Delivery
import io.github.thecoolestname36.meshnode.radio.Entry
import io.github.thecoolestname36.meshnode.radio.Mesh
import io.github.thecoolestname36.meshnode.radio.Message
import io.github.thecoolestname36.meshnode.radio.QUICK_REACTIONS
import io.github.thecoolestname36.meshnode.radio.Reaction
import io.github.thecoolestname36.meshnode.radio.canRepeat
import io.github.thecoolestname36.meshnode.radio.chats
import io.github.thecoolestname36.meshnode.radio.entries
import io.github.thecoolestname36.meshnode.radio.fitMessage
import io.github.thecoolestname36.meshnode.radio.isOwn

/** All chats, each with the last message. */
@Composable
fun ChatsScreen(mesh: Mesh, messages: List<Message>, onOpen: (Chat) -> Unit) {
    val chats = mesh.chats(messages)
    val list = rememberTransformingLazyColumnState()
    val shape = rememberTransformationSpec() // rows get smaller towards the round edge
    ScreenScaffold(list) { padding ->
        TransformingLazyColumn(state = list, contentPadding = padding.aboveMenu()) {
            item {
                ListHeader(Modifier.transformedHeight(this, shape), transformation = SurfaceTransformation(shape)) {
                    Text(if (chats.isEmpty()) "No channels yet" else "Messages")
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
                        val last = inChat.lastOrNull { !it.isReaction || !it.isRead }
                        Text(
                            when {
                                last == null -> "No messages"
                                last.isReaction -> "${mesh.writerOf(last)} reacted ${last.text}"
                                else -> "${mesh.writerOf(last)}: ${last.text}"
                            },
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
    /** Asks the node of a direct chat for its name and key. */
    onRequestInfo: () -> Unit,
    /** Told before and after the input of the watch covers the app. */
    onWriting: (Boolean) -> Unit,
    /** Given the text, the message, by its id, that it answers, or 0, and the one that it takes the place of. */
    onSend: (text: String, replyTo: Int, instead: Int?) -> Unit,
    /** Gives an emoji to a message. */
    onReact: (emoji: String, message: Message) -> Unit,
) {
    val name = mesh.nameOf(chat)
    val channel = (chat as? Chat.InChannel)?.let { mesh.channels.find { channel -> channel.index == it.index } }
    val node = (chat as? Chat.With)?.let { mesh.nodes[it.node] }
    val canWrite = channel != null || node?.hasKey == true
    val lacksKey = node != null && !node.hasKey
    val entries = remember(messages) { messages.entries() }
    val end = entries.size + if (lacksKey) 2 else 1 // "Write"; the header is item 0
    val list = rememberTransformingLazyColumnState(initialAnchorItemIndex = end)
    val shape = rememberTransformationSpec()
    var draft by rememberSaveable { mutableStateOf("") } // stays when it was sent, because the dialog shows it until it is gone
    var isAsking by rememberSaveable { mutableStateOf(false) }
    var again by rememberSaveable { mutableStateOf<Int?>(null) } // the message, by its id, that the draft takes the place of
    var replyTo by rememberSaveable { mutableIntStateOf(0) } // the one that the draft answers
    var opened by rememberSaveable { mutableStateOf<String?>(null) } // which one was pressed, see keyOf

    LaunchedEffect(messages.lastOrNull()?.id) { onRead() }
    LaunchedEffect(entries.lastOrNull()?.message?.id) { if (entries.isNotEmpty()) list.animateScrollToItem(end) }
    val input = rememberLauncherForActivityResult(StartActivityForResult()) { result ->
        onWriting(false)
        val typed = result.data?.let { RemoteInput.getResultsFromIntent(it)?.getCharSequence(TYPED) }?.toString()?.trim()
        if (!typed.isNullOrEmpty()) {
            again = null
            draft = typed
            isAsking = true
        }
    }
    val write = { answered: Message? ->
        replyTo = answered?.id ?: 0
        onWriting(true)
        val title = if (answered == null) "To $name" else "Reply to ${mesh.writerOf(answered)}"
        runCatching { input.launch(inputIntent(title)) }.onFailure { onWriting(false) }
        Unit
    }
    ScreenScaffold(list) { padding ->
        TransformingLazyColumn(state = list, contentPadding = padding.aboveMenu()) {
            item {
                ListHeader(Modifier.transformedHeight(this, shape), transformation = SurfaceTransformation(shape)) {
                    Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            items(entries) { entry ->
                val message = entry.message
                val canTap = message.canRepeat && canWrite
                Bubble(
                    entry,
                    answered = entry.answered?.let { "${mesh.writerOf(it)}: ${it.text}" },
                    head = when {
                        !message.isOwn -> "${mesh.writerOf(message)}, ${agoText(message.time, now)}"
                        canTap -> deliveryText(message.delivery, message.chat is Chat.With) + ", tap to repeat"
                        else -> deliveryText(message.delivery, message.chat is Chat.With)
                    },
                    onClick = {
                        if (canTap) {
                            again = message.id
                            draft = message.text
                            replyTo = message.replyTo
                            isAsking = true
                        } else {
                            opened = keyOf(message)
                        }
                    },
                )
            }
            if (lacksKey) {
                item {
                    Text(
                        "Your radio does not know the key of this node yet, so it cannot send it anything in private.",
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).transformedHeight(this, shape),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                item {
                    FilledTonalButton(
                        border = Look.Outline,
                        onClick = onRequestInfo,
                        modifier = Modifier.fillMaxWidth().transformedHeight(this, shape),
                        transformation = SurfaceTransformation(shape),
                    ) { Text("Request user info") }
                }
            }
            item {
                Button(
                    onClick = { write(null) },
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, shape),
                    enabled = canWrite,
                    transformation = SurfaceTransformation(shape),
                ) { Text("Write", Modifier.fillMaxWidth(), textAlign = TextAlign.Center) }
            }
        }
    }

    // Everything that is sent passes here, so that nothing goes out that was heard or typed wrong.
    val fitting = fitMessage(draft)
    // A message may get through while the question is open whether to repeat it. Then there is nothing left to ask.
    val hasReason = again == null || messages.any { it.id == again && it.canRepeat }
    LaunchedEffect(hasReason) { if (!hasReason) isAsking = false }
    val pressed = entries.find { keyOf(it.message) == opened }
    var last by remember { mutableStateOf<Entry?>(null) } // still to be seen while the dialog goes away
    if (pressed != null) last = pressed
    Dialog(visible = pressed != null, onDismissRequest = { opened = null }) {
        last?.let { pressed ->
            MessageScreen(
                pressed, mesh::writerOf, canWrite,
                onReact = { emoji ->
                    opened = null
                    onReact(emoji, pressed.message)
                },
                onReply = {
                    opened = null
                    write(pressed.message)
                },
            )
        }
    }
    AlertDialog(
        visible = isAsking && hasReason && canWrite,
        onDismissRequest = { isAsking = false },
        title = { Text(if (fitting == draft) "Send to $name?" else "Too long. Send this much?") },
        text = {
            Text(
                if (channel?.hasPrivateKey == false) "$fitting\n\nEverybody can read this channel." else fitting,
                textAlign = TextAlign.Center,
            )
        },
        confirmButton = {
            AlertDialogDefaults.ConfirmButton(onClick = {
                if (isAsking && hasReason) onSend(fitting, replyTo, again) // not again while the dialog goes away
                isAsking = false
            })
        },
    )
}

@Composable
private fun Bubble(entry: Entry, answered: String?, head: String, onClick: () -> Unit) {
    val message = entry.message
    val side = if (message.isOwn) Alignment.End else Alignment.Start
    // It keeps its height near the edge, where other rows get smaller: what is in it does not, and would lie over the next one.
    Column(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalAlignment = side) {
        val colours = MaterialTheme.colorScheme
        val shape = RoundedCornerShape(16.dp)
        val isGreen = message.isOwn && !message.canRepeat // one that did not get through stands out
        val text = if (isGreen) colours.onPrimary else colours.onSurface
        val outline = if (message.canRepeat) Look.Outline.copy(brush = SolidColor(Look.Warning)) else Look.Outline
        Column(
            Modifier.fillMaxWidth(0.88f)
                .background(if (isGreen) colours.primary else Look.Black, shape)
                .then(if (isGreen) Modifier else Modifier.border(outline, shape))
                .clip(shape)
                .clickable(onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            Text(
                head,
                color = if (message.canRepeat) Look.Warning else if (isGreen) text else colours.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall,
            )
            if (answered != null) {
                Text(
                    answered,
                    Modifier.fillMaxWidth().padding(vertical = 3.dp)
                        .background(if (isGreen) colours.primaryDim else colours.primaryContainer, RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp).semantics { contentDescription = "Answers $answered" },
                    color = if (isGreen) text else colours.onPrimaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Text(message.text, color = text, style = MaterialTheme.typography.bodyMedium)
        }
        if (entry.reactions.isNotEmpty()) {
            FlowRow(Modifier.fillMaxWidth(0.88f).padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(4.dp, side)) {
                entry.reactions.forEach { Chip(it) }
            }
        }
    }
}

/** An emoji below the message that it was given to, and how many gave it. Ours has an outline, in clay when it did not get through. */
@Composable
private fun Chip(reaction: Reaction) {
    val outline = reaction.own?.let { if (it.canRepeat) Look.Warning else Look.Node } ?: Look.Colours.outlineVariant
    Text(
        if (reaction.by.size > 1) "${reaction.emoji} ${reaction.by.size}" else reaction.emoji,
        Modifier.widthIn(max = 80.dp).background(Look.Black, CircleShape).border(1.5.dp, outline, CircleShape)
            .padding(horizontal = 8.dp, vertical = 2.dp),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        style = MaterialTheme.typography.labelMedium,
    )
}

/** What can be done with a message that was pressed: as in the official app, give it an emoji or answer it. */
@Composable
private fun MessageScreen(entry: Entry, writerOf: (Message) -> String, canWrite: Boolean, onReact: (String) -> Unit, onReply: () -> Unit) {
    val list = rememberTransformingLazyColumnState()
    val shape = rememberTransformationSpec()
    ScreenScaffold(list) { padding ->
        TransformingLazyColumn(state = list, contentPadding = padding) {
            item {
                Text(
                    "${writerOf(entry.message)}: ${entry.message.text}",
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).transformedHeight(this, shape),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (canWrite) {
                items(QUICK_REACTIONS.chunked(3)) { emojis ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    ) {
                        emojis.forEach { emoji ->
                            TextButton(
                                onClick = { onReact(emoji) },
                                modifier = Modifier.size(width = 56.dp, height = 48.dp),
                                colors = TextButtonDefaults.filledTonalTextButtonColors(),
                                border = Look.Outline,
                            ) { Text(emoji, style = MaterialTheme.typography.titleLarge) }
                        }
                    }
                }
                item {
                    Button(
                        onClick = onReply,
                        modifier = Modifier.fillMaxWidth().transformedHeight(this, shape),
                        transformation = SurfaceTransformation(shape),
                    ) { Text("Reply", Modifier.fillMaxWidth(), textAlign = TextAlign.Center) }
                }
            }
            items(entry.reactions) { reaction ->
                Text(
                    "${reaction.emoji} ${reaction.by.joinToString(transform = writerOf)}",
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).transformedHeight(this, shape),
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/** Each sender numbers its own messages. */
private fun keyOf(message: Message) = "${message.from} ${message.id}"

private fun Mesh.writerOf(message: Message): String =
    if (message.isOwn) "Me" else nodes[message.from]?.shortName ?: "%08x".format(message.from).takeLast(4)

private fun Mesh.nameOf(chat: Chat): String = when (chat) {
    is Chat.InChannel -> channels.find { it.index == chat.index }?.name ?: "Channel ${chat.index}"
    is Chat.With -> nodes[chat.node]?.longName ?: "!%08x".format(chat.node)
}

/** In the official app's words, where it has them. A repeat says less about a direct message: it is for one node only. */
internal fun deliveryText(delivery: Delivery, isDirect: Boolean): String = when (delivery) {
    Delivery.Received -> ""
    Delivery.Sending -> "Sending"
    Delivery.Sent -> "Sent"
    Delivery.Heard -> if (isDirect) "Relayed, not confirmed by recipient" else "Delivered to mesh"
    Delivery.Delivered -> "Delivered to recipient"
    Delivery.Refused -> "Not delivered"
    Delivery.Unconfirmed -> "Not confirmed"
    Delivery.NotSent -> "Not sent"
}

/** The input that belongs to the watch: its keyboard, and speech when the watch offers that. */
private fun inputIntent(title: String): Intent = RemoteInputIntentHelper.createActionRemoteInputIntent().also {
    RemoteInputIntentHelper.putRemoteInputsExtra(it, listOf(RemoteInput.Builder(TYPED).setLabel(title).build()))
    RemoteInputIntentHelper.putTitleExtra(it, title)
}

private const val TYPED = "typed"
