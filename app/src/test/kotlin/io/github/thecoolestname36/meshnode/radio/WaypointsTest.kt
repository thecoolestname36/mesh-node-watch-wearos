// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.radio

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.meshtastic.proto.Data
import org.meshtastic.proto.MeshPacket
import org.meshtastic.proto.PortNum
import org.meshtastic.proto.Waypoint
import org.meshtastic.sdk.NodeId
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class WaypointsTest {
    private val folder = Files.createTempDirectory("waypoints").toFile()
    private val file = folder.resolve("waypoints")
    private val store = Waypoints(file)
    private val team = Chat.InChannel(1)

    @AfterTest
    fun removeFolder() {
        folder.deleteRecursively()
    }

    private fun waypoint(id: Int = 1, name: String = "Bridge", lockedTo: Int = 0, expire: Int = 0) =
        newWaypoint(450_000_000, -300_000_000).newBuilder().also {
            it.id = id
            it.name = name
            it.locked_to = lockedTo
            it.expire = expire
        }.build()

    private fun receive(waypoint: Waypoint, from: Int = 5, chat: Chat = team) = store.receive(Pin(waypoint, chat, from, time = 100), now = 1000)

    private val names get() = store.list.value.map { it.waypoint.name }

    @Test
    fun `a change takes the place of what it changes, and the end takes it away`() {
        receive(waypoint())
        receive(waypoint(name = "Old bridge"), from = 6)
        assertEquals(listOf("Old bridge"), names)
        receive(waypoint(expire = 1), from = 7)
        assertEquals(emptyList(), names)
    }

    @Test
    fun `a locked one can be changed or deleted by its owner only`() {
        receive(waypoint(lockedTo = 5), from = 6)
        assertEquals(emptyList(), names, "made up by somebody else")
        receive(waypoint(lockedTo = 5))
        receive(waypoint(name = "Mine now"), from = 6) // says that it is not locked
        receive(waypoint(name = "Mine now", lockedTo = 6), from = 6)
        receive(waypoint(expire = 1), from = 6)
        assertEquals(listOf("Bridge"), names)
        receive(waypoint(name = "Ford", lockedTo = 5))
        assertEquals(listOf("Ford"), names)
    }

    @Test
    fun `a stranger on another channel cannot move or delete one of ours`() {
        receive(waypoint())
        receive(waypoint(name = "Trap"), from = 6, chat = Chat.InChannel(0))
        receive(waypoint(expire = 1), from = 6, chat = Chat.InChannel(0))
        receive(waypoint(expire = 1), from = 6, chat = Chat.With(6))
        assertEquals(listOf("Bridge"), names)
    }

    @Test
    fun `it goes from the map when its time is over, or its channel is switched off`() {
        receive(waypoint(1, "An hour", expire = 4600))
        receive(waypoint(2, "For ever", expire = NEVER))
        receive(waypoint(3, "Also for ever"))
        fun shown(now: Int, hidden: Set<Int> = emptySet()) = store.list.value.onMap(hidden, now).map { it.waypoint.name }
        assertEquals(listOf("An hour", "For ever", "Also for ever"), shown(now = 4599))
        assertEquals(listOf("For ever", "Also for ever"), shown(now = 4600))
        assertEquals(emptyList(), shown(now = 1000, hidden = setOf(1)))
    }

    @Test
    fun `what strangers send does not push out the waypoints of friends, nor does what is over`() {
        receive(waypoint(1, "Camp"))
        receive(waypoint(2, "Over soon", expire = 1100))
        (1000..1200).forEach { receive(waypoint(it, "Spam"), chat = Chat.InChannel(0)) }
        (2000..2200).forEach { receive(waypoint(it, "Spam"), from = it, chat = Chat.With(it)) }
        assertTrue("Camp" in names)
        assertEquals(100, names.size)
        store.receive(Pin(waypoint(3, "Later"), team, from = 5, time = 1200), now = 1200)
        assertFalse("Over soon" in names)
    }

    @Test
    fun `our own shows also when its channel is switched off, or nobody could see what became of it`() {
        store.put(Pin(waypoint(), team, from = 1, time = 100, packet = 33, delivery = Delivery.NotSent), now = 1000)
        receive(waypoint(2, "Theirs"))
        assertEquals(listOf("Bridge"), store.list.value.onMap(hidden = setOf(1), now = 1000).map { it.waypoint.name })
    }

    @Test
    fun `all of it is there again the next time, also what the app does not show`() {
        val fenced = waypoint().newBuilder().also {
            it.geofence_radius = 200
            it.notify_on_enter = true
        }.build()
        val pins = listOf(
            Pin(fenced, team, from = 5, time = 100),
            Pin(waypoint(2), Chat.With(-7), from = 1, time = 200, packet = 33, delivery = Delivery.Heard),
            Pin(waypoint(3), team, from = 1, time = 300, packet = 34, delivery = Delivery.Sent),
        )
        val read = runBlocking(Dispatchers.Default) {
            withTimeout(5.seconds) {
                val job = launch { store.keep() }
                pins.forEach { store.put(it, now = 300) }
                while (Waypoints(file).list.value.size < pins.size) delay(10)
                job.cancelAndJoin()
                Waypoints(file).list.value
            }
        }
        assertEquals(pins.dropLast(1) + pins.last().copy(delivery = Delivery.Unconfirmed), read)
    }

    @Test
    fun `one that the radio took to delete is not there the next time, and one that it did not take is`() {
        val read = runBlocking(Dispatchers.Default) {
            withTimeout(5.seconds) {
                receive(waypoint(1, "Taken"))
                receive(waypoint(2, "On its way"))
                store.list.value.forEachIndexed { place, pin -> store.startEnd(pin.key, packet = 50 + place) }
                store.setDelivery(50, Delivery.Sent)
                val job = launch { store.keep() }
                while (!file.exists()) delay(10)
                job.cancelAndJoin()
                Waypoints(file).list.value
            }
        }
        assertEquals(listOf("On its way"), read.map { it.waypoint.name })
        assertEquals(1, read.onMap(emptySet(), now = 1000).size)
    }

    @Test
    fun `a change that comes while we delete one is not lost`() {
        receive(waypoint())
        store.startEnd(store.list.value.single().key, packet = 50)
        receive(waypoint(name = "Still needed"), from = 6)
        assertTrue(store.settleEnd(50, hasLeft = true))
        assertEquals(listOf("Still needed"), store.list.value.onMap(emptySet(), now = 1000).map { it.waypoint.name })
    }

    @Test
    fun `those at one spot are found together, the newest first`() {
        fun at(id: Int, latitude: Int, time: Int) =
            Pin(waypoint(id).newBuilder().also { it.latitude_i = latitude }.build(), team, from = 5, time)
        val pins = listOf(at(1, 450_000_000, 100), at(2, 450_000_200, 200), at(3, 450_001_000, 300)) // 2 and 11 metres away
        assertEquals(listOf(2, 1), pins.at(pins.first()).map { it.waypoint.id })
        assertEquals(listOf(3), pins.at(pins.last()).map { it.waypoint.id })
        assertEquals(listOf(listOf(3), listOf(2, 1)), pins.spots().map { spot -> spot.map { it.waypoint.id } })
    }

    @Test
    fun `a damaged file is an empty one`() = listOf("", "something else entirely, and longer than that").forEach {
        file.writeText(it)
        assertEquals(emptyList(), Waypoints(file).list.value)
    }

    @Test
    fun `what becomes of ours is told by the number of its packet`() {
        store.put(Pin(waypoint(), team, from = 1, time = 100, packet = 33, delivery = Delivery.Sending), now = 1000)
        receive(waypoint(2))
        store.setDelivery(33, Delivery.Heard)
        store.setDelivery(33, Delivery.Unconfirmed)
        store.setDelivery(0, Delivery.Heard)
        assertEquals(listOf(Delivery.Heard, Delivery.Received), store.list.value.map { it.delivery })
    }

    @Test
    fun `one that is no character, or none, is a pin`() {
        fun emoji(icon: Int) = Pin(waypoint().newBuilder().also { it.icon = icon }.build(), team, from = 5, time = 0).emoji
        val pin = String(Character.toChars(PUSHPIN))
        assertEquals("\uD83C\uDFE0", emoji(0x1F3E0))
        listOf(0, 10, -1, 0xD83D, 0x110000, Int.MAX_VALUE).forEach { assertEquals(pin, emoji(it), "$it") }
    }

    @Test
    fun `it belongs to the channel it came on, or to its sender when it is for us alone`() {
        fun packet(to: Int, from: Int = 9, port: PortNum = PortNum.WAYPOINT_APP) = MeshPacket.Builder().also {
            it.id = 3
            it.from = from
            it.to = to
            it.channel = 2
            it.decoded = Data.Builder().also { data ->
                data.portnum = port
                data.payload = Waypoint.ADAPTER.encodeByteString(waypoint().newBuilder().also { w -> w.local_only = true }.build())
            }.build()
        }.build().waypoint(ownNum = 7, now = 50)
        assertEquals(Pin(waypoint(), Chat.InChannel(2), from = 9, time = 50, packet = 3), packet(NodeId.BROADCAST.raw))
        assertEquals(Chat.With(9), packet(to = 7)?.chat)
        assertEquals(Chat.With(8) to true, packet(to = 8, from = 7)?.let { it.chat to it.isOwn }, "made on the radio itself")
        assertNull(packet(to = 8), "for somebody else")
        assertNull(packet(NodeId.BROADCAST.raw, port = PortNum.TEXT_MESSAGE_APP))
    }

    @Test
    fun `a new one is offered to a channel that strangers cannot read`() {
        val channels = listOf(0 to false, 1 to true, 2 to true).map { (index, hasKey) -> MeshChannel(index, "c$index", hasKey, LocationSharing.Off) }
        assertEquals(1, Mesh(channels = channels).channelForWaypoint(last = null))
        assertEquals(0, Mesh(channels = channels).channelForWaypoint(last = 0), "the user chose it the last time")
        assertEquals(1, Mesh(channels = channels).channelForWaypoint(last = 9), "which is gone")
        assertEquals(0, Mesh(channels = channels.take(1)).channelForWaypoint(last = null))
        assertNull(Mesh().channelForWaypoint(last = null))
    }
}
