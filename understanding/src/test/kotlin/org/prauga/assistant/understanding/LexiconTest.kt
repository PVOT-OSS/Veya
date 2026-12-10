// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.understanding

import java.time.Duration
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LexiconTest {
    @Test
    fun expandsListsAndSlots() {
        val lexicon =
            Lexicon.parse(
                """
                [words light]
                torch | flash light
                [intent torch.on]
                0.9 turn on (the )?<light>
                0.8 open {app}( please)?
                0.7 call {number=\+?\d[\d ]+\d}
                """
                    .trimIndent(),
            )
        val (light, open, call) = lexicon.phrases("torch.on")
        assertTrue(light.pattern.matches("turn on the flash light"))
        assertEquals(0.9f, light.confidence)
        assertTrue(light.slots.isEmpty())
        assertEquals(
            "maps",
            open.pattern.matchEntire("open maps please")?.groups?.get("app")?.value,
        )
        assertEquals(listOf("number"), call.slots)
        assertNull(call.pattern.matchEntire("call sam"))
    }

    @Test
    fun runtimeListsWinAndEmptyListsNeverMatch() {
        val lexicon = Lexicon.parse("[intent x]\n0.9 show {type=<types>}( \\p{L}+)?")
        val phrase = lexicon.phrases("x", mapOf("types" to listOf("notes"))).single()
        assertTrue(phrase.pattern.matches("show notes"))
        assertTrue(phrase.pattern.matches("show notes today"))
        val none = lexicon.phrases("x", mapOf("types" to emptyList())).single()
        assertFalse(none.pattern.matches("show notes"))
    }

    @Test
    fun aNewLanguageIsOnlyData() {
        val french =
            Lexicon.parse(
                """
                [values number]
                une = 1
                deux = 2
                [values number.tens]
                vingt = 20
                [values duration.unit]
                minutes = 60
                heure = 3600
                heures = 3600
                [words duration.joiner]
                et
                [values duration.fraction]
                demi = 0.5
                [words duration.fraction.link]
                de
                [words duration.and.half]
                demie
                """
                    .trimIndent(),
            )
        val durations = Durations(french)
        assertEquals(Duration.ofMinutes(90), durations.parse("une heure et demie"))
        assertEquals(Duration.ofMinutes(20), durations.parse("vingt minutes"))
        assertNull(durations.parse("twenty minutes"))
    }

    @Test
    fun weekdayNamesComeFromThePlatform() {
        val lexicon = Lexicon.load(listOf(Locale.GERMAN))
        val now = ZonedDateTime.of(2026, 11, 24, 10, 15, 0, 0, ZoneOffset.UTC)
        val times = Times(lexicon)
        assertEquals(27, times.parse("freitag 8am", now)?.at?.dayOfMonth)
        assertEquals(27, times.parse("friday 8am", now)?.at?.dayOfMonth)
    }

    @Test
    fun englishIsAlwaysLoaded() {
        val lexicon = Lexicon.load(listOf(Locale.forLanguageTag("xx")))
        assertEquals(listOf("en"), lexicon.languages)
        assertNotNull(lexicon.phrases("app.open").firstOrNull())
    }

    @Test
    fun readsWhatAPhraseCannotMatchWithout() {
        val lexicon =
            Lexicon.parse(
                """
                [words light]
                torch | flashlight
                [intent x]
                0.9 (set|start)( me)?( a| an)? timer( for)? {subject}
                0.9 <light> on
                0.9 count ?down {subject}
                0.9 (open|launch)( {app})?
                0.9 a|b
                0.9 .*\bbattery\b.*
                0.9 call {number=\+?[\d(][\d ()-]*\d}
                """
                    .trimIndent(),
            )
        assertEquals(
            listOf(
                listOf(listOf("set", "start"), listOf("timer")),
                listOf(listOf("torch", "flashlight"), listOf("on")),
                listOf(listOf("count"), listOf("down")),
                listOf(listOf("open", "launch")),
                emptyList(),
                listOf(listOf("battery")),
                listOf(listOf("call")),
            ),
            lexicon.phrases("x").map { it.required },
        )
    }

    @Test
    fun requiredWordsNeverRejectAMatch() {
        val lexicon = Lexicon.english()
        val lists =
            mapOf(
                "types" to listOf("messages", "notes"),
                "flags" to listOf("unread"),
                "scopes" to listOf("contacts", "calendar"),
                "pages" to listOf("battery", "wifi"),
            )
        val sentences =
            listOf(
                "set a timer for 10 minutes",
                "10 minute timer",
                "countdown 5 minutes",
                "count down from 30 seconds",
                "wake me up at 7am",
                "set an alarm",
                "show my alarms",
                "what alarms do i have",
                "directions to the eiffel tower",
                "navigate",
                "find coffee near me",
                "how do i get to the station",
                "search the web for kotlin",
                "google cats",
                "play some jazz",
                "listen to rain",
                "open example.org",
                "example.org/path",
                "open a website",
                "take a photo",
                "record a video",
                "record a voice note",
                "start recording",
                "add dinner tomorrow at 8pm",
                "add an event",
                "call 555 0100",
                "call",
                "text 555 0100 running late",
                "send a text to 555 0100 hi",
                "turn on the flashlight",
                "torch off",
                "what's my battery",
                "battery",
                "how much battery is left",
                "open camera",
                "open",
                "open wifi settings",
                "settings",
                "what time is it",
                "what's the date today",
                "what day is it",
                "which android version is this",
                "search my notes for milk",
                "search for milk",
                "unread messages",
                "messages from sam",
                "what did sam say",
                "unread",
                "what's 18% of 240",
                "2+2",
                "5 miles in km",
                "how many days until christmas",
                "what date is 3 weeks from now",
                "when is halloween",
                "hii",
                "thanks",
                "what can you do",
                "what's my next meeting",
                "what's on my calendar tomorrow",
                "am i free on friday",
                "call sam lee",
                "text mom saying hi",
                "how many cups in a liter",
                "convert 212 f to celsius",
                "square root of 81",
                "search my phone for milk",
                "what's on my notes",
                "is my phone charged",
                "how full is my phone",
                "juice left on my phone",
                "how much power do i have left",
                "write me a poem about the sea",
                "tell me a joke",
                "make up a bedtime story about a dragon",
                "compose a haiku",
                "read me my unread messages",
                "look up dentist on my phone",
                "find sam in my contacts",
                "search spotify for jazz",
                "find milk",
                "search for battery",
                "find wifi settings",
                "search for milk for dinner",
                "search my phone",
                "search for",
                "find my notes",
                "find milk in my notes",
                "find battery level",
                "search google for kotlin",
                "search for kotlin on google",
                "find the dentist in my calendar",
                "summarize this",
                "summarize: the meeting moved. bring slides.",
                "tl;dr the meeting moved to friday",
                "give me the gist of this: we won",
                "summarize my unread messages",
                "summarize messages from sam",
                "summarize my unread",
                "summarize what sam said",
                "give me the gist of my notes",
                "give me the gist",
                "what's the short version",
                "email sam about the meeting tomorrow",
                "write an email to sam@example.com saying hi",
                "draft an email about the report to alex",
                "email to sam about lunch",
                "email about lunch to sam",
                "send an email about the report",
                "email",
                "draft a text to mom saying i'm late",
                "compose a message to sam",
                "write a text to 555 0100 saying hi",
                "reply to sam",
                "what should i reply to sam's last message",
                "suggest some replies for mom",
                "start the torch",
                "start camera",
                "start an email about lunch to sam",
                "email about lunch to say hi",
                "reply to sam saying ok",
                "answer sam",
                "answer sam saying ok",
                "answer whitney",
                "respond to sam",
                "email re lunch",
                "email re lunch to sam",
                "mail",
                "find milk in my apps",
                "find my phone",
                "where's my phone",
                "i lost my phone",
                "email 555 0100",
                "draft an email to 555 0100",
                "condense this article: we won",
                "summarize this article",
                "give me the gist of this report: we won",
                "record a voice memo",
                "what commands use",
                "what commands can i use",
                "call someone",
                "dial a number",
                "call anyone",
                "phone battery left",
                "phone info",
                "add an alarm for 7am",
                "add a timer for 5 minutes",
                "add a 10 minute timer",
                "schedule tomorrow",
                "schedule dinner tomorrow at 8pm",
                "what's new",
                "whats new",
                "anything new",
                "anything new from messages",
                "is there anything new from sam",
                "what's new in my shopping list app",
                "any updates from the notes app",
                "any news",
                "what did i miss",
                "what happened in messages",
                "who am i",
                "what's my name",
                "what's my number",
                "what is my phone number",
                "what's my email address",
                "who is my mom",
                "who's my brother",
                "tell me who my boss is",
                "remember that sam lee is my brother",
                "remember my office is 12 main st",
                "remember mom is jane doe",
                "my office is at 12 main st",
                "my name is alex",
                "call my mom",
                "directions to my office",
                "damn you are fast",
                "you process so fast",
                "good job veya",
                "that was quick",
                "you're useless",
                "that's not what i meant",
            )
        val ids =
            listOf(
                "device.battery",
                "device.torch.on",
                "device.torch.off",
                "device.info",
                "device.find",
                "time.now",
                "date.today",
                "app.open",
                "search.phone",
                "context.vocabulary",
                "context.vocabulary.messages",
                "command.timer",
                "command.alarm",
                "command.alarms",
                "command.map",
                "command.web",
                "command.play",
                "command.link",
                "command.photo",
                "command.video",
                "command.audio",
                "command.event",
                "command.call",
                "command.text",
                "math.calculate",
                "math.convert",
                "date.until",
                "date.which",
                "calendar.next",
                "talk.greeting",
                "talk.thanks",
                "talk.help",
                "calendar.day",
                "command.call.contact",
                "command.text.contact",
                "summary.text",
                "summary.context",
                "summary.context.messages",
                "compose.email",
                "compose.message",
                "compose.reply",
                "writer.answer",
                "context.signals",
                "me.name",
                "me.number",
                "me.email",
                "me.relation",
                "me.relation.save",
                "talk.compliment",
                "talk.complaint",
            )
        var matched = 0
        ids.forEach { id ->
            lexicon.phrases(id, lists).forEach { phrase ->
                sentences.forEach { text ->
                    if (phrase.pattern.matches(text)) {
                        matched++
                        assertTrue("$id ${phrase.pattern} rejected “$text”", phrase.mayMatch(text))
                    }
                }
            }
        }
        assertTrue(matched > sentences.size)
    }
}
