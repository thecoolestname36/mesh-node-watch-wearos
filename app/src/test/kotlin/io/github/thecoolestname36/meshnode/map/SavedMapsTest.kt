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

    private fun maps(hasMap: (String) -> Boolean = { true }, room: Long = 1_000, fetch: (String) -> ByteArray = { picture }) =
        SavedMaps(File(folder, "maps"), hasMap = hasMap, room = room, fetch = { asked += it; fetch(it) })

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

    @Test
    fun `what failed is remembered for every place, until it comes or the app is opened again`() = runBlocking {
        var online = false
        val maps = maps { if (online) picture else throw IOException("no network") }
        suspend fun fail(place: WorldPoint) {
            val save = launch { maps.save(place) }
            maps.failed.first { TopoSheet.around(place, TopoSheet.FINEST) in it }
            save.cancelAndJoin()
        }
        val (here, there) = listOf(summit, nextValley).map { place -> TopoSheet.LEVELS.map { TopoSheet.around(place, it) }.toSet() }
        withTimeout(5_000) {
            fail(summit)
            assertEquals(here, maps.failed.value, "the rougher ones too, which were not even asked for")
            fail(nextValley)
            assertEquals(here + there, maps.failed.value)

            online = true
            maps.save(summit)
            assertEquals(there - here, maps.failed.value)
            maps.forgetFailures()
            assertEquals(emptySet(), maps.failed.value)
        }
    }

    @Test
    fun `where the server has no map nothing is fetched or kept, and it says so`() = runBlocking {
        val questions = mutableListOf<String>()
        val maps = maps(hasMap = { questions += it; false })
        withTimeout(5_000) {
            val save = launch { maps.save(summit) }
            maps.saving.first { it == Saving.Nowhere }
            save.cancelAndJoin()
            maps.save(summit)
        }
        val sheets = TopoSheet.LEVELS.map { TopoSheet.around(summit, it) }

        assertEquals(sheets.map { it.coverage }, questions, "each is asked about once")
        assertEquals(sheets.toSet(), maps.withoutMap.value)
        assertEquals(emptyList(), asked)
        assertEquals(emptySet(), maps.sheets.value + maps.failed.value + maps().sheets.value)
    }

    @Test
    fun `where only the finest map is missing the rougher ones come`() = runBlocking {
        val (fine, rough, roughest) = TopoSheet.LEVELS.map { TopoSheet.around(summit, it) }
        val maps = maps(hasMap = { it != fine.coverage })
        maps.save(summit)

        assertEquals(setOf(rough, roughest), maps.sheets.value)
        assertEquals(setOf(fine), maps.withoutMap.value)
        assertEquals(Saving.No, maps.saving.value)
    }

    @Test
    fun `when there are too many maps, those that were not looked at for the longest time go`() = runBlocking {
        val places = (0..3).map { WorldPoint(summit.east + it * 10_000, summit.north) }
        val sheets = places.map { TopoSheet.around(it, TopoSheet.FINEST) }
        val hasOnlyFine = { address: String -> "/tilemap/${TopoSheet.FINEST}/" in address }
        val maps = maps(hasOnlyFine, room = 3L * picture.size)
        places.take(3).forEach { maps.save(it) }
        assertEquals(sheets.take(3).toSet(), maps.sheets.value, "these fit")

        sheets.take(3).forEachIndexed { i, sheet -> File(folder, "maps/${sheet.fileName}").setLastModified(1_000_000L * (i + 1)) }
        maps.read(sheets[0])
        maps.save(places[3])

        assertEquals(setOf(sheets[0], sheets[2], sheets[3]), maps.sheets.value)
        assertEquals(maps.sheets.value, maps().sheets.value, "the file is gone too")
    }

    @Test
    fun `deleting all maps leaves none on the watch, and they can be downloaded again`() = runBlocking {
        val maps = maps()
        maps.save(summit)
        assertEquals(3L * picture.size, maps.size())

        maps.deleteAll()
        assertEquals(emptySet(), maps.sheets.value)
        assertEquals(0, maps.size())
        assertEquals(emptyList(), File(folder, "maps").list()!!.toList())

        maps.save(summit)
        assertEquals(3, maps.sheets.value.size)
    }
}
