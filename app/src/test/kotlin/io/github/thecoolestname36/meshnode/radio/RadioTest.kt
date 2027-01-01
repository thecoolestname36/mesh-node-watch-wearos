// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.radio

import java.io.File
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.CoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import okio.ByteString.Companion.encodeUtf8
import org.meshtastic.proto.AdminMessage
import org.meshtastic.proto.Data
import org.meshtastic.proto.FromRadio
import org.meshtastic.proto.MeshPacket
import org.meshtastic.proto.MyNodeInfo
import org.meshtastic.proto.NodeInfo
import org.meshtastic.proto.PortNum
import org.meshtastic.proto.QueueStatus
import org.meshtastic.proto.Routing
import org.meshtastic.proto.ToRadio
import org.meshtastic.proto.User
import org.meshtastic.proto.Waypoint
import org.meshtastic.sdk.Frame
import org.meshtastic.sdk.LatLng
import org.meshtastic.sdk.NodeId
import org.meshtastic.sdk.RadioTransport
import org.meshtastic.sdk.TransportIdentity
import org.meshtastic.sdk.testing.FakeRadioTransport
import org.meshtastic.sdk.testing.toFrame

class RadioTest {
    private val fake = FakeRadioTransport(TransportIdentity("fake:test"), autoHandshake = true, nodeNum = 7, autoQueueStatus = true)
    private val messages = Messages(File("does/not/exist"))
    private val waypoints = Waypoints(File("does/not/exist"))
    private val radio = Radio(messages, waypoints, refreshEvery = 100.milliseconds, waypointsApart = Duration.ZERO)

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
            // Also not as an answer to somebody who writes, or who asks where this node is.
            fake.injectPacket(textPacket(id = 11, from = 9, channel = 0, "Anybody?"))
            fake.injectPacket(textPacket(id = 12, from = 9, channel = 0, "You there?", to = 7))
            fake.injectPacket(textPacket(id = 13, from = 9, channel = 0, "", to = 7, port = PortNum.POSITION_APP))
            messages.list.first { it.size == 2 }
            while (nodeListRequests() < 3) delay(20)
            connection.cancelAndJoin()

            // The SDK asks the radio itself for its name; that stays between the app and the radio, and changes nothing there.
            fake.outboundPackets().forEach { packet ->
                assertEquals(7, packet.to, "a packet for another node")
                assertEquals(PortNum.ADMIN_APP, packet.decoded?.portnum)
                assertEquals(true, AdminMessage.ADAPTER.decode(packet.decoded!!.payload).get_owner_request, "not only a question")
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

            // Nor while the radio has been reached, but has not answered yet.
            val silent = FakeRadioTransport(TransportIdentity("fake:silent"))
            val connection = launch { radio.stayConnected { silent } }
            while (sent(silent).none { it.want_config_id == SETTINGS_ONLY }) delay(20)
            radio.send(Chat.InChannel(0), "Too early")
            messages.list.first { all -> all.size == 2 && all.all { it.delivery == Delivery.NotSent } }
            play(silent) { tellNodes(silent) }.also {
                radio.mesh.first { it.link == Link.Connected }
                while (sent(silent).count { it.want_config_id == NODES_ONLY } < 3) delay(20)
                it.cancelAndJoin()
            }
            connection.cancelAndJoin()

            assertEquals(0, texts(silent).size)
            assertTrue(messages.list.value.all { it.delivery == Delivery.NotSent })
        }
    }

    @Test
    fun `a text stays in the chat, also when the connection ends at the same moment`() = runBlocking {
        withTimeout(20.seconds) {
            val connection = launch { radio.stayConnected { fake } }
            radio.mesh.first { it.link == Link.Connected }
            radio.send(Chat.InChannel(0), "Still there?")
            radio.send(Chat.With(9), "And you?")
            connection.cancelAndJoin()

            assertEquals(setOf("Still there?", "And you?"), messages.list.value.map { it.text }.toSet())
        }
    }

    @Test
    fun `sent means that the radio said so`() = runBlocking {
        withTimeout(20.seconds) {
            val link = object : RadioTransport by fake {
                @Volatile
                var isDead = false // it has broken, and nobody knows yet

                override suspend fun send(frame: Frame) = if (isDead) awaitCancellation() else fake.send(frame)
            }
            val connection = launch { radio.stayConnected { link } }
            radio.mesh.first { it.link == Link.Connected }
            link.isDead = true
            radio.send(Chat.InChannel(0), "Anybody?")
            delay(500)
            assertEquals(Delivery.Sending, messages.list.value.single().delivery)

            connection.cancelAndJoin()
            assertEquals(Delivery.Unconfirmed, messages.list.value.single().delivery, "for all the app knows, the radio still got it")
        }
    }

    @Test
    fun `news that comes faster than the app looks does not turn a text that went out into one that did not`() = runBlocking {
        withTimeout(30.seconds) {
            val news = listOf<(Int) -> Unit>(
                { id -> fake.injectRoutingError(id, Routing.Error.MAX_RETRANSMIT) }, // the radio gave up at once
                { fake.simulateError(IOException("gone")) }, // the link broke
            )
            news.forEach { happen ->
                messages.list.value.forEach { messages.remove(it.id) }
                val link = object : RadioTransport by fake {
                    override suspend fun send(frame: Frame) {
                        fake.send(frame)
                        val packet = ToRadio.ADAPTER.decode(frame.bytes.substring(FRAME_HEADER)).packet
                        if (packet?.decoded?.portnum == PortNum.TEXT_MESSAGE_APP) happen(packet.id)
                    }
                }
                val connection = launch { radio.stayConnected { link } }
                radio.mesh.first { it.link == Link.Connected }
                radio.send(Chat.InChannel(0), "Hello?")
                Thread.sleep(300) // the app is busy
                messages.list.first { it.single().delivery == Delivery.Unconfirmed }
                connection.cancelAndJoin()
            }
        }
    }

    @Test
    fun `nothing is lost while the app is busy`() = runBlocking {
        withTimeout(20.seconds) {
            val connection = launch { radio.stayConnected { fake } }
            radio.mesh.first { it.link == Link.Connected }
            fake.injectPacket(textPacket(id = 1, from = 9, channel = 0, "first"))
            (2..400).forEach { fake.injectPacket(textPacket(it, from = 9, channel = 0, "", port = PortNum.PRIVATE_APP)) }
            Thread.sleep(500)
            messages.list.first { it.singleOrNull()?.text == "first" }
            connection.cancelAndJoin()
        }
    }

    @Test
    fun `a radio that needs long for its nodes gets a rest before it is asked again`() = runBlocking {
        withTimeout(20.seconds) {
            val slow = FakeRadioTransport(TransportIdentity("fake:slow"))
            val connection = launch { radio.stayConnected { slow } }
            var ended: TimeSource.Monotonic.ValueTimeMark? = null
            val rests = mutableListOf<Duration>()
            val radioSide = play(slow) {
                ended?.let { rests += it.elapsedNow() }
                tellNodes(slow, takes = 300.milliseconds)
                ended = TimeSource.Monotonic.markNow()
            }
            while (rests.size < 3) delay(20)
            radioSide.cancelAndJoin()
            connection.cancelAndJoin()

            assertTrue(rests.all { it > 600.milliseconds }, "the rests were $rests, for lists that take 300 ms")
        }
    }

    @Test
    fun `neither the nodes of a repeated list nor a quiet connection wake the app all the time`() = runBlocking {
        withTimeout(20.seconds) {
            val thread = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
            val turns = AtomicInteger()
            val counting = object : CoroutineDispatcher() {
                override fun dispatch(context: CoroutineContext, block: Runnable) {
                    turns.incrementAndGet()
                    thread.dispatch(context, block)
                }
            }
            val busy = FakeRadioTransport(TransportIdentity("fake:busy"))
            val radio = Radio(messages, waypoints, refreshEvery = 1.seconds, stallsAfter = 400.milliseconds)
            val connection = launch(counting) { radio.stayConnected { busy } }
            val perList = mutableListOf<Int>()
            val radioSide = play(busy) {
                delay(200)
                val isRepeated = radio.mesh.value.link == Link.Connected // before that, the look-out for a stall wakes it too
                turns.set(0)
                busy.tell { node_info = NodeInfo.Builder().also { it.num = 7 }.build() }
                (100..299).forEach { num ->
                    busy.tell { node_info = NodeInfo.Builder().also { it.num = num }.build() }
                    delay(1) // over Bluetooth they come one by one
                }
                if (isRepeated) perList += turns.get()
                busy.tell { config_complete_id = NODES_ONLY }
            }
            while (perList.isEmpty()) delay(20)
            delay(300)
            turns.set(0)
            delay(500)
            val whenQuiet = turns.get()
            radioSide.cancelAndJoin()
            connection.cancelAndJoin()
            thread.close()

            assertEquals(201, radio.mesh.value.nodes.size)
            assertTrue(perList.last() < 20, "woken ${perList.last()} times by a list of 201 nodes that are all known")
            assertTrue(whenQuiet < 5, "woken $whenQuiet times in half a second in which nothing happened")
        }
    }

    @Test
    fun `a session is over only when its link is down, and leaves nothing open`() = runBlocking {
        withTimeout(20.seconds) {
            listOf(true, false).forEach { answers ->
                val log = CopyOnWriteArrayList<String>()
                repeat(2) {
                    val inner = FakeRadioTransport(TransportIdentity("fake:slow"), autoHandshake = answers, nodeNum = 7)
                    val link = object : RadioTransport by inner, AutoCloseable {
                        override suspend fun disconnect() = withContext(NonCancellable) {
                            delay(200)
                            inner.disconnect()
                            log += "down"
                        }

                        override fun close() {
                            log += "closed"
                        }
                    }
                    val connection = launch { radio.stayConnected { link } }
                    // One that never answers is left while it is still connecting.
                    if (answers) radio.mesh.first { it.link == Link.Connected } else while (inner.outboundFrames().isEmpty()) delay(20)
                    connection.cancelAndJoin()
                    log += "over"
                }
                delay(400)
                assertEquals(listOf("down", "closed", "over", "down", "closed", "over"), log.toList(), "a radio that answers: $answers")
            }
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
    fun `what was written on the radio itself shows with what became of it, and does not go out again`() = runBlocking {
        withTimeout(20.seconds) {
            val connection = launch { radio.stayConnected { fake } }
            radio.mesh.first { it.link == Link.Connected }
            fake.injectPacket(textPacket(id = 31, from = 7, channel = 1, "From the radio"))
            fake.injectPacket(textPacket(id = 32, from = 7, channel = 1, "Nobody there"))
            messages.list.first { all -> all.size == 2 && all.all { it.delivery == Delivery.Sent && it.isRead } }

            fake.injectRoutingAck(31)
            fake.injectRoutingError(32, Routing.Error.MAX_RETRANSMIT)
            messages.list.first { all -> all.map { it.delivery } == listOf(Delivery.Heard, Delivery.Unconfirmed) }
            connection.cancelAndJoin()
            assertEquals(0, texts().size)
        }
    }

    @Test
    fun `the own number is known before the connection is complete, so that no text goes out without its sender`() = runBlocking {
        withTimeout(20.seconds) {
            val slow = FakeRadioTransport(TransportIdentity("fake:slow"))
            val connection = launch { radio.stayConnected { slow } }
            val radioSide = play(slow) {} // it tells its settings, and no nodes yet
            val mesh = withTimeoutOrNull(3.seconds) { radio.mesh.first { it.ownNum == 7 } }
            radioSide.cancelAndJoin()
            connection.cancelAndJoin()
            assertEquals(Link.LoadingConfig, mesh?.link)
        }
    }

    @Test
    fun `while it connects it says which step takes the time`() = runBlocking {
        withTimeout(20.seconds) {
            val slow = FakeRadioTransport(TransportIdentity("fake:slow"))
            val connection = launch { radio.stayConnected { slow } }
            radio.mesh.first { it.link == Link.LoadingConfig } // it has not told anything yet
            val mayTell = CompletableDeferred<Unit>()
            val radioSide = play(slow) {
                mayTell.await()
                tellNodes(slow)
            }
            radio.mesh.first { it.link == Link.LoadingNodes }
            mayTell.complete(Unit)
            radio.mesh.first { it.link == Link.Connected }
            radioSide.cancelAndJoin()
            connection.cancelAndJoin()
            assertEquals(Link.NotConnected, radio.mesh.value.link)
        }
    }

    @Test
    fun `the nodes of the last time show until the radio has told its own, and not after that`() = runBlocking {
        withTimeout(20.seconds) {
            fun node(num: Int) = Node(num, "N$num", "Node $num", null, 0f, null, false, 0, Fix(LatLng(45.0, -30.0), 900))
            val known = Nodes.Known(ownNum = 7, listOf(7, 9).associateWith(::node), channels = emptyList())
            val here = Fix(LatLng(45.5, -30.5), 1000)
            val radio = Radio(messages, waypoints, ownFix = here)
            radio.remember(known)
            assertEquals(setOf(7, 9), radio.mesh.value.nodes.keys)
            assertEquals(here, radio.mesh.value.own?.fix, "the newer one")
            assertTrue(radio.mesh.value.isFromBefore)

            val connection = launch { radio.stayConnected { fake } }
            val mesh = radio.mesh.first { it.link == Link.Connected && 9 !in it.nodes }
            assertEquals(here, mesh.ownFix)
            assertFalse(mesh.isFromBefore)
            radio.remember(known) // read too late
            assertEquals(mesh.nodes.keys, radio.mesh.value.nodes.keys)
            connection.cancelAndJoin()
        }
    }

    @Test
    fun `a text that the app sent is not there twice should the radio hand it back`() = runBlocking {
        withTimeout(20.seconds) {
            val connection = launch { radio.stayConnected { fake } }
            radio.mesh.first { it.link == Link.Connected }
            radio.send(Chat.InChannel(1), "On my way")
            val id = messages.list.first { it.singleOrNull()?.delivery == Delivery.Sent }.single().id
            fake.injectRoutingAck(id)
            messages.list.first { it.single().delivery == Delivery.Heard }
            fake.injectPacket(textPacket(id, from = 7, channel = 1, "On my way"))
            delay(200)
            connection.cancelAndJoin()
            assertEquals(listOf(Delivery.Heard), messages.list.value.map { it.delivery })
        }
    }

    @Test
    fun `replies and reactions say which message they are for, and those to one node are private`() = runBlocking {
        withTimeout(20.seconds) {
            val connection = launch { radio.stayConnected { fake } }
            radio.mesh.first { it.link == Link.Connected }
            val sendings = listOf(Chat.InChannel(1), Chat.With(9)).flatMap { chat -> listOf(false, true).map { chat to it } }
            sendings.forEachIndexed { done, (chat, isReaction) ->
                radio.send(chat, "\uD83D\uDC4D", replyTo = 55, isReaction = isReaction)
                while (texts().size == done) delay(20)
                val packet = texts().last()
                assertEquals(55 to if (isReaction) 1 else 0, packet.decoded?.let { it.reply_id to it.emoji })
                assertEquals("\uD83D\uDC4D", packet.decoded?.payload?.utf8())
                if (chat is Chat.With) {
                    assertEquals(9 to 0, packet.to to packet.channel)
                    assertTrue(packet.pki_encrypted && packet.want_ack, "the radio must not send it for everybody to read")
                } else {
                    assertEquals(NodeId.BROADCAST.raw to 1, packet.to to packet.channel)
                }
            }
            messages.list.first { all -> all.size == 4 && all.all { it.delivery == Delivery.Sent } }
            assertEquals(sendings.map { it.second }, messages.list.value.map { it.isReaction })
            assertEquals(listOf(55, 55, 55, 55), messages.list.value.map { it.replyTo })
            connection.cancelAndJoin()
        }
    }

    @Test
    fun `a waypoint goes out once, to those it is shared with only, and so does its end`() = runBlocking {
        withTimeout(20.seconds) {
            fun sent() = fake.outboundPackets().filter { it.decoded?.portnum == PortNum.WAYPOINT_APP }
            val bridge = newWaypoint(450_000_000, -300_000_000).newBuilder().also {
                it.id = 5
                it.name = "Bridge"
            }.build()
            radio.sendWaypoint(Chat.InChannel(1), bridge)
            assertEquals(Delivery.NotSent, waypoints.list.value.single().delivery, "without a connection")
            val connection = launch { radio.stayConnected { fake } }
            radio.mesh.first { it.link == Link.Connected }
            delay(300)
            assertEquals(0, sent().size, "also not later")

            listOf(Chat.InChannel(1), Chat.With(9)).forEachIndexed { done, chat ->
                radio.sendWaypoint(chat, bridge)
                waypoints.list.first { pins -> pins.any { it.chat == chat && it.delivery == Delivery.Sent } }
                while (sent().size == done) delay(20)
                val packet = sent().last()
                assertEquals(bridge, packet.decoded?.payload?.let(Waypoint.ADAPTER::decode))
                assertTrue(packet.want_ack)
                if (chat is Chat.With) {
                    assertEquals(9, packet.to)
                    assertTrue(packet.pki_encrypted, "the radio must not send it for everybody to read")
                } else {
                    assertEquals(NodeId.BROADCAST.raw to 1, packet.to to packet.channel)
                }
            }
            fake.injectRoutingAck(waypoints.list.value.first { it.chat == Chat.InChannel(1) }.packet)
            val pin = waypoints.list.first { pins -> pins.any { it.delivery == Delivery.Heard } }.first { it.chat == Chat.InChannel(1) }

            radio.deleteWaypoint(pin) { error("it was sent") }
            waypoints.list.first { pins -> pins.any { it.key == pin.key && it.end?.isTaken == true } }
            assertEquals(listOf(Chat.With(9)), shownPins.map { it.chat }, "it hides before anybody confirms that")
            val end = sent().last()
            fake.injectRoutingAck(end.id)
            waypoints.list.first { pins -> pins.none { it.key == pin.key } }
            assertEquals(Triple(NodeId.BROADCAST.raw, 1, 1), Triple(end.to, end.channel, end.decoded?.payload?.let(Waypoint.ADAPTER::decode)?.expire))
            assertEquals(3, sent().size)
            connection.cancelAndJoin()
        }
    }

    @Test
    fun `a waypoint that the radio refuses to send or to delete does not look as if it had been`() = runBlocking {
        withTimeout(20.seconds) {
            val hasty = object : RadioTransport by fake { // it takes one waypoint in ten seconds
                override suspend fun send(frame: Frame) {
                    fake.send(frame)
                    val packet = ToRadio.ADAPTER.decode(frame.bytes.substring(FRAME_HEADER)).packet
                    if (packet?.decoded?.portnum == PortNum.WAYPOINT_APP) fake.injectRoutingError(packet.id, Routing.Error.RATE_LIMIT_EXCEEDED)
                }
            }
            val connection = launch { radio.stayConnected { hasty } }
            radio.mesh.first { it.link == Link.Connected }
            val bridge = newWaypoint(450_000_000, -300_000_000).newBuilder().also { it.id = 5 }.build()
            radio.sendWaypoint(Chat.InChannel(1), bridge)
            waypoints.list.first { it.singleOrNull()?.delivery == Delivery.NotSent }

            val hasFailed = CompletableDeferred<Unit>()
            radio.deleteWaypoint(waypoints.list.value.single()) { hasFailed.complete(Unit) }
            hasFailed.await()
            assertEquals(1, waypoints.list.value.size, "the others still have it, so it stays here too")
            connection.cancelAndJoin()
        }
    }

    /** A connection on which [pin] is there, and what its deletion tells. [answer] plays the radio for each waypoint packet that it gets. */
    private suspend fun CoroutineScope.delete(answer: suspend (id: Int) -> Unit, then: suspend (pin: Pin, hasFailed: () -> Boolean, connection: Job) -> Unit) {
        val side = object : RadioTransport by fake {
            override suspend fun send(frame: Frame) {
                val packet = ToRadio.ADAPTER.decode(frame.bytes.substring(FRAME_HEADER)).packet
                if (packet?.decoded?.portnum == PortNum.WAYPOINT_APP) answer(packet.id) else fake.send(frame)
            }
        }
        val connection = launch { radio.stayConnected { side } }
        radio.mesh.first { it.link == Link.Connected }
        val bridge = newWaypoint(450_000_000, -300_000_000).newBuilder().also { it.id = 5 }.build()
        val pin = Pin(bridge, Chat.InChannel(1), from = 9, time = 100)
        waypoints.put(pin, now = 1000)
        var hasFailed = false
        radio.deleteWaypoint(pin) { hasFailed = true }
        then(pin, { hasFailed }, connection)
        connection.cancelAndJoin()
    }

    /** What firmware says first of each packet, also of one that it refuses right after. */
    private fun tellTaken(id: Int) = fake.tell { queueStatus = QueueStatus.Builder().also { it.mesh_packet_id = id }.build() }

    private val shownPins get() = waypoints.list.value.onMap(emptySet(), now = 1000)

    @Test
    fun `a deletion that the connection lost leaves the waypoint here, and says so`() = runBlocking {
        withTimeout(20.seconds) {
            delete(answer = { throw IOException("out of reach") }) { _, hasFailed, _ ->
                delay(4.seconds)
                assertTrue(hasFailed())
                assertEquals(1, shownPins.size)
            }
        }
    }

    @Test
    fun `a deletion that the radio took counts, also when the app is closed right after it`() = runBlocking {
        withTimeout(20.seconds) {
            delete(answer = { id -> tellTaken(id) }) { _, hasFailed, connection ->
                delay(500)
                connection.cancelAndJoin()
                assertEquals(false, hasFailed())
                assertEquals(0, waypoints.list.value.size)
            }
        }
    }

    @Test
    fun `a deletion that never reached the radio does not count when the app is closed`() = runBlocking {
        withTimeout(20.seconds) {
            delete(answer = { }) { _, hasFailed, connection ->
                delay(500)
                connection.cancelAndJoin()
                assertTrue(hasFailed())
                assertEquals(1, shownPins.size)
            }
        }
    }

    @Test
    fun `a refusal that comes late, behind a long list of nodes, brings the waypoint back`() = runBlocking {
        withTimeout(20.seconds) {
            delete(
                answer = { id ->
                    launch {
                        delay(5.seconds)
                        tellTaken(id) // firmware says that first
                        fake.injectRoutingError(id, Routing.Error.RATE_LIMIT_EXCEEDED)
                    }
                },
            ) { _, hasFailed, _ ->
                delay(6.seconds)
                assertTrue(hasFailed())
                assertEquals(1, shownPins.size)
            }
        }
    }

    @Test
    fun `a waypoint too soon after another does not go to the radio, which would drop it without a word`() = runBlocking {
        withTimeout(20.seconds) {
            val radio = Radio(messages, waypoints, refreshEvery = 100.milliseconds)
            val connection = launch { radio.stayConnected { fake } }
            radio.mesh.first { it.link == Link.Connected }
            val bridge = newWaypoint(450_000_000, -300_000_000).newBuilder().also { it.id = 5 }.build()
            radio.sendWaypoint(Chat.InChannel(1), bridge)
            waypoints.list.first { it.singleOrNull()?.delivery == Delivery.Sent }

            radio.sendWaypoint(Chat.InChannel(1), bridge.newBuilder().also { it.id = 6 }.build())
            var hasFailed = false
            radio.deleteWaypoint(waypoints.list.value.first()) { hasFailed = true }
            delay(500)
            assertEquals(listOf(Delivery.Sent, Delivery.NotSent), waypoints.list.value.map { it.delivery })
            assertTrue(hasFailed)
            assertEquals(2, shownPins.size)
            assertEquals(1, fake.outboundPackets().count { it.decoded?.portnum == PortNum.WAYPOINT_APP })
            connection.cancelAndJoin()
        }
    }

    @Test
    fun `that the radio repeats a waypoint, and says so each time, does not make the next one wait longer`() = runBlocking {
        withTimeout(20.seconds) {
            val radio = Radio(messages, waypoints, refreshEvery = 100.milliseconds, waypointsApart = 2.seconds)
            val connection = launch { radio.stayConnected { fake } }
            radio.mesh.first { it.link == Link.Connected }
            val bridge = newWaypoint(450_000_000, -300_000_000).newBuilder().also { it.id = 5 }.build()
            radio.sendWaypoint(Chat.InChannel(1), bridge)
            val first = waypoints.list.first { it.singleOrNull()?.delivery == Delivery.Sent }.single()
            repeat(4) {
                delay(600)
                tellTaken(first.packet)
            }
            delay(100)
            radio.sendWaypoint(Chat.InChannel(1), bridge.newBuilder().also { it.id = 6 }.build())
            waypoints.list.first { it.last().delivery == Delivery.Sent }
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
    fun `a direct message that its receiver could not read does not look as if it had arrived`() = runBlocking {
        withTimeout(20.seconds) {
            val connection = launch { radio.stayConnected { fake } }
            radio.mesh.first { it.link == Link.Connected }
            // The first one is what a radio says that does not have our key yet, the second when it cannot decode the message at all.
            listOf(Routing.Error.PKI_UNKNOWN_PUBKEY, Routing.Error.NO_CHANNEL).forEach { error ->
                listOf(true, false).forEach { wasPassedOn ->
                    messages.list.value.forEach { messages.remove(it.id) }
                    radio.send(Chat.With(9), "Just for you")
                    val id = messages.list.first { it.singleOrNull()?.delivery == Delivery.Sent }.single().id
                    if (wasPassedOn) fake.injectRoutingAck(id, fromNode = 7) // the usual order: somebody repeats it first
                    fake.injectRoutingError(id, error, fromNode = 9)
                    messages.list.first { it.single().delivery == Delivery.Refused }
                    fake.injectRoutingAck(id, fromNode = 7)
                    delay(100)
                    assertEquals(Delivery.Refused, messages.list.value.single().delivery)
                }
            }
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
    fun `asking for the name of a node goes out once, to that node, and only when the user says so`() = runBlocking {
        withTimeout(20.seconds) {
            val radio = Radio(messages, waypoints, refreshEvery = 1.hours) // the made-up radio forgets its name with each list
            val told = mutableListOf<Radio.Asked>()
            radio.requestUserInfo(9) { told += it }
            assertEquals(listOf(Radio.Asked.NotSent), told, "without a connection, also not later")

            val connection = launch { radio.stayConnected { fake } }
            radio.mesh.first { it.link == Link.Connected }
            fake.injectFrame(FromRadio.Builder().also { it.node_info = ownWithName() }.build().toFrame())
            radio.mesh.first { it.own?.shortName == "ME" }
            fun asked() = fake.outboundPackets().filter { it.decoded?.portnum == PortNum.NODEINFO_APP }
            delay(200)
            assertEquals(0, asked().size)

            told.clear()
            radio.requestUserInfo(9) { told += it }
            while (asked().isEmpty()) delay(20)
            val packet = asked().single()
            assertEquals(9, packet.to)
            assertEquals(true, packet.decoded?.want_response)
            val told9 = User.ADAPTER.decode(packet.decoded!!.payload)
            assertEquals("ME", told9.short_name, "it tells our name and key, as in the official app")

            fake.injectRoutingError(packet.id, Routing.Error.NO_CHANNEL, fromNode = 9)
            while (told.size < 2) delay(20)
            connection.cancelAndJoin()
            assertEquals(listOf(Radio.Asked.Requesting, Radio.Asked.Failed), told)
            assertEquals(1, asked().size)
        }
    }

    private fun ownWithName() = NodeInfo.Builder().also { node ->
        node.num = 7
        node.user = User.Builder().also { it.short_name = "ME" }.build()
    }.build()

    @Test
    fun `a radio that forgets to tell its nodes is asked again, and what it passed on meanwhile is not lost`() = runBlocking {
        withTimeout(20.seconds) {
            val forgetful = FakeRadioTransport(TransportIdentity("fake:forgetful"))
            val radio = Radio(messages, waypoints, stallsAfter = 400.milliseconds)
            val connection = launch { radio.stayConnected { forgetful } }
            var listRequests = 0
            val radioSide = play(forgetful) {
                if (++listRequests > 1) {
                    tellNodes(forgetful)
                } else {
                    // Each is handed over once, to the connection that is about to stall.
                    forgetful.injectPacket(textPacket(id = 21, from = 9, channel = 0, "chatter"))
                    forgetful.injectPacket(textPacket(id = 22, from = 9, channel = 0, "for you", to = 7))
                }
            }

            assertEquals(7, radio.mesh.first { it.link == Link.Connected && it.own != null }.ownNum)
            assertEquals(2, sent(forgetful).count { it.want_config_id == SETTINGS_ONLY }, "one new start was enough")
            val got = messages.list.value.map { it.chat to it.text }.toSet()
            assertEquals(setOf(Chat.InChannel(0) to "chatter", Chat.With(9) to "for you"), got)
            radioSide.cancelAndJoin()
            connection.cancelAndJoin()
        }
    }

    /** Plays the radio [side] by hand. [onListWanted] is called each time when the app asks for the nodes. */
    private fun CoroutineScope.play(side: FakeRadioTransport, onListWanted: suspend () -> Unit) = launch {
        var answered = 0
        while (true) {
            val asked = sent(side)
            asked.drop(answered).forEach { request ->
                // The last question of the SDK, for the name of the radio.
                val name = AdminMessage.Builder().also { it.get_owner_response = User.Builder().build() }.build()
                request.packet?.let { side.injectAdminResponse(it.id, name, fromNode = 7) }
                if (request.want_config_id == SETTINGS_ONLY) {
                    side.tell { my_info = MyNodeInfo.Builder().also { it.my_node_num = 7 }.build() }
                    side.tell { config_complete_id = SETTINGS_ONLY }
                }
                if (request.want_config_id == NODES_ONLY) onListWanted()
            }
            answered = asked.size
            delay(20)
        }
    }

    private suspend fun tellNodes(side: FakeRadioTransport, takes: Duration = Duration.ZERO) {
        side.tell { node_info = NodeInfo.Builder().also { it.num = 7 }.build() }
        delay(takes)
        side.tell { config_complete_id = NODES_ONLY }
    }

    private fun FakeRadioTransport.tell(build: FromRadio.Builder.() -> Unit) =
        injectFrame(FromRadio.Builder().apply(build).build().toFrame())

    private fun textPacket(
        id: Int,
        from: Int,
        channel: Int,
        text: String,
        to: Int = NodeId.BROADCAST.raw,
        port: PortNum = PortNum.TEXT_MESSAGE_APP,
    ) = MeshPacket.Builder().also {
        it.id = id
        it.from = from
        it.to = to
        it.channel = channel
        it.rx_time = 1000
        it.decoded = Data.Builder().also { data ->
            data.portnum = port
            data.payload = text.encodeUtf8()
            data.want_response = port == PortNum.POSITION_APP
        }.build()
    }.build()

    private fun sent(to: FakeRadioTransport = fake) = to.outboundFrames().map { ToRadio.ADAPTER.decode(it.bytes.substring(FRAME_HEADER)) }

    private fun texts(of: FakeRadioTransport = fake) = of.outboundPackets().filter { it.decoded?.portnum == PortNum.TEXT_MESSAGE_APP }

    private fun nodeListRequests() = sent().count { it.want_config_id == NODES_ONLY }

    private companion object {
        const val FRAME_HEADER = 4
        const val SETTINGS_ONLY = 69420
        const val NODES_ONLY = 69421
    }
}
