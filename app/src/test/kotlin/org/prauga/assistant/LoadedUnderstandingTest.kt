// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.prauga.assistant.context.ContextGrant
import org.prauga.assistant.context.Sensitivity
import org.prauga.assistant.intent.Utterance
import org.prauga.assistant.intent.Verdict
import org.prauga.assistant.platform.binder.AppAction
import org.prauga.assistant.platform.binder.AppActionHandler
import org.prauga.assistant.platform.binder.AppActions
import org.prauga.assistant.understanding.CardSlot
import org.prauga.assistant.understanding.model.ModelAction

class LoadedUnderstandingTest {
    private val note =
        AppAction(
            "add",
            "Add a note",
            "Adds a note",
            listOf(CardSlot("text", "text")),
            listOf("note milk"),
        )
    private val notes = AppActions("org.notes", "Notes", listOf(note))
    private val music = AppActions("org.music", "Music", listOf(note.copy(id = "play")))

    @Test
    fun abstainsWithoutAModel() = runTest {
        val none = LoadedUnderstanding(backgroundScope, { null }, flowOf(emptyList()))
        val broken =
            LoadedUnderstanding(
                backgroundScope,
                { throw IllegalArgumentException("bad") },
                flowOf(emptyList()),
            )
        testScheduler.advanceUntilIdle()
        assertEquals(Verdict.Abstain, none.understand(Utterance("pls timer 10 min")))
        assertEquals(Verdict.Abstain, broken.understand(Utterance("pls timer 10 min")))
    }

    @Test
    fun cardsCoverOnlyTheAppsTheUserTurnedOn() = runTest {
        val apps = MutableStateFlow(mapOf(notes.packageName to notes, music.packageName to music))
        val on = ContextGrant(enabled = true, maxSensitivity = Sensitivity.PUBLIC)
        val grants = MutableStateFlow(mapOf(notes.packageName to on))
        val cards = LoadedUnderstanding.cards(apps, grants).first()
        assertEquals(
            listOf(
                ModelAction(
                    AppActionHandler.ID,
                    setOf("text"),
                    mapOf(AppActionHandler.APP to "org.notes", AppActionHandler.ACTION to "add"),
                )
            ),
            cards.map { it.action },
        )
        assertEquals(note.card.text, cards.single().text)
        grants.value = emptyMap()
        assertEquals(0, LoadedUnderstanding.cards(apps, grants).first().size)
    }
}
