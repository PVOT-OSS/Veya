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
import org.prauga.assistant.intent.IntentEngine
import org.prauga.assistant.intent.IntentOutcome
import org.prauga.assistant.intent.PlatformGate
import org.prauga.assistant.intent.Resolution
import org.prauga.assistant.intent.Utterance
import org.prauga.assistant.understanding.Lexicon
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
    private val intents =
        IntentEngine(
            ContextHandlers.create(context, lexicon, engine, readiness, vocabulary, grants),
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
    }

    @Test
    fun asksForTheTextWhenNoneFollows() {
        val resolution = intents.resolve("summarize this")
        assertTrue(resolution is Resolution.MissingParameter)
        assertEquals(
            context.getString(R.string.summary_question),
            (resolution as Resolution.MissingParameter).parameter.question,
        )
        assertTrue(intents.resolve("give me the gist") !is Resolution.Matched)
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
}
