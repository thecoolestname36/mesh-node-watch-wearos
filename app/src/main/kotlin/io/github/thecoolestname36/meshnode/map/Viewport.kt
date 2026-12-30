// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.map

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import kotlin.math.hypot

/** The part of the field that a screen of [size] pixels shows, with north up. */
data class Viewport(val centre: FieldPoint, val pixelsPerMetre: Float, val size: Size) {

    fun toScreen(point: FieldPoint) = Offset(
        x = size.width / 2 + ((point.east - centre.east) * pixelsPerMetre).toFloat(),
        y = size.height / 2 - ((point.north - centre.north) * pixelsPerMetre).toFloat(),
    )

    /** The new centre when the map is dragged by [pixels]. */
    fun dragged(pixels: Offset) = FieldPoint(
        east = centre.east - pixels.x / pixelsPerMetre,
        north = centre.north + pixels.y / pixelsPerMetre,
    )
}

/** Whether the picture shows [point]. */
operator fun MapPlacement.contains(point: FieldPoint): Boolean {
    val (x, y) = toPicture(point, 1, 1)
    return x in 0.0..1.0 && y in 0.0..1.0
}

/** Pixels for each metre at which a screen of [screen] pixels across shows the whole picture, whichever way it is turned. */
fun MapPlacement.wholePicture(screen: Float): Float = screen / hypot(widthMetres, heightMetres).toFloat()
