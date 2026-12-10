// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.memory

import android.content.Context
import android.icu.util.TimeZone
import androidx.test.core.app.ApplicationProvider
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RoomHabitsTest {
    private var now = TimeUnit.DAYS.toMillis(200)
    private var moment = Moment(9, PartOfDay.MORNING, weekend = false)
    private val memory =
        MemoryEngine.inMemory(ApplicationProvider.getApplicationContext<Context>()) { now }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val habits = memory.habits(scope) { moment }

    @After
    fun close() {
        scope.cancel()
        memory.close()
    }

    @Test
    fun countsEachActionByPartOfDayAndWeekendKeepingOnlyActionEntities() = runTest {
        habits.record(
            "app.action",
            mapOf("@app" to "org.notes", "@action" to "add", "subject" to "milk"),
        )
        habits.habits.first { it.sumOf(Habit::count) == 1 }
        now += 1_000
        moment = Moment(20, PartOfDay.EVENING, weekend = true)
        habits.record(
            "app.action",
            mapOf("@action" to "add", "@app" to "org.notes", "subject" to "eggs"),
        )
        habits.record("torch.on", emptyMap())
        val all = habits.habits.first { it.sumOf(Habit::count) == 3 }
        val notes = all.first()
        assertEquals("app.action", notes.intentId)
        assertEquals(mapOf("@app" to "org.notes", "@action" to "add"), notes.action)
        assertEquals(2, notes.count)
        assertEquals(now, notes.lastRanAt)
        assertEquals(1, notes.at(PartOfDay.MORNING))
        assertEquals(1, notes.at(PartOfDay.EVENING))
        assertEquals(0, notes.at(PartOfDay.NIGHT))
        assertEquals(1, notes.weekend)
        assertEquals(1, notes.weekday)
        assertEquals(listOf("torch.on"), all.drop(1).map { it.intentId })
    }

    @Test
    fun keepsNinetyDaysAndForgetsEverything() = runTest {
        habits.record("torch.on", emptyMap())
        habits.habits.first { it.isNotEmpty() }
        now += TimeUnit.DAYS.toMillis(RoomHabits.KEEP_DAYS) + 1
        habits.record("battery", emptyMap())
        habits.habits.first { it.size == 2 }
        assertEquals(1, habits.prune())
        assertEquals(listOf("battery"), habits.habits.first().map { it.intentId })
        habits.clear()
        assertEquals(emptyList<Habit>(), habits.current.first { it.isEmpty() })
    }

    @Test
    fun splitsTheDayIntoParts() {
        assertEquals(PartOfDay.NIGHT, PartOfDay.of(4))
        assertEquals(PartOfDay.MORNING, PartOfDay.of(5))
        assertEquals(PartOfDay.MORNING, PartOfDay.of(11))
        assertEquals(PartOfDay.AFTERNOON, PartOfDay.of(12))
        assertEquals(PartOfDay.EVENING, PartOfDay.of(17))
        assertEquals(PartOfDay.NIGHT, PartOfDay.of(22))
        assertEquals(PartOfDay.NIGHT, PartOfDay.of(0))
    }

    @Test
    fun readsTheLocalHourAndWeekend() {
        val utc = TimeZone.getTimeZone("UTC")
        // 2026-12-12 was a Saturday; 2026-12-14 a Monday.
        val saturdayEvening = 1_797_098_400_000L
        val saturday = Moment.at(saturdayEvening, utc, Locale.US)
        assertEquals(18, saturday.hour)
        assertEquals(PartOfDay.EVENING, saturday.partOfDay)
        assertTrue(saturday.weekend)
        assertFalse(Moment.at(saturdayEvening + TimeUnit.DAYS.toMillis(2), utc, Locale.US).weekend)
    }
}
