// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.radio

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.meshtastic.sdk.LatLng

/**
 * The nodes and channels that one radio had when it was last connected, in a [file] on the watch, to show them until it has told them
 * again. The channels are needed for the nodes: without them nobody could tell which ones are switched off. Their keys are not in it.
 */
class Nodes(file: File) {
    private val kept = Kept(file)
    private var inFile: Known? = null

    data class Known(val ownNum: Int, val nodes: Map<Int, Node>, val channels: List<MeshChannel>)

    /** Null when there is none yet, or when the file is damaged. */
    fun read(): Known? = kept.readWhole { from ->
        if (from.readInt() != FORMAT) return@readWhole null
        val ownNum = from.readInt()
        val count = from.readInt()
        if (count !in 0..MOST) return@readWhole null // damaged, and could ask for more memory than there is
        val nodes = List(count) { from.readNode() }.associateBy { it.num }
        val channels = from.readInt()
        if (channels !in 0..MOST) return@readWhole null
        Known(ownNum, nodes, List(channels) { MeshChannel(from.readInt(), from.readUTF(), from.readBoolean(), LocationSharing.valueOf(from.readUTF())) })
    }

    /**
     * Writes them soon after the radio has told them, now and then while it is connected, and when that ends or when it is cancelled:
     * whoever closes the app does not wait for the end of the connection. Not with every change, for on a busy mesh there is one every
     * few seconds.
     */
    suspend fun keep(mesh: StateFlow<Mesh>, soon: Duration = 10.seconds, every: Duration = 5.minutes) =
        try {
            mesh.links().collectLatest { link ->
                if (link == Link.Connected) {
                    delay(soon)
                    while (true) {
                        write(mesh.value)
                        delay(every)
                    }
                } else if (link == Link.NotConnected) {
                    write(mesh.value)
                }
            }
        } finally {
            write(mesh.value)
        }

    /** For good. What is in memory is not written any more. */
    fun delete() = kept.delete()

    private fun Flow<Mesh>.links() = map { it.link }.distinctUntilChanged()

    private fun write(mesh: Mesh) {
        val now = Known(mesh.ownNum ?: return, mesh.nodes, mesh.channels)
        if (mesh.isFromBefore || now.nodes.isEmpty() || now == inFile) return
        val isKept = kept.replaceWith { out ->
            out.writeInt(FORMAT)
            out.writeInt(now.ownNum)
            val nodes = now.nodes.values.take(MOST)
            out.writeInt(nodes.size)
            nodes.forEach { out.writeNode(it) }
            out.writeInt(now.channels.size)
            now.channels.forEach {
                out.writeInt(it.index)
                out.writeUTF(it.name)
                out.writeBoolean(it.hasPrivateKey)
                out.writeUTF(it.location.name)
            }
        }
        if (isKept) inFile = now
    }

    /** All but the battery, which says nothing once it is old. */
    private fun DataOutputStream.writeNode(node: Node) {
        writeInt(node.num)
        writeUTF(node.shortName)
        writeUTF(node.longName)
        writeFloat(node.snr)
        writeInt(node.hopsAway ?: -1)
        writeBoolean(node.viaMqtt)
        writeInt(node.lastHeard)
        writeBoolean(node.hasKey)
        writeBoolean(node.isFavourite)
        writeBoolean(node.fix != null)
        node.fix?.let {
            writeDouble(it.place.latitude)
            writeDouble(it.place.longitude)
            writeInt(it.time)
            writeDouble(it.within ?: Double.NaN)
        }
    }

    private fun DataInputStream.readNode() = Node(
        num = readInt(),
        shortName = readUTF(),
        longName = readUTF(),
        battery = null,
        snr = readFloat(),
        hopsAway = readInt().takeIf { it >= 0 },
        viaMqtt = readBoolean(),
        lastHeard = readInt(),
        hasKey = readBoolean(),
        isFavourite = readBoolean(),
        fix = if (readBoolean()) Fix(LatLng(readDouble(), readDouble()), readInt(), readDouble().takeUnless(Double::isNaN)) else null,
    )

    private companion object {
        const val FORMAT = 1
        const val MOST = 5000
    }
}
