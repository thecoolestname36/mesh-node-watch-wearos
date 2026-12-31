// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.radio

import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.CompletableDeferred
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
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.meshtastic.proto.FromRadio
import org.meshtastic.sdk.ChannelIndex
import org.meshtastic.sdk.ConnectionState
import org.meshtastic.sdk.InMemoryStorageProvider
import org.meshtastic.sdk.MeshEvent
import org.meshtastic.sdk.MeshtasticException
import org.meshtastic.sdk.MessageHandle
import org.meshtastic.sdk.NodeId
import org.meshtastic.sdk.RadioClient
import org.meshtastic.sdk.RadioSessionEvent
import org.meshtastic.sdk.RadioSessionOverflowException
import org.meshtastic.sdk.RadioTransport
import org.meshtastic.sdk.SendFailure
import org.meshtastic.sdk.SendState
import org.meshtastic.sdk.sendDirectMessageEncrypted

/**
 * The connection to a radio. Only [send] puts something onto the mesh, and it is called only when the user says so.
 *
 * @param messages where the texts of the channels go
 * @param fixChannels what [Mesh.fixChannels] was when the app was last open
 * @param refreshEvery how often to ask where the radio is. The radio tells the app about its own GPS only when it also
 *   tells the mesh, which can be minutes apart. Asking for its node list is answered by the radio itself, and the list
 *   starts with its own latest position.
 * @param stallsAfter how long the radio may keep the app waiting for its settings or its nodes while it connects
 */
class Radio(
    private val messages: Messages,
    fixChannels: Map<Int, Int> = emptyMap(),
    private val refreshEvery: Duration = 10.seconds,
    private val stallsAfter: Duration = 10.seconds,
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
            val hasStalled = session(transport())
            if (!hasStalled) delay(RETRY_AFTER)
        }
    }

    /** For another radio: what this one told is not true for that. */
    fun forget() {
        state.value = Mesh()
        messages.forget()
    }

    /**
     * Sends [text] once, to a whole channel or to one node. What becomes of it shows in [Messages].
     *
     * A direct message is encrypted for its receiver. A radio that does not know the key of that node refuses to send it.
     */
    fun send(chat: Chat, text: String) {
        fun add(id: Int, delivery: Delivery) = messages.add(
            Message(id, chat, from = state.value.ownNum ?: 0, text, time = secondsSince1970(), delivery, isRead = true),
        )
        val (client, scope) = open ?: (null to null)
        if (client == null || scope?.isActive != true) {
            add(Random.nextInt(), Delivery.NotSent)
            return
        }
        scope.launch {
            val handle = try {
                when (chat) {
                    is Chat.InChannel -> client.sendText(text, channel = ChannelIndex(chat.index))
                    is Chat.With -> client.sendDirectMessageEncrypted(NodeId(chat.node), text)
                }
            } catch (_: MeshtasticException) { // not connected at this moment
                null
            }
            add(handle?.id?.raw ?: Random.nextInt(), if (handle == null) Delivery.NotSent else Delivery.Sending)
            if (handle != null) follow(handle)
        }
    }

    /** Who confirmed a message. The SDK calls it acknowledged as soon as anybody passed it on, also when it is for one node. */
    private fun note(report: MeshEvent.RoutingReport) {
        if (!report.isAck) return
        val message = messages.list.value.find { it.id == report.requestId.raw && it.isOwn } ?: return
        val isFromReceiver = message.chat == Chat.With(report.from.raw)
        messages.setDelivery(message.id, if (isFromReceiver) Delivery.Delivered else Delivery.Heard)
    }

    private suspend fun follow(handle: MessageHandle) {
        var hasLeft = false
        handle.state.collect { now ->
            // The radio gives up only after it has sent a message several times. When that is quick, Sent may have been skipped.
            hasLeft = hasLeft || now is SendState.Sent || now is SendState.Failed && now.reason == SendFailure.MaxRetransmit
            messages.setDelivery(
                handle.id.raw,
                when (now) {
                    is SendState.Queued -> Delivery.Sending
                    is SendState.Sent -> Delivery.Sent
                    is SendState.Acked, is SendState.Delivered -> Delivery.Heard
                    is SendState.Failed -> if (hasLeft && now.reason in OPEN_END) Delivery.Unconfirmed else Delivery.NotSent
                },
            )
        }
    }

    /** One client of the SDK, which reconnects by itself. Returns when it has given up, with true when that was a stall. */
    private suspend fun session(transport: RadioTransport): Boolean = coroutineScope {
        val client = RadioClient {
            transport(transport)
            storage(InMemoryStorageProvider())
            autoReconnect(initialBackoff = 3.seconds, maxBackoff = 10.seconds, stableAfter = 5.seconds) // a radio needs a moment
            autoSyncTimeOnConnect(false) // the radio keeps its own time
            sessionReceive()
        }
        val hasStalled = CompletableDeferred<Boolean>()
        try {
            follow(client)
            open = client to this
            launch {
                client.awaitStall()
                hasStalled.complete(true)
            }
            launch {
                try {
                    client.connect()
                    client.connection.first { it is ConnectionState.Failed || it is ConnectionState.Disconnected }
                } catch (_: MeshtasticException) {
                    // Given up; the caller tries again.
                } finally {
                    hasStalled.complete(false) // whichever way it ended: the SDK does not always say so with an error
                }
            }
            hasStalled.await()
        } finally {
            open = null
            coroutineContext.job.cancelChildren()
            messages.settle()
            withContext(NonCancellable) { withTimeoutOrNull(10.seconds) { client.disconnect() } }
            state.update { it.copy(link = Link.NotConnected) }
        }
    }

    /**
     * Returns when the radio leaves the app waiting while it connects.
     *
     * It happens that a radio hands over its settings and then never answers the question for its nodes, while it goes on
     * passing messages. The SDK takes those for progress and waits for up to ten minutes.
     */
    private suspend fun RadioClient.awaitStall() = coroutineScope {
        var lastAnswer = TimeSource.Monotonic.markNow()
        var hasToldAll = false
        val answers = launch {
            fromRadio.collect {
                if (it.isAnswer()) lastAnswer = TimeSource.Monotonic.markNow()
                if (it.config_complete_id == NODES_ONLY) hasToldAll = true // what the SDK does after that has its own limit
            }
        }
        while (hasToldAll || lastAnswer.elapsedNow() < stallsAfter) {
            if (connection.value !is ConnectionState.Configuring) {
                lastAnswer = TimeSource.Monotonic.markNow()
                hasToldAll = false
            }
            delay(stallsAfter / 20)
        }
        answers.cancel()
    }

    private fun CoroutineScope.follow(client: RadioClient) {
        launch {
            client.sessionEvents
                .retry { it is RadioSessionOverflowException } // the SDK starts a new session, with a full list
                .collect { event ->
                    state.update { it.after(event) }
                    ((event as? RadioSessionEvent.Event)?.event as? MeshEvent.RoutingReport)?.let(::note)
                }
        }
        launch {
            // Packets are taken from what comes in, not from the session. A radio hands over what waited for an app only
            // once, and the SDK holds that back until the connection is complete: with a stall it would be lost.
            var ownNum = state.value.ownNum
            client.fromRadio.collect { message ->
                message.my_info?.let { ownNum = it.my_node_num }
                message.packet?.let { packet ->
                    packet.textMessage(ownNum, secondsSince1970())?.let(messages::add)
                    state.update { it.heard(packet) }
                }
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

/** Whether this belongs to what a radio tells an app that connects, and not to its daily traffic. */
private fun FromRadio.isAnswer() = my_info != null || node_info != null || config != null || moduleConfig != null || channel != null ||
    metadata != null || fileInfo != null || deviceuiConfig != null || config_complete_id != null

private fun ConnectionState.toLink() = when (this) {
    is ConnectionState.Connected -> Link.Connected

    is ConnectionState.Connecting, is ConnectionState.Configuring, is ConnectionState.Reconnecting,
    is ConnectionState.DeviceSleeping,
    -> Link.Connecting

    is ConnectionState.Disconnected, is ConnectionState.Disconnecting, is ConnectionState.Failed -> Link.NotConnected
}

private fun secondsSince1970() = (System.currentTimeMillis() / 1000).toInt()

private val RETRY_AFTER = 10.seconds

/** The number with which the SDK asks for the nodes, and with which the radio ends that answer. */
private const val NODES_ONLY = 69421

/** With these a message may have gone out all the same. With any other failure the radio refused it. */
private val OPEN_END = setOf(SendFailure.MaxRetransmit, SendFailure.AckTimeout, SendFailure.Timeout, SendFailure.Disconnected)
