// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.binder

import android.content.Context
import java.time.Instant
import java.time.ZoneId
import org.prauga.assistant.context.ContextEngine
import org.prauga.assistant.context.ContextItem
import org.prauga.assistant.context.ContextQuery
import org.prauga.assistant.context.ValueCandidate
import org.prauga.assistant.context.ValueChoice
import org.prauga.assistant.context.ValueResolver
import org.prauga.assistant.intent.Found
import org.prauga.assistant.intent.PatternMatcher
import org.prauga.assistant.intent.References
import org.prauga.assistant.intent.Referred
import org.prauga.assistant.intent.Utterance
import org.prauga.assistant.understanding.Lexicon

/**
 * Details that name something a person sent: "the address Sam sent yesterday" is the address in
 * Sam's newest message from yesterday that has one, across the apps the user connected. Several in
 * that message are asked about; none says so. The words are the lexicon's `reference.*`.
 */
class MessageReferences(
    private val context: Context,
    lexicon: Lexicon,
    private val engine: ContextEngine,
    private val readiness: ContextReadiness,
    private val mentions: Mentions = AndroidMentions(context),
    private val clock: () -> Long = System::currentTimeMillis,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) : References {
    private val kinds: Map<String, MentionKind> =
        MentionKind.entries
            .flatMap { kind ->
                lexicon.words(KIND_WORDS + kind.name.lowercase()).map { it to kind }
            }
            .toMap()
    private val days = lexicon.table(DAYS)
    private val fillers = Utterance.Fillers.of(lexicon)
    private val matcher = PatternMatcher.from(ID, lexicon.phrases(ID, mapOf(KINDS to kinds.keys)))
    private val messageWords = lexicon.words(MESSAGE_WORDS)
    private val provenance = Provenance(context, clock)

    override suspend fun find(detail: String): Referred? {
        val said = read(detail) ?: return null
        if (!readiness.anyEnabled() && engine.providers.value.isEmpty()) {
            return Referred.Missing(context.getString(R.string.context_nothing_enabled))
        }
        readiness.ensureConnected(CONNECT_TIMEOUT_MILLIS)
        val found = messages(said).flatMap { item -> mentioned(said.kind, item) }
        val question = context.getString(R.string.reference_which, said.word)
        return when (val choice = ValueResolver.resolve(found)) {
            is ValueChoice.Use -> Referred.Values(listOf(found(choice.candidate)), question)
            is ValueChoice.Ask ->
                Referred.Values(choice.candidates.take(MAX_CHOICES).map(::found), question)
            ValueChoice.None -> Referred.Missing(nothing(said))
        }
    }

    /**
     * What [detail] names, by the lexicon's `reference.message` phrases; null for anything else.
     */
    private fun read(detail: String): Said? {
        val utterance = Utterance(detail, fillers)
        val said = matcher.match(utterance) ?: return null
        val word = said.entities[KIND] ?: return null
        val kind = kinds[word] ?: return null
        val who = said.entities[WHO]?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val day = said.entities[DAY]
        val window = day?.let { days[it] }?.let { window(it.toLong()) }
        return Said(word, kind, who, utterance.typed(who), day, window)
    }

    /** The messages from whoever [said] names, newest first, within its day when it names one. */
    private suspend fun messages(said: Said): List<ContextItem> {
        val types = engine.messageTypes(messageWords)
        val window = said.window
        val query =
            ContextQuery(
                text = said.who,
                types = types,
                since = window?.first,
                limit = LIMIT,
                newestFirst = true,
            )
        return engine.query(query).items.filter {
            (types.isEmpty() || it.type in types) &&
                it.title.contains(said.who, ignoreCase = true) &&
                (window == null || it.timestamp < window.last)
        }
    }

    private fun nothing(said: Said): String =
        if (said.day == null) context.getString(R.string.reference_nothing, said.word, said.typed)
        else context.getString(R.string.reference_nothing_on, said.word, said.typed, said.day)

    /** What [item] mentions of [kind], each a candidate of the same kind, so newer wins. */
    private fun mentioned(kind: MentionKind, item: ContextItem): List<ValueCandidate<Mention>> =
        mentions.of(kind, item.content).distinct().map { value ->
            ValueCandidate(
                Mention(value, item),
                kind.name,
                item.source,
                item.timestamp,
                key = value.lowercase(),
            )
        }

    private fun found(candidate: ValueCandidate<Mention>): Found {
        val (value, item) = candidate.value
        return Found(
            value,
            context.getString(R.string.reference_found, value, item.title, provenance.of(item)),
        )
    }

    /** From the start of the day [daysBack] days ago to the start of the next, in milliseconds. */
    private fun window(daysBack: Long): LongRange {
        val zone = zone()
        val day = Instant.ofEpochMilli(clock()).atZone(zone).toLocalDate().minusDays(daysBack)
        val start = day.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return start..end
    }

    private data class Mention(val value: String, val item: ContextItem)

    /**
     * A detail naming what someone sent: the user's [word] for its [kind], [who] sent it (as
     * [typed]), and the [day] said with its [window].
     */
    private class Said(
        val word: String,
        val kind: MentionKind,
        val who: String,
        val typed: String,
        val day: String?,
        val window: LongRange?,
    )

    private companion object {
        const val ID = "reference.message"
        const val KIND = "kind"
        const val WHO = "who"
        const val DAY = "day"
        const val KINDS = "reference.kinds"
        const val KIND_WORDS = "reference."
        const val DAYS = "reference.days"
        const val MESSAGE_WORDS = "vocabulary.message"
        const val LIMIT = 30
        const val MAX_CHOICES = 3
        const val CONNECT_TIMEOUT_MILLIS = 300L
    }
}
