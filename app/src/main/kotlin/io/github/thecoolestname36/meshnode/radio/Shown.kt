// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.radio

import org.meshtastic.sdk.PositionUtils

/**
 * The other nodes that the map and the node list show when the channels in [hidden] are switched off.
 *
 * With every channel on that is all of them. Otherwise it is those whose position came in on a channel that is on; a node
 * whose channel is not known yet stays hidden, because it could belong to one that is off.
 */
fun Mesh.shown(hidden: Set<Int>): List<Node> {
    val others = nodes.values.filter { it.num != ownNum }
    if (channels.none { it.index in hidden }) return others
    return others.filter { node -> fixChannels[node.num].let { it != null && it !in hidden } }
}

/** How old a position may be to show on the map. The steps are those of the official Android app. */
enum class MaxAge(val seconds: Int) {
    Hour(3600),
    EightHours(8 * 3600),
    Day(86_400),
    TwoDays(2 * 86_400),
    Any(Int.MAX_VALUE),
}

/**
 * Those of [shown] that have a position, and one that is not older than [maxAge]. When it is not known how old a position is,
 * it shows only when any age will do. The node list shows the others too.
 */
fun Mesh.onMap(hidden: Set<Int>, maxAge: MaxAge, now: Int): List<Node> = shown(hidden).filter { node ->
    node.fix != null && (maxAge == MaxAge.Any || node.fix.time != 0 && now - node.fix.time <= maxAge.seconds)
}

/** Nearest first; nodes without a distance come last, the one heard most recently first. */
fun Mesh.nearestFirst(nodes: List<Node>): List<Node> =
    nodes.sortedWith(compareBy<Node, Double?>(nullsLast()) { distanceTo(it) }.thenByDescending { it.lastHeard })

/** In metres, or null when one of the two places is not known. */
fun Mesh.distanceTo(node: Node): Double? = between(node) { from, to -> PositionUtils.distance(from.place, to.place) }

/** In degrees clockwise from north, or null when one of the two places is not known. */
fun Mesh.bearingTo(node: Node): Double? = between(node) { from, to -> PositionUtils.bearing(from.place, to.place) }

private fun Mesh.between(node: Node, measure: (Fix, Fix) -> Double): Double? {
    val from = own?.fix ?: return null
    val to = node.fix ?: return null
    return measure(from, to)
}
