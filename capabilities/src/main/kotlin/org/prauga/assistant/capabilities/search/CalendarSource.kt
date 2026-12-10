// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.capabilities.search

import android.Manifest
import android.content.Context
import android.text.format.DateUtils
import java.time.Clock
import java.util.concurrent.TimeUnit
import org.prauga.assistant.capabilities.R
import org.prauga.assistant.intent.PlatformGate
import org.prauga.assistant.platform.android.handlers.CalendarEvent
import org.prauga.assistant.platform.android.handlers.CalendarEvents

/**
 * Events in the next [LOOK_AHEAD_DAYS] days, only when Veya may already read calendars. A repeating
 * event is listed once, at its next occurrence.
 */
internal class CalendarSource(
    private val context: Context,
    private val events: CalendarEvents,
    private val gate: PlatformGate,
    private val clock: Clock,
) : SearchSource {
    override val scope = SearchScope.CALENDAR

    override suspend fun search(query: String): List<SearchHit> {
        if (!gate.isGranted(Manifest.permission.READ_CALENDAR)) return emptyList()
        val from = clock.millis()
        val found =
            try {
                events.between(from, from + TimeUnit.DAYS.toMillis(LOOK_AHEAD_DAYS))
            } catch (e: SecurityException) {
                return emptyList()
            }
        val group = context.getString(R.string.search_source_calendar)
        return found
            .asSequence()
            .distinctBy { it.title }
            .mapNotNull { event ->
                val rank = SearchRank.of(query, event.title)
                if (rank == SearchRank.NONE) null
                else SearchHit(title(event), rank, group, SearchRank.excess(query, event.title))
            }
            .sortedWith(SearchResults.BEST_FIRST)
            .toList()
    }

    private fun title(event: CalendarEvent): String =
        context.getString(
            R.string.search_item_detail,
            event.title,
            DateUtils.formatDateTime(
                context,
                event.begin,
                // All-day events are stored at UTC midnight.
                if (event.allDay) DAY_FORMAT or DateUtils.FORMAT_UTC
                else DAY_FORMAT or DateUtils.FORMAT_SHOW_TIME,
            ),
        )

    private companion object {
        const val LOOK_AHEAD_DAYS = 30L
        const val DAY_FORMAT =
            DateUtils.FORMAT_SHOW_WEEKDAY or
                DateUtils.FORMAT_SHOW_DATE or
                DateUtils.FORMAT_ABBREV_ALL
    }
}
