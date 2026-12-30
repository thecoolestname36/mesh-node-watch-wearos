// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.ui

import java.util.Locale
import kotlin.math.roundToInt

/** Feet up to a mile, then miles with one decimal, like the official Android app. */
fun distanceText(metres: Double): String =
    if (metres < METRES_PER_MILE) {
        String.format(Locale.US, "%,d ft", (metres / METRES_PER_FOOT).roundToInt())
    } else {
        String.format(Locale.US, "%,.1f mi", metres / METRES_PER_MILE)
    }

/** How long before [now] the moment [time] was, both in seconds since 1970. A [time] of 0 is not known. */
fun ageText(time: Int, now: Int): String {
    val seconds = now - time
    return when {
        time == 0 -> "?"
        seconds < 60 -> "now" // also when the clocks of the watch and the radio differ a little
        seconds < 3600 -> "${seconds / 60} min"
        seconds < 86_400 -> "${seconds / 3600} h"
        else -> "${seconds / 86_400} d"
    }
}

/** [ageText] in words: "just now", "3 min ago". */
fun agoText(time: Int, now: Int): String = when (val age = ageText(time, now)) {
    "now" -> "just now"
    "?" -> "age unknown"
    else -> "$age ago"
}

/** Whether a position from [time] is too old to be trusted. */
fun isOld(time: Int, now: Int): Boolean = time == 0 || now - time > OLD_AFTER_SECONDS

/** The nearest of the eight compass directions. */
fun compassText(degrees: Double): String = COMPASS[(degrees / 45).roundToInt().mod(COMPASS.size)]

private val COMPASS = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
private const val OLD_AFTER_SECONDS = 120
private const val METRES_PER_FOOT = 0.3048
private const val METRES_PER_MILE = 1609.344
