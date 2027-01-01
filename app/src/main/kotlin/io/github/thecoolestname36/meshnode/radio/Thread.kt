// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.thecoolestname36.meshnode.radio

/** A message as a chat shows it: with the one that it answers, when that is here, and what others gave to it. */
data class Entry(val message: Message, val answered: Message?, val reactions: List<Reaction>)

/** One emoji, and all who gave it, each once. */
data class Reaction(val emoji: String, val by: List<Message>) {
    /** Our own, if we gave it too. */
    val own = by.find { it.isOwn }
}

/**
 * The messages of one chat, without the reactions, which go to the message that they belong to. One that belongs to none shows
 * nowhere, like in the official app: its message can still come, or is too old to be kept.
 */
fun List<Message>.entries(): List<Entry> {
    val (reactions, texts) = partition { it.isReaction }
    // Each sender numbers its own messages, so by chance two can have the same number. Then nobody knows which is meant.
    val byId = texts.groupBy { it.id }.mapNotNull { (id, same) -> same.singleOrNull()?.let { id to it } }.toMap()
    val given = reactions.groupBy { it.replyTo }
    return texts.map { text ->
        val emojis = if (byId[text.id] == null) emptyList() else given[text.id].orEmpty().groupBy { it.text.withoutStyle() }.values
        Entry(text, byId[text.replyTo], emojis.map { same -> Reaction(same.first().text, same.distinctBy { if (it.isOwn) null else it.from }) })
    }
}

/** The reaction with [emoji] that we gave to [message] in this chat already, if any. */
fun List<Message>.ownReaction(emoji: String, message: Message): Message? =
    find { it.isReaction && it.isOwn && it.replyTo == message.id && it.text.withoutStyle() == emoji.withoutStyle() }

/** Without the mark that asks for a picture in colour: with and without it, a heart is the same one. */
private fun String.withoutStyle() = replace("\uFE0F", "")

/** What the official app offers first. */
val QUICK_REACTIONS = listOf("\uD83D\uDC4D", "\uD83D\uDC4E", "\uD83D\uDE02", "\uD83D\uDD25", "\u2764\uFE0F", "\uD83D\uDE2E")
