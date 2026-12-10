// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.memory

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * One action the user ran: its intent and the entities that name the action, never a value from the
 * request. The part of day and weekend are fixed when it ran, so travel doesn't move them.
 */
@Entity(tableName = "habit_events", indices = [Index("intentId", "action"), Index("ranAt")])
internal data class HabitEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val intentId: String,
    val action: String,
    val ranAt: Long,
    val partOfDay: String,
    val weekend: Boolean,
)

internal data class HabitRow(
    val intentId: String,
    val action: String,
    val count: Int,
    val lastRanAt: Long,
    val morning: Int,
    val afternoon: Int,
    val evening: Int,
    val night: Int,
    val weekend: Int,
)
