// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.memory

/** What Veya read of one [type] from one app over the kept period: [items] over [reads] reads. */
data class AccessSummary(
    val packageName: String,
    val label: String,
    val type: String,
    val items: Int,
    val reads: Int,
    val lastReadAt: Long,
)
