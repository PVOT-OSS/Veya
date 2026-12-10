// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant

import org.junit.Assert.assertEquals
import org.junit.Test
import org.prauga.assistant.platform.android.appfunctions.AppFunctionHandler
import org.prauga.assistant.platform.android.appfunctions.DeclaredFunction
import org.prauga.assistant.understanding.model.ModelAction

class InstalledFunctionsTest {
    private val note = DeclaredFunction("org.notes", "My Notes", "createNote", "create note")

    @Test
    fun eachFunctionBecomesACardThatRoutesBack() {
        val cards = InstalledFunctions.cards(listOf(note))
        assertEquals(
            ModelAction(
                AppFunctionHandler.ID,
                emptySet(),
                mapOf(
                    AppFunctionHandler.APP_ENTITY to "org.notes",
                    AppFunctionHandler.FUNCTION_ENTITY to "createNote",
                ),
            ),
            cards.single().action,
        )
        assertEquals(
            "action: createNote\nsays: create note\nslots: none\n" +
                "examples: create note | create note my notes",
            cards.single().text,
        )
    }

    @Test
    fun theAppsDescriptionSaysWhatItDoes() {
        val described = note.copy(description = "Creates a note")
        val text = InstalledFunctions.cards(listOf(described)).single().text
        assertEquals("says: Creates a note", text.lines()[1])
    }

    @Test
    fun twoAppsWithTheSameFunctionHaveDifferentCardsInAStableOrder() {
        val jot = note.copy(packageName = "org.jot", appLabel = "Jot")
        val cards = InstalledFunctions.cards(listOf(note, jot))
        assertEquals(
            listOf("org.jot", "org.notes"),
            cards.map { it.action.fixed.getValue(AppFunctionHandler.APP_ENTITY) },
        )
        assertEquals(2, cards.map { it.text }.distinct().size)
    }
}
