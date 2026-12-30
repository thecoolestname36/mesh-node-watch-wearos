// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import io.github.thecoolestname36.meshnode.radio.Radio
import io.github.thecoolestname36.meshnode.ui.MeshList
import kotlinx.coroutines.launch
import org.meshtastic.sdk.RadioTransport

open class MainActivity : ComponentActivity() {

    /** The way to the chosen radio, or null when none is chosen. */
    protected open fun transport(): RadioTransport? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val radio = transport()?.let { transport -> Radio({ transport }) }
        if (radio != null) {
            // Connected only while the app can be seen.
            lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { radio.stayConnected() } }
        }
        setContent {
            MaterialTheme {
                AppScaffold {
                    if (radio == null) {
                        Text("No radio chosen")
                    } else {
                        val mesh by radio.mesh.collectAsStateWithLifecycle()
                        MeshList(mesh)
                    }
                }
            }
        }
    }
}
