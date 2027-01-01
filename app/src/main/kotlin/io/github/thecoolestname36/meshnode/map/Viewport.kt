// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.map

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import kotlin.math.hypot

/** The part of the world that a screen of [size] pixels shows, with [scale] pixels for each metre of [WorldPoint]. */
data class Viewport(val centre: WorldPoint, val scale: Double, val size: Size) {

    fun toScreen(point: WorldPoint) = Offset(
        x = size.width / 2 + ((point.east - centre.east) * scale).toFloat(),
        y = size.height / 2 - ((point.north - centre.north) * scale).toFloat(),
    )

    fun toWorld(at: Offset) = WorldPoint(
        east = centre.east + (at.x - size.width / 2) / scale,
        north = centre.north - (at.y - size.height / 2) / scale,
    )

    /** Whether a picture that lies at [place] may be on the screen, however it is turned. */
    fun mayShow(place: Placement): Boolean =
        hypot(place.middle.east - centre.east, place.middle.north - centre.north) <=
            hypot(place.width, place.height) / 2 + hypot(size.width, size.height) / 2 / scale

    /** The view after the place under [from] was moved to [to], with the map drawn [times] as large, as far as [limits] allow. */
    fun moved(from: Offset, to: Offset, times: Double = 1.0, limits: ClosedRange<Double> = 0.0..Double.MAX_VALUE): Viewport {
        val held = toWorld(from)
        val larger = copy(scale = (scale * times).coerceIn(limits))
        val under = larger.toWorld(to)
        return larger.copy(centre = WorldPoint(centre.east + held.east - under.east, centre.north + held.north - under.north))
    }
}
