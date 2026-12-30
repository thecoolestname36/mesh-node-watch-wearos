// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.ui

import kotlin.test.Test
import kotlin.test.assertEquals

class FormatTest {
    @Test
    fun `distances are in feet up to a mile`() {
        assertEquals("0 ft", distanceText(0.0))
        assertEquals("328 ft", distanceText(100.0))
        assertEquals("5,279 ft", distanceText(1609.0))
        assertEquals("1.0 mi", distanceText(1609.344))
        assertEquals("6.2 mi", distanceText(10_000.0))
    }

    @Test
    fun `ages use the largest unit that fits`() {
        val now = 1_000_000
        assertEquals(listOf("now", "now", "1 min", "59 min", "1 h", "23 h", "1 d"), listOf(-30, 59, 60, 3599, 3600, 86_399, 86_400).map { ageText(now - it, now) })
        assertEquals("?", ageText(0, now))
        assertEquals(listOf("just now", "2 min ago", "age unknown"), listOf(agoText(now, now), agoText(now - 120, now), agoText(0, now)))
    }

    @Test
    fun `a position is old after two minutes, or when its time is not known`() {
        assertEquals(listOf(false, true, true), listOf(isOld(880, 1000), isOld(879, 1000), isOld(0, 1000)))
    }

    @Test
    fun `directions are the nearest of eight`() {
        assertEquals(listOf("N", "N", "NE", "E", "S", "NW", "N"), listOf(0.0, 22.0, 23.0, 90.0, 180.0, 315.0, 359.0).map(::compassText))
    }
}
