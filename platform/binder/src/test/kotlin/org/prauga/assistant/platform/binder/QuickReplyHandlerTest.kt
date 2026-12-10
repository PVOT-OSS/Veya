// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.binder

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.prauga.assistant.context.ContextEngine
import org.prauga.assistant.context.ContextGrant
import org.prauga.assistant.context.ContextItem
import org.prauga.assistant.context.ContextProvider
import org.prauga.assistant.context.ContextProviderDescriptor
import org.prauga.assistant.context.ContextQuery
import org.prauga.assistant.context.ContextSource
import org.prauga.assistant.context.ContextTypeInfo
import org.prauga.assistant.context.Sensitivity
import org.prauga.assistant.intent.IntentEngine
import org.prauga.assistant.intent.IntentOption
import org.prauga.assistant.intent.IntentOutcome
import org.prauga.assistant.intent.PlatformGate
import org.prauga.assistant.intent.Resolution
import org.prauga.assistant.intent.Utterance
import org.prauga.assistant.understanding.Lexicon
import org.prauga.assistant.understanding.Writer
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class QuickReplyHandlerTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val lexicon = Lexicon.english()
    private val grants = IntegrationGrants(context)
    private val engine = ContextEngine(grants)
    private val readiness =
        object : ContextReadiness {
            override fun anyEnabled() = true

            override suspend fun ensureConnected(timeoutMillis: Long) = Unit
        }
    private val source = ContextSource("org.prauga.messages", "Messages")
    private val items = mutableListOf<ContextItem>()
    private val now = 3 * HOUR

    private val chat = ContextSource("org.example.chat", "Chat")

    private fun message(
        who: String,
        text: String,
        at: Long,
        type: String = "message",
        from: ContextSource = source,
    ) = ContextItem("$who:$at", type, who, text, from, at, sensitivity = Sensitivity.SENSITIVE)

    private fun connect(
        vocabulary: List<ContextTypeInfo> = emptyList(),
        app: ContextSource = source,
    ) {
        grants.set(app.packageName, ContextGrant(true, Sensitivity.SENSITIVE))
        engine.register(
            object : ContextProvider {
                override val descriptor =
                    ContextProviderDescriptor(
                        "live:${app.packageName}",
                        app.packageName,
                        app.label,
                        setOf("message", "conversation", "note"),
                        Sensitivity.SENSITIVE,
                        vocabulary,
                    )

                override suspend fun query(query: ContextQuery): List<ContextItem> {
                    val text = query.text.orEmpty()
                    return items.filter {
                        (query.types.isEmpty() || it.type in query.types) &&
                            it.title.contains(text, ignoreCase = true)
                    }
                }
            },
        )
    }

    private fun intents(writer: Writer = Writer.None) =
        IntentEngine(
            listOf(
                QuickReplyHandler(
                    context,
                    lexicon,
                    engine,
                    readiness,
                    writer,
                    replyWith = { to, body ->
                        IntentOption(body, "text", mapOf("to" to to, "body" to body))
                    },
                    clock = { now },
                ),
            ),
            object : PlatformGate {
                override val sdkInt = 35

                override fun isGranted(permission: String) = true
            },
            Utterance.Fillers.of(lexicon),
        )

    private fun reply(text: String, writer: Writer = Writer.None): IntentOutcome = runBlocking {
        val candidate = (intents(writer).resolve(text) as Resolution.Matched).candidate
        candidate.handler.execute(candidate.match)
    }

    @Test
    fun understandsWaysToAskForAReply() {
        val engine = intents()
        listOf(
                "reply to Sam" to "Sam",
                "what should I reply to sam's last message" to "sam",
                "how do i respond to Sam Lee" to "Sam Lee",
                "suggest some replies for mom" to "mom",
            )
            .forEach { (text, to) ->
                val matched = engine.resolve(text) as Resolution.Matched
                assertEquals(text, to, matched.candidate.match.entities["to"])
            }
        val asked = engine.resolve("reply") as Resolution.MissingParameter
        assertEquals("Whose message should I reply to?", asked.parameter.question)
    }

    @Test
    fun offersRepliesToTheLatestMessageFromThatPerson() {
        items += message("Sam Lee", "Thanks for yesterday", 10)
        items += message("Sam Lee", "", 30, type = "conversation")
        items += message("Sam Lee", "Are you free for dinner tomorrow?", 20)
        items += message("Alex", "Hi there", 40)
        connect()
        val outcome = reply("reply to sam") as IntentOutcome.Choices
        assertEquals(
            "Sam Lee said “Are you free for dinner tomorrow?” (Messages, 2 h ago).",
            outcome.text,
        )
        assertEquals("Reply with:", outcome.question)
        assertEquals(
            listOf(
                "Sounds good, see you then!",
                "What time works for you?",
                "Sorry, I can't make it.",
            ),
            outcome.options.map { it.label },
        )
        assertEquals(
            mapOf("to" to "Sam Lee", "body" to "Sounds good, see you then!"),
            outcome.options[0].entities,
        )
    }

    private fun pick(option: IntentOption): IntentOutcome = runBlocking {
        val candidate =
            (intents().resolve(option.intentId, option.entities) as Resolution.Matched).candidate
        candidate.handler.execute(candidate.match)
    }

    @Test
    fun theNewestMessageWinsAcrossAppsOverAnOlderWordierOne() {
        items += message("Sam Lee", "Sam here, my number is 555 0101, call Sam", HOUR)
        items += message("Sam Lee", "Use my new number 555 0199", 2 * HOUR, from = chat)
        connect()
        connect(app = chat)
        val outcome = reply("reply to sam lee") as IntentOutcome.Choices
        assertEquals("Sam Lee said “Use my new number 555 0199” (Chat, 1 h ago).", outcome.text)
        assertEquals("Sam Lee", outcome.options[0].entities["to"])
    }

    @Test
    fun asksWhichSamWhenTwoPeopleFit() {
        items += message("Sam Lee", "Is the plumber coming today?", HOUR)
        items += message("Sam Park", "Running 10 minutes late", 2 * HOUR, from = chat)
        connect()
        connect(app = chat)
        val asked = reply("reply to sam") as IntentOutcome.Choices
        assertEquals("More than one “sam” wrote to you.", asked.text)
        assertEquals("Whose message should I reply to?", asked.question)
        assertEquals(
            listOf(
                "Sam Park: “Running 10 minutes late” (Chat, 1 h ago)",
                "Sam Lee: “Is the plumber coming today?” (Messages, 2 h ago)",
            ),
            asked.options.map { it.label },
        )
        val picked = pick(asked.options[1]) as IntentOutcome.Choices
        assertEquals(
            "Sam Lee said “Is the plumber coming today?” (Messages, 2 h ago).",
            picked.text,
        )
    }

    @Test
    fun aLongMessageIsCutShortInTheChoices() {
        val long = "Can you pick up the keys from the front desk before six, and the rest too"
        val emoji = "x".repeat(59) + "🍕🍕"
        items += message("Sam Lee", long, HOUR)
        items += message("Sam Park", emoji, 2 * HOUR)
        connect()
        val asked = reply("reply to sam") as IntentOutcome.Choices
        assertEquals(
            listOf(
                "Sam Park: “${"x".repeat(59)}…” (Messages, 1 h ago)",
                "Sam Lee: “Can you pick up the keys from the front desk before six, and…” " +
                    "(Messages, 2 h ago)",
            ),
            asked.options.map { it.label },
        )
        val picked = pick(asked.options[1]) as IntentOutcome.Choices
        assertEquals("Sam Lee said “$long” (Messages, 2 h ago).", picked.text)
    }

    @Test
    fun theMessagePickedIsTheOneRepliedToWhenTwoCameAtOnceInOneApp() {
        items += ContextItem("a", "message", "Sam Lee", "Meet at 3", source, HOUR)
        items += ContextItem("b", "message", "Sam Lee", "Meet at 4", source, HOUR)
        connect()
        val asked = reply("reply to Sam Lee") as IntentOutcome.Choices
        val second = asked.options.first { it.label.contains("Meet at 4") }
        val picked = pick(second) as IntentOutcome.Choices
        assertEquals("Sam Lee said “Meet at 4” (Messages, 2 h ago).", picked.text)
    }

    @Test
    fun anExactNameBeatsALongerOneThatContainsIt() {
        items += message("Sam", "See you at 6", HOUR)
        items += message("Sam Park", "Running late", 2 * HOUR)
        connect()
        val outcome = reply("reply to sam") as IntentOutcome.Choices
        assertEquals("Sam said “See you at 6” (Messages, 2 h ago).", outcome.text)
    }

    @Test
    fun twoAppsWithMessagesAtTheSameMomentAreAskedAbout() {
        items += message("Sam Lee", "Meet at 3", HOUR)
        items += message("Sam Lee", "Meet at 4", HOUR, from = chat)
        connect()
        connect(app = chat)
        val asked = reply("reply to Sam Lee") as IntentOutcome.Choices
        assertEquals(2, asked.options.size)
        val chatOption = asked.options.first { it.entities["from"] == chat.packageName }
        val picked = pick(chatOption) as IntentOutcome.Choices
        assertEquals("Sam Lee said “Meet at 4” (Chat, 2 h ago).", picked.text)
    }

    @Test
    fun onlyMessagesCountWhenTheAppSaysWhichItemsAreMessages() {
        items += message("Sam Lee", "Lunch?", 10)
        items += message("Sam Lee", "Buy Sam a gift", 50, type = "note")
        connect(
            listOf(
                ContextTypeInfo("message", "Messages", listOf("messages", "texts")),
                ContextTypeInfo("note", "Notes", listOf("notes")),
            ),
        )
        val outcome = reply("reply to sam") as IntentOutcome.Choices
        assertEquals("Sam Lee said “Lunch?” (Messages, 2 h ago).", outcome.text)
    }

    @Test
    fun picksRepliesByWhatTheMessageSays() {
        fun firstReplyTo(text: String): String {
            items.clear()
            items += message("Sam", text, 1)
            engine.invalidate("live:${source.packageName}")
            return (reply("reply to sam") as IntentOutcome.Choices).options[0].label
        }
        connect()
        assertEquals("You're welcome!", firstReplyTo("thank you so much"))
        assertEquals("No worries!", firstReplyTo("Sorry I'm running late"))
        assertEquals("Yes, sure!", firstReplyTo("Did you get the keys?"))
        assertEquals("Sounds good!", firstReplyTo("Dinner at mine tonight"))
        assertEquals("Hey! How are you?", firstReplyTo("hey"))
        assertEquals("Okay, thanks!", firstReplyTo("The parcel arrived"))
    }

    @Test
    fun aLoadedWriterSuggestsFirst() {
        items += message("Sam", "Lunch?", 1)
        connect()
        val writer =
            object : Writer {
                override val ready = true

                override suspend fun write(
                    task: Writer.Task,
                    input: String,
                    language: String,
                    maxWords: Int,
                ): String {
                    assertEquals(Writer.Task.REPLY, task)
                    assertEquals("Lunch?", input)
                    return "1. Yes, where?\n- \"Can't today\"\n"
                }
            }
        val outcome = reply("reply to sam", writer) as IntentOutcome.Choices
        assertEquals(
            listOf("Yes, where?", "Can't today", "Sounds good, see you then!"),
            outcome.options.map { it.label },
        )
    }

    @Test
    fun aNearMissSuggestsReplying() {
        val engine = intents()
        assertEquals(Resolution.NoMatch, engine.resolve("replly to sam"))
        assertEquals(
            listOf(QuickReplyHandler.ID),
            engine.suggest("replly to sam").map { it.match.intentId },
        )
    }

    @Test
    fun saysWhenThereIsNoMessage() {
        connect()
        val outcome = reply("reply to Bob") as IntentOutcome.Reply
        assertEquals("I didn't find a message from “Bob” in the apps you connected.", outcome.text)
        assertTrue(intents().resolve("reply to Bob") is Resolution.Matched)
    }

    @Test
    fun aReplyTheUserWordedIsTheOneOffered() {
        val matched = intents().resolve("Reply to Sam saying OK, see you!") as Resolution.Matched
        assertEquals(
            mapOf("to" to "Sam", "body" to "OK, see you!"),
            matched.candidate.match.entities,
        )
        items += message("Sam Lee", "Dinner at 8?", 10)
        connect()
        val outcome = reply("reply to sam that sounds good") as IntentOutcome.Choices
        assertEquals("Sam Lee said “Dinner at 8?” (Messages, 2 h ago).", outcome.text)
        assertEquals(
            listOf(mapOf("to" to "Sam Lee", "body" to "sounds good")),
            outcome.options.map { it.entities },
        )
        val unknown = reply("reply to Bob saying hi") as IntentOutcome.Choices
        assertEquals("I didn't find a message from “Bob” in the apps you connected.", unknown.text)
        assertEquals(
            listOf(mapOf("to" to "Bob", "body" to "hi")),
            unknown.options.map { it.entities },
        )
    }

    @Test
    fun answeringSomeoneWithoutToIsAReplyButAnsweringACallIsNot() {
        val engine = intents()
        listOf("answer Sam" to "Sam", "respond to sam" to "sam", "reply Sam Lee" to "Sam Lee")
            .forEach { (text, to) ->
                val matched = engine.resolve(text) as Resolution.Matched
                assertEquals(text, mapOf("to" to to), matched.candidate.match.entities)
            }
        val worded = engine.resolve("answer mom saying on my way") as Resolution.Matched
        assertEquals(mapOf("to" to "mom", "body" to "on my way"), worded.candidate.match.entities)
        listOf(
                "answer the call",
                "reply all",
                "answer my messages",
                "answer 42",
                "answer what is 2 plus 2",
                "answer who called",
            )
            .forEach { assertEquals(it, Resolution.NoMatch, engine.resolve(it)) }
    }

    private companion object {
        const val HOUR = 3_600_000L
    }

    @Test
    fun repliesToAMessageSharedFromAnotherAppOnceItKnowsWhoSentIt() {
        val engine = intents()
        val offered = engine.offers("Thanks for yesterday!").single()
        val asked =
            engine.resolve(offered.match.intentId, offered.match.entities)
                as Resolution.MissingParameter
        assertEquals("Whose message should I reply to?", asked.parameter.question)
        val outcome = runBlocking {
            val answered =
                engine.resolve(
                    offered.match.intentId,
                    offered.match.entities + (asked.parameter.name to "Sam"),
                ) as Resolution.Matched
            answered.candidate.handler.execute(answered.candidate.match)
        }
        val choices = outcome as IntentOutcome.Choices
        assertEquals(context.getString(R.string.reply_shared, "Sam"), choices.text)
        assertTrue(choices.options.isNotEmpty())
        assertTrue(choices.options.all { it.entities["to"] == "Sam" })
    }
}
