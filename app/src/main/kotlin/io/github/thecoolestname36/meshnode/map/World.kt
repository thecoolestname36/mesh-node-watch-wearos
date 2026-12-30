// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.map

import org.meshtastic.sdk.LatLng
import kotlin.math.PI
import kotlin.math.cosh
import kotlin.math.ln
import kotlin.math.tan

/**
 * A place on the flat world that web maps use (EPSG:3857), with north up.
 *
 * [east] and [north] are in metres at the equator. Further north the ground is stretched, the same in every direction, so
 * a distance on the ground is [groundScale] times the distance between two points.
 */
data class WorldPoint(val east: Double, val north: Double) {
    val groundScale: Double get() = 1 / cosh(north / EARTH_RADIUS)
}

fun LatLng.toWorld() = WorldPoint(
    east = EARTH_RADIUS * longitude.toRadians(),
    north = EARTH_RADIUS * ln(tan(PI / 4 + latitude.toRadians() / 2)),
)

internal fun Double.toRadians() = this * PI / 180

/** In metres, as web maps have it. */
internal const val EARTH_RADIUS = 6_378_137.0
