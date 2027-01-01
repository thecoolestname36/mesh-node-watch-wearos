// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.radio

import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.update
import org.meshtastic.proto.MeshPacket
import org.meshtastic.proto.PortNum
import org.meshtastic.sdk.NodeId

/** Where messages belong together: a channel, by its index, or the node at the other end of direct messages, by its number. */
sealed interface Chat {
    data class InChannel(val index: Int) : Chat
    data class With(val node: Int) : Chat
}

/** A text. [id] is that of its packet, [from] the number of the node that wrote it. */
data class Message(
    val id: Int,
    val chat: Chat,
    val from: Int,
    val text: String,
    /** In seconds since 1970. */
    val time: Int,
    val delivery: Delivery = Delivery.Received,
    val isRead: Boolean = false,
    /** The [id] of the message in the same chat that this one answers, or 0. */
    val replyTo: Int = 0,
    /** Whether [text] is only an emoji, given to the message [replyTo]. */
    val isReaction: Boolean = false,
)

/** What became of a message. All but [Received] are for our own, also for those written on the radio itself. */
enum class Delivery {
    Received,

    /** On its way to the radio, which has not said yet that it took it. */
    Sending,

    /** The radio has it. */
    Sent,

    /** Another node was heard passing it on. Whether it arrived is not known. */
    Heard,

    /** The node that a direct message is for has confirmed it. */
    Delivered,

    /** It reached the radio of the node that a direct message is for, but that could not read it: it lacks our key, mostly. */
    Refused,

    /** It may have been sent, but nobody was heard passing it on. */
    Unconfirmed,

    /** It never left the radio. */
    NotSent,
}

/** The last messages of all chats, the newest last, in one small [file] on the watch. */
class Messages(file: File) {
    private val kept = Kept(file)
    private var inFile = read()
    private val all = MutableStateFlow(inFile)
    val list: StateFlow<List<Message>> = all.asStateFlow()

    /**
     * A radio can hand over a message twice, after a new connection for example. A reaction is news only when somebody gives it
     * to a message of ours.
     */
    fun add(message: Message) = all.update { messages ->
        val isNews = !message.isReaction || messages.any { it.isOwn && it.chat == message.chat && it.id == message.replyTo }
        when {
            messages.any { it.id == message.id && it.from == message.from } -> messages
            else -> (messages + if (isNews) message else message.copy(isRead = true)).takeLast(KEPT)
        }
    }

    /** The news can come in any order, so what is known already is not taken back by something that says less. */
    fun setDelivery(id: Int, delivery: Delivery) = all.update { messages ->
        messages.map { message ->
            if (message.id == id && message.isOwn && delivery.isNewsAfter(message.delivery)) message.copy(delivery = delivery) else message
        }
    }

    /** The connection has ended, so nothing more will be heard of what was on its way. */
    fun settle() = all.update { messages -> messages.map { it.copy(delivery = it.delivery.settled()) } }

    fun markRead(chat: Chat) = all.update { messages ->
        messages.map { if (it.chat == chat && !it.isRead) it.copy(isRead = true) else it }
    }

    /** Takes our own message [id] away, whatever became of it. */
    fun remove(id: Int) = all.update { messages -> messages.filterNot { it.id == id && it.isOwn } }

    /** Writes every change to the file, until it is cancelled. */
    suspend fun keep() = all.filter { it != inFile }.collect { messages ->
        val isKept = kept.replaceWith { out ->
            out.writeInt(FORMAT)
            out.writeInt(messages.size)
            messages.forEach {
                out.writeInt(it.id)
                out.writeChat(it.chat)
                out.writeInt(it.from)
                out.writeUTF(it.text)
                out.writeInt(it.time)
                out.writeUTF(it.delivery.name)
                out.writeBoolean(it.isRead)
                out.writeInt(it.replyTo)
                out.writeBoolean(it.isReaction)
            }
        }
        if (isKept) inFile = messages // else the messages stay until the app is closed
    }

    /** Deletes the file. What is in memory is not written any more. */
    fun delete() = kept.delete()

    private fun read(): List<Message> = kept.readWhole { from ->
        val format = from.readInt()
        if (format != FORMAT && format != WITHOUT_REPLIES) return@readWhole null
        val count = from.readInt()
        if (count !in 0..KEPT) return@readWhole null // damaged, and could ask for more memory than there is
        List(count) {
            Message(
                id = from.readInt(),
                chat = from.readChat(),
                from = from.readInt(),
                text = from.readUTF(),
                time = from.readInt(),
                delivery = Delivery.valueOf(from.readUTF()),
                isRead = from.readBoolean(),
                replyTo = if (format == FORMAT) from.readInt() else 0,
                isReaction = format == FORMAT && from.readBoolean(),
            ).let { it.copy(delivery = it.delivery.settled()) }
        }
    }.orEmpty()

    private companion object {
        const val FORMAT = 3
        const val WITHOUT_REPLIES = 2
        const val KEPT = 200
    }
}

val Message.isOwn get() = delivery != Delivery.Received

/** Whether it can be sent again: it did not get through, or nobody knows. */
val Message.canRepeat get() = delivery.canRepeat

val Delivery.canRepeat get() = this == Delivery.NotSent || this == Delivery.Unconfirmed || this == Delivery.Refused

/** Whether the radio still got something that was on its way to it is not known either. */
internal fun Delivery.settled() = if (this == Delivery.Sending || this == Delivery.Sent) Delivery.Unconfirmed else this

/** News can come in any order, so what is known already is not taken back by something that says less. */
internal fun Delivery.isNewsAfter(before: Delivery) = when (this) {
    Delivery.Delivered -> true
    Delivery.Refused -> before != Delivery.Delivered
    Delivery.Heard -> before != Delivery.Delivered && before != Delivery.Refused
    else -> before == Delivery.Sending || before == Delivery.Sent
}

/**
 * The channels, then the nodes that wrote to us or we to them, the latest first. A channel that the radio no longer has, or
 * has not told yet, is among them as long as there are messages from it: they can still be read.
 */
fun Mesh.chats(messages: List<Message>): List<Chat> {
    val chats = messages.reversed().filter { !it.isReaction || !it.isRead }.map { it.chat }.distinct()
    val inUse = channels.map { Chat.InChannel(it.index) }
    return inUse + (chats.filterIsInstance<Chat.InChannel>() - inUse.toSet()).sortedBy { it.index } + chats.filterIsInstance<Chat.With>()
}

/**
 * The text that somebody else wrote to a whole channel or to us alone, or that was written on our radio itself, or null when
 * this is something else.
 */
fun MeshPacket.textMessage(ownNum: Int?, now: Int): Message? {
    val data = decoded ?: return null
    if (data.portnum != PortNum.TEXT_MESSAGE_APP) return null
    val isOwn = from == ownNum
    val chat = when {
        to == NodeId.BROADCAST.raw -> Chat.InChannel(channel)
        isOwn -> Chat.With(to)
        to == ownNum -> Chat.With(from)
        else -> return null
    }
    val text = data.payload.utf8()
    return Message(
        id = id,
        chat = chat,
        from = from,
        text = text,
        time = rx_time?.takeIf { it != 0 } ?: now,
        delivery = if (isOwn) Delivery.Sent else Delivery.Received,
        isRead = isOwn,
        replyTo = data.reply_id,
        isReaction = data.emoji != 0 && data.reply_id != 0, // as the official app tells them
    )
}

/** What fits in one message. The official apps have the same limit. */
fun fitMessage(text: String): String = text.fit(MESSAGE_BYTES)

/** The start of it, cut between two characters. */
internal fun String.fit(bytes: Int): String {
    var end = length
    while (substring(0, end).encodeToByteArray().size > bytes) end = offsetByCodePoints(end, -1)
    return substring(0, end)
}

private const val MESSAGE_BYTES = 200
