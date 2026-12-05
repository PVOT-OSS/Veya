// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.android.handlers

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.prauga.assistant.intent.IntentMatch
import org.prauga.assistant.intent.IntentOutcome
import org.prauga.assistant.intent.Utterance
import org.prauga.assistant.platform.android.R
import org.prauga.assistant.understanding.Lexicon
import org.prauga.assistant.understanding.Writer
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WriterAnswerHandlerTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val lexicon = Lexicon.english()

    private class FakeWriter(private val text: String?) : Writer {
        override val ready = true
        var task: Writer.Task? = null
        var input: String? = null

        override suspend fun write(
            task: Writer.Task,
            input: String,
            language: String,
            maxWords: Int,
        ): String? {
            this.task = task
            this.input = input
            return text
        }
    }

    private fun match(text: String) =
        IntentMatch(WriterAnswerHandler.ID, 1f, mapOf(WriterAnswerHandler.SUBJECT to text))

    @Test
    fun handsTheWholeRequestToTheWriter() = runBlocking {
        val writer = FakeWriter("Waves fold over stone.")
        val handler = WriterAnswerHandler(context, lexicon, writer)
        val found = handler.match(Utterance("Write me a poem about the sea"))
        assertEquals(
            "write me a poem about the sea",
            found?.entities?.get(WriterAnswerHandler.SUBJECT),
        )
        val outcome = handler.execute(match("Write me a poem about the sea"))
        assertEquals(Writer.Task.ANSWER, writer.task)
        assertEquals("Write me a poem about the sea", writer.input)
        assertTrue((outcome as IntentOutcome.Reply).text.startsWith("Waves fold over stone."))
    }

    @Test
    fun saysHowToAddAWriterWhenThereIsNone() = runBlocking {
        val outcome = WriterAnswerHandler(context, lexicon, Writer.None).execute(match("a joke"))
        assertEquals(
            context.getString(R.string.writer_missing),
            (outcome as IntentOutcome.Reply).text,
        )
    }

    @Test
    fun failsHonestlyWhenTheWriterWritesNothing() = runBlocking {
        val handler = WriterAnswerHandler(context, lexicon, FakeWriter(null))
        val outcome = handler.execute(match("a joke"))
        assertEquals(
            context.getString(R.string.writer_failed),
            (outcome as IntentOutcome.Failed).text,
        )
    }
}
