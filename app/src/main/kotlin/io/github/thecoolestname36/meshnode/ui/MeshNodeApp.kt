// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.ui

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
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
import io.github.thecoolestname36.meshnode.map.TopoSheet
import io.github.thecoolestname36.meshnode.map.WorldPoint
import io.github.thecoolestname36.meshnode.radio.Bluetooth
import io.github.thecoolestname36.meshnode.radio.Chat
import io.github.thecoolestname36.meshnode.radio.Messages
import io.github.thecoolestname36.meshnode.radio.Radio
import io.github.thecoolestname36.meshnode.settings.ChosenRadio
import io.github.thecoolestname36.meshnode.settings.Settings
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

/** The map, and what opens from it. */
@Composable
fun MeshNodeApp(
    fieldMap: StateFlow<MapState>,
    savedMaps: SavedMaps,
    onSaveMap: (WorldPoint) -> Unit,
    radio: Radio,
    messages: Messages,
    onWriting: (Boolean) -> Unit,
    settings: Settings,
    /** Null when the radio is not reached over Bluetooth. */
    bluetooth: Bluetooth?,
    onChoose: (ChosenRadio) -> Unit,
) {
    val screens = rememberSwipeDismissableNavController()
    // Read inside the screens below, not here: the navigation keeps the screens that it was first given.
    val map by fieldMap.collectAsStateWithLifecycle()
    val sheets = remember { mutableStateMapOf<TopoSheet, PlacedPicture>() }
    val mesh by radio.mesh.collectAsStateWithLifecycle()
    val texts by messages.list.collectAsStateWithLifecycle()
    val hidden by settings.hiddenChannels.collectAsStateWithLifecycle()
    val maxAge by settings.maxAge.collectAsStateWithLifecycle()
    val chosen by settings.radio.collectAsStateWithLifecycle()
    val now by secondsSince1970()
    val context = LocalContext.current
    val requestInfo = { num: Int ->
        val name = mesh.nodes[num]?.longName.orEmpty()
        radio.requestUserInfo(num) { asked ->
            val text = when (asked) {
                Radio.Asked.Requesting -> "Requesting user info from $name"
                Radio.Asked.NotSent -> "The request could not be sent. Try again."
                Radio.Asked.Failed -> "User info from $name failed"
            }
            Toast.makeText(context, text, Toast.LENGTH_LONG).show()
        }
    }
    MaterialTheme(Look.Colours) {
        AppScaffold {
            // Nothing works without a radio, so that comes first.
            LaunchedEffect(Unit) {
                // Android may build the app anew while this screen is open. It must not come twice then.
                if (bluetooth != null && (chosen == null || !bluetooth.isAllowed())) screens.navigate("radio") { launchSingleTop = true }
            }
            SwipeDismissableNavHost(screens, startDestination = "map") {
                val openNode = { num: Int -> screens.navigate("node/$num") }
                composable("map") {
                    MapScreen(
                        map, savedMaps, sheets, mesh, hidden, maxAge, now,
                        unread = texts.count { !it.isRead },
                        openNode,
                        onOpenPlace = { num -> screens.navigate("place/$num") },
                        onOpenNodes = { screens.navigate("nodes") },
                        onOpenChat = { screens.navigate("chat") },
                        onSaveMap,
                    )
                }
                composable("nodes") {
                    NodesScreen(
                        mesh, hidden, maxAge, now, chosen?.name, openNode,
                        onOpenFilter = { screens.navigate("filter") },
                        onOpenRadio = bluetooth?.let { { screens.navigate("radio") } },
                    )
                }
                composable("place/{num}", listOf(navArgument("num") { type = NavType.IntType })) {
                    PlaceScreen(mesh, it.arguments!!.getInt("num"), hidden, maxAge, now, openNode)
                }
                composable("node/{num}", listOf(navArgument("num") { type = NavType.IntType })) {
                    val num = it.arguments!!.getInt("num")
                    NodeScreen(mesh, num, now, onWrite = { screens.navigate("direct/$num") }, onRequestInfo = { requestInfo(num) })
                }
                val openChat = { chat: Chat ->
                    screens.navigate(
                        when (chat) {
                            is Chat.InChannel -> "chat/${chat.index}"
                            is Chat.With -> "direct/${chat.node}"
                        },
                    )
                }
                val showChat: @Composable (Chat) -> Unit = { chat ->
                    ChatScreen(
                        mesh,
                        chat,
                        texts.filter { it.chat == chat },
                        now,
                        onRead = { messages.markRead(chat) },
                        onRequestInfo = { if (chat is Chat.With) requestInfo(chat.node) },
                        onWriting,
                        onSend = { text, instead ->
                            instead?.let(messages::remove)
                            radio.send(chat, text)
                        },
                    )
                }
                composable("chat") { ChatsScreen(mesh, texts, openChat) }
                composable("chat/{channel}", listOf(navArgument("channel") { type = NavType.IntType })) {
                    showChat(Chat.InChannel(it.arguments!!.getInt("channel")))
                }
                composable("direct/{node}", listOf(navArgument("node") { type = NavType.IntType })) {
                    showChat(Chat.With(it.arguments!!.getInt("node")))
                }
                composable("filter") { FilterScreen(mesh, hidden, maxAge, settings::showUpTo, settings::show, settings::showAll) }
                if (bluetooth != null) {
                    composable("radio") {
                        RadioScreen(bluetooth, chosen) {
                            onChoose(it)
                            screens.popBackStack("map", inclusive = false)
                        }
                    }
                }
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
