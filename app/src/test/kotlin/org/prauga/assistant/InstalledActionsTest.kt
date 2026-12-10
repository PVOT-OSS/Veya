// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prauga.assistant.platform.android.shortcuts.AppCapabilityHandler
import org.prauga.assistant.platform.android.shortcuts.AppDeclared
import org.prauga.assistant.platform.android.shortcuts.AppShortcutHandler
import org.prauga.assistant.platform.android.shortcuts.DeclaredActions
import org.prauga.assistant.platform.android.shortcuts.DeclaredCapability
import org.prauga.assistant.platform.android.shortcuts.DeclaredIntent
import org.prauga.assistant.platform.android.shortcuts.DeclaredShortcut
import org.prauga.assistant.understanding.Lexicon
import org.prauga.assistant.understanding.model.ModelAction

class InstalledActionsTest {
    private val intent = DeclaredIntent(null, "org.fit", "org.fit.Start", null)
    private val fit =
        AppDeclared(
            "org.fit",
            "FitRun",
            1,
            DeclaredActions(
                listOf(DeclaredShortcut("log", "Log a meal", listOf(intent))),
                listOf(
                    DeclaredCapability("actions.intent.START_EXERCISE", listOf(intent)),
                    DeclaredCapability("custom.actions.intent.UNKNOWN", listOf(intent)),
                ),
            ),
        )

    @Test
    fun shortcutsAndLexiconAppActionsBecomeCardsThatRouteBack() {
        val cards = InstalledActions.cards(listOf(fit), Lexicon.english())
        assertEquals(
            listOf(
                ModelAction(
                    AppShortcutHandler.ID,
                    emptySet(),
                    mapOf(
                        AppShortcutHandler.APP_ENTITY to "org.fit",
                        AppShortcutHandler.SHORTCUT_ENTITY to "log",
                    ),
                ),
                ModelAction(
                    AppCapabilityHandler.ID,
                    setOf("exerciseName", "app"),
                    mapOf(
                        AppCapabilityHandler.APP_ENTITY to "org.fit",
                        AppCapabilityHandler.CAPABILITY_ENTITY to "actions.intent.START_EXERCISE",
                    ),
                ),
            ),
            cards.map { it.action },
        )
        assertEquals(
            "action: log\nsays: Log a meal\nslots: none\nexamples: log a meal | log a meal fitrun",
            cards[0].text,
        )
        val exercise = cards[1].text
        assertTrue(exercise, exercise.startsWith("action: actions.intent.START_EXERCISE\n"))
        assertTrue(exercise, "track my {exercisename} fitrun" in exercise)
    }

    @Test
    fun twoAppsWithTheSameActionHaveDifferentCards() {
        val jog = fit.copy(packageName = "org.jog", label = "Jogger")
        val cards = InstalledActions.cards(listOf(jog, fit), Lexicon.english())
        assertEquals(
            listOf("org.fit", "org.fit", "org.jog", "org.jog"),
            cards.map {
                it.action.fixed.values.first()
            },
        )
        assertEquals(4, cards.map { it.text }.distinct().size)
    }
}
