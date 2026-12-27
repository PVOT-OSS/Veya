// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.intent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prauga.assistant.intent.PatternMatcher.Companion.rule

class UnderstandingTest {
    private val timer =
        FakeHandler(
            "command.timer",
            rule("set a timer for (?<subject>.+)", 0.95f, "subject"),
            parameters = listOf(IntentParameter("subject", required = true)),
        )
    private val battery = FakeHandler("device.battery", rule("battery", 0.95f))
    private val calls =
        FakeHandler(
            "command.call",
            rule("call (?<number>.+)", 0.9f, "number"),
            permissions = setOf("CALL"),
        )

    private class Recording(private val verdict: Verdict) : Understanding {
        val asked = mutableListOf<String>()

        override fun understand(utterance: Utterance): Verdict {
            asked += utterance.normalized
            return verdict
        }
    }

    private fun engine(understanding: Understanding) =
        IntentEngine(listOf(timer, battery, calls), FakeGate(), understanding = understanding)

    @Test
    fun rulesWinAndTheModelIsNotAsked() {
        val model = Recording(Verdict.Act("device.battery", 0.99f))
        val resolution = engine(model).resolve("set a timer for 10 minutes") as Resolution.Matched
        assertEquals("command.timer", resolution.candidate.match.intentId)
        assertEquals(emptyList<String>(), model.asked)
    }

    @Test
    fun anAmbiguousRuleResultIsKeptWithoutTheModel() {
        val a = FakeHandler("a", rule("open wifi", 0.9f))
        val b = FakeHandler("b", rule("open (?<app>.+)", 0.85f, "app"))
        val model = Recording(Verdict.Act("a", 0.99f))
        val engine = IntentEngine(listOf(a, b), FakeGate(), understanding = model)
        assertTrue(engine.resolve("open wifi") is Resolution.Ambiguous)
        assertEquals(emptyList<String>(), model.asked)
    }

    @Test
    fun whatTheUserSwitchedOffIsNeitherGuessedNorOffered() {
        val off =
            object : IntentHandler by battery {
                override fun allowed(match: IntentMatch) = false
            }
        fun engine(verdict: Verdict) =
            IntentEngine(listOf(timer, off), FakeGate(), understanding = Recording(verdict))
        val guess = Verdict.Act("device.battery", 0.99f)
        assertEquals(Resolution.NoMatch, engine(guess).resolve("how much juice"))
        val learned = Verdict.Ask(listOf(guess), confirm = true)
        assertEquals(Resolution.NoMatch, engine(learned).resolve("how much juice"))
        assertEquals(false, engine(guess).allows("device.battery", emptyMap()))
    }

    @Test
    fun theModelActsWhenNoRuleMatches() {
        val model = Recording(Verdict.Act("command.timer", 0.97f, mapOf("subject" to "10 min")))
        val resolution = engine(model).resolve("Pls timer 10 min") as Resolution.Matched
        assertEquals("command.timer", resolution.candidate.match.intentId)
        assertEquals(mapOf("subject" to "10 min"), resolution.candidate.match.entities)
        assertEquals(0.97f, resolution.candidate.match.confidence)
        assertEquals(listOf("pls timer 10 min"), model.asked)
    }

    @Test
    fun onlyWhatTheModelChoseIsAGuess() {
        val model = Recording(Verdict.Act("device.battery", 0.97f))
        val engine = engine(model)
        assertTrue((engine.resolve("juice left") as Resolution.Matched).guessed)
        assertFalse((engine.resolve("battery") as Resolution.Matched).guessed)
        assertFalse((engine.resolve("device.battery", emptyMap()) as Resolution.Matched).guessed)
    }

    @Test
    fun aModelActionStillPassesTheDetailAndPermissionChecks() {
        val noDetail = engine(Recording(Verdict.Act("command.timer", 0.97f))).resolve("timer pls")
        assertEquals("subject", (noDetail as Resolution.MissingParameter).parameter.name)
        val call = Verdict.Act("command.call", 0.97f, mapOf("number" to "555 0100"))
        val needs = engine(Recording(call)).resolve("ring 555 0100")
        assertEquals(setOf("CALL"), (needs as Resolution.NeedsPermission).permissions)
    }

    @Test
    fun anActionVeyaHasNoHandlerForIsNoMatch() {
        val model = Recording(Verdict.Act("command.unknown", 0.99f))
        assertEquals(Resolution.NoMatch, engine(model).resolve("do the thing"))
    }

    @Test
    fun askingOffersTheChoices() {
        val ask =
            Verdict.Ask(
                listOf(
                    Verdict.Act("device.battery", 0.5f),
                    Verdict.Act("command.unknown", 0.3f),
                    Verdict.Act("command.timer", 0.2f, mapOf("subject" to "5 min")),
                ),
            )
        val resolution = engine(Recording(ask)).resolve("power 5 min") as Resolution.Ambiguous
        assertEquals(
            listOf("device.battery", "command.timer"),
            resolution.candidates.map { it.match.intentId },
        )
    }

    @Test
    fun aGuessToConfirmIsAskedEvenAlone() {
        val ask = Verdict.Ask(listOf(Verdict.Act("command.call", 1f)), confirm = true)
        val resolution = engine(Recording(ask)).resolve("ring the shop") as Resolution.Ambiguous
        assertEquals(listOf("command.call"), resolution.candidates.map { it.match.intentId })
    }

    @Test
    fun learnsOnlyTheEntitiesThatNameTheAction() {
        val learned = mutableListOf<Triple<String, String, Map<String, String>>>()
        val model =
            object : Understanding {
                override fun understand(utterance: Utterance) = Verdict.Abstain

                override fun learn(
                    utterance: Utterance,
                    intentId: String,
                    fixed: Map<String, String>,
                ) {
                    learned += Triple(utterance.normalized, intentId, fixed)
                }
            }
        val engine = engine(model)
        engine.learn("Timer, 5 min!", "command.timer", mapOf("subject" to "5 min", "@app" to "x"))
        engine.learn("do the thing", "command.unknown", emptyMap())
        engine.learn("  ", "command.timer", emptyMap())
        assertEquals(listOf(Triple("timer, 5 min", "command.timer", mapOf("@app" to "x"))), learned)
    }

    @Test
    fun askingWithOneKnownOptionActsOnIt() {
        val ask =
            Verdict.Ask(
                listOf(Verdict.Act("command.unknown", 0.5f), Verdict.Act("device.battery", 0.4f)),
            )
        val resolution = engine(Recording(ask)).resolve("juice left") as Resolution.Matched
        assertEquals("device.battery", resolution.candidate.match.intentId)
    }

    @Test
    fun abstainingIsNoMatch() {
        assertEquals(
            Resolution.NoMatch,
            engine(Recording(Verdict.Abstain)).resolve("why is the sky blue"),
        )
    }

    @Test
    fun theModelCanBeLeftOut() {
        val model = Recording(Verdict.Act("device.battery", 0.99f))
        assertEquals(Resolution.NoMatch, engine(model).resolve("juice left", consult = false))
        assertEquals(emptyList<String>(), model.asked)
    }

    @Test
    fun anEmptyRequestNeverReachesTheModel() {
        val model = Recording(Verdict.Act("device.battery", 0.99f))
        assertEquals(Resolution.NoMatch, engine(model).resolve("  ?! "))
        assertEquals(emptyList<String>(), model.asked)
    }
}
