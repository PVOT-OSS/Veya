// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.context

/**
 * What to ask the connected apps for. Results come best match first; with [newestFirst] they come
 * newest first instead, and when [text] is given only items that mention one of its words count, so
 * "Sam's latest message" is the newest one from any app rather than the best-worded one.
 */
data class ContextQuery(
    val text: String? = null,
    val types: Set<String> = emptySet(),
    val since: Long? = null,
    val limit: Int = DEFAULT_LIMIT,
    val newestFirst: Boolean = false,
) {
    init {
        require(limit in 1..MAX_LIMIT) { "limit must be between 1 and $MAX_LIMIT" }
    }

    companion object {
        const val DEFAULT_LIMIT = 10
        const val MAX_LIMIT = 50
    }
}
