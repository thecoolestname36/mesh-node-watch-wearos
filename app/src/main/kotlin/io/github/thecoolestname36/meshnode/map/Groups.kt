// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.map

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
    // Done again at many steps of the zoom, for hundreds of nodes: only numbers are compared, and only while an item is still free.
    val east = DoubleArray(items.size) { at(items[it]).east }
    val north = DoubleArray(items.size) { at(items[it]).north }
    val isTaken = BooleanArray(items.size)
    val near = IntArray(items.size)
    val groups = mutableListOf<List<T>>()
    for (first in items.indices) {
        if (isTaken[first]) continue
        var found = 0
        var count = 0
        for (i in first until items.size) {
            if (isTaken[i]) continue
            val x = east[i] - east[first]
            val y = north[i] - north[first]
            if (x * x + y * y > reach * reach) continue
            near[found++] = i
            count += size(items[i])
        }
        if (found == 1 || count < least) found = 1 // near[0] is the first one itself
        groups += List(found) { items[near[it]] }
        repeat(found) { isTaken[near[it]] = true }
    }
    return groups
}
