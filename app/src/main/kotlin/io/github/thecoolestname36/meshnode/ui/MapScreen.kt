// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CompactButton
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import io.github.thecoolestname36.meshnode.map.FieldMap
import io.github.thecoolestname36.meshnode.map.FieldPoint
import io.github.thecoolestname36.meshnode.map.Viewport
import io.github.thecoolestname36.meshnode.map.contains
import io.github.thecoolestname36.meshnode.map.wholePicture
import io.github.thecoolestname36.meshnode.radio.Link
import io.github.thecoolestname36.meshnode.radio.Mesh
import io.github.thecoolestname36.meshnode.radio.Node
import io.github.thecoolestname36.meshnode.radio.shown
import kotlin.math.exp

/** Where everybody is. The bezel zooms and a finger moves the map. */
@Composable
fun MapScreen(
    state: MapState,
    mesh: Mesh,
    hiddenChannels: Set<Int>,
    now: Int,
    onOpenNode: (Int) -> Unit,
    onOpenNodes: () -> Unit,
) {
    ScreenScaffold {
        Box(Modifier.fillMaxSize().background(Look.Ground)) {
            if (state is MapState.Ready) FieldView(state.map, mesh, mesh.shown(hiddenChannels), now, onOpenNode)
            val line = when {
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
            CompactButton(
                onClick = onOpenNodes,
                modifier = Modifier.align(Alignment.BottomCenter),
                colors = ButtonDefaults.buttonColors(containerColor = Look.Ground, contentColor = Look.Text),
            ) { Text("Nodes") }
        }
    }
}

/** A node on the map. */
private class Dot(val node: Node, val at: FieldPoint, val isOwn: Boolean, val isIdle: Boolean, val age: String?)

@Composable
private fun FieldView(map: FieldMap, mesh: Mesh, others: List<Node>, now: Int, onOpenNode: (Int) -> Unit) = BoxWithConstraints {
    val size = Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
    val placement = map.placement
    val farthest = placement.wholePicture(size.minDimension)
    val nearest = size.minDimension / 20 // 20 m, or 66 ft, across
    // It opens at 150 m, or 490 ft, across, or wider when the picture is too coarse to be read at that size.
    val pictureScale = (map.picture.width / placement.widthMetres).toFloat()
    val atFirst = minOf(size.minDimension / 150, 2 * pictureScale)
    var zoom by remember { mutableFloatStateOf(atFirst.coerceIn(farthest, maxOf(farthest, nearest))) }

    val own = mesh.own
    val ownPoint = own?.fix?.let { placement.toField(it.place) }
    // Null follows the own dot, as long as it is on the picture; without one it is the middle of the picture.
    var chosen by remember { mutableStateOf<FieldPoint?>(null) }
    val view = Viewport(chosen ?: ownPoint?.takeIf { it in placement } ?: FieldPoint(0.0, 0.0), zoom, size)

    fun dot(node: Node): Dot? {
        val fix = node.fix ?: return null
        // The own place is new every few seconds, so its age only matters when that has stopped.
        val age = ageText(fix.time, now).takeUnless { node === own && it == "now" }
        return Dot(node, placement.toField(fix.place), node === own, isIdle(fix.time, now), age)
    }
    // The own dot is drawn last, so that no other one covers it. Idle ones come first.
    val dots = others.mapNotNull(::dot).sortedBy { !it.isIdle } + listOfNotNull(own?.let(::dot))

    val latestView by rememberUpdatedState(view)
    val latestDots by rememberUpdatedState(dots)
    val latestOwnPoint by rememberUpdatedState(ownPoint)
    val text = rememberTextMeasurer(cacheSize = 64)

    Canvas(
        Modifier
            .fillMaxSize()
            .semantics { contentDescription = "Map with ${dots.size} nodes" }
            .onRotaryScrollEvent {
                // Clockwise, which moves a list down, makes the map larger.
                zoom = (zoom * exp(it.verticalScrollPixels / ZOOM_PIXELS)).coerceIn(farthest, maxOf(farthest, nearest))
                true
            }
            .requestFocusOnHierarchyActive()
            .focusable()
            .pointerInput(Unit) {
                detectDragGestures { change, by ->
                    change.consume()
                    chosen = latestView.dragged(by)
                }
            }
            .pointerInput(Unit) {
                detectTapGestures { tap ->
                    val touched = latestDots.minByOrNull { (latestView.toScreen(it.at) - tap).getDistance() }
                        ?.takeIf { (latestView.toScreen(it.at) - tap).getDistance() <= TOUCH_RADIUS.toPx() }
                    if (touched != null) {
                        onOpenNode(touched.node.num)
                    } else {
                        chosen = latestOwnPoint?.takeIf { it !in placement } // on the picture, null follows it
                    }
                }
            },
    ) {
        drawPicture(map, view)
        // Two rounds, so that no name covers a dot.
        dots.forEach { drawName(it, view.toScreen(it.at), text) }
        dots.forEach { drawDot(it, view.toScreen(it.at)) }
    }
}

private fun DrawScope.drawPicture(map: FieldMap, view: Viewport) {
    val picture = map.picture
    val middle = view.toScreen(FieldPoint(0.0, 0.0))
    withTransform({
        // Read from the last line up: a pixel of the picture becomes metres, is turned, and gets its place on the screen.
        translate(middle.x, middle.y)
        scale(view.pixelsPerMetre, view.pixelsPerMetre, pivot = Offset.Zero)
        rotate(map.placement.clockwiseDegrees, pivot = Offset.Zero)
        scale(
            (map.placement.widthMetres / picture.width).toFloat(),
            (map.placement.heightMetres / picture.height).toFloat(),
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

private val Dot.opacity get() = if (isIdle) Look.IDLE_OPACITY else 1f

private fun DrawScope.drawDot(dot: Dot, at: Offset) {
    val edge = DOT_EDGE.toPx()
    val radius = DOT_RADIUS.toPx()
    // A ring around the dot, not a larger dot under it, which would show through an idle one.
    drawCircle(if (dot.isOwn) Color.White else Look.Ground, radius + edge / 2, at, dot.opacity, Stroke(edge))
    drawCircle(if (dot.isOwn) Look.Own else Look.Node, radius, at, dot.opacity)
}

/** The short name, and under it a clock and the age of the position. */
private fun DrawScope.drawName(dot: Dot, at: Offset, text: TextMeasurer) {
    val name = text.measure(dot.node.shortName, NAME_STYLE, maxLines = 1)
    val age = dot.age?.let { text.measure(it, AGE_STYLE, maxLines = 1) }
    val margin = 4.dp.toPx()
    val clock = 4.dp.toPx() // its radius
    val clockSpace = 2 * clock + 3.dp.toPx()
    val width = maxOf(name.size.width.toFloat(), if (age != null) clockSpace + age.size.width else 0f)
    val height = name.size.height + (age?.size?.height ?: 0)
    val corner = Offset(at.x + (DOT_RADIUS + DOT_EDGE + 2.dp).toPx(), at.y - height / 2f)

    drawRoundRect(Look.Ground, corner, Size(width + 2 * margin, height.toFloat()), CornerRadius(margin), alpha = dot.opacity)
    drawText(name, Look.Text, corner + Offset(margin, 0f), dot.opacity)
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
private val DOT_RADIUS = 7.dp
private val DOT_EDGE = 3.dp

/** A finger covers a dot, so a tap this near to one is meant for it. */
private val TOUCH_RADIUS = 24.dp

/** How far the bezel turns to make the map about 2.7 times as large. */
private const val ZOOM_PIXELS = 500f
