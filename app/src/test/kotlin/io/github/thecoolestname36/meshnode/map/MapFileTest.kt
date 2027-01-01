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
 * Changed for Mesh Node, 2026-12-30: reads the first usable GroundOverlay, and has tests for whole KMZ files.
 */
package io.github.thecoolestname36.meshnode.map

import java.io.File
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class MapFileTest {

    @Test
    fun `a ground overlay is read with its box and image`() {
        val overlay =
            readGroundOverlay(
                """
                <kml><Folder><GroundOverlay>
                  <name>Tile</name>
                  <Icon><href>files/tile.png</href></Icon>
                  <LatLonBox>
                    <north>50.172</north><south>50.109</south><east>-123.079</east><west>-123.085</west>
                  </LatLonBox>
                </GroundOverlay></Folder></kml>
                """,
            )

        assertEquals(
            KmlGroundOverlay("Tile", "files/tile.png", north = 50.172, south = 50.109, east = -123.079, west = -123.085),
            overlay,
        )
    }

    @Test
    fun `rotation is read when present`() {
        val overlay = readGroundOverlay("<kml>${overlay("a.png", "<rotation>-14.5</rotation>")}</kml>")

        assertEquals(-14.5, overlay?.rotationDegrees)
    }

    @Test
    fun `an overlay with no image or no box is passed over`() {
        val kml =
            """
            <kml>
              <GroundOverlay>
                <LatLonBox><north>1</north><south>0</south><east>1</east><west>0</west></LatLonBox>
              </GroundOverlay>
              <GroundOverlay><Icon><href>a.png</href></Icon></GroundOverlay>
              ${overlay("b.png")}
            </kml>
            """

        assertEquals("b.png", readGroundOverlay(kml)?.href)
        assertNull(readGroundOverlay("<kml><Placemark><name>a</name></Placemark></kml>"))
    }

    @Test
    fun `placemarks around the overlay are ignored`() {
        val kml =
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <kml xmlns="http://www.opengis.net/kml/2.2" xmlns:atom="http://www.w3.org/2005/Atom"><Document>
              <Style id="s"><IconStyle><Icon><href>pin.png</href></Icon></IconStyle></Style>
              <Placemark><name>Gate</name><Point><coordinates>1,2</coordinates></Point></Placemark>
              ${overlay("a.png", after = """<atom:link rel="app" href="https://example.org"></atom:link>""")}
              <Placemark><Point><coordinates>5,6</coordinates></Point></Placemark>
            </Document></kml>
            """.trim()

        assertEquals("a.png", readGroundOverlay(kml)?.href)
    }

    @Test
    fun `the picture comes out of the kmz, also with spaces in its name`() {
        val picture = byteArrayOf(1, 2, 3)
        val map =
            read(
                zip(
                    "files/other.png" to byteArrayOf(9),
                    "files/a picture 2.png" to picture,
                    "doc.kml" to "<kml>${overlay("files/a picture 2.png")}</kml>".encodeToByteArray(),
                ),
            )

        assertContentEquals(picture, map?.picture { it.readBytes() })
    }

    @Test
    fun `a kmz without its picture or without a kml is no map`() {
        assertNull(read(zip("doc.kml" to "<kml>${overlay("a.png")}</kml>".encodeToByteArray()))?.picture { it.readBytes() })
        assertNull(read(zip("a.png" to byteArrayOf(1))))
        assertNull(read(byteArrayOf()))
    }

    @Test
    fun `the sample map can be read`() {
        val map = assertNotNull(read(File("../maps/sample.kmz").readBytes()))

        assertContentEquals("PNG".encodeToByteArray(), map.picture { it.readBytes() }?.copyOfRange(1, 4))
    }

    private fun read(kmz: ByteArray) = readMapFile { kmz.inputStream() }

    private fun overlay(href: String, inBox: String = "", after: String = "") =
        """
        <GroundOverlay>
          <Icon><href>$href</href><viewBoundScale>0.75</viewBoundScale></Icon>
          <LatLonBox><north>1</north><south>0</south><east>1</east><west>0</west>$inBox</LatLonBox>
          $after
        </GroundOverlay>
        """
}
