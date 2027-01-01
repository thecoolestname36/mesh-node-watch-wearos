// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.radio

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.update
import org.meshtastic.proto.MeshPacket
import org.meshtastic.proto.PortNum
import org.meshtastic.sdk.NodeId
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException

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
class Messages(private val file: File) {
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
            val isNews = when (delivery) {
                Delivery.Delivered -> true
                Delivery.Refused -> message.delivery != Delivery.Delivered
                Delivery.Heard -> message.delivery != Delivery.Delivered && message.delivery != Delivery.Refused
                else -> message.delivery == Delivery.Sending || message.delivery == Delivery.Sent
            }
            if (message.id == id && message.isOwn && isNews) message.copy(delivery = delivery) else message
        }
    }

    /** The connection has ended, so nothing more will be heard of what was on its way. */
    fun settle() = all.update { messages -> messages.map(Message::settled) }

    fun markRead(chat: Chat) = all.update { messages ->
        messages.map { if (it.chat == chat && !it.isRead) it.copy(isRead = true) else it }
    }

    /** Takes our own message [id] away, whatever became of it. */
    fun remove(id: Int) = all.update { messages -> messages.filterNot { it.id == id && it.isOwn } }

    /** Writes every change to the file, until it is cancelled. */
    suspend fun keep() = all.filter { it != inFile }.collect { messages ->
        val unfinished = File(file.path + ".new")
        try {
            val stream = unfinished.outputStream()
            DataOutputStream(stream.buffered()).use { out ->
                out.writeInt(FORMAT)
                out.writeInt(messages.size)
                messages.forEach {
                    out.writeInt(it.id)
                    out.writeBoolean(it.chat is Chat.With)
                    out.writeInt(if (it.chat is Chat.With) it.chat.node else (it.chat as Chat.InChannel).index)
                    out.writeInt(it.from)
                    out.writeUTF(it.text)
                    out.writeInt(it.time)
                    out.writeUTF(it.delivery.name)
                    out.writeBoolean(it.isRead)
                    out.writeInt(it.replyTo)
                    out.writeBoolean(it.isReaction)
                }
                out.flush()
                stream.fd.sync() // or a battery that dies now could leave an empty file under the good name
            }
            if (unfinished.renameTo(file)) inFile = messages
        } catch (_: IOException) {
            // The watch is full. The messages stay until the app is closed.
        }
    }

    private fun read(): List<Message> = try {
        DataInputStream(file.inputStream().buffered()).use { from ->
            val format = from.readInt()
            if (format != FORMAT && format != WITHOUT_REPLIES) return emptyList()
            val count = from.readInt()
            if (count !in 0..KEPT) return emptyList() // damaged, and could ask for more memory than there is
            List(count) {
                Message(
                    id = from.readInt(),
                    chat = if (from.readBoolean()) Chat.With(from.readInt()) else Chat.InChannel(from.readInt()),
                    from = from.readInt(),
                    text = from.readUTF(),
                    time = from.readInt(),
                    delivery = Delivery.valueOf(from.readUTF()),
                    isRead = from.readBoolean(),
                    replyTo = if (format == FORMAT) from.readInt() else 0,
                    isReaction = format == FORMAT && from.readBoolean(),
                ).settled()
            }
        }
    } catch (_: IOException) { // also when there is no file yet
        emptyList()
    } catch (_: IllegalArgumentException) {
        emptyList()
    }

    private companion object {
        const val FORMAT = 3
        const val WITHOUT_REPLIES = 2
        const val KEPT = 200
    }
}

val Message.isOwn get() = delivery != Delivery.Received

/** Whether it can be sent again: it did not get through, or nobody knows. */
val Message.canRepeat get() = delivery == Delivery.NotSent || delivery == Delivery.Unconfirmed || delivery == Delivery.Refused

/** Whether the radio still got a message that was on its way to it is not known either. */
private fun Message.settled() =
    if (delivery == Delivery.Sending || delivery == Delivery.Sent) copy(delivery = Delivery.Unconfirmed) else this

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

/** What fits in one message: the start of [text], cut between two characters. The official apps have the same limit. */
fun fitMessage(text: String): String {
    var end = text.length
    while (text.substring(0, end).encodeToByteArray().size > MESSAGE_BYTES) end = text.offsetByCodePoints(end, -1)
    return text.substring(0, end)
}

private const val MESSAGE_BYTES = 200
