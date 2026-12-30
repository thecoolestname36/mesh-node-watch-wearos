// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.map

import org.meshtastic.sdk.LatLng
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals

/** The geometry of a real field map: 2321 x 1296 pixels, lying on its side. Its picture is not in this repository. */
class MapPlacementTest {
    private val overlay = KmlGroundOverlay(
        name = null,
        href = "files/a picture.png",
        north = 45.00183891679435,
        south = 44.99816108320565,
        east = -29.99531682153466,
        west = -30.00468246250458,
        rotationDegrees = 269.8318481445313,
    )
    private val placement = MapPlacement(overlay)
    private val middle = LatLng((overlay.north + overlay.south) / 2, (overlay.east + overlay.west) / 2)

    private fun pixel(point: FieldPoint) = placement.toPicture(point, WIDTH, HEIGHT)

    private fun assertPixel(x: Double, y: Double, actual: PicturePoint, within: Double) {
        assertEquals(x, actual.x, within, "x")
        assertEquals(y, actual.y, within, "y")
    }

    @Test
    fun `the middle of the box is the middle of the picture`() {
        assertEquals(FieldPoint(0.0, 0.0), placement.toField(middle))
        assertPixel(1160.5, 648.0, pixel(placement.toField(middle)), within = 1e-6)
    }

    @Test
    fun `100 m north is to the left in the picture`() =
        assertPixel(1160.5 - 316, 648.0 + 1, pixel(FieldPoint(east = 0.0, north = 100.0)), within = 1.0)

    @Test
    fun `100 m east is up in the picture`() =
        assertPixel(1160.5 - 1, 648.0 - 317, pixel(FieldPoint(east = 100.0, north = 0.0)), within = 1.0)

    @Test
    fun `one pixel is about 1,04 ft`() {
        assertEquals(1.04, placement.widthMetres / WIDTH / METRES_PER_FOOT, 0.005)
        assertEquals(1.04, placement.heightMetres / HEIGHT / METRES_PER_FOOT, 0.005)
    }

    @Test
    fun `the corners are where the official Android app puts them`() {
        val corners = overlay.corners()
        mapOf(
            corners.topLeft to PicturePoint(0.0, 0.0),
            corners.topRight to PicturePoint(WIDTH.toDouble(), 0.0),
            corners.bottomRight to PicturePoint(WIDTH.toDouble(), HEIGHT.toDouble()),
            corners.bottomLeft to PicturePoint(0.0, HEIGHT.toDouble()),
        ).forEach { (corner, expected) ->
            val actual = pixel(placement.toField(LatLng(corner.latitude, corner.longitude)))
            assertPixel(expected.x, expected.y, actual, within = 1e-6)
        }
    }

    @Test
    fun `without rotation, north is up in the picture`() {
        val upright = MapPlacement(overlay.copy(rotationDegrees = 0.0))
        val north = upright.toPicture(FieldPoint(east = 0.0, north = 10.0), WIDTH, HEIGHT)
        assertEquals(1160.5, north.x, 1e-6)
        assertEquals(648.0 - 10 / upright.heightMetres * HEIGHT, north.y, 1e-6)
    }

    @Test
    fun `a turned picture keeps its distances`() {
        val from = pixel(FieldPoint(20.0, -30.0))
        val to = pixel(FieldPoint(50.0, 10.0))
        val metresPerPixel = placement.widthMetres / WIDTH
        assertEquals(50.0, hypot(to.x - from.x, to.y - from.y) * metresPerPixel, 0.3)
    }

    private companion object {
        const val WIDTH = 2321
        const val HEIGHT = 1296
        const val METRES_PER_FOOT = 0.3048
    }
}
