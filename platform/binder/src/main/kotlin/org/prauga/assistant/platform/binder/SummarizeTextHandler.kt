// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.binder

import android.content.Context
import org.prauga.assistant.intent.IntentDescriptor
import org.prauga.assistant.intent.IntentHandler
import org.prauga.assistant.intent.IntentMatch
import org.prauga.assistant.intent.IntentOutcome
import org.prauga.assistant.intent.IntentParameter
import org.prauga.assistant.intent.PatternMatcher
import org.prauga.assistant.intent.Utterance
import org.prauga.assistant.understanding.Lexicon
import org.prauga.assistant.understanding.Phrase

internal class SummarizeTextHandler(
    context: Context,
    lexicon: Lexicon,
    private val summaries: Summaries,
) : IntentHandler {
    override val descriptor =
        IntentDescriptor(
            ID,
            context.getString(R.string.intent_summarize_text),
            parameters =
                listOf(
                    IntentParameter(
                        TEXT,
                        required = true,
                        context.getString(R.string.summary_question),
                    ),
                ),
        )

    private val phrases: List<Phrase> = lexicon.phrases(ID)
    private val matcher = PatternMatcher.from(ID, phrases)

    override fun match(utterance: Utterance): IntentMatch? {
        val text = utterance.normalized
        for (phrase in phrases) {
            if (!phrase.mayMatch(text)) continue
            val found = phrase.pattern.matchEntire(text) ?: continue
            if (TEXT !in phrase.slots) return IntentMatch(ID, phrase.confidence)
            val slot = found.groups[TEXT] ?: return IntentMatch(ID, phrase.confidence)
            val original = original(utterance.raw, text, slot.range.first) ?: slot.value.trim()
            return IntentMatch(ID, phrase.confidence, mapOf(TEXT to original))
        }
        return null
    }

    override fun closeness(utterance: Utterance): Float = matcher.closeness(utterance)

    override fun share(text: String): IntentMatch = IntentMatch(ID, SHARED, mapOf(TEXT to text))

    override suspend fun execute(match: IntentMatch): IntentOutcome =
        IntentOutcome.Reply(summaries.ofText(match.entities[TEXT].orEmpty()))

    companion object {
        const val ID = "summary.text"
        private const val TEXT = "text"
        private const val LEADING = ":-–—,"
        private const val SHARED = 0.9f

        /**
         * The text the user pasted, as typed: normalizing lowercases it, folds its lines and drops
         * filler words, none of which a summary should do. Finds the request's words in [raw] in
         * order and keeps what follows them; null when they can't be found.
         */
        internal fun original(raw: String, normalized: String, slotStart: Int): String? {
            var cursor = 0
            var wordStart = 0
            while (wordStart < slotStart) {
                var wordEnd = normalized.indexOf(' ', wordStart)
                if (wordEnd < 0 || wordEnd > slotStart) wordEnd = slotStart
                if (wordEnd > wordStart) {
                    val word = normalized.substring(wordStart, wordEnd)
                    val at =
                        raw.indexOf(word, cursor, ignoreCase = true).takeIf { it >= 0 }
                            ?: raw.indexOf(word.replace('\'', '’'), cursor, ignoreCase = true)
                    if (at < 0) return null
                    cursor = at + word.length
                }
                wordStart = wordEnd + 1
            }
            return raw.substring(cursor)
                .trimStart { it.isWhitespace() || it in LEADING }
                .trimEnd()
                .takeIf { it.isNotEmpty() }
        }
    }
}
