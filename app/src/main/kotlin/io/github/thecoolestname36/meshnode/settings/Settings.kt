// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.settings

import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What the app remembers about one radio, in one small file on the watch. */
class Settings(private val file: SharedPreferences) {
    private val hidden = MutableStateFlow(file.getStringSet(HIDDEN, null).orEmpty().map(String::toInt).toSet())

    /** The channels, by index, that are switched off for the map and the node list. */
    val hiddenChannels: StateFlow<Set<Int>> = hidden.asStateFlow()

    fun show(channel: Int, shown: Boolean) = hide(if (shown) hidden.value - channel else hidden.value + channel)

    fun showAll() = hide(emptySet())

    private fun hide(channels: Set<Int>) {
        hidden.value = channels
        file.edit { putStringSet(HIDDEN, channels.map(Int::toString).toSet()) }
    }

    /** The channel on which each node's position last came in, by node number. The radio does not keep this. */
    var fixChannels: Map<Int, Int>
        get() = file.getStringSet(FIX_CHANNELS, null).orEmpty()
            .associate { it.substringBefore(' ').toInt() to it.substringAfter(' ').toInt() }
        set(channels) = file.edit { putStringSet(FIX_CHANNELS, channels.map { (node, channel) -> "$node $channel" }.toSet()) }

    private companion object {
        const val HIDDEN = "hiddenChannels"
        const val FIX_CHANNELS = "fixChannels"
    }
}
