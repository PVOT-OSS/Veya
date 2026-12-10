// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.intent

import org.junit.Assert.assertEquals
import org.junit.Test
import org.prauga.assistant.understanding.Lexicon

class UtteranceTest {
    private val fillers = Utterance.Fillers.of(Lexicon.english())

    @Test
    fun normalizesCaseFillersAndPunctuation() {
        assertEquals(
            "turn on the flashlight",
            Utterance("Hey Veya, please turn on the FLASHLIGHT!", fillers).normalized,
        )
    }

    @Test
    fun withoutFillersEveryWordStays() {
        assertEquals("please open maps", Utterance("Please open Maps").normalized)
    }

    @Test
    fun collapsesWhitespace() {
        assertEquals("open settings", Utterance("  open    settings  ").normalized)
    }

    @Test
    fun keepsInnerApostrophes() {
        assertEquals("what's my battery", Utterance("What\u2019s my battery?").normalized)
    }

    @Test
    fun wakeWordsGoOnlyFromTheStart() {
        assertEquals("call veya test", Utterance("Hey Veya, call Veya Test", fillers).normalized)
        assertEquals("what time is it", Utterance("Veya what time is it", fillers).normalized)
    }

    @Test
    fun theOriginalOfATailKeepsWhatNormalizingDropped() {
        val utterance = Utterance("Hey Veya, text Mom saying: please, can you call me?!", fillers)
        assertEquals("text mom saying: call me", utterance.normalized)
        assertEquals("please, can you call me?!", utterance.original("call me"))
        assertEquals(
            "Mom saying: please, can you call me?!",
            utterance.original("mom saying: call me"),
        )
    }

    @Test
    fun aTailThatCannotBeTracedStaysAsItIs() {
        val utterance = Utterance("Email Sam saying hi", fillers)
        assertEquals("sam", utterance.original("sam"))
        assertEquals("", utterance.original(""))
        assertEquals("hi", Utterance("İstanbul saying hi", fillers).original("hi"))
    }

    @Test
    fun theOriginalSkipsWordsThatOnlyContainAnEarlierWord() {
        val utterance = Utterance("Message Sam that Samantha says hi", fillers)
        assertEquals("Samantha says hi", utterance.original("samantha says hi"))
        assertEquals("says hi", utterance.original("says hi"))
    }

    @Test
    fun keepsTheCapitalsOfTheWholeWordsTheUserTyped() {
        assertEquals("Al", Utterance("call me Al").typed("al"))
        assertEquals("Sam Lee", Utterance("text Sam Lee saying hi").typed("sam lee"))
        assertEquals("ok", Utterance("OKAY ok").typed("ok"))
        assertEquals("missing", Utterance("call me Al").typed("missing"))
    }
}
