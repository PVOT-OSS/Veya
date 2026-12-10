// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.intent

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prauga.assistant.intent.PatternMatcher.Companion.rule
import org.prauga.assistant.understanding.Lexicon

class ConversationCuesTest {
    private val lexicon = Lexicon.english()
    private val fillers = Utterance.Fillers.of(lexicon)
    private val battery = FakeHandler("battery", rule("battery", 0.95f))

    private fun engine(understanding: Understanding = Understanding.NONE) =
        IntentEngine(
            listOf(battery),
            FakeGate(),
            fillers,
            understanding = understanding,
            conversation = ConversationCues.of(lexicon),
        )

    @Test
    fun hearsConversationInTheLexiconsWords() {
        val engine = engine()
        listOf(
                "I feel a bit lonely today",
                "do you dream?",
                "what's your favorite color",
                "I'm bored",
                "haha that's funny",
            )
            .forEach { assertTrue(it, engine.converses(it)) }
        listOf("turn on the wifi now", "set an alarm for 7", "doyou", "   ").forEach {
            assertFalse(it, engine.converses(it))
        }
    }

    @Test
    fun asksTheUnderstandingWhenNoWordGivesItAway() {
        val writes =
            object : Understanding {
                override fun understand(utterance: Utterance) = Verdict.Abstain

                override fun converses(utterance: Utterance) =
                    utterance.normalized == "why is the sky blue"
            }
        assertTrue(engine(writes).converses("Why is the sky blue?"))
        assertFalse(engine(writes).converses("open the pod bay doors"))
    }

    @Test
    fun aLanguageWithoutTheListHearsNone() {
        assertFalse(ConversationCues.NONE.heard(Utterance("i feel sad")))
    }
}
