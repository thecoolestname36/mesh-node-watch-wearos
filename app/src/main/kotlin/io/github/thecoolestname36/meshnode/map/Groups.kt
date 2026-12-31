// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.map

import kotlin.math.hypot

/**
 * Puts together what would cover each other on the map: any [least] or more within [reach] of one of them, and any two at
 * exactly the same place, which no zoom can take apart. What stays alone is a group of one.
 *
 * The groups depend on the order of [items], but not on what part of the map is shown, so they stay while it is dragged.
 *
 * @param reach in metres of the flat world
 */
fun <T> groupsOf(items: List<T>, reach: Double, least: Int, at: (T) -> WorldPoint): List<List<T>> {
    val left = items.toMutableList()
    val groups = mutableListOf<List<T>>()
    while (left.isNotEmpty()) {
        val place = at(left.first())
        val near = left.filter { at(it).let { other -> hypot(other.east - place.east, other.north - place.north) <= reach } }
        val group = if (near.size >= least) near else left.filter { at(it) == place }
        groups += group
        left.removeAll(group)
    }
    return groups
}
