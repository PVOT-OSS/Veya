// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.capabilities.search

import android.Manifest
import android.content.Context
import org.prauga.assistant.capabilities.R
import org.prauga.assistant.capabilities.commands.ContactDirectory
import org.prauga.assistant.intent.PlatformGate

/** Contact names, only when Veya may already read contacts: a search never asks for it. */
internal class ContactsSource(
    private val context: Context,
    private val directory: ContactDirectory,
    private val gate: PlatformGate,
) : SearchSource {
    override val scope = SearchScope.CONTACTS

    override suspend fun search(query: String): List<SearchHit> {
        if (!gate.isGranted(Manifest.permission.READ_CONTACTS)) return emptyList()
        val first = query.substringBefore(' ')
        if (first.isEmpty()) return emptyList()
        val phones =
            try {
                directory.phones(first)
            } catch (e: SecurityException) {
                return emptyList()
            }
        val group = context.getString(R.string.search_source_contacts)
        return phones
            .asSequence()
            .map { it.name }
            .distinct()
            .map { SearchHit(it, SearchRank.of(query, it), group, SearchRank.excess(query, it)) }
            .filter { it.rank > SearchRank.NONE }
            .sortedWith(SearchResults.BEST_FIRST.thenBy { it.title })
            .toList()
    }
}
