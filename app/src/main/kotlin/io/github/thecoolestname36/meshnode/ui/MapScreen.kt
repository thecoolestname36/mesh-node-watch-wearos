// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.ui

import android.graphics.Bitmap
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toIntSize
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import io.github.thecoolestname36.meshnode.R
import io.github.thecoolestname36.meshnode.map.FieldMap
import io.github.thecoolestname36.meshnode.map.MapView
import io.github.thecoolestname36.meshnode.map.PlacedPicture
import io.github.thecoolestname36.meshnode.map.SavedMaps
import io.github.thecoolestname36.meshnode.map.SavedMaps.Saving
import io.github.thecoolestname36.meshnode.map.TopoSheet
import io.github.thecoolestname36.meshnode.map.Viewport
import io.github.thecoolestname36.meshnode.map.WorldPoint
import io.github.thecoolestname36.meshnode.map.bestSheet
import io.github.thecoolestname36.meshnode.map.follow
import io.github.thecoolestname36.meshnode.map.groupsOf
import io.github.thecoolestname36.meshnode.map.isStillAt
import io.github.thecoolestname36.meshnode.map.lacksMap
import io.github.thecoolestname36.meshnode.map.readPicture
import io.github.thecoolestname36.meshnode.map.sheetsToDraw
import io.github.thecoolestname36.meshnode.map.toLatLng
import io.github.thecoolestname36.meshnode.map.toWorld
import io.github.thecoolestname36.meshnode.radio.Link
import io.github.thecoolestname36.meshnode.radio.MaxAge
import io.github.thecoolestname36.meshnode.radio.Mesh
import io.github.thecoolestname36.meshnode.radio.Pin
import io.github.thecoolestname36.meshnode.radio.Stack
import io.github.thecoolestname36.meshnode.radio.onMap
import io.github.thecoolestname36.meshnode.radio.spots
import io.github.thecoolestname36.meshnode.radio.stacks
import java.io.IOException
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.meshtastic.sdk.LatLng

/** Where everybody is. The bezel or two fingers zoom, and one finger moves the map. */
@Composable
fun MapScreen(
    state: MapState,
    saved: SavedMaps,
    /** The sheets on the screen, kept by the caller, or each return from another screen would have to read them again. */
    pictures: MutableMap<TopoSheet, PlacedPicture>,
    mesh: Mesh,
    hiddenChannels: Set<Int>,
    maxAge: MaxAge,
    now: Int,
    pins: List<Pin>,
    onOpenNode: (Int) -> Unit,
    onOpenPin: (Pin) -> Unit,
    /** Given the place that was pressed for long. */
    onNewPin: (LatLng) -> Unit,
    /** For nodes at the same spot, given one of them. */
    onOpenPlace: (Int) -> Unit,
    onSaveMap: (WorldPoint) -> Unit,
    /** Null until the user chose. */
    automaticMaps: Boolean?,
    onAutomaticMaps: (Boolean) -> Unit,
) {
    val sheets by saved.sheets.collectAsStateWithLifecycle()
    val saving by saved.saving.collectAsStateWithLifecycle()
    val field = (state as? MapState.Ready)?.map
    val own = mesh.ownFix?.place?.toWorld() // also before the radio is connected
    val isOwnOnMap = own != null &&
        (field != null && own in field.placement || sheets.any { it.level == TopoSheet.FINEST && own in it.placement })

    val view = rememberSaveable(saver = MapView.Saver) { MapView() }
    view.home = own ?: field?.placement?.middle
    // The view changes with every step of a drag, but these seldom do, and only then is something built anew.
    val hasPlace by remember { derivedStateOf { view.centre != null } }
    val isFollowing by remember { derivedStateOf { view.chosen == null } }
    var turnedDown by rememberSaveable(stateSaver = SheetSaver) { mutableStateOf(null) }
    /** The map that would show more here than those on the watch. */
    val wanted by remember(field, sheets) {
        derivedStateOf {
            view.viewport?.takeIf { (field == null || it.centre !in field.placement) && it.lacksMap(sheets) }?.bestSheet()
        }
    }
    // The last one that was asked for. Without internet the app does not ask for it over and over, but leaves it to the user.
    var tried by remember { mutableStateOf<TopoSheet?>(null) }
    LifecycleStartEffect(Unit) {
        tried = null
        onStopOrDispose { }
    }
    val download = {
        tried = wanted
        view.centre?.let(onSaveMap)
    }
    if (automaticMaps == true) {
        LaunchedEffect(wanted, tried) {
            if (wanted == null || wanted == tried) return@LaunchedEffect
            delay(2.seconds) // until the map lies still, or a drag would fetch all that it passes
            saved.saving.first { it !is Saving.Busy }
            turnedDown = wanted // whoever chose this does not want to be asked when it fails
            download()
        }
    }
    var isChoosing by rememberSaveable { mutableStateOf(false) }
    val downloadOrAsk = { if (automaticMaps == null) isChoosing = true else download() }
    // Forgotten as soon as the map shows something else, so that the offer is unfolded again after coming back.
    val hasLeft by remember { derivedStateOf { turnedDown?.let { view.viewport?.isStillAt(it) } == false } }
    LaunchedEffect(hasLeft) { if (hasLeft) turnedDown = null }
    var asked by rememberSaveable { mutableStateOf(false) }

    ScreenScaffold {
        Box(Modifier.fillMaxSize().background(Look.Ground)) {
            if (hasPlace && state != MapState.Loading) {
                FieldView(
                    field, saved, sheets, pictures, view, mesh,
                    stacks = remember(mesh, hiddenChannels, maxAge, now) { mesh.stacks(mesh.onMap(hiddenChannels, maxAge, now)) },
                    now, pins, onOpenNode, onOpenPlace, onOpenPin, onNewPin,
                )
            }
            val line = when {
                saving == Saving.Failed -> "Download failed"
                state is MapState.Unreadable -> "Can't read the map"
                // That can take a while with a busy mesh. Before it there may be no radio near, and a line for that would stay.
                mesh.link == Link.LoadingConfig || mesh.link == Link.LoadingNodes -> linkText(mesh.link)
                // Else one would take the middle of the built-in map for the own place.
                mesh.link == Link.Connected && own == null -> "No GPS position"
                else -> null
            }
            if (line != null) {
                Text(
                    line,
                    Modifier.align(Alignment.TopCenter).padding(top = 26.dp + LocalBelowClock.current) // below the clock
                        .background(Look.Ground, CircleShape)
                        .padding(horizontal = 10.dp, vertical = 2.dp),
                    color = Look.Warning,
                    style = MaterialTheme.typography.labelSmall, // or the longest would not fit below the round edge of a small watch
                )
            }
            val atFoot = Modifier.align(Alignment.BottomCenter).padding(bottom = 42.dp)
            val busy = saving as? Saving.Busy
            if (busy != null) {
                Downloading(busy, atFoot)
            } else if (wanted != null && (automaticMaps != true || wanted == tried)) {
                MapOffer(
                    isFolded = turnedDown != null && !hasLeft,
                    onFold = { turnedDown = if (it) wanted else null },
                    onDownload = { downloadOrAsk() },
                    atFoot,
                )
            }
        }
    }

    // Once each time the app is opened, when it knows where it is.
    AlertDialog(
        visible = own != null && state != MapState.Loading && !isOwnOnMap && !asked && isFollowing && saving !is Saving.Busy &&
            automaticMaps != true,
        onDismissRequest = { asked = true },
        title = { Text("Download a map of this area?") },
        text = { Text("Up to 5 MB. It then works offline.", textAlign = TextAlign.Center) },
        confirmButton = {
            Confirm(onClick = {
                asked = true
                downloadOrAsk()
            })
        },
    )

    // Once, at the first download. After that it is in the settings.
    val choose = { byItself: Boolean ->
        if (isChoosing) { // not again while the dialog goes away
            isChoosing = false
            onAutomaticMaps(byItself)
            download()
        }
    }
    AlertDialog(
        visible = isChoosing,
        onDismissRequest = { isChoosing = false },
        title = { Text("Download maps automatically?") },
        text = { Text("Up to 5 MB for each new area.", textAlign = TextAlign.Center) },
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        // Lower than other buttons, so that both answers can be seen at once.
        val size = Modifier.fillMaxWidth().height(42.dp)
        item { Button(onClick = { choose(true) }, size) { Answer("Automatically") } }
        item { FilledTonalButton(onClick = { choose(false) }, size, border = Look.Outline) { Answer("Just this one") } }
        item { Text("You can change this in Settings.", textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall) }
    }
}

@Composable
private fun Answer(text: String) = Text(text, Modifier.fillMaxWidth(), textAlign = TextAlign.Center)

/** Offers to download a map of what is on the screen. The X folds it up into one button, where the X was, which unfolds it again. */
@Composable
private fun MapOffer(isFolded: Boolean, onFold: (Boolean) -> Unit, onDownload: () -> Unit, modifier: Modifier) {
    Box(if (isFolded) modifier.offset(x = FOLDED) else modifier, contentAlignment = Alignment.Center) {
        // Lower than its buttons, which are larger than they look, because fingers are. A tap between them must not move the map.
        Box(
            (if (isFolded) Modifier.size(32.dp) else Modifier.matchParentSize().padding(vertical = 4.dp))
                .background(Look.Black, CircleShape).border(Look.Outline, CircleShape),
        )
        if (isFolded) {
            OfferButton(R.drawable.ic_download, "Show download", Look.Node) { onFold(false) }
        } else {
            Row(Modifier.pointerInput(Unit) { detectTapGestures { } }, verticalAlignment = Alignment.CenterVertically) {
                OfferButton(R.drawable.ic_download, "Download map", Look.Node, onDownload)
                Text("Download", color = Look.Text, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                OfferButton(R.drawable.ic_close, "Not now", Look.Dismiss) { onFold(true) }
            }
        }
    }
}

@Composable
private fun OfferButton(@DrawableRes icon: Int, says: String, colour: Color, onClick: () -> Unit) =
    Box(
        Modifier.size(46.dp, 40.dp).clickable(interactionSource = null, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), says, Modifier.size(24.dp).background(colour, CircleShape).padding(3.dp), Look.Black)
    }

/**
 * In the place of the folded offer while maps come: a ring that fills with each of them. The one that is on its way counts half, so
 * that there is always something in it. It does not turn, which would draw the screen again all the time.
 */
@Composable
private fun Downloading(maps: Saving.Busy, modifier: Modifier) {
    val rest = MaterialTheme.colorScheme.primaryContainer
    Box(modifier.offset(x = FOLDED).size(46.dp, 40.dp).pointerInput(Unit) { detectTapGestures { } }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(32.dp)) {
            drawCircle(Look.Black)
            val line = Stroke(3.5.dp.toPx())
            inset(line.width / 2) {
                drawCircle(rest, style = line)
                drawArc(Look.Node, startAngle = -90f, sweepAngle = 360 * (maps.done + 0.5f) / maps.all, useCenter = false, style = line)
            }
        }
        Icon(painterResource(R.drawable.ic_download), "Downloading map", Modifier.size(18.dp), Look.Node)
    }
}

/** How far right of the middle the X of the offer is, and what takes its place. */
private val FOLDED = 59.dp

/** Keeps which map was turned down while another page shows. */
private val SheetSaver = Saver<TopoSheet?, String>(save = { it?.fileName }, restore = TopoSheet::fromFileName)

/** Dots that would cover each other on the map. */
private data class Group(val dots: List<Dot>) {
    val at = WorldPoint(dots.sumOf { it.at.east } / dots.size, dots.sumOf { it.at.north } / dots.size)
    val count = dots.sumOf { it.count }
    val opacity = if (dots.all { it.isIdle }) Look.IDLE_OPACITY else 1f
}

/**
 * A node on the map, and with it those at the same spot: [count] nodes in all. It is idle when all of them are.
 *
 * Only what is drawn is in here, so that news that changes nothing on the map does not draw it again.
 */
private data class Dot(
    val num: Int,
    val name: String,
    val count: Int,
    val at: WorldPoint,
    val within: Double?,
    val isOwn: Boolean,
    val isIdle: Boolean,
    val age: String?,
    val course: Float?,
)

/** A waypoint on the map: the newest of the [count] at its spot. */
private data class Mark(val pin: Pin, val at: WorldPoint, val count: Int)

/** What is drawn for the nodes, each kind in the order in which it is drawn. */
private data class Drawn(val groups: List<Group>, val dots: List<Dot>)

private fun Mesh.dotOf(stack: Stack, now: Int): Dot? {
    val node = stack.top
    val fix = node.fix ?: return null
    val isOwn = node === own
    return Dot(
        node.num, node.shortName, stack.members.size, fix.place.toWorld(), fix.within, isOwn,
        isIdle = stack.members.all { member -> member.fix.let { it == null || isIdle(it.time, now) } },
        // The own place is new every few seconds, so its age only matters when that has stopped.
        age = ageText(fix.time, now).takeUnless { isOwn && it == "now" },
        course = courseOf(node)?.degrees?.toFloat(),
    )
}

/** @param reach in metres of the flat world */
private fun List<Dot>.drawn(reach: Double): Drawn {
    val (ownDot, others) = partition { it.isOwn }
    val (alone, together) = groupsOf(others, reach, GROUP_LEAST, size = Dot::count) { it.at }.partition { it.size == 1 }
    // The own dot is never in a group, and is drawn last, so that no other one covers it. Idle ones come first.
    return Drawn(together.map(::Group), alone.flatten().sortedBy { !it.isIdle } + ownDot)
}

@Composable
private fun FieldView(
    field: FieldMap?,
    saved: SavedMaps,
    sheets: Set<TopoSheet>,
    pictures: MutableMap<TopoSheet, PlacedPicture>,
    view: MapView,
    mesh: Mesh,
    stacks: List<Stack>,
    now: Int,
    pins: List<Pin>,
    onOpenNode: (Int) -> Unit,
    onOpenPlace: (Int) -> Unit,
    onOpenPin: (Pin) -> Unit,
    onNewPin: (LatLng) -> Unit,
) = BoxWithConstraints {
    view.size = Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
    // It opens at 150 m, or 490 ft, across, or wider where the map is too rough for that. Worked out again only when the own
    // place becomes known: from then on nobody but the user changes it.
    view.opening = rememberSaveable(mesh.ownFix != null) {
        val centre = view.centre!!
        val finest = field?.takeIf { centre in it.placement }?.scale ?: TopoSheet.around(centre, TopoSheet.FINEST).scale
        minOf(view.size.minDimension / 150.0, 2 * finest / centre.groundScale)
    }

    val toDraw by remember(sheets) { derivedStateOf { view.viewport?.sheetsToDraw(sheets).orEmpty() } }
    LaunchedEffect(toDraw) {
        // Only what is on the screen is kept in memory. The old ones stay until the new ones are there.
        pictures.follow(toDraw, letGo = PlacedPicture::recycle) { sheet ->
            val bytes = try {
                saved.read(sheet)
            } catch (_: IOException) {
                return@follow null
            }
            withContext(Dispatchers.Default) { readPicture(bytes, Bitmap.Config.RGB_565) }?.let { PlacedPicture(it, sheet.placement) }
        }
    }

    val isFieldNear by remember(field) { derivedStateOf { field != null && view.viewport?.mayShow(field.placement) == true } }
    LaunchedEffect(field, isFieldNear) { if (isFieldNear) field?.load() }

    val dots by rememberUpdatedState(remember(stacks, mesh, now) { stacks.mapNotNull { mesh.dotOf(it, now) } })
    val groupReach = with(LocalDensity.current) { GROUP_REACH.toPx() }
    // On a field everybody keeps the own name, however close. Seen from further away, names would only cover each other.
    // It stays the same while the map is dragged, and changes in steps of a tenth while it is zoomed: only then are the groups worked
    // out again, which takes a while with hundreds of nodes.
    val reach by remember {
        derivedStateOf(structuralEqualityPolicy()) {
            val scale = view.viewport?.scale
            if (scale == null || view.size.minDimension / view.zoom < FIELD) 0.0 else 1.1.pow((ln(groupReach / scale) / ln(1.1)).roundToInt())
        }
    }
    val drawn by remember { derivedStateOf { dots.drawn(reach) } }
    // The newest is drawn last, over the others.
    val spotsNow = remember(pins) { pins.spots().asReversed().map { Mark(it.first(), it.first().place!!.toWorld(), it.size) } }
    val marks by rememberUpdatedState(spotsNow)
    val openPin by rememberUpdatedState(onOpenPin)
    val newPin by rememberUpdatedState(onNewPin)
    val feel = LocalHapticFeedback.current
    val text = rememberTextMeasurer(cacheSize = 256) // two for each dot, or it forgets each of them before its next turn
    val layer = rememberGraphicsLayer()
    val onLayer = remember(text, layer) { OnLayer() }

    Canvas(
        Modifier
            .fillMaxSize()
            .semantics {
                val nodes = drawn.dots.sumOf { it.count } + drawn.groups.sumOf { it.count }
                contentDescription = "Map with $nodes nodes in ${drawn.groups.size} groups" +
                    if (marks.isEmpty()) "" else ", waypoints: " + marks.joinToString { it.pin.waypoint.name + if (it.count > 1) " and ${it.count - 1} more" else "" }
            }
            .onRotaryScrollEvent {
                view.turn(it.verticalScrollPixels)
                true
            }
            .requestFocusOnHierarchyActive()
            .focusable()
            .claimTouches() // the watch's button leaves the app
            .pointerInput(Unit) { detectMoves(view::move) }
            .pointerInput(Unit) {
                detectTapGestures(
                    onLongPress = { at ->
                        view.viewport?.let {
                            feel.performHapticFeedback(HapticFeedbackType.LongPress)
                            newPin(it.toWorld(at).toLatLng())
                        }
                    },
                ) { tap ->
                    val shown = view.viewport ?: return@detectTapGestures
                    fun away(at: WorldPoint) = (shown.toScreen(at) - tap).getDistance()
                    val dot = drawn.dots.minByOrNull { away(it.at) }?.takeIf { away(it.at) <= TOUCH_RADIUS.toPx() }
                    val group = drawn.groups.minByOrNull { away(it.at) }?.takeIf { away(it.at) <= TOUCH_RADIUS.toPx() }
                    // The middle of its emoji, which stands on the place.
                    fun away(mark: Mark) = (shown.toScreen(mark.at) - Offset(0f, PIN_HEIGHT.toPx() / 2) - tap).getDistance()
                    val mark = marks.minByOrNull(::away)?.takeIf { away(it) <= TOUCH_RADIUS.toPx() }
                    val nearest = minOf(dot?.let { away(it.at) } ?: Float.MAX_VALUE, group?.let { away(it.at) } ?: Float.MAX_VALUE)
                    when {
                        mark != null && away(mark) < nearest -> openPin(mark.pin)
                        group != null && (dot == null || away(group.at) <= away(dot.at)) -> {
                            // Near enough that the group fills most of the screen, and falls apart.
                            val spread = group.dots.maxOf { hypot(it.at.east - group.at.east, it.at.north - group.at.north) }
                            val fits = size.width * 0.35 / spread
                            view.zoomTo(maxOf(fits, shown.scale * 1.5) / group.at.groundScale)
                            view.chosen = group.at
                        }

                        dot != null -> if (dot.count > 1) onOpenPlace(dot.num) else onOpenNode(dot.num)
                        else -> view.chosen = null
                    }
                }
            },
    ) {
        // Everything that changes with a drag is read here, so that a drag draws again, and builds nothing anew.
        val shown = view.viewport ?: return@Canvas
        val nodes = drawn
        val spots = marks
        toDraw.forEach { sheet -> pictures[sheet]?.let { drawPicture(it, shown) } }
        field?.picture?.let { drawPicture(it, shown) } // the field's own map is the best there is
        // Dragging the map only moves the layer. It is drawn anew when something on it changes, and when it was moved so far that what
        // lies beyond its margin comes into view. Zooming changes it with every step, so then a margin would be of no use.
        val isZooming = onLayer.view?.hasScaleOf(shown) == false
        val isSame = !isZooming && onLayer.nodes === nodes && onLayer.marks === spots
        var moved = onLayer.view?.takeIf { isSame }?.let { shown.toScreen(it.centre) - center } ?: Offset.Zero
        if (!isSame || abs(moved.x) > onLayer.margin || abs(moved.y) > onLayer.margin) {
            val margin = if (isZooming) 0f else size.minDimension / 3
            onLayer.nodes = nodes
            onLayer.marks = spots
            onLayer.view = shown
            onLayer.margin = margin
            // Android may do this again by itself, long after this drawing is over, so nothing of the drawing may be in it.
            layer.record(Density(density, fontScale), layoutDirection, size.toIntSize()) { drawNodes(nodes, spots, shown, margin, text) }
            moved = Offset.Zero
        }
        translate(moved.x, moved.y) { drawLayer(layer) }
    }
}

/** What the layer with the nodes shows, and from where. Not a state: only the drawing looks at it, and nothing follows from a change. */
private class OnLayer {
    var nodes: Drawn? = null
    var marks: List<Mark>? = null
    var view: Viewport? = null
    var margin = 0f
}

/** The scale is worked out anew for each step of a drag, with a tiny difference each time. */
private fun Viewport.hasScaleOf(other: Viewport) = size == other.size && abs(scale / other.scale - 1) < 1e-6

/** @param margin how far beyond the edges of the screen it has to be complete */
private fun DrawScope.drawNodes(nodes: Drawn, marks: List<Mark>, view: Viewport, margin: Float, text: TextMeasurer) {
    val (groups, dots) = nodes
    val reach = margin + NAME_HEIGHT.toPx() // more than any dot, group or emoji needs
    val (wide, high) = -reach..size.width + reach to -reach..size.height + reach
    fun isNear(at: Offset) = at.x in wide && at.y in high
    val places = dots.map { view.toScreen(it.at) }
    dots.forEachIndexed { i, dot -> drawWithin(dot, places[i], if (dot.isOwn) Look.Own else Look.Node, view, margin) }
    marks.forEach { mark ->
        val at = view.toScreen(mark.at)
        if (at.x in -margin - NAME_REACH.toPx()..size.width + reach && at.y in high) drawMark(mark, at, text)
    }
    // The names first, so that none covers a dot or a group.
    dots.forEachIndexed { i, dot ->
        // To the right of its dot, so a dot beyond the left edge can still show a part of its name.
        if (places[i].x in -margin - NAME_REACH.toPx()..size.width + margin && places[i].y in high) drawName(dot, places[i], text)
    }
    groups.forEach { group -> view.toScreen(group.at).let { if (isNear(it)) drawGroup(group, it, text) } }
    dots.forEachIndexed { i, dot -> if (isNear(places[i])) drawDot(dot, places[i]) }
}

/**
 * Tells of every move of one or more fingers: where their middle came from and went to, and how much further apart they are.
 * The number of fingers is the most there were since the first one touched: they never leave the screen all at once, and the last
 * one is not meant to drag anything.
 */
private suspend fun PointerInputScope.detectMoves(
    onMove: (from: Offset, to: Offset, times: Float, fingers: Int) -> Unit,
) = awaitEachGesture {
    awaitFirstDown(requireUnconsumed = false)
    var fingers = 1
    var isMove = false
    var moved = Offset.Zero
    var spread = 0f
    do {
        val event = awaitPointerEvent()
        fingers = maxOf(fingers, event.changes.count { it.pressed })
        val by = event.calculatePan()
        val times = event.calculateZoom()
        if (!isMove) {
            // A finger is never quite still, so a tap becomes a move only after a little way.
            moved += by
            spread += abs(times - 1) * event.calculateCentroidSize(useCurrent = false)
            isMove = moved.getDistance() > viewConfiguration.touchSlop || spread > viewConfiguration.touchSlop
        }
        val to = event.calculateCentroid()
        if (isMove && to != Offset.Unspecified) {
            if (by != Offset.Zero || times != 1f) onMove(to - by, to, times, fingers)
            event.changes.forEach { it.consume() }
        }
    } while (event.changes.any { it.pressed })
}

private fun DrawScope.drawPicture(map: PlacedPicture, view: Viewport) {
    val picture = map.picture
    val middle = view.toScreen(map.placement.middle)
    withTransform({
        // Read from the last line up: a pixel of the picture gets its size on the screen, is turned, and gets its place.
        translate(middle.x, middle.y)
        rotate(map.placement.clockwiseDegrees, pivot = Offset.Zero)
        scale(
            (map.placement.width / picture.width * view.scale).toFloat(),
            (map.placement.height / picture.height * view.scale).toFloat(),
            pivot = Offset.Zero,
        )
    }) {
        val brightness = Look.PICTURE_BRIGHTNESS
        drawImage(
            picture,
            topLeft = Offset(-picture.width / 2f, -picture.height / 2f),
            colorFilter = ColorFilter.tint(Color(brightness, brightness, brightness), BlendMode.Modulate),
        )
    }
}

/** The circle that a node is somewhere in, when it shares only an approximate place. */
private fun DrawScope.drawWithin(dot: Dot, at: Offset, colour: Color, view: Viewport, margin: Float) {
    val within = dot.within ?: return
    val radius = (within / dot.at.groundScale * view.scale).toFloat()
    val reach = radius + margin
    if (at.x !in -reach..size.width + reach || at.y !in -reach..size.height + reach) return
    drawCircle(colour, radius, at, 0.12f * dot.opacity)
    drawCircle(colour, radius, at, 0.6f * dot.opacity, Stroke(1.dp.toPx()))
}

/** A waypoint: its emoji stands on the place, with the name next to it, and how many there are when it is not alone. */
private fun DrawScope.drawMark(mark: Mark, at: Offset, text: TextMeasurer) {
    val emoji = text.measure(mark.pin.emoji, PIN_STYLE, maxLines = 1)
    val corner = at - Offset(emoji.size.width / 2f, emoji.size.height.toFloat())
    val title = mark.pin.waypoint.name
    if (title.isNotBlank() || mark.count > 1) {
        val room = Constraints(maxWidth = PIN_NAME.roundToPx())
        val name = text.measure(title, NAME_STYLE, overflow = TextOverflow.Ellipsis, maxLines = 1, constraints = room)
        val count = text.countOf(mark.count)
        val margin = 4.dp.toPx()
        val plate = corner + Offset(emoji.size.width.toFloat(), (emoji.size.height - name.size.height) / 2f)
        val width = name.size.width + if (count != null) margin + badgeWidth(count) else 0f
        drawRoundRect(Look.Ground, plate, Size(width + 2 * margin, name.size.height.toFloat()), CornerRadius(margin))
        drawText(name, Look.Text, plate + Offset(margin, 0f))
        if (count != null) drawBadge(count, plate + Offset(2 * margin + name.size.width, (name.size.height - COUNT_HEIGHT.toPx()) / 2))
    }
    drawText(emoji, Look.Text, corner)
}

/** How many nodes there are around this place. */
private fun DrawScope.drawGroup(group: Group, at: Offset, text: TextMeasurer) {
    val count = text.measure(group.count.toString(), GROUP_STYLE, maxLines = 1)
    val radius = maxOf(13.dp.toPx(), count.size.width / 2 + 6.dp.toPx())
    drawCircle(Look.Black, radius, at, group.opacity)
    drawCircle(Look.Node, radius, at, group.opacity, Stroke(2.dp.toPx()))
    drawText(count, Look.Text, at - Offset(count.size.width / 2f, count.size.height / 2f), group.opacity)
}

private val Dot.opacity get() = if (isIdle) Look.IDLE_OPACITY else 1f

private fun DrawScope.drawDot(dot: Dot, at: Offset) {
    val edge = DOT_EDGE.toPx()
    val radius = DOT_RADIUS.toPx()
    // A ring around the dot, not a larger dot under it, which would show through an idle one.
    drawCircle(if (dot.isOwn) Look.Text else Look.Ground, radius + edge / 2, at, dot.opacity, Stroke(edge))
    drawCircle(if (dot.isOwn) Look.Own else Look.Node, radius, at, dot.opacity)
    if (dot.course != null) {
        // A point on the ring, towards where the node is moving. The map has north up.
        val tip = radius + edge + ARROW.toPx()
        val foot = radius + edge / 2
        val half = radius * 0.75f
        val arrow = Path().apply {
            moveTo(at.x, at.y - tip)
            lineTo(at.x + half, at.y - foot)
            lineTo(at.x - half, at.y - foot)
            close()
        }
        rotate(dot.course, at) {
            drawPath(arrow, Look.Ground, dot.opacity, Stroke(2.dp.toPx())) // or it would be lost on a bright map
            drawPath(arrow, Look.Text, dot.opacity)
        }
    }
}

/** The short name, how many there are at this spot when it is not one alone, and under it a clock and the age of the position. */
private fun DrawScope.drawName(dot: Dot, at: Offset, text: TextMeasurer) {
    val name = text.measure(dot.name, NAME_STYLE, maxLines = 1)
    val age = dot.age?.let { text.measure(it, AGE_STYLE, maxLines = 1) }
    val margin = 4.dp.toPx()
    val clock = 4.dp.toPx() // its radius
    val clockSpace = 2 * clock + 3.dp.toPx()
    val count = text.countOf(dot.count)
    val nameWidth = name.size.width + if (count != null) margin + badgeWidth(count) else 0f
    val width = maxOf(nameWidth, if (age != null) clockSpace + age.size.width else 0f)
    val height = name.size.height + (age?.size?.height ?: 0)
    val corner = Offset(at.x + (DOT_RADIUS + DOT_EDGE + 2.dp + if (dot.course != null) ARROW else 0.dp).toPx(), at.y - height / 2f)

    drawRoundRect(Look.Ground, corner, Size(width + 2 * margin, height.toFloat()), CornerRadius(margin), alpha = dot.opacity)
    drawText(name, Look.Text, corner + Offset(margin, 0f), dot.opacity)
    if (count != null) {
        drawBadge(count, corner + Offset(2 * margin + name.size.width, (name.size.height - COUNT_HEIGHT.toPx()) / 2), dot.opacity)
    }
    if (age != null) {
        val line = corner + Offset(margin, name.size.height.toFloat())
        val middle = line + Offset(clock, age.size.height / 2f)
        val thin = Stroke(1.dp.toPx())
        drawCircle(Look.Text, clock - thin.width / 2, middle, dot.opacity, thin)
        drawLine(Look.Text, middle, middle - Offset(0f, clock * 0.6f), thin.width, alpha = dot.opacity)
        drawLine(Look.Text, middle, middle + Offset(clock * 0.5f, 0f), thin.width, alpha = dot.opacity)
        drawText(age, Look.Text, line + Offset(clockSpace, 0f), dot.opacity)
    }
}

/** How many there are at one spot, or null for one alone. */
private fun TextMeasurer.countOf(count: Int) = if (count > 1) measure(count.toString(), COUNT_STYLE, maxLines = 1) else null

private fun DrawScope.badgeWidth(count: TextLayoutResult) = maxOf(COUNT_HEIGHT.toPx(), count.size.width + 8.dp.toPx())

private fun DrawScope.drawBadge(count: TextLayoutResult, corner: Offset, opacity: Float = 1f) {
    val size = Size(badgeWidth(count), COUNT_HEIGHT.toPx())
    drawRoundRect(Look.Node, corner, size, CornerRadius(size.height / 2), alpha = opacity)
    drawText(count, Look.Ground, corner + Offset((size.width - count.size.width) / 2, (size.height - count.size.height) / 2), opacity)
}

private val PIN_STYLE = TextStyle(fontSize = 18.sp)
private val PIN_HEIGHT = 22.dp
private val PIN_NAME = 90.dp
private val NAME_STYLE = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold)
private val AGE_STYLE = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
private val COUNT_STYLE = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold)
private val COUNT_HEIGHT = 14.dp
private val GROUP_STYLE = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold)

/** The official Android app takes ten within 50 pixels. On a watch, names cover each other sooner. */
private const val GROUP_LEAST = 4
private val GROUP_REACH = 36.dp

/** In metres from side to side of the screen. */
private const val FIELD = 500

private val DOT_RADIUS = 7.dp
private val DOT_EDGE = 3.dp
private val ARROW = 7.dp

/** How far the longest name can reach from its dot. */
private val NAME_REACH = 120.dp
private val NAME_HEIGHT = 40.dp

/** A finger covers a dot, so a tap this near to one is meant for it. */
private val TOUCH_RADIUS = 24.dp
