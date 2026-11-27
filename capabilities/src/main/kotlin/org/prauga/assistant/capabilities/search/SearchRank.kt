// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.capabilities.search

internal object SearchRank {
    const val NONE = 0
    const val CONTAINS = 1
    const val WORD = 2
    const val PREFIX = 3
    const val EXACT = 4

    /** Ignores case and allocates nothing. */
    fun of(query: String, text: String): Int {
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
