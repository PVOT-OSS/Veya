// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.memory

/** Counts over the kept period; [action] holds only the entities that name the action. */
data class Habit(
    val intentId: String,
    val action: Map<String, String>,
    val count: Int,
    val lastRanAt: Long,
    val byPartOfDay: Map<PartOfDay, Int>,
    val weekend: Int,
) {
    val weekday: Int
        get() = count - weekend

    fun at(part: PartOfDay): Int = byPartOfDay[part] ?: 0

    /** The part of day the user runs it most, the earliest in the day on a tie. */
    val usualPartOfDay: PartOfDay
        get() = PartOfDay.entries.maxBy { at(it) }
}
