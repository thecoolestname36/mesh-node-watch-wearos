// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.map

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlin.time.Duration.Companion.seconds

/** The topographic maps that the user saved on the watch, in [folder]. This is the only part of the app that uses the internet. */
class SavedMaps(
    private val folder: File,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    /** Whether the server has any map for the area that the address asks about. */
    private val hasMap: (address: String) -> Boolean = ::isThere,
    /** In bytes, for all sheets together. */
    private val room: Long = 500_000_000,
    private val fetch: (address: String) -> ByteArray = ::download,
) {
    sealed interface Saving {
        data object No : Saving

        /** [done] of [all] the sheets that the place lacked are here. */
        data class Busy(val done: Int, val all: Int) : Saving

        data object Failed : Saving

        /** The server has no map of the place. */
        data object Nowhere : Saving
    }

    private val saved = MutableStateFlow(folder.list().orEmpty().mapNotNull(TopoSheet::fromFileName).toSet())
    private val state = MutableStateFlow<Saving>(Saving.No)
    private val missed = MutableStateFlow(emptySet<TopoSheet>())
    private val empty = MutableStateFlow(emptySet<TopoSheet>())
    private var told = 0

    val sheets: StateFlow<Set<TopoSheet>> = saved.asStateFlow()
    val saving: StateFlow<Saving> = state.asStateFlow()

    /** Those that could not be fetched since [forgetFailures]. Without internet nothing may ask for them over and over by itself. */
    val failed: StateFlow<Set<TopoSheet>> = missed.asStateFlow()

    /** Those of which the server said that it has nothing there, which it is asked once after each start of the app. */
    val withoutMap: StateFlow<Set<TopoSheet>> = empty.asStateFlow()

    fun forgetFailures() {
        missed.value = emptySet()
    }

    /** Fetches the map around [place] at every level at which it is not here yet, the finest first, and keeps it. */
    suspend fun save(place: WorldPoint) {
        val known = saved.value + empty.value
        val lacking = TopoSheet.LEVELS.filter { level -> known.none { it.level == level && place in it.placement } }.map { TopoSheet.around(place, it) }
        val before = state.value
        if (lacking.isEmpty() || before is Saving.Busy || !state.compareAndSet(before, Saving.Busy(0, lacking.size))) return
        try {
            lacking.forEachIndexed { done, sheet ->
                state.value = Saving.Busy(done, lacking.size)
                // Where it has no map it would answer with a blurred colour, as a good picture.
                if (withContext(io) { hasMap(sheet.coverage) }) {
                    val gone = withContext(io) {
                        keep(sheet, fetch(sheet.address))
                        makeRoom(sheet)
                    }
                    saved.update { it + sheet - gone }
                } else {
                    empty.update { it + sheet }
                }
            }
        } catch (_: IOException) {
            missed.update { it + (lacking - saved.value - empty.value) }
            return tell(Saving.Failed)
        }
        missed.update { it - lacking.toSet() }
        if (empty.value.containsAll(lacking)) tell(Saving.Nowhere) else state.value = Saving.No
    }

    /** A sheet that is read counts as used, so that it is among the last to go when there are too many. */
    suspend fun read(sheet: TopoSheet): ByteArray = withContext(io) {
        File(folder, sheet.fileName).run { readBytes().also { setLastModified(System.currentTimeMillis()) } }
    }

    /** In bytes, all sheets together. */
    suspend fun size(): Long = withContext(io) { saved.value.sumOf { File(folder, it.fileName).length() } }

    /** One that is on its way at this moment still comes. */
    suspend fun deleteAll() {
        val all = saved.value
        withContext(io) { all.forEach { File(folder, it.fileName).delete() } }
        saved.update { it - all }
    }

    private suspend fun tell(end: Saving) {
        state.value = end
        val turn = ++told
        delay(8.seconds) // long enough to be read
        if (turn == told) state.compareAndSet(end, Saving.No) // not a later one
    }

    private fun keep(sheet: TopoSheet, picture: ByteArray) {
        // The server reports its own trouble as text, with the status of a good answer.
        if (picture.size < 2 || picture[0] != 0xFF.toByte() || picture[1] != 0xD8.toByte()) throw IOException("Not a picture")
        folder.mkdirs()
        val unfinished = File(folder, "unfinished")
        unfinished.writeBytes(picture)
        if (!unfinished.renameTo(File(folder, sheet.fileName))) throw IOException("Cannot keep the picture")
    }

    /** Deletes the sheets that were not used for the longest time, as far as there is no [room] for them next to [newest]. */
    private fun makeRoom(newest: TopoSheet): Set<TopoSheet> {
        var size = File(folder, newest.fileName).length()
        return saved.value.minus(newest).map { it to File(folder, it.fileName) }.sortedByDescending { (_, file) -> file.lastModified() }
            .filter { (_, file) ->
                size += file.length()
                size > room
            }
            .onEach { (_, file) -> file.delete() }
            .map { (sheet, _) -> sheet }.toSet()
    }
}

/** Only this answer says that there is no map. With any other trouble, fetching it will tell. */
private fun isThere(address: String) = ask(address) { it.responseCode != NO_TILES }

private fun download(address: String): ByteArray = ask(address) { connection ->
    if (connection.responseCode != HttpURLConnection.HTTP_OK) throw IOException("The map server answered ${connection.responseCode}")
    connection.inputStream.use { it.readBytes() }
}

private fun <T> ask(address: String, read: (HttpURLConnection) -> T): T {
    val connection = URL(address).openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = 10_000
        connection.readTimeout = 20_000 // without any data; the server needs 2 or 3 s
        connection.setRequestProperty("User-Agent", "MeshNode")
        return read(connection)
    } finally {
        connection.disconnect()
    }
}

/** "Tiles not present" */
private const val NO_TILES = 422
