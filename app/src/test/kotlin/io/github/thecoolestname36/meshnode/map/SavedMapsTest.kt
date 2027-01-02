// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.map

import io.github.thecoolestname36.meshnode.map.SavedMaps.Saving
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.meshtastic.sdk.LatLng
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

class SavedMapsTest {
    private val folder = Files.createTempDirectory("maps").toFile()
    private val asked = mutableListOf<String>()
    private val picture = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2, 3)
    private val summit = LatLng(41.3126, -74.0068).toWorld()
    private val nextValley = LatLng(41.3126, -73.9268).toWorld() // about 4 miles away

    private fun maps(fetch: (String) -> ByteArray = { picture }) = SavedMaps(File(folder, "maps"), fetch = { asked += it; fetch(it) })

    @AfterTest
    fun removeFolder() {
        folder.deleteRecursively()
    }

    @Test
    fun `saving a place brings every level, and it is still there the next time`() = runBlocking {
        val maps = maps()
        maps.save(summit)

        assertEquals(TopoSheet.LEVELS.map { TopoSheet.around(summit, it) }.toSet(), maps.sheets.value)
        assertEquals(TopoSheet.LEVELS.map { TopoSheet.around(summit, it).address }, asked, "the finest first")
        assertEquals(Saving.No, maps.saving.value)
        assertEquals(maps.sheets.value, maps().sheets.value)
        assertContentEquals(picture, maps().read(TopoSheet.around(summit, 16)))
    }

    @Test
    fun `another place on the same rough map only needs the finest`() = runBlocking {
        val maps = maps()
        maps.save(summit)
        asked.clear()
        maps.save(nextValley)
        maps.save(nextValley)

        assertEquals(listOf(TopoSheet.around(nextValley, 16).address), asked)
        assertEquals(4, maps.sheets.value.size)
    }

    @Test
    fun `while maps come it says how many of them are here`() = runBlocking {
        val told = mutableListOf<Saving>()
        lateinit var maps: SavedMaps
        maps = maps { picture.also { told += maps.saving.value } }
        maps.save(summit)
        maps.save(nextValley)
        maps.save(nextValley)

        assertEquals(listOf<Saving>(Saving.Busy(0, 3), Saving.Busy(1, 3), Saving.Busy(2, 3), Saving.Busy(0, 1)), told)
        assertEquals(Saving.No, maps.saving.value)
    }

    @Test
    fun `without internet it says so, and it can be tried again`() = runBlocking {
        var online = false
        val maps = maps { if (online) picture else throw IOException("no network") }
        withTimeout(5_000) {
            val first = launch { maps.save(summit) }
            maps.saving.first { it == Saving.Failed }
            assertEquals(emptySet(), maps.sheets.value)

            online = true
            maps.save(summit)
            assertEquals(3, maps.sheets.value.size)
            first.cancelAndJoin()
        }
    }

    @Test
    fun `a second failure is told as long as the first`() = runBlocking {
        val maps = maps { throw IOException("no network") }
        withTimeout(20_000) {
            val first = launch { maps.save(summit) }
            maps.saving.first { it == Saving.Failed }
            delay(5_000)
            val second = launch { maps.save(summit) }
            first.join() // 8 seconds after the first failure, 3 after the second
            assertEquals(Saving.Failed, maps.saving.value)
            second.join()
            assertEquals(Saving.No, maps.saving.value)
        }
    }

    @Test
    fun `an answer that is not a picture is not kept`() = runBlocking {
        val maps = maps { """{"error":{"code":500}}""".encodeToByteArray() }
        withTimeout(5_000) {
            val save = launch { maps.save(summit) }
            maps.saving.first { it == Saving.Failed }
            save.cancelAndJoin()
        }

        assertEquals(emptySet(), maps().sheets.value)
    }
}
