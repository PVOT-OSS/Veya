// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.understanding

import java.lang.Character.UnicodeScript
import kotlin.math.sqrt

/**
 * Shortens text without a model: splits it into sentences, scores each by how often its words
 * appear in the whole text (ignoring the lexicon's `summary.stop` words), gives early sentences a
 * small bonus and keeps the best ones in their original order. The same input always gives the same
 * summary. Sentence ends of many scripts are understood; dots after `summary.abbreviation` words
 * and initials don't end a sentence.
 */
class Summarizer(lexicon: Lexicon) {
    class Pick(val text: Int, val sentence: String)

    private class Sentence(val text: Int, val position: Int, val value: String) {
        var score = 0.0
        var order = 0
    }

    private val stop: Set<String> = lexicon.optional(STOP).keys
    private val abbreviations: Set<String> = lexicon.optional(ABBREVIATIONS).keys

    /**
     * [text] cut to its most telling sentences; text of [SHORT] sentences or fewer comes back as
     * is.
     */
    fun summarize(text: String, maxSentences: Int = DEFAULT_SENTENCES): String {
        val sentences = ArrayList<Sentence>()
        split(text, 0, sentences)
        if (sentences.size <= SHORT) return text.trim()
        val picked = choose(sentences, maxSentences)
        val out = StringBuilder(text.length / 2)
        for (sentence in picked) {
            if (out.isNotEmpty() && !endsWide(out)) out.append(' ')
            out.append(sentence.value)
        }
        return out.toString()
    }

    fun pick(texts: List<String>, maxSentences: Int = DEFAULT_SENTENCES): List<Pick> {
        val sentences = ArrayList<Sentence>()
        texts.forEachIndexed { index, text -> split(text, index, sentences) }
        val picked = if (sentences.size <= SHORT) sentences else choose(sentences, maxSentences)
        return picked.map { Pick(it.text, it.value) }
    }

    internal fun sentences(text: String): List<String> {
        val out = ArrayList<Sentence>()
        split(text, 0, out)
        return out.map { it.value }
    }

    private fun choose(sentences: List<Sentence>, maxSentences: Int): List<Sentence> {
        val count = minOf(maxSentences, maxOf(1, (sentences.size + 2) / 3))
        val terms = sentences.map { terms(it.value) }
        val frequency = HashMap<String, Int>()
        var highest = 1
        for (list in terms) {
            for (term in list) {
                val seen = (frequency[term] ?: 0) + 1
                frequency[term] = seen
                if (seen > highest) highest = seen
            }
        }
        sentences.forEachIndexed { index, sentence ->
            sentence.order = index
            val distinct = terms[index].toHashSet()
            if (distinct.isEmpty()) return@forEachIndexed
            var sum = 0.0
            for (term in distinct) sum += (frequency[term] ?: 0).toDouble() / highest
            val bonus = 1 + POSITION_BONUS / (1 + sentence.position)
            sentence.score = sum / sqrt(distinct.size.toDouble()) * bonus
        }
        return sentences
            .sortedWith(compareByDescending<Sentence> { it.score }.thenBy { it.order })
            .take(count)
            .sortedBy { it.order }
    }

    private fun split(text: String, index: Int, out: MutableList<Sentence>) {
        var position = 0
        var start = 0
        var at = 0
        fun emit(end: Int) {
            val value = text.substring(start, end).trim()
            if (value.any { it.isLetterOrDigit() }) out += Sentence(index, position++, value)
            start = end
        }
        while (at < text.length) {
            val char = text[at]
            if (char == '\n') {
                emit(at)
                at++
                continue
            }
            if (char !in TERMINATORS && char !in WIDE_TERMINATORS) {
                at++
                continue
            }
            var end = at + 1
            while (
                end < text.length &&
                    (text[end] in TERMINATORS ||
                        text[end] in WIDE_TERMINATORS ||
                        text[end] in CLOSERS)
            ) end++
            val wide = char in WIDE_TERMINATORS
            val ends = end >= text.length || wide || text[end].isWhitespace()
            if (ends && !(char == '.' && end - at == 1 && abbreviation(text, start, at))) {
                emit(end)
            }
            at = end
        }
        emit(text.length)
    }

    /** True when the dot at [dot] belongs to a word: "Dr.", "e.g.", the initial in "J. Smith". */
    private fun abbreviation(text: String, start: Int, dot: Int): Boolean {
        var from = dot
        while (from > start && (text[from - 1].isLetter() || text[from - 1] == '.')) from--
        if (from == dot) return false
        val word = text.substring(from, dot)
        if (word.length == 1 && word[0].isUpperCase()) return true
        return word.lowercase() in abbreviations
    }

    /**
     * The words of [sentence] that carry meaning, lowercased. Scripts written without spaces are
     * read as pairs of characters, so they still share terms across sentences.
     */
    private fun terms(sentence: String): List<String> {
        val out = ArrayList<String>()
        val word = StringBuilder()
        var wideRun = 0
        var previousWide = -1
        fun flushWord() {
            if (word.isEmpty()) return
            val value = word.toString().lowercase().trim('\'')
            if ((value.length > 1 || value.any { it.isDigit() }) && value !in stop) out += value
            word.setLength(0)
        }
        var at = 0
        while (at < sentence.length) {
            val point = sentence.codePointAt(at)
            val size = Character.charCount(point)
            if (wide(point)) {
                flushWord()
                if (previousWide >= 0) out += String(intArrayOf(previousWide, point), 0, 2)
                previousWide = point
                wideRun++
            } else {
                if (wideRun == 1) out += String(intArrayOf(previousWide), 0, 1)
                wideRun = 0
                previousWide = -1
                when {
                    partOfWord(point) -> word.appendCodePoint(point)
                    (point == '\''.code || point == '’'.code) && word.isNotEmpty() ->
                        word.append('\'')
                    else -> flushWord()
                }
            }
            at += size
        }
        if (wideRun == 1) out += String(intArrayOf(previousWide), 0, 1)
        flushWord()
        return out
    }

    private fun partOfWord(point: Int): Boolean =
        Character.isLetterOrDigit(point) ||
            when (Character.getType(point)) {
                Character.NON_SPACING_MARK.toInt(),
                Character.COMBINING_SPACING_MARK.toInt(),
                Character.ENCLOSING_MARK.toInt() -> true
                else -> false
            }

    private fun wide(point: Int): Boolean {
        if (point < WIDE_START) return false
        return when (UnicodeScript.of(point)) {
            UnicodeScript.HAN,
            UnicodeScript.HIRAGANA,
            UnicodeScript.KATAKANA,
            UnicodeScript.THAI,
            UnicodeScript.LAO,
            UnicodeScript.KHMER,
            UnicodeScript.MYANMAR -> partOfWord(point)
            else -> false
        }
    }

    private fun endsWide(text: StringBuilder): Boolean {
        var at = text.length - 1
        while (at >= 0 && text[at] in CLOSERS) at--
        return at >= 0 && text[at] in WIDE_TERMINATORS
    }

    companion object {
        const val DEFAULT_SENTENCES = 3
        private const val SHORT = 2
        private const val POSITION_BONUS = 0.25
        private const val STOP = "summary.stop"
        private const val ABBREVIATIONS = "summary.abbreviation"

        /** The first code point of a script that can be written without spaces (Thai). */
        private const val WIDE_START = 0x0E00

        /** Sentence ends that need a space or the end of the text after them. */
        private const val TERMINATORS = ".!?…‽।॥؟۔።፧։;။།"

        /** Sentence ends of scripts written without spaces: no space needed. */
        private const val WIDE_TERMINATORS = "。！？｡．"

        /** Quotes and brackets that close a sentence after its end mark. */
        private const val CLOSERS = "\"')]}”’»」』）】"
    }
}
