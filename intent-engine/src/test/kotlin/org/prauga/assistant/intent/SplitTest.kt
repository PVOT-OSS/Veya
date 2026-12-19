// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.intent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prauga.assistant.intent.PatternMatcher.Companion.rule
import org.prauga.assistant.understanding.Lexicon

class SplitTest {
    private val lexicon = Lexicon.english()
    private val torchOn = FakeHandler("torch.on", rule("turn on (the )?torch", 0.95f))
    private val torchOff = FakeHandler("torch.off", rule("turn off (the )?torch", 0.95f))
    private val alarm = FakeHandler("alarm", rule("set an alarm for (?<time>\\d+)", 0.9f, "time"))
    private val remind =
        FakeHandler(
            "remind",
            rule("remind me to (?<subject>.+)", 0.9f, "subject"),
            parameters = listOf(IntentParameter("subject", required = true, verbatim = true)),
        )
    private val timer =
        FakeHandler(
            "timer",
            rule("set a timer(?: for (?<duration>.+))?", 0.9f, "duration"),
            parameters = listOf(IntentParameter("duration", required = true, "How long?")),
        )
    private val lamp = FakeHandler("lamp", rule("lamp", 0.9f))
    private val light = FakeHandler("light", rule("lamp", 0.9f))

    private fun engine(joiners: Joiners = Joiners.of(lexicon), vararg more: IntentHandler) =
        IntentEngine(
            listOf(torchOn, torchOff, alarm, remind, timer) + more,
            FakeGate(),
            Utterance.Fillers.of(lexicon),
            joiners = joiners,
        )

    private fun ids(text: String) =
        engine().split(text)?.map { it.candidate.match.intentId to it.candidate.match.entities }

    @Test
    fun runsEachRequestSaidAsOneInTheOrderSaid() {
        assertEquals(
            listOf("torch.on" to emptyMap(), "alarm" to mapOf("time" to "7")),
            ids("Turn on the torch and set an alarm for 7"),
        )
        assertEquals(
            listOf("alarm" to mapOf("time" to "7"), "torch.on" to emptyMap()),
            ids("set an alarm for 7, then turn on the torch"),
        )
        assertEquals(
            listOf("torch.on", "alarm", "torch.off"),
            engine()
                .split("turn on torch and then set an alarm for 6 and after that turn off torch")
                ?.map { it.candidate.match.intentId },
        )
    }

    @Test
    fun aRuleThatQuotesTheUserKeepsTheRequestWhole() {
        assertNull(ids("remind me to buy milk and eggs"))
        assertNull(ids("remind me to turn on the torch and set an alarm for 7"))
    }

    @Test
    fun aFreeTextDetailDoesNotSwallowTheRequestAfterIt() {
        assertEquals(
            listOf("timer" to mapOf("duration" to "10 minutes"), "torch.off" to emptyMap()),
            ids("set a timer for 10 minutes then turn off the torch"),
        )
    }

    @Test
    fun everyPartMustBeARequestARuleTakesWithNothingToAsk() {
        assertNull(ids("turn on the torch and the lamp"))
        assertNull(ids("turn on the torch and set a timer"))
        assertNull(engine(more = arrayOf(lamp, light)).split("turn on the torch and lamp"))
        assertNull(ids("set an alarm for 7"))
        assertNull(ids("and turn on the torch"))
    }

    @Test
    fun theSplitWithTheFewestPartsWins() {
        val both =
            FakeHandler(
                "both",
                rule("turn on torch and set an alarm for (?<time>\\d+)", 0.9f, "time"),
            )
        val parts =
            engine(more = arrayOf(both))
                .split("turn off torch and turn on torch and set an alarm for 7")
                ?.map { it.candidate.match.intentId }
        assertEquals(listOf("torch.off", "both"), parts)
    }

    @Test
    fun tooManyJointsOrNoJoinersSplitNothing() {
        val five = List(5) { if (it % 2 == 0) "turn on torch" else "turn off torch" }
        assertNull(ids(five.joinToString(" and ")))
        assertEquals(4, ids(five.take(4).joinToString(" and "))?.size)
        assertTrue(Joiners.NONE.joints("turn on the torch and set an alarm for 7").isEmpty())
        assertNull(engine(Joiners.NONE).split("turn on the torch and set an alarm for 7"))
    }

    @Test
    fun joinersAreWholeWordsBetweenWords() {
        val joiners = Joiners.of(lexicon)
        assertTrue(joiners.joints("open android settings").isEmpty())
        assertTrue(joiners.joints("then open settings").isEmpty())
        assertEquals(1, joiners.joints("open settings  AND   THEN  call mom").size)
    }
}
