// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.map

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import kotlin.math.exp

/**
 * What the map shows, and how the user moves it.
 *
 * Fingers and the bezel can be faster than the screen is drawn, so each step starts from where the one before ended, not from
 * what was drawn last. Only the drawing should read [viewport]: whatever is built from it is built again for every step.
 */
@Stable
class MapView(chosen: WorldPoint? = null, zoomed: Double? = null) {
    /** The middle that the user chose, or null to follow [home]. */
    var chosen by mutableStateOf(chosen)

    /** The own place. As long as that is not known, it is the middle of the built-in map. */
    var home by mutableStateOf<WorldPoint?>(null)

    /** Of the screen, in pixels. */
    var size by mutableStateOf(Size.Zero)

    /** The [zoom] until the user chooses one. */
    var opening by mutableDoubleStateOf(1.0)
    private var zoomed by mutableStateOf(zoomed)

    val centre get() = chosen ?: home

    /** Pixels for each metre on the ground. */
    val zoom get() = zoomed ?: opening

    /** Null as long as there is no place to show, or no screen to show it on. */
    val viewport get() = centre?.takeUnless { size.isEmpty() }?.let { Viewport(it, zoom * it.groundScale, size) }

    private val zooms get() = size.minDimension.toDouble().let { across -> across / FARTHEST..across / NEAREST }

    /** Clockwise, which moves a list down, makes the map larger. */
    fun turn(pixels: Float) = zoomTo(zoom * exp(pixels / ZOOM_PIXELS))

    fun zoomTo(pixelsPerMetre: Double) {
        zoomed = pixelsPerMetre.coerceIn(zooms)
    }

    /** Moves what is under [from] to [to], and makes the map [times] as large. */
    fun move(from: Offset, to: Offset, times: Float, fingers: Int) {
        val view = viewport ?: return
        val ground = view.centre.groundScale
        val now = view.moved(from, to, times.toDouble(), zooms.start * ground..zooms.endInclusive * ground)
        zoomTo(now.scale / now.centre.groundScale)
        // Two fingers only zoom while the map follows the own dot, so that it goes on doing that.
        if (fingers == 1 || chosen != null) chosen = now.centre
    }

    companion object {
        /** So that it is the same after Android built the app anew. */
        val Saver = listSaver<MapView, Double?>(
            save = { listOf(it.chosen?.east, it.chosen?.north, it.zoomed) },
            restore = { (east, north, zoomed) -> MapView(if (east != null && north != null) WorldPoint(east, north) else null, zoomed) },
        )
    }
}

/** How far the bezel turns to make the map about 2.7 times as large. */
private const val ZOOM_PIXELS = 500f

/** How many metres of the ground the screen can show from side to side: 66 ft to 62 miles. */
private const val NEAREST = 20
private const val FARTHEST = 100_000
