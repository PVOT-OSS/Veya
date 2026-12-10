// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.capabilities.search

import android.content.Context
import org.prauga.assistant.capabilities.R
import org.prauga.assistant.platform.android.handlers.LaunchableApp
import org.prauga.assistant.platform.android.handlers.SettingsPage
import org.prauga.assistant.understanding.Lexicon

internal class AppsSource(
    private val context: Context,
    private val apps: () -> List<LaunchableApp>,
) : SearchSource {
    override val scope = SearchScope.APPS

    override suspend fun search(query: String): List<SearchHit> {
        val group = context.getString(R.string.search_source_apps)
        return apps()
            .asSequence()
            .map { it.label }
            .distinct()
            .mapNotNull { label ->
                val rank = SearchRank.of(query, label)
                if (rank == SearchRank.NONE) null
                else SearchHit(label, rank, group, SearchRank.excess(query, label))
            }
            .sortedWith(SearchResults.BEST_FIRST)
            .toList()
    }
}

/**
 * Settings pages, found by their names and by the lexicon words that open them; a page whose name
 * matches comes before one found by its words.
 */
internal class SettingsSource(private val context: Context, lexicon: Lexicon) : SearchSource {
    override val scope = SearchScope.SETTINGS

    private val words: Map<SettingsPage, List<String>> =
        SettingsPage.words(lexicon).entries.groupBy({ it.value }, { it.key })

    override suspend fun search(query: String): List<SearchHit> {
        val group = context.getString(R.string.search_source_settings)
        return SettingsPage.entries
            .mapNotNull { page ->
                val label = context.getString(page.label)
                var rank = SearchRank.of(query, label)
                var matched = label
                if (rank == SearchRank.NONE) {
                    for (word in words[page].orEmpty()) {
                        val found = SearchRank.ofDetail(query, word)
                        if (found > rank) {
                            rank = found
                            matched = word
                        }
                    }
                }
                if (rank == SearchRank.NONE) null
                else SearchHit(label, rank, group, SearchRank.excess(query, matched))
            }
            .sortedWith(SearchResults.BEST_FIRST)
    }
}
