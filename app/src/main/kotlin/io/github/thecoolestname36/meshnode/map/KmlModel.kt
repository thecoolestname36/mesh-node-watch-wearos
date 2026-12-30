/*
 * Copyright (c) 2026 Meshtastic LLC
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 *
 * Changed for Mesh Node, 2026-12-30: only the GroundOverlay is left.
 */
package io.github.thecoolestname36.meshnode.map

/**
 * A KML `<GroundOverlay>`: an image draped over a `<LatLonBox>`.
 *
 * [rotationDegrees] is the box's optional `<rotation>`: degrees counter-clockwise about the box centre, per the KML
 * reference. [href] is untouched: the name of the picture inside the KMZ.
 */
data class KmlGroundOverlay(
    val name: String?,
    val href: String,
    val north: Double,
    val south: Double,
    val east: Double,
    val west: Double,
    val rotationDegrees: Double = 0.0,
)
