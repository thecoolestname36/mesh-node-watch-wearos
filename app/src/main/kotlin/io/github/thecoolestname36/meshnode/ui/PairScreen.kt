// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TextButton
import androidx.wear.compose.material3.TextButtonDefaults
import io.github.thecoolestname36.meshnode.radio.Pairing

/** Pairs with the radio called [name], and asks for its PIN when it wants that. */
@Composable
fun PairScreen(name: String, newPairing: () -> Pairing, onPaired: () -> Unit, onOther: () -> Unit) {
    var attempt by remember { mutableIntStateOf(0) }
    val pairing = remember(attempt) { newPairing() }
    val step by pairing.step.collectAsStateWithLifecycle()
    LaunchedEffect(pairing) {
        pairing.pair()
        if (pairing.step.value == Pairing.Step.Paired) onPaired()
    }
    when (step) {
        Pairing.Step.Starting -> Message("Pairing with $name", "Cancel", onOther)
        Pairing.Step.PinWanted -> PinPad(onEnter = pairing::enter)
        Pairing.Step.Checking, Pairing.Step.Paired -> Message("Checking the PIN", "Cancel", onOther)
        Pairing.Step.Failed -> Message("Not paired. The PIN was wrong or came too late.", "Try again") { attempt++ }
        Pairing.Step.NoAnswer -> Message("Not paired. Is the radio near, and not connected to a phone?", "Try again") { attempt++ }
    }
}

/** Asks for the six digits that the radio shows, and hands them over as soon as they are complete. */
@Composable
private fun PinPad(onEnter: (String) -> Unit) = ScreenScaffold(timeText = {}) {
    var pin by remember { mutableStateOf("") } // not saved: a PIN does not leave the app
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            if (pin.isEmpty()) "PIN on the radio" else pin.padEnd(PIN_LENGTH, '·'),
            style = with(MaterialTheme.typography) { if (pin.isEmpty()) labelMedium else titleLarge.copy(letterSpacing = 3.sp) },
        )
        listOf("123", "456", "789", "⌫0").forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEach { key ->
                    TextButton(
                        onClick = {
                            pin = if (key == '⌫') pin.dropLast(1) else (pin + key).take(PIN_LENGTH)
                            if (key != '⌫' && pin.length == PIN_LENGTH) onEnter(pin)
                        },
                        modifier = Modifier.size(width = 52.dp, height = 40.dp)
                            .semantics { if (key == '⌫') contentDescription = "Delete" },
                        colors = TextButtonDefaults.filledTonalTextButtonColors(),
                        border = Look.Outline,
                    ) { Text(key.toString(), style = MaterialTheme.typography.titleMedium) }
                }
            }
        }
    }
}

private const val PIN_LENGTH = 6
