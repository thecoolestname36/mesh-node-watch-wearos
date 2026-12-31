// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.radio

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okio.ByteString.Companion.encodeUtf8
import org.meshtastic.proto.Data
import org.meshtastic.proto.MeshPacket
import org.meshtastic.proto.PortNum
import org.meshtastic.sdk.NodeId
import java.io.File
import java.nio.ByteBuffer
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.seconds

class MessagesTest {
    private val folder = Files.createTempDirectory("messages").toFile()
    private val file = File(folder, "messages")

    @AfterTest
    fun removeFolder() {
        folder.deleteRecursively()
    }

    private fun message(id: Int, chat: Chat = Chat.InChannel(0), text: String = "text $id", delivery: Delivery = Delivery.Received) =
        Message(id, chat, from = 5, text, time = 1000 + id, delivery)

    /** Writes [messages] to the file like the app does, and reads them again. */
    private fun keptAndRead(vararg messages: Message): List<Message> = runBlocking(Dispatchers.Default) {
        withTimeout(5.seconds) {
            val store = Messages(file)
            val job = launch { store.keep() }
            messages.forEach(store::add)
            while (Messages(file).list.value.size < messages.size) delay(10)
            job.cancelAndJoin()
            Messages(file).list.value
        }
    }

    @Test
    fun `messages are there again the next time, with every kind of character`() {
        val messages = arrayOf(
            message(1, text = "Two\nlines and a \uD83D\uDC3B"),
            message(2, Chat.InChannel(3)).copy(isRead = true),
            message(3, Chat.With(-5), text = ""),
        )

        assertEquals(messages.toList(), keptAndRead(*messages))
    }

    @Test
    fun `what was on its way when the app stopped is not claimed to have arrived`() = assertEquals(
        listOf(Delivery.Unconfirmed, Delivery.Unconfirmed, Delivery.Heard),
        keptAndRead(message(1, delivery = Delivery.Sending), message(2, delivery = Delivery.Sent), message(3, delivery = Delivery.Heard))
            .map { it.delivery },
    )

    @Test
    fun `a damaged file is an empty one`() {
        file.writeBytes(byteArrayOf(0, 0, 0, 1, 0, 0, 0, 9, 1))
        assertEquals(emptyList(), Messages(file).list.value)
        file.writeText("something else entirely")
        assertEquals(emptyList(), Messages(file).list.value)
        listOf(Int.MAX_VALUE, -1, 201).forEach { count -> // today's format, and then nonsense
            file.writeBytes(ByteBuffer.allocate(8).putInt(2).putInt(count).array())
            assertEquals(emptyList(), Messages(file).list.value)
        }
    }

    @Test
    fun `only the last 200 are kept, and none twice`() {
        val store = Messages(file)
        (1..230).forEach { store.add(message(it)) }
        store.add(message(230))

        assertEquals((31..230).toList(), store.list.value.map { it.id })
    }

    @Test
    fun `what is known of a message is not taken back`() {
        val store = Messages(file)
        store.add(message(1, delivery = Delivery.Sending))
        fun after(news: Delivery) = store.setDelivery(1, news).let { store.list.value.single().delivery }

        assertEquals(Delivery.Sent, after(Delivery.Sent))
        assertEquals(Delivery.Unconfirmed, after(Delivery.Unconfirmed))
        assertEquals(Delivery.Heard, after(Delivery.Heard), "somebody was slow")
        assertEquals(Delivery.Heard, after(Delivery.Unconfirmed))
        assertEquals(Delivery.Refused, after(Delivery.Refused))
        assertEquals(Delivery.Refused, after(Delivery.Heard))
        assertEquals(Delivery.Refused, after(Delivery.NotSent))
        assertEquals(Delivery.Delivered, after(Delivery.Delivered))
        assertEquals(Delivery.Delivered, after(Delivery.Heard))
        assertEquals(Delivery.Delivered, after(Delivery.NotSent))
    }

    @Test
    fun `a message that is sent again is taken away, also when there was news of it meanwhile`() {
        val store = Messages(file)
        store.add(message(1)) // somebody else's, by chance with the same number
        store.add(message(1, delivery = Delivery.Unconfirmed).copy(from = 6))
        store.setDelivery(1, Delivery.Heard)
        store.remove(1)

        assertEquals(listOf(5), store.list.value.map { it.from })
    }

    @Test
    fun `a chat can be opened as long as there are messages in it, also when the radio no longer has its channel`() {
        val messages = listOf(Chat.With(8), Chat.InChannel(5), Chat.InChannel(0), Chat.With(9), Chat.With(8)).mapIndexed(::message)
        val mesh = Mesh(channels = listOf(0, 2).map { MeshChannel(it, "c$it", hasPrivateKey = true, LocationSharing.Off) })
        val direct = listOf(Chat.With(8), Chat.With(9)) // the latest first

        assertEquals(listOf(0, 2, 5).map(Chat::InChannel) + direct, mesh.chats(messages))
        assertEquals(listOf(0, 5).map(Chat::InChannel) + direct, Mesh().chats(messages), "before the radio told its channels")
    }

    @Test
    fun `reading a chat leaves the others unread, also a node with the number of the channel`() {
        val store = Messages(file)
        listOf(message(1), message(2, Chat.InChannel(1)), message(3, Chat.InChannel(1)), message(4, Chat.With(1))).forEach(store::add)
        store.markRead(Chat.InChannel(1))

        assertEquals(listOf(1, 4), store.list.value.filter { !it.isRead }.map { it.id })
    }

    @Test
    fun `texts of others go to their channel, or to their writer when they are for us alone`() {
        assertEquals(Message(1, Chat.InChannel(2), from = 9, "Hi", time = 50), packet().textMessage(ownNum = 7, now = 50))
        assertEquals(Message(1, Chat.With(9), from = 9, "Hi", time = 50), packet(to = 7).textMessage(ownNum = 7, now = 50))
        assertEquals("Reacted Hi", packet(emoji = 1).textMessage(ownNum = 7, now = 50)?.text)
        assertNull(packet(to = 8).textMessage(ownNum = 7, now = 50), "for somebody else")
        assertNull(packet(port = PortNum.POSITION_APP).textMessage(ownNum = 7, now = 50))
    }

    @Test
    fun `what was written on the radio itself is ours, and not new`() {
        val ours = Message(1, Chat.InChannel(2), from = 7, "Hi", time = 50, Delivery.Sent, isRead = true)
        assertEquals(ours, packet(from = 7).textMessage(ownNum = 7, now = 50))
        assertEquals(ours.copy(chat = Chat.With(8)), packet(from = 7, to = 8).textMessage(ownNum = 7, now = 50))
    }

    @Test
    fun `a message is cut to 200 bytes, never inside a character`() {
        assertEquals("short", fitMessage("short"))
        assertEquals("a".repeat(200), fitMessage("a".repeat(201)))
        assertEquals("é".repeat(100), fitMessage("é".repeat(150)))
        assertEquals("a" + "\uD83D\uDC3B".repeat(49), fitMessage("a" + "\uD83D\uDC3B".repeat(60)))
    }

    private fun packet(from: Int = 9, to: Int = NodeId.BROADCAST.raw, port: PortNum = PortNum.TEXT_MESSAGE_APP, emoji: Int = 0) =
        MeshPacket.Builder().also {
            it.id = 1
            it.from = from
            it.to = to
            it.channel = 2
            it.decoded = Data.Builder().also { data ->
                data.portnum = port
                data.payload = "Hi".encodeUtf8()
                data.emoji = emoji
            }.build()
        }.build()
}
