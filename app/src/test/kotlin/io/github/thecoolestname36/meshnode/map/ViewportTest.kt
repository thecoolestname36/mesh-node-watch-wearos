// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.map

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ViewportTest {
    private val view = Viewport(FieldPoint(100.0, 50.0), pixelsPerMetre = 2f, Size(480f, 480f))

    @Test
    fun `north is up and east is right`() {
        assertEquals(Offset(240f, 240f), view.toScreen(FieldPoint(100.0, 50.0)))
        assertEquals(Offset(260f, 240f), view.toScreen(FieldPoint(110.0, 50.0)))
        assertEquals(Offset(240f, 220f), view.toScreen(FieldPoint(100.0, 60.0)))
    }

    @Test
    fun `what is dragged stays under the finger`() {
        val place = FieldPoint(90.0, 70.0)
        val finger = view.toScreen(place)
        val by = Offset(30f, -12f)

        assertEquals(finger + by, view.copy(centre = view.dragged(by)).toScreen(place))
    }

    @Test
    fun `the picture ends at its turned edges`() {
        // 0.002 degrees north to south and 0.001 east to west, turned a quarter: about 222 m east to west, 111 m north to south.
        val placement = MapPlacement(KmlGroundOverlay(null, "a.png", north = 0.001, south = -0.001, east = 0.0005, west = -0.0005, rotationDegrees = 90.0))

        assertTrue(FieldPoint(100.0, 0.0) in placement)
        assertFalse(FieldPoint(0.0, 100.0) in placement)
    }
}
