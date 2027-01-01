// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.hierarchicalFocusGroup
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults
import androidx.wear.compose.foundation.rotary.rotaryScrollable
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import io.github.thecoolestname36.meshnode.R
import io.github.thecoolestname36.meshnode.radio.Link

/** The pages of the app: those of the official one, with its names and icons and in its order. */
enum class Page(val label: String, @param:DrawableRes val icon: Int) {
    Messages("Messages", R.drawable.ic_forum),
    Nodes("Nodes", R.drawable.ic_nodes),
    Map("Map", R.drawable.ic_map),
    Settings("Settings", R.drawable.ic_settings),
    Connect("Connect", R.drawable.ic_bluetooth),
    ;

    /** Where the navigation finds it. */
    val route = label.lowercase()
}

internal fun linkText(link: Link): String = when (link) {
    Link.Connected -> "Connected"
    Link.Connecting -> "Connecting"
    Link.NotConnected -> "Not connected"
}

private val Link.colour: Color
    get() = when (this) {
        Link.Connected -> Look.Node
        Link.Connecting -> Look.Connecting
        Link.NotConnected -> Look.NotConnected
    }

/** Differs in shape as well, for those who cannot tell the colours apart. */
private val Link.icon: Int
    get() = when (this) {
        Link.Connected -> R.drawable.ic_bluetooth
        Link.Connecting -> R.drawable.ic_cached
        Link.NotConnected -> R.drawable.ic_no_device
    }

/** Starts a list below the menu button, which lies over every page. */
@Composable
internal fun PaddingValues.belowMenu() = PaddingValues(
    start = 10.dp,
    end = 10.dp,
    top = maxOf(calculateTopPadding(), 52.dp),
    bottom = calculateBottomPadding(),
)

/**
 * The button that opens the menu, and tells on every page whether there is a connection. Over an open menu it is an X, which
 * goes back to the page below.
 */
@Composable
fun MenuButton(link: Link, unread: Int, isOpen: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val says = listOfNotNull(if (isOpen) "Close menu" else "Open menu", linkText(link), if (unread > 0) "$unread new" else null)
    // Larger than it looks, because fingers are.
    Box(
        modifier.padding(top = 15.dp).size(width = 76.dp, height = 40.dp)
            .clickable(interactionSource = null, indication = null, role = Role.Button, onClick = onClick)
            .clearAndSetSemantics { contentDescription = says.joinToString() },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.size(width = if (isOpen) 29.dp else 56.dp, height = 29.dp).background(Look.Black, CircleShape)
                .border(1.5.dp, link.colour, CircleShape),
            horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(if (isOpen) R.drawable.ic_close else R.drawable.ic_menu), null, Modifier.size(18.dp), Look.Text)
            if (!isOpen) Icon(painterResource(link.icon), null, Modifier.size(17.dp), link.colour)
        }
        if (unread > 0 && !isOpen) Count(unread, Modifier.align(Alignment.TopEnd).offset(x = (-1).dp))
    }
}

/** How many messages are new. */
@Composable
private fun Count(count: Int, modifier: Modifier = Modifier) = Text(
    if (count > 99) "99+" else count.toString(),
    modifier.background(Look.Text, CircleShape).defaultMinSize(minWidth = 15.dp).padding(horizontal = 4.dp),
    color = Look.Ground,
    textAlign = TextAlign.Center,
    style = MaterialTheme.typography.labelSmall,
)

/** The pages, over the [current] one, which stays to be seen below. */
@Composable
fun Menu(current: Page, link: Link, unread: Int, onPick: (Page) -> Unit, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val close by rememberUpdatedState(onClose)
    // Three rows fit, so for the last two it opens at its end.
    val scroll = rememberScrollState(if (current > Page.Map) Int.MAX_VALUE else 0)
    val focus = remember { FocusRequester() }
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.78f)).claimTouches()
            .pointerInput(Unit) { detectTapGestures { close() } } // next to the rows
            .pointerInput(Unit) {
                var moved = 0f
                detectHorizontalDragGestures(onDragStart = { moved = 0f }, onDragEnd = { if (moved > size.width / 4) close() }) { _, by -> moved += by }
            }
            .hierarchicalFocusGroup(active = true),
    ) {
        Column(
            Modifier.padding(top = 50.dp).requestFocusOnHierarchyActive() // below the X
                .rotaryScrollable(RotaryScrollableDefaults.behavior(scroll), focus).verticalScroll(scroll)
                .padding(start = 30.dp, end = 30.dp, top = 3.dp, bottom = 48.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Page.entries.forEach { page ->
                val isCurrent = page == current
                val isLink = page == Page.Connect
                val ink = if (isCurrent) Look.Colours.onPrimary else Look.Text
                Button(
                    onClick = { onPick(page) },
                    modifier = Modifier.fillMaxWidth().semantics { selected = isCurrent },
                    colors = ButtonDefaults.buttonColors(containerColor = if (isCurrent) Look.Node else Look.Black, contentColor = ink),
                    border = if (isCurrent) null else BorderStroke(1.5.dp, Look.Colours.outlineVariant),
                    icon = {
                        Icon(
                            painterResource(if (isLink) link.icon else page.icon),
                            if (isLink) linkText(link) else null,
                            Modifier.size(20.dp),
                            if (isLink && !isCurrent) link.colour else ink,
                        )
                    },
                ) {
                    Text(page.label, Modifier.weight(1f))
                    if (page == Page.Messages && unread > 0) Count(unread)
                }
            }
        }
    }
}

/**
 * Keeps every touch for the app, from its start. Android closes the app on a swipe to the right, and now and then sees one in
 * a drag before the app does.
 */
@Composable
internal fun Modifier.claimTouches(): Modifier {
    val window = LocalView.current
    return pointerInput(window) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            window.parent?.requestDisallowInterceptTouchEvent(true)
        }
    }
}
