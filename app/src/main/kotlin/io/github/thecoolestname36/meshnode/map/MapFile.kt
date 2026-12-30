// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.map

import java.util.zip.ZipInputStream

/** A map: its picture, still encoded, and where the picture lies on the ground. */
class MapFile(val overlay: KmlGroundOverlay, val picture: ByteArray)

/** The map in the KMZ file [kmz], or null when it holds no GroundOverlay with a picture. */
fun readMapFile(kmz: ByteArray): MapFile? {
    val kml = readEntry(kmz) { it.endsWith(".kml", ignoreCase = true) } ?: return null
    val overlay = readGroundOverlay(kml.decodeToString()) ?: return null
    val picture = readEntry(kmz) { it == overlay.href } ?: return null
    return MapFile(overlay, picture)
}

/** The first file in the archive [zip] whose name is [wanted]. */
private fun readEntry(zip: ByteArray, wanted: (String) -> Boolean): ByteArray? =
    ZipInputStream(zip.inputStream()).use { entries ->
        generateSequence { entries.nextEntry }
            .firstOrNull { !it.isDirectory && wanted(it.name) }
            ?.let { entries.readBytes() }
    }
