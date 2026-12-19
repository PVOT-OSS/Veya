// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.understanding

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ActionCardsTest {
    @Test
    fun appCardsMatchTheGoldenFile() {
        val cards = appActions(resource("app-actions.txt"))
        assertGolden("app-cards.txt", ActionCards.join(cards))
    }

    @Test
    fun builtInCardsMatchTheGoldenFile() {
        assertGolden("builtin-cards.txt", ActionCards.join(ActionCards.builtIn(Lexicon.english())))
    }

    @Test
    fun everyActionVeyaResolvesHasACard() {
        val lexicon = Lexicon.english()
        assertEquals(lexicon.intentIds - PHRASES_ONLY, lexicon.cardIds)
    }

    @Test
    fun appActionCardsComeOnlyFromInstalledAppsAndAreWellFormed() {
        val lexicon = Lexicon.english()
        val builtIn = ActionCards.builtIn(lexicon).map { it.id }
        val declared = lexicon.cardIds.filter { it.startsWith(ActionCards.APP_ACTIONS) }
        assertTrue(declared.isNotEmpty())
        declared.forEach { id ->
            assertTrue(id, id !in builtIn)
            val card = requireNotNull(ActionCards.ofLexicon(lexicon, id))
            assertTrue(id, card.slots.all { it.kind in ActionCards.KINDS })
            assertTrue(id, card.examples.size >= MIN_EXAMPLES)
        }
    }

    @Test
    fun cardSlotsAndKindsAreRealOnes() {
        val lexicon = Lexicon.english()
        ActionCards.builtIn(lexicon).forEach { card ->
            card.slots.forEach { assertTrue(card.id, it.kind in ActionCards.KINDS) }
            val named =
                PLACEHOLDER.findAll(card.examples.joinToString(" ")).map { it.groupValues[1] }
            assertTrue(card.id, named.all { name -> card.slots.any { it.name == name } })
            assertTrue(card.id, card.examples.size >= MIN_EXAMPLES)
        }
    }

    @Test
    fun builtInExamplesMeanTheirAction() {
        val lexicon = Lexicon.english()
        ActionCards.builtIn(lexicon).forEach { card ->
            val phrases =
                (listOf(card.id) + PHRASES_OF[card.id].orEmpty()).flatMap {
                    lexicon.phrases(it, RUNTIME_LISTS)
                }
            card.examples.forEach { example ->
                val request =
                    PLACEHOLDER.replace(example) { slot ->
                        val name = slot.groupValues[1]
                        SAMPLES["${card.id}/$name"] ?: SAMPLES.getValue(name)
                    }
                assertTrue(
                    "${card.id}: \"$request\"",
                    phrases.any { it.pattern.matchEntire(request) != null },
                )
            }
        }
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
                    .trimIndent(),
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
        val expected =
            javaClass.getResourceAsStream("/action-cards/$name")?.use {
                it.readBytes().toString(Charsets.UTF_8)
            }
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

    private companion object {
        const val MIN_EXAMPLES = 3
        val PLACEHOLDER = Regex("\\{([a-z][a-zA-Z0-9]*)\\}")

        /** Sections whose phrases belong to another action, or only help read one. */
        val PHRASES_ONLY =
            setOf(
                "command.app",
                "context.vocabulary.messages",
                "summary.context.messages",
                "app.shortcut",
                "app.function",
                "settings.find",
                "follow.up",
                "follow.wrong",
                "reference.message",
                "reminder.call.snooze",
                "reminder.call.later",
                "reminder.call.done",
            )
        val PHRASES_OF =
            mapOf(
                "context.vocabulary" to listOf("context.vocabulary.messages"),
                "summary.context" to listOf("summary.context.messages"),
            )
        val RUNTIME_LISTS =
            mapOf(
                "types" to listOf("notes", "messages"),
                "flags" to listOf("unread"),
                "scopes" to listOf("contacts", "calendar"),
                "pages" to listOf("wifi", "battery"),
                "shortcut.label" to listOf("selfie"),
                "shortcut.app" to listOf("camera"),
                "capability.app" to listOf("strava"),
            )
        val SAMPLES =
            mapOf(
                "app" to "contacts",
                "page" to "wifi",
                "flag" to "unread",
                "type" to "notes",
                "subject" to "sam",
                "number" to "555 0100",
                "query" to "milk",
                "text" to "the meeting moved to friday",
                "source" to "5 miles",
                "target" to "km",
                "to" to "sam",
                "about" to "lunch",
                "body" to "running late",
                "relation" to "mom",
                "value" to "jane doe",
                "command.timer/subject" to "10 minutes",
                "command.alarm/subject" to "7am",
                "command.alarms/subject" to "tomorrow",
                "command.map/subject" to "the station",
                "command.web/subject" to "kotlin",
                "command.play/subject" to "jazz",
                "command.link/subject" to "example.org",
                "command.photo/subject" to "of the sunset",
                "command.video/subject" to "of the garden",
                "command.audio/subject" to "of the meeting",
                "command.event/subject" to "dinner",
                "command.call/subject" to "555 0100",
                "command.text/subject" to "hi",
                "math.calculate/subject" to "2 plus 2",
                "date.until/subject" to "christmas",
                "date.which/subject" to "christmas",
                "calendar.day/subject" to "tomorrow",
                "reminder.set/subject" to "at 6 about the dentist",
                "reminder.cancel/subject" to "dentist",
            )
    }
}
