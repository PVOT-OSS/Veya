// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.binder

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.prauga.assistant.context.ContextEngine
import org.prauga.assistant.context.ContextFlagInfo
import org.prauga.assistant.context.ContextGrant
import org.prauga.assistant.context.ContextItem
import org.prauga.assistant.context.ContextProvider
import org.prauga.assistant.context.ContextProviderDescriptor
import org.prauga.assistant.context.ContextQuery
import org.prauga.assistant.context.ContextSource
import org.prauga.assistant.context.ContextTypeInfo
import org.prauga.assistant.context.Sensitivity
import org.prauga.assistant.intent.IntentEngine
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
class SummaryHandlersTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val lexicon = Lexicon.english()
    private val grants = IntegrationGrants(context)
    private val vocabulary = VocabularyStore(context)
    private val engine = ContextEngine(grants)
    private val readiness =
        object : ContextReadiness {
            override fun anyEnabled() = true

            override suspend fun ensureConnected(timeoutMillis: Long) = Unit
        }
    private val writer =
        object : Writer {
            override var ready = false
            var answer: String? = null
            val inputs = mutableListOf<String>()

            override suspend fun write(
                task: Writer.Task,
                input: String,
                language: String,
                maxWords: Int,
            ): String? {
                assertEquals(Writer.Task.SUMMARIZE, task)
                inputs += input
                return answer
            }
        }
    private val intents =
        IntentEngine(
            ContextHandlers.create(
                context,
                lexicon,
                engine,
                readiness,
                vocabulary,
                grants,
                writer,
                clock = { 10L + 2 * 3_600_000L },
            ),
            object : PlatformGate {
                override val sdkInt = 35

                override fun isGranted(permission: String) = true
            },
            Utterance.Fillers.of(lexicon),
        )

    private val article =
        "The city council approved the new park budget on Monday. " +
            "The budget gives the park a playground, a pond and new trees. " +
            "Several residents spoke at the meeting. " +
            "It rained all afternoon. " +
            "Council members said the park budget will be reviewed again next year. " +
            "Work on the park starts in spring."

    private val queries = mutableListOf<ContextQuery>()
    private val messagesSource = ContextSource("org.prauga.messages", "Messages")
    private val messageType =
        ContextTypeInfo(
            "message",
            "Messages",
            listOf("messages", "texts", "message"),
            listOf(ContextFlagInfo("unread", listOf("unread", "new"))),
        )

    private fun message(id: String, who: String, text: String, isUnread: Boolean) =
        ContextItem(
            id,
            "message",
            who,
            text,
            messagesSource,
            10L,
            sensitivity = Sensitivity.SENSITIVE,
            metadata = mapOf("unread" to isUnread.toString()),
        )

    private val messages =
        listOf(
            message("m1", "Sam", "Dinner at 8? I booked the Italian place on Main Street.", true),
            message("m2", "Alex", "The package arrives tomorrow.", false),
            message("m3", "Sam", "Dinner moved to 9. The Italian place was full at 8.", true),
            message("m4", "Mia", "Happy birthday!", true),
            message("m5", "Lee", "Can you send the slides? The meeting starts at 10.", true),
            message("m6", "Sam", "Bring wine to dinner.", true),
        )

    private fun connectMessages(items: List<ContextItem> = messages) {
        val provider =
            object : ContextProvider {
                override val descriptor =
                    ContextProviderDescriptor(
                        "live:org.prauga.messages",
                        "org.prauga.messages",
                        "Messages",
                        setOf("message"),
                        Sensitivity.SENSITIVE,
                        listOf(messageType),
                    )

                override suspend fun query(query: ContextQuery): List<ContextItem> {
                    queries += query
                    val words = query.text?.split(' ')?.filter { it.isNotBlank() }.orEmpty()
                    return items.filter { item ->
                        words.isEmpty() ||
                            words.any {
                                item.title.contains(it, true) || item.content.contains(it, true)
                            }
                    }
                }
            }
        grants.set("org.prauga.messages", ContextGrant(true, Sensitivity.SENSITIVE))
        vocabulary.put(AppVocabulary("org.prauga.messages", "Messages", listOf(messageType)))
        engine.register(provider)
    }

    private fun lines(text: String) = text.lines().drop(1)

    private fun resolve(text: String) = (intents.resolve(text) as? Resolution.Matched)?.candidate

    private fun reply(text: String): String = runBlocking {
        val candidate = checkNotNull(resolve(text)) { "No match for \"$text\"" }
        (candidate.handler.execute(candidate.match) as IntentOutcome.Reply).text
    }

    @Test
    fun summarizesPastedTextAsTyped() {
        val summary = reply("Summarize: $article")
        assertTrue(summary, summary.startsWith(context.getString(R.string.summary_text, "")))
        assertTrue(summary, summary.contains("The city council approved the new park budget"))
        assertTrue(summary, !summary.contains("rained"))
    }

    @Test
    fun understandsOtherWaysToAsk() {
        listOf("tl;dr $article", "Give me the gist of this: $article", "hey veya, sum up $article")
            .forEach { text ->
                assertEquals(SummarizeTextHandler.ID, resolve(text)?.match?.intentId)
                assertEquals(reply("summarize $article"), reply(text))
            }
    }

    @Test
    fun keepsTheTextsOwnWordsAndLines() {
        val match = checkNotNull(resolve("please summarize this:\nPlease Call Sam.\nCan you?"))
        assertEquals("Please Call Sam.\nCan you?", match.match.entities["text"])
        val pasted = checkNotNull(resolve("summarize this\nThis year we grew. That helped."))
        assertEquals("This year we grew. That helped.", pasted.match.entities["text"])
        val forMe = checkNotNull(resolve("sum up for me the following: A. B. C."))
        assertEquals("A. B. C.", forMe.match.entities["text"])
    }

    @Test
    fun whatThePastedTextIsIsNotPartOfIt() {
        listOf(
                "condense this article: A. B. C." to "A. B. C.",
                "Summarize the email: Lunch moved." to "Lunch moved.",
                "give me the gist of this report: We won." to "We won.",
                "summarize: Article one was passed." to "Article one was passed.",
            )
            .forEach { (text, pasted) ->
                assertEquals(text, pasted, checkNotNull(resolve(text)).match.entities["text"])
            }
        assertTrue(intents.resolve("summarize this article") is Resolution.MissingParameter)
    }

    @Test
    fun asksForTheTextWhenNoneFollows() {
        val resolution = intents.resolve("summarize this")
        assertTrue(resolution is Resolution.MissingParameter)
        assertEquals(
            context.getString(R.string.summary_question),
            (resolution as Resolution.MissingParameter).parameter.question,
        )
        listOf("give me the gist", "what's the short version", "tl;dr").forEach {
            assertTrue(it, intents.resolve(it) is Resolution.MissingParameter)
        }
    }

    @Test
    fun suggestsSummarizingWhenTheVerbIsMisspelled() {
        assertEquals(Resolution.NoMatch, intents.resolve("sumarize"))
        assertEquals(
            SummarizeTextHandler.ID,
            intents.suggest("sumarize").firstOrNull()?.handler?.descriptor?.id,
        )
        assertTrue(intents.suggest("what is the capital of france").isEmpty())
    }

    @Test
    fun saysWhenThereIsNothingToCut() {
        assertEquals(
            context.getString(R.string.summary_too_short),
            reply("summarize the meeting moved to friday"),
        )
    }

    @Test
    fun findsTheTextInWhatWasTyped() {
        assertEquals(
            "Body text",
            SummarizeTextHandler.original("TL;DR: Body text", "tl;dr: body text", 7),
        )
        assertEquals(
            "x",
            SummarizeTextHandler.original("what’s the gist of x", "what's the gist of x", 19),
        )
        assertNull(SummarizeTextHandler.original("other", "summarize x", 10))
    }

    @Test
    fun summarizesWhatAConnectedAppShares() {
        connectMessages()
        assertEquals(
            SummarizeContextHandler.ID,
            resolve("summarize my unread messages")?.match?.intentId,
        )
        val summary = reply("summarize my unread messages")
        assertTrue(
            summary,
            summary.startsWith(
                context.resources.getQuantityString(R.plurals.summary_items_header, 5, 5),
            ),
        )
        assertTrue(summary, !summary.contains("Alex"))
        assertTrue(summary, lines(summary).size in 1..5)
        assertTrue(summary, lines(summary).all { it.endsWith("(Messages, 2 h ago)") })
        assertEquals(setOf("message"), queries.last().types)
    }

    @Test
    fun summarizesWhatSomeoneSaid() {
        connectMessages()
        val summary = reply("summarize messages from sam")
        assertEquals("sam", queries.last().text)
        assertTrue(summary, lines(summary).all { it.startsWith("• Sam: ") })
        reply("summarize what sam said")
        assertEquals("sam", queries.last().text)
        assertEquals(setOf("message"), queries.last().types)
        assertEquals(SummarizeContextHandler.ID, resolve("tl;dr my unread")?.match?.intentId)
        assertEquals(
            SummarizeTextHandler.ID,
            resolve("summarize the text of this letter: $article")?.match?.intentId,
        )
    }

    @Test
    fun suggestsSummarizingAppDataWhenWordsAreMisspelled() {
        assertTrue(
            intents.suggest("sumarize my unred mesages").none {
                it.handler.descriptor.id == SummarizeContextHandler.ID
            },
        )
        connectMessages()
        assertEquals(Resolution.NoMatch, intents.resolve("sumarize my unred mesages"))
        assertTrue(
            intents.suggest("sumarize my unred mesages").any {
                it.handler.descriptor.id == SummarizeContextHandler.ID
            },
        )
    }

    @Test
    fun keepsShortListsWhole() {
        connectMessages(listOf(messages[1], messages[3]))
        val summary = reply("summarize my messages")
        assertEquals(
            listOf(
                context.getString(
                    R.string.context_result_line_text,
                    "Alex",
                    "The package arrives tomorrow.",
                    "Messages, 2 h ago",
                ),
                context.getString(
                    R.string.context_result_line_text,
                    "Mia",
                    "Happy birthday!",
                    "Messages, 2 h ago",
                ),
            ),
            lines(summary),
        )
    }

    @Test
    fun respectsGrantsAndSensitivity() {
        connectMessages()
        grants.set("org.prauga.messages", ContextGrant(true, Sensitivity.PERSONAL))
        assertEquals(
            context.getString(R.string.context_nothing_of, "unread messages"),
            reply("summarize my unread messages"),
        )
        grants.set("org.prauga.messages", ContextGrant(false, Sensitivity.SENSITIVE))
        assertEquals(
            SummarizeTextHandler.ID,
            resolve("summarize my unread messages")?.match?.intentId,
        )
        assertEquals(
            context.getString(R.string.summary_too_short),
            reply("summarize my unread messages"),
        )
    }

    @Test
    fun letsTheOnDeviceWriterSummarizeWhenItIsReady() {
        writer.ready = true
        writer.answer = "The park gets a budget."
        assertEquals(
            context.getString(R.string.summary_text, "The park gets a budget."),
            reply("summarize $article"),
        )
        assertEquals(article, writer.inputs.last())
        connectMessages()
        writer.answer = "Sam moved dinner to 9."
        val summary = reply("summarize messages from sam")
        assertTrue(summary, summary.endsWith("\nSam moved dinner to 9."))
        assertTrue(writer.inputs.last(), writer.inputs.last().contains("Bring wine to dinner."))
    }

    @Test
    fun letsTheWriterShortenLongTextWithoutFullStops() {
        val dictated =
            List(12) { "we talked about the park budget and the new trees" }
                .joinToString(" and then ")
        assertEquals(context.getString(R.string.summary_too_short), reply("summarize $dictated"))
        writer.ready = true
        writer.answer = "The park budget and trees."
        assertEquals(
            context.getString(R.string.summary_text, "The park budget and trees."),
            reply("summarize $dictated"),
        )
    }

    @Test
    fun fallsBackWhenTheWriterHasNothing() {
        val extractive = reply("summarize $article")
        writer.ready = true
        writer.answer = "  "
        assertEquals(extractive, reply("summarize $article"))
        writer.answer = "ignored"
        val asked = writer.inputs.size
        assertEquals(context.getString(R.string.summary_too_short), reply("summarize hi there"))
        assertEquals(asked, writer.inputs.size)
    }

    @Test
    fun summarisesTextSharedFromAnotherAppAsItIs() {
        val offered = intents.offers(article).first { it.match.intentId == "summary.text" }
        assertEquals(article, offered.match.entities["text"])
        val outcome = runBlocking { offered.handler.execute(offered.match) }
        assertEquals(reply("summarize $article"), (outcome as IntentOutcome.Reply).text)
    }
}
