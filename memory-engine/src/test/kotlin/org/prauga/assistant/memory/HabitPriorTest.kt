// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.memory

import kotlin.math.ln
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prauga.assistant.core.IntentChoice

class HabitPriorTest {
    private var habits = emptyList<Habit>()
    private var now = Moment(8, PartOfDay.MORNING, weekend = false)
    private val prior = HabitPrior({ habits }, { now })

    private fun habit(
        intentId: String,
        count: Int,
        morning: Int = 0,
        evening: Int = 0,
        weekend: Int = 0,
        action: Map<String, String> = emptyMap(),
        lastRanAt: Long = 0,
    ) =
        Habit(
            intentId,
            action,
            count,
            lastRanAt,
            mapOf(
                PartOfDay.MORNING to morning,
                PartOfDay.EVENING to evening,
                PartOfDay.AFTERNOON to count - morning - evening,
            ),
            weekend,
        )

    private fun choice(intentId: String, entities: Map<String, String> = emptyMap()) =
        IntentChoice(intentId, intentId, entities)

    @Test
    fun withoutHabitsTheOrderStays() {
        val choices = listOf(choice("a"), choice("b"), choice("c"))
        assertEquals(choices, prior.order(choices))
    }

    @Test
    fun whatTheUserRunsAtThisTimeOfDayComesFirst() {
        habits = listOf(habit("radio", 100, evening = 100), habit("news", 10, morning = 10))
        val choices = listOf(choice("radio"), choice("other"), choice("news"))
        assertEquals(listOf("news", "radio", "other"), prior.order(choices).map { it.intentId })
        now = Moment(19, PartOfDay.EVENING, weekend = false)
        assertEquals(listOf("radio", "news", "other"), prior.order(choices).map { it.intentId })
    }

    @Test
    fun matchesOnlyTheEntitiesThatNameTheAction() {
        val notes = mapOf("@app" to "org.notes")
        habits = listOf(habit("app.action", 5, morning = 5, action = notes))
        val choices =
            listOf(
                choice("app.action", mapOf("@app" to "org.other")),
                choice("app.action", notes + ("subject" to "milk")),
            )
        assertEquals(choices.reversed(), prior.order(choices))
    }

    @Test
    fun theScoreIsExplainable() {
        val habit = habit("a", 3, morning = 1, weekend = 1)
        val score = HabitPrior.score(habit, now)
        assertEquals(
            ln(4.0) + HabitPrior.PART_WEIGHT * ln(2.0) + ln(3.0),
            score,
            1e-9,
        )
        assertTrue(score > HabitPrior.score(habit("b", 3, weekend = 3), now))
    }

    @Test
    fun theTopHabitsAreTheBestForNow() {
        habits =
            listOf(
                habit("evening", 9, evening = 9),
                habit("morning", 3, morning = 3),
                habit("tie", 3, morning = 3, lastRanAt = 1),
            )
        assertEquals(listOf("tie", "morning"), prior.top(2).map { it.intentId })
    }
}
