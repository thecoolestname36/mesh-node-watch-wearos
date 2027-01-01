// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.map

import org.meshtastic.sdk.LatLng
import kotlin.math.cos
import kotlin.math.sin

/** A place in a picture, in pixels from its top left corner. */
data class PicturePoint(val x: Double, val y: Double)

/** Where a picture lies on the world: around [middle], [width] by [height] before it is turned. */
class Placement(val middle: WorldPoint, val width: Double, val height: Double, rotationDegrees: Double = 0.0) {

    /** How far the picture is turned when north is up, the way a clock and Compose turn. KML turns the other way. */
    val clockwiseDegrees = -rotationDegrees.toFloat()

    // Asked for often while the map is dragged, see sheetsToDraw.
    private val cosine = cos(rotationDegrees.toRadians())
    private val sine = sin(rotationDegrees.toRadians())

    /** The pixel that shows [point] in a picture of [pixelsWide] by [pixelsHigh]. Outside the picture, it is beyond an edge. */
    fun toPicture(point: WorldPoint, pixelsWide: Int, pixelsHigh: Int): PicturePoint {
        val east = point.east - middle.east
        val north = point.north - middle.north
        // The picture is turned counter-clockwise, so the point is turned back clockwise.
        val right = east * cosine + north * sine
        val up = -east * sine + north * cosine
        return PicturePoint(x = (0.5 + right / width) * pixelsWide, y = (0.5 - up / height) * pixelsHigh)
    }

    /** Whether the picture shows [point]. */
    operator fun contains(point: WorldPoint): Boolean {
        val (x, y) = toPicture(point, 1, 1)
        return x in 0.0..1.0 && y in 0.0..1.0
    }
}

/**
 * Where a map file puts its picture. The box is a field, a few miles at most: small enough to be flat, with a degree of
 * longitude shorter than a degree of latitude by the cosine of the latitude in its middle.
 */
fun KmlGroundOverlay.placement(): Placement {
    val middle = LatLng((north + south) / 2, (east + west) / 2)
    val shorter = cos(middle.latitude.toRadians())
    val worldPerDegree = EARTH_RADIUS * 1.0.toRadians() / shorter
    return Placement(
        middle = middle.toWorld(),
        width = (east - west) * shorter * worldPerDegree,
        height = (north - south) * worldPerDegree,
        rotationDegrees = rotationDegrees,
    )
}
