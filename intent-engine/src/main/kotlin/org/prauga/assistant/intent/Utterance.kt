// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.intent

import org.prauga.assistant.understanding.Lexicon

class Utterance(val raw: String, fillers: Fillers = Fillers.NONE) {
    val normalized: String = fillers.normalize(raw)

    /**
     * [fragment] with the capitals the user typed: the first place it stands as whole words in
     * [raw] ("Al" in "call me Al", not the "al" in "call"), else the first place at all, else
     * [fragment] itself.
     */
    fun typed(fragment: String): String {
        if (fragment.isEmpty()) return fragment
        var first = -1
        var at = raw.indexOf(fragment, ignoreCase = true)
        while (at >= 0) {
            if (first < 0) first = at
            val end = at + fragment.length
            val before = at == 0 || !raw[at - 1].isLetterOrDigit()
            val after = end == raw.length || !raw[end].isLetterOrDigit()
            if (before && after) return raw.substring(at, end)
            at = raw.indexOf(fragment, at + 1, ignoreCase = true)
        }
        return if (first < 0) fragment else raw.substring(first, first + fragment.length)
    }

    /**
     * What the user typed for [tail], the end of [normalized]: with the capitals, fillers and
     * closing punctuation that normalizing dropped, so a message says exactly what the user wrote.
     * [tail] itself when it can't be traced back.
     */
    fun original(tail: String): String {
        if (tail.isEmpty() || !normalized.endsWith(tail)) return tail
        val lower = raw.lowercase().replace('’', '\'')
        if (lower.length != raw.length) return tail
        val before = normalized.length - tail.length
        var position = 0
        var start = 0
        while (start < before) {
            var end = normalized.indexOf(' ', start)
            if (end < 0 || end > before) end = before
            if (end > start) {
                position = wordAt(lower, normalized, start, end, position)
                if (position < 0) return tail
            }
            start = end + 1
        }
        while (position < raw.length && raw[position].isWhitespace()) position++
        return raw.substring(position).trim().ifEmpty { tail }
    }

    /** The end of the next whole word of [lower] from [from] that is `text[start, end)`, or -1. */
    private fun wordAt(lower: String, text: String, start: Int, end: Int, from: Int): Int {
        val length = end - start
        var at = from
        while (at + length <= lower.length) {
            at = lower.indexOf(text.substring(start, end), at)
            if (at < 0) return -1
            val after = at + length
            val wholeStart = at == 0 || !lower[at - 1].isLetterOrDigit()
            val wholeEnd = after == lower.length || !lower[after].isLetterOrDigit()
            if (wholeStart && wholeEnd) return after
            at++
        }
        return -1
    }

    /**
     * Words that carry no meaning: [words] anywhere ("please", "can you"), and [wake] words only at
     * the start ("hey veya"), so a contact called Veya keeps the name.
     */
    class Fillers(words: Collection<String>, wake: Collection<String> = emptyList()) {
        private val pattern: Regex? = alternation(words)?.let { Regex("\\b$it\\b[,]?") }
        private val leading: Regex? =
            alternation(wake)?.let { Regex("^[\\p{Punct}\\s]*$it\\b[,]?") }

        internal fun normalize(text: String): String {
            val lower = text.lowercase().replace('’', '\'')
            val awake = leading?.replace(lower, " ") ?: lower
            val withoutFillers = pattern?.replace(awake, " ") ?: awake
            return EDGE_PUNCTUATION.replace(WHITESPACE.replace(withoutFillers, " "), "").trim()
        }

        companion object {
            val NONE = Fillers(emptyList())

            fun of(lexicon: Lexicon) =
                Fillers(lexicon.words("utterance.filler"), lexicon.optional("utterance.wake").keys)

            private fun alternation(words: Collection<String>): String? =
                words
                    .takeIf { it.isNotEmpty() }
                    ?.sortedByDescending { it.length }
                    ?.joinToString("|", "(", ")") { Regex.escape(it) }

            private val WHITESPACE = Regex("\\s+")
            private val EDGE_PUNCTUATION = Regex("^[\\p{Punct}\\s]+|[\\p{Punct}\\s]+$")
        }
    }
}
