// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CompactButton
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import io.github.thecoolestname36.meshnode.map.Missing
import io.github.thecoolestname36.meshnode.map.PlacedPicture
import io.github.thecoolestname36.meshnode.map.SavedMaps
import io.github.thecoolestname36.meshnode.map.SavedMaps.Saving
import io.github.thecoolestname36.meshnode.map.TopoSheet
import io.github.thecoolestname36.meshnode.map.Viewport
import io.github.thecoolestname36.meshnode.map.WorldPoint
import io.github.thecoolestname36.meshnode.map.bestLevel
import io.github.thecoolestname36.meshnode.map.follow
import io.github.thecoolestname36.meshnode.map.groupsOf
import io.github.thecoolestname36.meshnode.map.missingAt
import io.github.thecoolestname36.meshnode.map.readPicture
import io.github.thecoolestname36.meshnode.map.sheetsToDraw
import io.github.thecoolestname36.meshnode.map.toWorld
import io.github.thecoolestname36.meshnode.radio.Link
import io.github.thecoolestname36.meshnode.radio.MaxAge
import io.github.thecoolestname36.meshnode.radio.Mesh
import io.github.thecoolestname36.meshnode.radio.Stack
import io.github.thecoolestname36.meshnode.radio.onMap
import io.github.thecoolestname36.meshnode.radio.stacks
import java.io.IOException
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Where everybody is. The bezel or two fingers zoom, and one finger moves the map. */
@Composable
fun MapScreen(
    state: MapState,
    saved: SavedMaps,
    mesh: Mesh,
    hiddenChannels: Set<Int>,
    maxAge: MaxAge,
    now: Int,
    unread: Int,
    onOpenNode: (Int) -> Unit,
    /** For nodes at the same spot, given one of them. */
    onOpenPlace: (Int) -> Unit,
    onOpenNodes: () -> Unit,
    onOpenChat: () -> Unit,
    onSaveMap: (WorldPoint) -> Unit,
) {
    val sheets by saved.sheets.collectAsStateWithLifecycle()
    val saving by saved.saving.collectAsStateWithLifecycle()
    val field = (state as? MapState.Ready)?.map
    val own = mesh.own?.fix?.place?.toWorld()

    // Null follows the own dot; as long as its place is not known, that is the middle of the built-in map.
    var chosen by rememberSaveable(stateSaver = WorldPointSaver) { mutableStateOf<WorldPoint?>(null) }
    val centre = chosen ?: own ?: field?.placement?.middle
    val isOnField = centre != null && field != null && centre in field.placement
    val hasMap = isOnField || centre != null && sheets.any { it.level == TopoSheet.FINEST && centre in it.placement }
    var bestLevel by remember { mutableStateOf<Int?>(null) } // of the sheets, for how near the map is now
    var asked by rememberSaveable { mutableStateOf(false) }

    ScreenScaffold {
        Box(Modifier.fillMaxSize().background(Look.Ground)) {
            if (centre != null && state != MapState.Loading) {
                FieldView(
                    field, saved, sheets, centre,
                    follows = chosen == null,
                    onCentre = { chosen = it },
                    onBestLevel = { bestLevel = it },
                    mesh,
                    stacks = remember(mesh, hiddenChannels, maxAge, now) { mesh.stacks(mesh.onMap(hiddenChannels, maxAge, now)) },
                    now, onOpenNode, onOpenPlace,
                )
            }
            val line = when {
                saving == Saving.Busy -> "Downloading map"
                saving == Saving.Failed -> "Download failed"
                state is MapState.Unreadable -> "Can't read the map"
                mesh.link == Link.Connecting -> "Connecting to radio"
                mesh.link == Link.NotConnected -> "Radio not connected"
                else -> null
            }
            if (line != null) {
                Text(
                    line,
                    Modifier.align(Alignment.TopCenter).padding(top = 32.dp).background(Look.Ground, CircleShape)
                        .padding(horizontal = 10.dp, vertical = 2.dp),
                    color = Look.Warning,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            Column(Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                val best = bestLevel
                val missing = if (centre == null || best == null || isOnField) Missing.Nothing else sheets.missingAt(centre, best)
                if (centre != null && missing != Missing.Nothing && saving != Saving.Busy) {
                    // Often a rougher map is there already, and looks blurred from this near.
                    MapButton(if (missing == Missing.FinerMap) "Download detailed map" else "Download map", { onSaveMap(centre) })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    MapButton("Chat", onOpenChat, badge = unread)
                    MapButton("Nodes", onOpenNodes)
                }
            }
        }
    }

    // Once each time the app is opened, when it knows where it is.
    AlertDialog(
        visible = own != null && state != MapState.Loading && !hasMap && !asked && chosen == null && saving != Saving.Busy,
        onDismissRequest = { asked = true },
        title = { Text("Download a map of this area?") },
        text = { Text("Up to 5 MB. It then works offline.", textAlign = TextAlign.Center) },
        confirmButton = {
            AlertDialogDefaults.ConfirmButton(onClick = {
                asked = true
                centre?.let(onSaveMap)
            })
        },
    )
}

@Composable
private fun MapButton(text: String, onClick: () -> Unit, badge: Int = 0) = CompactButton(
    onClick = onClick,
    colors = ButtonDefaults.buttonColors(containerColor = Look.Black, contentColor = Look.Text),
    border = Look.Outline,
) {
    Text(text)
    if (badge > 0) {
        // How many are new, set apart like on a phone: "Chat 20" read as the name of a chat.
        Text(
            if (badge > 99) "99+" else badge.toString(),
            Modifier.padding(start = 6.dp).background(Look.Node, CircleShape).defaultMinSize(minWidth = 20.dp)
                .padding(horizontal = 5.dp, vertical = 1.dp).semantics { contentDescription = "$badge new" },
            color = Look.Ground,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

private val WorldPointSaver = listSaver<WorldPoint?, Double>(
    save = { point -> point?.let { listOf(it.east, it.north) }.orEmpty() },
    restore = { if (it.isEmpty()) null else WorldPoint(it[0], it[1]) },
)

/** Dots that would cover each other on the map. */
private class Group(val dots: List<Dot>) {
    val at = WorldPoint(dots.sumOf { it.at.east } / dots.size, dots.sumOf { it.at.north } / dots.size)
    val count = dots.sumOf { it.count }
    val opacity = if (dots.all { it.isIdle }) Look.IDLE_OPACITY else 1f
}

/** A node on the map, and with it those at the same spot: [count] nodes in all. It is idle when all of them are. */
private class Dot(stack: Stack, val at: WorldPoint, val isOwn: Boolean, val isIdle: Boolean, val age: String?, val course: Float?) {
    val node = stack.top
    val count = stack.members.size
}

@Composable
private fun FieldView(
    field: PlacedPicture?,
    saved: SavedMaps,
    sheets: Set<TopoSheet>,
    centre: WorldPoint,
    follows: Boolean,
    onCentre: (WorldPoint?) -> Unit,
    onBestLevel: (Int) -> Unit,
    mesh: Mesh,
    stacks: List<Stack>,
    now: Int,
    onOpenNode: (Int) -> Unit,
    onOpenPlace: (Int) -> Unit,
) = BoxWithConstraints {
    val size = Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
    // Pixels for each metre on the ground. It opens at 150 m, or 490 ft, across, or wider where the map is too rough for that.
    val finest = field?.takeIf { centre in it.placement }?.scale ?: TopoSheet.around(centre, TopoSheet.FINEST).scale
    // Worked out again only when the own place becomes known: from then on nobody but the user changes it.
    val opening = rememberSaveable(mesh.own?.fix != null) { minOf(size.minDimension / 150.0, 2 * finest / centre.groundScale) }
    var zoomed by rememberSaveable { mutableStateOf<Double?>(null) }
    val zoom = zoomed ?: opening
    val view = Viewport(centre, zoom * centre.groundScale, size)
    val zooms = size.minDimension.toDouble().let { across -> across / FARTHEST..across / NEAREST }
    fun zoomTo(pixelsPerMetre: Double) {
        zoomed = pixelsPerMetre.coerceIn(zooms)
    }

    val toDraw = view.sheetsToDraw(sheets)
    val bestLevel = view.bestLevel()
    LaunchedEffect(bestLevel) { onBestLevel(bestLevel) }
    val pictures = remember { mutableStateMapOf<TopoSheet, PlacedPicture>() }
    LaunchedEffect(toDraw) {
        // Only what is on the screen is kept in memory. The old ones stay until the new ones are there.
        pictures.follow(toDraw) { sheet ->
            val bytes = try {
                saved.read(sheet)
            } catch (_: IOException) {
                return@follow null
            }
            withContext(Dispatchers.Default) { readPicture(bytes, Bitmap.Config.RGB_565) }?.let { PlacedPicture(it, sheet.placement) }
        }
    }

    val own = mesh.own
    val all = stacks.mapNotNull { stack ->
        val fix = stack.top.fix ?: return@mapNotNull null
        val isOwn = stack.top === own
        // The own place is new every few seconds, so its age only matters when that has stopped.
        val age = ageText(fix.time, now).takeUnless { isOwn && it == "now" }
        val isIdle = stack.members.all { node -> node.fix.let { it == null || isIdle(it.time, now) } }
        Dot(stack, fix.place.toWorld(), isOwn, isIdle, age, mesh.courseOf(stack.top)?.degrees?.toFloat())
    }
    // On a field everybody keeps the own name, however close. Seen from further away, names would only cover each other.
    val reach = if (size.minDimension / zoom < FIELD) 0.0 else with(LocalDensity.current) { GROUP_REACH.toPx() } / view.scale
    val (ownDot, others) = all.partition { it.isOwn }
    val (alone, together) = groupsOf(others, reach, GROUP_LEAST, size = Dot::count) { it.at }.partition { it.size == 1 }
    val groups = together.map(::Group)
    // The own dot is never in a group, and is drawn last, so that no other one covers it. Idle ones come first.
    val dots = alone.flatten().sortedBy { !it.isIdle } + ownDot

    val latestView by rememberUpdatedState(view)
    val latestDots by rememberUpdatedState(dots)
    val latestGroups by rememberUpdatedState(groups)
    val latestFollows by rememberUpdatedState(follows)
    val text = rememberTextMeasurer(cacheSize = 256) // two for each dot, or it forgets each of them before its next turn
    val window = LocalView.current

    Canvas(
        Modifier
            .fillMaxSize()
            .semantics {
                val nodes = dots.sumOf { it.count } + groups.sumOf { it.count }
                contentDescription = "Map with $nodes nodes in ${groups.size} groups"
            }
            .onRotaryScrollEvent {
                // Clockwise, which moves a list down, makes the map larger.
                zoomTo(latestView.scale * exp(it.verticalScrollPixels / ZOOM_PIXELS) / latestView.centre.groundScale)
                true
            }
            .requestFocusOnHierarchyActive()
            .focusable()
            .pointerInput(Unit) {
                awaitEachGesture {
                    // Android closes the app on a swipe to the right, and now and then sees one in a drag of the map before
                    // the map does. So a touch belongs to the map from its start. The watch's button leaves the app.
                    awaitFirstDown(requireUnconsumed = false)
                    window.parent?.requestDisallowInterceptTouchEvent(true)
                }
            }
            .pointerInput(Unit) {
                detectMoves { from, to, times, fingers ->
                    val ground = latestView.centre.groundScale
                    val now = latestView.moved(from, to, times.toDouble(), zooms.start * ground..zooms.endInclusive * ground)
                    zoomTo(now.scale / now.centre.groundScale)
                    // Two fingers only zoom while the map follows the own dot, so that it goes on doing that.
                    if (fingers == 1 || !latestFollows) onCentre(now.centre)
                }
            }
            .pointerInput(Unit) {
                detectTapGestures { tap ->
                    fun away(at: WorldPoint) = (latestView.toScreen(at) - tap).getDistance()
                    val dot = latestDots.minByOrNull { away(it.at) }?.takeIf { away(it.at) <= TOUCH_RADIUS.toPx() }
                    val group = latestGroups.minByOrNull { away(it.at) }?.takeIf { away(it.at) <= TOUCH_RADIUS.toPx() }
                    when {
                        group != null && (dot == null || away(group.at) <= away(dot.at)) -> {
                            // Near enough that the group fills most of the screen, and falls apart.
                            val spread = group.dots.maxOf { hypot(it.at.east - group.at.east, it.at.north - group.at.north) }
                            val fits = size.width * 0.35 / spread
                            zoomTo(maxOf(fits, latestView.scale * 1.5) / group.at.groundScale)
                            onCentre(group.at)
                        }

                        dot != null -> if (dot.count > 1) onOpenPlace(dot.node.num) else onOpenNode(dot.node.num)
                        else -> onCentre(null)
                    }
                }
            },
    ) {
        toDraw.forEach { sheet -> pictures[sheet]?.let { drawPicture(it, view) } }
        if (field != null) drawPicture(field, view) // the field's own map is the best there is
        dots.forEach { drawWithin(it, if (it.isOwn) Look.Own else Look.Node, view) }
        // The names first, so that none covers a dot or a group.
        dots.forEach { dot ->
            val at = view.toScreen(dot.at)
            // To the right of its dot, so a dot beyond the left edge can still show a part of its name.
            val isNear = at.x in -NAME_REACH.toPx()..size.width && at.y in -NAME_HEIGHT.toPx()..size.height + NAME_HEIGHT.toPx()
            if (isNear) drawName(dot, at, text)
        }
        groups.forEach { drawGroup(it, view.toScreen(it.at), text) }
        dots.forEach { drawDot(it, view.toScreen(it.at)) }
    }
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
private fun DrawScope.drawWithin(dot: Dot, colour: Color, view: Viewport) {
    val within = dot.node.fix?.within ?: return
    val radius = (within / dot.at.groundScale * view.scale).toFloat()
    val at = view.toScreen(dot.at)
    drawCircle(colour, radius, at, 0.12f * dot.opacity)
    drawCircle(colour, radius, at, 0.6f * dot.opacity, Stroke(1.dp.toPx()))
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
    val name = text.measure(dot.node.shortName, NAME_STYLE, maxLines = 1)
    val age = dot.age?.let { text.measure(it, AGE_STYLE, maxLines = 1) }
    val margin = 4.dp.toPx()
    val clock = 4.dp.toPx() // its radius
    val clockSpace = 2 * clock + 3.dp.toPx()
    val count = if (dot.count > 1) text.measure(dot.count.toString(), COUNT_STYLE, maxLines = 1) else null
    val countHeight = COUNT_HEIGHT.toPx()
    val countWidth = if (count != null) maxOf(countHeight, count.size.width + 2 * margin) else 0f
    val nameWidth = name.size.width + if (count != null) margin + countWidth else 0f
    val width = maxOf(nameWidth, if (age != null) clockSpace + age.size.width else 0f)
    val height = name.size.height + (age?.size?.height ?: 0)
    val corner = Offset(at.x + (DOT_RADIUS + DOT_EDGE + 2.dp + if (dot.course != null) ARROW else 0.dp).toPx(), at.y - height / 2f)

    drawRoundRect(Look.Ground, corner, Size(width + 2 * margin, height.toFloat()), CornerRadius(margin), alpha = dot.opacity)
    drawText(name, Look.Text, corner + Offset(margin, 0f), dot.opacity)
    if (count != null) {
        val badge = corner + Offset(2 * margin + name.size.width, (name.size.height - countHeight) / 2)
        drawRoundRect(Look.Node, badge, Size(countWidth, countHeight), CornerRadius(countHeight / 2), alpha = dot.opacity)
        val middle = Offset((countWidth - count.size.width) / 2, (countHeight - count.size.height) / 2)
        drawText(count, Look.Ground, badge + middle, dot.opacity)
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

/** How far the bezel turns to make the map about 2.7 times as large. */
private const val ZOOM_PIXELS = 500f

/** How many metres of the ground the screen can show from side to side: 66 ft to 62 miles. */
private const val NEAREST = 20
private const val FARTHEST = 100_000
