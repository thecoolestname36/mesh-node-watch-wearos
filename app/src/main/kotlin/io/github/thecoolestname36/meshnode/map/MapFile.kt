// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.map

import java.io.InputStream
import java.util.zip.ZipInputStream

/** A map in an archive that [open] opens. Its picture is large, so that is read only when somebody asks for it. */
class MapFile(val overlay: KmlGroundOverlay, private val open: () -> InputStream) {
    /** What [read] makes of the picture, which is still encoded, or null when it is not there. */
    fun <T> picture(read: (InputStream) -> T?): T? = readEntry(open, { it == overlay.href }, read)
}

/** The map in the KMZ file that [open] opens, or null when it holds no GroundOverlay. */
fun readMapFile(open: () -> InputStream): MapFile? {
    val kml = readEntry(open, { it.endsWith(".kml", ignoreCase = true) }) { it.readBytes() } ?: return null
    return readGroundOverlay(kml.decodeToString())?.let { MapFile(it, open) }
}

/** What [read] makes of the first file in the archive whose name is [wanted]. */
private fun <T> readEntry(open: () -> InputStream, wanted: (String) -> Boolean, read: (InputStream) -> T?): T? =
    ZipInputStream(open()).use { entries ->
        generateSequence { entries.nextEntry }
            .firstOrNull { !it.isDirectory && wanted(it.name) }
            ?.let { read(entries) }
    }
