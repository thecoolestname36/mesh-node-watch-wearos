// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.map

import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import kotlin.math.exp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MapViewTest {
    private val home = WorldPoint(0.0, 0.0)
    private val view = MapView().apply {
        size = Size(480f, 480f)
        opening = 1.0
        home = this@MapViewTest.home
    }

    @Test
    fun `quick turns of the bezel all count, also when nothing was drawn between them`() {
        repeat(6) { view.turn(-100f) }
        assertEquals(exp(-600 / 500.0), view.zoom, 1e-6)
    }

    @Test
    fun `quick steps of a finger all count, also when nothing was drawn between them`() {
        repeat(6) { view.move(Offset(100f, 100f), Offset(110f, 100f), 1f, fingers = 1) }
        assertEquals(-60.0, view.centre!!.east, 1e-6)
    }

    @Test
    fun `the zoom stays between 20 metres and 100 kilometres from side to side`() {
        view.turn(1e6f)
        assertEquals(480 / 20.0, view.zoom, 1e-9)
        view.turn(-1e6f)
        assertEquals(480 / 100_000.0, view.zoom, 1e-12)
    }

    @Test
    fun `two fingers zoom without letting go of the own dot, one finger lets go`() {
        view.move(Offset(100f, 100f), Offset(120f, 100f), 1.5f, fingers = 2)
        assertNull(view.chosen)
        assertEquals(1.5, view.zoom, 1e-6)
        view.home = WorldPoint(30.0, 0.0)
        assertEquals(30.0, view.centre!!.east, 1e-9, "it goes on following")

        view.move(Offset(100f, 100f), Offset(120f, 100f), 1f, fingers = 1)
        val held = view.centre
        view.home = home
        assertEquals(held, view.centre)
    }

    @Test
    fun `a drag does not change the scale, so that what is drawn only has to be moved`() {
        view.home = WorldPoint(-1.1e7, 4.8e6)
        val before = view.viewport!!.scale
        repeat(2000) { view.move(Offset(100f, 100f), Offset(103f, 113f), 1f, fingers = 1) }
        assertEquals(1.0, view.viewport!!.scale / before, 1e-9)
    }

    @Test
    fun `it is the same after Android built the app anew`() {
        view.move(Offset(100f, 100f), Offset(120f, 100f), 2f, fingers = 1)
        assertEquals(view.viewport, savedAndRestored(view).apply { size = view.size }.viewport)
        assertNull(savedAndRestored(MapView()).chosen, "it goes on following")
    }

    private fun savedAndRestored(view: MapView) = with(MapView.Saver) { restore(SaverScope { true }.save(view)!!)!! }
}
