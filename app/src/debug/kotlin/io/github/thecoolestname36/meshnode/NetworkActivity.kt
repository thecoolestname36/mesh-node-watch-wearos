// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode

import io.github.thecoolestname36.meshnode.radio.Bluetooth
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.meshtastic.sdk.RadioTransport
import org.meshtastic.sdk.transport.tcp.TcpTransport

/**
 * The app, reading a radio over the network: the simulator cannot reach a real one over Bluetooth. Debug builds only.
 *
 * The radio is the one in `local.properties`, or for one start: `adb shell am start -n <this activity> --es host <address>`.
 */
class NetworkActivity : MainActivity() {
    override val bluetooth: Bluetooth? = null

    override val transports: Flow<(() -> RadioTransport)?>
        get() = flowOf((intent.getStringExtra("host") ?: BuildConfig.RADIO_HOST).takeIf { it.isNotEmpty() }?.let { host -> { TcpTransport(host) } })
}
