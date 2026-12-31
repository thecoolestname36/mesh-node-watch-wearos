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

/** What the app remembers, in one small file on the watch: the chosen radio and what belongs to it. */
class Settings(private val file: SharedPreferences) {
    private val hidden = MutableStateFlow(file.getStringSet(HIDDEN, null).orEmpty().map(String::toInt).toSet())

    private val chosen = MutableStateFlow(file.getString(ADDRESS, null)?.let { ChosenRadio(it, file.getString(NAME, null).orEmpty()) })

    val radio: StateFlow<ChosenRadio?> = chosen.asStateFlow()

    /** Takes [radio] from now on. The channels of another radio mean nothing for it, so they are forgotten. */
    fun choose(radio: ChosenRadio) {
        if (radio.address != chosen.value?.address) {
            file.edit {
                clear()
                putString(MAX_AGE, age.value.name) // this one is about the map, not about the radio
            }
            hidden.value = emptySet()
        }
        file.edit {
            putString(ADDRESS, radio.address)
            putString(NAME, radio.name)
        }
        chosen.value = radio
    }

    /** The channels, by index, that are switched off for the map and the node list. */
    val hiddenChannels: StateFlow<Set<Int>> = hidden.asStateFlow()

    fun show(channel: Int, shown: Boolean) = hide(if (shown) hidden.value - channel else hidden.value + channel)

    fun showAll() = hide(emptySet())

    private fun hide(channels: Set<Int>) {
        hidden.value = channels
        file.edit { putStringSet(HIDDEN, channels.map(Int::toString).toSet()) }
    }

    private val age = MutableStateFlow(MaxAge.entries.find { it.name == file.getString(MAX_AGE, null) } ?: MaxAge.Day)

    /** How old a position may be to show on the map. */
    val maxAge: StateFlow<MaxAge> = age.asStateFlow()

    fun showUpTo(maxAge: MaxAge) {
        age.value = maxAge
        file.edit { putString(MAX_AGE, maxAge.name) }
    }

    /** The channel on which each node's position last came in, by node number. The radio does not keep this. */
    var fixChannels: Map<Int, Int>
        get() = file.getStringSet(FIX_CHANNELS, null).orEmpty()
            .associate { it.substringBefore(' ').toInt() to it.substringAfter(' ').toInt() }
        set(channels) = file.edit { putStringSet(FIX_CHANNELS, channels.map { (node, channel) -> "$node $channel" }.toSet()) }

    private companion object {
        const val ADDRESS = "radioAddress"
        const val NAME = "radioName"
        const val HIDDEN = "hiddenChannels"
        const val MAX_AGE = "maxAge"
        const val FIX_CHANNELS = "fixChannels"
    }
}
