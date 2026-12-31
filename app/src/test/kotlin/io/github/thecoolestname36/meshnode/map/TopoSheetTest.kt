// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.map

import androidx.compose.ui.geometry.Size
import org.meshtastic.sdk.LatLng
import kotlin.math.PI
import kotlin.math.asinh
import kotlin.math.floor
import kotlin.math.tan
import kotlin.test.Test
import kotlin.test.assertEquals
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
    fun `sheets are about 2, 17 and 137 miles wide here`() =
        assertEquals(listOf(2, 17, 137), listOf(fine, rough, roughest).map { (it.placement.width * summit.toWorld().groundScale / 1609.344 + 0.5).toInt() })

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
    fun `a map is missing only where a finer one would show more`() {
        fun lacks(metresAcross: Double, vararg saved: TopoSheet) = summit.toWorld().let {
            Viewport(it, 480 / metresAcross * it.groundScale, Size(480f, 480f)).lacksSheet(saved.toList())
        }
        assertTrue(!lacks(60_000.0, roughest), "from far away the rough one is all there is to see")
        assertTrue(lacks(12_000.0, roughest))
        assertTrue(!lacks(12_000.0, roughest, rough))
        assertTrue(lacks(400.0, roughest, rough))
        assertTrue(!lacks(400.0, fine))
        assertTrue(lacks(60_000.0))
    }

    @Test
    fun `without a sheet nothing is drawn`() = assertEquals(emptyList(), drawn(400.0))
}
