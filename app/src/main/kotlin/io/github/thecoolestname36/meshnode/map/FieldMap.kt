// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.map

import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap

/** The map, ready to be drawn. */
class FieldMap(val picture: ImageBitmap, val placement: MapPlacement)

/** The map in the KMZ file [kmz], or null when it cannot be read. */
fun readFieldMap(kmz: ByteArray): FieldMap? {
    val file = runCatching { readMapFile(kmz) }.getOrNull() ?: return null
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(file.picture, 0, file.picture.size, options)
    // A watch cannot draw a very large picture, so that is read at half its size, or a quarter, and so on.
    options.inSampleSize = 1
    while (options.outWidth.toLong() * options.outHeight / (options.inSampleSize * options.inSampleSize) > MAX_PIXELS) {
        options.inSampleSize *= 2
    }
    options.inJustDecodeBounds = false
    val picture = BitmapFactory.decodeByteArray(file.picture, 0, file.picture.size, options) ?: return null
    return FieldMap(picture.asImageBitmap(), MapPlacement(file.overlay))
}

private const val MAX_PIXELS = 16_000_000
