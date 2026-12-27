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
import org.prauga.assistant.intent.IntentOutcome
import org.prauga.assistant.intent.PatternMatcher
import org.prauga.assistant.intent.Utterance
import org.prauga.assistant.understanding.Lexicon
import org.prauga.assistant.understanding.Phrase

/**
 * "What's new" and "anything new from <app>": the signals the apps the user turned on pushed
 * recently, newest first, asked of the context engine so each app's grant applies. A name that is
 * no app's narrows the list to signals that mention it, as in "anything new from Sam".
 */
internal class SignalsHandler(
    private val context: Context,
    lexicon: Lexicon,
    private val engine: ContextEngine,
    private val grants: IntegrationGrants,
    private val provenance: Provenance,
    private val clock: () -> Long,
) : IntentHandler {
    override val descriptor = IntentDescriptor(ID, context.getString(R.string.intent_signals))

    private val phrases: List<Phrase> = lexicon.phrases(ID)
    private val matcher = PatternMatcher.from(ID, phrases)

    override fun match(utterance: Utterance): IntentMatch? {
        val text = utterance.normalized
        for (phrase in phrases) {
            if (!phrase.mayMatch(text)) continue
            val found = phrase.pattern.matchEntire(text) ?: continue
            val app =
                if (APP !in phrase.slots) null
                else found.groups[APP]?.value?.trim()?.takeIf { it.isNotEmpty() }
            return IntentMatch(ID, phrase.confidence, app?.let { mapOf(APP to it) }.orEmpty())
        }
        return null
    }

    override fun closeness(utterance: Utterance): Float = matcher.closeness(utterance)

    override suspend fun execute(match: IntentMatch): IntentOutcome {
        if (grants.all.value.values.none { it.enabled }) {
            return IntentOutcome.Reply(context.getString(R.string.context_nothing_enabled))
        }
        val from = match.entities[APP]
        val query =
            ContextQuery(
                types = setOf(SignalStore.CONTEXT_TYPE),
                since = clock() - WINDOW_MILLIS,
                limit = ContextQuery.MAX_LIMIT,
                newestFirst = true,
            )
        val items = engine.query(query).items
        val byApp = from?.let { name -> items.filter { it.source.label.contains(name, true) } }
        val shown =
            when {
                from == null -> items
                !byApp.isNullOrEmpty() -> byApp
                else -> items.filter { it.title.contains(from, ignoreCase = true) }
            }.take(LIMIT)
        if (shown.isEmpty()) {
            return IntentOutcome.Reply(
                if (from == null) context.getString(R.string.signals_none)
                else context.getString(R.string.signals_none_from, from),
            )
        }
        return IntentOutcome.Reply(
            buildString {
                append(context.getString(R.string.signals_header))
                shown.forEach { item ->
                    append('\n')
                    append(
                        context.getString(R.string.signals_line, title(item), provenance.of(item)),
                    )
                }
            },
            shown
                .mapNotNull { item ->
                    item.link?.let {
                        AppLinks.option(context, title(item), item.source.packageName, it)
                    }
                }
                .take(MAX_OPENINGS),
        )
    }

    private fun title(item: ContextItem): String =
        item.title.ifBlank { context.getString(R.string.signal_untitled) }

    companion object {
        const val ID = "context.signals"
        private const val APP = "app"
        private const val LIMIT = 8
        private const val MAX_OPENINGS = 3
        private const val WINDOW_MILLIS = 24 * 60 * 60 * 1000L
    }
}
