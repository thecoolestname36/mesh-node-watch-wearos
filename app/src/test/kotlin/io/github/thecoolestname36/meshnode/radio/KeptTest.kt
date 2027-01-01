// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.radio

import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals

class KeptTest {
    @Test
    fun `what is deleted while it is being written does not come back`() {
        val folder = Files.createTempDirectory("kept").toFile()
        val file = folder.resolve("messages")
        val kept = Kept(file)
        val isWriting = CountDownLatch(1)
        val writer = thread {
            kept.replaceWith {
                isWriting.countDown()
                Thread.sleep(300)
                it.writeInt(1)
            }
        }
        isWriting.await()
        kept.delete()
        writer.join()
        assertEquals(emptyList(), folder.list()!!.toList())
        folder.deleteRecursively()
    }
}
