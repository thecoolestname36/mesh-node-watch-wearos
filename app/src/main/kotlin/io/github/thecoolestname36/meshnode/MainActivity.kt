// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode

import android.os.Bundle
import android.view.Window
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import io.github.thecoolestname36.meshnode.map.SavedMaps
import io.github.thecoolestname36.meshnode.map.WorldPoint
import io.github.thecoolestname36.meshnode.map.readFieldMap
import io.github.thecoolestname36.meshnode.radio.Bluetooth
import io.github.thecoolestname36.meshnode.radio.Kept
import io.github.thecoolestname36.meshnode.radio.Messages
import io.github.thecoolestname36.meshnode.radio.Nodes
import io.github.thecoolestname36.meshnode.radio.Radio
import io.github.thecoolestname36.meshnode.radio.Waypoints
import io.github.thecoolestname36.meshnode.settings.ChosenRadio
import io.github.thecoolestname36.meshnode.settings.Settings
import io.github.thecoolestname36.meshnode.time.Clocks
import io.github.thecoolestname36.meshnode.ui.MapState
import io.github.thecoolestname36.meshnode.ui.MeshNodeApp
import io.github.thecoolestname36.meshnode.ui.Talk
import java.io.File
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNot
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import org.meshtastic.sdk.RadioTransport

open class MainActivity : ComponentActivity() {
    private val settings by lazy { Settings(getSharedPreferences(localClassName, MODE_PRIVATE)) }

    /** Null in a build for the simulator, which reaches the radio another way. */
    protected open val bluetooth: Bluetooth? by lazy { Bluetooth(this) }

    /** The radio that is named outside the app, where none can be chosen in it. */
    protected open val namedRadio: ChosenRadio? = null

    /** Opens the way to the radio at [address]. */
    protected open fun transport(address: String): RadioTransport = bluetooth!!.transport(address)

    override fun onCreate(savedInstanceState: Bundle?) {
        requestWindowFeature(Window.FEATURE_NO_TITLE) // a watch shows none, but a phone does
        super.onCreate(savedInstanceState)
        val map = MutableStateFlow<MapState>(MapState.Loading)
        lifecycleScope.launch(Dispatchers.IO) { map.value = readMap() } // now, or it would wait until the first screen is drawn
        namedRadio?.let { if (it.address != settings.radio.value?.address) settings.choose(it) }
        val current = MutableStateFlow(talkWith(settings.radio.value?.address))
        val isWriting = MutableStateFlow(false)
        lifecycleScope.launch {
            // Connected only while the app can be seen, or while the input of the watch covers it, and the user did not disconnect.
            val isInUse = lifecycle.currentStateFlow
                .combine(isWriting) { state, writing -> writing || state.isAtLeast(Lifecycle.State.STARTED) }
            combine(isInUse, settings.isDisconnected, current) { inUse, isDisconnected, talk -> talk.takeIf { inUse && !isDisconnected } }
                .distinctUntilChanged()
                .collectLatest { talk -> talk?.address?.let { talk.radio.stayConnected { transport(it) } } }
        }
        lifecycleScope.launch {
            // Whoever walks away while writing does not come back to say so.
            isWriting.collectLatest { writing ->
                if (writing) {
                    delay(3.minutes)
                    isWriting.value = false
                }
            }
        }
        lifecycleScope.launch {
            current.collectLatest { talk ->
                launch(Dispatchers.IO) { talk.messages.keep() }
                launch(Dispatchers.IO) { talk.waypoints.keep() }
                launch(Dispatchers.IO) {
                    talk.nodes.read()?.let(talk.radio::remember) // here, because hundreds of them would hold up the first picture
                    talk.nodes.keep(talk.radio.mesh)
                }
                launch {
                    val isKnown = talk.radio.mesh.value.ownFix != null
                    talk.radio.mesh.mapNotNull { it.ownFix }.distinctUntilChanged().drop(if (isKnown) 1 else 0).conflate()
                        .collect {
                            settings.keepOwnFix(talk.address, it)
                            delay(30.seconds) // it is told again every few seconds, which is no reason to write a file each time
                        }
                }
                launch {
                    // Not the name of the last time: the radio may have a new one since.
                    talk.radio.mesh.filterNot { it.isFromBefore }.mapNotNull { it.own?.longName?.ifBlank { null } }.distinctUntilChanged()
                        .collect { name -> talk.address?.let { settings.rename(it, name) } }
                }
                talk.radio.mesh.map { it.fixChannels }.distinctUntilChanged().drop(1).collect { settings.keepFixChannels(talk.address, it) }
            }
        }
        val choose = { chosen: ChosenRadio ->
            settings.choose(chosen)
            if (chosen.address != current.value.address) current.value = talkWith(chosen.address)
        }
        val remove = { address: String ->
            settings.remove(address)
            val before = current.value
            if (address == before.address) {
                current.value = talkWith(null)
                before.messages.delete() // what is being written at this moment too
                before.waypoints.delete()
                before.nodes.delete()
            } else {
                Kept(messagesOf(address)).delete()
                Kept(waypointsOf(address)).delete()
                Kept(nodesOf(address)).delete()
            }
        }
        val clocks = Clocks(getSharedPreferences("clocks", MODE_PRIVATE))
        val maps = SavedMaps(File(filesDir, "maps"))
        val saveMap = { place: WorldPoint -> lifecycleScope.launch { maps.save(place) }; Unit }
        val deleteMaps = { lifecycleScope.launch { maps.deleteAll() }; Unit }
        setContent { MeshNodeApp(map, maps, saveMap, deleteMaps, current, { isWriting.value = it }, settings, clocks, bluetooth, choose, remove) }
    }

    /** Each radio has its own messages, as in the official app: another one does not know who or what the chats of this one are. */
    private fun talkWith(address: String?): Talk {
        val file = messagesOf(address)
        if (address != null && !file.exists()) File(filesDir, "messages").renameTo(file) // from when there was one file for all
        val messages = Messages(file)
        val waypoints = Waypoints(waypointsOf(address))
        return Talk(address, Radio(messages, waypoints, settings.fixChannels(address), settings.ownFix(address)), messages, waypoints, Nodes(nodesOf(address)))
    }

    private fun messagesOf(address: String?) = File(filesDir, if (address == null) "messages" else "messages $address")

    private fun waypointsOf(address: String?) = File(filesDir, if (address == null) "waypoints" else "waypoints $address")

    private fun nodesOf(address: String?) = File(filesDir, if (address == null) "nodes" else "nodes $address")

    private fun readMap(): MapState =
        readFieldMap { assets.open("map.kmz") }?.let(MapState::Ready) ?: MapState.Unreadable
}
