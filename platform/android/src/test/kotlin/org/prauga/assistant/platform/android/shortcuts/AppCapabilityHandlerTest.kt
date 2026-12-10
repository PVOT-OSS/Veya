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
import org.prauga.assistant.intent.IntentDescriptor
import org.prauga.assistant.intent.IntentEngine
import org.prauga.assistant.intent.IntentHandler
import org.prauga.assistant.intent.IntentMatch
import org.prauga.assistant.intent.IntentOutcome
import org.prauga.assistant.intent.PlatformGate
import org.prauga.assistant.intent.Resolution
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

    private fun handler(vararg apps: AppDeclared, numbers: ContactNumbers = ContactNumbers.NONE) =
        AppCapabilityHandler(
            context,
            lexicon,
            source = { apps.toList() },
            launch = { launched += it },
            background = { it.run() },
            numbers = numbers,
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
    fun opensAFeatureTheAppListsByItsId() = runBlocking {
        val feature =
            DeclaredCapability(
                "actions.intent.OPEN_APP_FEATURE",
                listOf(
                    DeclaredIntent(
                        null,
                        null,
                        null,
                        null,
                        "bank://open{?f}",
                        listOf(DeclaredParameter("feature", "f", required = true)),
                    ),
                ),
            )
        val bank =
            AppDeclared(
                "org.bank",
                "Bankly",
                1,
                DeclaredActions(
                    emptyList(),
                    listOf(feature),
                    listOf(
                        InventoryItem(
                            feature.name,
                            "feature",
                            "BALANCE",
                            listOf("Balance", "Funds"),
                        ),
                    ),
                ),
            )
        val veya = handler(bank)
        veya.execute(requireNotNull(veya.find("show my funds in bankly")))
        assertEquals("bank://open?f=BALANCE", launched.single().dataString)
        assertNull(veya.find("open transfers in bankly"))
    }

    @Test
    fun anInventoryValueBecomesItsIdAndPicksTheAppThatListsIt() = runBlocking {
        fun stocked(pkg: String, label: String, vararg items: InventoryItem) =
            AppDeclared(
                pkg,
                label,
                1,
                DeclaredActions(emptyList(), listOf(start(pkg)), items.toList()),
            )
        val veya =
            handler(
                stocked(
                    "org.fit",
                    "FitRun",
                    InventoryItem(
                        "actions.intent.START_EXERCISE",
                        "exercise.name",
                        "CARDIO_RUN",
                        listOf("Run", "Jog"),
                    ),
                ),
                stocked("org.swim", "Swimmer"),
            )
        val found = requireNotNull(veya.find("start my jog"))
        assertEquals("org.fit", found.entities[AppCapabilityHandler.APP_ENTITY])
        veya.execute(found)
        assertEquals("CARDIO_RUN", launched.single().getStringExtra("type"))
        assertNull(veya.find("start my swim"))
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

    @Test
    fun messagesAndCallsSomeoneInTheAppNamed() = runBlocking {
        fun capability(name: String, vararg parameters: Pair<String, String>) =
            DeclaredCapability(
                name,
                listOf(
                    DeclaredIntent(
                        null,
                        "org.chat",
                        "org.chat.Compose",
                        null,
                        parameters =
                            parameters.map { (p, k) -> DeclaredParameter(p, k, required = false) },
                    ),
                ),
            )
        val chat =
            app(
                "org.chat",
                "Chatty",
                capability(
                    "actions.intent.CREATE_MESSAGE",
                    "message.recipient.name" to "to",
                    "message.text" to "body",
                ),
                capability("actions.intent.CREATE_CALL", "call.participant.name" to "who"),
            )
        val veya = handler(chat)
        veya.execute(requireNotNull(veya.find("text sam on chatty saying see you at 6")))
        assertEquals("sam", launched.last().getStringExtra("to"))
        assertEquals("see you at 6", launched.last().getStringExtra("body"))
        veya.execute(requireNotNull(veya.find("video call mom on chatty")))
        assertEquals("mom", launched.last().getStringExtra("who"))
        assertNull(veya.find("text sam saying hi"))
        assertNull(veya.find("call mom"))

        val texting =
            object : IntentHandler {
                override val descriptor = IntentDescriptor("command.text.contact", "Text")

                override fun match(utterance: Utterance) =
                    if (utterance.normalized.startsWith("text ")) IntentMatch(descriptor.id, 0.9f)
                    else null

                override suspend fun execute(match: IntentMatch) = IntentOutcome.Reply("")
            }
        val gate =
            object : PlatformGate {
                override val sdkInt = 35

                override fun isGranted(permission: String) = true
            }
        val engine = IntentEngine(listOf(veya, texting), gate, Utterance.Fillers.of(lexicon))
        val chosen = engine.resolve("text sam on chatty saying hi") as Resolution.Matched
        assertEquals(AppCapabilityHandler.ID, chosen.candidate.match.intentId)
        val plain = engine.resolve("text sam saying hi") as Resolution.Matched
        assertEquals("command.text.contact", plain.candidate.match.intentId)
    }

    @Test
    fun fillsTheNumberFromContactsAndAsksWhenSeveralFit() = runBlocking {
        val call =
            DeclaredCapability(
                "actions.intent.CREATE_CALL",
                listOf(
                    DeclaredIntent(
                        null,
                        "org.chat",
                        "org.chat.Call",
                        null,
                        parameters =
                            listOf(
                                DeclaredParameter("call.participant.name", "who", false),
                                DeclaredParameter("call.participant.telephone", "tel", true),
                            ),
                    ),
                ),
            )
        val book = mapOf("mom" to listOf("+15550200"), "jo" to listOf("+15550601", "+15550602"))
        val veya =
            handler(
                app("org.chat", "Chatty", call),
                numbers = { book[it.lowercase()].orEmpty() },
            )
        val gate =
            object : PlatformGate {
                override val sdkInt = 35

                override fun isGranted(permission: String) = true
            }
        val engine = IntentEngine(listOf(veya), gate, Utterance.Fillers.of(lexicon))

        val mom = engine.resolve("call mom on chatty") as Resolution.Matched
        veya.execute(mom.candidate.match)
        assertEquals("+15550200", launched.last().getStringExtra("tel"))
        assertEquals("mom", launched.last().getStringExtra("who"))

        val jo = engine.resolve("call jo on chatty") as Resolution.MissingParameter
        assertEquals("call.participant.telephone", jo.parameter.name)
        assertEquals("Which number for jo: +15550601, +15550602?", jo.parameter.question)
        val answered =
            engine.resolve(
                AppCapabilityHandler.ID,
                jo.candidate.match.entities + ("call.participant.telephone" to "+15550602"),
            ) as Resolution.Matched
        veya.execute(answered.candidate.match)
        assertEquals("+15550602", launched.last().getStringExtra("tel"))
    }

    @Test
    fun runsWhatTheModelPickedByItsSlotNamesAndNamesEachAppsAction() = runBlocking {
        val veya =
            handler(
                app("org.fit", "FitRun", start("org.fit")),
                app("org.jog", "Jogger", start("org.jog")),
            )
        val picked =
            IntentMatch(
                AppCapabilityHandler.ID,
                0.8f,
                mapOf(
                    AppCapabilityHandler.APP_ENTITY to "org.jog",
                    AppCapabilityHandler.CAPABILITY_ENTITY to "actions.intent.START_EXERCISE",
                    "exerciseName" to "swim",
                ),
            )
        veya.execute(picked)
        assertEquals("swim", launched.single().getStringExtra("type"))
        assertEquals("org.jog.Start", launched.single().component?.className)
        assertEquals("Start a workout (Jogger)", veya.label(picked))
        assertEquals(
            setOf("org.fit", "org.jog"),
            veya.teachable().map { it.entities[AppCapabilityHandler.APP_ENTITY] }.toSet(),
        )
    }
}
