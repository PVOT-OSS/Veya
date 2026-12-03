// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.understanding

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

class ActionCardsTest {
    @Test
    fun appCardsMatchTheGoldenFile() {
        val cards = appActions(resource("app-actions.txt"))
        assertGolden("app-cards.txt", ActionCards.join(cards))
    }

    @Test
    fun everyKindOfWhitespaceBecomesOneSpace() {
        val card =
            ActionCards.card(
                " a.b\t",
                "Do\n\tit \r\n now\u000B\u000C",
                emptyList(),
                listOf("  Go\tNow  ", "", "   "),
            )
        assertEquals("action: a.b\nsays: Do it now\nslots: none\nexamples: go now", card.text)
    }

    @Test
    fun builtInCardsComeFromTheLexiconSortedById() {
        val lexicon =
            Lexicon.parse(
                """
                [words thing]
                milk | eggs
                [intent list.add]
                0.9 add {item=<thing>} to {list}
                0.9 put {count=\d{1,3}} {item} on {list}
                [intent time.now]
                0.95 what time is it
                [card time.now]
                says: Tell the time
                example: what time is it
                [card list.add]
                says: Add to a list
                slot list: place
                slot count: number
                example: add {item} to {list}
                """
                    .trimIndent()
            )
        assertEquals(
            "action: list.add\nsays: Add to a list\n" +
                "slots: item (text), list (place), count (number)\n" +
                "examples: add {item} to {list}\n\n" +
                "action: time.now\nsays: Tell the time\nslots: none\nexamples: what time is it\n",
            ActionCards.join(ActionCards.builtIn(lexicon)),
        )
    }

    @Test
    fun theFirstLanguageWithACardKeepsIt() {
        val lexicon =
            Lexicon.parse(
                "[card a]\nsays: Eins\nexample: eins",
                "[card a]\nsays: One\nexample: one\n[card b]\nsays: Two\nexample: two",
            )
        assertEquals(listOf("Eins", "Two"), ActionCards.builtIn(lexicon).map { it.says })
    }

    @Test(expected = IllegalStateException::class)
    fun cardsOnlyTakeKnownLines() {
        Lexicon.parse("[card a]\nsays: One\nshows: one")
    }

    private fun resource(name: String): String =
        requireNotNull(javaClass.getResourceAsStream("/action-cards/$name")) { "No $name" }
            .use { it.readBytes().toString(Charsets.UTF_8) }

    /**
     * Fails when [actual] differs from the golden [name], leaving [actual] in build/ to compare.
     */
    private fun assertGolden(name: String, actual: String) {
        val expected = resource(name)
        if (expected != actual) {
            File("build/action-cards").mkdirs()
            File("build/action-cards/$name").writeText(actual)
        }
        assertEquals("Differs from $name; see build/action-cards/$name", expected, actual)
    }

    /** Reads the app actions of the golden input: `key: value` lines, a blank line between. */
    private fun appActions(text: String): List<ActionCard> =
        text.trim().split("\n\n").map { block ->
            var id = ""
            var says = ""
            val slots = ArrayList<CardSlot>()
            val examples = ArrayList<String>()
            block.lines().forEach { line ->
                val value = line.substringAfter(": ")
                when (line.substringBefore(": ")) {
                    "id" -> id = value
                    "name" -> says = value
                    "slot" ->
                        slots += CardSlot(value.substringBefore(' '), value.substringAfter(' '))
                    "example" -> examples += value
                }
            }
            ActionCards.card(id, says, slots, examples)
        }
}
