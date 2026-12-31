// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.map

import kotlin.test.Test
import kotlin.test.assertEquals

class GroupsTest {
    private fun groups(vararg east: Double, reach: Double = 10.0, sizes: List<Int> = east.map { 1 }) =
        groupsOf(east.withIndex().toList(), reach, least = 4, size = { sizes[it.index] }) { WorldPoint(it.value, 0.0) }
            .map { group -> group.map { it.index } }

    @Test
    fun `enough nodes near each other are one group, fewer are not`() {
        assertEquals(listOf(listOf(0, 1, 2, 3), listOf(4)), groups(0.0, 3.0, -3.0, 10.0, 11.0))
        assertEquals(listOf(listOf(0), listOf(1), listOf(2)), groups(0.0, 3.0, -3.0))
    }

    @Test
    fun `those that stand for several nodes count as several, but one alone is no group`() {
        assertEquals(listOf(listOf(0, 1)), groups(0.0, 3.0, sizes = listOf(3, 1)))
        assertEquals(listOf(listOf(0), listOf(1)), groups(0.0, 3.0, sizes = listOf(2, 1)))
        assertEquals(listOf(listOf(0), listOf(1)), groups(0.0, 30.0, sizes = listOf(9, 1)))
    }

    @Test
    fun `nobody is lost or counted twice`() {
        val many = DoubleArray(200) { (it * 37 % 101) * 1.7 }
        assertEquals((0..199).toList(), groups(*many).flatten().sorted())
    }
}
