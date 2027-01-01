// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.ui

import io.github.thecoolestname36.meshnode.radio.Link
import kotlin.test.Test
import kotlin.test.assertEquals

class MenuTest {
    @Test
    fun `the pages are those of the official app, in its order`() {
        assertEquals(listOf("Messages", "Nodes", "Map", "Settings", "Connect"), Page.entries.map { it.label })
    }

    @Test
    fun `the steps of connecting have the words of the official app`() {
        assertEquals(
            listOf("Not connected", "Connecting to the radio", "Loading radio config", "Loading node list", "Reconnecting", "Connected"),
            Link.entries.map(::linkText),
        )
    }

    @Test
    fun `each page is marked in the menu, also while something that opened from it is on the screen`() {
        Page.entries.forEach { assertEquals(it, pageOf(it.route)) }
        assertEquals(Page.Messages, pageOf("chat/{channel}"))
        assertEquals(Page.Messages, pageOf("direct/{node}"))
        assertEquals(Page.Nodes, pageOf("node/{num}"))
        assertEquals(Page.Map, pageOf("place/{num}"))
        assertEquals(Page.Settings, pageOf("channels"))
        assertEquals(Page.Settings, pageOf("age"))
        assertEquals(Page.Connect, pageOf("radio/{address}"))
    }
}
