// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.radio

import okio.ByteString
import okio.ByteString.Companion.toByteString
import org.meshtastic.proto.Channel
import org.meshtastic.proto.ChannelSettings
import org.meshtastic.proto.Config
import org.meshtastic.proto.Data
import org.meshtastic.proto.DeviceMetadata
import org.meshtastic.proto.MeshPacket
import org.meshtastic.proto.MeshPacket.TransportMechanism
import org.meshtastic.proto.ModuleSettings
import org.meshtastic.proto.MyNodeInfo
import org.meshtastic.proto.NodeInfo
import org.meshtastic.proto.PortNum
import org.meshtastic.proto.Position
import org.meshtastic.proto.User
import org.meshtastic.sdk.ConfigBundle
import org.meshtastic.sdk.LatLng
import org.meshtastic.sdk.NodeChange
import org.meshtastic.sdk.NodeId
import org.meshtastic.sdk.RadioSessionEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MeshTest {

    @Test
    fun `a new session brings the nodes and the own node`() {
        val mesh = Mesh().after(ready(node(OWN, "ME", position(45.0, -30.0, time = 100)), node(OTHER, "ANN")))

        assertEquals(setOf(OWN, OTHER), mesh.nodes.keys)
        assertEquals("ME", mesh.own?.shortName)
        assertEquals(Fix(LatLng(45.0, -30.0), 100), mesh.own?.fix)
        assertNull(mesh.nodes[OTHER]?.fix)
    }

    @Test
    fun `a node without a name goes by its number`() {
        val mesh = Mesh().after(ready(node(0x1234abcd, name = null)))

        assertEquals("abcd", mesh.nodes[0x1234abcd]?.shortName)
        assertEquals("!1234abcd", mesh.nodes[0x1234abcd]?.longName)
    }

    @Test
    fun `without a signal our radio is where it was when the app was last open`() {
        val before = Fix(LatLng(45.0, -30.0), time = 500)
        val silent = Mesh(ownFix = before).after(ready(node(OWN, "ME"), node(5, "ACE")))
        assertEquals(before, silent.own?.fix)
        assertNull(silent.nodes.getValue(5).fix, "nobody else is there")

        val found = silent.after(ready(node(OWN, "ME", position(45.1, -30.1, time = 900))))
        assertEquals(900, found.ownFix?.time)
        assertEquals(900, found.after(ready(node(OWN, "ME", position(0.0, 0.0, time = 950)))).own?.fix?.time)
        assertNull(Mesh().after(ready(node(OWN, "ME"))).own?.fix, "never told")
    }

    @Test
    fun `a position at 0,0 leaves the last known place, with its own time`() {
        val mesh = Mesh()
            .after(ready(node(OTHER, "ANN", position(45.0, -30.0, time = 100))))
            .after(changed(node(OTHER, "ANN", position(0.0, 0.0, time = 200))))

        assertEquals(Fix(LatLng(45.0, -30.0), 100), mesh.nodes[OTHER]?.fix)
    }

    @Test
    fun `a node of the last time keeps its place when the radio tells it without one, as in the official app, but is gone when it is not told`() {
        val last = Mesh().after(ready(node(OWN, "ME"), node(5, "ACE", position(45.0, -30.0, 500)), node(6, "FOX"))).copy(isFromBefore = true)
        val told = last.after(ready(node(OWN, "ME"), node(5, "ACE")))

        assertEquals(500, told.nodes.getValue(5).fix?.time)
        assertEquals(setOf(OWN, 5), told.nodes.keys)
        assertEquals(false, told.isFromBefore)
    }

    @Test
    fun `asking for the list again moves the own node and leaves the others alone`() {
        val mesh = Mesh()
            .after(ready(node(OWN, "ME", position(45.0, -30.0, time = 100)), node(OTHER, "ANN", position(45.1, -30.0, 90))))
            .after(
                RadioSessionEvent.NodeDbRefreshed(
                    sessionId = 1,
                    sequence = 2,
                    nodes = byId(node(OWN, "ME", position(45.2, -30.0, time = 110)), node(OTHER, "ANN")),
                ),
            )

        assertEquals(Fix(LatLng(45.2, -30.0), 110), mesh.own?.fix)
        assertEquals(Fix(LatLng(45.1, -30.0), 90), mesh.nodes[OTHER]?.fix)
    }

    @Test
    fun `a live position tells its channel`() {
        val mesh = Mesh().after(ready(node(OTHER, "ANN"))).heard(packet(channel = 1, rssi = -80))

        assertEquals(mapOf(OTHER to 1), mesh.fixChannels)
    }

    @Test
    fun `a position from an MQTT server is live too`() {
        val mesh = Mesh().after(ready(node(OTHER, "ANN"))).heard(packet(channel = 2, rssi = null, TransportMechanism.TRANSPORT_MQTT))

        assertEquals(mapOf(OTHER to 2), mesh.fixChannels)
    }

    @Test
    fun `an approximate place says how far off it can be, also when only its rounding tells`() {
        fun within(latitude: Int, longitude: Int, bits: Int = 0) = Mesh().after(
            ready(node(OTHER, "ANN", Position.Builder().also {
                it.latitude_i = latitude
                it.longitude_i = longitude
                it.precision_bits = bits
            }.build())),
        ).nodes[OTHER]?.fix?.within
        fun rounded(coordinate: Int, bits: Int) = (coordinate and (-1 shl (32 - bits))) + (1 shl (31 - bits)) // as firmware does it

        // The radii are those of the official app.
        mapOf(10 to 23345.48, 13 to 2918.18, 15 to 729.54, 19 to 45.59).forEach { (bits, metres) ->
            assertEquals(metres, within(rounded(451_234_567, bits), rounded(-301_234_567, bits))!!, absoluteTolerance = metres / 1000)
        }
        assertEquals(2918.18, within(451_234_567, -301_234_567, bits = 13)!!, absoluteTolerance = 3.0)
        assertEquals(null, within(451_234_567, -301_234_567))
        assertEquals(null, within(451_234_567, -301_234_567, bits = 32))
        assertEquals(null, within(rounded(451_234_567, 13), -301_234_567), "only one of the two looks rounded")
        val stored = within(rounded(451_234_567, 13), rounded(-301_234_567, 13), bits = 32)
        assertEquals(2918.18, stored!!, absoluteTolerance = 3.0, "firmware 2.8 says 32 where it does not know")
    }

    @Test
    fun `nodes on one spot are at the same place, however high`() {
        fun at(altitude: Int?) = position(45.0, -30.0, 100).newBuilder().also { it.altitude = altitude }.build()
        val nodes = Mesh().after(ready(node(2, "A", at(200)), node(3, "B", at(250)), node(4, "C", at(null)))).nodes.values

        assertEquals(1, nodes.map { it.fix!!.place }.distinct().size)
    }

    @Test
    fun `what belonged to a node goes with it`() {
        val mesh = Mesh(fixChannels = mapOf(OTHER to 1), courses = mapOf(OTHER to Course(1.0, 5, 100))).after(ready(node(OTHER, "ANN")))
            .after(RadioSessionEvent.NodeChanged(1, 2, NodeChange.Removed(NodeId(OTHER))))

        assertEquals(Triple(emptySet(), emptySet(), emptySet()), Triple(mesh.nodes.keys, mesh.fixChannels.keys, mesh.courses.keys))
    }

    @Test
    fun `a node that moves tells where it is heading`() {
        val mesh = Mesh().after(ready(node(OTHER, "ANN", position(45.0, -30.0, 100))))
            .heard(packet(channel = 0, rssi = -80, payload = moving(track = 13_550_000, speed = 5, time = 100)))

        assertEquals(Course(135.5, 5, 100), mesh.courseOf(mesh.nodes.getValue(OTHER)))
    }

    @Test
    fun `a node that stands still, or does not say, is heading nowhere`() {
        val before = Mesh().after(ready(node(OTHER, "ANN", position(45.0, -30.0, 110))))
            .heard(packet(channel = 0, rssi = -80, payload = moving(track = 9_000_000, speed = 5, time = 100)))

        listOf(9_000_000 to 1, 9_000_000 to null, null to 5).forEach { (track, speed) ->
            val mesh = before.heard(packet(channel = 0, rssi = -80, payload = moving(track, speed, time = 110)))
            assertEquals(null, mesh.courseOf(mesh.nodes.getValue(OTHER)))
        }
    }

    @Test
    fun `a direction does not outlast the place it was told with by more than a minute`() {
        fun courseAt(time: Int): Course? {
            val mesh = Mesh().after(ready(node(OWN, "ME", position(45.0, -30.0, 100))))
                .heard(packet(channel = 0, rssi = -80, payload = moving(track = 0, speed = 5, time = 100), from = OWN))
                .after(changed(node(OWN, "ME", position(45.1, -30.0, time))))
            return mesh.courseOf(mesh.nodes.getValue(OWN))
        }
        assertEquals(Course(0.0, 5, 100), courseAt(160))
        assertEquals(null, courseAt(161))
    }

    @Test
    fun `replayed positions, empty positions and other packets do not tell a channel`() {
        val before = Mesh(fixChannels = mapOf(OTHER to 1)).after(ready(node(OTHER, "ANN")))

        assertEquals(before, before.heard(packet(channel = 0, rssi = null)))
        assertEquals(before, before.heard(packet(channel = 0, rssi = -80, payload = position(0.0, 0.0, 5))))
        assertEquals(before, before.heard(packet(channel = 0, rssi = -80, port = PortNum.TEXT_MESSAGE_APP)))
    }

    @Test
    fun `remembered channels outlive a new session, and are dropped with their node`() {
        val mesh = Mesh(fixChannels = mapOf(OTHER to 1, 99 to 1)).after(ready(node(OTHER, "ANN")))

        assertEquals(mapOf(OTHER to 1), mesh.fixChannels)
    }

    @Test
    fun `channels say whether their key is private and what they are told of the place`() {
        val channels = listOf(
            channel(0, Channel.Role.PRIMARY, name = "", key = byteArrayOf(1), precision = 0),
            channel(1, Channel.Role.SECONDARY, name = "Team", key = ByteArray(32) { 7 }, precision = 32),
            channel(2, Channel.Role.SECONDARY, name = "Hike", key = ByteArray(16) { 7 }, precision = 13),
            channel(3, Channel.Role.SECONDARY, name = "NoKey", key = byteArrayOf(), precision = null),
            channel(4, Channel.Role.DISABLED, name = "", key = byteArrayOf(), precision = null),
        )

        assertEquals(
            listOf(
                MeshChannel(0, "MediumFast", hasPrivateKey = false, LocationSharing.Off),
                MeshChannel(1, "Team", hasPrivateKey = true, LocationSharing.Precise),
                MeshChannel(2, "Hike", hasPrivateKey = true, LocationSharing.Approximate),
                MeshChannel(3, "NoKey", hasPrivateKey = false, LocationSharing.Off),
            ),
            Mesh().after(ready(node(OWN, "ME"), channels = channels)).channels,
        )
    }

    @Test
    fun `a channel without a key has the key of the primary channel`() {
        val channels = listOf(
            channel(0, Channel.Role.PRIMARY, name = "Home", key = ByteArray(32) { 7 }, precision = 0),
            channel(1, Channel.Role.SECONDARY, name = "NoKey", key = byteArrayOf(), precision = 0),
        )

        assertEquals(listOf(true, true), Mesh().after(ready(node(OWN, "ME"), channels = channels)).channels.map { it.hasPrivateKey })
    }

    private fun byId(vararg nodes: NodeInfo) = nodes.associateBy { NodeId(it.num) }

    private fun ready(vararg nodes: NodeInfo, channels: List<Channel> = emptyList()): RadioSessionEvent {
        val me = MyNodeInfo.Builder().also { it.my_node_num = OWN }.build()
        val lora = Config.LoRaConfig.Builder().also {
            it.use_preset = true
            it.modem_preset = Config.LoRaConfig.ModemPreset.MEDIUM_FAST
        }.build()
        return RadioSessionEvent.Ready(
            sessionId = 1,
            myInfo = me,
            configBundle = ConfigBundle(
                myInfo = me,
                metadata = DeviceMetadata.Builder().build(),
                configs = listOf(Config.Builder().also { it.lora = lora }.build()),
                moduleConfigs = emptyList(),
            ),
            channels = channels,
            nodes = byId(*nodes),
        )
    }

    private fun changed(node: NodeInfo) = RadioSessionEvent.NodeChanged(1, 2, NodeChange.Updated(node, emptySet()))

    private fun node(num: Int, name: String?, position: Position? = null) = NodeInfo.Builder().also { node ->
        node.num = num
        node.user = name?.let { User.Builder().also { user -> user.short_name = it }.build() }
        node.position = position
    }.build()

    private fun position(latitude: Double, longitude: Double, time: Int) = Position.Builder().also {
        it.latitude_i = Math.round(latitude * 1e7).toInt()
        it.longitude_i = Math.round(longitude * 1e7).toInt()
        it.time = time
    }.build()

    private fun moving(track: Int?, speed: Int?, time: Int) = position(45.0, -30.0, time).newBuilder().also {
        it.ground_track = track
        it.ground_speed = speed
    }.build()

    private fun packet(
        channel: Int,
        rssi: Int?,
        transport: TransportMechanism = TransportMechanism.TRANSPORT_LORA,
        port: PortNum = PortNum.POSITION_APP,
        payload: Position = position(45.0, -30.0, time = 100),
        from: Int = OTHER,
    ) = MeshPacket.Builder().also {
        it.from = from
        it.channel = channel
        it.rx_rssi = rssi
        it.transport_mechanism = transport
        it.decoded = Data.Builder().also { data ->
            data.portnum = port
            data.payload = Position.ADAPTER.encodeByteString(payload)
        }.build()
    }.build()

    private fun channel(index: Int, role: Channel.Role, name: String, key: ByteArray, precision: Int?) = Channel.Builder().also {
        it.index = index
        it.role = role
        it.settings = ChannelSettings.Builder().also { settings ->
            settings.name = name
            settings.psk = if (key.isEmpty()) ByteString.EMPTY else key.toByteString()
            settings.module_settings = precision?.let { bits -> ModuleSettings.Builder().also { m -> m.position_precision = bits }.build() }
        }.build()
    }.build()

    private companion object {
        const val OWN = 1
        const val OTHER = 2
    }
}
