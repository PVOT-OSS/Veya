// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.binder

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.prauga.assistant.context.ContextGrant
import org.prauga.assistant.context.Sensitivity
import org.prauga.assistant.intent.IntentDescriptor
import org.prauga.assistant.intent.IntentEngine
import org.prauga.assistant.intent.IntentHandler
import org.prauga.assistant.intent.IntentMatch
import org.prauga.assistant.intent.IntentOption
import org.prauga.assistant.intent.IntentOutcome
import org.prauga.assistant.intent.PatternMatcher
import org.prauga.assistant.intent.PlatformGate
import org.prauga.assistant.intent.Resolution
import org.prauga.assistant.intent.Utterance
import org.prauga.assistant.intent.allows
import org.prauga.assistant.understanding.CardSlot
import org.prauga.assistant.understanding.Lexicon
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppActionHandlerTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val lexicon = Lexicon.english()
    private val grants = IntegrationGrants(context)
    private val store = ActionStore(context)
    private var run: ActionRun = ActionRun.Done("Added Oat Milk.")
    private var asked: Triple<String, String, Map<String, String>>? = null
    private var call: ActionCall? = null
    private val performer = ActionPerformer { sent, _ ->
        call = sent
        asked = Triple(sent.packageName, sent.actionId, sent.texts)
        run
    }
    private val handler = AppActionHandler(context, lexicon, store, grants, performer)

    /** Stands in for a built-in phrase, at the lowest confidence Veya's own phrases use. */
    private val builtIn =
        object : IntentHandler {
            override val descriptor = IntentDescriptor("app.open", "Open an app")
            private val matcher =
                PatternMatcher("app.open", listOf(PatternMatcher.rule("open .+", 0.8f)))

            override fun match(utterance: Utterance): IntentMatch? = matcher.match(utterance)

            override suspend fun execute(match: IntentMatch) = IntentOutcome.Reply("")
        }

    private val engine =
        IntentEngine(
            listOf(builtIn, handler),
            object : PlatformGate {
                override val sdkInt = 35

                override fun isGranted(permission: String) = true
            },
            Utterance.Fillers.of(lexicon),
        )

    private fun declare() {
        store.put(
            AppActions(
                SHOPPING,
                "Shopping",
                listOf(
                    AppAction(
                        "list.add",
                        "Add to shopping list",
                        "Adds an item",
                        listOf(CardSlot("item", "text")),
                        listOf("add {item} to my shopping list", "buy {item}", "i need {item}"),
                    ),
                    AppAction(
                        "list.open",
                        "Open the shopping list",
                        "Shows the list",
                        emptyList(),
                        listOf(
                            "open my shopping list",
                            "show my shopping list",
                            "what's on my list",
                        ),
                    ),
                ),
            ),
        )
    }

    private fun enable() = grants.set(SHOPPING, ContextGrant(true, Sensitivity.PUBLIC))

    private fun resolve(text: String) = engine.resolve(text)

    private fun execute(resolution: Resolution): IntentOutcome = runBlocking {
        val candidate = (resolution as Resolution.Matched).candidate
        candidate.handler.execute(candidate.match)
    }

    @Test
    fun anEmptySlotIsAskedForInsteadOfFailingInTheApp() {
        declare()
        enable()
        val resolution =
            engine.resolve(
                AppActionHandler.ID,
                mapOf(AppActionHandler.APP to SHOPPING, AppActionHandler.ACTION to "list.add"),
            ) as Resolution.MissingParameter
        assertEquals("item", resolution.parameter.name)
        assertEquals("Add to shopping list: which item?", resolution.parameter.question)
        assertEquals(null, asked)
    }

    @Test
    fun aChoiceNamesTheAppsActionAndTheApp() {
        declare()
        val match =
            IntentMatch(
                AppActionHandler.ID,
                1f,
                mapOf(AppActionHandler.APP to SHOPPING, AppActionHandler.ACTION to "list.add"),
            )
        assertEquals("Add to shopping list (Shopping)", handler.label(match))
        val unknown = match.copy(entities = mapOf(AppActionHandler.APP to "org.gone"))
        assertEquals(handler.descriptor.displayName, handler.label(unknown))
    }

    @Test
    fun everyActionOfAnAppTurnedOnCanBeTaught() {
        declare()
        assertEquals(emptyList<IntentMatch>(), handler.teachable())
        enable()
        assertEquals(
            listOf("Add to shopping list (Shopping)", "Open the shopping list (Shopping)"),
            handler.teachable().map(handler::label),
        )
    }

    @Test
    fun aRequestWordedLikeAnExampleRunsTheAction() {
        declare()
        enable()
        val resolution = resolve("Please add Oat Milk to my shopping list")
        assertEquals(
            AppActionHandler.ID,
            (resolution as Resolution.Matched).candidate.match.intentId,
        )
        assertEquals(IntentOutcome.Reply("Shopping: Added Oat Milk."), execute(resolution))
        assertEquals(Triple(SHOPPING, "list.add", mapOf("item" to "Oat Milk")), asked)
    }

    @Test
    fun theWordiestExampleWinsOverAGeneralOne() {
        store.put(
            AppActions(
                SHOPPING,
                "Shopping",
                listOf(
                    AppAction(
                        "list.add",
                        "Add to shopping list",
                        "",
                        listOf(CardSlot("item", "text")),
                        listOf("buy {item}", "get {item}", "i need {item}"),
                    ),
                    AppAction(
                        "gift.buy",
                        "Buy a gift",
                        "",
                        listOf(CardSlot("item", "text"), CardSlot("who", "person")),
                        listOf("buy {item} for {who}", "gift {item} to {who}", "send {who} {item}"),
                    ),
                ),
            ),
        )
        enable()
        execute(resolve("buy flowers for Sam"))
        assertEquals(
            Triple(SHOPPING, "gift.buy", mapOf("item" to "flowers", "who" to "Sam")),
            asked,
        )
    }

    @Test
    fun onlyAppsTheUserTurnedOnAreMatched() {
        declare()
        assertEquals(Resolution.NoMatch, resolve("buy milk"))
    }

    @Test
    fun turningAnAppOffAndOnAgainFollowsTheGrant() {
        declare()
        enable()
        assertTrue(resolve("buy milk") is Resolution.Matched)
        grants.set(SHOPPING, ContextGrant(false, Sensitivity.PUBLIC))
        assertEquals(Resolution.NoMatch, resolve("buy milk"))
        enable()
        execute(resolve("buy milk"))
        assertEquals(Triple(SHOPPING, "list.add", mapOf("item" to "milk")), asked)
    }

    @Test
    fun anAppWhoseActionsAreOffIsNotMatchedWhileItsDataStaysOn() {
        declare()
        grants.set(SHOPPING, ContextGrant(true, Sensitivity.PUBLIC, actions = false))
        assertEquals(Resolution.NoMatch, resolve("buy milk"))
        assertTrue(grants.isEnabled(SHOPPING))
        val add = mapOf(AppActionHandler.APP to SHOPPING, AppActionHandler.ACTION to "list.add")
        assertEquals(false, engine.allows(AppActionHandler.ID, add))
        enable()
        assertTrue(resolve("buy milk") is Resolution.Matched)
    }

    @Test
    fun veyasOwnPhrasesWin() {
        declare()
        enable()
        val resolution = resolve("open my shopping list")
        assertEquals("app.open", (resolution as Resolution.Matched).candidate.match.intentId)
        assertEquals(
            AppActionHandler.ID,
            engine.resolve("show my shopping list").let {
                (it as Resolution.Matched).candidate.match.intentId
            },
        )
    }

    @Test
    fun failuresSayWhatHappened() {
        declare()
        enable()
        run = ActionRun.TimedOut()
        assertEquals(
            IntentOutcome.Failed(context.getString(R.string.action_timed_out, "Shopping")),
            execute(resolve("buy milk")),
        )
        run = ActionRun.Failed("The list is full.")
        assertEquals(
            IntentOutcome.Failed("Shopping couldn't do that: The list is full."),
            execute(resolve("buy milk")),
        )
        run = ActionRun.Done("")
        assertEquals(
            IntentOutcome.Reply("Done: Add to shopping list in Shopping."),
            execute(resolve("buy milk")),
        )
    }

    @Test
    fun nearMissesSuggestTheAppsActions() {
        declare()
        enable()
        val suggestion = engine.suggest("add milk to shopping list").single()
        assertEquals(AppActionHandler.ID, suggestion.match.intentId)
        val listed = runBlocking { handler.execute(IntentMatch(AppActionHandler.ID, 1f)) }
        assertTrue(listed is IntentOutcome.Reply)
        assertEquals(
            "Your apps can:\n• Add to shopping list (Shopping)\n• Open the shopping list (Shopping)",
            (listed as IntentOutcome.Reply).text,
        )
    }

    private fun declareRisky() {
        store.put(
            AppActions(
                SHOPPING,
                "Shopping",
                listOf(
                    AppAction(
                        "order.send",
                        "Order",
                        "",
                        listOf(CardSlot("item", "text"), CardSlot("count", "number")),
                        listOf("order {count} {item}", "order me {item}", "send for {item}"),
                        confirm = true,
                        details =
                            mapOf(
                                "item" to SlotDetail(question = "What?", choices = listOf("Tea")),
                                "count" to SlotDetail(required = false),
                            ),
                    ),
                ),
            ),
        )
        enable()
    }

    private fun pick(option: IntentOption) = runBlocking {
        handler.execute(IntentMatch(option.intentId, 1f, option.entities))
    }

    @Test
    fun aRiskyActionShowsItsDetailsAndRunsOnlyAfterYes() {
        declareRisky()
        val asks = execute(resolve("order two pizzas")) as IntentOutcome.Choices
        assertEquals(null, call)
        assertEquals(
            listOf("Order (Shopping)", "count: two", "item: pizzas"),
            asks.text.lines().sorted(),
        )
        assertTrue(pick(asks.options.single()) is IntentOutcome.Reply)
        assertEquals(true, call?.confirmed)
        assertEquals(mapOf("count" to "2"), call?.values)
        assertEquals(mapOf("count" to "two", "item" to "pizzas"), call?.texts)
    }

    @Test
    fun aYesIsOnlyForWhatWasShown() {
        declareRisky()
        val yes = (execute(resolve("order two pizzas")) as IntentOutcome.Choices).options.single()
        val changed = yes.copy(entities = yes.entities + ("count" to "20"))
        assertTrue(pick(changed) is IntentOutcome.Choices)
        assertEquals(null, call)
        pick(yes)
        val ran = IntentMatch(AppActionHandler.ID, 1f, yes.entities)
        val followed = engine.follow("make it 15", ran)
        if (followed is Resolution.Matched) {
            call = null
            assertTrue(execute(followed) is IntentOutcome.Choices)
            assertEquals(null, call)
        }
    }

    @Test
    fun optionalSlotsAreNotAskedForAndQuestionsAreTheApps() {
        declareRisky()
        val entities =
            mapOf(AppActionHandler.APP to SHOPPING, AppActionHandler.ACTION to "order.send")
        val missing = engine.resolve(AppActionHandler.ID, entities) as Resolution.MissingParameter
        assertEquals("What?", missing.parameter.question)
        assertEquals(listOf("Tea"), missing.parameter.choices)
        val filled = engine.resolve(AppActionHandler.ID, entities + ("item" to "Tea"))
        assertTrue(filled is Resolution.Matched)
    }

    @Test
    fun doneOffersToOpenAndUndoAndUndoReachesTheApp() {
        declare()
        enable()
        run = ActionRun.Done("Added.", link = "shop://1", undo = "u1")
        val reply = execute(resolve("buy milk")) as IntentOutcome.Reply
        assertEquals(listOf("Open Shopping", "Undo"), reply.next.map { it.label })
        run = ActionRun.Done("")
        val undone = pick(reply.next[1]) as IntentOutcome.Reply
        assertEquals("u1", call?.undo)
        assertEquals("Took it back: Add to shopping list in Shopping.", undone.text)
    }

    @Test
    fun aPickRunsTheActionWithWhatTheAppAskedFor() {
        declare()
        enable()
        run = ActionRun.Choose("Which milk?", listOf(Pick("Oat", mapOf("id" to "7"))))
        val asks = execute(resolve("buy milk")) as IntentOutcome.Choices
        assertEquals("Shopping: Which milk?", asks.question)
        run = ActionRun.Done("Added.")
        pick(asks.options.single())
        assertEquals(mapOf("item" to "milk", "id" to "7"), call?.texts)
    }

    @Test
    fun checkingAfterATimeoutSendsTheSameRequest() {
        declare()
        enable()
        run = ActionRun.TimedOut(repeatable = true)
        val asks = execute(resolve("buy milk")) as IntentOutcome.Choices
        val first = call?.id
        pick(asks.options.single())
        assertEquals(first, call?.id)
        execute(resolve("buy milk"))
        assertTrue(first != call?.id)
    }

    private companion object {
        const val SHOPPING = "org.example.shopping"
    }
}
