// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.radio

import kotlin.math.abs
import org.meshtastic.proto.Channel
import org.meshtastic.proto.ChannelSettings
import org.meshtastic.proto.Config
import org.meshtastic.proto.MeshPacket
import org.meshtastic.proto.NodeInfo
import org.meshtastic.proto.PortNum
import org.meshtastic.proto.Position
import org.meshtastic.sdk.BatteryStatus
import org.meshtastic.sdk.LatLng
import org.meshtastic.sdk.LoRaFrequency
import org.meshtastic.sdk.NodeChange
import org.meshtastic.sdk.NodeId
import org.meshtastic.sdk.RadioSessionEvent
import org.meshtastic.sdk.toBatteryStatus
import org.meshtastic.sdk.toHex
import org.meshtastic.sdk.toLatLng

/** What the app knows of the mesh: all of it was told by the radio. */
data class Mesh(
    val link: Link = Link.NotConnected,
    val ownNum: Int? = null,
    val nodes: Map<Int, Node> = emptyMap(),
    val channels: List<MeshChannel> = emptyList(),
    /** The channel, by index, on which each node's position last came in. The radio itself does not keep this. */
    val fixChannels: Map<Int, Int> = emptyMap(),
    /** Where each moving node was heading when its position last came in. The radio does not keep this either. */
    val courses: Map<Int, Course> = emptyMap(),
    /** Where our radio was when it last said so, also before the app was started. Without a GPS signal it says nothing. */
    val ownFix: Fix? = null,
    /** Whether the nodes and channels are still those of the last time, see [Radio.remember]. */
    val isFromBefore: Boolean = false,
) {
    val own: Node? get() = nodes[ownNum]

    /** Where [node] is heading, or null when it stands still or when that is not known for the place where it is now. */
    fun courseOf(node: Node): Course? = courses[node.num]?.takeIf { course ->
        // The own place is read every few seconds, but its direction comes only when the radio tells the mesh.
        node.fix != null && abs(node.fix.time - course.time) <= COURSE_LASTS
    }
}

/** The connection to the radio, with the steps in which the official app tells how it is made. */
enum class Link {
    NotConnected,
    Connecting,

    /** The radio tells its settings. */
    LoadingConfig,

    /** The radio tells its nodes, which takes the longest when there are many. */
    LoadingNodes,
    Reconnecting,
    Connected,
}

data class Node(
    val num: Int,
    val shortName: String,
    val longName: String,
    val battery: BatteryStatus?,
    /** Signal to noise ratio of the last packet, in dB. Only meaningful for a node heard directly. */
    val snr: Float,
    val hopsAway: Int?,
    val viaMqtt: Boolean,
    /** In seconds since 1970, or 0 when the radio does not know. */
    val lastHeard: Int,
    val fix: Fix?,
    /** Whether the radio knows its public key, without which nothing can be sent to this node alone. */
    val hasKey: Boolean = false,
    /** Marked so in the official app; the radio keeps it. */
    val isFavourite: Boolean = false,
)

/**
 * Where a node was, and when, in seconds since 1970; 0 when the node did not say.
 *
 * @param within how far away, in metres, the node may really have been because it shares only an approximate place, or
 *   null when it shares what its GPS says
 */
data class Fix(val place: LatLng, val time: Int, val within: Double? = null)

/** Which way a node was moving, clockwise from north, and when. That is not where its owner looked. */
data class Course(val degrees: Double, val kilometresPerHour: Int, val time: Int)

data class MeshChannel(val index: Int, val name: String, val hasPrivateKey: Boolean, val location: LocationSharing)

/** What this radio tells a channel about its own place. */
enum class LocationSharing { Off, Approximate, Precise }

/** The mesh after the radio reported [event]. */
fun Mesh.after(event: RadioSessionEvent): Mesh = when (event) {
    is RadioSessionEvent.Ready -> {
        val lora = event.configBundle?.configs?.firstNotNullOfOrNull { it.lora }
        copy(
            ownNum = event.myInfo?.my_node_num ?: ownNum,
            nodes = event.nodes.values.associate { it.num to it.toNode(nodes[it.num]) },
            channels = event.channels.orEmpty().toMeshChannels(lora),
            fixChannels = fixChannels.filterKeys { NodeId(it) in event.nodes },
            isFromBefore = false,
        ).withOwnFix()
    }

    is RadioSessionEvent.NodeChanged -> when (val change = event.change) {
        is NodeChange.Added -> with(change.node)
        is NodeChange.Updated -> with(change.node)
        is NodeChange.Removed -> change.nodeId.raw.let { copy(nodes = nodes - it, fixChannels = fixChannels - it, courses = courses - it) }
        else -> this
    }

    // Asked for to learn where this radio is now. Newer firmware leaves the positions of the others out.
    is RadioSessionEvent.NodeDbRefreshed -> ownNum?.let { event.nodes[NodeId(it)] }?.let { with(it) } ?: this

    // Names of channels can depend on the settings, so they are read again with the next session.
    else -> this
}

/** The mesh after the radio passed on [packet]. */
fun Mesh.heard(packet: MeshPacket): Mesh {
    val position = packet.livePosition() ?: return this
    val course = position.course()
    return copy(
        fixChannels = fixChannels + (packet.from to packet.channel),
        courses = if (course != null) courses + (packet.from to course) else courses - packet.from,
    )
}

/**
 * How far off an approximate place can be, in metres: half a step of the grid it was rounded to.
 *
 * Firmware keeps the first bits of each coordinate and moves the place to the middle of its square. Only a live packet says
 * how many bits: radios with firmware 2.7 do not store it, and 2.8 says 32, as if the place was exact, where it does not know.
 * But the middle of a square is easy to tell: after those
 * bits comes a one, and then only zeros, in both coordinates alike. By chance that happens once in 16 million places.
 */
private fun Position.within(): Double? {
    val zeros = latitude_i?.countTrailingZeroBits()?.takeIf { it == longitude_i?.countTrailingZeroBits() } ?: 0
    val bits = if (precision_bits in 1 until PRECISE_BITS) precision_bits else 31 - zeros
    return if (bits in APPROXIMATE_BITS) (1 shl (31 - bits)) * METRES_PER_STEP else null
}

/** Standing still, a GPS makes up a direction, so it counts only at walking speed. */
private fun Position.course(): Course? {
    val track = ground_track ?: return null
    val speed = ground_speed ?: return null
    return if (speed >= WALKING) Course(track * DEGREES_PER_TRACK, speed, time) else null
}

private fun Mesh.with(node: NodeInfo) =
    copy(nodes = nodes + (node.num to node.toNode(nodes[node.num]))).let { if (node.num == ownNum) it.withOwnFix() else it }

/** Keeps the place that our radio told, or gives it the one that is known from before. */
private fun Mesh.withOwnFix(): Mesh {
    val own = own ?: return this
    return if (own.fix != null) copy(ownFix = own.fix) else copy(nodes = nodes + (own.num to own.copy(fix = ownFix)))
}

private fun NodeInfo.toNode(before: Node?): Node {
    val id = NodeId(num).toHex()
    return Node(
        num = num,
        shortName = user?.short_name.orEmpty().ifBlank { id.takeLast(4) },
        longName = user?.long_name.orEmpty().ifBlank { "!$id" },
        battery = device_metrics?.toBatteryStatus(),
        snr = snr,
        hopsAway = hops_away,
        viaMqtt = via_mqtt,
        lastHeard = last_heard,
        // A radio without a GPS fix reports 0,0: the last place it knew is still the best answer, and its age shows.
        // Without the altitude: nodes on one spot of the map are at the same place, however high.
        fix = position?.let { p -> p.toLatLng()?.let { Fix(it.copy(altitudeMeters = null), p.time, p.within()) } } ?: before?.fix,
        hasKey = (user?.public_key?.size ?: 0) == PUBLIC_KEY_BYTES,
        isFavourite = is_favorite,
    )
}

/**
 * The position in this packet, if it was just received.
 *
 * Firmware 2.8 also replays stored positions after connecting. Those name the channel of the node's name instead of the
 * position's, and are recognised like in the SDK: marked as received over LoRa, but without a signal strength.
 */
private fun MeshPacket.livePosition(): Position? {
    val data = decoded ?: return null
    val replayed = transport_mechanism == MeshPacket.TransportMechanism.TRANSPORT_LORA && rx_rssi == null
    if (data.portnum != PortNum.POSITION_APP || replayed) return null
    return runCatching { Position.ADAPTER.decode(data.payload) }.getOrNull()?.takeIf { it.toLatLng() != null }
}

private fun List<Channel>.toMeshChannels(lora: Config.LoRaConfig?): List<MeshChannel> {
    val primary = firstOrNull { it.role == Channel.Role.PRIMARY }?.settings
    return filter { it.role != Channel.Role.DISABLED }.map { channel ->
        val settings = channel.settings ?: ChannelSettings.Builder().build()
        MeshChannel(
            index = channel.index,
            name = lora?.let { LoRaFrequency.hashedChannelName(settings.name, it.use_preset, it.modem_preset) } ?: settings.name,
            hasPrivateKey = !settings.usesPublicKey(primary),
            location = when (settings.module_settings?.position_precision ?: 0) {
                0 -> LocationSharing.Off
                PRECISE_BITS -> LocationSharing.Precise
                else -> LocationSharing.Approximate
            },
        )
    }
}

/** Whether everybody can read this channel: the rule of the official Android app and the firmware. */
private fun ChannelSettings.usesPublicKey(primary: ChannelSettings?): Boolean = when (psk.size) {
    0 -> primary == null || primary === this || primary.usesPublicKey(null)
    1 -> true
    PUBLIC_KEY.size -> psk.rangeEquals(0, PUBLIC_KEY, 0, PUBLIC_KEY.size - 1) // the last byte picks one of a public family
    else -> false
}

/** The key that every radio ships with. It is in the public firmware source. */
private val PUBLIC_KEY =
    intArrayOf(0xd4, 0xf1, 0xbb, 0x3a, 0x20, 0x29, 0x07, 0x59, 0xf0, 0xbc, 0xff, 0xab, 0xcf, 0x4e, 0x69, 0x01)
        .map(Int::toByte).toByteArray()

private const val PRECISE_BITS = 32

/** What firmware rounds to, as in the official app. Any finer is as good as precise. */
private val APPROXIMATE_BITS = 10..19

/** A coordinate counts in 0.0000001 degree. This is that much of latitude. */
private const val METRES_PER_STEP = 0.0111319490793

/** In km/h, as radios tell it. */
private const val WALKING = 2

/** What the firmware and the official app use. The description of the field says 1/100 degree, which is not so. */
private const val DEGREES_PER_TRACK = 1e-5
private const val COURSE_LASTS = 60 // seconds

private const val PUBLIC_KEY_BYTES = 32
