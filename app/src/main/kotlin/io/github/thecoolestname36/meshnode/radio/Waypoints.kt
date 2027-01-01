// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.radio

import java.io.File
import java.io.IOException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.update
import org.meshtastic.proto.MeshPacket
import org.meshtastic.proto.PortNum
import org.meshtastic.proto.Waypoint
import org.meshtastic.sdk.LatLng
import org.meshtastic.sdk.NodeId

/**
 * A waypoint, and where it came from. All of [waypoint] is kept, also what this app does not show, so that a change of its name does
 * not take anything from it.
 *
 * @param chat who can see it: everybody in a channel, or one node. Changes go to the same
 * @param from the node that sent it last, [time] when, in seconds since 1970
 * @param packet the number of the packet in which we sent it, and [delivery] what became of that
 * @param end set while we are deleting it for everybody
 */
data class Pin(
    val waypoint: Waypoint,
    val chat: Chat,
    val from: Int,
    val time: Int,
    val packet: Int = 0,
    val delivery: Delivery = Delivery.Received,
    val end: End? = null,
) {
    /** The number of the [packet] that deletes it, and whether the radio [isTaken] it. */
    data class End(val packet: Int, val isTaken: Boolean = false)

    /**
     * Tells it from all others. Anybody can send any number, so the same number from another chat is another waypoint: a stranger on a
     * public channel must not be able to move one that friends share.
     */
    val key = when (chat) {
        is Chat.InChannel -> "${waypoint.id} c${chat.index}"
        is Chat.With -> "${waypoint.id} n${chat.node}"
    }

    val place: LatLng? = waypoint.latitude_i?.let { latitude ->
        waypoint.longitude_i?.let { LatLng(latitude * DEGREES, it * DEGREES) }
    }

    /** As the official app: a pin when it has none of its own, or something that is no character. */
    val emoji: String = emojiOf(waypoint.icon)
}

/** The older ones are a plain drawing unless a mark after them asks for the picture in colour. */
fun emojiOf(icon: Int): String {
    val shown = icon.takeIf { it > ' '.code && it !in SURROGATES && Character.isDefined(it) } ?: PUSHPIN
    return String(Character.toChars(shown)) + if (shown in OLD_EMOJIS) "\uFE0F" else ""
}

/** One that is locked can be changed by one node only. */
fun Waypoint.isFor(node: Int?) = locked_to == 0 || locked_to == node

/** 0 and the largest number there is mean never, and 1 that it was deleted. */
fun Waypoint.isOver(now: Int) = expires && expire.toUInt() <= now.toUInt()

val Waypoint.expires get() = expire != 0 && expire != NEVER

/** The waypoints that came through one radio, the newest last, in one small [file] on the watch. */
class Waypoints(file: File) {
    private val kept = Kept(file)
    private var inFile = read()
    private val all = MutableStateFlow(inFile)
    val list: StateFlow<List<Pin>> = all.asStateFlow()

    private val fresh = MutableSharedFlow<Pin>(extraBufferCapacity = 8)

    /** Those of others that were not here before, once each. */
    val news: SharedFlow<Pin> = fresh.asSharedFlow()

    /** Takes what somebody sent: a new one, a change, or the end of one. Of a locked one only its owner can do that. */
    fun receive(pin: Pin, now: Int) {
        val before = all.value.find { it.key == pin.key }
        if (!pin.waypoint.isFor(pin.from) || before?.waypoint?.isFor(pin.from) == false) return
        when {
            pin.waypoint.isOver(now) -> remove(pin.key)
            pin.place == null -> return
            else -> {
                put(pin, now)
                if (before == null && !pin.isOwn) fresh.tryEmit(pin)
            }
        }
    }

    /** Puts it in the place of the one with the same key, if there is one. Those that are over make room. */
    fun put(pin: Pin, now: Int) = all.update { pins ->
        val others = pins.filterNot { it.key == pin.key || it.waypoint.isOver(now) }
        if (others.size < KEPT) others + pin else others - others.leastMissed() + pin
    }

    /**
     * The oldest one of the channel that has the most, and of others rather than of ours: whoever fills a public channel pushes out
     * only what is there. Direct messages count as one channel, because anybody can write under many numbers.
     */
    private fun List<Pin>.leastMissed(): Pin {
        val fullest = groupBy { (it.chat as? Chat.InChannel)?.index }.values.maxBy { it.size }
        return fullest.find { !it.isOwn } ?: fullest.first()
    }

    fun remove(key: String) = all.update { pins -> pins.filterNot { it.key == key } }

    /** The one with this [key] is being deleted for everybody, by the packet with this number. Until that is settled it only hides. */
    fun startEnd(key: String, packet: Int) = all.update { pins -> pins.map { if (it.key == key) it.copy(end = Pin.End(packet)) else it } }

    /**
     * Nothing more will be heard of the [packet] that deletes one: that goes for good, or comes back to the map.
     *
     * @param hasLeft whether the packet left our radio, or null when only [setDelivery] can tell
     * @return whether it is gone
     */
    fun settleEnd(packet: Int, hasLeft: Boolean?): Boolean {
        val pin = all.value.find { it.end?.packet == packet } ?: return true // somebody else changed or deleted it meanwhile
        val isGone = hasLeft ?: pin.end!!.isTaken
        all.update { pins -> pins.mapNotNull { if (it.end?.packet != packet) it else if (isGone) null else it.copy(end = null) } }
        return isGone
    }

    fun setDelivery(packet: Int, delivery: Delivery) = all.update { pins ->
        pins.map {
            when {
                it.packet == packet && it.isOwn && delivery.isNewsAfter(it.delivery) -> it.copy(delivery = delivery)
                it.end?.packet == packet && delivery == Delivery.Sent -> it.copy(end = Pin.End(packet, isTaken = true))
                else -> it
            }
        }
    }

    /** The connection has ended, so nothing more will be heard of what was on its way. */
    fun settle() = all.update { pins -> pins.map { it.copy(delivery = it.delivery.settled()) } }

    /** Writes every change to the file, until it is cancelled. */
    suspend fun keep() = all.filter { it != inFile }.collect { pins ->
        val lasting = pins.filter { it.end?.isTaken != true } // the app may be closed before the end is settled
        val isKept = kept.replaceWith { out ->
            out.writeInt(FORMAT)
            out.writeInt(lasting.size)
            lasting.forEach {
                val bytes = Waypoint.ADAPTER.encode(it.waypoint)
                out.writeInt(bytes.size)
                out.write(bytes)
                out.writeChat(it.chat)
                out.writeInt(it.from)
                out.writeInt(it.time)
                out.writeInt(it.packet)
                out.writeUTF(it.delivery.name)
            }
        }
        if (isKept) inFile = pins
    }

    /** Deletes the file. What is in memory is not written any more. */
    fun delete() = kept.delete()

    private fun read(): List<Pin> = kept.readWhole { from ->
        if (from.readInt() != FORMAT) return@readWhole null
        val count = from.readInt()
        if (count !in 0..KEPT) return@readWhole null // damaged, and could ask for more memory than there is
        List(count) {
            val size = from.readInt()
            if (size !in 0..PACKET_BYTES) throw IOException("damaged")
            Pin(
                waypoint = Waypoint.ADAPTER.decode(ByteArray(size).also(from::readFully)),
                chat = from.readChat(),
                from = from.readInt(),
                time = from.readInt(),
                packet = from.readInt(),
                delivery = Delivery.valueOf(from.readUTF()).settled(),
            )
        }
    }.orEmpty()

    private companion object {
        const val FORMAT = 1
        const val KEPT = 100
        const val PACKET_BYTES = 512
    }
}

val Pin.isOwn get() = delivery != Delivery.Received

/** The waypoint that somebody sent to a whole channel or to us alone, or that was made on our radio itself, or null when it is none. */
fun MeshPacket.waypoint(ownNum: Int?, now: Int): Pin? {
    val data = decoded ?: return null
    if (data.portnum != PortNum.WAYPOINT_APP) return null
    val isOwn = from == ownNum
    val chat = when {
        to == NodeId.BROADCAST.raw -> Chat.InChannel(channel)
        isOwn -> Chat.With(to)
        to == ownNum -> Chat.With(from)
        else -> return null
    }
    val waypoint = runCatching { Waypoint.ADAPTER.decode(data.payload) }.getOrNull()?.takeIf { it.id != 0 } ?: return null
    return Pin(
        // What comes over the mesh is never one that its maker kept to itself, whatever it says.
        if (waypoint.local_only) waypoint.newBuilder().also { it.local_only = false }.build() else waypoint,
        chat, from,
        time = rx_time?.takeIf { it != 0 } ?: now,
        packet = id,
        delivery = if (isOwn) Delivery.Sent else Delivery.Received,
    )
}

/**
 * Those that the map shows: not over, and not from a channel that is switched off. Our own show all the same: only from the map can one
 * see what became of them, and delete them.
 */
fun List<Pin>.onMap(hidden: Set<Int>, now: Int): List<Pin> = filter { pin ->
    pin.place != null && pin.end == null && !pin.waypoint.isOver(now) && (pin.isOwn || (pin.chat as? Chat.InChannel)?.index !in hidden)
}

/** Those at the spot of [pin], which no zoom of the map tells apart, the newest first. */
fun List<Pin>.at(pin: Pin): List<Pin> {
    val place = pin.place ?: return emptyList()
    return asReversed().filter { it.place?.isAtSpotOf(place) == true }
}

/** All of them, those at one spot together. The newest of each comes first, and is the one to draw. */
fun List<Pin>.spots(): List<List<Pin>> {
    val spots = mutableListOf<List<Pin>>()
    asReversed().forEach { pin -> if (spots.none { pin in it }) spots += at(pin) }
    return spots
}

fun newWaypoint(latitude: Int, longitude: Int): Waypoint = Waypoint.Builder().also {
    it.latitude_i = latitude
    it.longitude_i = longitude
    it.icon = PUSHPIN
    it.expire = NEVER
}.build()

/**
 * The channel, by index, that is offered first for a new waypoint: the [last] one, or else one that strangers cannot read. The official
 * app takes the first channel without asking, which is the public one on most radios, and a waypoint tells a place.
 */
fun Mesh.channelForWaypoint(last: Int?): Int? =
    (channels.find { it.index == last } ?: channels.find { it.hasPrivateKey } ?: channels.firstOrNull())?.index

/** What the radio takes. */
fun fitName(text: String) = text.fit(29)

fun fitDescription(text: String) = text.fit(99)

const val NEVER = Int.MAX_VALUE
const val PUSHPIN = 0x1F4CD
private const val DEGREES = 1e-7

private val OLD_EMOJIS = 0x2000..0x2BFF

/** Halves of characters, which cannot be shown alone. */
private val SURROGATES = 0xD800..0xDFFF
