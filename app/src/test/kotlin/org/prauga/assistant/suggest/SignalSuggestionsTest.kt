// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.suggest

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.prauga.assistant.context.Sensitivity
import org.prauga.assistant.core.IntentChoice
import org.prauga.assistant.memory.Habit
import org.prauga.assistant.memory.Moment
import org.prauga.assistant.memory.PartOfDay
import org.prauga.assistant.platform.binder.Signal
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SignalSuggestionsTest {
    private var hour = 9
    private val allowed = mutableSetOf(NOTES)
    private val seen = mutableSetOf<String>()
    private val shown = mutableListOf<IntentChoice>()
    private var habits =
        listOf(
            habit(NOTES, "add", count = 4, morning = 4),
            habit(NOTES, "list", count = 9, evening = 9),
            habit(OTHER, "add", count = 20, morning = 20),
            habit(null, null, count = 30, morning = 30),
        )
    private val suggestions =
        SignalSuggestions(
            allowed = { it in allowed },
            habits = { habits },
            now = { Moment(hour, PartOfDay.of(hour), weekend = false) },
            label = { IntentChoice(it.intentId, it.action.values.joinToString(), it.action) },
            firstTime = seen::add,
            notifier = { _, choice -> shown += choice },
            scope = TestScope(UnconfinedTestDispatcher()),
        )

    private fun habit(
        app: String?,
        action: String?,
        count: Int,
        morning: Int = 0,
        evening: Int = 0,
    ) =
        Habit(
            "app.action",
            if (app == null || action == null) emptyMap()
            else mapOf("@app" to app, "@action" to action),
            count,
            0,
            mapOf(PartOfDay.MORNING to morning, PartOfDay.EVENING to evening),
            0,
        )

    private fun signal(packageName: String = NOTES, itemId: String = "n1") =
        Signal(packageName, "Notes", "note", itemId, 0, Sensitivity.PERSONAL, "Milk", true)

    @Test
    fun suggestsWhatTheUserDoesWithThatAppAtThisTimeOncePerSignal() {
        suggestions.follow(signal())
        assertEquals(listOf("$NOTES, add"), shown.map { it.displayName })
        suggestions.follow(signal())
        assertEquals(1, shown.size)
        hour = 19
        suggestions.follow(signal(itemId = "n2"))
        assertEquals("$NOTES, list", shown.last().displayName)
    }

    @Test
    fun staysQuietAtNightWithoutTheSwitchOrWithoutAHabit() {
        hour = 23
        assertNull(suggestions.suggest(signal()))
        hour = 7
        assertNull(suggestions.suggest(signal()))
        assertTrue(seen.isEmpty())
        hour = 9
        allowed.clear()
        suggestions.follow(signal())
        assertTrue(shown.isEmpty())
        habits = emptyList()
        assertNull(suggestions.suggest(signal()))
    }

    @Test
    fun theQuietHoursAreTheNight() {
        assertTrue(SignalSuggestions.quiet(SignalSuggestions.QUIET_FROM))
        assertTrue(SignalSuggestions.quiet(0))
        assertFalse(SignalSuggestions.quiet(SignalSuggestions.QUIET_UNTIL))
        assertFalse(SignalSuggestions.quiet(SignalSuggestions.QUIET_FROM - 1))
    }

    @Test
    fun aSignalIsRememberedAcrossRestarts() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        assertTrue(SuggestedSignals(context).firstTime("a"))
        assertFalse(SuggestedSignals(context).firstTime("a"))
    }

    private companion object {
        const val NOTES = "org.notes"
        const val OTHER = "org.other"
    }
}
