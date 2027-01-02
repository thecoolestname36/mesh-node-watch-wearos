// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.ui

import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.wear.compose.foundation.hierarchicalFocusGroup
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.currentBackStackEntryAsState
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import io.github.thecoolestname36.meshnode.map.FieldMap
import io.github.thecoolestname36.meshnode.map.PlacedPicture
import io.github.thecoolestname36.meshnode.map.SavedMaps
import io.github.thecoolestname36.meshnode.map.TopoSheet
import io.github.thecoolestname36.meshnode.map.WorldPoint
import io.github.thecoolestname36.meshnode.radio.Bluetooth
import io.github.thecoolestname36.meshnode.radio.Chat
import io.github.thecoolestname36.meshnode.radio.Link
import io.github.thecoolestname36.meshnode.radio.Messages
import io.github.thecoolestname36.meshnode.radio.Nodes
import io.github.thecoolestname36.meshnode.radio.Radio
import io.github.thecoolestname36.meshnode.radio.Waypoints
import io.github.thecoolestname36.meshnode.radio.at
import io.github.thecoolestname36.meshnode.radio.canRepeat
import io.github.thecoolestname36.meshnode.radio.channelForWaypoint
import io.github.thecoolestname36.meshnode.radio.newWaypoint
import io.github.thecoolestname36.meshnode.radio.onMap
import io.github.thecoolestname36.meshnode.radio.ownReaction
import io.github.thecoolestname36.meshnode.radio.shownWhen
import io.github.thecoolestname36.meshnode.settings.ChosenRadio
import io.github.thecoolestname36.meshnode.settings.Settings
import io.github.thecoolestname36.meshnode.time.Clocks
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import org.meshtastic.sdk.newWaypointId

/** What the app has of one radio: the mesh that it tells of, and the messages and the waypoints that came through it. */
class Talk(val address: String?, val radio: Radio, val messages: Messages, val waypoints: Waypoints, val nodes: Nodes)

/** The pages, what opens from them, and the menu over them. */
@Composable
fun MeshNodeApp(
    fieldMap: StateFlow<MapState>,
    savedMaps: SavedMaps,
    onSaveMap: (WorldPoint) -> Unit,
    onDeleteMaps: () -> Unit,
    current: StateFlow<Talk>,
    onWriting: (Boolean) -> Unit,
    settings: Settings,
    clocks: Clocks,
    /** Null when the radio is not reached over Bluetooth. */
    bluetooth: Bluetooth?,
    onChoose: (ChosenRadio) -> Unit,
    /** Forgets the radio with this address and its messages. */
    onRemove: (String) -> Unit,
) {
    val screens = rememberSwipeDismissableNavController()
    // Read inside the screens below, not here: the navigation keeps the screens that it was first given.
    val map by fieldMap.collectAsStateWithLifecycle()
    val sheets = remember { mutableStateMapOf<TopoSheet, PlacedPicture>() }
    val talk by current.collectAsStateWithLifecycle()
    val mesh by talk.radio.mesh.collectAsStateWithLifecycle()
    val texts by talk.messages.list.collectAsStateWithLifecycle()
    val pins by talk.waypoints.list.collectAsStateWithLifecycle()
    val showsWaypoints by settings.showsWaypoints.collectAsStateWithLifecycle()
    LifecycleStartEffect(savedMaps) {
        savedMaps.forgetFailures() // there may be internet by now
        onStopOrDispose { }
    }
    val automaticMaps by settings.automaticMaps.collectAsStateWithLifecycle()
    val hidden by settings.hiddenChannels.collectAsStateWithLifecycle()
    val maxAge by settings.maxAge.collectAsStateWithLifecycle()
    val radios by settings.radios.collectAsStateWithLifecycle()
    val chosen by settings.radio.collectAsStateWithLifecycle()
    val isDisconnected by settings.isDisconnected.collectAsStateWithLifecycle()
    val followed by remember { derivedStateOf { mesh.shownWhen(isDisconnected) } } // a state too, or the screens would keep the first one
    val now by secondsSince1970()
    val context = LocalContext.current
    val requestInfo = { num: Int ->
        val name = mesh.nodes[num]?.longName.orEmpty()
        talk.radio.requestUserInfo(num) { asked ->
            val text = when (asked) {
                Radio.Asked.Requesting -> "Requesting user info from $name"
                Radio.Asked.NotSent -> "The request could not be sent. Try again."
                Radio.Asked.Failed -> "User info from $name failed"
            }
            Toast.makeText(context, text, Toast.LENGTH_LONG).show()
        }
    }
    LaunchedEffect(talk) {
        talk.waypoints.news.collect { Toast.makeText(context, "Received waypoint: ${it.emoji} ${it.waypoint.name}", Toast.LENGTH_LONG).show() }
    }
    MaterialTheme(Look.Colours) {
        val screen by screens.currentBackStackEntryAsState()
        val route = screen?.destination?.route
        var isMenuOpen by rememberSaveable { mutableStateOf(false) }
        var isClockOpen by rememberSaveable { mutableStateOf(false) }
        val stopwatch by clocks.stopwatch.collectAsStateWithLifecycle()
        val timer by clocks.timer.collectAsStateWithLifecycle()
        val clock = @Composable {
            // An open menu needs the room of the others.
            val isAlone = isMenuOpen || isClockOpen
            ClockLabel(stopwatch.takeUnless { isAlone }, timer.takeUnless { isAlone }) {
                isMenuOpen = false
                isClockOpen = !isClockOpen
            }
        }
        // A watch has no bars. On a phone, where the app can be tried, the menu button would lie on the one for the home screen.
        AppScaffold(Modifier.background(Look.Black).systemBarsPadding(), timeText = clock) {
            // Nothing works without a radio, so that comes first.
            LaunchedEffect(Unit) {
                // Android may build the app anew while this screen is open. It must not come twice then.
                if (bluetooth != null && (radios.isEmpty() || !bluetooth.isAllowed())) screens.navigate("add") { launchSingleTop = true }
            }
            CompositionLocalProvider(LocalBelowClock provides if (stopwatch == null && timer == null) 0.dp else LABEL_ROW) {
                val isOnTop = !isMenuOpen && !isClockOpen
                SwipeDismissableNavHost(screens, startDestination = Page.Map.route, Modifier.hierarchicalFocusGroup(active = isOnTop)) {
                    val openNode = { num: Int -> screens.navigate("node/$num") }
                    composable(Page.Map.route) {
                        MapScreen(
                            map, savedMaps, sheets, followed, hidden, maxAge, now,
                            pins = remember(pins, showsWaypoints, hidden, now) { if (showsWaypoints) pins.onMap(hidden, now) else emptyList() },
                            openNode,
                            onOpenPin = { pin ->
                                val isAlone = pins.onMap(hidden, now).at(pin).size == 1
                                screens.navigate((if (isAlone) "waypoint/" else "waypoints/") + Uri.encode(pin.key))
                            },
                            onNewPin = { screens.navigate("new waypoint/${it.latitude} ${it.longitude}") },
                            onOpenPlace = { num -> screens.navigate("place/$num") },
                            onSaveMap, automaticMaps, settings::downloadMaps,
                        )
                    }
                    composable("waypoints/{key}") { entry ->
                        val tapped = pins.find { it.key == entry.arguments!!.getString("key") }
                        val there = tapped?.let { pins.onMap(hidden, now).at(it) }.orEmpty()
                        if (there.isEmpty()) LaunchedEffect(Unit) { screens.popBackStack(Page.Map.route, inclusive = false) }
                        PinsScreen(there, now) { screens.navigate("waypoint/${Uri.encode(it.key)}") }
                    }
                    composable("waypoint/{key}") { entry ->
                        val pin = pins.find { it.key == entry.arguments!!.getString("key") }
                        if (pin == null) {
                            LaunchedEffect(Unit) { screens.popBackStack(Page.Map.route, inclusive = false) } // it is over, or somebody deleted it
                            return@composable
                        }
                        WaypointScreen(
                            mesh, pin, now,
                            onEdit = { screens.navigate("edit waypoint/${Uri.encode(pin.key)}") },
                            onSendAgain = { talk.radio.sendWaypoint(pin.chat, pin.waypoint) },
                            onDeleteForMe = { talk.waypoints.remove(pin.key) },
                            onDeleteForEveryone = {
                                screens.popBackStack(Page.Map.route, inclusive = false) // where it goes away once the radio took it
                                talk.radio.deleteWaypoint(pin) {
                                    Toast.makeText(context, "Not deleted. Try again in 10 seconds.", Toast.LENGTH_LONG).show()
                                }
                            },
                        )
                    }
                    composable("edit waypoint/{key}") { entry ->
                        val pin = pins.find { it.key == entry.arguments!!.getString("key") }
                        if (pin == null) {
                            LaunchedEffect(Unit) {
                                Toast.makeText(context, "This waypoint was deleted", Toast.LENGTH_LONG).show()
                                screens.popBackStack(Page.Map.route, inclusive = false)
                            }
                            return@composable
                        }
                        EditWaypointScreen(mesh, pin, pin.waypoint, channel = null, now, onWriting) { chat, waypoint ->
                            talk.radio.sendWaypoint(chat, waypoint)
                            screens.popBackStack(Page.Map.route, inclusive = false)
                        }
                    }
                    composable("new waypoint/{place}") { entry ->
                        val (latitude, longitude) = entry.arguments!!.getString("place")!!.split(' ').map { (it.toDouble() * 1e7).roundToInt() }
                        EditWaypointScreen(
                            mesh, pin = null, newWaypoint(latitude, longitude),
                            channel = mesh.channelForWaypoint(settings.waypointChannel), now, onWriting,
                        ) { chat, waypoint ->
                            if (chat is Chat.InChannel) settings.waypointChannel = chat.index
                            settings.showWaypoints(true) // or it would go out and show nowhere
                            talk.radio.sendWaypoint(chat, waypoint.newBuilder().also { it.id = newWaypointId() }.build())
                            screens.popBackStack(Page.Map.route, inclusive = false)
                        }
                    }
                    composable(Page.Nodes.route) { NodesScreen(followed, hidden, now, openNode) }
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
                            onRead = { talk.messages.markRead(chat) },
                            onRequestInfo = { if (chat is Chat.With) requestInfo(chat.node) },
                            onWriting,
                            onSend = { text, replyTo, instead ->
                                instead?.let(talk.messages::remove)
                                talk.radio.send(chat, text, replyTo)
                            },
                            onReact = { emoji, message ->
                                val before = texts.filter { it.chat == chat }.ownReaction(emoji, message)
                                // Once given, an emoji cannot be given again, nor taken back. One that did not get through can be sent again.
                                if (before == null || before.canRepeat) {
                                    before?.let { talk.messages.remove(it.id) }
                                    talk.radio.send(chat, emoji, replyTo = message.id, isReaction = true)
                                }
                            },
                        )
                    }
                    composable(Page.Messages.route) { ChatsScreen(mesh, texts, openChat) }
                    composable("chat/{channel}", listOf(navArgument("channel") { type = NavType.IntType })) {
                        showChat(Chat.InChannel(it.arguments!!.getInt("channel")))
                    }
                    composable("direct/{node}", listOf(navArgument("node") { type = NavType.IntType })) {
                        showChat(Chat.With(it.arguments!!.getInt("node")))
                    }
                    composable(Page.Settings.route) {
                        val saved by savedMaps.sheets.collectAsStateWithLifecycle()
                        val size by produceState<Long?>(null, saved) { value = savedMaps.size() }
                        SettingsScreen(
                            mesh, hidden, maxAge, showsWaypoints,
                            onOpenAge = { screens.navigate("age") },
                            onOpenChannels = { screens.navigate("channels") },
                            onShowWaypoints = settings::showWaypoints,
                            automaticMaps = automaticMaps == true,
                            onAutomaticMaps = {
                                settings.downloadMaps(it)
                                savedMaps.forgetFailures() // whoever switches it on wants to see it work
                            },
                            maps = saved.size, size, onDeleteMaps,
                        )
                    }
                    composable("age") {
                        AgeScreen(maxAge) {
                            settings.showUpTo(it)
                            screens.popBackStack()
                        }
                    }
                    composable("channels") { FilterScreen(mesh, hidden, settings::show, settings::showAll) }
                    val linkOf = { radio: ChosenRadio -> if (radio.address == chosen?.address) mesh.link else Link.NotConnected }
                    composable(Page.Connect.route) {
                        val add = { screens.navigate("add") }
                        ConnectScreen(radios, linkOf, { screens.navigate("radio/${Uri.encode(it.address)}") }, add.takeIf { bluetooth != null })
                    }
                    composable("radio/{address}") { entry ->
                        val radio = radios.find { it.address == entry.arguments!!.getString("address") } ?: return@composable // removed
                        val isChosen = radio.address == chosen?.address
                        OneRadioScreen(
                            radio, linkOf(radio),
                            isInUse = isChosen && !isDisconnected,
                            onConnect = {
                                // What is in the way, the screen that adds a radio can ask for.
                                val isReady = bluetooth == null || bluetooth.isAllowed() && bluetooth.isOn() && bluetooth.isPaired(radio.address)
                                if (isReady) onChoose(radio) else screens.navigate("add")
                            },
                            onDisconnect = { settings.disconnect(true) },
                            onOpenNode = mesh.own?.takeIf { isChosen }?.let { { openNode(it.num) } },
                            onRemove = {
                                screens.popBackStack()
                                onRemove(radio.address)
                            },
                        )
                    }
                    if (bluetooth != null) {
                        composable("add") {
                            RadioScreen(bluetooth, radios) {
                                onChoose(it)
                                screens.popBackStack()
                            }
                        }
                    }
                }
            }
            val unread = texts.count { !it.isRead }
            if (isMenuOpen) {
                Menu(
                    pageOf(route), mesh.link, unread,
                    onPick = { page ->
                        isMenuOpen = false
                        // Back from any page is the map, where the app starts.
                        screens.navigate(page.route) {
                            popUpTo(Page.Map.route) // that one stays, with the view that the user chose
                            launchSingleTop = true
                        }
                    },
                    onClose = { isMenuOpen = false },
                )
            }
            // It comes down from the clock.
            AnimatedVisibility(isClockOpen, enter = fadeIn() + expandVertically(expandFrom = Alignment.Top), exit = fadeOut()) {
                ClockMenu(stopwatch, timer, clocks::setStopwatch, clocks::setTimer, onClose = { isClockOpen = false })
            }
            if (route != "add") { // the pad for the PIN needs the whole screen
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                    MenuButton(
                        mesh.link, unread,
                        isOpen = isMenuOpen || isClockOpen,
                        onClick = {
                            isMenuOpen = !isMenuOpen && !isClockOpen
                            isClockOpen = false
                        },
                    )
                }
            }
        }
    }
}

/** The page that the screen at [route] belongs to. */
internal fun pageOf(route: String?): Page = when (route?.substringBefore('/')) {
    "messages", "chat", "direct" -> Page.Messages
    "nodes", "node" -> Page.Nodes
    "settings", "age", "channels" -> Page.Settings
    "connect", "radio" -> Page.Connect
    else -> Page.Map
}

sealed interface MapState {
    data object Loading : MapState
    data object Unreadable : MapState
    class Ready(val map: FieldMap) : MapState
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
