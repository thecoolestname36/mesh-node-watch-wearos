// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.FilledIconButton
import androidx.wear.compose.material3.IconButtonDefaults

/** The check mark that says yes in a dialog, in a circle: the library's own button for it is lopsided. */
@Composable
internal fun Confirm(onClick: () -> Unit) = FilledIconButton(onClick, Modifier.size(60.dp), shapes = IconButtonDefaults.shapes(CircleShape)) {
    Row { AlertDialogDefaults.ConfirmIcon(this) }
}
