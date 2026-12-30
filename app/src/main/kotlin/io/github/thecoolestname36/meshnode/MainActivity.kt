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
import io.github.thecoolestname36.meshnode.radio.Mesh
import io.github.thecoolestname36.meshnode.radio.Radio
import io.github.thecoolestname36.meshnode.settings.Settings
import io.github.thecoolestname36.meshnode.ui.MapState
import io.github.thecoolestname36.meshnode.ui.MeshNodeApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.meshtastic.sdk.RadioTransport
import java.io.File

open class MainActivity : ComponentActivity() {

    /** The way to the chosen radio, or null when none is chosen. */
    protected open fun transport(): RadioTransport? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val settings = Settings(getSharedPreferences(localClassName, MODE_PRIVATE))
        val radio = transport()?.let { transport -> Radio({ transport }, settings.fixChannels) }
        if (radio != null) {
            // Connected only while the app can be seen.
            lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { radio.stayConnected() } }
            lifecycleScope.launch {
                radio.mesh.map { it.fixChannels }.distinctUntilChanged().drop(1).collect { settings.fixChannels = it }
            }
        }
        val mesh = radio?.mesh ?: MutableStateFlow(Mesh())
        val maps = SavedMaps(File(filesDir, "maps"))
        val saveMap = { place: WorldPoint -> lifecycleScope.launch { maps.save(place) }; Unit }
        setContent { MeshNodeApp(::readMap, maps, saveMap, mesh, settings) }
    }

    private suspend fun readMap(): MapState = withContext(Dispatchers.IO) {
        readFieldMap(assets.open("map.kmz").use { it.readBytes() })?.let(MapState::Ready) ?: MapState.Unreadable
    }
}
