// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.memory

import kotlin.math.ln
import org.prauga.assistant.core.ChoiceOrder
import org.prauga.assistant.core.IntentChoice
import org.prauga.assistant.intent.IntentEngine

/**
 * Orders choices by the user's habits for [now]. A habit scores ln(1 + runs) + [PART_WEIGHT] ×
 * ln(1 + runs in this part of day) + ln(1 + runs on this kind of day, weekday or weekend). Each
 * term grows ever slower, so an action used a hundred times at other hours doesn't bury one the
 * user runs every morning when it is morning. Choices with no habit score 0 and go after the rest,
 * and equal scores keep the order they came in.
 */
class HabitPrior(private val habits: () -> List<Habit>, private val now: () -> Moment) :
    ChoiceOrder {
    override fun order(choices: List<IntentChoice>): List<IntentChoice> {
        val known = habits()
        if (known.isEmpty()) return choices
        val byAction = known.associateBy { it.intentId to it.action }
        val moment = now()
        return choices.sortedByDescending { choice ->
            byAction[choice.intentId to actionOf(choice.entities)]?.let { score(it, moment) } ?: 0.0
        }
    }

    fun top(limit: Int): List<Habit> {
        val moment = now()
        return habits()
            .sortedWith(
                compareByDescending<Habit> { score(it, moment) }.thenByDescending { it.lastRanAt },
            )
            .take(limit)
    }

    companion object {
        const val PART_WEIGHT = 2

        fun score(habit: Habit, now: Moment): Double {
            val sameDay = if (now.weekend) habit.weekend else habit.weekday
            return ln(1.0 + habit.count) +
                PART_WEIGHT * ln(1.0 + habit.at(now.partOfDay)) +
                ln(1.0 + sameDay)
        }

        fun actionOf(entities: Map<String, String>): Map<String, String> = entities.filterKeys {
            it.startsWith(IntentEngine.ACTION_ENTITY)
        }
    }
}
