// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScrollProgress
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.FilledIconButton
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.lazy.TransformationSpec
import androidx.wear.compose.material3.lazy.TransformedContainerPainterScope

/** The check mark that says yes in a dialog, in a circle: the library's own button for it is lopsided. */
@Composable
internal fun Confirm(onClick: () -> Unit) = FilledIconButton(onClick, Modifier.size(60.dp), shapes = IconButtonDefaults.shapes(CircleShape)) {
    Row { AlertDialogDefaults.ConfirmIcon(this) }
}

/** For the questions: Wear OS would make their rows smaller towards the round edge, which no list of this app does. */
internal object NoShrinking : TransformationSpec {
    override fun getTransformedHeight(measuredHeight: Int, scrollProgress: TransformingLazyColumnItemScrollProgress) = measuredHeight

    override fun GraphicsLayerScope.applyContentTransformation(scrollProgress: TransformingLazyColumnItemScrollProgress) = Unit

    override fun GraphicsLayerScope.applyContainerTransformation(scrollProgress: TransformingLazyColumnItemScrollProgress) = Unit

    override fun TransformedContainerPainterScope.createTransformedContainerPainter(painter: Painter, shape: Shape, border: BorderStroke?) = painter
}
