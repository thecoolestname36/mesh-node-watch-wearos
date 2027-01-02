// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.ui

import io.github.thecoolestname36.meshnode.radio.Course
import io.github.thecoolestname36.meshnode.radio.MaxAge
import io.github.thecoolestname36.meshnode.radio.expires
import java.util.Locale
import kotlin.math.roundToInt
import org.meshtastic.proto.Waypoint

/** Feet up to a mile, then miles with one decimal, like the official Android app. */
fun distanceText(metres: Double): String =
    if (metres < METRES_PER_MILE) {
        String.format(Locale.US, "%,d ft", (metres / METRES_PER_FOOT).roundToInt())
    } else {
        String.format(Locale.US, "%,.1f mi", metres / METRES_PER_MILE)
    }

/** How long before [now] the moment [time] was, both in seconds since 1970: now, 12m, 3h, 2d. A [time] of 0 is not known. */
fun ageText(time: Int, now: Int): String {
    val seconds = now - time
    return when {
        time == 0 -> "?"
        seconds < 60 -> "now" // also when the clocks of the watch and the radio differ a little
        seconds < 3600 -> "${seconds / 60}m"
        seconds < 86_400 -> "${seconds / 3600}h"
        else -> "${seconds / 86_400}d"
    }
}

/** The same in words: just now, 12 min ago. */
fun agoText(time: Int, now: Int): String {
    val seconds = now - time
    return when {
        time == 0 -> "age unknown"
        seconds < 60 -> "just now"
        seconds < 3600 -> "${seconds / 60} min ago"
        seconds < 86_400 -> "${seconds / 3600} h ago"
        else -> "${seconds / 86_400} d ago"
    }
}

/** When a waypoint goes away by itself: Never, or in 3 h. */
fun expiryText(waypoint: Waypoint, now: Int): String {
    val seconds = waypoint.expire - now
    return when {
        !waypoint.expires -> "Never"
        seconds < 60 -> "In less than a minute"
        seconds < 3600 -> "In ${seconds / 60} min"
        seconds < 86_400 -> "In ${(seconds + 1800) / 3600} h"
        else -> "In ${(seconds + 43_200) / 86_400} d"
    }
}

/** Whether a position from [time] is so old that the node may have gone. */
fun isIdle(time: Int, now: Int): Boolean = time == 0 || now - time > IDLE_AFTER_SECONDS

/** The nearest of the eight compass directions. */
fun compassText(degrees: Double): String = COMPASS[(degrees / 45).roundToInt().mod(COMPASS.size)]

fun maxAgeText(maxAge: MaxAge): String = when (maxAge) {
    MaxAge.Hour -> "The last hour"
    MaxAge.EightHours -> "The last 8 hours"
    MaxAge.Day -> "The last day"
    MaxAge.TwoDays -> "The last 2 days"
    MaxAge.Any -> "Any time"
}

/** How much was downloaded. @param bytes null while that is not known */
fun mapsText(count: Int, bytes: Long?): String {
    if (count == 0) return "None"
    val files = if (count == 1) "1 file" else "$count files"
    return if (bytes == null) files else "$files, ${(bytes / 1e6).roundToInt().coerceAtLeast(1)} MB"
}

/** Which way a node moves, and how fast. */
fun courseText(course: Course): String =
    "${compassText(course.degrees)}, ${(course.kilometresPerHour * 1000.0 / METRES_PER_MILE).roundToInt()} mph"

private val COMPASS = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")

/** A radio that stands still tells its position every five minutes, and that must be able to arrive a little late. */
private const val IDLE_AFTER_SECONDS = 6 * 60

private const val METRES_PER_FOOT = 0.3048
private const val METRES_PER_MILE = 1609.344
