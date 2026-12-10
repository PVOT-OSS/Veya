// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.android.appfunctions

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.prauga.assistant.intent.IntentOutcome
import org.prauga.assistant.intent.Utterance
import org.prauga.assistant.understanding.Lexicon
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AppFunctionHandlerTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val lexicon = Lexicon.english()
    private val ran = mutableListOf<DeclaredFunction>()
    private var result: FunctionResult = FunctionResult.Done(null)

    private fun function(pkg: String, app: String, id: String) =
        DeclaredFunction(pkg, app, id, FunctionLabels.of(id))

    private val functions =
        object : AppFunctions {
            override fun read() =
                listOf(
                    function("org.notes", "Notes", "org.notes.NoteFunctions#createNote"),
                    function("org.notes", "Notes", "clearTrash"),
                    function("org.jot", "Jot", "createNote"),
                )

            override suspend fun run(function: DeclaredFunction): FunctionResult {
                ran += function
                return result
            }
        }

    private val handler =
        AppFunctionHandler(context, lexicon, functions, background = { it.run() }, clock = { 0L })

    private fun find(text: String) = handler.match(Utterance(text, Utterance.Fillers.of(lexicon)))

    private fun found(text: String) = checkNotNull(find(text)) { text }

    @Test
    fun runsTheFunctionOfTheAppNamed() {
        val match = found("create note in jot")
        assertEquals(AppFunctionHandler.ID, match.intentId)
        assertEquals("org.jot", match.entities[AppFunctionHandler.APP_ENTITY])
        assertEquals("createNote", match.entities[AppFunctionHandler.FUNCTION_ENTITY])
        val outcome = runBlocking { handler.execute(match) }
        assertEquals(IntentOutcome.Reply("Done in Jot: create note."), outcome)
        assertEquals("createNote", ran.single().id)
    }

    @Test
    fun aFunctionOnlyOneAppHasNeedsNoAppNamed() {
        val match = found("clear trash")
        assertEquals("org.notes", match.entities[AppFunctionHandler.APP_ENTITY])
        assertEquals("clear trash (Notes)", handler.label(match))
    }

    @Test
    fun twoAppsWithTheSameFunctionAndNoneNamedIsLeftToAsk() {
        assertNull(find("create note"))
    }

    @Test
    fun theAppsAnswerIsShown() {
        result = FunctionResult.Done("3 notes deleted")
        val outcome = runBlocking { handler.execute(found("clear trash in notes")) }
        assertEquals(IntentOutcome.Reply("Notes: 3 notes deleted"), outcome)
    }

    @Test
    fun aRefusalOrMissingDetailsSaySo() {
        result = FunctionResult.Refused
        val refused = runBlocking { handler.execute(found("clear trash")) }
        assertEquals(IntentOutcome.Failed("Notes doesn't let Veya do that."), refused)
        result = FunctionResult.NeedsMore
        val more = runBlocking { handler.execute(found("clear trash")) }
        assertEquals(
            IntentOutcome.Failed("Notes needs more details for that than Veya can give it yet."),
            more,
        )
    }

    @Test
    fun everyFunctionCanBeTaught() {
        assertEquals(3, handler.teachable().size)
    }

    @Test
    fun aFunctionGoneSinceReadingFails() {
        val outcome = runBlocking {
            handler.execute(
                found("clear trash").let {
                    it.copy(entities = it.entities + (AppFunctionHandler.FUNCTION_ENTITY to "x"))
                },
            )
        }
        assertEquals(IntentOutcome.Failed("Run an app's function"), outcome)
    }
}
