// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import io.github.thecoolestname36.meshnode.map.PlacedPicture
import io.github.thecoolestname36.meshnode.map.SavedMaps
import io.github.thecoolestname36.meshnode.map.WorldPoint
import io.github.thecoolestname36.meshnode.radio.Mesh
import io.github.thecoolestname36.meshnode.settings.Settings
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

/** The map, and what opens from it. */
@Composable
fun MeshNodeApp(
    readMap: suspend () -> MapState,
    savedMaps: SavedMaps,
    onSaveMap: (WorldPoint) -> Unit,
    radio: StateFlow<Mesh>,
    settings: Settings,
) {
    val screens = rememberSwipeDismissableNavController()
    // Read inside the screens below, not here: the navigation keeps the screens that it was first given.
    val map by produceState<MapState>(MapState.Loading) { value = readMap() }
    val mesh by radio.collectAsStateWithLifecycle()
    val hidden by settings.hiddenChannels.collectAsStateWithLifecycle()
    val now by secondsSince1970()
    MaterialTheme {
        AppScaffold {
            SwipeDismissableNavHost(screens, startDestination = "map") {
                val openNode = { num: Int -> screens.navigate("node/$num") }
                composable("map") {
                    MapScreen(map, savedMaps, mesh, hidden, now, openNode, onOpenNodes = { screens.navigate("nodes") }, onSaveMap)
                }
                composable("nodes") { NodesScreen(mesh, hidden, now, openNode, onOpenChannels = { screens.navigate("channels") }) }
                composable("node/{num}", listOf(navArgument("num") { type = NavType.IntType })) {
                    NodeScreen(mesh, it.arguments!!.getInt("num"), now)
                }
                composable("channels") { ChannelsScreen(mesh, hidden, settings::show, settings::showAll) }
            }
        }
    }
}

sealed interface MapState {
    data object Loading : MapState
    data object Unreadable : MapState
    class Ready(val map: PlacedPicture) : MapState
}

/** The time, often enough for the ages on the screen. */
@Composable
private fun secondsSince1970() = LocalLifecycleOwner.current.lifecycle.let { lifecycle ->
    produceState(seconds(), lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = seconds()
                delay(5_000)
            }
        }
    }
}

private fun seconds() = (System.currentTimeMillis() / 1000).toInt()
