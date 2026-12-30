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
 * Changed for Mesh Node, 2026-12-30: reads the first usable GroundOverlay and ignores everything else.
 */
package io.github.thecoolestname36.meshnode.map

import nl.adaptivity.xmlutil.EventType
import nl.adaptivity.xmlutil.XmlReader
import nl.adaptivity.xmlutil.readSimpleElement
import nl.adaptivity.xmlutil.xmlStreaming

/** The first `<GroundOverlay>` in [kml] that has an image and a box, or null. Throws when [kml] is not XML. */
fun readGroundOverlay(kml: String): KmlGroundOverlay? {
    val reader = xmlStreaming.newReader(kml)
    var overlay: KmlGroundOverlay? = null
    while (overlay == null && reader.hasNext()) {
        if (reader.next() == EventType.START_ELEMENT && reader.localName == "GroundOverlay") {
            overlay = reader.readGroundOverlay()
        }
    }
    return overlay
}

/**
 * A `<GroundOverlay>`, read through to its end tag. Null when the overlay is missing its image or any box edge — there
 * is nothing drawable without either.
 */
private fun XmlReader.readGroundOverlay(): KmlGroundOverlay? {
    var name: String? = null
    var href: String? = null
    var north: Double? = null
    var south: Double? = null
    var east: Double? = null
    var west: Double? = null
    var rotation = 0.0
    var depth = 1

    while (depth > 0) {
        when (next()) {
            EventType.START_ELEMENT ->
                when (localName) {
                    "name" -> name = readSimpleElement().trim()
                    "href" -> href = readSimpleElement().trim()
                    "north" -> north = readSimpleElement().trim().toDoubleOrNull()
                    "south" -> south = readSimpleElement().trim().toDoubleOrNull()
                    "east" -> east = readSimpleElement().trim().toDoubleOrNull()
                    "west" -> west = readSimpleElement().trim().toDoubleOrNull()
                    "rotation" -> rotation = readSimpleElement().trim().toDoubleOrNull() ?: 0.0
                    else -> depth++
                }

            EventType.END_ELEMENT -> depth--

            EventType.END_DOCUMENT -> depth = 0

            else -> Unit
        }
    }

    val image = href?.takeIf { it.isNotBlank() }
    val edges = listOfNotNull(north, south, east, west)
    return if (image == null || edges.size < BOX_EDGES) {
        null
    } else {
        KmlGroundOverlay(
            name = name,
            href = image,
            north = edges[0],
            south = edges[1],
            east = edges[2],
            west = edges[3],
            rotationDegrees = rotation,
        )
    }
}

/** A LatLonBox is only a box with all four of north, south, east and west. */
private const val BOX_EDGES = 4
