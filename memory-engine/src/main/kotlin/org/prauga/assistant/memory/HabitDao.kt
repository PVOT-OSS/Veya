// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.memory

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
internal interface HabitDao {
    @Insert suspend fun insert(event: HabitEventEntity)

    @Query(
        """
        SELECT intentId, action, COUNT(*) AS count, MAX(ranAt) AS lastRanAt,
          SUM(partOfDay = 'MORNING') AS morning, SUM(partOfDay = 'AFTERNOON') AS afternoon,
          SUM(partOfDay = 'EVENING') AS evening, SUM(partOfDay = 'NIGHT') AS night,
          SUM(weekend) AS weekend
        FROM habit_events GROUP BY intentId, action ORDER BY count DESC, lastRanAt DESC
        """,
    )
    fun summary(): Flow<List<HabitRow>>

    @Query("DELETE FROM habit_events WHERE ranAt < :before")
    suspend fun deleteOlderThan(before: Long): Int

    @Query("DELETE FROM habit_events") suspend fun deleteAll()
}
