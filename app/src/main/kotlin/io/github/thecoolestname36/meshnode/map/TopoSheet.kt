// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.map

import androidx.compose.ui.geometry.Offset
import java.util.Locale
import kotlin.math.PI
import kotlin.math.floor
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * One square picture of "USGS Topo", the topographic map of the United States from The National Map of the U.S. Geological
 * Survey. It is in the public domain.
 *
 * The server has its map at several levels, each twice as fine as the one before. [west] and [south] are the edges of the
 * sheet in whole pixels of its [level], from the middle of the world, so that the picture is a sharp copy.
 */
data class TopoSheet(val level: Int, val west: Int, val south: Int) {
    private val pixel = 2 * PI * EARTH_RADIUS / 256 / (1 shl level) // in metres of WorldPoint

    val placement = Placement(
        middle = WorldPoint((west + PIXELS / 2) * pixel, (south + PIXELS / 2) * pixel),
        width = PIXELS * pixel,
        height = PIXELS * pixel,
    )

    /** Pixels of the sheet for each metre of [WorldPoint]. */
    val scale: Double get() = 1 / pixel

    val fileName get() = "$level $west $south.jpg"

    /** Asks for the area in the projection of web maps: for one in degrees the server draws a taller area without saying so. */
    val address: String
        get() {
            val box = listOf(west, south, west + PIXELS, south + PIXELS).joinToString(",") { String.format(Locale.US, "%.4f", it * pixel) }
            return "$SERVER/export?bbox=$box&bboxSR=3857&imageSR=3857&size=$PIXELS,$PIXELS&format=jpg&f=image"
        }

    /** Asks which tiles the server has for this area: level, first row, first column, how many columns, how many rows. */
    val coverage: String
        get() {
            val half = (1 shl level) / 2
            val numbers = 0..<2 * half // a sheet can reach beyond the edge of the world
            fun tile(pixel: Int) = pixel.floorDiv(TILE)
            val (left, right) = listOf(west, west + PIXELS - 1).map { (half + tile(it)).coerceIn(numbers) }
            val (top, bottom) = listOf(south + PIXELS - 1, south).map { (half - 1 - tile(it)).coerceIn(numbers) } // rows count from the north
            return "$SERVER/tilemap/$level/$top/$left/${right - left + 1}/${bottom - top + 1}"
        }

    companion object {
        const val PIXELS = 1920

        /** The finest map there is, in sheets about 2 miles wide. */
        const val FINEST = 16

        /** That, and two rougher ones, about 16 and 130 miles wide, to find the way to another place. */
        val LEVELS = listOf(FINEST, 13, 10)

        /**
         * The sheet with [place] near its middle. Sheets start at every quarter of their size, so that the same area gives
         * the same sheet, and the server is told only roughly where somebody is.
         */
        fun around(place: WorldPoint, level: Int): TopoSheet {
            val pixel = 2 * PI * EARTH_RADIUS / 256 / (1 shl level)
            fun edge(middle: Double) = floor((middle / pixel - PIXELS / 2) / STEP + 0.5).toInt() * STEP
            return TopoSheet(level, edge(place.east), edge(place.north))
        }

        fun fromFileName(name: String): TopoSheet? {
            val (level, west, south) = NAME.matchEntire(name)?.destructured ?: return null
            return TopoSheet(level.toInt(), west.toInt(), south.toInt())
        }

        private const val STEP = PIXELS / 4
        private const val TILE = 256
        private val NAME = Regex("""(\d{1,2}) (-?\d{1,9}) (-?\d{1,9})\.jpg""")
        private const val SERVER = "https://basemap.nationalmap.gov/arcgis/rest/services/USGSTopo/MapServer"
    }
}

/**
 * The sheets among [saved] to draw for this view, the roughest first.
 *
 * Starts with the finest level that is not too small to be read, and takes rougher ones only as long as a part of the screen
 * is still empty.
 */
fun Viewport.sheetsToDraw(saved: Collection<TopoSheet>): List<TopoSheet> {
    val corners = listOf(toWorld(Offset.Zero), toWorld(Offset(size.width, size.height)))
    // Between two sheets there is no gap, or one of at least a quarter of a sheet, which is wider than the steps of this grid.
    val steps = 0..GRID
    val points by lazy(LazyThreadSafetyMode.NONE) { steps.flatMap { x -> steps.map { y -> toWorld(Offset(size.width * x / GRID, size.height * y / GRID)) } } }
    val chosen = mutableListOf<TopoSheet>()
    for ((_, sheets) in saved.groupBy { it.level }.toSortedMap(reverseOrder())) {
        // Mostly one sheet covers the whole screen, which two corners tell: no sheet is turned.
        if (chosen.any { sheet -> corners.all { it in sheet.placement } } || points.all { point -> chosen.any { point in it.placement } }) break
        chosen += sheets.filter { scale / it.scale >= SMALLEST && isOnScreen(it.placement) }
    }
    return chosen.reversed()
}

/** The level of the sheets that show this view best. From far away a rough one is enough, and a finer one is not drawn. */
fun Viewport.bestLevel(): Int =
    TopoSheet.LEVELS.firstOrNull { scale / TopoSheet.around(centre, it).scale >= SMALLEST } ?: TopoSheet.LEVELS.last()

/** The sheet that shows the middle of this view best. */
fun Viewport.bestSheet() = TopoSheet.around(centre, bestLevel())

/** Whether a map of the middle would show more than those that are [saved]. */
fun Viewport.lacksMap(saved: Collection<TopoSheet>): Boolean =
    bestLevel().let { best -> saved.none { it.level == best && centre in it.placement } }

/** Brings what this holds in line with [wanted]: reads what is missing, and only then lets go of what is no longer needed. */
suspend fun <T : Any> MutableMap<TopoSheet, T>.follow(wanted: List<TopoSheet>, letGo: (T) -> Unit = {}, read: suspend (TopoSheet) -> T?) {
    (wanted - keys).forEach { sheet -> read(sheet)?.let { this[sheet] = it } }
    currentCoroutineContext().ensureActive() // or a call that was given up would take away what the next one needs
    (keys - wanted.toSet()).forEach { sheet -> remove(sheet)?.let(letGo) }
}

private fun Viewport.isOnScreen(sheet: Placement): Boolean {
    val topLeft = toScreen(WorldPoint(sheet.middle.east - sheet.width / 2, sheet.middle.north + sheet.height / 2))
    val bottomRight = toScreen(WorldPoint(sheet.middle.east + sheet.width / 2, sheet.middle.north - sheet.height / 2))
    return topLeft.x < size.width && topLeft.y < size.height && bottomRight.x > 0 && bottomRight.y > 0
}

/** Pixels of the screen for each pixel of a sheet, below which a rougher sheet is easier to read. */
private const val SMALLEST = 0.2

/** Steps from side to side of the screen in which to look for ground that no sheet covers. */
private const val GRID = 6
