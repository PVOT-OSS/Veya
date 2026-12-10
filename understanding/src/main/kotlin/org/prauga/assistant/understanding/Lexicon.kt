// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.understanding

import java.time.DayOfWeek
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale

/** A phrase that means an intent: a compiled pattern, how sure it is, and the slots it fills. */
class Phrase(
    val pattern: Regex,
    val confidence: Float,
    val slots: List<String>,
    /** Text that must contain one of each group's words for [pattern] to match; checked first. */
    val required: List<List<String>> = emptyList(),
) {
    /** False when [text] can't match, without running the regex. */
    fun mayMatch(text: String): Boolean = satisfied(required, text)

    companion object {
        /** True when [text] holds one word of every group in [required]; allocates nothing. */
        fun satisfied(required: List<List<String>>, text: String): Boolean {
            for (group in required.indices) {
                val words = required[group]
                var found = false
                for (word in words.indices) {
                    if (text.contains(words[word])) {
                        found = true
                        break
                    }
                }
                if (!found) return false
            }
            return true
        }
    }
}

/**
 * Everything Veya knows about the words of the languages it reads. Code only names meanings
 * ("duration.unit", "app.open"); the words live in `lexicon/<language>.lex` data files, so a new
 * language is a new file, not new code.
 *
 * File format, one entry per line, `#` starts a comment:
 * ```
 * [words name]          one word or phrase per line, or several separated by `|`
 * [values name]         `word = number` per line
 * [intent id]           `confidence pattern` per line
 * [card id]             `says: name`, `slot name: kind` and `example: request` lines
 * ```
 *
 * In patterns, `<name>` is any word of a list and `{slot}` captures text into a slot.
 * `{slot=<name>}` captures only words of that list; `{slot=regex}` captures what the regex matches.
 */
class Lexicon
private constructor(
    val languages: List<String>,
    private val tables: Map<String, Map<String, Double>>,
    private val intents: Map<String, List<Template>>,
    private val cards: Map<String, CardText>,
) {
    private class Template(val confidence: Float, val pattern: String)

    /** What a `[card id]` section says about an action; read by [ActionCards]. */
    internal class CardText {
        var says = ""
        val kinds = LinkedHashMap<String, String>()
        val examples = ArrayList<String>()

        fun read(line: String, number: Int) {
            val key = line.substringBefore(':').trim()
            val value = line.substringAfter(':', "").trim()
            require(':' in line && value.isNotEmpty()) { "Line $number: expected key: value" }
            when {
                key == SAYS -> says = value
                key == EXAMPLE -> examples += value
                key.startsWith(SLOT) -> kinds[key.removePrefix(SLOT).trim()] = value
                else -> error("Line $number: a card has says, slot and example lines")
            }
        }

        private companion object {
            const val SAYS = "says"
            const val EXAMPLE = "example"
            const val SLOT = "slot "
        }
    }

    private val compiled = HashMap<String, WordTable>()

    fun table(name: String): WordTable =
        synchronized(compiled) {
            compiled.getOrPut(name) {
                WordTable(requireNotNull(tables[name]) { "Lexicon has no list $name" })
            }
        }

    /** Like [table], but empty when no loaded language has the list. */
    fun optional(name: String): WordTable = if (name in tables) table(name) else WordTable.EMPTY

    fun words(name: String): Set<String> = table(name).keys

    fun has(name: String): Boolean = name in tables

    /** The ids of every `[intent]` section. */
    val intentIds: Set<String>
        get() = intents.keys

    /** The ids of the actions this lexicon has a card for. */
    val cardIds: Set<String>
        get() = cards.keys

    internal fun card(id: String): CardText? = cards[id]

    /**
     * The slots [intentId]'s phrases capture, in the order they first appear; read from the phrase
     * text without compiling it, so lists filled at runtime need not be known.
     */
    fun slots(intentId: String): List<String> {
        val names = ArrayList<String>(4)
        intents[intentId].orEmpty().forEach { template ->
            val pattern = template.pattern
            for (index in pattern.indices) {
                if (pattern[index] != '{' || slotEnd(pattern, index) < 0) continue
                val end = pattern.indexOfAny(SLOT_NAME_END, index + 1)
                val name = pattern.substring(index + 1, end)
                if (name !in names) names += name
            }
        }
        return names
    }

    /** The phrases of [intentId]; `<name>` resolves from [lists] first, then this lexicon. */
    fun phrases(
        intentId: String,
        lists: Map<String, Collection<String>> = emptyMap(),
    ): List<Phrase> =
        intents[intentId].orEmpty().map { template ->
            val slots = ArrayList<String>(2)
            val regex = expand(template.pattern, lists, slots)
            Phrase(
                Regex(regex),
                template.confidence,
                slots,
                Requirements.of(template.pattern) { name -> lists[name] ?: words(name) },
            )
        }

    private fun expand(
        pattern: String,
        lists: Map<String, Collection<String>>,
        slots: MutableList<String>,
    ): String {
        val out = StringBuilder(pattern.length * 2)
        var index = 0
        while (index < pattern.length) {
            val char = pattern[index]
            val listEnd = if (char == '<') listEnd(pattern, index) else -1
            val slotEnd = if (char == '{') slotEnd(pattern, index) else -1
            when {
                listEnd > 0 -> {
                    out.append(alternation(pattern.substring(index + 1, listEnd), lists))
                    index = listEnd + 1
                }
                slotEnd > 0 -> {
                    val body = pattern.substring(index + 1, slotEnd)
                    val name = body.substringBefore('=')
                    val inner =
                        if ('=' in body) expand(body.substringAfter('='), lists, slots) else ANY
                    slots += name
                    out.append("(?<").append(name).append('>').append(inner).append(')')
                    index = slotEnd + 1
                }
                else -> {
                    out.append(char)
                    index++
                }
            }
        }
        return out.toString()
    }

    private fun alternation(name: String, lists: Map<String, Collection<String>>): String {
        val words = lists[name] ?: words(name)
        if (words.isEmpty()) return NEVER
        return words
            .sortedByDescending { it.length }
            .joinToString("|", "(?:", ")") { Regex.escape(it) }
    }

    companion object {
        private val SLOT_NAME_END = charArrayOf('=', '}')
        private const val ANY = ".+?"
        private const val NEVER = "(?!)"
        private const val ENGLISH = "en"
        private const val WEEKDAYS = "weekday"
        private const val MONTHS = "month"
        private val NAME_STYLES =
            listOf(
                TextStyle.FULL,
                TextStyle.SHORT,
                TextStyle.FULL_STANDALONE,
                TextStyle.SHORT_STANDALONE,
            )

        /** A day or month name, or null when the platform gives only a number for it. */
        private fun name(display: String, locale: Locale): String? =
            display.lowercase(locale).trimEnd('.').takeUnless { text -> text.all { it.isDigit() } }

        private val NAME = Regex("[a-z@][a-z0-9.]*")
        private val SLOT = Regex("[a-z][a-zA-Z0-9]*")

        /** The device's languages plus English, which is always understood. */
        fun load(locales: List<Locale>): Lexicon {
            val languages = (locales.map { it.language } + ENGLISH).distinct()
            val sources = languages.mapNotNull { language ->
                read(language)?.let { language to it }
            }
            return merge(
                sources.map { it.first },
                sources.map { it.second },
                locales + Locale.ENGLISH,
            )
        }

        fun english(): Lexicon = load(listOf(Locale.ENGLISH))

        /** Builds a lexicon from file contents; for tests and language packs. */
        fun parse(vararg files: String): Lexicon =
            merge(files.indices.map { "test$it" }, files.toList(), listOf(Locale.ENGLISH))

        private fun read(language: String): String? =
            Lexicon::class
                .java
                .getResourceAsStream("/org/prauga/assistant/understanding/lexicon/$language.lex")
                ?.use { it.readBytes().toString(Charsets.UTF_8) }

        private fun merge(
            languages: List<String>,
            files: List<String>,
            locales: List<Locale>,
        ): Lexicon {
            val tables = HashMap<String, HashMap<String, Double>>()
            val intents = HashMap<String, MutableList<Template>>()
            val cards = HashMap<String, CardText>()
            files.forEach { parseInto(it, tables, intents, cards) }
            val weekdays = tables.getOrPut(WEEKDAYS) { HashMap() }
            val months = tables.getOrPut(MONTHS) { HashMap() }
            locales.distinct().forEach { locale ->
                NAME_STYLES.forEach { style ->
                    DayOfWeek.entries.forEach { day ->
                        name(day.getDisplayName(style, locale), locale)?.let {
                            weekdays.putIfAbsent(it, day.value.toDouble())
                        }
                    }
                    Month.entries.forEach { month ->
                        name(month.getDisplayName(style, locale), locale)?.let {
                            months.putIfAbsent(it, month.value.toDouble())
                        }
                    }
                }
            }
            return Lexicon(languages, tables, intents, cards)
        }

        private fun parseInto(
            text: String,
            tables: HashMap<String, HashMap<String, Double>>,
            intents: HashMap<String, MutableList<Template>>,
            cards: HashMap<String, CardText>,
        ) {
            val ownCards = HashMap<String, CardText>()
            var kind = ""
            var name = ""
            text.lineSequence().forEachIndexed { number, raw ->
                val line = raw.substringBefore(" #").trim()
                if (line.isEmpty() || line.startsWith("#")) return@forEachIndexed
                if (line.startsWith("[") && line.endsWith("]")) {
                    val header = line.substring(1, line.length - 1).trim().split(' ')
                    require(header.size == 2) { "Line ${number + 1}: expected [kind name]" }
                    kind = header[0]
                    name = header[1]
                    when (kind) {
                        "intent" -> Unit
                        "card" -> ownCards.getOrPut(name) { CardText() }
                        else -> tables.getOrPut(name) { HashMap() }
                    }
                    return@forEachIndexed
                }
                when (kind) {
                    "card" -> ownCards.getValue(name).read(line, number + 1)
                    "words" ->
                        line
                            .split('|')
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                            .forEach { tables.getValue(name).putIfAbsent(it, 0.0) }
                    "values" -> {
                        val word = line.substringBeforeLast('=').trim()
                        val value = line.substringAfterLast('=').trim().toDoubleOrNull()
                        require(word.isNotEmpty() && value != null) {
                            "Line ${number + 1}: expected word = number"
                        }
                        tables.getValue(name).putIfAbsent(word, value)
                    }
                    "intent" -> {
                        val confidence = line.substringBefore(' ').toFloatOrNull()
                        require(confidence != null && confidence in 0f..1f) {
                            "Line ${number + 1}: expected confidence then pattern"
                        }
                        intents.getOrPut(name) { ArrayList() } +=
                            Template(confidence, line.substringAfter(' ').trim())
                    }
                    else -> error("Line ${number + 1}: entry outside a section")
                }
            }
            ownCards.forEach { (id, card) -> cards.putIfAbsent(id, card) }
        }

        internal fun listEnd(pattern: String, start: Int): Int {
            val end = pattern.indexOf('>', start)
            if (end < 0) return -1
            return end.takeIf { NAME.matches(pattern.substring(start + 1, end)) } ?: -1
        }

        internal fun slotEnd(pattern: String, start: Int): Int {
            var depth = 0
            for (index in start until pattern.length) {
                when (pattern[index]) {
                    '{' -> depth++
                    '}' ->
                        if (--depth == 0) {
                            val name = pattern.substring(start + 1, index).substringBefore('=')
                            return index.takeIf { SLOT.matches(name) } ?: -1
                        }
                }
            }
            return -1
        }
    }
}
