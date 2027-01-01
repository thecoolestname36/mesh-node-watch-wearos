// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.radio

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ThreadTest {
    private val up = "\uD83D\uDC4D"
    private val heart = "\u2764\uFE0F"

    private fun text(id: Int, from: Int = 5, replyTo: Int = 0) = Message(id, Chat.InChannel(0), from, "text $id", time = id, replyTo = replyTo)
    private fun given(id: Int, to: Int, emoji: String, from: Int = 5) =
        Message(id, Chat.InChannel(0), from, emoji, time = id, replyTo = to, isReaction = true)

    private fun List<Entry>.shown() = map { entry -> entry.message.id to entry.reactions.map { it.emoji to it.by.map(Message::from) } }

    @Test
    fun `a reaction is no row of its own, but belongs to its message`() {
        val chat = listOf(text(1), text(2), given(3, to = 1, up), given(4, to = 1, heart, from = 6), given(5, to = 1, up, from = 6))
        assertEquals(listOf(1 to listOf(up to listOf(5, 6), heart to listOf(6)), 2 to emptyList()), chat.entries().shown())
    }

    @Test
    fun `the same emoji from the same node counts once, in whichever form`() {
        val chat = listOf(text(1), given(2, to = 1, heart), given(3, to = 1, "\u2764"), given(4, to = 1, heart))
        assertEquals(listOf(1 to listOf(heart to listOf(5))), chat.entries().shown())
    }

    @Test
    fun `a reaction that comes before its message waits for it, and shows nowhere until then`() {
        assertEquals(emptyList(), listOf(given(2, to = 1, up)).entries())
        assertEquals(listOf(1 to listOf(up to listOf(5))), listOf(given(2, to = 1, up), text(1)).entries().shown())
    }

    @Test
    fun `a reply has the message that it answers with it`() {
        val (_, reply, lost) = listOf(text(1), text(2, replyTo = 1), text(3, replyTo = 99)).entries()
        assertEquals(1, reply.answered?.id)
        assertNull(lost.answered, "that is not here")
    }

    @Test
    fun `when two messages have the same number nobody knows which one is meant`() {
        val chat = listOf(text(1, from = 5), text(1, from = 6), text(2, replyTo = 1), given(3, to = 1, up))
        assertEquals(listOf(null, null, null), chat.entries().map { it.answered })
        assertEquals(0, chat.entries().sumOf { it.reactions.size })
    }

    @Test
    fun `an emoji that we gave is known again, and that of others is not taken for ours`() {
        val ours = given(3, to = 1, heart, from = 7).copy(delivery = Delivery.Heard)
        val chat = listOf(text(1), given(2, to = 1, up), ours)
        assertEquals(ours, chat.ownReaction("\u2764", text(1)))
        assertNull(chat.ownReaction(up, text(1)))
        assertNull(chat.ownReaction(heart, text(2)))
    }
}
