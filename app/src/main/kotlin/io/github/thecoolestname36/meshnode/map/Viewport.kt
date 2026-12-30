// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.map

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size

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

    /** The new centre when the map is dragged by [pixels]. */
    fun dragged(pixels: Offset) = toWorld(Offset(size.width / 2, size.height / 2) - pixels)
}
