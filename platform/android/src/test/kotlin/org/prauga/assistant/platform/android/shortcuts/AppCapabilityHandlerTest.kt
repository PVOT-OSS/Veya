// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.android.shortcuts

import android.app.Application
import android.content.Context
import android.content.Intent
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
class AppCapabilityHandlerTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val lexicon = Lexicon.english()
    private val launched = mutableListOf<Intent>()

    private fun app(pkg: String, label: String, vararg capabilities: DeclaredCapability) =
        AppDeclared(pkg, label, 1, DeclaredActions(emptyList(), capabilities.toList()))

    private fun start(pkg: String) =
        DeclaredCapability(
            "actions.intent.START_EXERCISE",
            listOf(
                DeclaredIntent(
                    null,
                    pkg,
                    "$pkg.Start",
                    null,
                    parameters =
                        listOf(DeclaredParameter("exercise.name", "type", required = true)),
                ),
                DeclaredIntent(null, pkg, "$pkg.Home", null),
            ),
        )

    private val search =
        DeclaredCapability(
            "actions.intent.GET_THING",
            listOf(
                DeclaredIntent(
                    null,
                    null,
                    null,
                    null,
                    "tunes://search{?q}",
                    listOf(DeclaredParameter("thing.name", "q", required = false)),
                ),
            ),
        )

    private fun handler(vararg apps: AppDeclared) =
        AppCapabilityHandler(
            context,
            lexicon,
            source = { apps.toList() },
            launch = { launched += it },
            background = { it.run() },
        )

    private fun AppCapabilityHandler.find(text: String) =
        match(Utterance(text, Utterance.Fillers.of(lexicon)))

    @Test
    fun startsAnExerciseInTheAppWithItsName() = runBlocking {
        val veya = handler(app("org.fit", "FitRun", start("org.fit")))
        val found = requireNotNull(veya.find("start a run in fitrun"))
        assertEquals("run", found.entities["exercise.name"])
        assertEquals(IntentOutcome.Reply("Opening FitRun."), veya.execute(found))
        assertEquals("run", launched.single().getStringExtra("type"))
        assertEquals("org.fit.Start", launched.single().component?.className)
    }

    @Test
    fun withoutAnExerciseTheAppsFallbackOpens() = runBlocking {
        val veya = handler(app("org.fit", "FitRun", start("org.fit")))
        veya.execute(requireNotNull(veya.find("start a workout in fitrun")))
        assertEquals("org.fit.Home", launched.single().component?.className)
    }

    @Test
    fun asksWhichAppWhenSeveralOfferItAndNoneIsNamed() {
        val veya =
            handler(
                app("org.fit", "FitRun", start("org.fit")),
                app("org.jog", "Jogger", start("org.jog")),
            )
        assertNull(veya.find("start my run"))
        assertEquals(
            "org.jog",
            veya.find("start my run in jogger")?.entities?.get(AppCapabilityHandler.APP_ENTITY),
        )
    }

    @Test
    fun searchesInsideTheAppThroughItsLink() = runBlocking {
        val veya = handler(app("org.tunes", "Tunes", search))
        veya.execute(requireNotNull(veya.find("search tunes for blue in green")))
        assertEquals("tunes://search?q=blue%20in%20green", launched.single().dataString)
    }

    @Test
    fun theLexiconSlotOfAParameter() {
        assertEquals("exerciseName", AppCapabilityHandler.slot("exercise.name"))
        assertEquals("thingName", AppCapabilityHandler.slot("thing.name"))
        assertEquals("feature", AppCapabilityHandler.slot("feature"))
    }

    @Test
    fun understandsAnAppsOwnExampleRequests() = runBlocking {
        val order =
            DeclaredCapability(
                "custom.actions.intent.ORDER_DRINK",
                listOf(
                    DeclaredIntent(
                        null,
                        null,
                        null,
                        null,
                        "cafe://order{?d}",
                        listOf(DeclaredParameter("drink", "d", required = false)),
                    ),
                ),
                queryPatterns = listOf("Order a ${'$'}drink!", ""),
            )
        val veya = handler(app("org.cafe", "Cafe", order))
        assertEquals(0.9f, veya.find("order a latte on cafe")?.confidence)
        val alone = requireNotNull(veya.find("order a flat white"))
        assertEquals(0.75f, alone.confidence)
        veya.execute(alone)
        assertEquals("cafe://order?d=flat%20white", launched.single().dataString)
        assertNull(veya.find("order pizza"))
    }
}
