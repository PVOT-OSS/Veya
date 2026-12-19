// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.understanding.model

import java.io.File
import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.prauga.assistant.intent.Utterance
import org.prauga.assistant.intent.Verdict

/**
 * The whole decision on the JVM, from the release's own `tokenizer.json`, `labels.json` and
 * `actions.json` to the verdict, against what the model repository decides for the same encoder
 * outputs (`tools/decision_goldens.py`, which runs the int8 request encoder on LiteRT). Only the
 * encoder is replayed, since LiteRT has no desktop library. Needs that release beside this checkout
 * (a `Veya-model` directory in a parent directory, or `VEYA_MODEL_DIR`); skipped without it, or
 * when it is another release than the goldens were made from.
 */
class DecisionGoldenTest {
    /** Gives back what the request encoder gave the model repository for [row]'s text. */
    private class Replay(override val dimension: Int, override val tags: Int) : Encoder {
        override val requestLength = REQUEST_LENGTH
        override val cardLength = CARD_LENGTH
        var row: Row? = null

        override fun encodeRequest(
            ids: IntArray,
            mask: IntArray,
            embedding: FloatArray,
            slotLogits: FloatArray,
        ): Float {
            val row = requireNotNull(row)
            assertEquals(row.text, row.ids, ids.take(row.ids.size))
            row.embedding.copyInto(embedding)
            slotLogits.fill(0f)
            row.tags.forEachIndexed { i, tag -> slotLogits[i * tags + tag] = 1f }
            return 0f
        }

        override fun encodeAction(ids: IntArray, mask: IntArray, embedding: FloatArray) =
            throw AssertionError("No app cards here")

        override fun close() = Unit
    }

    private class Row(
        val text: String,
        val ids: List<Int>,
        val embedding: FloatArray,
        val tags: List<Int>,
        val expected: Verdict,
    )

    @Test
    fun decidesLikeTheModelRepository() {
        val lines = resource("decision-goldens.jsonl").lines().filter { it.isNotBlank() }
        val release = release(Json.obj(Json.obj(Json.parse(lines[0]), "head")["release"], "pins"))
        assumeTrue("No matching Veya-model release beside this checkout", release != null)
        val directory = requireNotNull(release)
        val rows = lines.drop(1).map(::row)
        val labels = File(directory, ModelFiles.LABELS).readText()
        val tagCount = Labels.fromJson(labels).tags.size
        val encoder = Replay(rows.first().embedding.size, tagCount)
        val model =
            ModelUnderstanding.load(
                File(directory, ModelFiles.TOKENIZER).readText(),
                labels,
                File(directory, ModelFiles.ACTIONS).readText(),
                encoder,
            )
        for (row in rows) {
            val utterance = Utterance(row.text)
            assertEquals("normalised already", row.text, utterance.normalized)
            encoder.row = row
            assertEquals(row.text, row.expected, model.understand(utterance).withoutConfidence())
        }
    }

    /**
     * The model's own decision: Veya's confirmation of a guess that sends or changes something (one
     * option to confirm) is its policy on top, so it reads as the act it confirms.
     */
    private fun Verdict.withoutConfidence(): Verdict =
        when (this) {
            is Verdict.Act -> copy(confidence = 0f)
            is Verdict.Ask ->
                if (confirm && options.size == 1) options.single().copy(confidence = 0f)
                else Verdict.Ask(options.map { it.copy(confidence = 0f) })
            Verdict.Abstain -> this
        }

    private fun row(line: String): Row {
        val row = Json.obj(Json.parse(line), "row")
        val actions = Json.list(row["actions"], "actions").map { Json.string(it, "action") }
        val slots =
            Json.list(row["slots"], "slots").map { found ->
                Json.obj(found, "slots").mapValues { Json.string(it.value, "slot value") }
            }
        val acts = actions.zip(slots) { action, entities -> Verdict.Act(action, 0f, entities) }
        return Row(
            text = Json.string(row["text"], "text"),
            ids = ints(row["ids"]),
            embedding =
                Json.list(row["embedding"], "embedding")
                    .map { Json.number(it, "value").toFloat() }
                    .toFloatArray(),
            tags = ints(row["tags"]),
            expected =
                when (Json.string(row["outcome"], "outcome")) {
                    ACT -> acts.single()
                    ASK -> Verdict.Ask(acts)
                    else -> Verdict.Abstain
                },
        )
    }

    /** The Veya-model release whose files have the SHA-256 [pins] names, if one is at hand. */
    private fun release(pins: Map<String, Any?>): File? {
        val candidates =
            listOfNotNull(System.getenv(MODEL_DIR)?.let(::File)) +
                generateSequence(File("").absoluteFile) { it.parentFile }
                    .flatMap { File(it, RELEASES).listFiles().orEmpty().asSequence() }
                    .toList()
        return candidates.firstOrNull { directory ->
            pins.all { (name, sum) ->
                val file = File(directory, name)
                file.isFile && sha256(file) == sum
            }
        }
    }

    private fun sha256(file: File): String =
        MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") {
            "%02x".format(it)
        }

    private fun ints(value: Any?): List<Int> =
        Json.list(value, "ints").map { Json.number(it, "int").toInt() }

    private fun resource(name: String): String =
        requireNotNull(DecisionGoldenTest::class.java.getResource(name)) { "Missing $name" }
            .readText()

    private companion object {
        const val REQUEST_LENGTH = 64
        const val CARD_LENGTH = 128
        const val MODEL_DIR = "VEYA_MODEL_DIR"
        const val RELEASES = "Veya-model/models"
        const val ACT = "act"
        const val ASK = "ask"
    }
}
