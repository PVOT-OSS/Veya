// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.capabilities.search

import android.content.Context
import org.prauga.assistant.capabilities.R
import org.prauga.assistant.context.ContextItem
import org.prauga.assistant.context.ContextQuery

/**
 * What the apps the user connected share, listed under each app's name. [find] answers only from
 * apps the user turned on, within the sensitivity they allowed.
 */
internal class ConnectedAppsSource(
    private val context: Context,
    private val find: suspend (ContextQuery) -> List<ContextItem>,
) : SearchSource {
    override val scope = SearchScope.CONNECTED

    override val timeoutMillis = TIMEOUT_MILLIS

    override suspend fun search(query: String): List<SearchHit> =
        find(ContextQuery(text = query, limit = LIMIT)).map { item ->
            val rank =
                maxOf(SearchRank.of(query, item.title), SearchRank.ofDetail(query, item.content))
            SearchHit(
                title(item),
                maxOf(rank, SearchRank.CONTAINS),
                item.source.label,
                SearchRank.excess(query, item.title),
            )
        }

    private fun title(item: ContextItem): String {
        val content = item.content.trim()
        if (content.isEmpty()) return item.title
        val excerpt =
            if (content.length <= MAX_EXCERPT) content
            else context.getString(R.string.search_excerpt, content.take(MAX_EXCERPT).trimEnd())
        return context.getString(R.string.search_item_detail, item.title, excerpt)
    }

    private companion object {
        const val LIMIT = 10
        const val MAX_EXCERPT = 60
        // Waking a connected app can take a while; local places answer first.
        const val TIMEOUT_MILLIS = 800L
    }
}
