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
import org.meshtastic.sdk.RadioSessionEvent
import java.io.File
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

    private fun message(id: Int, channel: Int = 0, text: String = "text $id", delivery: Delivery = Delivery.Received) =
        Message(id, channel, from = 5, text, time = 1000 + id, delivery)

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
        val messages = arrayOf(message(1, text = "Two\nlines and a \uD83D\uDC3B"), message(2, channel = 3).copy(isRead = true), message(3, text = ""))

        assertEquals(messages.toList(), keptAndRead(*messages))
    }

    @Test
    fun `what was on its way when the app stopped is not claimed to have arrived`() = assertEquals(
        listOf(Delivery.NotSent, Delivery.Unconfirmed, Delivery.Heard),
        keptAndRead(message(1, delivery = Delivery.Sending), message(2, delivery = Delivery.Sent), message(3, delivery = Delivery.Heard)).map { it.delivery },
    )

    @Test
    fun `a damaged file is an empty one`() {
        file.writeBytes(byteArrayOf(0, 0, 0, 1, 0, 0, 0, 9, 1))
        assertEquals(emptyList(), Messages(file).list.value)
        file.writeText("something else entirely")
        assertEquals(emptyList(), Messages(file).list.value)
    }

    @Test
    fun `only the last 200 are kept, and none twice`() {
        val store = Messages(file)
        (1..230).forEach { store.add(message(it)) }
        store.add(message(230))

        assertEquals((31..230).toList(), store.list.value.map { it.id })
    }

    @Test
    fun `reading a channel leaves the others unread`() {
        val store = Messages(file)
        listOf(message(1, channel = 0), message(2, channel = 1), message(3, channel = 1)).forEach(store::add)
        store.markRead(1)

        assertEquals(listOf(1), store.list.value.filter { !it.isRead }.map { it.id })
    }

    @Test
    fun `only texts of others to a whole channel are channel messages`() {
        assertEquals("Hi", packet().channelMessage(ownNum = 7, now = 50)?.text)
        assertEquals(50, packet().channelMessage(ownNum = 7, now = 50)?.time, "the radio did not say when")
        assertEquals("Reacted Hi", packet(emoji = 1).channelMessage(ownNum = 7, now = 50)?.text)
        assertNull(packet(to = 7).channelMessage(ownNum = 7, now = 50), "a direct message")
        assertNull(packet(from = 7).channelMessage(ownNum = 7, now = 50), "our own")
        assertNull(packet(port = PortNum.POSITION_APP).channelMessage(ownNum = 7, now = 50))
    }

    @Test
    fun `a message is cut to 200 bytes, never inside a character`() {
        assertEquals("short", fitMessage("short"))
        assertEquals("a".repeat(200), fitMessage("a".repeat(201)))
        assertEquals("é".repeat(100), fitMessage("é".repeat(150)))
        assertEquals("a" + "\uD83D\uDC3B".repeat(49), fitMessage("a" + "\uD83D\uDC3B".repeat(60)))
    }

    private fun packet(from: Int = 9, to: Int = NodeId.BROADCAST.raw, port: PortNum = PortNum.TEXT_MESSAGE_APP, emoji: Int = 0) =
        RadioSessionEvent.Packet(
            sessionId = 1,
            sequence = 1,
            packet = MeshPacket.Builder().also {
                it.id = 1
                it.from = from
                it.to = to
                it.decoded = Data.Builder().also { data ->
                    data.portnum = port
                    data.payload = "Hi".encodeUtf8()
                    data.emoji = emoji
                }.build()
            }.build(),
        )
}
