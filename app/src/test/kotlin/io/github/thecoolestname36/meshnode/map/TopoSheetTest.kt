// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.map

import androidx.compose.ui.geometry.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.meshtastic.sdk.LatLng
import kotlin.math.PI
import kotlin.math.asinh
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.tan
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Around Bear Mountain, New York. */
class TopoSheetTest {
    private val summit = LatLng(41.3126, -74.0068)
    private val fine = TopoSheet.around(summit.toWorld(), 16)
    private val rough = TopoSheet.around(summit.toWorld(), 13)
    private val roughest = TopoSheet.around(summit.toWorld(), 10)

    @Test
    fun `a pixel of a sheet is where the numbering of web map tiles puts it`() {
        // Tiles are 256 pixels wide and numbered from the north west corner of the world, 2^16 in a row at level 16.
        val tiles = 65_536
        val x = floor((summit.longitude + 180) / 360 * tiles).toInt()
        val y = floor((1 - asinh(tan(summit.latitude * PI / 180)) / PI) / 2 * tiles).toInt()
        val northWest = WorldPoint((x - tiles / 2) * 256 / fine.scale, (tiles / 2 - y) * 256 / fine.scale)
        val pixel = fine.placement.toPicture(northWest, TopoSheet.PIXELS, TopoSheet.PIXELS)

        assertEquals(((x - tiles / 2) * 256 - fine.west).toDouble(), pixel.x, 1e-4)
        assertEquals((fine.south + TopoSheet.PIXELS - (tiles / 2 - y) * 256).toDouble(), pixel.y, 1e-4)
        assertTrue(summit.toWorld().let { it.east >= northWest.east && it.north <= northWest.north })
    }

    @Test
    fun `sheets are about 2, 17 and 137 miles wide here`() {
        val miles = listOf(fine, rough, roughest).map { it.placement.width * summit.toWorld().groundScale / 1609.344 }
        assertEquals(listOf(2, 17, 137), miles.map { it.roundToInt() })
    }

    @Test
    fun `places close together get the same sheet, with both well inside`() {
        val near = LatLng(41.3131, -74.0062).toWorld()

        assertEquals(fine, TopoSheet.around(near, 16))
        val (x, y) = fine.placement.toPicture(near, 1, 1)
        assertTrue(x in 0.3..0.7 && y in 0.3..0.7)
    }

    @Test
    fun `the file name says which sheet it is`() {
        assertEquals(fine, TopoSheet.fromFileName(fine.fileName))
        assertNull(TopoSheet.fromFileName("unfinished"))
    }

    @Test
    fun `the address asks for a square in plain numbers`() {
        val box = fine.address.substringAfter("bbox=").substringBefore('&').split(',').map(String::toDouble)

        assertEquals(box[2] - box[0], box[3] - box[1], 1e-3)
        assertTrue("size=1920,1920" in fine.address && 'E' !in fine.address.substringAfter('?'))
    }

    @Test
    fun `the question whether there is a map is about the tiles of the sheet, in the numbers of web map tiles`() {
        fun tiles(sheet: TopoSheet) = sheet.coverage.substringAfter("/tilemap/").split('/').map(String::toInt)
        // Worked out with the formula of web map tiles, not with ours: the one with the summit is 19295 from the west and 24495 from the north.
        val (level, top, left, wide, high) = tiles(fine)
        assertEquals(16, level)
        assertTrue(19_295 in left..<left + wide && 24_495 in top..<top + high, fine.coverage)
        assertTrue(wide in 8..9 && high in 8..9, "1920 pixels are seven and a half tiles")

        val atDateLine = tiles(TopoSheet.around(LatLng(52.0, -179.9).toWorld(), 10)) // it reaches beyond the edge of the world
        assertEquals(0, atDateLine[2])
        assertTrue(atDateLine[3] in 1..8)
    }

    private fun drawn(metresAcross: Double, vararg saved: TopoSheet, from: LatLng = summit) = from.toWorld().let {
        Viewport(it, 480 / metresAcross * it.groundScale, Size(480f, 480f)).sheetsToDraw(saved.toList())
    }

    @Test
    fun `close by only the finest sheet is drawn, and from far away a rougher one`() {
        assertEquals(listOf(fine), drawn(400.0, roughest, fine, rough))
        assertEquals(listOf(rough), drawn(12_000.0, roughest, fine, rough))
        assertEquals(listOf(roughest), drawn(100_000.0, roughest, fine, rough))
    }

    @Test
    fun `where the finest sheet ends, a rougher one is drawn under it`() {
        assertEquals(listOf(rough, fine), drawn(3_000.0, roughest, fine, rough, from = LatLng(41.3126, -74.0268)))
        assertEquals(listOf(rough), drawn(400.0, roughest, fine, rough, from = LatLng(41.3126, -74.0668)))
    }

    @Test
    fun `a gap between two fine sheets shows the rougher one`() {
        val step = TopoSheet.PIXELS / 4 // sheets start at every quarter of their size, so this is the smallest gap
        val east = TopoSheet(16, fine.west + TopoSheet.PIXELS + step, fine.south)
        val gap = WorldPoint((fine.west + TopoSheet.PIXELS + step / 2) / fine.scale, fine.placement.middle.north)
        listOf(0.2, 0.3, 0.5, 1.0).forEach { zoom ->
            listOf(-200, -120, 0, 120, 200).forEach { x ->
                val view = Viewport(WorldPoint(gap.east + x / (zoom * fine.scale), gap.north), zoom * fine.scale, Size(480f, 480f))
                assertTrue(rough in view.sheetsToDraw(listOf(fine, east, rough)), "at zoom $zoom, with the gap $x pixels from the middle")
            }
        }
    }

    private fun view(metresAcross: Double, from: LatLng = summit) =
        from.toWorld().let { Viewport(it, 480 / metresAcross * it.groundScale, Size(480f, 480f)) }

    @Test
    fun `a map is missing only where a finer one would show more`() {
        fun isMissing(metresAcross: Double, vararg saved: TopoSheet) = view(metresAcross).lacksMap(saved.toList())
        assertFalse(isMissing(60_000.0, roughest), "from far away the rough one is all there is to see")
        assertTrue(isMissing(12_000.0, roughest))
        assertFalse(isMissing(12_000.0, roughest, rough))
        assertTrue(isMissing(400.0, roughest, rough))
        assertFalse(isMissing(400.0, fine))
        assertTrue(isMissing(60_000.0))
    }

    @Test
    fun `where a download stopped after the finest sheet, the rougher ones are still missing from further away`() {
        assertEquals(emptyList(), drawn(12_000.0, fine), "the fine sheet is too small to be read")
        assertTrue(view(12_000.0).lacksMap(listOf(fine)))
    }

    @Test
    fun `the sheet that is asked for holds the place, in the numbers of web maps`() {
        // Fixed numbers, not our own formulas: the summit in EPSG:3857, and the width of that world in metres.
        val east = -8_238_399.3
        val north = 5_058_560.0
        val world = 40_075_016.685578488
        val box = fine.address.substringAfter("bbox=").substringBefore('&').split(',').map(String::toDouble)

        assertEquals(east, summit.toWorld().east, 0.5)
        assertEquals(north, summit.toWorld().north, 0.5)
        assertTrue(east in box[0]..box[2] && north in box[1]..box[3], "the summit is on the sheet")
        assertEquals(TopoSheet.PIXELS * world / 256 / 65_536, box[2] - box[0], 1e-3)
    }

    @Test
    fun `reading sheets that are no longer wanted does not take away those that are`() = runBlocking {
        val pictures = mutableMapOf(fine to "fine")
        val zoomedOut = launch { pictures.follow(listOf(rough)) { withContext(Dispatchers.IO) { Thread.sleep(200).let { "rough" } } } }
        delay(50)
        zoomedOut.cancel()
        val back = launch { pictures.follow(listOf(fine)) { error("it is there already") } }
        joinAll(zoomedOut, back)
        assertEquals(mapOf(fine to "fine"), pictures.toMap())

        pictures.follow(listOf(rough, roughest)) { sheet -> "rough".takeIf { sheet == rough } } // the other one cannot be read
        assertEquals(mapOf(rough to "rough"), pictures.toMap())
    }

    @Test
    fun `a sheet that is no longer wanted is let go of once, after the new ones are there, and one that stays is not read again`() = runBlocking {
        val pictures = mutableMapOf<TopoSheet, String>()
        val news = mutableListOf<String>()
        suspend fun show(vararg sheets: TopoSheet) = pictures.follow(sheets.toList(), letGo = { news += "$it gone" }) { sheet ->
            sheet.level.toString().also { news += "$it read" }
        }
        show(fine, rough)
        show(fine, rough) // as after another screen
        show(rough, roughest)
        show(rough, roughest)
        assertEquals(listOf("16 read", "13 read", "10 read", "16 gone"), news)
    }

    @Test
    fun `without a sheet nothing is drawn`() = assertEquals(emptyList(), drawn(400.0))
}
