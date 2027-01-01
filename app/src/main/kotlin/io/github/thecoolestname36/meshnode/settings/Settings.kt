// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.settings

import android.content.SharedPreferences
import androidx.core.content.edit
import io.github.thecoolestname36.meshnode.radio.MaxAge
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The radio that the user chose, by its Bluetooth address. */
data class ChosenRadio(val address: String, val name: String)

/** What the app remembers, in one small file on the watch: the chosen radio, and for each radio what belongs to it. */
class Settings(private val file: SharedPreferences) {
    private val chosen = MutableStateFlow(file.getString(ADDRESS, null)?.let { ChosenRadio(it, file.getString(NAME, null).orEmpty()) })

    val radio: StateFlow<ChosenRadio?> = chosen.asStateFlow()

    private val off = MutableStateFlow(file.getBoolean(DISCONNECTED, false))

    /** Whether the user disconnected the radio. That lasts until the user connects again, or the app would take it from a phone. */
    val isDisconnected: StateFlow<Boolean> = off.asStateFlow()

    private val hidden = MutableStateFlow(readHidden())

    /** Takes [radio] from now on, and connects to it. */
    fun choose(radio: ChosenRadio) {
        file.edit {
            putString(ADDRESS, radio.address)
            putString(NAME, radio.name)
        }
        chosen.value = radio
        hidden.value = readHidden()
        disconnect(false)
    }

    fun disconnect(isDisconnected: Boolean) {
        file.edit { putBoolean(DISCONNECTED, isDisconnected) }
        off.value = isDisconnected
    }

    private fun readHidden() = file.getStringSet(HIDDEN + chosen.value?.address, null).orEmpty().map(String::toInt).toSet()

    /** The channels, by index, that are switched off for the map and the node list. */
    val hiddenChannels: StateFlow<Set<Int>> = hidden.asStateFlow()

    fun show(channel: Int, shown: Boolean) = hide(if (shown) hidden.value - channel else hidden.value + channel)

    fun showAll() = hide(emptySet())

    private fun hide(channels: Set<Int>) {
        hidden.value = channels
        file.edit { putStringSet(HIDDEN + chosen.value?.address, channels.map(Int::toString).toSet()) }
    }

    private val age = MutableStateFlow(MaxAge.entries.find { it.name == file.getString(MAX_AGE, null) } ?: MaxAge.Day)

    /** How old a position may be to show on the map. */
    val maxAge: StateFlow<MaxAge> = age.asStateFlow()

    fun showUpTo(maxAge: MaxAge) {
        age.value = maxAge
        file.edit { putString(MAX_AGE, maxAge.name) }
    }

    /** The channel on which each node's position last came in to the radio at [address], by node number. No radio keeps this. */
    fun fixChannels(address: String?): Map<Int, Int> = file.getStringSet(FIX_CHANNELS + address, null).orEmpty()
        .associate { it.substringBefore(' ').toInt() to it.substringAfter(' ').toInt() }

    fun keepFixChannels(address: String?, channels: Map<Int, Int>) =
        file.edit { putStringSet(FIX_CHANNELS + address, channels.map { (node, channel) -> "$node $channel" }.toSet()) }

    private companion object {
        const val ADDRESS = "radioAddress"
        const val NAME = "radioName"
        const val DISCONNECTED = "disconnected"
        const val HIDDEN = "hiddenChannels "
        const val MAX_AGE = "maxAge"
        const val FIX_CHANNELS = "fixChannels "
    }
}
