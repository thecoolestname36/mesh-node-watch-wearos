// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.radio

import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okio.ByteString.Companion.encodeUtf8
import org.meshtastic.proto.AdminMessage
import org.meshtastic.proto.Data
import org.meshtastic.proto.FromRadio
import org.meshtastic.proto.MeshPacket
import org.meshtastic.proto.MyNodeInfo
import org.meshtastic.proto.NodeInfo
import org.meshtastic.proto.PortNum
import org.meshtastic.proto.Routing
import org.meshtastic.proto.ToRadio
import org.meshtastic.proto.User
import org.meshtastic.sdk.NodeId
import org.meshtastic.sdk.TransportIdentity
import org.meshtastic.sdk.testing.FakeRadioTransport
import org.meshtastic.sdk.testing.toFrame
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
    fun `no message is equal to the one before it, because a radio drops such a one over Bluetooth`() = runBlocking {
        withTimeout(20.seconds) {
            val connection = launch { radio.stayConnected { fake } }
            while (nodeListRequests() < 4) delay(20)
            connection.cancelAndJoin()
            assertEquals(emptyList(), sent().zipWithNext().filter { (before, now) -> before == now }, "sent twice in a row")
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
            radio.send(Chat.InChannel(2), "On my way")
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
            radio.send(Chat.InChannel(0), "Hello?")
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
            radio.send(Chat.InChannel(0), "Hello?")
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
            assertEquals(Message(11, Chat.InChannel(1), from = 9, "Hi all", time = 1000, isRead = false), got.first())
            connection.cancelAndJoin()
        }
    }

    @Test
    fun `a direct message is private, and counts as delivered only when its receiver says so`() = runBlocking {
        withTimeout(20.seconds) {
            val connection = launch { radio.stayConnected { fake } }
            radio.mesh.first { it.link == Link.Connected }
            radio.send(Chat.With(9), "Just for you")
            val id = messages.list.first { it.singleOrNull()?.delivery == Delivery.Sent }.single().id
            while (fake.outboundPackets().none { it.decoded?.portnum == PortNum.TEXT_MESSAGE_APP }) delay(20) // the state is a little ahead

            val packet = fake.outboundPackets().single { it.decoded?.portnum == PortNum.TEXT_MESSAGE_APP }
            assertEquals(9, packet.to)
            assertTrue(packet.pki_encrypted, "the radio must not send it for everybody to read")

            fake.injectRoutingAck(id, fromNode = 7) // our own radio heard somebody repeat it
            messages.list.first { it.single().delivery == Delivery.Heard }
            delay(200)
            assertEquals(Delivery.Heard, messages.list.value.single().delivery)

            fake.injectRoutingAck(id, fromNode = 9)
            messages.list.first { it.single().delivery == Delivery.Delivered }
            connection.cancelAndJoin()
        }
    }

    @Test
    fun `a direct message without the key of its receiver is not sent`() = runBlocking {
        withTimeout(20.seconds) {
            val connection = launch { radio.stayConnected { fake } }
            radio.mesh.first { it.link == Link.Connected }
            radio.send(Chat.With(9), "Just for you")
            val id = messages.list.first { it.singleOrNull()?.delivery == Delivery.Sent }.single().id
            fake.injectRoutingError(id, Routing.Error.PKI_SEND_FAIL_PUBLIC_KEY)
            messages.list.first { it.single().delivery == Delivery.NotSent }
            connection.cancelAndJoin()
        }
    }

    @Test
    fun `a radio that forgets to tell its nodes is asked again, and what it passed on meanwhile is not lost`() = runBlocking {
        withTimeout(20.seconds) {
            val forgetful = FakeRadioTransport(TransportIdentity("fake:forgetful"))
            fun answer(build: FromRadio.Builder.() -> Unit) = forgetful.injectFrame(FromRadio.Builder().apply(build).build().toFrame())
            val radio = Radio(messages, stallsAfter = 400.milliseconds)
            val connection = launch { radio.stayConnected { forgetful } }
            val radioSide = launch {
                var answered = 0
                var listRequests = 0
                while (true) {
                    val asked = sent(forgetful)
                    asked.drop(answered).forEach { request ->
                        // The last question of the SDK, for the name of the radio.
                        request.packet?.let { forgetful.injectAdminResponse(it.id, AdminMessage.Builder().also { m -> m.get_owner_response = User.Builder().build() }.build()) }
                        when (request.want_config_id) {
                            SETTINGS_ONLY -> {
                                answer { my_info = MyNodeInfo.Builder().also { it.my_node_num = 7 }.build() }
                                answer { config_complete_id = SETTINGS_ONLY }
                            }

                            NODES_ONLY -> if (++listRequests > 1) {
                                answer { node_info = NodeInfo.Builder().also { it.num = 7 }.build() }
                                answer { config_complete_id = NODES_ONLY }
                            }
                        }
                    }
                    answered = asked.size
                    // Each is handed over once, to the connection that is about to stall.
                    if (listRequests == 1 && asked.count { it.want_config_id == SETTINGS_ONLY } == 1) {
                        forgetful.injectPacket(textPacket(id = 21, from = 9, channel = 0, "chatter"))
                        forgetful.injectPacket(textPacket(id = 22, from = 9, channel = 0, "for you", to = 7))
                    }
                    delay(50)
                }
            }

            assertEquals(7, radio.mesh.first { it.link == Link.Connected && it.own != null }.ownNum)
            assertEquals(2, sent(forgetful).count { it.want_config_id == SETTINGS_ONLY }, "one new start was enough")
            assertEquals(setOf(Chat.InChannel(0) to "chatter", Chat.With(9) to "for you"), messages.list.value.map { it.chat to it.text }.toSet())
            radioSide.cancelAndJoin()
            connection.cancelAndJoin()
        }
    }

    private fun textPacket(id: Int, from: Int, channel: Int, text: String, to: Int = NodeId.BROADCAST.raw) = MeshPacket.Builder().also {
        it.id = id
        it.from = from
        it.to = to
        it.channel = channel
        it.rx_time = 1000
        it.decoded = Data.Builder().also { data ->
            data.portnum = PortNum.TEXT_MESSAGE_APP
            data.payload = text.encodeUtf8()
        }.build()
    }.build()

    private fun sent(to: FakeRadioTransport = fake) = to.outboundFrames().map { ToRadio.ADAPTER.decode(it.bytes.substring(FRAME_HEADER)) }

    private fun nodeListRequests() = sent().count { it.want_config_id == NODES_ONLY }

    private companion object {
        const val FRAME_HEADER = 4
        const val SETTINGS_ONLY = 69420
        const val NODES_ONLY = 69421
    }
}
