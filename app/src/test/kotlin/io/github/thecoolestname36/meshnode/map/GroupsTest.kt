// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.map

import kotlin.test.Test
import kotlin.test.assertEquals

class GroupsTest {
    private fun groups(vararg east: Double, reach: Double = 10.0) =
        groupsOf(east.withIndex().toList(), reach, least = 4) { WorldPoint(it.value, 0.0) }.map { group -> group.map { it.index } }

    @Test
    fun `enough nodes near each other are one group, fewer are not`() {
        assertEquals(listOf(listOf(0, 1, 2, 3), listOf(4)), groups(0.0, 3.0, -3.0, 10.0, 11.0))
        assertEquals(listOf(listOf(0), listOf(1), listOf(2)), groups(0.0, 3.0, -3.0))
    }

    @Test
    fun `two at the same place are a group, however near the map is`() {
        assertEquals(listOf(listOf(0, 2), listOf(1)), groups(5.0, 6.0, 5.0))
        assertEquals(listOf(listOf(0, 2), listOf(1)), groups(5.0, 6.0, 5.0, reach = 0.0))
    }

    @Test
    fun `nobody is lost or counted twice`() {
        val many = DoubleArray(200) { (it * 37 % 101) * 1.7 }
        assertEquals((0..199).toList(), groups(*many).flatten().sorted())
    }
}
