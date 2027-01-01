// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.radio

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException

/** Writes the whole file, or leaves the old one as it is. False when the watch is full. */
internal fun File.replaceWith(write: (DataOutputStream) -> Unit): Boolean {
    val unfinished = File("$path.new")
    return try {
        val stream = unfinished.outputStream()
        DataOutputStream(stream.buffered()).use { out ->
            write(out)
            out.flush()
            stream.fd.sync() // or a battery that dies now could leave an empty file under the good name
        }
        unfinished.renameTo(this)
    } catch (_: IOException) {
        false
    }
}

/** What [read] makes of the file, or null when there is none yet or when it is damaged. */
internal fun <T> File.readWhole(read: (DataInputStream) -> T?): T? = try {
    DataInputStream(inputStream().buffered()).use(read)
} catch (_: IOException) {
    null
} catch (_: IllegalArgumentException) {
    null
}

internal fun DataOutputStream.writeChat(chat: Chat) {
    writeBoolean(chat is Chat.With)
    writeInt(if (chat is Chat.With) chat.node else (chat as Chat.InChannel).index)
}

internal fun DataInputStream.readChat(): Chat = if (readBoolean()) Chat.With(readInt()) else Chat.InChannel(readInt())
