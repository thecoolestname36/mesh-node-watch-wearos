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
    private val fetch: (address: String) -> ByteArray = ::download,
) {
    sealed interface Saving {
        data object No : Saving

        /** [done] of [all] the sheets that the place lacked are here. */
        data class Busy(val done: Int, val all: Int) : Saving

        data object Failed : Saving
    }

    private val saved = MutableStateFlow(folder.list().orEmpty().mapNotNull(TopoSheet::fromFileName).toSet())
    private val state = MutableStateFlow<Saving>(Saving.No)
    private var failures = 0

    val sheets: StateFlow<Set<TopoSheet>> = saved.asStateFlow()
    val saving: StateFlow<Saving> = state.asStateFlow()

    /** Fetches the map around [place] at every level at which it is not here yet, the finest first, and keeps it. */
    suspend fun save(place: WorldPoint) {
        val levels = TopoSheet.LEVELS.filter { level -> saved.value.none { it.level == level && place in it.placement } }
        val before = state.value
        if (levels.isEmpty() || before is Saving.Busy || !state.compareAndSet(before, Saving.Busy(0, levels.size))) return
        try {
            levels.forEachIndexed { done, level ->
                state.value = Saving.Busy(done, levels.size)
                val sheet = TopoSheet.around(place, level)
                withContext(io) { keep(sheet, fetch(sheet.address)) }
                saved.update { it + sheet }
            }
            state.value = Saving.No
        } catch (_: IOException) {
            state.value = Saving.Failed
            val failure = ++failures
            delay(8.seconds) // long enough to be read
            if (failure == failures) state.compareAndSet(Saving.Failed, Saving.No) // not a later one
        }
    }

    suspend fun read(sheet: TopoSheet): ByteArray = withContext(io) { File(folder, sheet.fileName).readBytes() }

    private fun keep(sheet: TopoSheet, picture: ByteArray) {
        // The server reports its own trouble as text, with the status of a good answer.
        if (picture.size < 2 || picture[0] != 0xFF.toByte() || picture[1] != 0xD8.toByte()) throw IOException("Not a picture")
        folder.mkdirs()
        val unfinished = File(folder, "unfinished")
        unfinished.writeBytes(picture)
        if (!unfinished.renameTo(File(folder, sheet.fileName))) throw IOException("Cannot keep the picture")
    }
}

private fun download(address: String): ByteArray {
    val connection = URL(address).openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = 10_000
        connection.readTimeout = 20_000 // without any data; the server needs 2 or 3 s
        connection.setRequestProperty("User-Agent", "MeshNode")
        if (connection.responseCode != HttpURLConnection.HTTP_OK) throw IOException("The map server answered ${connection.responseCode}")
        return connection.inputStream.use { it.readBytes() }
    } finally {
        connection.disconnect()
    }
}
