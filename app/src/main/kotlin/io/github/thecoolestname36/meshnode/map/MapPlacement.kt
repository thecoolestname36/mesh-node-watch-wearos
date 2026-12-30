// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.map

import org.meshtastic.sdk.LatLng
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** A place on the field, in metres east and north of the middle of the map picture. */
data class FieldPoint(val east: Double, val north: Double)

/** A place in the map picture, in pixels from its top left corner. */
data class PicturePoint(val x: Double, val y: Double)

/**
 * Where things lie on the field.
 *
 * The field is small, so it is treated as flat: a degree of longitude is shorter than a degree of latitude by the
 * cosine of the latitude in the middle of the picture. The screen shows the field with north up: a node goes at its
 * [toField] point, and the picture lies under the nodes, [widthMetres] by [heightMetres] and turned by its rotation.
 */
class MapPlacement(private val overlay: KmlGroundOverlay) {
    private val middle = LatLng((overlay.north + overlay.south) / 2, (overlay.east + overlay.west) / 2)
    private val metresPerDegreeEast = METRES_PER_DEGREE * cos(middle.latitude.toRadians())

    /** The picture's size on the ground, before it is turned. */
    val widthMetres = (overlay.east - overlay.west) * metresPerDegreeEast
    val heightMetres = (overlay.north - overlay.south) * METRES_PER_DEGREE

    /** How far the picture is turned when north is up, the way a clock and Compose turn. */
    val clockwiseDegrees = -overlay.rotationDegrees.toFloat()

    fun toField(place: LatLng) = FieldPoint(
        east = (place.longitude - middle.longitude) * metresPerDegreeEast,
        north = (place.latitude - middle.latitude) * METRES_PER_DEGREE,
    )

    /** The pixel that shows [point] in a picture of [width] by [height] pixels. Outside the picture, it is beyond an edge. */
    fun toPicture(point: FieldPoint, width: Int, height: Int): PicturePoint {
        // KML turns the picture counter-clockwise, so the point is turned back clockwise.
        val turn = overlay.rotationDegrees.toRadians()
        val right = point.east * cos(turn) + point.north * sin(turn)
        val up = -point.east * sin(turn) + point.north * cos(turn)
        return PicturePoint(
            x = (0.5 + right / widthMetres) * width,
            y = (0.5 - up / heightMetres) * height,
        )
    }
}

/** On a sphere with the earth's mean radius, 6,371,009 m. */
private const val METRES_PER_DEGREE = 111_195.08

private fun Double.toRadians() = this * PI / 180
