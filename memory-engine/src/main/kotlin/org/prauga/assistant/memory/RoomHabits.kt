// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.memory

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.prauga.assistant.core.ActionLog
import org.prauga.assistant.intent.IntentEngine

/**
 * The user's habits: which actions they ran, how often and when, kept [KEEP_DAYS] days. Only the
 * intent and the entities that name the action are kept, never what the request said. [ran] returns
 * at once; the write happens on [scope].
 */
class RoomHabits
internal constructor(
    private val dao: HabitDao,
    private val scope: CoroutineScope,
    private val clock: () -> Long,
    private val moment: (Long) -> Moment,
) : ActionLog {
    val habits: Flow<List<Habit>> = dao.summary().map { rows -> rows.map { it.toHabit() } }

    /** The latest [habits], for ranking without waiting for the disk. */
    val current: StateFlow<List<Habit>> = habits.stateIn(scope, SharingStarted.Eagerly, emptyList())

    override fun ran(intentId: String, action: Map<String, String>) {
        val at = clock()
        val now = moment(at)
        val named = action.filterKeys { it.startsWith(IntentEngine.ACTION_ENTITY) }
        val event =
            HabitEventEntity(
                intentId = intentId,
                action = MetadataCodec.encode(named.toSortedMap()),
                ranAt = at,
                partOfDay = now.partOfDay.name,
                weekend = now.weekend,
            )
        scope.launch { dao.insert(event) }
    }

    suspend fun prune(): Int = dao.deleteOlderThan(clock() - TimeUnit.DAYS.toMillis(KEEP_DAYS))

    suspend fun clear() {
        dao.deleteAll()
    }

    private fun HabitRow.toHabit(): Habit =
        Habit(
            intentId = intentId,
            action = MetadataCodec.decode(action),
            count = count,
            lastRanAt = lastRanAt,
            byPartOfDay =
                mapOf(
                    PartOfDay.MORNING to morning,
                    PartOfDay.AFTERNOON to afternoon,
                    PartOfDay.EVENING to evening,
                    PartOfDay.NIGHT to night,
                ),
            weekend = weekend,
        )

    companion object {
        const val KEEP_DAYS = 90L
    }
}
