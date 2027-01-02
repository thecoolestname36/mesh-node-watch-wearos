// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.time

import io.github.thecoolestname36.meshnode.settings.inMemory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ClocksTest {
    private val watch = Count(since = 1_000)
    private val timer = Count(since = 1_000, length = 60_000)

    @Test
    fun `a stopwatch counts up`() {
        assertEquals(listOf("0:00", "0:00", "0:01", "4:37", "1:00:00", "1:04:37"), listOf(0L, 999, 1_000, 277_000, 3_600_000, 3_877_500).map { watch.text(1_000 + it) })
        assertEquals("0:00", watch.text(0), "the clock of the watch was set back")
    }

    @Test
    fun `a timer counts down, and is done when it shows nothing more`() {
        assertEquals(listOf("1:00", "1:00", "0:59", "0:01", "0:00", "0:00"), listOf(0L, 999, 1_000, 59_999, 60_000, 99_000).map { timer.text(1_000 + it) })
        assertEquals(listOf(false, true), listOf(60_999L, 61_000).map(timer::isDone))
    }

    @Test
    fun `it is looked at again just when it shows something else`() {
        listOf(watch, timer).forEach { count ->
            listOf(1_000L, 1_001, 1_500, 1_999, 2_000, 60_500).forEach { now ->
                val next = now + count.untilNext(now)!!
                assertEquals(count.text(now), count.text(next - 2), "$count at $now")
                assert(count.text(now) != count.text(next)) { "$count at $now" }
            }
        }
        assertNull(timer.untilNext(61_000))
        assertNull(watch.toggled(5_000).untilNext(6_000))
    }

    @Test
    fun `a timer says how long it has left, and a stopwatch, a pause and one that is done say nothing`() {
        assertEquals(listOf<Long?>(60_000, 1, null), listOf(1_000L, 60_999, 61_000).map(timer::untilDone))
        assertEquals(50_000, timer.toggled(11_000).toggled(500_000).untilDone(500_000), "it went on after a pause")
        assertNull(timer.toggled(11_000).untilDone(12_000))
        assertNull(watch.untilDone(2_000))
    }

    @Test
    fun `a pause does not count`() {
        val paused = watch.toggled(11_000)
        assertEquals("0:10", paused.text(500_000))
        assertEquals("0:15", paused.toggled(500_000).text(505_000))
    }

    @Test
    fun `reset starts anew, and a paused one waits`() {
        assertEquals("0:02", watch.restarted(50_000).text(52_000))
        assertEquals("0:00", watch.toggled(11_000).restarted(50_000).text(52_000))
        assertEquals("1:00", timer.toggled(11_000).restarted(50_000).text(52_000))
        assertEquals("0:58", timer.restarted(70_000).text(72_000), "it was done, so it runs again at once")
    }

    @Test
    fun `both are still there when the app is opened again, until they are removed`() {
        val file = mutableMapOf<String, Any?>()
        val clocks = Clocks(inMemory(file))
        clocks.setStopwatch(watch.toggled(11_000))
        clocks.setTimer(timer)
        val again = Clocks(inMemory(file))
        assertEquals(watch.toggled(11_000) to timer, again.stopwatch.value to again.timer.value)
        again.setTimer(null)
        assertNull(Clocks(inMemory(file)).timer.value)
    }
}
