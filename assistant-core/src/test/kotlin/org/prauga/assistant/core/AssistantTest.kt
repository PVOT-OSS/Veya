// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.core

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prauga.assistant.intent.IntentDescriptor
import org.prauga.assistant.intent.IntentEngine
import org.prauga.assistant.intent.IntentHandler
import org.prauga.assistant.intent.IntentMatch
import org.prauga.assistant.intent.IntentOption
import org.prauga.assistant.intent.IntentOutcome
import org.prauga.assistant.intent.IntentParameter
import org.prauga.assistant.intent.PatternMatcher
import org.prauga.assistant.intent.PlatformGate
import org.prauga.assistant.intent.Rejections
import org.prauga.assistant.intent.Understanding
import org.prauga.assistant.intent.Utterance
import org.prauga.assistant.intent.Verdict
import org.prauga.assistant.understanding.Lexicon

class AssistantTest {
    private val store = InMemoryConversationStore()

    private fun handler(
        id: String,
        pattern: String,
        confidence: Float = 0.9f,
        permissions: Set<String> = emptySet(),
        parameters: List<IntentParameter> = emptyList(),
        habit: Boolean = true,
        outcome: (IntentMatch) -> IntentOutcome = { IntentOutcome.Reply("$id ok") },
    ) =
        object : IntentHandler {
            override val descriptor =
                IntentDescriptor(id, "name of $id", parameters, permissions, habit = habit)
            private val matcher =
                PatternMatcher(
                    id,
                    listOf(
                        PatternMatcher.rule(
                            pattern,
                            confidence,
                            *parameters.map { it.name }.toTypedArray(),
                        ),
                    ),
                )

            override fun match(utterance: Utterance) = matcher.match(utterance)

            override suspend fun execute(match: IntentMatch) = outcome(match)
        }

    private fun assistant(
        vararg handlers: IntentHandler,
        granted: Set<String> = emptySet(),
        understanding: Understanding = Understanding.NONE,
        allows: (String) -> Boolean = { true },
        log: ActionLog = ActionLog.NONE,
        order: ChoiceOrder = ChoiceOrder.NONE,
        clock: () -> Long = { 1L },
    ): Assistant {
        val gate =
            object : PlatformGate {
                override val sdkInt = 36

                override fun isGranted(permission: String) = permission in granted
            }
        var nanos = 0L
        return Assistant(
            IntentEngine(
                handlers.toList(),
                gate,
                understanding = understanding,
                rejections = Rejections.of(Lexicon.english()),
            ),
            store,
            clock = clock,
            nanoTime = { nanos.also { nanos += 3_000_000 } },
            allows = allows,
            log = log,
            order = order,
        )
    }

    @Test
    fun habitsReorderAnAmbiguityButNeverDecideIt() = runTest {
        val handlers = arrayOf(handler("a", "lamp"), handler("b", "lamp"))
        val events = assistant(*handlers, order = { it.reversed() }).submit(null, "lamp").toList()
        val asked = events.filterIsInstance<AssistantEvent.Clarify>().single()
        assertEquals(listOf("b", "a"), asked.choices.map { it.intentId })
        assertTrue(events.none { it is AssistantEvent.Reply })
        val dropped = assistant(*handlers, order = { it.take(1) }).submit(null, "lamp").toList()
        assertEquals(
            listOf("a", "b"),
            dropped.filterIsInstance<AssistantEvent.Clarify>().single().choices.map { it.intentId },
        )
    }

    @Test
    fun aSucceededActionIsLoggedWithOnlyTheEntitiesThatNameIt() = runTest {
        val ran = mutableListOf<Pair<String, Map<String, String>>>()
        val assistant =
            assistant(
                handler("note", "note"),
                handler("fail", "fail", outcome = { IntentOutcome.Failed("no") }),
                handler("hello", "hello", habit = false),
                log = { id, action -> ran += id to action },
            )
        assistant
            .choose(
                store.startConversation("t", 0),
                IntentChoice("note", "", mapOf("@app" to "org.notes", "subject" to "milk")),
            )
            .toList()
        assistant.submit(null, "fail").toList()
        assistant.submit(null, "hello").toList()
        assertEquals(listOf("note" to mapOf("@app" to "org.notes")), ran)
    }

    @Test
    fun aCommandTheGateHoldsBackAsksToUnlockAndRunsNothing() = runTest {
        var ran = false
        val email =
            handler("email", "email") {
                ran = true
                IntentOutcome.Reply("sent")
            }
        val calendar = handler("calendar", "calendar", permissions = setOf("CAL"))
        val time = handler("time", "time")
        val locked = assistant(email, calendar, time, allows = { it == "time" })

        val held = locked.submit(null, "email").toList()
        val id = (held[0] as AssistantEvent.TurnStarted).conversationId
        assertEquals(
            AssistantEvent.NeedsUnlock(IntentChoice("email", "name of email", emptyMap())),
            held[1],
        )
        assertEquals(false, ran)
        assertEquals(listOf(MessageKind.USER), store.messages(id).first().map { it.kind })

        val permission = locked.submit(id, "calendar").toList()
        assertTrue(permission[1] is AssistantEvent.NeedsUnlock)
        assertEquals(
            "time ok",
            (locked.submit(id, "time").toList()[1] as AssistantEvent.Reply).text,
        )
    }

    @Test
    fun answersDeterministicCommandsAndPersistsTheTurn() = runTest {
        val events = assistant(handler("battery", "battery")).submit(null, "Battery").toList()
        val id = (events[0] as AssistantEvent.TurnStarted).conversationId
        val reply = events[1] as AssistantEvent.Reply
        assertEquals("battery ok", reply.text)
        assertEquals(3L, reply.elapsedMillis)
        assertEquals(listOf(MessageKind.USER, MessageKind.REPLY), store.stored(id).map { it.kind })
        assertEquals("battery", store.stored(id)[1].intentId)
    }

    @Test
    fun continuesAnExistingConversation() = runTest {
        val assistant = assistant(handler("battery", "battery"))
        val first =
            (assistant.submit(null, "battery").toList()[0] as AssistantEvent.TurnStarted)
                .conversationId
        val second =
            (assistant.submit(first, "battery").toList()[0] as AssistantEvent.TurnStarted)
                .conversationId
        assertEquals(first, second)
        assertEquals(4, store.stored(first).size)
    }

    @Test
    fun saysWhenItCannotAnswerWithoutAModel() = runTest {
        val events =
            assistant(handler("battery", "battery")).submit(null, "Write me a poem").toList()
        assertEquals(AssistantEvent.Unanswered(UnansweredReason.NO_LOCAL_MODEL), events[1])
    }

    @Test
    fun asksForPermissionWithoutRunningTheHandler() = runTest {
        var ran = false
        val calendar =
            handler("calendar", "next meeting", permissions = setOf("CAL")) {
                ran = true
                IntentOutcome.Reply("")
            }
        val event =
            assistant(calendar).submit(null, "next meeting").toList()[1]
                as AssistantEvent.NeedsPermission
        assertEquals(setOf("CAL"), event.permissions)
        assertEquals(false, ran)
    }

    @Test
    fun runsAChoiceOnceThePermissionIsGranted() = runTest {
        val calendar = handler("calendar", "next meeting", permissions = setOf("CAL"))
        val choice = IntentChoice("calendar", "name of calendar", emptyMap())
        val events = assistant(calendar, granted = setOf("CAL")).choose("c9", choice).toList()
        assertEquals("calendar ok", (events[1] as AssistantEvent.Reply).text)
    }

    @Test
    fun offersChoicesWhenAmbiguous() = runTest {
        val events =
            assistant(handler("a", "open wifi"), handler("b", "open wifi", 0.88f))
                .submit(null, "open wifi")
                .toList()
        val clarify = events[1] as AssistantEvent.Clarify
        assertEquals(listOf("a", "b"), clarify.choices.map { it.intentId })
    }

    @Test
    fun aHandlerCanOfferChoicesAfterItsReply() = runTest {
        val option = IntentOption("On my way", "text", mapOf("body" to "On my way"))
        val reply =
            handler("reply", "reply to sam") {
                IntentOutcome.Choices("Sam said hi.", "Reply with?", listOf(option))
            }
        val events = assistant(reply).submit(null, "reply to sam").toList()
        val id = (events[0] as AssistantEvent.TurnStarted).conversationId
        assertEquals("Sam said hi.", (events[1] as AssistantEvent.Reply).text)
        val clarify = events[2] as AssistantEvent.Clarify
        assertEquals("Reply with?", clarify.question)
        assertEquals(
            listOf(IntentChoice("text", "On my way", mapOf("body" to "On my way"))),
            clarify.choices,
        )
        assertEquals(MessageKind.REPLY, store.stored(id).last().kind)
    }

    /** Asks between its [options] and keeps what it is taught. */
    private class Teachable(private val options: List<Verdict.Act>) : Understanding {
        val learned = mutableListOf<Pair<String, String>>()

        override fun understand(utterance: Utterance): Verdict =
            if (options.isEmpty()) Verdict.Abstain else Verdict.Ask(options)

        override fun learn(utterance: Utterance, intentId: String, fixed: Map<String, String>) {
            learned += utterance.normalized to intentId
        }
    }

    @Test
    fun learnsWhichOfTheOfferedActionsTheUserPicked() = runTest {
        val model = Teachable(listOf(Verdict.Act("a", 0.5f), Verdict.Act("b", 0.4f)))
        val assistant =
            assistant(handler("a", "alpha"), handler("b", "beta"), understanding = model)
        val events = assistant.submit(null, "Something odd").toList()
        val id = (events[0] as AssistantEvent.TurnStarted).conversationId
        val clarify = events[1] as AssistantEvent.Clarify
        assistant.choose(id, clarify.choices[1]).toList()
        assertEquals(listOf("something odd" to "b"), model.learned)
        assistant.choose(id, clarify.choices[0]).toList()
        assertEquals(1, model.learned.size)
    }

    @Test
    fun learnsFromASuggestionPickedAfterNoAnswer() = runTest {
        val model = Teachable(emptyList())
        val alarm = handler("alarm", "set alarm")
        val close =
            object : IntentHandler by alarm {
                override fun closeness(utterance: Utterance) = 1f
            }
        val assistant = assistant(close, understanding = model)
        val events = assistant.submit(null, "wake me").toList()
        val id = (events[0] as AssistantEvent.TurnStarted).conversationId
        val clarify = events[2] as AssistantEvent.Clarify
        assistant.choose(id, clarify.choices.single()).toList()
        assertEquals(listOf("wake me" to "alarm"), model.learned)
    }

    @Test
    fun learnsAnyActionPickedFromEverythingVeyaCanDo() = runTest {
        val model = Teachable(emptyList())
        val assistant =
            assistant(
                handler("torch", "torch"),
                handler("battery", "battery"),
                understanding = model,
            )
        val events = assistant.submit(null, "juice left").toList()
        val id = (events[0] as AssistantEvent.TurnStarted).conversationId
        val clarify = events[2] as AssistantEvent.Clarify
        assertEquals(emptyList<IntentChoice>(), clarify.choices)
        assertTrue(clarify.more)
        val everything = assistant.everything(id).toList().single() as AssistantEvent.Clarify
        assertEquals(listOf("battery", "torch"), everything.choices.map { it.intentId })
        assertFalse(everything.more)
        assistant.choose(id, everything.choices.first()).toList()
        assertEquals(listOf("juice left" to "battery"), model.learned)
    }

    /**
     * Guesses torch for "juice left" and nothing else, keeps what it is taught, and says whether a
     * request rephrases another as [rephrased] says.
     */
    private class Guessing(private val rephrased: Boolean = false) : Understanding {
        val learned = mutableListOf<Pair<String, String>>()
        val asked = mutableListOf<List<String>>()

        override fun rephrases(
            earlier: Utterance,
            guessed: String,
            later: Utterance,
            meant: String,
        ): Boolean {
            asked += listOf(earlier.normalized, guessed, later.normalized, meant)
            return rephrased
        }

        override fun understand(utterance: Utterance): Verdict =
            if (utterance.normalized == "juice left") Verdict.Act("torch", 0.9f)
            else Verdict.Abstain

        override fun learn(utterance: Utterance, intentId: String, fixed: Map<String, String>) {
            learned += utterance.normalized to intentId
        }
    }

    @Test
    fun aGuessTheUserCallsWrongIsAskedAboutAndThePickTeaches() = runTest {
        val model = Guessing()
        val battery =
            object : IntentHandler by handler("battery", "battery") {
                override fun closeness(utterance: Utterance) = 1f
            }
        val torch =
            object : IntentHandler by handler("torch", "torch") {
                override fun closeness(utterance: Utterance) = 1f
            }
        val assistant = assistant(torch, battery, understanding = model)
        val id =
            (assistant.submit(null, "juice left").toList()[0] as AssistantEvent.TurnStarted)
                .conversationId
        val events = assistant.submit(id, "No, that's wrong").toList()
        assertEquals(AssistantEvent.Unanswered(UnansweredReason.MISUNDERSTOOD), events[1])
        val asked = events[2] as AssistantEvent.Clarify
        assertEquals(listOf("battery"), asked.choices.map { it.intentId })
        assertTrue(asked.more)
        assertEquals(MessageKind.MISUNDERSTOOD, store.stored(id).last().kind)
        assistant.choose(id, asked.choices.single()).toList()
        assertEquals(listOf("juice left" to "battery"), model.learned)
    }

    @Test
    fun aGuessCalledWrongIsTakenBackFromTheHabits() = runTest {
        val log =
            object : ActionLog {
                val events = mutableListOf<String>()

                override fun ran(intentId: String, action: Map<String, String>) {
                    events += "ran $intentId"
                }

                override fun tookBack(intentId: String, action: Map<String, String>) {
                    events += "took back $intentId"
                }
            }
        val assistant = assistant(handler("torch", "torch"), understanding = Guessing(), log = log)
        val id =
            (assistant.submit(null, "juice left").toList()[0] as AssistantEvent.TurnStarted)
                .conversationId
        assistant.submit(id, "not what i meant").toList()
        assertEquals(listOf("ran torch", "took back torch"), log.events)
    }

    @Test
    fun aRuledRequestSayingAGuessAgainTeachesWhatItMeant() = runTest {
        val log =
            object : ActionLog {
                val events = mutableListOf<String>()

                override fun ran(intentId: String, action: Map<String, String>) {
                    events += "ran $intentId"
                }

                override fun tookBack(intentId: String, action: Map<String, String>) {
                    events += "took back $intentId"
                }
            }
        val model = Guessing(rephrased = true)
        val assistant =
            assistant(
                handler("torch", "torch"),
                handler("battery", "battery"),
                understanding = model,
                log = log,
            )
        val id =
            (assistant.submit(null, "juice left").toList()[0] as AssistantEvent.TurnStarted)
                .conversationId
        val events = assistant.submit(id, "battery").toList()
        assertEquals("battery ok", events.filterIsInstance<AssistantEvent.Reply>().single().text)
        assertEquals(listOf(listOf("juice left", "torch", "battery", "battery")), model.asked)
        assertEquals(listOf("juice left" to "battery"), model.learned)
        assertEquals(listOf("ran torch", "took back torch", "ran battery"), log.events)
    }

    @Test
    fun onlyASoonRuledRephrasingOfAnotherGuessTeaches() = runTest {
        var now = 1L
        suspend fun teaches(model: Guessing, first: String, then: String, wait: Long = 0): Boolean {
            val assistant =
                assistant(
                    handler("torch", "torch"),
                    handler("battery", "battery"),
                    understanding = model,
                    clock = { now },
                )
            val id =
                (assistant.submit(null, first).toList()[0] as AssistantEvent.TurnStarted)
                    .conversationId
            now += wait
            assistant.submit(id, then).toList()
            return model.learned.isNotEmpty()
        }
        assertTrue(teaches(Guessing(rephrased = true), "juice left", "battery", wait = 30_000))
        assertFalse(teaches(Guessing(rephrased = true), "juice left", "battery", wait = 30_001))
        assertFalse(teaches(Guessing(rephrased = false), "juice left", "battery"))
        val ruled = Guessing(rephrased = true)
        assertFalse(teaches(ruled, "torch", "battery"))
        val same = Guessing(rephrased = true)
        assertFalse(teaches(same, "juice left", "torch"))
        assertEquals(emptyList<List<String>>(), ruled.asked + same.asked)
    }

    @Test
    fun onlyAGuessCanBeCalledWrongAndOnlyOnce() = runTest {
        val model = Guessing()
        val assistant =
            assistant(
                handler("torch", "torch"),
                handler("battery", "battery"),
                understanding = model,
            )
        val ruled =
            (assistant.submit(null, "torch").toList()[0] as AssistantEvent.TurnStarted)
                .conversationId
        val afterRule = assistant.submit(ruled, "no").toList()
        assertEquals(AssistantEvent.Unanswered(UnansweredReason.NO_LOCAL_MODEL), afterRule[1])
        val guessed =
            (assistant.submit(null, "juice left").toList()[0] as AssistantEvent.TurnStarted)
                .conversationId
        assertEquals(
            AssistantEvent.Unanswered(UnansweredReason.MISUNDERSTOOD),
            assistant.submit(guessed, "wrong").toList()[1],
        )
        assertEquals(
            AssistantEvent.Unanswered(UnansweredReason.NO_LOCAL_MODEL),
            assistant.submit(guessed, "wrong").toList()[1],
        )
        assertEquals(emptyList<Pair<String, String>>(), model.learned)
    }

    @Test
    fun listsEverythingWithoutLearningWhenNoRequestWasMissed() = runTest {
        val model = Teachable(emptyList())
        val assistant = assistant(handler("torch", "torch"), understanding = model)
        val id =
            (assistant.submit(null, "torch").toList()[0] as AssistantEvent.TurnStarted)
                .conversationId
        val everything = assistant.everything(id).toList().single() as AssistantEvent.Clarify
        assistant.choose(id, everything.choices.single()).toList()
        assertEquals(emptyList<Pair<String, String>>(), model.learned)
    }

    @Test
    fun neverLearnsFromChoicesAHandlerOffers() = runTest {
        val model = Teachable(emptyList())
        val option = IntentOption("On my way", "text", mapOf("body" to "On my way"))
        val reply =
            handler("reply", "reply to sam") {
                IntentOutcome.Choices("Sam said hi.", "Reply with?", listOf(option))
            }
        val assistant = assistant(reply, handler("text", "text"), understanding = model)
        val events = assistant.submit(null, "reply to sam").toList()
        val id = (events[0] as AssistantEvent.TurnStarted).conversationId
        assistant.choose(id, (events[2] as AssistantEvent.Clarify).choices.single()).toList()
        assertEquals(emptyList<Pair<String, String>>(), model.learned)
    }

    @Test
    fun reportsFailedActions() = runTest {
        val torch = handler("torch", "torch") { IntentOutcome.Failed("no flash") }
        val events = assistant(torch).submit(null, "torch").toList()
        val id = (events[0] as AssistantEvent.TurnStarted).conversationId
        assertTrue(events[1] is AssistantEvent.ActionFailed)
        assertEquals(MessageKind.FAILURE, store.stored(id).last().kind)
    }

    @Test
    fun asksForAMissingDetail() = runTest {
        val open =
            handler("open", "open( (?<app>.+))?", parameters = listOf(IntentParameter("app", true)))
        val event = assistant(open).submit(null, "open").toList()[1] as AssistantEvent.MissingDetail
        assertEquals("app", event.parameter.name)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsBlankInput() = runTest { assistant().submit(null, "   ").toList() }

    @Test
    fun theNextMessageAnswersAMissingDetail() = runTest {
        val timer =
            handler(
                "timer",
                "set a timer( for (?<length>.+))?",
                parameters = listOf(IntentParameter("length", required = true, "How long?")),
            ) {
                IntentOutcome.Reply("timer ${it.entities["length"]}")
            }
        val assistant = assistant(timer, handler("battery", "battery"))
        val asked = assistant.submit(null, "set a timer").toList()
        val id = (asked[0] as AssistantEvent.TurnStarted).conversationId
        val missing = asked[1] as AssistantEvent.MissingDetail
        assertEquals("How long?", missing.parameter.question)
        val answered = assistant.answer(id, missing.choice, "length", "10 minutes").toList()
        assertEquals("timer 10 minutes", (answered[1] as AssistantEvent.Reply).text)
        val changedMind = assistant.answer(id, missing.choice, "length", "battery").toList()
        assertEquals("battery ok", (changedMind[1] as AssistantEvent.Reply).text)
    }

    @Test
    fun theModelAnswersRequestsButNeverTakesOverAnAnswer() = runTest {
        val timer =
            handler(
                "timer",
                "set a timer( for (?<length>.+))?",
                parameters = listOf(IntentParameter("length", required = true, "How long?")),
            ) {
                IntentOutcome.Reply("timer ${it.entities["length"]}")
            }
        val model = Understanding { Verdict.Act("battery", 0.99f) }
        val assistant = assistant(timer, handler("battery", "battery"), understanding = model)
        val guessed = assistant.submit(null, "juice left?").toList()
        assertEquals("battery ok", (guessed[1] as AssistantEvent.Reply).text)
        val asked = assistant.submit(null, "set a timer").toList()
        val id = (asked[0] as AssistantEvent.TurnStarted).conversationId
        val missing = asked[1] as AssistantEvent.MissingDetail
        val answered = assistant.answer(id, missing.choice, "length", "ten minutes").toList()
        assertEquals("timer ten minutes", (answered[1] as AssistantEvent.Reply).text)
    }

    @Test
    fun aVerbatimDetailTakesTheAnswerEvenWhenItReadsLikeARequest() = runTest {
        val draft =
            handler(
                "draft",
                "draft a text( saying (?<body>.+))?",
                parameters =
                    listOf(IntentParameter("body", required = true, "Saying?", verbatim = true)),
            ) {
                IntentOutcome.Reply("draft ${it.entities["body"]}")
            }
        val assistant = assistant(draft, handler("battery", "battery"))
        val asked = assistant.submit(null, "draft a text").toList()
        val id = (asked[0] as AssistantEvent.TurnStarted).conversationId
        val missing = asked[1] as AssistantEvent.MissingDetail
        val answered = assistant.answer(id, missing.choice, "body", "Battery").toList()
        assertEquals("draft Battery", (answered[1] as AssistantEvent.Reply).text)
    }

    private val chatty =
        object : Understanding {
            override fun understand(utterance: Utterance) = Verdict.Abstain

            override fun converses(utterance: Utterance) = "feel" in utterance.normalized
        }

    private fun chatting(
        chat: (String) -> IntentMatch?,
        vararg handlers: IntentHandler,
    ): Assistant =
        Assistant(
            IntentEngine(
                handlers.toList(),
                object : PlatformGate {
                    override val sdkInt = 36

                    override fun isGranted(permission: String) = true
                },
                understanding = chatty,
            ),
            store,
            chat = chat,
        )

    @Test
    fun answersConversationWarmlyWithoutAWriter() = runTest {
        val events =
            chatting({ null }, handler("battery", "battery")).submit(null, "I feel low").toList()
        val id = (events[0] as AssistantEvent.TurnStarted).conversationId
        assertEquals(
            listOf(
                AssistantEvent.TurnStarted(id),
                AssistantEvent.Unanswered(UnansweredReason.CONVERSATION),
            ),
            events,
        )
        assertEquals(MessageKind.CONVERSATION, store.stored(id).last().kind)
    }

    @Test
    fun handsConversationToTheWriterWhenOneIsReady() = runTest {
        val writer =
            handler("writer", "write (?<subject>.+)") {
                IntentOutcome.Reply("wrote for ${it.entities["subject"]}")
            }
        val events =
            chatting({ IntentMatch("writer", 1f, mapOf("subject" to it)) }, writer)
                .submit(null, "I feel low")
                .toList()
        assertEquals("wrote for I feel low", (events.last() as AssistantEvent.Reply).text)
    }

    @Test
    fun aMissedCommandIsNeverTakenForConversation() = runTest {
        val battery =
            handler("battery", "battery").let { plain ->
                object : IntentHandler by plain {
                    override fun closeness(utterance: Utterance) =
                        if ("batry" in utterance.normalized) 1f else 0f
                }
            }
        val assistant = chatting({ error("not conversation") }, battery)
        val command = assistant.submit(null, "i feel my batry is low").toList()
        assertEquals(AssistantEvent.Unanswered(UnansweredReason.NO_LOCAL_MODEL), command[1])
        assertEquals("battery", (command[2] as AssistantEvent.Clarify).choices.single().intentId)
        val other = assistant.submit(null, "open the pod bay doors").toList()
        assertEquals(AssistantEvent.Unanswered(UnansweredReason.NO_LOCAL_MODEL), other[1])
    }

    @Test
    fun suggestsCloseCommandsWhenNothingMatches() = runTest {
        val alarm = handler("alarm", "(set|create) (an )?alarm( for (?<time>.+))?")
        val assistant =
            Assistant(
                IntentEngine(
                    listOf(
                        object : IntentHandler by alarm {
                            override fun closeness(utterance: Utterance) =
                                if ("alrm" in utterance.normalized) 1f else 0f
                        },
                    ),
                    object : PlatformGate {
                        override val sdkInt = 36

                        override fun isGranted(permission: String) = true
                    },
                ),
                store,
            )
        val events = assistant.submit(null, "pls set alrm").toList()
        assertEquals(AssistantEvent.Unanswered(UnansweredReason.NO_LOCAL_MODEL), events[1])
        assertEquals("alarm", (events[2] as AssistantEvent.Clarify).choices.single().intentId)
    }

    @Test
    fun keepsSharedTextAsTheUsersMessageAndOffersWhatCanTakeIt() = runTest {
        val summary = handler("summary", "summarise (?<text>.+)")
        val sharing =
            object : IntentHandler by summary {
                override fun share(text: String) =
                    IntentMatch("summary", 0.9f, mapOf("text" to text))
            }
        val events =
            assistant(sharing, handler("battery", "battery")).share(null, " Long text ").toList()
        val id = (events[0] as AssistantEvent.TurnStarted).conversationId
        val offer = events[1] as AssistantEvent.Offer
        assertEquals(
            listOf(IntentChoice("summary", "name of summary", mapOf("text" to "Long text"))),
            offer.choices,
        )
        assertEquals(listOf("Long text"), store.stored(id).map { it.text })
        assertEquals(MessageKind.USER, store.stored(id).single().kind)
    }

    private fun screenSummary() =
        handler(
                "summary",
                "summarise( this)?( about (?<text>.+))?",
                parameters = listOf(IntentParameter("text", required = true, question = "What?")),
            ) {
                IntentOutcome.Reply("gist of ${it.entities["text"]}")
            }
            .let { summary ->
                object : IntentHandler by summary {
                    override fun share(text: String) =
                        IntentMatch("summary", 0.9f, mapOf("text" to text))
                }
            }

    @Test
    fun aRequestOverAnAppReadsWhatItLeavesOutFromTheScreenNeverStoringIt() = runTest {
        val assistant = assistant(screenSummary())
        val opened = assistant.screen("Mail", "Dinner moved to Friday").toList()
        val id = (opened[0] as AssistantEvent.TurnStarted).conversationId
        assertEquals("summary", (opened[1] as AssistantEvent.Offer).choices.single().intentId)
        assertEquals(emptyList<StoredMessage>(), store.stored(id))
        val reply = assistant.submit(id, "summarise this").toList().last() as AssistantEvent.Reply
        assertEquals("gist of Dinner moved to Friday", reply.text)
        val said = assistant.submit(id, "summarise about lunch is off").toList().last()
        assertEquals("gist of lunch is off", (said as AssistantEvent.Reply).text)
    }

    @Test
    fun anotherConversationNeverSeesTheScreen() = runTest {
        val assistant = assistant(screenSummary())
        assistant.screen("Mail", "Dinner moved to Friday").toList()
        val events = assistant.submit(null, "summarise this").toList()
        assertTrue(events.last() is AssistantEvent.MissingDetail)
    }
}
