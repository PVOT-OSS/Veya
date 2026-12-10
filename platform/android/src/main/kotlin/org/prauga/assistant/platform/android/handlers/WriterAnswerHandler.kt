// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.android.handlers

import android.content.Context
import org.prauga.assistant.intent.IntentDescriptor
import org.prauga.assistant.intent.IntentHandler
import org.prauga.assistant.intent.IntentMatch
import org.prauga.assistant.intent.IntentOutcome
import org.prauga.assistant.intent.PatternMatcher
import org.prauga.assistant.intent.Utterance
import org.prauga.assistant.platform.android.R
import org.prauga.assistant.understanding.Lexicon
import org.prauga.assistant.understanding.Writer

/**
 * Open-ended requests ("write me a poem about the sea", "tell me a joke") answered by the optional
 * on-device [writer]: matched by the lexicon's phrases, or handed over by the understanding model
 * when nothing Veya does fits but the request asks for text. Without a writer, Veya says how to add
 * one instead of guessing.
 */
class WriterAnswerHandler(
    private val context: Context,
    lexicon: Lexicon,
    private val writer: Writer,
) : IntentHandler {
    override val descriptor =
        IntentDescriptor(ID, context.getString(R.string.intent_writer_answer), habit = false)

    private val matcher = PatternMatcher.from(ID, lexicon.phrases(ID))

    override fun match(utterance: Utterance): IntentMatch? = matcher.match(utterance)

    override suspend fun execute(match: IntentMatch): IntentOutcome {
        val request = match.entities[SUBJECT]?.trim().orEmpty()
        if (request.isEmpty()) return IntentOutcome.Failed(context.getString(R.string.writer_empty))
        if (!writer.ready) return IntentOutcome.Reply(context.getString(R.string.writer_missing))
        val language = context.resources.configuration.locales[0].toLanguageTag()
        val text =
            writer.write(Writer.Task.ANSWER, request, language, MAX_WORDS)?.trim()?.ifEmpty { null }
                ?: return IntentOutcome.Failed(context.getString(R.string.writer_failed))
        return IntentOutcome.Reply(context.getString(R.string.writer_answer, text))
    }

    companion object {
        const val ID = "writer.answer"
        const val SUBJECT = "subject"
        private const val MAX_WORDS = 120
    }
}
