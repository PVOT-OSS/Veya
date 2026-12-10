// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.capabilities.search

import kotlin.math.abs

/**
 * How well a query matches a text, higher is better. A match in a name always outranks one in a
 * detail (a summary, a keyword, an item's content), whatever their kinds.
 *
 * Words are compared [Folded], so "whats app" finds WhatsApp and "cafe" finds Café. Nothing here
 * allocates.
 */
internal object SearchRank {
    const val NONE = 0
    const val CONTAINS = 1

    /** Every query word starts a word of the text, in any order: "calling wifi". */
    const val WORDS = 2
    const val WORD = 3
    const val PREFIX = 4
    const val EXACT = 5

    /** Added to a name's rank, so the weakest name match beats the best detail match. */
    private const val IN_NAME = EXACT

    fun of(query: String, name: String): Int =
        kind(query, name).let { if (it == NONE) NONE else it + IN_NAME }

    fun ofDetail(query: String, detail: String): Int = kind(query, detail)

    /** How far [text]'s length is from [query]'s: of equal ranks, the closer one goes first. */
    fun excess(query: String, text: String): Int = abs(text.length - query.length)

    fun kind(query: String, text: String): Int {
        if (query.isEmpty() || text.isEmpty()) return NONE
        return when (Folded.compare(query, 0, query.length, text, 0)) {
            Folded.WHOLE -> EXACT
            Folded.STARTS -> PREFIX
            else -> inside(query, text)
        }
    }

    /** How [query] matches [text] past its start: as a word, every word in any order, or within. */
    private fun inside(query: String, text: String): Int {
        val within = within(query, text)
        if (within == WORD) return WORD
        return when (wordsStartingWords(query, text)) {
            0 -> within
            1 -> WORD
            else -> WORDS
        }
    }

    /** [WORD] when [query] starts a word inside [text], [CONTAINS] when it is only inside one. */
    private fun within(query: String, text: String): Int {
        if (text.length <= query.length) return NONE
        var best = NONE
        var from = 1
        while (true) {
            val at = text.indexOf(query, from, ignoreCase = true)
            if (at < 0) return best
            if (!text[at - 1].isLetterOrDigit()) return WORD
            best = CONTAINS
            from = at + 1
        }
    }

    /** How many words [query] has when each starts, folded, some word of [text]; else 0. */
    private fun wordsStartingWords(query: String, text: String): Int {
        var words = 0
        var start = skipSpaces(query, 0)
        while (start < query.length) {
            val end = wordEnd(query, start)
            if (!startsAWord(query, start, end, text)) return 0
            words++
            start = skipSpaces(query, end)
        }
        return words
    }

    private fun startsAWord(query: String, start: Int, end: Int, text: String): Boolean {
        for (at in text.indices) {
            val opens = at == 0 || !text[at - 1].isLetterOrDigit()
            if (
                opens &&
                    text[at].isLetterOrDigit() &&
                    Folded.compare(query, start, end, text, at) != Folded.NO
            ) {
                return true
            }
        }
        return false
    }

    private fun skipSpaces(text: String, from: Int): Int {
        var at = from
        while (at < text.length && text[at].isWhitespace()) at++
        return at
    }

    private fun wordEnd(text: String, from: Int): Int {
        var at = from
        while (at < text.length && !text[at].isWhitespace()) at++
        return at
    }
}
