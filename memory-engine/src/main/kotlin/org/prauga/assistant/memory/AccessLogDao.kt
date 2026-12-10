// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.memory

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
internal interface AccessLogDao {
    @Insert suspend fun insert(reads: List<AccessLogEntity>)

    @Query(
        """
        SELECT packageName, MAX(label) AS label, type, SUM(count) AS items, COUNT(*) AS reads,
          MAX(readAt) AS lastReadAt
        FROM access_log GROUP BY packageName, type ORDER BY lastReadAt DESC
        """,
    )
    fun summary(): Flow<List<AccessSummary>>

    @Query("DELETE FROM access_log WHERE packageName = :packageName")
    suspend fun delete(packageName: String)

    @Query("DELETE FROM access_log WHERE readAt < :before")
    suspend fun deleteOlderThan(before: Long): Int

    @Query("DELETE FROM access_log") suspend fun deleteAll()
}
