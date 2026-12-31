// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.radio

import org.meshtastic.sdk.LatLng
import kotlin.test.Test
import kotlin.test.assertEquals

class ShownTest {
    private val mesh = Mesh(
        ownNum = 1,
        nodes = listOf(node(1, 45.0), node(2, 45.002), node(3, 45.001), node(4, null, heard = 10), node(5, null, heard = 20))
            .associateBy { it.num },
        channels = listOf(0, 1, 2).map { MeshChannel(it, "c$it", hasPrivateKey = true, LocationSharing.Off) },
        fixChannels = mapOf(2 to 1, 3 to 2),
    )

    private fun shown(vararg hidden: Int) = mesh.shown(hidden.toSet()).map { it.num }

    @Test
    fun `with every channel on, all other nodes show, also those whose channel is not known`() =
        assertEquals(listOf(2, 3, 4, 5), shown())

    @Test
    fun `a channel that is off hides its nodes and those whose channel is not known`() {
        assertEquals(listOf(3), shown(1))
        assertEquals(listOf(2, 3), shown(0))
        assertEquals(emptyList(), shown(0, 1, 2))
    }

    @Test
    fun `a switch of a channel that the radio no longer has does nothing`() = assertEquals(listOf(2, 3, 4, 5), shown(7))

    @Test
    fun `the map leaves out old positions, those of unknown age unless any age will do, and nodes without one`() {
        val now = 1_000_000
        fun at(time: Int, heard: Int = now) = node(0, 45.0, heard).copy(fix = Fix(LatLng(45.0, -30.0), time))
        val nodes = listOf(at(now - 3600), at(now - 3601), at(now - 200_000), at(0, heard = now - 60), at(0, heard = 0), node(0, null, now))
        val mesh = Mesh(nodes = nodes.mapIndexed { num, node -> num to node.copy(num = num) }.toMap())
        fun onMap(maxAge: MaxAge) = mesh.onMap(emptySet(), maxAge, now).map { it.num }

        assertEquals(listOf(0), onMap(MaxAge.Hour))
        assertEquals(listOf(0, 1), onMap(MaxAge.TwoDays))
        assertEquals(listOf(0, 1, 2, 3, 4), onMap(MaxAge.Any))
    }

    @Test
    fun `the nearest comes first, and nodes without a place come last`() =
        assertEquals(listOf(3, 2, 5, 4), mesh.nearestFirst(mesh.shown(emptySet())).map { it.num })

    @Test
    fun `distance and direction are from the own node`() {
        assertEquals(222.4, mesh.distanceTo(mesh.nodes.getValue(2))!!, 0.1)
        assertEquals(0.0, mesh.bearingTo(mesh.nodes.getValue(2))!!, 1e-9)
        assertEquals(null, mesh.distanceTo(mesh.nodes.getValue(4)))
    }

    private fun node(num: Int, latitude: Double?, heard: Int = 0) =
        Node(num, "n$num", "node $num", null, 0f, null, false, heard, latitude?.let { Fix(LatLng(it, -30.0), 1) })
}
