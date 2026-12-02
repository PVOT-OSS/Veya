// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.binder

import android.content.Context
import org.prauga.assistant.intent.IntentDescriptor
import org.prauga.assistant.intent.IntentHandler
import org.prauga.assistant.intent.IntentMatch
import org.prauga.assistant.intent.IntentOutcome
import org.prauga.assistant.intent.Utterance
import org.prauga.assistant.understanding.Lexicon

/**
 * Summarizes what connected apps share, in the words they declared. Items come through the context
 * engine, so the user's grants and each app's sensitivity ceiling apply as for any lookup.
 */
internal class SummarizeContextHandler(
    context: Context,
    lexicon: Lexicon,
    vocabulary: VocabularySource,
    grants: IntegrationGrants,
    private val replies: ContextReplies,
    private val summaries: Summaries,
) : IntentHandler {
    override val descriptor =
        IntentDescriptor(ID, context.getString(R.string.intent_summarize_context))

    private val phrases = VocabularyPhrases(lexicon, vocabulary, grants, ID, MESSAGES)

    override fun match(utterance: Utterance): IntentMatch? = phrases.match(utterance, ID)

    override fun closeness(utterance: Utterance): Float = phrases.closeness(utterance)

    override suspend fun execute(match: IntentMatch): IntentOutcome {
        val request = phrases.request(match) ?: return IntentOutcome.Reply(replies.nothingOf(""))
        val items =
            when (val found = replies.find(request.query(LIMIT), request::keeps)) {
                is ContextReplies.Found.Status -> return found.outcome
                is ContextReplies.Found.Items -> found.items
            }
        if (items.isEmpty()) return IntentOutcome.Reply(replies.nothingFor(request))
        return IntentOutcome.Reply(summaries.ofItems(items))
    }

    companion object {
        const val ID = "summary.context"
        private const val MESSAGES = "summary.context.messages"
        private const val LIMIT = 20
    }
}
