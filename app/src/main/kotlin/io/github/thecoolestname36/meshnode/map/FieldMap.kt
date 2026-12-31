// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.map

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap

/** A picture and where it lies, ready to be drawn. */
class PlacedPicture(val picture: ImageBitmap, val placement: Placement) {
    /** Pixels of the picture for each metre of [WorldPoint]. */
    val scale: Double get() = picture.width / placement.width

    /** Frees its memory now. Android would do so only at some later time, and these are the largest things that the app holds. */
    fun recycle() = picture.asAndroidBitmap().recycle()
}

/** The map in the KMZ file [kmz], or null when it cannot be read. */
fun readFieldMap(kmz: ByteArray): PlacedPicture? {
    val file = runCatching { readMapFile(kmz) }.getOrNull() ?: return null
    return readPicture(file.picture, Bitmap.Config.ARGB_8888)?.let { PlacedPicture(it, file.overlay.placement()) }
}

/** The picture in [bytes], a PNG or JPEG file, or null when it cannot be read. */
fun readPicture(bytes: ByteArray, config: Bitmap.Config): ImageBitmap? {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    // A watch cannot draw a very large picture, so that is read at half its size, or a quarter, and so on.
    options.inSampleSize = 1
    while (options.outWidth.toLong() * options.outHeight / (options.inSampleSize * options.inSampleSize) > MAX_PIXELS) {
        options.inSampleSize *= 2
    }
    options.inJustDecodeBounds = false
    options.inPreferredConfig = config
    val picture = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
    // Moved to where it is drawn from. Otherwise the watch keeps it twice: here, and a copy that it makes for drawing.
    val drawable = picture.copy(Bitmap.Config.HARDWARE, false) ?: return picture.asImageBitmap()
    picture.recycle()
    return drawable.asImageBitmap()
}

private const val MAX_PIXELS = 16_000_000
