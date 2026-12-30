// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.radio

import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okio.ByteString.Companion.encodeUtf8
import org.meshtastic.proto.Data
import org.meshtastic.proto.MeshPacket
import org.meshtastic.proto.PortNum
import org.meshtastic.proto.Routing
import org.meshtastic.proto.ToRadio
import org.meshtastic.sdk.NodeId
import org.meshtastic.sdk.TransportIdentity
import org.meshtastic.sdk.testing.FakeRadioTransport
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class RadioTest {
    private val fake = FakeRadioTransport(TransportIdentity("fake:test"), autoHandshake = true, nodeNum = 7)
    private val messages = Messages(File("does/not/exist"))
    private val radio = Radio(messages, refreshEvery = 100.milliseconds)

    @Test
    fun `it connects, asks for the list again, and lets go of the radio when cancelled`() = runBlocking {
        withTimeout(20.seconds) {
            val connection = launch { radio.stayConnected { fake } }
            val mesh = radio.mesh.first { it.link == Link.Connected && it.own != null }
            assertEquals(7, mesh.ownNum)

            while (nodeListRequests() < 3) delay(20)

            connection.cancelAndJoin()
            assertEquals(Link.NotConnected, radio.mesh.value.link)
            assertEquals(7, radio.mesh.value.own?.num, "what was read stays")
        }
    }

    @Test
    fun `nothing is sent onto the mesh by itself`() = runBlocking {
        withTimeout(20.seconds) {
            val connection = launch { radio.stayConnected { fake } }
            radio.mesh.first { it.link == Link.Connected }
            while (nodeListRequests() < 3) delay(20)
            connection.cancelAndJoin()

            // The SDK asks the radio itself for its name; that stays between the app and the radio.
            fake.outboundPackets().forEach { packet ->
                assertEquals(7, packet.to, "a packet for another node")
                assertEquals(PortNum.ADMIN_APP, packet.decoded?.portnum)
            }
            // A heartbeat with nonce 1 makes the radio tell the mesh its name.
            assertTrue(sent().none { it.heartbeat?.nonce == 1 })
        }
    }

    @Test
    fun `a text goes out once, to everybody in its channel, and shows what became of it`() = runBlocking {
        withTimeout(20.seconds) {
            val connection = launch { radio.stayConnected { fake } }
            radio.mesh.first { it.link == Link.Connected }
            radio.send(channel = 2, "On my way")
            messages.list.first { it.singleOrNull()?.delivery == Delivery.Sent }
            while (nodeListRequests() < 3) delay(20)

            val packet = fake.outboundPackets().single { it.decoded?.portnum == PortNum.TEXT_MESSAGE_APP }
            assertEquals(NodeId.BROADCAST.raw, packet.to)
            assertEquals(2, packet.channel)
            assertEquals("On my way", packet.decoded?.payload?.utf8())

            fake.injectRoutingAck(packet.id)
            messages.list.first { it.single().delivery == Delivery.Heard }
            connection.cancelAndJoin()
            assertEquals(Delivery.Heard, messages.list.value.single().delivery)
        }
    }

    @Test
    fun `a text that nobody passed on stays unconfirmed, and is not repeated`() = runBlocking {
        withTimeout(20.seconds) {
            val connection = launch { radio.stayConnected { fake } }
            radio.mesh.first { it.link == Link.Connected }
            radio.send(channel = 0, "Hello?")
            messages.list.first { it.singleOrNull()?.delivery == Delivery.Sent }
            fake.injectRoutingError(messages.list.value.single().id, Routing.Error.MAX_RETRANSMIT)
            messages.list.first { it.single().delivery == Delivery.Unconfirmed }
            while (nodeListRequests() < 3) delay(20)
            connection.cancelAndJoin()

            assertEquals(1, fake.outboundPackets().count { it.decoded?.portnum == PortNum.TEXT_MESSAGE_APP })
        }
    }

    @Test
    fun `without a connection a text is not sent, also not later`() = runBlocking {
        withTimeout(20.seconds) {
            radio.send(channel = 0, "Hello?")
            assertEquals(Delivery.NotSent, messages.list.value.single().delivery)

            val connection = launch { radio.stayConnected { fake } }
            radio.mesh.first { it.link == Link.Connected }
            while (nodeListRequests() < 3) delay(20)
            connection.cancelAndJoin()

            assertEquals(0, fake.outboundPackets().count { it.decoded?.portnum == PortNum.TEXT_MESSAGE_APP })
        }
    }

    @Test
    fun `what others write arrives`() = runBlocking {
        withTimeout(20.seconds) {
            val connection = launch { radio.stayConnected { fake } }
            radio.mesh.first { it.link == Link.Connected }
            fake.injectPacket(textPacket(id = 11, from = 9, channel = 1, "Hi all"))
            fake.injectPacket(textPacket(id = 11, from = 9, channel = 1, "Hi all"))
            fake.injectPacket(textPacket(id = 12, from = 9, channel = 1, "Second"))

            val got = messages.list.first { it.size == 2 }
            assertEquals(listOf("Hi all", "Second"), got.map { it.text })
            assertEquals(Message(11, channel = 1, from = 9, "Hi all", time = 1000, isRead = false), got.first())
            connection.cancelAndJoin()
        }
    }

    private fun textPacket(id: Int, from: Int, channel: Int, text: String) = MeshPacket.Builder().also {
        it.id = id
        it.from = from
        it.to = NodeId.BROADCAST.raw
        it.channel = channel
        it.rx_time = 1000
        it.decoded = Data.Builder().also { data ->
            data.portnum = PortNum.TEXT_MESSAGE_APP
            data.payload = text.encodeUtf8()
        }.build()
    }.build()

    private fun sent() = fake.outboundFrames().map { ToRadio.ADAPTER.decode(it.bytes.substring(FRAME_HEADER)) }

    private fun nodeListRequests() = sent().count { it.want_config_id == NODES_ONLY }

    private companion object {
        const val FRAME_HEADER = 4
        const val NODES_ONLY = 69421
    }
}
