// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.capabilities.search

import kotlin.math.abs

/**
 * How well a query matches a text, higher is better. A match in a name always outranks one in a
 * detail (a summary, a keyword, an item's content), whatever their kinds. Nothing here allocates.
 */
internal object SearchRank {
    const val NONE = 0
    const val CONTAINS = 1
    const val WORD = 2
    const val PREFIX = 3
    const val EXACT = 4

    /** Added to a name's rank, so the weakest name match beats the best detail match. */
    private const val IN_NAME = EXACT

    fun of(query: String, name: String): Int =
        kind(query, name).let { if (it == NONE) NONE else it + IN_NAME }

    fun ofDetail(query: String, detail: String): Int = kind(query, detail)

    /** How far [text]'s length is from [query]'s: of equal ranks, the closer one goes first. */
    fun excess(query: String, text: String): Int = abs(text.length - query.length)

    fun kind(query: String, text: String): Int {
        if (query.isEmpty() || text.length < query.length) return NONE
        if (text.equals(query, ignoreCase = true)) return EXACT
        if (text.startsWith(query, ignoreCase = true)) return PREFIX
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
}
