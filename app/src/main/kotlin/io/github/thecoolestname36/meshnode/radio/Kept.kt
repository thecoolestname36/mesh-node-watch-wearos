// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.radio

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException

/** A file that is always written as a whole. */
internal class Kept(private val file: File) {
    private val unfinished = File("$file.new")
    private var isDeleted = false

    /** Writes all of it, or leaves the old one as it is. False when the watch is full, or after [delete]. */
    @Synchronized
    fun replaceWith(write: (DataOutputStream) -> Unit): Boolean = !isDeleted && try {
        val stream = unfinished.outputStream()
        DataOutputStream(stream.buffered()).use { out ->
            write(out)
            out.flush()
            stream.fd.sync() // or a battery that dies now could leave an empty file under the good name
        }
        unfinished.renameTo(file)
    } catch (_: IOException) {
        false
    }

    /** What [read] makes of the file, or null when there is none yet or when it is damaged. */
    fun <T> readWhole(read: (DataInputStream) -> T?): T? = try {
        DataInputStream(file.inputStream().buffered()).use(read)
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    /** For good: somebody may be in the middle of writing it, and must not bring it back. */
    @Synchronized
    fun delete() {
        isDeleted = true
        file.delete()
        unfinished.delete()
    }
}

internal fun DataOutputStream.writeChat(chat: Chat) {
    writeBoolean(chat is Chat.With)
    writeInt(if (chat is Chat.With) chat.node else (chat as Chat.InChannel).index)
}

internal fun DataInputStream.readChat(): Chat = if (readBoolean()) Chat.With(readInt()) else Chat.InChannel(readInt())
