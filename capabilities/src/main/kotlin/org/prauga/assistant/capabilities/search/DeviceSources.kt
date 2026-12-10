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
            .map { it.label to SearchRank.of(query, it.label) }
            .filter { it.second > SearchRank.NONE }
            .distinctBy { it.first }
            .sortedWith(
                compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first.length },
            )
            .map { SearchHit(it.first, it.second, group) }
            .toList()
    }
}

/** Settings pages, found by their names and by the lexicon words that open them. */
internal class SettingsSource(private val context: Context, lexicon: Lexicon) : SearchSource {
    override val scope = SearchScope.SETTINGS

    private val words: Map<SettingsPage, List<String>> =
        SettingsPage.words(lexicon).entries.groupBy({ it.value }, { it.key })

    override suspend fun search(query: String): List<SearchHit> {
        val group = context.getString(R.string.search_source_settings)
        return SettingsPage.entries
            .mapNotNull { page ->
                val label = context.getString(page.label)
                val rank =
                    maxOf(
                        SearchRank.of(query, label),
                        words[page].orEmpty().maxOfOrNull { SearchRank.of(query, it) }
                            ?: SearchRank.NONE,
                    )
                if (rank == SearchRank.NONE) null else SearchHit(label, rank, group)
            }
            .sortedByDescending { it.rank }
    }
}
