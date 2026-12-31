// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.map

import kotlin.math.hypot

/**
 * Puts together what would cover each other on the map: any [least] or more within [reach] of one of them. What stays alone is
 * a group of one.
 *
 * The groups depend on the order of [items], but not on what part of the map is shown, so they stay while it is dragged.
 *
 * @param reach in metres of the flat world
 * @param size how many an item counts for
 */
fun <T> groupsOf(items: List<T>, reach: Double, least: Int, size: (T) -> Int, at: (T) -> WorldPoint): List<List<T>> {
    val left = items.toMutableList()
    val groups = mutableListOf<List<T>>()
    while (left.isNotEmpty()) {
        val place = at(left.first())
        val near = left.filter { at(it).let { other -> hypot(other.east - place.east, other.north - place.north) <= reach } }
        val group = if (near.size > 1 && near.sumOf(size) >= least) near else listOf(left.first())
        groups += group
        left.removeAll(group)
    }
    return groups
}
