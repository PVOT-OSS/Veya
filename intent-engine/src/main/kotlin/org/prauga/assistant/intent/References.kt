// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.intent

/**
 * Finds what a detail of a request names in the user's own data: "the address Sam sent yesterday"
 * is the address in Sam's message from yesterday.
 */
fun interface References {
    /** What [detail] names, or null when it names nothing to look up. */
    suspend fun find(detail: String): Referred?

    companion object {
        val NONE = References { null }
    }
}

/** What a detail that names something in the user's data turned out to be. */
sealed interface Referred {
    /** What it may be, best first: Veya uses the only one, or asks [question] about several. */
    data class Values(val values: List<Found>, val question: String) : Referred

    /** Nothing fits; [text] says what was looked for. */
    data class Missing(val text: String) : Referred
}

/** A value found for a detail, and [label], the value with where it came from. */
data class Found(val value: String, val label: String)
