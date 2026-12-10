// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.capabilities.search

/** Where a search looks; "search my contacts for…" narrows a search to one of these. */
enum class SearchScope {
    APPS,
    SETTINGS,
    CONTACTS,
    CALENDAR,
    CONNECTED;

    /**
     * Whether a search narrowed to this place looks in [other]: "my apps" includes what they share.
     */
    fun covers(other: SearchScope): Boolean = other == this || (this == APPS && other == CONNECTED)
}

/** [excess] is how far the matched text's length is from the query's: lower wins a tied [rank]. */
data class SearchHit(val title: String, val rank: Int, val group: String, val excess: Int = 0)

/**
 * One place a search looks. Sources may do IO; each runs on its own and gives up after
 * [timeoutMillis].
 */
interface SearchSource {
    val scope: SearchScope

    val timeoutMillis: Long
        get() = DEFAULT_TIMEOUT_MILLIS

    /** What matches [query], best first within equal ranks. */
    suspend fun search(query: String): List<SearchHit>

    companion object {
        const val DEFAULT_TIMEOUT_MILLIS = 1_500L
    }
}
