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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.Button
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
import io.github.thecoolestname36.meshnode.radio.canRepeat
import io.github.thecoolestname36.meshnode.radio.chats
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
    /** Asks the node of a direct chat for its name and key. */
    onRequestInfo: () -> Unit,
    /** Told before and after the input of the watch covers the app. */
    onWriting: (Boolean) -> Unit,
    /** Given the text, and the message, by its id, that this one takes the place of. */
    onSend: (text: String, instead: Int?) -> Unit,
) {
    val name = mesh.nameOf(chat)
    val channel = (chat as? Chat.InChannel)?.let { mesh.channels.find { channel -> channel.index == it.index } }
    val node = (chat as? Chat.With)?.let { mesh.nodes[it.node] }
    val canWrite = channel != null || node?.hasKey == true
    val lacksKey = node != null && !node.hasKey
    val end = messages.size + if (lacksKey) 2 else 1 // "Write"; the header is item 0
    val list = rememberTransformingLazyColumnState(initialAnchorItemIndex = end)
    val shape = rememberTransformationSpec()
    var draft by rememberSaveable { mutableStateOf("") } // stays when it was sent, because the dialog shows it until it is gone
    var isAsking by rememberSaveable { mutableStateOf(false) }
    var again by rememberSaveable { mutableStateOf<Int?>(null) } // the message, by its id, that the draft takes the place of

    LaunchedEffect(messages.lastOrNull()?.id) {
        onRead()
        if (messages.isNotEmpty()) list.animateScrollToItem(end)
    }
    val input = rememberLauncherForActivityResult(StartActivityForResult()) { result ->
        onWriting(false)
        val typed = result.data?.let { RemoteInput.getResultsFromIntent(it)?.getCharSequence(TYPED) }?.toString()?.trim()
        if (!typed.isNullOrEmpty()) {
            again = null
            draft = typed
            isAsking = true
        }
    }
    ScreenScaffold(list) { padding ->
        TransformingLazyColumn(state = list, contentPadding = padding.aboveMenu()) {
            item {
                ListHeader(Modifier.transformedHeight(this, shape), transformation = SurfaceTransformation(shape)) {
                    Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            items(messages) { message ->
                val canTap = message.canRepeat && canWrite
                Bubble(
                    message,
                    head = when {
                        !message.isOwn -> "${mesh.writerOf(message)}, ${agoText(message.time, now)}"
                        canTap -> deliveryText(message.delivery, message.chat is Chat.With) + ", tap to repeat"
                        else -> deliveryText(message.delivery, message.chat is Chat.With)
                    },
                    modifier = Modifier.transformedHeight(this, shape),
                    onClick = {
                        again = message.id
                        draft = message.text
                        isAsking = true
                    }.takeIf { canTap },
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
                    onClick = {
                        onWriting(true)
                        runCatching { input.launch(inputIntent("To $name")) }.onFailure { onWriting(false) }
                    },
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
                if (isAsking && hasReason) onSend(fitting, again) // not again while the dialog goes away
                isAsking = false
            })
        },
    )
}

@Composable
private fun Bubble(message: Message, head: String, modifier: Modifier, onClick: (() -> Unit)?) {
    val side = if (message.isOwn) Alignment.CenterEnd else Alignment.CenterStart
    Box(modifier.fillMaxWidth().padding(vertical = 2.dp), contentAlignment = side) {
        val colours = MaterialTheme.colorScheme
        val shape = RoundedCornerShape(16.dp)
        val isGreen = message.isOwn && !message.canRepeat // one that did not get through stands out
        val text = if (isGreen) colours.onPrimary else colours.onSurface
        val outline = if (message.canRepeat) Look.Outline.copy(brush = SolidColor(Look.Warning)) else Look.Outline
        Column(
            Modifier.fillMaxWidth(0.88f)
                .background(if (isGreen) colours.primary else Look.Black, shape)
                .then(if (isGreen) Modifier else Modifier.border(outline, shape))
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            Text(
                head,
                color = if (message.canRepeat) Look.Warning else if (isGreen) text else colours.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall,
            )
            Text(message.text, color = text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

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
