// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.binder

import android.content.Context
import org.prauga.assistant.context.ContextEngine
import org.prauga.assistant.context.ContextItem
import org.prauga.assistant.context.ContextQuery
import org.prauga.assistant.context.ContextResult
import org.prauga.assistant.context.SkipReason
import org.prauga.assistant.intent.IntentOption
import org.prauga.assistant.intent.IntentOutcome

internal class ContextReplies(
    private val context: Context,
    private val engine: ContextEngine,
    private val readiness: ContextReadiness,
    private val provenance: Provenance,
) {
    suspend fun answer(
        query: ContextQuery,
        emptyText: String,
        keep: (ContextItem) -> Boolean = { true },
        tags: (ContextItem) -> List<String> = { emptyList() },
    ): IntentOutcome {
        val items =
            when (val found = find(query, keep)) {
                is Found.Status -> return found.outcome
                is Found.Items -> found.items
            }
        if (items.isEmpty()) return IntentOutcome.Reply(emptyText)
        return IntentOutcome.Reply(
            buildString {
                append(context.getString(R.string.context_results_header))
                items.forEach { item ->
                    append('\n')
                    val title =
                        item.title +
                            tags(item).joinToString("") {
                                context.getString(R.string.context_flag_suffix, it)
                            }
                    append(
                        if (item.content.isBlank())
                            context.getString(
                                R.string.context_result_line,
                                title,
                                provenance.of(item),
                            )
                        else
                            context.getString(
                                R.string.context_result_line_text,
                                title,
                                item.content,
                                provenance.of(item),
                            ),
                    )
                }
            },
            openings(items),
        )
    }

    private fun openings(items: List<ContextItem>): List<IntentOption> =
        items
            .mapNotNull { item ->
                item.link?.let {
                    AppLinks.option(context, item.title, item.source.packageName, it)
                }
            }
            .take(MAX_OPENINGS)

    /** The items [query] finds that [keep] accepts, or why no app could be asked. */
    suspend fun find(query: ContextQuery, keep: (ContextItem) -> Boolean): Found {
        if (!readiness.anyEnabled() && engine.providers.value.isEmpty()) {
            return Found.Status(
                IntentOutcome.Reply(context.getString(R.string.context_nothing_enabled)),
            )
        }
        readiness.ensureConnected(CONNECT_TIMEOUT_MILLIS)
        var result = engine.query(query)
        if (result.unanswered) {
            readiness.ensureConnected(CONNECT_TIMEOUT_MILLIS)
            result = engine.query(query)
        }
        val nobody = result.items.isEmpty() && engine.providers.value.isEmpty()
        if (result.unanswered || (nobody && readiness.anyEnabled())) {
            return Found.Status(
                IntentOutcome.Reply(context.getString(R.string.context_unreachable)),
            )
        }
        return Found.Items(result.items.filter(keep))
    }

    /** Nothing was found, but not every app said so. */
    private val ContextResult.unanswered: Boolean
        get() =
            items.isEmpty() &&
                skipped.any { it.reason == SkipReason.FAILED || it.reason == SkipReason.TIMED_OUT }

    sealed interface Found {
        class Status(val outcome: IntentOutcome) : Found

        class Items(val items: List<ContextItem>) : Found
    }

    fun nothingFound(text: String): String = context.getString(R.string.context_nothing_found, text)

    fun nothingOf(what: String): String = context.getString(R.string.context_nothing_of, what)

    fun nothingFor(request: VocabularyPhrases.Request): String =
        request.subject?.let(::nothingFound) ?: nothingOf(request.asked)

    private companion object {
        const val CONNECT_TIMEOUT_MILLIS = 300L
        const val MAX_OPENINGS = 3
    }
}
