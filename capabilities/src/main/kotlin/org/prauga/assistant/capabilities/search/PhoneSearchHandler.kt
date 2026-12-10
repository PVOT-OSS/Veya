// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.capabilities.search

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import org.prauga.assistant.capabilities.R
import org.prauga.assistant.intent.IntentDescriptor
import org.prauga.assistant.intent.IntentHandler
import org.prauga.assistant.intent.IntentMatch
import org.prauga.assistant.intent.IntentOutcome
import org.prauga.assistant.intent.IntentParameter
import org.prauga.assistant.intent.PatternMatcher
import org.prauga.assistant.intent.Utterance
import org.prauga.assistant.platform.android.handlers.SettingsPage
import org.prauga.assistant.understanding.Lexicon

/**
 * "Search for milk": looks everywhere Veya can see on the phone at once and lists the best matches
 * per place. Nothing leaves the phone.
 */
class PhoneSearchHandler(
    private val context: Context,
    lexicon: Lexicon,
    private val sources: List<SearchSource>,
    io: CoroutineDispatcher,
) : IntentHandler {
    /** Runs the sources outside the request, so one that blocks can be left behind. */
    private val background = CoroutineScope(SupervisorJob() + io)

    override val descriptor =
        IntentDescriptor(
            ID,
            context.getString(R.string.intent_search_phone),
            parameters =
                listOf(
                    IntentParameter(
                        QUERY,
                        required = true,
                        context.getString(R.string.search_question),
                    ),
                ),
        )

    private val scopes: Map<String, SearchScope> =
        SearchScope.entries
            .filter { lexicon.has(SCOPE_WORDS + it.name.lowercase()) }
            .flatMap { scope ->
                lexicon.words(SCOPE_WORDS + scope.name.lowercase()).map { it to scope }
            }
            .toMap()

    private val matcher =
        PatternMatcher.from(
            ID,
            lexicon.phrases(
                ID,
                mapOf(SCOPES to scopes.keys, PAGES to SettingsPage.words(lexicon).keys),
            ),
        )

    override fun match(utterance: Utterance): IntentMatch? = matcher.match(utterance)

    override fun closeness(utterance: Utterance): Float = matcher.closeness(utterance)

    /** Shared text short enough to be something to look for: a name, a word, a phrase. */
    override fun share(text: String): IntentMatch? {
        if (text.length > MAX_SHARED_QUERY || text.any { it == '\n' }) return null
        return IntentMatch(ID, SHARED, mapOf(QUERY to text))
    }

    override suspend fun execute(match: IntentMatch): IntentOutcome {
        val query = match.entities[QUERY].orEmpty()
        val named = match.entities[APP]
        val scope = named?.let(scopes::get)
        // A name that isn't a place on the phone can only be a connected app.
        val chosen =
            when {
                scope != null -> sources.filter { scope.covers(it.scope) }
                named != null -> sources.filter { it.scope == SearchScope.CONNECTED }
                else -> sources
            }
        val found = coroutineScope {
            chosen.map { source -> async { look(source, query) } }.awaitAll()
        }
        val hits =
            found.flatten().let { all ->
                if (named == null || scope != null) all
                else all.filter { it.group.contains(named, ignoreCase = true) }
            }
        if (hits.isEmpty()) {
            return IntentOutcome.Reply(
                if (named == null) context.getString(R.string.search_nothing, query)
                else context.getString(R.string.search_nothing_in, query, named),
            )
        }
        return IntentOutcome.Reply(reply(query, hits))
    }

    /**
     * What [source] found within its timeout. Content providers and binder calls block and ignore
     * cancellation, so the reply stops waiting rather than waiting for them to notice; a source
     * that fails gives nothing instead of failing the whole search.
     */
    private suspend fun look(source: SearchSource, query: String): List<SearchHit> {
        val pending = background.async { source.search(query) }
        return try {
            withTimeoutOrNull(source.timeoutMillis) { pending.await() }
                ?: emptyList<SearchHit>().also { pending.cancel() }
        } catch (e: CancellationException) {
            pending.cancel()
            throw e
        } catch (e: RuntimeException) {
            emptyList()
        }
    }

    private fun reply(query: String, hits: List<SearchHit>): String = buildString {
        append(
            context.resources.getQuantityString(
                R.plurals.search_found,
                hits.size,
                hits.size,
                query,
            ),
        )
        for (group in SearchResults.group(hits, PER_GROUP, TOTAL)) {
            append('\n')
            val titles = group.shown.joinToString(", ") { it.title }
            val listed =
                if (group.more == 0) titles
                else
                    context.resources.getQuantityString(
                        R.plurals.search_more,
                        group.more,
                        titles,
                        group.more,
                    )
            append(context.getString(R.string.search_group, group.name, listed))
        }
    }

    companion object {
        const val ID = "search.phone"
        private const val QUERY = "query"
        private const val APP = "app"
        private const val SCOPES = "scopes"
        private const val PAGES = "pages"
        private const val SCOPE_WORDS = "search.source."
        private const val PER_GROUP = 3
        private const val TOTAL = 8
        private const val SHARED = 0.6f
        private const val MAX_SHARED_QUERY = 60
    }
}
