// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.capabilities.search

import java.text.Normalizer

/** Text compared in lower case without accents, spaces or hyphens: "Wi-Fi" is "wifi". */
internal object Folded {
    const val NO = 0
    const val STARTS = 1
    const val WHOLE = 2

    private const val LATIN_END = 0x250
    private const val DASH = Character.DASH_PUNCTUATION.toInt()

    /** Worked out once for Latin letters, so comparing allocates nothing. */
    private val FOLDED =
        CharArray(LATIN_END) { code ->
            Normalizer.normalize(code.toChar().toString(), Normalizer.Form.NFD)[0].lowercaseChar()
        }

    /**
     * `query[from, until)` against [text] from [at]: [WHOLE] when they are the same, [STARTS] when
     * the text goes on, else [NO]. Nothing but separators is [NO].
     */
    fun compare(query: String, from: Int, until: Int, text: String, at: Int): Int {
        var q = from
        var t = at
        var same = 0
        while (true) {
            while (q < until && isSeparator(query[q])) q++
            while (t < text.length && isSeparator(text[t])) t++
            if (q == until) {
                return when {
                    same == 0 -> NO
                    t == text.length -> WHOLE
                    else -> STARTS
                }
            }
            if (t == text.length || fold(query[q]) != fold(text[t])) return NO
            q++
            t++
            same++
        }
    }

    private fun isSeparator(c: Char): Boolean = c.isWhitespace() || Character.getType(c) == DASH

    private fun fold(c: Char): Char = if (c.code < LATIN_END) FOLDED[c.code] else c.lowercaseChar()
}
