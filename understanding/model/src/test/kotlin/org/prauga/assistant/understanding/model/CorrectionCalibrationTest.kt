// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.understanding.model

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [CorrectionMemory.RECALL] against real request embeddings: the int8 encoder's outputs in the
 * decision goldens. Rephrasings of one request must recall each other; requests for different
 * actions, or for nothing, must not.
 */
class CorrectionCalibrationTest {
    private class Row(val text: String, val action: String, val embedding: FloatArray)

    private val rows =
        resource("decision-goldens.jsonl")
            .lines()
            .filter { it.isNotBlank() }
            .drop(1)
            .map { line ->
                val row = Json.obj(Json.parse(line), "row")
                val text = Json.string(row["text"], "text")
                val actions = Json.list(row["actions"], "actions").map { Json.string(it, "a") }
                Row(
                    text,
                    actions.singleOrNull() ?: "none: $text",
                    Json.list(row["embedding"], "embedding")
                        .map { Json.number(it, "value").toFloat() }
                        .toFloatArray(),
                )
            }

    @Test
    fun differentActionsStayApart() {
        for (a in rows.indices) for (b in a + 1 until rows.size) {
            if (rows[a].action == rows[b].action) continue
            val cosine = CorrectionMemory.dot(rows[a].embedding, rows[b].embedding)
            assertTrue(
                "${rows[a].text} / ${rows[b].text}: $cosine",
                cosine < CorrectionMemory.RECALL - MARGIN,
            )
        }
    }

    @Test
    fun rephrasingsRecallEachOther() {
        val timers = rows.filter { it.action == "command.timer" }
        assertTrue(timers.size >= 2)
        for (a in timers) for (b in timers) {
            val cosine = CorrectionMemory.dot(a.embedding, b.embedding)
            assertTrue("${a.text} / ${b.text}: $cosine", cosine >= CorrectionMemory.RECALL)
        }
    }

    private fun resource(name: String): String =
        requireNotNull(CorrectionCalibrationTest::class.java.getResource(name)) { "Missing $name" }
            .readText()

    private companion object {
        /** Room between the closest different actions and the threshold. */
        const val MARGIN = 0.035f
    }
}
