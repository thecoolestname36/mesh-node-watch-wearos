// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.ColorScheme

/** The colours of a state park: pine, fern and bark, on the black of the woods at night. */
object Look {
    /** Woods at night. */
    val Ground = Color(0xFF0E150F)

    /** Of whatever has an [Outline]. Most watches have a screen that is off where it is black. */
    val Black = Color.Black

    /** Fern. Several nodes in one are black, with this around them. */
    val Node = Color(0xFF7DB56B)

    /** A lake: the one thing that is neither green nor brown, to be found at a glance. */
    val Own = Color(0xFF3E93B0)

    /** Birch bark. */
    val Text = Color(0xFFF1EFE6)

    /** Clay. */
    val Warning = Color(0xFFDB9270)

    /** The connection is being made, and there is none: the colours of the official app. Each comes with an icon of its own. */
    val Connecting = Color(0xFFFF8800)
    val NotConnected = Color(0xFFE05252)

    /** Of the X that folds up an offer. */
    val Dismiss = NotConnected

    /** How much an idle node still shows. */
    const val IDLE_OPACITY = 0.55f

    /** What is left of the brightness of the map picture, so that dots and names stand out. */
    const val PICTURE_BRIGHTNESS = 0.55f

    /** Around whatever is black: a row of a list, a message of somebody else, a button on the map. */
    val Outline = BorderStroke(1.5.dp, Node)

    private val Pine = Color(0xFF274430)
    private val Bark = Color(0xFF4A3626)
    private val Sand = Color(0xFFC9AA8C)

    /** The same for the buttons and lists of all screens. */
    val Colours = ColorScheme(
        primary = Node,
        primaryDim = Color(0xFF6C985F),
        primaryContainer = Pine,
        onPrimary = Color(0xFF0D1F0F),
        onPrimaryContainer = Color(0xFFD3E8D0),
        secondary = Sand,
        secondaryDim = Color(0xFFAB8D70),
        secondaryContainer = Bark,
        onSecondary = Color(0xFF2B1C10),
        onSecondaryContainer = Color(0xFFF0DFCF),
        tertiary = Color(0xFF9CCBDA),
        tertiaryDim = Color(0xFF7BAFC0),
        tertiaryContainer = Color(0xFF214854),
        onTertiary = Color(0xFF0C2A33),
        onTertiaryContainer = Color(0xFFD0EAF2),
        surfaceContainerLow = Black,
        surfaceContainer = Black,
        surfaceContainerHigh = Color(0xFF16241A),
        onSurface = Text,
        onSurfaceVariant = Color(0xFFCBC3B6),
        outline = Color(0xFF93897B),
        outlineVariant = Color(0xFF544A3E),
        background = Black,
        onBackground = Text,
    )
}
