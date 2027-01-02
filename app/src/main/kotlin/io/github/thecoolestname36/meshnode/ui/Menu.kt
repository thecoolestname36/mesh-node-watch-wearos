// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.ScrollInfoProvider
import androidx.wear.compose.foundation.hierarchicalFocusGroup
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnScope
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnState
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults
import androidx.wear.compose.foundation.rotary.rotaryScrollable
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.ScrollIndicator
import androidx.wear.compose.material3.Text
import io.github.thecoolestname36.meshnode.R
import io.github.thecoolestname36.meshnode.radio.Link
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay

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

/** In the words of the official app. */
internal fun linkText(link: Link): String = when (link) {
    Link.NotConnected -> "Not connected"
    Link.Connecting -> "Connecting to the radio"
    Link.LoadingConfig -> "Loading radio config"
    Link.LoadingNodes -> "Loading node list"
    Link.Reconnecting -> "Reconnecting"
    Link.Connected -> "Connected"
}

internal val Link.colour: Color
    get() = when (this) {
        Link.Connected -> Look.Node
        Link.NotConnected -> Look.NotConnected
        else -> Look.Connecting
    }

/** The connection as an icon, the same wherever it shows. It differs in shape as well, for those who cannot tell the colours apart. */
@Composable
internal fun LinkIcon(link: Link, size: Dp = 20.dp, colour: Color = link.colour, description: String? = null) {
    val icon = when (link) {
        Link.Connected -> R.drawable.ic_bluetooth
        Link.NotConnected -> R.drawable.ic_no_device
        else -> R.drawable.ic_cached
    }
    Icon(painterResource(icon), description, Modifier.size(size), colour)
}

/** A page with a list and its scroll bar. The clock stays where it is: Wear OS would move it off the screen with the rows. */
@Composable
internal fun PageScaffold(list: TransformingLazyColumnState, content: @Composable BoxScope.(PaddingValues) -> Unit) {
    val scroll = remember(list) {
        object : ScrollInfoProvider by ScrollInfoProvider(list) {
            override val isScrollAwayValid = false
        }
    }
    ScreenScaffold(scrollInfoProvider = scroll, scrollIndicator = { ScrollIndicator(list, Modifier.align(Alignment.CenterEnd)) }, content = content)
}

/**
 * The rows of a page. They begin below the clock and end above the menu button, which lie over every page. What scrolls behind these two
 * fades, and cannot be tapped.
 */
@Composable
internal fun PageRows(list: TransformingLazyColumnState, padding: PaddingValues, rows: TransformingLazyColumnScope.() -> Unit) {
    val end = maxOf(padding.calculateBottomPadding(), 56.dp)
    TransformingLazyColumn(
        state = list,
        contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = padding.calculateTopPadding(), bottom = end),
        modifier = Modifier.noTapsBehind(ABOVE, BELOW).drawWithContent {
            drawContent()
            // Painted over, which takes less than fading the rows themselves: every page is black.
            val top = ABOVE.toPx()
            val clear = top + FADE.toPx()
            drawRect(Brush.verticalGradient(0f to Look.Black, top / clear to Look.Black, 1f to Color.Transparent, endY = clear), size = Size(size.width, clear))
            val foot = size.height - end.toPx()
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Look.Black), startY = foot, endY = size.height), Offset(0f, foot))
        },
        content = rows,
    )
}

/**
 * A finger that just misses the clock or the menu button must not open a row behind them, so nothing there learns that it was touched.
 * A drag that starts there still scrolls.
 */
private fun Modifier.noTapsBehind(top: Dp, foot: Dp) = pointerInput(top, foot) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, PointerEventPass.Initial)
        if (down.position.y < top.toPx() || down.position.y > size.height - foot.toPx()) down.consume()
    }
}

/**
 * The button that opens the menu, and tells on every page whether there is a connection. Over an open menu it is an X, which
 * goes back to the page below.
 */
@Composable
fun MenuButton(link: Link, unread: Int, isOpen: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val says = listOfNotNull(if (isOpen) "Close menu" else "Open menu", linkText(link), if (unread > 0) "$unread new" else null)
    // Larger than it looks, because fingers are.
    Box(
        modifier.padding(bottom = 7.dp).size(width = 76.dp, height = 40.dp)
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
            if (!isOpen) LinkIcon(link, 17.dp)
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

/** The pages, over the [current] one, which stays to be seen below. [hasIcons] is whether there are any beside the clock. */
@Composable
fun Menu(
    current: Page, link: Link, unread: Int, hasIcons: Boolean, onPick: (Page) -> Unit, onClose: () -> Unit,
) = BoxWithConstraints(Modifier.fillMaxSize()) {
    // The current one is in the middle, as far as there are rows enough above and below it.
    val middle = ROW / 2 + (ROW + GAP) * current.ordinal
    val scroll = with(LocalDensity.current) { (middle - (maxHeight - above(hasIcons) - BELOW) / 2).roundToPx().coerceAtLeast(0) }
    Overlay(rememberScrollState(scroll), hasIcons, onClose) {
        Page.entries.forEach { page ->
            val isCurrent = page == current
            val isLink = page == Page.Connect
            val ink = if (isCurrent) Look.Colours.onPrimary else Look.Text
            Button(
                onClick = { onPick(page) },
                modifier = Modifier.fillMaxWidth().height(ROW).semantics { selected = isCurrent },
                colors = ButtonDefaults.buttonColors(containerColor = if (isCurrent) Look.Node else Look.Black, contentColor = ink),
                border = if (isCurrent) null else Look.Outline,
                icon = {
                    if (isLink) {
                        LinkIcon(link, colour = if (isCurrent) ink else link.colour, description = linkText(link))
                    } else {
                        Icon(painterResource(page.icon), null, Modifier.size(20.dp), ink)
                    }
                },
            ) {
                Text(page.label, Modifier.weight(1f))
                if (page == Page.Messages && unread > 0) Count(unread)
            }
        }
    }
}

/** Kept free for the clock and for the X. */
private val ABOVE = 26.dp
private val BELOW = 50.dp

/** The same in a menu, whose rows would touch the icons beside the clock. */
private fun above(hasIcons: Boolean) = if (hasIcons) BELOW_ICONS else ABOVE

/** How far below the clock the rows are whole again. */
private val FADE = 14.dp

private val ROW = 52.dp
private val GAP = 4.dp

/** Rows over the page, between the time and the X. A swipe to the right, or a tap next to them, closes it. */
@Composable
internal fun Overlay(scroll: ScrollState, hasIcons: Boolean, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    BackHandler(onBack = onClose)
    val close by rememberUpdatedState(onClose)
    val focus = remember { FocusRequester() }
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.78f)).claimTouches()
            .pointerInput(Unit) { detectTapGestures { close() } } // next to the rows
            .pointerInput(Unit) {
                var moved = 0f
                detectHorizontalDragGestures(
                    onDragStart = { moved = 0f },
                    onDragEnd = { if (moved > size.width / 4) close() },
                ) { _, by -> moved += by }
            }
            .hierarchicalFocusGroup(active = true),
    ) {
        Column(
            Modifier.padding(top = above(hasIcons)) // below the time
                .noTapsBehind(0.dp, BELOW).fadeWhereMore(scroll).requestFocusOnHierarchyActive()
                .rotaryScrollable(RotaryScrollableDefaults.behavior(scroll), focus).verticalScroll(scroll)
                .padding(start = 30.dp, end = 30.dp, bottom = BELOW), // the last row ends above the X
            verticalArrangement = Arrangement.spacedBy(GAP),
            content = content,
        )
        ScrollBar(scroll, Modifier.align(Alignment.CenterEnd))
    }
}

/** Where one is in the rows, as the pages show it: at first and while they move, and only if there are more than fit. */
@Composable
private fun ScrollBar(scroll: ScrollState, modifier: Modifier) {
    var isShown by remember { mutableStateOf(true) }
    LaunchedEffect(scroll.isScrollInProgress, scroll.maxValue) { // that changes when other rows take the place of the first ones
        isShown = true
        if (!scroll.isScrollInProgress) {
            delay(2.5.seconds)
            isShown = false
        }
    }
    if (isShown && scroll.maxValue in 1..<Int.MAX_VALUE) ScrollIndicator(scroll, modifier) // it is that before the rows are measured
}

/** Lets the rows fade towards an edge behind which there are more, so that one sees them go on, also behind the X. */
private fun Modifier.fadeWhereMore(scroll: ScrollState) = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    val before = (scroll.value / 24.dp.toPx()).coerceIn(0f, 1f) // little by little, or it would jump
    val after = ((scroll.maxValue - scroll.value) / 24.dp.toPx()).coerceIn(0f, 1f)
    fun rest(of: Float) = Color.Black.copy(alpha = 1f - of)
    val top = FADE.toPx()
    val foot = size.height - 60.dp.toPx()
    drawRect(Brush.verticalGradient(listOf(rest(before), Color.Black), endY = top), size = Size(size.width, top), blendMode = BlendMode.DstIn)
    drawRect(
        Brush.verticalGradient(listOf(Color.Black, rest(after)), startY = foot, endY = size.height),
        topLeft = Offset(0f, foot), size = Size(size.width, size.height - foot), blendMode = BlendMode.DstIn,
    )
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
