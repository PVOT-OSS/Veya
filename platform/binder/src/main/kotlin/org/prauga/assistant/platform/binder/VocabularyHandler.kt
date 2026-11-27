// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.binder

import android.content.Context
import org.prauga.assistant.context.ContextQuery
import org.prauga.assistant.intent.IntentDescriptor
import org.prauga.assistant.intent.IntentHandler
import org.prauga.assistant.intent.IntentMatch
import org.prauga.assistant.intent.IntentOutcome
import org.prauga.assistant.intent.Utterance
import org.prauga.assistant.understanding.Lexicon

internal class VocabularyHandler(
    context: Context,
    lexicon: Lexicon,
    vocabulary: VocabularySource,
    grants: IntegrationGrants,
    private val replies: ContextReplies,
) : IntentHandler {
    override val descriptor = IntentDescriptor(ID, context.getString(R.string.intent_app_data))

    private val phrases = VocabularyPhrases(lexicon, vocabulary, grants, ID, MESSAGES)

    override fun match(utterance: Utterance): IntentMatch? = phrases.match(utterance, ID)

    override suspend fun execute(match: IntentMatch): IntentOutcome {
        val request =
            phrases.request(match)
                ?: return replies.answer(ContextQuery(limit = LIMIT), replies.nothingOf(""))
        val flagWord = request.flagWord
        return replies.answer(
            request.query(LIMIT),
            emptyText = replies.nothingFor(request),
            keep = request::keeps,
            tags = { item -> flagWord?.takeIf { request.flagged(item) }?.let(::listOf).orEmpty() },
        )
    }

    companion object {
        const val ID = "context.vocabulary"
        private const val LIMIT = 5
        private const val MESSAGES = "context.vocabulary.messages"
    }
}
