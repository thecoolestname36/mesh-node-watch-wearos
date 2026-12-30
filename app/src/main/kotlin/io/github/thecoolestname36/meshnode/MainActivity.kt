// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.github.thecoolestname36.meshnode.map.SavedMaps
import io.github.thecoolestname36.meshnode.map.WorldPoint
import io.github.thecoolestname36.meshnode.map.readFieldMap
import io.github.thecoolestname36.meshnode.radio.Bluetooth
import io.github.thecoolestname36.meshnode.radio.Radio
import io.github.thecoolestname36.meshnode.settings.ChosenRadio
import io.github.thecoolestname36.meshnode.settings.Settings
import io.github.thecoolestname36.meshnode.ui.MapState
import io.github.thecoolestname36.meshnode.ui.MeshNodeApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.meshtastic.sdk.RadioTransport
import java.io.File

open class MainActivity : ComponentActivity() {
    private val settings by lazy { Settings(getSharedPreferences(localClassName, MODE_PRIVATE)) }

    /** Null in a build for the simulator, which reaches the radio another way. */
    protected open val bluetooth: Bluetooth? by lazy { Bluetooth(this) }

    /** Opens the way to the radio, or null while none is chosen. */
    protected open val transports: Flow<(() -> RadioTransport)?>
        get() = settings.radio.map { chosen -> chosen?.let { { bluetooth!!.transport(it.address) } } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val radio = Radio(settings.fixChannels)
        lifecycleScope.launch {
            // Connected only while the app can be seen.
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                transports.collectLatest { transport -> if (transport != null) radio.stayConnected(transport) }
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
        setContent { MeshNodeApp(::readMap, maps, saveMap, radio.mesh, settings, bluetooth, choose) }
    }

    private suspend fun readMap(): MapState = withContext(Dispatchers.IO) {
        readFieldMap(assets.open("map.kmz").use { it.readBytes() })?.let(MapState::Ready) ?: MapState.Unreadable
    }
}
