// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode

import org.meshtastic.sdk.transport.tcp.TcpTransport

/** The app, reading a radio over the network instead of Bluetooth: the simulator has no Bluetooth. Debug builds only. */
class NetworkActivity : MainActivity() {
    override fun transport() = BuildConfig.RADIO_HOST.takeIf { it.isNotEmpty() }?.let { TcpTransport(it) }
}
