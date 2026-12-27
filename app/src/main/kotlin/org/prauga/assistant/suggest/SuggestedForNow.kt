// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.suggest

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import org.prauga.assistant.R
import org.prauga.assistant.core.IntentChoice
import org.prauga.assistant.intent.IntentEngine
import org.prauga.assistant.intent.allows
import org.prauga.assistant.memory.Habit
import org.prauga.assistant.memory.HabitPrior

/**
 * The actions the user most often runs at this time of day, at most [LIMIT], each named by its
 * handler; empty while there is no history, when screens show [EXAMPLES] instead. Worked out again
 * when habits change and on every [ticks], as the part of day moves on.
 */
class SuggestedForNow(
    private val prior: HabitPrior,
    changes: Flow<Any>,
    ticks: Flow<Unit>,
    private val label: (Habit) -> IntentChoice?,
    io: CoroutineDispatcher,
) {
    val choices: Flow<List<IntentChoice>> =
        merge(changes, ticks).map { now() }.distinctUntilChanged().flowOn(io)

    fun now(): List<IntentChoice> =
        prior
            .top(CANDIDATES)
            .asSequence()
            .mapNotNull(label)
            .distinctBy { it.displayName }
            .take(LIMIT)
            .toList()

    companion object {
        const val LIMIT = 3

        fun labelBy(engine: () -> IntentEngine): (Habit) -> IntentChoice? = { habit ->
            val engine = engine()
            engine
                .label(habit.intentId, habit.action)
                ?.takeIf { engine.allows(habit.intentId, habit.action) }
                ?.let { IntentChoice(habit.intentId, it, habit.action) }
        }

        /** Room for habits whose app is gone, which have no label any more. */
        private const val CANDIDATES = LIMIT * 4

        val EXAMPLES =
            listOf(
                R.string.suggestion_battery,
                R.string.suggestion_torch,
                R.string.suggestion_wifi,
                R.string.suggestion_time,
                R.string.suggestion_open_camera,
            )

        /**
         * Every quarter hour, so a new part of day shows its own suggestions soon after it starts.
         */
        fun quarterHours(): Flow<Unit> = flow {
            while (true) {
                emit(Unit)
                delay(TimeUnit.MINUTES.toMillis(QUARTER_HOUR_MINUTES))
            }
        }

        private const val QUARTER_HOUR_MINUTES = 15L
    }
}
