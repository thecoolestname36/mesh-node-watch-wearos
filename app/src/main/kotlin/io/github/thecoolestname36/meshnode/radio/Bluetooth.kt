// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.radio

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.runningFold
import org.meshtastic.sdk.MeshtasticException
import org.meshtastic.sdk.RadioTransport
import org.meshtastic.sdk.transport.ble.BleResilience
import org.meshtastic.sdk.transport.ble.BleScanner
import org.meshtastic.sdk.transport.ble.BleTransport
import kotlin.time.Duration.Companion.seconds

/** A radio that the watch hears. [strength] is in dBm: the closer to zero, the stronger. */
data class NearbyRadio(val address: String, val name: String, val strength: Int?)

/** Finds radios over Bluetooth, and pairs and connects with one. */
class Bluetooth(private val context: Context) {
    private val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter

    fun isAllowed() = PERMISSIONS.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    fun isOn() = adapter?.isEnabled == true

    /** Whether Android is still paired with the radio at [address]: that can be undone in the settings of the watch. */
    @SuppressLint("MissingPermission") // asked for before
    fun isPaired(address: String) = adapter?.getRemoteDevice(address)?.bondState == BluetoothDevice.BOND_BONDED

    /** The radios in reach that are not connected to another app, in the order in which they were first heard. */
    fun nearby(): Flow<List<NearbyRadio>> = BleScanner.scan()
        .runningFold(emptyMap<String, NearbyRadio>()) { heard, radio ->
            // Not every message of a radio carries its name.
            val name = radio.name ?: heard[radio.address]?.name ?: "Radio ${radio.address.takeLast(5)}"
            heard + (radio.address to NearbyRadio(radio.address, name, radio.rssi))
        }
        .map { it.values.toList() }
        .retryWhen { cause, _ -> (cause is MeshtasticException).also { if (it) delay(5.seconds) } } // Android limits how often to look

    fun pairing(address: String) = Pairing(AndroidBond(context, checkNotNull(adapter).getRemoteDevice(address)))

    /** The way to a paired radio, tuned like in the official Android app. For one session: it is to be closed afterwards. */
    fun transport(address: String): RadioTransport = OneSession(
        BleTransport(address, BleResilience(autoConnectFallback = true, refreshStaleGattCache = true, refreshGattCacheAfterFailures = 3)) {
            logging { identifier = "radio" } // or its address would start every warning in the log of the watch
        },
    )

    /** The Bluetooth of the SDK holds on to a radio, ready to connect again, until it is shut down. */
    private class OneSession(private val inner: BleTransport) : RadioTransport by inner, AutoCloseable {
        override fun close() = inner.shutdown()
    }

    companion object {
        val PERMISSIONS = arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    }
}
