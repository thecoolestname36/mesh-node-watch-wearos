// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.radio

import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.meshtastic.sdk.TransportIdentity
import org.meshtastic.sdk.testing.FakeRadioTransport
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds

/** Takes half a minute, so it is by itself: test classes run side by side. */
class PatienceTest {
    @Test
    fun `the radio may try for more than half a minute before a text counts as not confirmed`() = runBlocking {
        withTimeout(60.seconds) {
            val fake = FakeRadioTransport(TransportIdentity("fake:test"), autoHandshake = true, nodeNum = 7, autoQueueStatus = true)
            val messages = Messages(File("does/not/exist"))
            val radio = Radio(messages, Waypoints(File("does/not/exist")))
            val connection = launch { radio.stayConnected { fake } }
            radio.mesh.first { it.link == Link.Connected }
            radio.send(Chat.With(9), "Just for you")
            messages.list.first { it.singleOrNull()?.delivery == Delivery.Sent }
            delay(32.seconds) // the SDK by itself gives up after 30
            assertEquals(Delivery.Sent, messages.list.value.single().delivery)
            connection.cancelAndJoin()
        }
    }
}
