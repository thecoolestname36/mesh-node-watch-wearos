// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.map

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A picture and where it lies, ready to be drawn. */
class PlacedPicture(val picture: ImageBitmap, val placement: Placement) {
    /** Pixels of the picture for each metre of [WorldPoint]. */
    val scale: Double get() = picture.width / placement.width

    /** Frees its memory now. Android would do so only at some later time, and these are the largest things that the app holds. */
    fun recycle() = picture.asAndroidBitmap().recycle()
}

/**
 * The map that comes with the app, with a picture [pixelsWide]. To read that can take a watch more than half a second, in which the app
 * would show no map at all, so it waits until the picture comes onto the screen.
 */
class FieldMap(private val file: MapFile, pixelsWide: Int) {
    val placement = file.overlay.placement()

    /** As in [PlacedPicture]. */
    val scale = pixelsWide / placement.width

    /** Null until [load] has read it. */
    var picture: PlacedPicture? by mutableStateOf(null)
        private set

    suspend fun load() {
        if (picture != null) return
        picture = withContext(Dispatchers.IO) { file.picture { readPicture(it.readBytes(), Bitmap.Config.ARGB_8888) } }?.let { PlacedPicture(it, placement) }
    }
}

/** The map in the KMZ file that [open] opens, or null when it cannot be read. */
fun readFieldMap(open: () -> InputStream): FieldMap? = runCatching {
    readMapFile(open)?.let { file ->
        val size = file.picture { stream -> sizeOf { BitmapFactory.decodeStream(stream, null, it) } }
        size?.takeIf { it.outWidth > 0 }?.let { FieldMap(file, it.outWidth / it.inSampleSize) }
    }
}.getOrNull()

/** The picture in [bytes], a PNG or JPEG file, or null when it cannot be read. */
fun readPicture(bytes: ByteArray, config: Bitmap.Config): ImageBitmap? {
    val options = sizeOf { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, it) }
    options.inJustDecodeBounds = false
    options.inPreferredConfig = config
    val picture = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
    // Moved to where it is drawn from. Otherwise the watch keeps it twice: here, and a copy that it makes for drawing.
    val drawable = picture.copy(Bitmap.Config.HARDWARE, false) ?: return picture.asImageBitmap()
    picture.recycle()
    return drawable.asImageBitmap()
}

/** How large the picture is that [decode] begins to read, and by how much to shrink it: a watch cannot draw a very large one. */
private fun sizeOf(decode: (BitmapFactory.Options) -> Unit) = BitmapFactory.Options().apply {
    inJustDecodeBounds = true
    decode(this)
    inSampleSize = 1
    while (outWidth.toLong() * outHeight / (inSampleSize * inSampleSize) > MAX_PIXELS) inSampleSize *= 2
}

private const val MAX_PIXELS = 16_000_000
