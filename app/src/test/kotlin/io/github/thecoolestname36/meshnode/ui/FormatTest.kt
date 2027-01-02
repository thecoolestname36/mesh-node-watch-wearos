// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.ui

import io.github.thecoolestname36.meshnode.radio.Course
import io.github.thecoolestname36.meshnode.radio.Delivery
import kotlin.test.Test
import kotlin.test.assertEquals

class FormatTest {
    @Test
    fun `a course is a direction and a speed`() {
        assertEquals("SE, 3 mph", courseText(Course(135.5, 5, 0)))
        assertEquals("N, 62 mph", courseText(Course(359.0, 100, 0)))
        assertEquals("N, 2485485 mph", courseText(Course(0.0, 4_000_000, 0)), "anybody can claim any speed")
    }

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
        val ages = listOf(-30, 59, 60, 3599, 3600, 86_399, 86_400).map { ageText(now - it, now) }
        assertEquals(listOf("now", "now", "1m", "59m", "1h", "23h", "1d"), ages)
        assertEquals("?", ageText(0, now))
        assertEquals("age unknown", agoText(0, now))
        assertEquals(listOf("just now", "2 min ago", "3 h ago", "4 d ago"), listOf(0, 120, 10_800, 345_600).map { agoText(now - it, now) })
    }

    @Test
    fun `a node is idle after six minutes, or when the time of its position is not known`() {
        assertEquals(listOf(false, false, true, true), listOf(isIdle(700, 1000), isIdle(640, 1000), isIdle(639, 1000), isIdle(0, 1000)))
    }

    @Test
    fun `directions are the nearest of eight`() {
        assertEquals(listOf("N", "N", "NE", "E", "S", "NW", "N"), listOf(0.0, 22.0, 23.0, 90.0, 180.0, 315.0, 359.0).map(::compassText))
    }

    @Test
    fun `a repeat is not said to have reached the person that a direct message is for`() {
        assertEquals("Delivered to mesh", deliveryText(Delivery.Heard, isDirect = false))
        assertEquals("Relayed, not confirmed by recipient", deliveryText(Delivery.Heard, isDirect = true))
        assertEquals("Delivered to recipient", deliveryText(Delivery.Delivered, isDirect = true))
    }

    @Test
    fun `it says how many maps were downloaded and how much room they take`() {
        assertEquals("None", mapsText(0, 0))
        assertEquals("1 file, 1 MB", mapsText(1, 100_000))
        assertEquals("12 files, 14 MB", mapsText(12, 14_400_000))
        assertEquals("12 files", mapsText(12, null))
    }
}
