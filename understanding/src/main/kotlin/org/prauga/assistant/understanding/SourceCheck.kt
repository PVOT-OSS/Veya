// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.understanding

import java.math.BigDecimal
import java.util.Locale

/**
 * Checks that a written text states nothing its source doesn't: every number, time, date, amount,
 * email address, phone number, link and capitalised name in the text must appear in the source.
 * Rewording is fine ("moved to" may become "was"); an invented time or name is not.
 */
fun interface SourceCheck {
    /** The first thing [text] states that [source] doesn't, or null when it states nothing new. */
    fun unsupported(text: String, source: String): String?

    companion object {
        /** Words come from [lexicon], read once on the first check (off the main thread). */
        fun of(lexicon: () -> Lexicon): SourceCheck {
            val words = lazy { SourceWords(lexicon()) }
            return SourceCheck { text, source -> words.value.unsupported(text, source) }
        }
    }
}

/** The lexicon lists a [SourceCheck] needs, and the check itself. */
internal class SourceWords(lexicon: Lexicon) {
    private val free = lexicon.words(STOP) + lexicon.optional(FREE).keys
    private val numbers =
        listOf(lexicon.table(NUMBER), lexicon.table(TENS), lexicon.table(SCALE))
            .flatMap { table -> table.keys.mapNotNull { word -> table[word]?.let { word to it } } }
            .toMap()
    private val days = lexicon.table(DAYS)
    private val weekdays = lexicon.table(WEEKDAYS)
    private val fullWeekdays =
        weekdays.keys.filterTo(HashSet()) { name ->
            weekdays.keys.none {
                it != name && it.startsWith(name) && weekdays[it] == weekdays[name]
            }
        }
    private val months = lexicon.table(MONTHS)
    private val numberReader = Numbers(lexicon)

    fun unsupported(text: String, source: String): String? {
        val output = text.replace(CURLY_APOSTROPHE, '\'')
        val input = Source(source.replace(CURLY_APOSTROPHE, '\''))
        val rest = StringBuilder(output)
        for (pattern in listOf(EMAIL, URL, DOMAIN)) {
            for (match in pattern.findAll(rest.toString())) {
                val value = link(match.value)
                if (value.isNotEmpty() && value !in input.links) {
                    return match.value.trimEnd(*CLOSING)
                }
                for (i in match.range) rest.setCharAt(i, ' ')
            }
        }
        val plain = rest.toString()
        for (group in numberGroups(plain)) {
            if (!input.hasNumber(group)) return group
        }
        val words = words(plain)
        val lower = words.map { it.lowercase(Locale.ROOT) }
        var i = 0
        while (i < words.size) {
            val phrase = if (lower[i] in numbers) numberReader.read(lower, i) else null
            if (phrase != null && phrase.consumed > 1) {
                if (canonical(phrase.value) !in input.numbers) {
                    return words.subList(i, i + phrase.consumed).joinToString(" ")
                }
                i += phrase.consumed
                continue
            }
            if (!supported(words[i], input)) return words[i]
            i++
        }
        return null
    }

    private fun supported(word: String, input: Source): Boolean {
        val lower = word.lowercase(Locale.ROOT)
        val stem = lower.substringBefore('\'')
        if (lower in input.words || stem in input.words) return true
        val number = numbers[lower]
        if (number != null && number >= MIN_COUNTED) return canonical(number) in input.numbers
        if (lower in days) return false
        // A full day name is a date even in lower case; a short one ("sat", "wed") may be a verb.
        if (stem in fullWeekdays) return input.words.any { weekdays[it] == weekdays[stem] }
        if (!word[0].isUpperCase()) return true
        if (lower in free || stem in free) return true
        weekdays[stem]?.let { day ->
            return input.words.any { weekdays[it] == day }
        }
        months[stem]?.let { month ->
            return input.words.any { months[it] == month }
        }
        return false
    }

    /** What the source holds, normalised once per check. */
    private inner class Source(text: String) {
        val links: String = text.lowercase(Locale.ROOT).replace(SCHEME, "").replace(WWW, "")
        private val ordered: List<String> = words(text).map { it.lowercase(Locale.ROOT) }
        val words: Set<String> =
            ordered.flatMapTo(HashSet()) { listOf(it, it.substringBefore('\'')) }
        val numbers: Set<String> = buildSet {
            for (group in numberGroups(text)) {
                add(canonicalGroup(group))
                add(digitsOnly(group))
                DIGITS.findAll(group).forEach { add(withoutLeadingZeros(it.value)) }
            }
            for (word in words) this@SourceWords.numbers[word]?.let { add(canonical(it)) }
            // "twenty-five", "two hundred and five"
            for (i in ordered.indices) {
                if (ordered[i] !in this@SourceWords.numbers) continue
                numberReader.read(ordered, i)?.let { add(canonical(it.value)) }
            }
        }

        fun hasNumber(group: String): Boolean {
            if (canonicalGroup(group) in numbers || digitsOnly(group) in numbers) return true
            val runs = DIGITS.findAll(group).map { it.value }.toList()
            // "9:30" when the source says "9" and "30"; a time's ":00" adds nothing.
            return runs.size > 1 &&
                runs.all { it.all { c -> c == '0' } || withoutLeadingZeros(it) in numbers }
        }
    }

    private companion object {
        const val STOP = "summary.stop"
        const val FREE = "writer.free"
        const val NUMBER = "number"
        const val TENS = "number.tens"
        const val SCALE = "number.scale"
        const val DAYS = "time.day"
        const val WEEKDAYS = "weekday"
        const val MONTHS = "month"

        /** "one" and "a" are words more often than counts. */
        const val MIN_COUNTED = 2.0
        const val CURLY_APOSTROPHE = '’'
        const val SEPARATORS = " -./:,()"
        const val MAX_SEPARATOR = 2
        const val CLAUSE_ENDS = ".,:;"
        val CLOSING = charArrayOf('.', ',', ';', ':', '!', '?', ')', '\'', '"', '/')

        val EMAIL = Regex("[\\p{L}\\p{N}._%+-]+@[\\p{L}\\p{N}-]+(?:\\.[\\p{L}\\p{N}-]+)+")
        val URL = Regex("(?:https?://|www\\.)[^\\s<>\"]+", RegexOption.IGNORE_CASE)
        val DOMAIN = Regex("\\b[\\p{L}\\p{N}-]+(?:\\.[\\p{L}\\p{N}-]+)*\\.\\p{L}{2,}\\b(?:/\\S*)?")
        val SCHEME = Regex("https?://")
        val WWW = Regex("\\bwww\\.")
        val DIGITS = Regex("\\d+")
        val DECIMAL = Regex("\\d+(?:\\.\\d+)?")
        val THOUSANDS = Regex("\\d{1,3}(?:,\\d{3})+(?:\\.\\d+)?")
        val DECIMAL_COMMA = Regex("\\d+,\\d{1,2}")
        val CLOCK = Regex("(\\d{1,2})[:.](\\d{2})")

        /** A link as compared: lower case, without scheme, "www." or closing punctuation. */
        fun link(text: String): String =
            text.lowercase(Locale.ROOT).replace(SCHEME, "").replace(WWW, "").trimEnd(*CLOSING)

        /** Words: runs of letters, marks and apostrophes, starting with a letter. */
        fun words(text: String): List<String> {
            val out = ArrayList<String>()
            var start = -1
            for (i in 0..text.length) {
                val c = if (i < text.length) text[i] else ' '
                val inWord = c.isLetter() || (start >= 0 && (c == '\'' || isMark(c)))
                if (inWord && start < 0) start = i
                if (!inWord && start >= 0) {
                    out += text.substring(start, i).trimEnd('\'')
                    start = -1
                }
            }
            return out
        }

        fun isMark(c: Char): Boolean =
            Character.getType(c).let {
                it == Character.NON_SPACING_MARK.toInt() ||
                    it == Character.COMBINING_SPACING_MARK.toInt()
            }

        /** Digit runs joined by short separators, as in phone numbers, times and amounts. */
        fun numberGroups(text: String): List<String> {
            val out = ArrayList<String>()
            var i = 0
            while (i < text.length) {
                if (!text[i].isDigit()) {
                    i++
                    continue
                }
                val start = i
                var end = i
                while (end < text.length) {
                    while (end < text.length && text[end].isDigit()) end++
                    var gap = end
                    while (
                        gap < text.length && gap - end < MAX_SEPARATOR && text[gap] in SEPARATORS
                    ) {
                        gap++
                    }
                    // "at 9. 10 people" and "3, 4" are two numbers; "(555) 010" is one.
                    val endsClause = gap - end == MAX_SEPARATOR && text[end] in CLAUSE_ENDS
                    if (gap > end && !endsClause && gap < text.length && text[gap].isDigit()) {
                        end = gap
                    } else {
                        break
                    }
                }
                out += text.substring(start, end)
                i = end
            }
            return out
        }

        fun canonicalGroup(group: String): String {
            CLOCK.matchEntire(group)?.let { clock ->
                val hour = withoutLeadingZeros(clock.groupValues[1])
                val minutes = clock.groupValues[2]
                return if (minutes == "00") hour else "$hour:$minutes"
            }
            val plain =
                when {
                    THOUSANDS.matches(group) -> group.replace(",", "")
                    DECIMAL_COMMA.matches(group) -> group.replace(',', '.')
                    else -> group
                }
            if (DECIMAL.matches(plain)) return canonical(BigDecimal(plain))
            return digitsOnly(group)
        }

        fun canonical(value: Double): String = canonical(BigDecimal.valueOf(value))

        fun canonical(value: BigDecimal): String {
            val stripped = value.stripTrailingZeros()
            return if (stripped.signum() == 0) "0" else stripped.toPlainString()
        }

        fun digitsOnly(group: String): String = group.filter { it.isDigit() }

        fun withoutLeadingZeros(digits: String): String = digits.trimStart('0').ifEmpty { "0" }
    }
}
