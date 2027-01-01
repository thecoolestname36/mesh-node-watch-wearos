// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.radio

import org.meshtastic.sdk.LatLng
import java.io.File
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

    /** Nodes so many metres east of the own one, which has number 5. */
    private fun stacks(vararg east: Pair<Int, Double>, favourite: Int? = null): List<Pair<Int, List<Int>>> {
        val nodes = (listOf(5 to 0.0) + east).map { (num, metres) ->
            node(num, 45.0).copy(fix = Fix(LatLng(45.0, -30.0 + metres / 78_715), 1), isFavourite = num == favourite)
        }
        val mesh = Mesh(ownNum = 5, nodes = nodes.associateBy { it.num })
        return mesh.stacks(mesh.onMap(emptySet(), MaxAge.Any, now = 1)).map { it.top.num to it.members.map(Node::num).sorted() }
    }

    @Test
    fun `nodes within five metres share a dot, and further apart each has its own`() {
        assertEquals(listOf(5 to listOf(2, 5)), stacks(2 to 4.9))
        assertEquals(listOf(5 to listOf(5), 2 to listOf(2)), stacks(2 to 5.2))
        val row = stacks(1 to 10.0, 2 to 14.0, 3 to 18.0)
        assertEquals(listOf(5 to listOf(5), 1 to listOf(1, 2), 3 to listOf(3)), row, "measured from the first")
    }

    @Test
    fun `on top is the own node, then a favourite, then the lowest number, as in the official app`() {
        assertEquals(listOf(5 to listOf(1, 5, 7)), stacks(1 to 1.0, 7 to 1.0, favourite = 7))
        assertEquals(listOf(5 to listOf(5), 7 to listOf(1, 2, 7)), stacks(1 to 20.0, 2 to 20.0, 7 to 20.0, favourite = 7))
        assertEquals(listOf(5 to listOf(5), 1 to listOf(1, 2)), stacks(2 to 20.0, 1 to 20.0))
    }

    @Test
    fun `without an own place the others still stack, and nodes without a place are left out`() {
        val nodes = listOf(node(5, null), node(1, 45.0), node(2, 45.0), node(3, null))
        val stacks = Mesh(ownNum = 5, nodes = nodes.associateBy { it.num }).stacks(nodes.drop(1))
        assertEquals(listOf(listOf(1, 2)), stacks.map { it.members.map(Node::num) })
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

    @Test
    fun `a channel that is switched off stays so for the nodes of the last time`() {
        fun node(num: Int) = Node(num, "N$num", "Node $num", null, 0f, null, false, 0, Fix(LatLng(45.0, -30.0), 900))
        val channels = listOf(0, 1).map { MeshChannel(it, "Channel $it", true, LocationSharing.Precise) }
        val radio = Radio(Messages(File("does/not/exist")), Waypoints(File("does/not/exist")), fixChannels = mapOf(8 to 0, 9 to 1))
        radio.remember(Nodes.Known(ownNum = 7, listOf(7, 8, 9).associateWith(::node), channels))
        assertEquals(listOf(8), radio.mesh.value.shown(hidden = setOf(1)).map { it.num })
        assertEquals(listOf(8, 9), radio.mesh.value.shown(hidden = emptySet()).map { it.num })
    }

    @Test
    fun `after the user disconnected only the own node shows, at its last place`() {
        val here = Fix(LatLng(45.0, -30.0), 900)
        val own = Node(7, "ME", "Me", null, 0f, null, false, 1000, here)
        val mesh = Mesh(ownNum = 7, nodes = mapOf(7 to own, 9 to own.copy(num = 9)), ownFix = here)
        assertEquals(mesh, mesh.shownWhen(isDisconnected = false))
        val shown = mesh.shownWhen(isDisconnected = true)
        assertEquals(setOf(7), shown.nodes.keys)
        assertEquals(here, shown.own?.fix)
    }
}
