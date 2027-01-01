// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.settings

import android.content.SharedPreferences
import androidx.core.content.edit
import io.github.thecoolestname36.meshnode.radio.Fix
import io.github.thecoolestname36.meshnode.radio.MaxAge
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.meshtastic.sdk.LatLng

/** The radio that the user chose, by its Bluetooth address. */
data class ChosenRadio(val address: String, val name: String)

/** What the app remembers, in one small file on the watch: the radios that the user added, and for each what belongs to it. */
class Settings(private val file: SharedPreferences) {
    private val added = MutableStateFlow(
        file.getStringSet(RADIOS, null)?.map { ChosenRadio(it.substringBefore(' '), it.substringAfter(' ')) }?.byName()
            // From when there was only one.
            ?: listOfNotNull(file.getString(ADDRESS, null)?.let { ChosenRadio(it, file.getString(NAME, null).orEmpty()) }),
    )

    /** All that the user added, by name. */
    val radios: StateFlow<List<ChosenRadio>> = added.asStateFlow()

    private val chosen = MutableStateFlow(added.value.find { it.address == file.getString(ADDRESS, null) })

    /** The one in use, if any. */
    val radio: StateFlow<ChosenRadio?> = chosen.asStateFlow()

    private val off = MutableStateFlow(file.getBoolean(DISCONNECTED, false))

    /** Whether the user disconnected the radio. That lasts until the user connects again, or the app would take it from a phone. */
    val isDisconnected: StateFlow<Boolean> = off.asStateFlow()

    private val hidden = MutableStateFlow(readHidden())

    /** Takes [radio] from now on, and connects to it. One that is added already keeps its name. */
    fun choose(radio: ChosenRadio) {
        val known = added.value.find { it.address == radio.address }
        if (known == null) keep(added.value + radio)
        use(known ?: radio)
        disconnect(false)
    }

    /** The radio at [address] told its own [name], which says more than the one that it has on Bluetooth. */
    fun rename(address: String, name: String) {
        keep(added.value.map { if (it.address == address) it.copy(name = name) else it })
        chosen.value = added.value.find { it.address == chosen.value?.address }
    }

    fun remove(address: String) {
        keep(added.value.filterNot { it.address == address })
        file.edit {
            remove(HIDDEN + address)
            remove(FIX_CHANNELS + address)
            remove(OWN_FIX + address)
            remove(WAYPOINT_CHANNEL + address)
        }
        if (chosen.value?.address == address) use(null)
    }

    private fun List<ChosenRadio>.byName() = sortedBy { it.name.lowercase() }

    private fun use(radio: ChosenRadio?) {
        file.edit { putString(ADDRESS, radio?.address) }
        chosen.value = radio
        hidden.value = readHidden()
    }

    private fun keep(radios: List<ChosenRadio>) {
        file.edit { putStringSet(RADIOS, radios.map { "${it.address} ${it.name}" }.toSet()) }
        added.value = radios.byName()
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

    private val withWaypoints = MutableStateFlow(file.getBoolean(WAYPOINTS, true))

    /** Whether the map shows waypoints. */
    val showsWaypoints: StateFlow<Boolean> = withWaypoints.asStateFlow()

    fun showWaypoints(shown: Boolean) {
        withWaypoints.value = shown
        file.edit { putBoolean(WAYPOINTS, shown) }
    }

    private val automatic = MutableStateFlow(if (file.contains(AUTOMATIC_MAPS)) file.getBoolean(AUTOMATIC_MAPS, false) else null)

    /** Whether the app downloads the map of what is on the screen by itself. Null until the user chose. */
    val automaticMaps: StateFlow<Boolean?> = automatic.asStateFlow()

    fun downloadMaps(byItself: Boolean) {
        automatic.value = byItself
        file.edit { putBoolean(AUTOMATIC_MAPS, byItself) }
    }

    /** The channel, by index, to which the last new waypoint went, or null. It is the first choice for the next one. */
    var waypointChannel: Int?
        get() = file.getInt(WAYPOINT_CHANNEL + chosen.value?.address, -1).takeIf { it >= 0 }
        set(channel) = file.edit { putInt(WAYPOINT_CHANNEL + chosen.value?.address, channel ?: -1) }

    /** The channel on which each node's position last came in to the radio at [address], by node number. No radio keeps this. */
    fun fixChannels(address: String?): Map<Int, Int> = file.getStringSet(FIX_CHANNELS + address, null).orEmpty()
        .associate { it.substringBefore(' ').toInt() to it.substringAfter(' ').toInt() }

    fun keepFixChannels(address: String?, channels: Map<Int, Int>) =
        file.edit { putStringSet(FIX_CHANNELS + address, channels.map { (node, channel) -> "$node $channel" }.toSet()) }

    /** Where the radio at [address] was last, for the next time that it does not know. */
    fun ownFix(address: String?): Fix? = file.getString(OWN_FIX + address, null)?.split(' ')?.let { (latitude, longitude, time, within) ->
        Fix(LatLng(latitude.toDouble(), longitude.toDouble()), time.toInt(), within.toDoubleOrNull())
    }

    fun keepOwnFix(address: String?, fix: Fix) =
        file.edit { putString(OWN_FIX + address, fix.run { "${place.latitude} ${place.longitude} $time ${within ?: ""}" }) }

    private companion object {
        const val RADIOS = "radios"
        const val ADDRESS = "radioAddress"
        const val NAME = "radioName"
        const val DISCONNECTED = "disconnected"
        const val HIDDEN = "hiddenChannels "
        const val MAX_AGE = "maxAge"
        const val FIX_CHANNELS = "fixChannels "
        const val OWN_FIX = "ownFix "
        const val WAYPOINTS = "waypoints"
        const val AUTOMATIC_MAPS = "automaticMaps"
        const val WAYPOINT_CHANNEL = "waypointChannel "
    }
}
