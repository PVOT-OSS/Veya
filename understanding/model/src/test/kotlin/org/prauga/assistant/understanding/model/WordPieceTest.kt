// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.understanding.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WordPieceTest {
    private val tokenizer = WordPiece.fromJson(resource("tokenizer.json"))

    /** Golden files from `tools/tokenizer_goldens.py`, which runs the model's own tokenizer. */
    @Test
    fun matchesTheModelsTokenizerOnEveryGoldenText() {
        val encodings = HashMap<Int, Encoding>()
        val lines = resource("tokenizer-goldens.jsonl").lines().filter { it.isNotBlank() }
        assertTrue(lines.size > 300)
        for (line in lines) {
            val row = Json.obj(Json.parse(line), "row")
            val text = Json.string(row["text"], "text")
            val length = Json.number(row["length"], "length").toInt()
            val out = encodings.getOrPut(length) { Encoding(length) }
            tokenizer.encode(text, out)
            val ids = ints(row["ids"])
            val label = "\"$text\""
            assertEquals(label, ids.size, out.size)
            assertEquals(label, ids + IntArray(length - ids.size).toList(), out.ids.toList())
            assertEquals(label, List(length) { if (it < ids.size) 1 else 0 }, out.mask.toList())
            assertEquals(label, padded(ints(row["starts"]), length), out.starts.toList())
            assertEquals(label, padded(ints(row["ends"]), length), out.ends.toList())
        }
    }

    @Test
    fun aLongerTextGrowsTheScratchSpaceOnce() {
        val out = Encoding(64)
        tokenizer.encode("x".repeat(1_000), out)
        val scratch = out.chars
        tokenizer.encode("set a timer", out)
        tokenizer.encode("y".repeat(1_000), out)
        assertTrue(scratch === out.chars)
        assertEquals(3, out.size)
    }

    @Test
    fun keepsTheClosingSeparatorWhenTruncating() {
        val out = Encoding(4)
        tokenizer.encode("set a timer for ten minutes", out)
        assertEquals(4, out.size)
        assertEquals(listOf(1, 1, 1, 1), out.mask.toList())
        assertEquals(3, out.ids[3])
    }

    private fun ints(value: Any?): List<Int> =
        Json.list(value, "ints").map { Json.number(it, "int").toInt() }

    private fun padded(values: List<Int>, length: Int): List<Int> =
        values + List(length - values.size) { 0 }

    private fun resource(name: String): String =
        requireNotNull(WordPieceTest::class.java.getResource(name)) { "Missing $name" }.readText()
}
