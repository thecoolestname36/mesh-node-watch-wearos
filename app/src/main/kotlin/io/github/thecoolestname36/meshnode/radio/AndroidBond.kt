/*
 * Copyright (c) 2026 Meshtastic LLC
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 *
 * Changed for Mesh Node, 2026-12-30: for one device, and says when a PIN is wanted instead of taking it beforehand.
 */
package io.github.thecoolestname36.meshnode.radio

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat

/** The Android side of [Bond]: needs the permission BLUETOOTH_CONNECT. */
@SuppressLint("MissingPermission")
class AndroidBond(private val context: Context, private val device: BluetoothDevice) : Bond {

    override fun state(): Bond.State = device.bondState.toBondState()

    override fun create(): Boolean = device.createBond()

    override fun listen(
        onChange: (now: Bond.State, before: Bond.State) -> Unit,
        onPinWanted: (answer: (String) -> Boolean) -> Unit,
    ): AutoCloseable {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                val from = IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                if (from?.address != device.address) return
                fun extra(name: String) = intent.getIntExtra(name, BluetoothDevice.ERROR)
                when (intent.action) {
                    BluetoothDevice.ACTION_BOND_STATE_CHANGED -> onChange(
                        extra(BluetoothDevice.EXTRA_BOND_STATE).toBondState(),
                        extra(BluetoothDevice.EXTRA_PREVIOUS_BOND_STATE).toBondState(),
                    )

                    BluetoothDevice.ACTION_PAIRING_REQUEST ->
                        // A radio has a screen but no keys, so it wants the PIN it shows. Android asks for anything else itself.
                        if (extra(BluetoothDevice.EXTRA_PAIRING_VARIANT) == BluetoothDevice.PAIRING_VARIANT_PIN) {
                            onPinWanted { pin -> runCatching { device.setPin(pin.encodeToByteArray()) }.getOrDefault(false) }
                            if (isOrderedBroadcast) abortBroadcast() // or the watch would ask for it too
                        }
                }
            }
        }
        val filter = IntentFilter(BluetoothDevice.ACTION_BOND_STATE_CHANGED).apply {
            addAction(BluetoothDevice.ACTION_PAIRING_REQUEST)
            priority = IntentFilter.SYSTEM_HIGH_PRIORITY - 1 // before the pairing dialog of the watch
        }
        // Only Android's Bluetooth can send these. It has its own user id, so the receiver has to be an exported one.
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        return AutoCloseable { context.unregisterReceiver(receiver) }
    }

    private fun Int.toBondState() = when (this) {
        BluetoothDevice.BOND_BONDED -> Bond.State.Bonded
        BluetoothDevice.BOND_BONDING -> Bond.State.Bonding
        else -> Bond.State.None
    }
}
