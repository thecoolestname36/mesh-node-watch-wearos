// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.radio

import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.retry
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okio.ByteString
import okio.ByteString.Companion.encodeUtf8
import org.meshtastic.proto.Data
import org.meshtastic.proto.FromRadio
import org.meshtastic.proto.MeshPacket
import org.meshtastic.proto.PortNum
import org.meshtastic.proto.QueueStatus
import org.meshtastic.proto.Routing
import org.meshtastic.proto.Waypoint
import org.meshtastic.sdk.AdminResult
import org.meshtastic.sdk.ChannelIndex
import org.meshtastic.sdk.ConfigPhase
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
 * The connection to a radio. Only [send] and [requestUserInfo] put something onto the mesh, and only when the user says so.
 *
 * @param messages where the texts of the channels go
 * @param fixChannels what [Mesh.fixChannels] was when the app was last open
 * @param refreshEvery how often to ask where the radio is, at most. The radio tells the app about its own GPS only when it
 *   also tells the mesh, which can be minutes apart. Asking for its node list is answered by the radio itself, and the list
 *   starts with its own latest position. A long list is asked for less often, see [restAfter].
 * @param waypointsApart how long to wait after a waypoint before the radio is given another one. Within ten seconds it drops that, and
 *   firmware before 2.8.3 even says that it took it. The second more is for the way to the radio.
 * @param stallsAfter how long the radio may keep the app waiting for its settings or its nodes while it connects
 */
class Radio(
    private val messages: Messages,
    private val waypoints: Waypoints,
    fixChannels: Map<Int, Int> = emptyMap(),
    ownFix: Fix? = null,
    private val refreshEvery: Duration = 10.seconds,
    private val stallsAfter: Duration = 10.seconds,
    private val waypointsApart: Duration = 11.seconds,
) {
    private val state = MutableStateFlow(Mesh(fixChannels = fixChannels, ownFix = ownFix))
    val mesh: StateFlow<Mesh> = state.asStateFlow()

    /** The open connection, and where its work runs. */
    @Volatile
    private var open: Pair<RadioClient, CoroutineScope>? = null

    /** The last [packet] with a waypoint, and since when the radio has it, as far as known. */
    private class WaypointSent(val packet: Int, val isReceipt: Boolean) {
        val since = TimeSource.Monotonic.markNow()
    }

    @Volatile
    private var lastWaypoint: WaypointSent? = null

    private fun isTooSoonForWaypoint() = lastWaypoint?.let { it.since.elapsedNow() < waypointsApart } == true

    private suspend fun RadioClient.send(chat: Chat, waypoint: Waypoint): MessageHandle =
        send(chat, PortNum.WAYPOINT_APP, Waypoint.ADAPTER.encodeByteString(waypoint)).also {
            lastWaypoint = WaypointSent(it.id.raw, isReceipt = false)
        }

    /** Shows what is [known] from the last time, unless the radio has told its nodes already. */
    fun remember(known: Nodes.Known) = state.update { mesh ->
        if (mesh.nodes.isNotEmpty()) return@update mesh
        // The own place is kept by itself, and more often.
        val nodes = known.nodes.mapValues { (num, node) -> if (num == known.ownNum) node.copy(fix = mesh.ownFix ?: node.fix) else node }
        mesh.copy(ownNum = mesh.ownNum ?: known.ownNum, nodes = nodes, channels = known.channels, isFromBefore = true)
    }

    /**
     * Connects and stays connected until it is cancelled. What was read stays in [mesh].
     *
     * @param transport opens the way to the radio, once for each session. One that is [AutoCloseable] is closed after it.
     */
    suspend fun stayConnected(transport: () -> RadioTransport) {
        while (true) {
            val hasStalled = session(transport())
            if (!hasStalled) delay(RETRY_AFTER)
        }
    }

    /**
     * Sends [text] once, to a whole channel or to one node. What becomes of it shows in [Messages].
     *
     * A direct message is encrypted for its receiver. A radio that does not know the key of that node refuses to send it.
     *
     * @param replyTo the number of the message that it answers, or 0
     * @param isReaction whether it is only an emoji, given to that message
     */
    fun send(chat: Chat, text: String, replyTo: Int = 0, isReaction: Boolean = false) {
        fun add(id: Int, delivery: Delivery) = messages.add(
            Message(id, chat, from = state.value.ownNum ?: 0, text, time = secondsSince1970(), delivery, isRead = true, replyTo, isReaction),
        )
        val (client, scope) = open ?: (null to null)
        if (client == null || scope?.isActive != true) {
            add(Random.nextInt(), Delivery.NotSent)
            return
        }
        // Starts at once and always ends with the text in the chat, also when the connection ends at this very moment.
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            var handle: MessageHandle? = null
            try {
                handle = when (chat) {
                    is Chat.InChannel if isReaction -> client.sendReaction(text, channel = ChannelIndex(chat.index), replyId = replyTo)
                    is Chat.InChannel -> client.sendText(text, channel = ChannelIndex(chat.index), replyId = replyTo)
                    is Chat.With if replyTo != 0 ->
                        client.send(chat, PortNum.TEXT_MESSAGE_APP, text.encodeUtf8(), replyTo, isOnlyEmoji = isReaction)
                    is Chat.With -> client.sendDirectMessageEncrypted(NodeId(chat.node), text)
                }
            } catch (_: MeshtasticException) {
                // Not connected at this moment.
            } finally {
                add(handle?.id?.raw ?: Random.nextInt(), if (handle == null) Delivery.NotSent else Delivery.Sending)
            }
            handle?.let { follow(it) }
        }
    }

    /** Sends [waypoint] once, new or changed, to those who are in [chat]. What becomes of it shows in [Waypoints]. */
    fun sendWaypoint(chat: Chat, waypoint: Waypoint) {
        fun put(packet: Int, delivery: Delivery) =
            waypoints.put(Pin(waypoint, chat, from = state.value.ownNum ?: 0, time = secondsSince1970(), packet, delivery), secondsSince1970())
        val (client, scope) = open ?: (null to null)
        if (client == null || scope?.isActive != true || isTooSoonForWaypoint()) {
            put(Random.nextInt(), Delivery.NotSent)
            return
        }
        scope.launch(start = CoroutineStart.UNDISPATCHED) { // as in send
            var handle: MessageHandle? = null
            try {
                handle = client.send(chat, waypoint)
            } catch (_: MeshtasticException) {
                // Not connected at this moment.
            } finally {
                put(handle?.id?.raw ?: Random.nextInt(), if (handle == null) Delivery.NotSent else Delivery.Sending)
            }
            handle?.let { follow(it) }
        }
    }

    /**
     * Deletes [pin] for everybody who has it, the way the official app does it: as a change, after which it is over. Here it hides at
     * once. Should the radio not send that, it comes back, and [onFailed] is called.
     *
     * The radio's no can take long, because while it tells its nodes it says nothing else. Before it firmware says that it took the
     * packet, as it does when that is true. So that counts only once the connection ends without a no.
     */
    fun deleteWaypoint(pin: Pin, onFailed: () -> Unit) {
        val (client, scope) = open ?: (null to null)
        if (client == null || scope?.isActive != true || isTooSoonForWaypoint()) return onFailed()
        scope.launch(start = CoroutineStart.UNDISPATCHED) { // as in send
            val over = pin.waypoint.newBuilder().also { it.expire = 1 }.build()
            var packet: Int? = null
            var hasLeft: Boolean? = null
            try {
                val handle = client.send(pin.chat, over)
                packet = handle.id.raw
                waypoints.startEnd(pin.key, packet)
                hasLeft = when (val last = handle.state.first { it !is SendState.Queued && it !is SendState.Sent }) {
                    is SendState.Failed if last.reason == SendFailure.MaxRetransmit -> true
                    is SendState.Failed -> if (last.reason in OPEN_END) null else false
                    else -> true
                }
            } catch (_: MeshtasticException) {
                // Not connected at this moment.
            } finally {
                if (packet == null || !waypoints.settleEnd(packet, hasLeft)) onFailed()
            }
        }
    }

    /** How a request for the name and key of a node begins, or fails. When it is answered, or never is, nothing more is told. */
    enum class Asked { Requesting, NotSent, Failed }

    /**
     * Asks [node] for its name and key and tells it ours, the way the official app does it: once, and only when the user says so.
     * An answer comes like any other news of the node. Firmware does not answer everybody: not whom it heard ask in the last
     * hours, not soon after it told the whole mesh, and not on a busy channel.
     */
    fun requestUserInfo(node: Int, tell: (Asked) -> Unit) {
        val (client, scope) = open ?: (null to null)
        val isReady = client?.connection?.value is ConnectionState.Connected && client.ownNode.value?.user != null
        if (client == null || scope?.isActive != true || !isReady) {
            tell(Asked.NotSent)
            return
        }
        tell(Asked.Requesting)
        scope.launch {
            val result = try {
                client.routing.withRpcTimeout(150.seconds).requestNodeInfo(NodeId(node))
            } catch (_: MeshtasticException) { // the connection is gone
                return@launch
            }
            when (result) {
                is AdminResult.Success, AdminResult.Timeout, AdminResult.NodeUnreachable -> Unit
                else -> tell(Asked.Failed)
            }
        }
    }

    /** The radio says that it took a message. The SDK calls one sent as soon as it is on its way to the radio. */
    private fun note(receipt: QueueStatus) {
        // A waypoint may have been on its way for a while. Only the first receipt tells: one more comes with each repeat on the air.
        lastWaypoint?.let { if (it.packet == receipt.mesh_packet_id && !it.isReceipt) lastWaypoint = WaypointSent(it.packet, isReceipt = true) }
        if (receipt.res == TAKEN || receipt.res == TAKEN_WITHOUT_RADIO) setDelivery(receipt.mesh_packet_id, Delivery.Sent)
    }

    private fun setDelivery(packet: Int, delivery: Delivery) {
        messages.setDelivery(packet, delivery)
        waypoints.setDelivery(packet, delivery)
    }

    /**
     * Who confirmed a message, or refused it. The SDK calls it acknowledged as soon as anybody passed it on, also when it is
     * for one node, and then no longer tells that this node could not read it.
     */
    private fun note(report: MeshEvent.RoutingReport) {
        val packet = report.requestId.raw
        val chat = messages.list.value.find { it.id == packet && it.isOwn }?.chat
            ?: waypoints.list.value.find { it.packet == packet && it.isOwn }?.chat ?: return
        val isFromReceiver = chat == Chat.With(report.from.raw)
        when {
            isFromReceiver -> setDelivery(packet, if (report.isAck) Delivery.Delivered else Delivery.Refused)
            report.isAck -> setDelivery(packet, Delivery.Heard)
            // What else our radio could not do comes in follow. But nobody follows a text that was written on the radio itself.
            report.error == Routing.Error.MAX_RETRANSMIT -> setDelivery(packet, Delivery.Unconfirmed)
        }
    }

    /** Waits for the end of a message, as far as the SDK knows it. */
    private suspend fun follow(handle: MessageHandle) {
        handle.state.first { now ->
            when (now) {
                is SendState.Queued, is SendState.Sent -> return@first false
                is SendState.Acked, is SendState.Delivered -> setDelivery(handle.id.raw, Delivery.Heard)
                is SendState.Failed ->
                    setDelivery(handle.id.raw, if (now.reason in OPEN_END) Delivery.Unconfirmed else Delivery.NotSent)
            }
            true
        }
    }

    /** One client of the SDK, which reconnects by itself. Returns when it has given up, with true when that was a stall. */
    private suspend fun session(transport: RadioTransport): Boolean = coroutineScope {
        val client = RadioClient {
            transport(transport)
            storage(InMemoryStorageProvider())
            autoReconnect(initialBackoff = 3.seconds, maxBackoff = 10.seconds, stableAfter = 5.seconds) // a radio needs a moment
            autoSyncTimeOnConnect(false) // the radio keeps its own time
            sendAckTimeout(5.minutes) // as in the official app: the radio itself says much sooner when it has given up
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
            waypoints.settle()
            withContext(NonCancellable) {
                withTimeoutOrNull(10.seconds) {
                    client.disconnect()
                    // It comes back early when it was still connecting. The next session must not meet the end of this one.
                    client.connection.first { it is ConnectionState.Disconnected }
                }
                (transport as? AutoCloseable)?.close()
            }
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
        fun isConnecting() = connection.value is ConnectionState.Configuring
        val lastAnswer = AtomicReference(TimeSource.Monotonic.markNow())
        val hasToldAll = AtomicBoolean()
        // Noted on the SDK's own thread, or each node of each list would wake the app.
        val answers = launch(Dispatchers.Unconfined) {
            fromRadio.collect {
                if (it.isAnswer()) lastAnswer.set(TimeSource.Monotonic.markNow())
                // What the SDK does after that has its own limit. A list that is asked for later says nothing about connecting.
                if (!isConnecting()) hasToldAll.set(false) else if (it.config_complete_id == NODES_ONLY) hasToldAll.set(true)
            }
        }
        while (true) {
            connection.first { isConnecting() } // once connected it cannot stall, so there is nothing to look after
            lastAnswer.set(TimeSource.Monotonic.markNow())
            while (isConnecting() && (hasToldAll.get() || lastAnswer.get().elapsedNow() < stallsAfter)) delay(stallsAfter / 20)
            if (isConnecting()) break
            hasToldAll.set(false)
        }
        answers.cancel()
    }

    private fun CoroutineScope.follow(client: RadioClient) {
        val lists = Channel<Duration>(Channel.CONFLATED) // how long each list of nodes took, once it is complete
        var listSince = TimeSource.Monotonic.markNow()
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
            client.everythingButNodes().collect { message ->
                // Known before the connection is complete, or a text sent at that very moment would have no sender.
                message.my_info?.let { info -> state.update { it.copy(ownNum = info.my_node_num) } }
                message.queueStatus?.let(::note)
                // While connecting, the SDK asks for the nodes as soon as the settings are complete.
                if (message.config_complete_id == NODES_ONLY) lists.trySend(listSince.elapsedNow())
                if (message.config_complete_id != null) listSince = TimeSource.Monotonic.markNow()
                message.packet?.let { packet ->
                    packet.textMessage(state.value.ownNum, secondsSince1970())?.let(messages::add)
                    packet.waypoint(state.value.ownNum, secondsSince1970())?.let { waypoints.receive(it, secondsSince1970()) }
                    state.update { it.heard(packet) }
                }
            }
        }
        launch { client.connection.collect { now -> state.update { it.copy(link = now.toLink()) } } }
        launch {
            for (took in lists) { // the first one comes while connecting
                delay(restAfter(took))
                while (!client.requestNodeDbRefresh()) delay(refreshEvery) // not connected at the moment
                listSince = TimeSource.Monotonic.markNow()
            }
        }
    }

    /**
     * How long to wait after a list that [took] so long. Over Bluetooth the list of a busy mesh takes many seconds, in which
     * the radio passes on no messages, and firmware 2.8 tells the places of the others only after it, from the start each time.
     */
    private fun restAfter(took: Duration): Duration = (took * 3).coerceIn(refreshEvery, maxOf(refreshEvery, 1.minutes))
}

/**
 * Sends what the SDK has no function for. To one node it makes the same packet as `sendDirectMessageEncrypted`: marked as private, a
 * radio that does not know the key of the receiver refuses it, and never sends it for others to read.
 */
private suspend fun RadioClient.send(
    chat: Chat,
    port: PortNum,
    content: ByteString,
    answered: Int = 0,
    isOnlyEmoji: Boolean = false,
): MessageHandle {
    val key = (chat as? Chat.With)?.let { nodeSnapshot()[NodeId(it.node)]?.user?.public_key }
    return send(
        MeshPacket.Builder().also { packet ->
            when (chat) {
                is Chat.InChannel -> {
                    packet.to = NodeId.BROADCAST.raw
                    packet.channel = chat.index
                }

                is Chat.With -> {
                    packet.to = chat.node
                    packet.channel = 0
                    packet.pki_encrypted = true
                    if (key != null) packet.public_key = key
                }
            }
            packet.want_ack = true // with it the radio also sets how far it goes
            packet.decoded = Data.Builder().also { data ->
                data.portnum = port
                data.payload = content
                data.reply_id = answered
                data.emoji = if (isOnlyEmoji) 1 else 0
            }.build()
        }.build(),
    )
}

/**
 * What the radio sends. The SDK drops the oldest when the app is busy and falls behind, so everything is taken on the SDK's own
 * thread and waits here instead. The nodes of a list are left out, or hundreds of them would wake the app one by one, every few
 * seconds: what is new in them comes with the session.
 */
private fun RadioClient.everythingButNodes() =
    fromRadio.filter { it.node_info == null }.flowOn(Dispatchers.Unconfined).buffer(Channel.UNLIMITED)

/** Whether this belongs to what a radio tells an app that connects, and not to its daily traffic. */
private fun FromRadio.isAnswer() = my_info != null || node_info != null || config != null || moduleConfig != null || channel != null ||
    metadata != null || fileInfo != null || deviceuiConfig != null || config_complete_id != null

private fun ConnectionState.toLink() = when (this) {
    is ConnectionState.Connected -> Link.Connected

    is ConnectionState.Connecting -> Link.Connecting

    is ConnectionState.Configuring -> if (phase == ConfigPhase.Stage2) Link.LoadingNodes else Link.LoadingConfig

    is ConnectionState.Reconnecting, is ConnectionState.DeviceSleeping -> Link.Reconnecting

    is ConnectionState.Disconnected, is ConnectionState.Disconnecting, is ConnectionState.Failed -> Link.NotConnected
}

private fun secondsSince1970() = (System.currentTimeMillis() / 1000).toInt()

private val RETRY_AFTER = 10.seconds

/** The number with which the SDK asks for the nodes, and with which the radio ends that answer. */
private const val NODES_ONLY = 69421

/** What a radio says of a message that it took: to send it, or to deal with it without sending. Firmware: `MeshTypes.h`. */
private const val TAKEN = 0
private const val TAKEN_WITHOUT_RADIO = 35

/** With these a message may have gone out all the same. With any other failure the radio refused it. */
private val OPEN_END = setOf(SendFailure.MaxRetransmit, SendFailure.AckTimeout, SendFailure.Timeout, SendFailure.Disconnected)
