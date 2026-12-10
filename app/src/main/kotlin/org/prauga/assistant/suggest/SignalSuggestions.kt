// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.suggest

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.prauga.assistant.core.IntentChoice
import org.prauga.assistant.memory.Habit
import org.prauga.assistant.memory.HabitPrior
import org.prauga.assistant.memory.Moment
import org.prauga.assistant.platform.binder.AppActionHandler
import org.prauga.assistant.platform.binder.Signal
import org.prauga.assistant.platform.binder.SignalFollower

fun interface SuggestionNotifier {
    fun suggest(signal: Signal, choice: IntentChoice)
}

/**
 * When an app the user allowed sends a signal, quietly suggests the action the user most often runs
 * with that app at this time of day. Only actions the user already ran are suggested, never one
 * Veya guessed; each signal is suggested at most once ([firstTime] remembers), and never between
 * [QUIET_FROM] and [QUIET_UNTIL].
 */
class SignalSuggestions(
    private val allowed: (packageName: String) -> Boolean,
    private val habits: () -> List<Habit>,
    private val now: () -> Moment,
    private val label: (Habit) -> IntentChoice?,
    private val firstTime: (key: String) -> Boolean,
    private val notifier: SuggestionNotifier,
    private val scope: CoroutineScope,
) : SignalFollower {
    override fun follow(signal: Signal) {
        if (!allowed(signal.packageName)) return
        scope.launch { suggest(signal) }
    }

    /** The action suggested for [signal], or null when there was none to suggest. */
    fun suggest(signal: Signal): IntentChoice? {
        val moment = now()
        if (quiet(moment.hour)) return null
        val choice =
            habits()
                .filter { it.action[AppActionHandler.APP] == signal.packageName }
                .sortedByDescending { HabitPrior.score(it, moment) }
                .firstNotNullOfOrNull(label) ?: return null
        if (!firstTime(keyOf(signal))) return null
        notifier.suggest(signal, choice)
        return choice
    }

    companion object {
        /**
         * Night starts at 22:00, as it does for habits, and lasts until 08:00, an hour past the
         * usual alarm, so a suggestion never wakes the user or greets them before they are up. A
         * signal that comes at night is kept but never suggested later: by morning it is old news.
         */
        const val QUIET_FROM = 22
        const val QUIET_UNTIL = 8

        fun quiet(hour: Int): Boolean = hour >= QUIET_FROM || hour < QUIET_UNTIL

        fun keyOf(signal: Signal): String =
            signal.packageName + '/' + signal.type + '/' + signal.itemId
    }
}
