// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.intent

import org.prauga.assistant.understanding.Lexicon
import org.prauga.assistant.understanding.Numbers
import org.prauga.assistant.understanding.Phrase

/**
 * Requests that change the last action rather than start one: "make it 15", "and Friday?", "no,
 * dad". Their phrases capture `{value}` for a detail the intent's parsers place, or the name of the
 * detail itself ("say {body}").
 */
class FollowUps(phrases: List<Phrase>, private val numbers: Numbers?) {
    private val matcher = PatternMatcher.from(ID, phrases)

    /** What a follow-up said: [value] for the detail named [slot], or for any detail when null. */
    data class Said(val value: String, val slot: String?)

    fun read(utterance: Utterance): Said? {
        val found = matcher.match(utterance) ?: return null
        val (slot, value) = found.entities.entries.firstOrNull() ?: return null
        return Said(original(utterance.raw, value), slot.takeUnless { it == VALUE })
    }

    /**
     * [previous] with its number swapped for [value] when [value] is only a number, so "15" after
     * "10 minutes" reads "15 minutes"; null otherwise.
     */
    fun renumber(previous: String, value: String): String? {
        val numbers = numbers ?: return null
        if (numbers.parse(value) == null) return null
        val words = previous.trim().split(WHITESPACE)
        val lower = words.map { it.lowercase() }
        for (index in lower.indices) {
            val read = numbers.read(lower, index) ?: continue
            return (words.take(index) + value + words.drop(index + read.consumed)).joinToString(" ")
        }
        return null
    }

    private fun original(raw: String, fragment: String): String {
        val start = raw.indexOf(fragment, ignoreCase = true)
        return if (start < 0) fragment else raw.substring(start, start + fragment.length)
    }

    companion object {
        const val ID = "follow.up"
        const val VALUE = "value"

        private val WHITESPACE = Regex("\\s+")

        val NONE = FollowUps(emptyList(), null)

        fun of(lexicon: Lexicon) = FollowUps(lexicon.phrases(ID), Numbers(lexicon))
    }
}
