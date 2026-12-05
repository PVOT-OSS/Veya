// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.context

/** That Veya used [count] items of [type] from an app: never what they said. */
data class ContextRead(
    val packageName: String,
    val label: String,
    val type: String,
    val count: Int,
)

/**
 * Where the engine notes what it read from each app; called on the query path, so it must not
 * block.
 */
fun interface ContextAccessLog {
    fun record(reads: List<ContextRead>)
}
