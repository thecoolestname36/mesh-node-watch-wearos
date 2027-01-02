// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.time

import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * A stopwatch, or a timer when it has a [length]. All times are in milliseconds.
 *
 * @param since when it was last started, in milliseconds since 1970, or null while it is paused. So it goes on while the app is closed.
 * @param before how long it had run until then
 */
data class Count(val since: Long?, val before: Long = 0, val length: Long? = null) {
    fun elapsed(now: Long): Long = before + (since?.let { now - it } ?: 0).coerceAtLeast(0) // the watch may have set its clock back

    /** Whether the time of a timer is up. */
    fun isDone(now: Long) = length != null && elapsed(now) >= length

    /** Pauses it, or lets it go on. */
    fun toggled(now: Long) = if (since == null) copy(since = now) else copy(since = null, before = elapsed(now))

    /** From the start again. A paused one waits there, but a timer that is done runs at once. */
    fun restarted(now: Long) = copy(since = now.takeIf { since != null || isDone(now) }, before = 0)

    /** What it shows: 4:37, or 1:04:37. A timer shows what is left, so the last second is 0:01. */
    fun text(now: Long): String {
        val seconds = if (length == null) elapsed(now) / 1000 else ((length - elapsed(now)).coerceAtLeast(0) + 999) / 1000
        val rest = "%02d".format(seconds % 60)
        return if (seconds < 3600) "${seconds / 60}:$rest" else "${seconds / 3600}:${"%02d".format(seconds / 60 % 60)}:$rest"
    }

    /** How long until it shows something else, or null when it does not. */
    fun untilNext(now: Long): Long? = when {
        since == null || isDone(now) -> null
        length == null -> 1000 - elapsed(now) % 1000
        else -> (length - elapsed(now) - 1) % 1000 + 1
    }

    /** How long until the time of a timer is up, or null when nothing runs towards that. */
    fun untilDone(now: Long): Long? = if (length == null || since == null || isDone(now)) null else length - elapsed(now)
}

/** The stopwatch and the timer, each null while there is none. They are kept in [file], so they are still there when the app is closed. */
class Clocks(private val file: SharedPreferences) {
    private val first = MutableStateFlow(read(STOPWATCH))
    private val second = MutableStateFlow(read(TIMER))

    val stopwatch: StateFlow<Count?> = first.asStateFlow()
    val timer: StateFlow<Count?> = second.asStateFlow()

    fun setStopwatch(count: Count?) = keep(STOPWATCH, first, count)

    fun setTimer(count: Count?) = keep(TIMER, second, count)

    private fun keep(key: String, state: MutableStateFlow<Count?>, count: Count?) {
        file.edit { putString(key, count?.run { "${since ?: ""} $before ${length ?: ""}" }) }
        state.value = count
    }

    private fun read(key: String): Count? = file.getString(key, null)?.split(' ')?.let { (since, before, length) ->
        Count(since.toLongOrNull(), before.toLong(), length.toLongOrNull())
    }

    private companion object {
        const val STOPWATCH = "stopwatch"
        const val TIMER = "timer"
    }
}
