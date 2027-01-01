// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.map

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ViewportTest {
    private val view = Viewport(WorldPoint(100.0, 50.0), scale = 2.0, Size(480f, 480f))

    @Test
    fun `north is up and east is right`() {
        assertEquals(Offset(240f, 240f), view.toScreen(WorldPoint(100.0, 50.0)))
        assertEquals(Offset(260f, 240f), view.toScreen(WorldPoint(110.0, 50.0)))
        assertEquals(Offset(240f, 220f), view.toScreen(WorldPoint(100.0, 60.0)))
        assertEquals(WorldPoint(100.0, 60.0), view.toWorld(Offset(240f, 220f)))
    }

    @Test
    fun `what is dragged stays under the finger`() {
        val place = WorldPoint(90.0, 70.0)
        val finger = view.toScreen(place)
        val by = Offset(30f, -12f)

        assertEquals(finger + by, view.moved(finger, finger + by).toScreen(place))
    }

    @Test
    fun `what is between two fingers stays there while they zoom`() {
        val place = WorldPoint(90.0, 70.0)
        val before = view.toScreen(place)
        val after = view.moved(before, before + Offset(8f, 4f), times = 2.5)

        assertEquals(5.0, after.scale)
        assertEquals(before + Offset(8f, 4f), after.toScreen(place))
    }

    @Test
    fun `at the end of the zoom, spreading two fingers further leaves the map where it is`() {
        val finger = Offset(360f, 240f)

        assertEquals(view, view.moved(finger, finger, times = 1.5, limits = 0.5..2.0))
        assertEquals(view.toWorld(finger), view.moved(finger, finger, times = 0.1, limits = 0.5..2.0).toWorld(finger))
    }

    @Test
    fun `a picture counts as on the screen when any part of it may be, and not when it is far away`() {
        fun at(east: Double, turned: Double = 0.0) = Placement(WorldPoint(east, 50.0), width = 400.0, height = 40.0, rotationDegrees = turned)

        assertTrue(view.mayShow(at(100.0)), "in the middle")
        assertTrue(view.mayShow(at(415.0)), "its edge only") // the screen shows 120 m to each side
        assertTrue(view.mayShow(Placement(WorldPoint(100.0, 360.0), 400.0, 40.0, rotationDegrees = 90.0)), "only because it is turned")
        assertFalse(view.mayShow(at(5_000.0)))
    }
}
