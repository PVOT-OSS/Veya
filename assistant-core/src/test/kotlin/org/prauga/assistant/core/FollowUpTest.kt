// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.core

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prauga.assistant.intent.FollowUps
import org.prauga.assistant.intent.IntentDescriptor
import org.prauga.assistant.intent.IntentEngine
import org.prauga.assistant.intent.IntentHandler
import org.prauga.assistant.intent.IntentMatch
import org.prauga.assistant.intent.IntentOutcome
import org.prauga.assistant.intent.IntentParameter
import org.prauga.assistant.intent.PatternMatcher
import org.prauga.assistant.intent.PlatformGate
import org.prauga.assistant.intent.Utterance
import org.prauga.assistant.understanding.Lexicon

class FollowUpTest {
    private val lexicon = Lexicon.english()
    private val ran = ArrayList<IntentMatch>()
    private var now = 0L

    private fun handler(
        id: String,
        pattern: String,
        parameters: List<IntentParameter>,
        reads: (Map<String, String>) -> Boolean = { true },
    ) =
        object : IntentHandler {
            override val descriptor = IntentDescriptor(id, id, parameters)
            private val matcher =
                PatternMatcher(
                    id,
                    listOf(
                        PatternMatcher.Rule(
                            Regex(pattern),
                            0.9f,
                            parameters.map { it.name }.filter { "(?<$it>" in pattern },
                        ),
                    ),
                )

            override fun match(utterance: Utterance) = matcher.match(utterance)

            override fun reads(match: IntentMatch) = reads(match.entities)

            override suspend fun execute(match: IntentMatch): IntentOutcome {
                ran += match
                return IntentOutcome.Reply(id)
            }
        }

    private val timer =
        handler(
            "timer",
            "set a timer for (?<subject>.+)",
            listOf(IntentParameter("subject", required = true, question = "How long?")),
        ) {
            MINUTES.matches(it["subject"].orEmpty())
        }
    private val calendar =
        handler(
            "calendar",
            "what's on my calendar (?<subject>.+)",
            listOf(IntentParameter("subject", required = false)),
        ) {
            it["subject"]?.lowercase() in DAYS
        }
    private val text =
        handler(
            "text",
            "text (?<subject>.+)",
            listOf(
                IntentParameter("subject", required = true),
                IntentParameter("body", required = false, verbatim = true),
            ),
        ) {
            it["subject"]?.first()?.isLetter() == true
        }
    private val call =
        handler(
            "call",
            "call (?<subject>.+)",
            listOf(IntentParameter("subject", required = true)),
        ) {
            it["subject"]?.first()?.isLetter() == true
        }
    private val convert =
        handler(
            "convert",
            "convert (?<source>.+) to (?<target>.+)",
            listOf(
                IntentParameter("source", required = true),
                IntentParameter("target", required = true),
            ),
        ) {
            KM.matches(it["source"].orEmpty()) && it["target"] == "miles"
        }
    private val gate =
        object : PlatformGate {
            override val sdkInt = 36

            override fun isGranted(permission: String) = true
        }
    private val assistant =
        Assistant(
            IntentEngine(
                listOf(timer, calendar, text, call, convert),
                gate,
                Utterance.Fillers.of(lexicon),
                followUps = FollowUps.of(lexicon),
            ),
            InMemoryConversationStore(),
            clock = { now },
        )

    private suspend fun turn(conversationId: String?, said: String): List<AssistantEvent> =
        assistant.submit(conversationId, said).toList()

    private fun List<AssistantEvent>.id() = (first() as AssistantEvent.TurnStarted).conversationId

    private suspend fun followed(first: String, then: String): IntentMatch {
        val id = turn(null, first).id()
        val events = turn(id, then)
        assertTrue(events.toString(), events[1] is AssistantEvent.Reply)
        return ran.last()
    }

    @Test
    fun makeItChangesTheTimerKeepingItsUnit() = runTest {
        val changed = followed("set a timer for 10 minutes", "make it 15")
        assertEquals(IntentMatch("timer", 1f, mapOf("subject" to "15 minutes")), changed)
    }

    @Test
    fun andAnotherDayReadsTheCalendarForIt() = runTest {
        val changed = followed("what's on my calendar tomorrow", "and Friday?")
        assertEquals(mapOf("subject" to "Friday"), changed.entities)
    }

    @Test
    fun sayFillsTheMessageForTheSamePerson() = runTest {
        val changed = followed("text Sam", "say I'm running late")
        assertEquals("text", changed.intentId)
        assertEquals(mapOf("subject" to "sam", "body" to "I'm running late"), changed.entities)
    }

    @Test
    fun noAndANameCallsThatPerson() = runTest {
        val changed = followed("call mom", "no, dad")
        assertEquals(IntentMatch("call", 1f, mapOf("subject" to "dad")), changed)
    }

    @Test
    fun andANumberConvertsThatAmount() = runTest {
        val changed = followed("convert 5 km to miles", "and 10?")
        assertEquals(mapOf("source" to "10 km", "target" to "miles"), changed.entities)
    }

    @Test
    fun followUpsChain() = runTest {
        val id = turn(null, "set a timer for 10 minutes").id()
        turn(id, "make it 15")
        turn(id, "make it 20")
        assertEquals("20 minutes", ran.last().entities["subject"])
    }

    @Test
    fun andAloneIsNoFollowUp() = runTest {
        val id = turn(null, "set a timer for 10 minutes").id()
        val events = turn(id, "and")
        assertTrue(events.toString(), events[1] is AssistantEvent.Unanswered)
        assertEquals(1, ran.size)
    }

    @Test
    fun aFollowUpWithNoActionBeforeIsAMiss() = runTest {
        val events = turn(null, "make it 15")
        assertTrue(events.toString(), events[1] is AssistantEvent.Unanswered)
        assertTrue(ran.isEmpty())
    }

    @Test
    fun aFollowUpAfterTheWindowIsAMiss() = runTest {
        val id = turn(null, "set a timer for 10 minutes").id()
        now += 10 * 60_000L
        val events = turn(id, "make it 15")
        assertTrue(events.toString(), events[1] is AssistantEvent.Unanswered)
        assertEquals(1, ran.size)
    }

    @Test
    fun aFollowUpInAnotherConversationIsAMiss() = runTest {
        turn(null, "set a timer for 10 minutes")
        val events = turn(null, "make it 15")
        assertTrue(events.toString(), events[1] is AssistantEvent.Unanswered)
        assertEquals(1, ran.size)
    }

    @Test
    fun aValueNoDetailReadsAsksForTheDetailAgain() = runTest {
        val id = turn(null, "set a timer for 10 minutes").id()
        val asked = turn(id, "make it pizza")[1] as AssistantEvent.MissingDetail
        assertEquals("timer", asked.choice.intentId)
        assertEquals("subject", asked.parameter.name)
    }

    @Test
    fun aValueTwoDetailsReadAsksWhichWithoutLearning() = runTest {
        val id = turn(null, "convert 5 km to miles").id()
        val both =
            handler(
                "pair",
                "pair (?<a>.+) and (?<b>.+)",
                listOf(
                    IntentParameter("a", required = true),
                    IntentParameter("b", required = true),
                ),
            )
        val pairs =
            Assistant(
                IntentEngine(
                    listOf(both),
                    gate,
                    Utterance.Fillers.of(lexicon),
                    followUps = FollowUps.of(lexicon),
                ),
                InMemoryConversationStore(),
                clock = { now },
            )
        val pairId = pairs.submit(id, "pair x and y").toList().id()
        val asked = pairs.submit(pairId, "make it z").toList()[1] as AssistantEvent.Clarify
        assertEquals(
            listOf(mapOf("a" to "z", "b" to "y"), mapOf("a" to "x", "b" to "z")),
            asked.choices.map { it.entities },
        )
        assertEquals(false, asked.more)
    }

    private companion object {
        val MINUTES = Regex("\\d+ minutes")
        val KM = Regex("\\d+ km")
        val DAYS = setOf("tomorrow", "friday")
    }
}
