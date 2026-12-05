// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.capabilities.commands

import org.prauga.assistant.context.MyInformation
import org.prauga.assistant.context.Relation
import org.prauga.assistant.understanding.Lexicon

/**
 * The people and places a request names by their relation to the user ("mom", "my office"), as the
 * user saved them in My information. Read before the contacts, so "call mom" reaches the person the
 * user said is their mom even when another contact is called Mom.
 */
class SavedRelations(private val information: () -> MyInformation, lexicon: Lexicon) {
    private val possessives = lexicon.optional(POSSESSIVE)

    class Found(val relation: Relation, val rest: String) {
        val text: String
            get() = if (rest.isEmpty()) relation.value else relation.value + " " + rest
    }

    /** The saved relation [text] starts with, the longest one when several fit. */
    fun leading(text: String): Found? {
        val relations = information().relations
        if (relations.isEmpty()) return null
        val words = text.trim().split(SPACES).filter { it.isNotEmpty() }
        val lower = words.map { it.lowercase() }
        val start = possessives.at(lower, 0)?.consumed ?: 0
        for (count in minOf(MAX_WORDS, words.size - start) downTo 1) {
            val key = lower.subList(start, start + count).joinToString(" ")
            val relation = relations.firstOrNull { it.name == key } ?: continue
            return Found(relation, words.drop(start + count).joinToString(" "))
        }
        return null
    }

    fun whole(text: String): Relation? = leading(text)?.takeIf { it.rest.isEmpty() }?.relation

    private companion object {
        const val POSSESSIVE = "me.possessive"
        const val MAX_WORDS = 3
        val SPACES = Regex("\\s+")
    }
}
