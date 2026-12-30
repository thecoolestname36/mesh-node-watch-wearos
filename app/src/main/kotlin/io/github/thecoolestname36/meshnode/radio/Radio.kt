// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.radio

import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.retry
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.meshtastic.sdk.ChannelIndex
import org.meshtastic.sdk.ConnectionState
import org.meshtastic.sdk.InMemoryStorageProvider
import org.meshtastic.sdk.MeshtasticException
import org.meshtastic.sdk.MessageHandle
import org.meshtastic.sdk.RadioClient
import org.meshtastic.sdk.RadioSessionOverflowException
import org.meshtastic.sdk.RadioTransport
import org.meshtastic.sdk.SendFailure
import org.meshtastic.sdk.SendState

/**
 * The connection to a radio. Only [send] puts something onto the mesh, and it is called only when the user says so.
 *
 * @param messages where the texts of the channels go
 * @param fixChannels what [Mesh.fixChannels] was when the app was last open
 * @param refreshEvery how often to ask where the radio is. The radio tells the app about its own GPS only when it also
 *   tells the mesh, which can be minutes apart. Asking for its node list is answered by the radio itself, and the list
 *   starts with its own latest position.
 */
class Radio(
    private val messages: Messages,
    fixChannels: Map<Int, Int> = emptyMap(),
    private val refreshEvery: Duration = 10.seconds,
) {
    private val state = MutableStateFlow(Mesh(fixChannels = fixChannels))
    val mesh: StateFlow<Mesh> = state.asStateFlow()

    /** The open connection, and where its work runs. */
    @Volatile
    private var open: Pair<RadioClient, CoroutineScope>? = null

    /**
     * Connects and stays connected until it is cancelled. What was read stays in [mesh].
     *
     * @param transport opens the way to the radio, once for each session
     */
    suspend fun stayConnected(transport: () -> RadioTransport) {
        while (true) {
            session(transport())
            delay(RETRY_AFTER)
        }
    }

    /** For another radio: what this one told is not true for that. */
    fun forget() {
        state.value = Mesh()
        messages.forget()
    }

    /** Sends [text] to everybody in the channel with this index, once. What becomes of it shows in [Messages]. */
    fun send(channel: Int, text: String) {
        val (client, scope) = open ?: (null to null)
        val handle = client?.let { runCatching { it.sendText(text, channel = ChannelIndex(channel)) }.getOrNull() }
        val id = handle?.id?.raw ?: Random.nextInt()
        val now = (System.currentTimeMillis() / 1000).toInt()
        val delivery = if (handle == null) Delivery.NotSent else Delivery.Sending
        messages.add(Message(id, channel, state.value.ownNum ?: 0, text, now, delivery, isRead = true))
        if (handle != null) scope?.launch { follow(handle) }
    }

    private suspend fun follow(handle: MessageHandle) {
        var hasLeft = false
        handle.state.collect { now ->
            hasLeft = hasLeft || now is SendState.Sent
            messages.setDelivery(
                handle.id.raw,
                when (now) {
                    is SendState.Queued -> Delivery.Sending
                    is SendState.Sent -> Delivery.Sent
                    is SendState.Acked, is SendState.Delivered -> Delivery.Heard
                    is SendState.Failed -> if (hasLeft && now.reason !in REFUSED) Delivery.Unconfirmed else Delivery.NotSent
                },
            )
        }
    }

    /** One client of the SDK, which reconnects by itself. Returns when it has given up. */
    private suspend fun session(transport: RadioTransport) = coroutineScope {
        val client = RadioClient {
            transport(transport)
            storage(InMemoryStorageProvider())
            autoReconnect(initialBackoff = 3.seconds, maxBackoff = 10.seconds, stableAfter = 5.seconds) // a radio needs a moment
            autoSyncTimeOnConnect(false) // the radio keeps its own time
            sessionReceive()
        }
        try {
            follow(client)
            open = client to this
            client.connect()
            client.connection.first { it is ConnectionState.Failed || it is ConnectionState.Disconnected }
        } catch (_: MeshtasticException) {
            // Given up; the caller tries again.
        } finally {
            open = null
            coroutineContext.job.cancelChildren()
            messages.settle()
            withContext(NonCancellable) { withTimeoutOrNull(10.seconds) { client.disconnect() } }
            state.update { it.copy(link = Link.NotConnected) }
        }
    }

    private fun CoroutineScope.follow(client: RadioClient) {
        launch {
            client.sessionEvents
                .retry { it is RadioSessionOverflowException } // the SDK starts a new session, with a full list
                .collect { event ->
                    state.update { it.after(event) }
                    event.channelMessage(state.value.ownNum, (System.currentTimeMillis() / 1000).toInt())?.let(messages::add)
                }
        }
        launch { client.connection.collect { now -> state.update { it.copy(link = now.toLink()) } } }
        launch {
            while (true) {
                delay(refreshEvery)
                client.requestNodeDbRefresh()
            }
        }
    }
}

private fun ConnectionState.toLink() = when (this) {
    is ConnectionState.Connected -> Link.Connected

    is ConnectionState.Connecting, is ConnectionState.Configuring, is ConnectionState.Reconnecting,
    is ConnectionState.DeviceSleeping,
    -> Link.Connecting

    is ConnectionState.Disconnected, is ConnectionState.Disconnecting, is ConnectionState.Failed -> Link.NotConnected
}

private val RETRY_AFTER = 10.seconds

/** The radio said that it did not transmit the packet at all. */
private val REFUSED = setOf(SendFailure.RateLimited, SendFailure.DutyCycleLimit)
