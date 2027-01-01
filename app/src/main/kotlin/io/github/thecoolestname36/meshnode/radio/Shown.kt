// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.radio

import io.github.thecoolestname36.meshnode.map.WorldPoint
import io.github.thecoolestname36.meshnode.map.toWorld
import kotlin.math.hypot
import org.meshtastic.sdk.LatLng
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

/**
 * Nodes at one spot, which share a dot because no zoom tells them apart: a square of the grid that places are rounded to, or
 * people who stand together. [top] is the one to draw.
 */
class Stack(val top: Node, val members: List<Node>)

/**
 * Puts together those of [nodes] and the own node that are at one spot: within five metres of the first of them. The rule, and
 * who is on top, are those of the official app: the own node, then a favourite, then the lowest number, which stays the same.
 */
fun Mesh.stacks(nodes: List<Node>): List<Stack> {
    val spots = mutableListOf<Pair<WorldPoint, MutableList<Node>>>()
    (listOfNotNull(own) + nodes.sortedBy { it.num }).forEach { node ->
        val place = node.fix?.place?.toWorld() ?: return@forEach
        val reach = SPOT / place.groundScale // once for each node, not for each pair of them
        val spot = spots.find { (first) ->
            val east = first.east - place.east
            val north = first.north - place.north
            east * east + north * north < reach * reach // each node is compared with all spots, so without a root
        }
        if (spot != null) spot.second += node else spots += place to mutableListOf(node)
    }
    return spots.map { (_, members) -> Stack(members.minWith(compareBy({ it.num != ownNum }, { !it.isFavourite }, { it.num })), members) }
}

internal fun LatLng.isAtSpotOf(other: LatLng): Boolean {
    val (here, there) = toWorld() to other.toWorld()
    return hypot(there.east - here.east, there.north - here.north) < SPOT / here.groundScale
}

/** Nearest first; nodes without a distance come last, the one heard most recently first. */
fun Mesh.nearestFirst(nodes: List<Node>): List<Node> =
    nodes.sortedWith(compareBy<Node, Double?>(nullsLast()) { distanceTo(it) }.thenByDescending { it.lastHeard })

/** In metres, or null when one of the two places is not known. */
fun Mesh.distanceTo(node: Node): Double? = node.fix?.let { distanceTo(it.place) }

fun Mesh.distanceTo(place: LatLng): Double? = own?.fix?.let { PositionUtils.distance(it.place, place) }

/** In degrees clockwise from north, or null when one of the two places is not known. */
fun Mesh.bearingTo(node: Node): Double? = node.fix?.let { bearingTo(it.place) }

fun Mesh.bearingTo(place: LatLng): Double? = own?.fix?.let { PositionUtils.bearing(it.place, place) }

/** In metres on the ground. The nearest zoom of the map shows 20 from side to side, so whoever is further away can be told apart. */
private const val SPOT = 5.0

/**
 * What the map and the node list show. As in the official app there are no other nodes once the user disconnected the radio, for nobody is
 * followed any more. They are kept, and show again with "Connect". The own one stays, at its last place.
 */
fun Mesh.shownWhen(isDisconnected: Boolean): Mesh = if (isDisconnected) copy(nodes = nodes.filterKeys { it == ownNum }) else this
