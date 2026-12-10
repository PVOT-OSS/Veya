// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.intent

import org.prauga.assistant.understanding.Lexicon

/**
 * Words that make a request read as conversation rather than a command ("i feel", "do you"), from
 * the lexicon's `talk.conversation` list and matched as whole words. A language without the list
 * hears none.
 */
class ConversationCues(words: Collection<String>) {
    private val pattern: Regex? =
        words
            .takeIf { it.isNotEmpty() }
            ?.sortedByDescending { it.length }
            ?.joinToString("|", "\\b(", ")\\b") { Regex.escape(it) }
            ?.let(::Regex)

    fun heard(utterance: Utterance): Boolean =
        pattern?.containsMatchIn(utterance.normalized) == true

    companion object {
        val NONE = ConversationCues(emptyList())

        fun of(lexicon: Lexicon) = ConversationCues(lexicon.optional(WORDS).keys)

        private const val WORDS = "talk.conversation"
    }
}
