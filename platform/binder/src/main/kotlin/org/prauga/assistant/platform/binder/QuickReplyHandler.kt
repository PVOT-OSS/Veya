// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.binder

import android.content.Context
import org.prauga.assistant.context.ContextEngine
import org.prauga.assistant.context.ContextItem
import org.prauga.assistant.context.ContextQuery
import org.prauga.assistant.intent.IntentDescriptor
import org.prauga.assistant.intent.IntentHandler
import org.prauga.assistant.intent.IntentMatch
import org.prauga.assistant.intent.IntentOption
import org.prauga.assistant.intent.IntentOutcome
import org.prauga.assistant.intent.IntentParameter
import org.prauga.assistant.intent.PatternMatcher
import org.prauga.assistant.intent.Utterance
import org.prauga.assistant.understanding.Lexicon
import org.prauga.assistant.understanding.Writer

/**
 * "Reply to Sam": reads Sam's latest message from the connected apps and offers three short replies
 * to pick from, saying which app the message is in and how old it is, or the reply the user already
 * worded ("reply to Sam saying ok"). Picking one goes through [replyWith], which opens a messaging
 * app with it ready. Nothing is sent without the user.
 */
class QuickReplyHandler(
    private val context: Context,
    lexicon: Lexicon,
    private val engine: ContextEngine,
    private val readiness: ContextReadiness,
    writer: Writer,
    private val replyWith: (to: String, body: String) -> IntentOption,
    clock: () -> Long = System::currentTimeMillis,
) : IntentHandler {
    override val descriptor =
        IntentDescriptor(
            ID,
            context.getString(R.string.intent_quick_reply),
            parameters =
                listOf(IntentParameter(TO, required = true, context.getString(R.string.reply_who))),
        )

    private val matcher = PatternMatcher.from(ID, lexicon.phrases(ID))
    private val suggestions = ReplySuggestions(context, lexicon, writer)
    private val provenance = Provenance(context, clock)
    private val messageWords = lexicon.words(MESSAGE_WORDS)

    override fun match(utterance: Utterance): IntentMatch? {
        val found = matcher.match(utterance) ?: return null
        val to = found.entities[TO] ?: return found
        val entities = HashMap<String, String>(2)
        val start = utterance.raw.indexOf(to, ignoreCase = true)
        entities[TO] = if (start < 0) to else utterance.raw.substring(start, start + to.length)
        found.entities[BODY]?.let { entities[BODY] = utterance.original(it) }
        return found.copy(entities = entities)
    }

    override fun closeness(utterance: Utterance): Float = matcher.closeness(utterance)

    override suspend fun execute(match: IntentMatch): IntentOutcome {
        val to = match.entities[TO].orEmpty()
        val body = match.entities[BODY]
        if (!readiness.anyEnabled() && engine.providers.value.isEmpty()) {
            return noMessage(context.getString(R.string.context_nothing_enabled), to, body)
        }
        readiness.ensureConnected(CONNECT_TIMEOUT_MILLIS)
        val types = messageTypes()
        val items = engine.query(ContextQuery(text = to, types = types, limit = LIMIT)).items
        if (items.isEmpty() && engine.providers.value.isEmpty() && readiness.anyEnabled()) {
            return noMessage(context.getString(R.string.context_unreachable), to, body)
        }
        val latest =
            latestFrom(to, items, types)
                ?: return noMessage(context.getString(R.string.reply_nothing_from, to), to, body)
        val replies = if (body != null) listOf(body) else suggestions.suggest(latest.content)
        return IntentOutcome.Choices(
            context.getString(
                R.string.reply_latest,
                latest.title,
                latest.content,
                provenance.of(latest),
            ),
            context.getString(R.string.reply_pick),
            replies.map { replyWith(latest.title, it) },
        )
    }

    /**
     * [text] says why there is no message to reply to; a reply the user already worded is still
     * offered, to [to] as the contacts name them.
     */
    private fun noMessage(text: String, to: String, body: String?): IntentOutcome =
        if (body == null) IntentOutcome.Reply(text)
        else
            IntentOutcome.Choices(
                text,
                context.getString(R.string.reply_pick),
                listOf(replyWith(to, body)),
            )

    /**
     * The types connected apps call messages, so a note titled "Sam" isn't taken for Sam's message.
     * Empty when no app says, and then any item with text counts.
     */
    private fun messageTypes(): Set<String> {
        val types = HashSet<String>()
        for (provider in engine.providers.value.values) {
            for (type in provider.descriptor.vocabulary) {
                if (type.synonyms.any { it in messageWords }) types += type.id
            }
        }
        return types
    }

    /** The newest message with text whose title names [who]: a message from that person. */
    private fun latestFrom(
        who: String,
        items: List<ContextItem>,
        types: Set<String>,
    ): ContextItem? =
        items
            .filter {
                (types.isEmpty() || it.type in types) &&
                    it.content.isNotBlank() &&
                    it.title.contains(who, ignoreCase = true)
            }
            .maxByOrNull { it.timestamp }

    companion object {
        const val ID = "compose.reply"
        private const val TO = "to"
        private const val BODY = "body"
        private const val LIMIT = 10
        private const val CONNECT_TIMEOUT_MILLIS = 300L
        private const val MESSAGE_WORDS = "vocabulary.message"
    }
}
