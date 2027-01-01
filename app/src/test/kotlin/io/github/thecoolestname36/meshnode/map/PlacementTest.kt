// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.map

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.meshtastic.sdk.LatLng

/** The geometry of a real field map, moved to the middle of the Atlantic: 2321 x 1296 pixels, lying on its side. */
class PlacementTest {
    private val overlay = KmlGroundOverlay(
        name = null,
        href = "files/a picture.png",
        north = 45.00183891679435,
        south = 44.99816108320565,
        east = -29.99531682153466,
        west = -30.00468246250458,
        rotationDegrees = 269.8318481445313,
    )
    private val placement = overlay.placement()
    private val middle = LatLng((overlay.north + overlay.south) / 2, (overlay.east + overlay.west) / 2)

    private fun pixel(point: WorldPoint) = placement.toPicture(point, WIDTH, HEIGHT)

    /** So many metres on the ground from the middle of the picture. */
    private fun ground(east: Double, north: Double) = middle.toWorld().let {
        WorldPoint(it.east + east / it.groundScale, it.north + north / it.groundScale)
    }

    private fun assertPixel(x: Double, y: Double, actual: PicturePoint, within: Double) {
        assertEquals(x, actual.x, within, "x")
        assertEquals(y, actual.y, within, "y")
    }

    @Test
    fun `the middle of the box is the middle of the picture`() {
        assertEquals(middle.toWorld(), placement.middle)
        assertPixel(1160.5, 648.0, pixel(middle.toWorld()), within = 1e-6)
    }

    @Test
    fun `100 m north is to the left in the picture`() =
        assertPixel(1160.5 - 316, 648.0 + 1, pixel(ground(east = 0.0, north = 100.0)), within = 1.5)

    @Test
    fun `100 m east is up in the picture`() =
        assertPixel(1160.5 - 1, 648.0 - 317, pixel(ground(east = 100.0, north = 0.0)), within = 1.5)

    @Test
    fun `one pixel is about 1,04 ft`() {
        assertEquals(1.04, placement.width * placement.middle.groundScale / WIDTH / METRES_PER_FOOT, 0.005)
        assertEquals(1.04, placement.height * placement.middle.groundScale / HEIGHT / METRES_PER_FOOT, 0.005)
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
            val actual = pixel(LatLng(corner.latitude, corner.longitude).toWorld())
            assertPixel(expected.x, expected.y, actual, within = 0.05) // a flat field is off by half an inch there
        }
    }

    @Test
    fun `the picture is turned on the screen the way the official Android app turns it`() {
        // What MapScreen does with the top left pixel: from the middle, turned by clockwiseDegrees, y down.
        val turn = placement.clockwiseDegrees * PI / 180
        val x = -placement.width / 2
        val y = -placement.height / 2
        val drawn = WorldPoint(
            placement.middle.east + x * cos(turn) - y * sin(turn),
            placement.middle.north - (x * sin(turn) + y * cos(turn)),
        )
        val official = overlay.corners().topLeft.let { LatLng(it.latitude, it.longitude).toWorld() }
        assertEquals(official.east, drawn.east, 0.05)
        assertEquals(official.north, drawn.north, 0.05)
    }

    @Test
    fun `without rotation, north is up in the picture`() {
        val upright = overlay.copy(rotationDegrees = 0.0).placement()
        val north = upright.toPicture(ground(east = 0.0, north = 10.0), WIDTH, HEIGHT)
        assertEquals(1160.5, north.x, 1e-6)
        assertEquals(648.0 - 10 / upright.middle.groundScale / upright.height * HEIGHT, north.y, 1e-6)
    }

    @Test
    fun `a turned picture keeps its distances`() {
        val from = pixel(ground(20.0, -30.0))
        val to = pixel(ground(50.0, 10.0))
        val metresPerPixel = placement.width * placement.middle.groundScale / WIDTH
        assertEquals(50.0, hypot(to.x - from.x, to.y - from.y) * metresPerPixel, 0.3)
    }

    @Test
    fun `the picture ends at its turned edges`() {
        // About 111 m east to west and 222 m north to south, turned a quarter.
        val box = KmlGroundOverlay(null, "a.png", north = 0.001, south = -0.001, east = 0.0005, west = -0.0005, rotationDegrees = 90.0)
        val placement = box.placement()

        assertTrue(WorldPoint(100.0, 0.0) in placement)
        assertFalse(WorldPoint(0.0, 100.0) in placement)
    }

    private companion object {
        const val WIDTH = 2321
        const val HEIGHT = 1296
        const val METRES_PER_FOOT = 0.3048
    }

    @Test
    fun `a place on the map leads back to where it is on the earth`() =
        listOf(LatLng(45.0, -30.0), LatLng(-33.5, 151.25), LatLng(0.0, 0.0), LatLng(71.2, 179.9)).forEach { place ->
            val back = place.toWorld().toLatLng()
            assertEquals(place.latitude, back.latitude, absoluteTolerance = 1e-9)
            assertEquals(place.longitude, back.longitude, absoluteTolerance = 1e-9)
        }
}
