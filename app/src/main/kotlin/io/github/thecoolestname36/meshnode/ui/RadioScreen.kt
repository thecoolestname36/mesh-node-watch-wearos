// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.ui

import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import io.github.thecoolestname36.meshnode.radio.Bluetooth
import io.github.thecoolestname36.meshnode.radio.NearbyRadio
import io.github.thecoolestname36.meshnode.settings.ChosenRadio

/** Finds a radio and pairs with it. */
@Composable
fun RadioScreen(bluetooth: Bluetooth, added: List<ChosenRadio>, onPaired: (ChosenRadio) -> Unit) {
    var isAllowed by remember { mutableStateOf(bluetooth.isAllowed()) }
    var isOn by remember { mutableStateOf(bluetooth.isOn()) }
    LifecycleResumeEffect(Unit) { // both can be changed outside the app
        isAllowed = bluetooth.isAllowed()
        isOn = bluetooth.isOn()
        onPauseOrDispose { }
    }
    var picked by remember { mutableStateOf<NearbyRadio?>(null) }

    val radio = picked
    when {
        !isAllowed -> AskToAllow(onAnswer = { isAllowed = bluetooth.isAllowed() })

        !isOn -> {
            val turnOn = rememberLauncherForActivityResult(StartActivityForResult()) { isOn = bluetooth.isOn() }
            val context = LocalContext.current
            Message("Bluetooth is off", "Turn on") {
                // Should a watch not let an app ask for this, then it can be done in the settings.
                runCatching { turnOn.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) }
                    .onFailure { runCatching { context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) } }
            }
        }

        radio == null -> RadioList(bluetooth, added, onPick = { picked = it })

        else -> PairScreen(
            radio.name,
            newPairing = { bluetooth.pairing(radio.address) },
            onPaired = { onPaired(ChosenRadio(radio.address, radio.name)) },
            onOther = { picked = null },
        )
    }
}

@Composable
private fun AskToAllow(onAnswer: () -> Unit) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    var isFinal by rememberSaveable { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(RequestMultiplePermissions()) { answers ->
        // After two refusals, also in earlier days, Android refuses by itself without asking anybody.
        isFinal = answers.filterValues { !it }.keys.any { activity?.shouldShowRequestPermissionRationale(it) == false }
        onAnswer()
    }
    if (isFinal) {
        Message("Mesh Node needs Bluetooth. You can allow \"Nearby devices\" in the settings", "Settings") {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
        }
    } else {
        Message("Mesh Node needs Bluetooth to find your radio", "Allow") { ask.launch(Bluetooth.PERMISSIONS) }
    }
}

@Composable
private fun RadioList(bluetooth: Bluetooth, added: List<ChosenRadio>, onPick: (NearbyRadio) -> Unit) {
    val radios by remember { bluetooth.nearby() }.collectAsStateWithLifecycle(emptyList())
    val list = rememberTransformingLazyColumnState()
    val shape = rememberTransformationSpec() // rows get smaller towards the round edge
    ScreenScaffold(list) { padding ->
        TransformingLazyColumn(state = list, contentPadding = padding.aboveMenu()) {
            item {
                ListHeader(Modifier.transformedHeight(this, shape), transformation = SurfaceTransformation(shape)) {
                    Text(if (radios.isEmpty()) "Looking for radios" else "Add radio")
                }
            }
            items(radios, key = { it.address }) { radio ->
                FilledTonalButton(
                    border = Look.Outline,
                    onClick = { onPick(radio) },
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, shape),
                    transformation = SurfaceTransformation(shape),
                    secondaryLabel = { Text(if (added.any { it.address == radio.address }) "Added already" else strengthText(radio.strength)) },
                    label = { Text(radio.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
            item {
                Text(
                    "A radio that is connected to a phone does not show here.",
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).transformedHeight(this, shape),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

/** A sentence, and a button that does something about it. */
@Composable
internal fun Message(text: String, action: String, onAction: () -> Unit) = ScreenScaffold {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text, textAlign = TextAlign.Center)
        Button(onAction) { Text(action) }
    }
}

private fun strengthText(dBm: Int?): String = when {
    dBm == null -> "Signal not known"
    dBm >= -70 -> "Strong signal"
    dBm >= -85 -> "Fair signal"
    else -> "Weak signal"
}
