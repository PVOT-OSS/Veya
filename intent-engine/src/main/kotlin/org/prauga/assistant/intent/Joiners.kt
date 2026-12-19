// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.intent

import org.prauga.assistant.understanding.Lexicon

/**
 * The words that join two requests said as one: "turn on the torch and set an alarm for 7". From
 * the lexicon's `request.joiner` words; a language without them joins none.
 */
class Joiners(words: Set<String>) {
    private val joint: Regex? =
        words
            .map(String::trim)
            .filter(String::isNotEmpty)
            .sortedByDescending(String::length)
            .ifEmpty { null }
            ?.joinToString("|", prefix = "(?:\\s*,)?\\s+(?:", postfix = ")\\s+") {
                it.split(WHITESPACE).joinToString("\\s+") { word -> Regex.escape(word) }
            }
            ?.let { Regex(it, RegexOption.IGNORE_CASE) }

    /**
     * Where in [text] one request may end and the next begin: the joining words with their spaces.
     */
    fun joints(text: String): List<IntRange> =
        joint?.findAll(text)?.map { it.range }?.toList().orEmpty()

    /**
     * Every way to cut [text] at its joints into requests, fewest first; empty when it has none, or
     * more than [MAX_JOINTS].
     */
    fun ways(text: String): Sequence<List<String>> {
        val joints = joints(text)
        if (joints.isEmpty() || joints.size > MAX_JOINTS) return emptySequence()
        return (1 until (1 shl joints.size)).sortedBy(Integer::bitCount).asSequence().map { way ->
            val cuts = joints.filterIndexed { index, _ -> way and (1 shl index) != 0 }
            val starts = listOf(0) + cuts.map { it.last + 1 }
            val ends = cuts.map { it.first } + text.length
            starts.zip(ends) { start, end -> text.substring(start, end).trim() }
        }
    }

    companion object {
        const val ID = "request.joiner"

        // Up to four requests at once; each joint doubles the ways to try.
        const val MAX_JOINTS = 3

        private val WHITESPACE = Regex("\\s+")

        val NONE = Joiners(emptySet())

        fun of(lexicon: Lexicon) = if (lexicon.has(ID)) Joiners(lexicon.words(ID)) else NONE
    }
}

/**
 * [text] as two or more requests said as one ("turn on the torch and set an alarm for 7"), each
 * ready to run, in the order said; null unless a phrase rule takes every part on its own, with
 * nothing to ask. The split with the fewest parts wins. A rule that takes [text] whole keeps it
 * whole only when it reads the user's own words, such as a message ("text mom I'm late and
 * hungry"): a timer's free-text duration would otherwise swallow the request that follows it. Only
 * rules split a request: the model reads [text] whole.
 */
fun IntentEngine.split(text: String): List<Resolution.Matched>? {
    val ways = joiners.ways(text)
    if (ways.none()) return null
    if (resolve(text, consult = false).candidates().any { it.quotes() }) return null
    for (parts in ways) {
        val read = parts.map { resolve(it, consult = false) }
        val ready = read.filterIsInstance<Resolution.Matched>()
        if (ready.size == read.size) return ready
    }
    return null
}

private fun Resolution.candidates(): List<Candidate> =
    when (this) {
        is Resolution.Matched -> listOf(candidate)
        is Resolution.Ambiguous -> candidates
        is Resolution.NeedsPermission -> listOf(candidate)
        is Resolution.MissingParameter -> listOf(candidate)
        Resolution.NoMatch -> emptyList()
    }

private fun Candidate.quotes(): Boolean = handler.descriptor.parameters.any { it.verbatim }
