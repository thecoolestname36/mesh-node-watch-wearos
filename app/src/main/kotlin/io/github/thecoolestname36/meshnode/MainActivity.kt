// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import io.github.thecoolestname36.meshnode.map.SavedMaps
import io.github.thecoolestname36.meshnode.map.WorldPoint
import io.github.thecoolestname36.meshnode.map.readFieldMap
import io.github.thecoolestname36.meshnode.radio.Bluetooth
import io.github.thecoolestname36.meshnode.radio.Messages
import io.github.thecoolestname36.meshnode.radio.Radio
import io.github.thecoolestname36.meshnode.settings.ChosenRadio
import io.github.thecoolestname36.meshnode.settings.Settings
import io.github.thecoolestname36.meshnode.ui.MapState
import io.github.thecoolestname36.meshnode.ui.MeshNodeApp
import java.io.File
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.meshtastic.sdk.RadioTransport

open class MainActivity : ComponentActivity() {
    /** Ends the names of the files in which the app keeps things, where one for all radios would mix them up. */
    protected open val belongsTo = ""

    private val settings by lazy { Settings(getSharedPreferences(localClassName + belongsTo, MODE_PRIVATE)) }

    /** Null in a build for the simulator, which reaches the radio another way. */
    protected open val bluetooth: Bluetooth? by lazy { Bluetooth(this) }

    /** Opens the way to the radio, or null while none is chosen. */
    protected open val transports: Flow<(() -> RadioTransport)?>
        get() = settings.radio.map { chosen -> chosen?.let { { bluetooth!!.transport(it.address) } } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val map = MutableStateFlow<MapState>(MapState.Loading)
        lifecycleScope.launch(Dispatchers.IO) { map.value = readMap() } // now, or it would wait until the first screen is drawn
        val messages = Messages(File(filesDir, "messages$belongsTo"))
        lifecycleScope.launch(Dispatchers.IO) { messages.keep() }
        val radio = Radio(messages, settings.fixChannels)
        val isWriting = MutableStateFlow(false)
        lifecycleScope.launch {
            // Connected only while the app can be seen, or while the input of the watch covers it.
            val isInUse = lifecycle.currentStateFlow
                .combine(isWriting) { state, writing -> writing || state.isAtLeast(Lifecycle.State.STARTED) }
            isInUse.distinctUntilChanged().combine(transports) { inUse, transport -> transport.takeIf { inUse } }
                .collectLatest { transport -> if (transport != null) radio.stayConnected(transport) }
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
            radio.mesh.map { it.fixChannels }.distinctUntilChanged().drop(1).collect { settings.fixChannels = it }
        }
        val choose = { chosen: ChosenRadio ->
            if (chosen.address != settings.radio.value?.address) radio.forget()
            settings.choose(chosen)
        }
        val maps = SavedMaps(File(filesDir, "maps"))
        val saveMap = { place: WorldPoint -> lifecycleScope.launch { maps.save(place) }; Unit }
        setContent { MeshNodeApp(map, maps, saveMap, radio, messages, { isWriting.value = it }, settings, bluetooth, choose) }
    }

    private fun readMap(): MapState =
        readFieldMap(assets.open("map.kmz").use { it.readBytes() })?.let(MapState::Ready) ?: MapState.Unreadable
}
