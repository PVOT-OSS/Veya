// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.understanding

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SummarizerTest {
    private val summarizer = Summarizer(Lexicon.english())

    private val article =
        "The city council approved the new park budget on Monday. " +
            "The budget gives the park a playground, a pond and new trees. " +
            "Several residents spoke at the meeting. " +
            "It rained all afternoon. " +
            "Council members said the park budget will be reviewed again next year. " +
            "Work on the park starts in spring."

    @Test
    fun keepsTheSentencesAboutWhatTheTextIsAbout() {
        val summary = summarizer.summarize(article, maxSentences = 2)
        assertTrue(summary, summary.startsWith("The city council approved the new park budget"))
        assertTrue(summary, summary.contains("park"))
        assertTrue(summary, !summary.contains("rained") && !summary.contains("residents"))
    }

    @Test
    fun keepsTheOriginalOrder() {
        val sentences = summarizer.sentences(article)
        val summary = summarizer.summarize(article, maxSentences = 3)
        val kept = sentences.filter { summary.contains(it) }
        assertEquals(2, kept.size)
        assertEquals(kept.sortedBy { sentences.indexOf(it) }, kept)
        assertEquals(kept.joinToString(" "), summary)
    }

    @Test
    fun returnsShortTextAsIs() {
        assertEquals("Dinner at 8?", summarizer.summarize("  Dinner at 8?  "))
        assertEquals("See you soon. Bring cake!", summarizer.summarize("See you soon. Bring cake!"))
        assertEquals("", summarizer.summarize(""))
    }

    @Test
    fun ignoresStopWords() {
        val text =
            "It is what it is and that is that. " +
                "Battery life matters. " +
                "Battery health drops with heat. " +
                "So it was, and so it is, and so it will be."
        val summary = summarizer.summarize(text, maxSentences = 1)
        assertTrue(summary, summary.startsWith("Battery"))
    }

    @Test
    fun givesEarlySentencesASmallBonus() {
        val text = "Rain fell. Snow fell. Wind blew. Hail fell."
        assertEquals("Rain fell.", summarizer.summarize(text, maxSentences = 1))
    }

    @Test
    fun isDeterministic() {
        val first = summarizer.summarize(article)
        repeat(5) { assertEquals(first, summarizer.summarize(article)) }
    }

    @Test
    fun splitsSentencesSensibly() {
        assertEquals(
            listOf("Dr. Smith paid 3.50 dollars.", "Then he left!", "Why?", "J. Doe stayed."),
            summarizer.sentences("Dr. Smith paid 3.50 dollars. Then he left! Why? J. Doe stayed."),
        )
        assertEquals(
            listOf("He said \"stop.\"", "We did (mostly.)", "Bring e.g. cake."),
            summarizer.sentences("He said \"stop.\" We did (mostly.) Bring e.g. cake."),
        )
        assertEquals(
            listOf("first line", "second line", "Wait..."),
            summarizer.sentences("first line\nsecond line\n\nWait..."),
        )
    }

    @Test
    fun splitsOtherScripts() {
        assertEquals(
            listOf("今日は晴れです。", "明日は雨です。", "本当？"),
            summarizer.sentences("今日は晴れです。明日は雨です。本当？"),
        )
        assertEquals(
            listOf("मैं घर जा रहा हूँ।", "तुम कहाँ हो?"),
            summarizer.sentences("मैं घर जा रहा हूँ। तुम कहाँ हो?"),
        )
        assertEquals(listOf("هل أنت بخير؟", "نعم."), summarizer.sentences("هل أنت بخير؟ نعم."))
    }

    @Test
    fun summarizesTextWithoutSpaces() {
        val text = "東京の天気は晴れです。東京の天気は明日も晴れです。猫が寝ている。犬も寝ている。"
        val summary = summarizer.summarize(text, maxSentences = 2)
        assertEquals("東京の天気は晴れです。東京の天気は明日も晴れです。", summary)
    }

    @Test
    fun picksAcrossSeveralTexts() {
        val texts =
            listOf(
                "Dinner at 8? I booked the Italian place.",
                "The package arrives tomorrow.",
                "Dinner is at the Italian place on Main Street. Dinner starts at 8.",
                "Happy birthday!",
            )
        val picks = summarizer.pick(texts, maxSentences = 2)
        assertEquals(2, picks.size)
        assertTrue(picks.all { it.text == 0 || it.text == 2 })
        assertEquals(picks.sortedBy { it.text }.map { it.text }, picks.map { it.text })
        val short = summarizer.pick(listOf("Hi.", "Call me."))
        assertEquals(listOf(0, 1), short.map { it.text })
        assertEquals(listOf("Hi.", "Call me."), short.map { it.sentence })
    }
}
