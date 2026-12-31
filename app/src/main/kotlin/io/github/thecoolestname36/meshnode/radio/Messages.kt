// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.radio

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.update
import org.meshtastic.proto.PortNum
import org.meshtastic.sdk.NodeId
import org.meshtastic.sdk.RadioSessionEvent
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
)

/** What became of a message. All but [Received] are for our own. */
enum class Delivery {
    Received,

    /** On its way to the radio. */
    Sending,

    /** The radio has it. */
    Sent,

    /** Another node was heard passing it on. Whether it arrived is not known. */
    Heard,

    /** The node that a direct message is for has confirmed it. */
    Delivered,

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

    /** A radio can hand over a message twice, after a new connection for example. */
    fun add(message: Message) = all.update { messages ->
        if (messages.any { it.id == message.id && it.from == message.from }) messages else (messages + message).takeLast(KEPT)
    }

    /** The news can come in any order, so what is known already is not taken back by something that says less. */
    fun setDelivery(id: Int, delivery: Delivery) = all.update { messages ->
        messages.map { message ->
            val isNews = when (delivery) {
                Delivery.Delivered -> true
                Delivery.Heard -> message.delivery != Delivery.Delivered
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

    fun remove(message: Message) = all.update { it - message }

    fun forget() {
        all.value = emptyList()
    }

    /** Writes every change to the file, until it is cancelled. */
    suspend fun keep() = all.filter { it != inFile }.collect { messages ->
        val unfinished = File(file.path + ".new")
        try {
            DataOutputStream(unfinished.outputStream().buffered()).use { out ->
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
                }
            }
            if (unfinished.renameTo(file)) inFile = messages
        } catch (_: IOException) {
            // The watch is full. The messages stay until the app is closed.
        }
    }

    private fun read(): List<Message> = try {
        DataInputStream(file.inputStream().buffered()).use { from ->
            if (from.readInt() != FORMAT) return emptyList()
            List(from.readInt()) {
                Message(
                    id = from.readInt(),
                    chat = if (from.readBoolean()) Chat.With(from.readInt()) else Chat.InChannel(from.readInt()),
                    from = from.readInt(),
                    text = from.readUTF(),
                    time = from.readInt(),
                    delivery = Delivery.valueOf(from.readUTF()),
                    isRead = from.readBoolean(),
                ).settled()
            }
        }
    } catch (_: IOException) { // also when there is no file yet
        emptyList()
    } catch (_: IllegalArgumentException) {
        emptyList()
    }

    private companion object {
        const val FORMAT = 2
        const val KEPT = 200
    }
}

val Message.isOwn get() = delivery != Delivery.Received

private fun Message.settled() = when (delivery) {
    Delivery.Sending -> copy(delivery = Delivery.NotSent)
    Delivery.Sent -> copy(delivery = Delivery.Unconfirmed)
    else -> this
}

/** The text that somebody else wrote to a whole channel or to us alone, or null when this is something else. */
fun RadioSessionEvent.textMessage(ownNum: Int?, now: Int): Message? {
    val packet = (this as? RadioSessionEvent.Packet)?.packet ?: return null
    val data = packet.decoded ?: return null
    if (data.portnum != PortNum.TEXT_MESSAGE_APP || packet.from == ownNum) return null
    val chat = when (packet.to) {
        NodeId.BROADCAST.raw -> Chat.InChannel(packet.channel)
        ownNum -> Chat.With(packet.from)
        else -> return null
    }
    val text = data.payload.utf8()
    return Message(
        id = packet.id,
        chat = chat,
        from = packet.from,
        text = if (data.emoji != 0) "Reacted $text" else text,
        time = packet.rx_time?.takeIf { it != 0 } ?: now,
    )
}

/** What fits in one message: the start of [text], cut between two characters. The official apps have the same limit. */
fun fitMessage(text: String): String {
    var end = text.length
    while (text.substring(0, end).encodeToByteArray().size > MESSAGE_BYTES) end = text.offsetByCodePoints(end, -1)
    return text.substring(0, end)
}

private const val MESSAGE_BYTES = 200
