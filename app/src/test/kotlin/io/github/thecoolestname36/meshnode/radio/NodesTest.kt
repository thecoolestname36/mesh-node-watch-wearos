// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.radio

import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.meshtastic.sdk.LatLng

class NodesTest {
    private val folder = Files.createTempDirectory("nodes").toFile()
    private val file = File(folder, "nodes")
    private val own = Node(7, "ME", "Me", null, 0f, null, false, 1000, Fix(LatLng(45.0, -30.0), 900))
    private val fox = Node(9, "\uD83E\uDD8A", "Fox", null, -3.5f, 2, true, 2000, Fix(LatLng(45.1, -30.1), 1900, within = 729.5), hasKey = true, isFavourite = true)
    private val nowhere = Node(-5, "KIT", "Kit", null, 1f, 0, false, 0, fix = null)
    private val mesh = Mesh(
        Link.Connected, ownNum = 7, nodes = listOf(own, fox, nowhere).associateBy { it.num },
        channels = listOf(MeshChannel(0, "LongFast", false, LocationSharing.Off), MeshChannel(2, "Hike", true, LocationSharing.Approximate)),
    )

    @AfterTest
    fun clean() {
        folder.deleteRecursively()
    }

    private fun keep(vararg steps: Mesh) = runBlocking {
        val now = MutableStateFlow(Mesh())
        val keeping = launch(Dispatchers.IO) { Nodes(file).keep(now, soon = 50.milliseconds) }
        steps.forEach {
            now.value = it
            delay(300)
        }
        keeping.cancelAndJoin()
    }

    @Test
    fun `the nodes and channels are there again after a new start, all but the batteries`() {
        keep(mesh)
        val known = Nodes(file).read()
        assertEquals(7, known?.ownNum)
        assertEquals(mesh.nodes, known?.nodes)
        assertEquals(mesh.channels, known?.channels)
    }

    @Test
    fun `closing the app while it is connected writes them`() = runBlocking {
        val keeping = launch(Dispatchers.IO) { Nodes(file).keep(MutableStateFlow(mesh)) } // closed before they are written for the first time
        delay(200)
        assertFalse(file.exists())
        keeping.cancelAndJoin()
        assertEquals(mesh.nodes, Nodes(file).read()?.nodes)
    }

    @Test
    fun `what came from the file is not written back`() {
        keep(mesh.copy(isFromBefore = true), mesh.copy(link = Link.NotConnected, isFromBefore = true))
        assertFalse(file.exists())
    }

    @Test
    fun `what changed while it was connected is written when the connection ends`() {
        val moved = fox.copy(fix = Fix(LatLng(45.2, -30.2), 2500))
        keep(mesh, mesh.copy(link = Link.NotConnected, nodes = mesh.nodes + (9 to moved)))
        assertEquals(moved, Nodes(file).read()?.nodes?.get(9))
    }

    @Test
    fun `a start without a connection does not lose them`() {
        keep(mesh)
        keep(Mesh(Link.Connecting), Mesh(Link.NotConnected))
        assertEquals(mesh.nodes, Nodes(file).read()?.nodes)
    }

    @Test
    fun `a damaged file is none, and one that was deleted stays away`() {
        file.writeBytes(byteArrayOf(0, 0, 0, 1, 0, 0, 0, 7, 127, 0, 0, 0))
        assertNull(Nodes(file).read())
        file.writeBytes(byteArrayOf(0, 0, 0, 1, 0, 0, 0, 7, 0, 0, 0, 3, 1))
        assertNull(Nodes(file).read())
        runBlocking {
            val nodes = Nodes(file)
            nodes.delete()
            val keeping = launch(Dispatchers.IO) { nodes.keep(MutableStateFlow(mesh), soon = 10.milliseconds) }
            delay(200)
            keeping.cancelAndJoin()
        }
        assertFalse(file.exists())
    }
}
