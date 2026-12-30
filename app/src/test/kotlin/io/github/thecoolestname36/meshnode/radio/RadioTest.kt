// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.radio

import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.meshtastic.proto.PortNum
import org.meshtastic.proto.ToRadio
import org.meshtastic.sdk.TransportIdentity
import org.meshtastic.sdk.testing.FakeRadioTransport
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class RadioTest {
    private val fake = FakeRadioTransport(TransportIdentity("fake:test"), autoHandshake = true, nodeNum = 7)
    private val radio = Radio(refreshEvery = 100.milliseconds)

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
    fun `nothing is sent onto the mesh`() = runBlocking {
        withTimeout(20.seconds) {
            val connection = launch { radio.stayConnected { fake } }
            radio.mesh.first { it.link == Link.Connected }
            while (nodeListRequests() < 3) delay(20)
            connection.cancelAndJoin()

            // The SDK asks the radio itself for its name; that stays between the app and the radio.
            fake.outboundPackets().forEach { packet ->
                assertEquals(7, packet.to, "a packet for another node")
                assertEquals(PortNum.ADMIN_APP, packet.decoded?.portnum)
            }
            // A heartbeat with nonce 1 makes the radio tell the mesh its name.
            assertTrue(sent().none { it.heartbeat?.nonce == 1 })
        }
    }

    private fun sent() = fake.outboundFrames().map { ToRadio.ADAPTER.decode(it.bytes.substring(FRAME_HEADER)) }

    private fun nodeListRequests() = sent().count { it.want_config_id == NODES_ONLY }

    private companion object {
        const val FRAME_HEADER = 4
        const val NODES_ONLY = 69421
    }
}
