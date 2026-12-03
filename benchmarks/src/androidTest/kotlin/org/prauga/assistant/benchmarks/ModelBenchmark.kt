// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.benchmarks

import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.prauga.assistant.inference.litert.LiteRtEncoder
import org.prauga.assistant.inference.litert.UnderstandingModels
import org.prauga.assistant.intent.Utterance
import org.prauga.assistant.understanding.model.AppCard
import org.prauga.assistant.understanding.model.Encoding
import org.prauga.assistant.understanding.model.ModelAction
import org.prauga.assistant.understanding.model.ModelFiles
import org.prauga.assistant.understanding.model.ModelUnderstanding
import org.prauga.assistant.understanding.model.WordPiece

/**
 * Veya's understanding model on the phone's CPU, against [ACTIONS] cached actions. Needs a model
 * release pushed to [DIRECTORY] (`adb push <export>/. /data/local/tmp/veya-model/`); skipped
 * without one.
 */
@RunWith(AndroidJUnit4::class)
class ModelBenchmark {
    private val directory = File(DIRECTORY)

    private fun release(): ModelFiles {
        val sums = File(directory, ModelFiles.SUMS)
        assumeTrue("No model in $DIRECTORY", sums.isFile)
        return requireNotNull(ModelFiles.of(sums.readText())) { "Incomplete model release" }
    }

    @Test
    fun tokenize() {
        release()
        val tokenizer = WordPiece.fromJson(File(directory, ModelFiles.TOKENIZER).readText())
        val out = Encoding(REQUEST_LENGTH)
        Latency.measure("model.tokenize") { tokenizer.encode(REQUEST, out) }
    }

    @Test fun understandOneThread() = understand(threads = 1)

    @Test fun understandTwoThreads() = understand(threads = 2)

    @Test
    fun embedCard() {
        val files = release()
        val tokenizer = WordPiece.fromJson(File(directory, ModelFiles.TOKENIZER).readText())
        val encoder = LiteRtEncoder(map(files.request), map(files.action))
        val card = Encoding(encoder.cardLength)
        val embedding = FloatArray(encoder.dimension)
        tokenizer.encode(card(0), card)
        Latency.measure("model.card", iterations = CARD_ITERATIONS) {
            encoder.encodeAction(card.ids, card.mask, embedding)
        }
        encoder.close()
    }

    private fun understand(threads: Int) {
        release()
        val model = requireNotNull(UnderstandingModels.fromDirectory(directory, threads))
        fill(model)
        val asked = Utterance(REQUEST)
        val unrelated = Utterance(UNRELATED)
        Latency.measure("model.request.t$threads", iterations = ITERATIONS) {
            model.understand(asked)
        }
        Latency.measure("model.abstain.t$threads", iterations = ITERATIONS) {
            model.understand(unrelated)
        }
        model.close()
    }

    /** App cards up to [ACTIONS] actions in all; [DISTINCT] of them embedded, the rest repeats. */
    private fun fill(model: ModelUnderstanding) {
        val cards =
            List(ACTIONS - model.actionCount) { i ->
                AppCard(
                    ModelAction("app.action", setOf("subject"), mapOf("@action" to "a$i")),
                    card(i % DISTINCT),
                )
            }
        model.useAppCards(cards)
        check(model.actionCount == ACTIONS)
    }

    private fun card(i: Int) =
        "action: org.example.action$i\nsays: Example action $i\nslots: subject (text)\n" +
            "examples: do example $i with milk | example $i for tomorrow | run example $i"

    private fun map(name: String): ByteBuffer =
        File(directory, name).inputStream().channel.use {
            it.map(FileChannel.MapMode.READ_ONLY, 0, it.size())
        }

    private companion object {
        const val DIRECTORY = "/data/local/tmp/veya-model"
        const val ACTIONS = 1_000
        const val DISTINCT = 50
        const val REQUEST_LENGTH = 64
        const val ITERATIONS = 2_000
        const val CARD_ITERATIONS = 300
        const val REQUEST = "pls set a timer for 10 min"
        const val UNRELATED = "why do batteries wear out over the years and what can i do"
    }
}
