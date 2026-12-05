// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.binder

import android.content.Context
import org.prauga.assistant.context.ContextEngine
import org.prauga.assistant.context.ContextItem
import org.prauga.assistant.context.ContextQuery
import org.prauga.assistant.context.ValueCandidate
import org.prauga.assistant.context.ValueChoice
import org.prauga.assistant.context.ValueResolver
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
 * "Reply to Sam": reads Sam's newest message across the connected apps and offers three short
 * replies to pick from, saying which app the message is in and how old it is, or the reply the user
 * already worded ("reply to Sam saying ok"). Picking one goes through [replyWith], which opens a
 * messaging app with it ready. Nothing is sent without the user.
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

    /** Shared text is a message someone sent; who sent it is asked once picked. */
    override fun share(text: String): IntentMatch = IntentMatch(ID, SHARED, mapOf(MESSAGE to text))

    override suspend fun execute(match: IntentMatch): IntentOutcome {
        val to = match.entities[TO].orEmpty()
        val body = match.entities[BODY]
        match.entities[MESSAGE]?.let { message ->
            return IntentOutcome.Choices(
                context.getString(R.string.reply_shared, to),
                context.getString(R.string.reply_pick),
                suggestions.suggest(message).map { replyWith(to, it) },
            )
        }
        if (!readiness.anyEnabled() && engine.providers.value.isEmpty()) {
            return noMessage(context.getString(R.string.context_nothing_enabled), to, body)
        }
        readiness.ensureConnected(CONNECT_TIMEOUT_MILLIS)
        val types = messageTypes()
        val query = ContextQuery(text = to, types = types, limit = LIMIT, newestFirst = true)
        val items = engine.query(query).items
        if (items.isEmpty() && engine.providers.value.isEmpty() && readiness.anyEnabled()) {
            return noMessage(context.getString(R.string.context_unreachable), to, body)
        }
        val from = match.entities[FROM]
        val latest =
            when (val choice = latestFrom(to, from, items, types)) {
                is ValueChoice.Use -> choice.candidate.value
                // Picked from a question already: keep the message picked, else the newest.
                is ValueChoice.Ask ->
                    if (from != null) {
                        val picked = match.entities[ITEM]
                        (choice.candidates.firstOrNull { it.value.id == picked }
                                ?: choice.candidates[0])
                            .value
                    } else return whose(to, body, choice.candidates.map { it.value })
                ValueChoice.None ->
                    return noMessage(context.getString(R.string.reply_nothing_from, to), to, body)
            }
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

    /**
     * The newest message with text whose title names [who], across all apps (or only the app [from]
     * when the user picked one). A title that is exactly [who] beats one that only contains it.
     * Messages from different people, or two at the same moment, are all returned to ask.
     */
    private fun latestFrom(
        who: String,
        from: String?,
        items: List<ContextItem>,
        types: Set<String>,
    ): ValueChoice<ContextItem> {
        val name = who.trim()
        val matching =
            items.filter {
                (types.isEmpty() || it.type in types) &&
                    it.content.isNotBlank() &&
                    it.title.contains(name, ignoreCase = true) &&
                    (from == null || it.source.packageName == from)
            }
        val exact = matching.filter { it.title.trim().equals(name, ignoreCase = true) }
        return ValueResolver.resolve(
            exact
                .ifEmpty { matching }
                .map {
                    val person = it.title.trim().lowercase()
                    ValueCandidate(
                        it,
                        person,
                        it.source,
                        it.timestamp,
                        key = person + '\n' + it.content.trim(),
                    )
                }
        )
    }

    /** Asks whose message to reply to when [who] fits several, newest first. */
    /** Asks which person was meant; a reply the user already worded travels with the choice. */
    private fun whose(who: String, body: String?, messages: List<ContextItem>): IntentOutcome =
        IntentOutcome.Choices(
            context.getString(R.string.reply_several, who),
            context.getString(R.string.reply_who),
            messages.take(MAX_PEOPLE).map {
                IntentOption(
                    context.getString(
                        R.string.reply_option,
                        it.title,
                        excerpt(it.content),
                        provenance.of(it),
                    ),
                    ID,
                    listOfNotNull(
                            TO to it.title,
                            FROM to it.source.packageName,
                            ITEM to it.id,
                            body?.let { BODY to it },
                        )
                        .toMap(),
                )
            },
        )

    /** [text] short enough for an option, cut between characters rather than inside an emoji. */
    private fun excerpt(text: String): String {
        val trimmed = text.trim()
        if (trimmed.length <= MAX_EXCERPT) return trimmed
        val end = if (trimmed[MAX_EXCERPT - 1].isHighSurrogate()) MAX_EXCERPT - 1 else MAX_EXCERPT
        return context.getString(R.string.reply_excerpt, trimmed.substring(0, end).trimEnd())
    }

    companion object {
        const val ID = "compose.reply"
        private const val TO = "to"
        private const val BODY = "body"

        /** The app the user picked when several had a message from someone of that name. */
        private const val FROM = "from"

        /** The message the user picked, for two from the same person at the same moment. */
        private const val ITEM = "item"

        /** A message shared from another app, to reply to without looking it up. */
        private const val MESSAGE = "message"
        private const val SHARED = 0.8f
        private const val LIMIT = 30
        private const val MAX_PEOPLE = 3
        private const val MAX_EXCERPT = 60
        private const val CONNECT_TIMEOUT_MILLIS = 300L
        private const val MESSAGE_WORDS = "vocabulary.message"
    }
}
