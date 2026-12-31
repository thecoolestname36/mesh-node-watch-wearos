// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.radio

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
) {
    val own: Node? get() = nodes[ownNum]
}

enum class Link { NotConnected, Connecting, Connected }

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
)

/** Where a node was, and when, in seconds since 1970; 0 when the node did not say. */
data class Fix(val place: LatLng, val time: Int)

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
        )
    }

    is RadioSessionEvent.NodeChanged -> when (val change = event.change) {
        is NodeChange.Added -> with(change.node)
        is NodeChange.Updated -> with(change.node)
        is NodeChange.Removed -> copy(nodes = nodes - change.nodeId.raw)
        else -> this
    }

    // Asked for to learn where this radio is now. Newer firmware leaves the positions of the others out.
    is RadioSessionEvent.NodeDbRefreshed -> ownNum?.let { event.nodes[NodeId(it)] }?.let { with(it) } ?: this

    // Names of channels can depend on the settings, so they are read again with the next session.
    else -> this
}

/** The mesh after the radio passed on [packet]. */
fun Mesh.heard(packet: MeshPacket): Mesh =
    if (packet.isLivePosition()) copy(fixChannels = fixChannels + (packet.from to packet.channel)) else this

private fun Mesh.with(node: NodeInfo) = copy(nodes = nodes + (node.num to node.toNode(nodes[node.num])))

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
        fix = position?.let { p -> p.toLatLng()?.let { Fix(it, p.time) } } ?: before?.fix,
        hasKey = (user?.public_key?.size ?: 0) == PUBLIC_KEY_BYTES,
    )
}

/**
 * Whether this packet carries a position that was just received.
 *
 * Firmware 2.8 also replays stored positions after connecting. Those name the channel of the node's name instead of the
 * position's, and are recognised like in the SDK: marked as received over LoRa, but without a signal strength.
 */
private fun MeshPacket.isLivePosition(): Boolean {
    val data = decoded ?: return false
    val replayed = transport_mechanism == MeshPacket.TransportMechanism.TRANSPORT_LORA && rx_rssi == null
    if (data.portnum != PortNum.POSITION_APP || replayed) return false
    return runCatching { Position.ADAPTER.decode(data.payload) }.getOrNull()?.toLatLng() != null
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
private const val PUBLIC_KEY_BYTES = 32
