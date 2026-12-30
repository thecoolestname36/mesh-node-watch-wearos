// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.ui

import androidx.compose.ui.graphics.Color

/** The colours of the map. The other screens use the colours of the watch. */
object Look {
    val Ground = Color(0xFF0C1210)
    val Node = Color(0xFFFF62B5)
    val Own = Color(0xFF1688E0)
    val Text = Color.White
    val Warning = Color(0xFFFFB45E)

    /** How much an idle node still shows. */
    const val IDLE_OPACITY = 0.55f

    /** What is left of the brightness of the map picture, so that dots and names stand out. */
    const val PICTURE_BRIGHTNESS = 0.55f
}
