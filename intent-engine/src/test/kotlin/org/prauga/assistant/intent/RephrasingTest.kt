// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.intent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prauga.assistant.understanding.Lexicon

class RephrasingTest {
    private val asked = mutableListOf<List<String>>()
    private val understanding =
        object : Understanding {
            override fun understand(utterance: Utterance) = Verdict.Abstain

            override fun rephrases(
                earlier: Utterance,
                guessed: String,
                later: Utterance,
                meant: String,
            ): Boolean {
                asked += listOf(earlier.normalized, guessed, later.normalized, meant)
                return true
            }
        }
    private val engine =
        IntentEngine(
            emptyList(),
            FakeGate(),
            Utterance.Fillers.of(Lexicon.english()),
            understanding = understanding,
        )

    @Test
    fun asksTheUnderstandingWithTheWordsThatCarryMeaning() {
        assertTrue(engine.rephrases("Juice left?", "torch", "please, battery", "battery"))
        assertEquals(listOf(listOf("juice left", "torch", "battery", "battery")), asked)
    }

    @Test
    fun theSameActionOrNoWordsAreNeverARephrasing() {
        assertFalse(engine.rephrases("juice left", "battery", "battery", "battery"))
        assertFalse(engine.rephrases("please", "torch", "battery", "battery"))
        assertFalse(engine.rephrases("juice left", "torch", "  ", "battery"))
        assertEquals(emptyList<List<String>>(), asked)
        assertFalse(
            IntentEngine(emptyList(), FakeGate())
                .rephrases("juice left", "torch", "battery", "battery"),
        )
    }
}
