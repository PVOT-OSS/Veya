// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.memory

/** How many items of [type] an app shared with Veya and Veya keeps. */
data class StoredSummary(
    val packageName: String,
    val label: String,
    val type: String,
    val items: Int,
)
