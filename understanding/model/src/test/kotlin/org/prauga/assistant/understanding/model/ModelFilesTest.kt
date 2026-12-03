// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.understanding.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ModelFilesTest {
    private val sums =
        """
        ${"a".repeat(64)}  veya-request-0.1.0-proto.tflite
        ${"b".repeat(64)}  veya-action-0.1.0-proto.tflite
        ${"c".repeat(64)}  tokenizer.json
        ${"d".repeat(64)}  actions.json
        ${"e".repeat(64)} *labels.json
        """
            .trimIndent()

    @Test
    fun findsTheEncodersOfARelease() {
        assertEquals(
            ModelFiles("veya-request-0.1.0-proto.tflite", "veya-action-0.1.0-proto.tflite"),
            ModelFiles.of(sums),
        )
        assertEquals("e".repeat(64), ModelFiles.checksums(sums)["labels.json"])
    }

    @Test
    fun aReleaseWithoutAnEncoderOrItsFilesIsNone() {
        assertNull(ModelFiles.of(sums.lines().drop(1).joinToString("\n")))
        assertNull(ModelFiles.of(sums.lines().dropLast(1).joinToString("\n")))
        val floatOnly = sums.replace("proto.tflite", "proto-float.tflite")
        assertNull(ModelFiles.of(floatOnly))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsAMalformedLine() {
        ModelFiles.checksums("not a checksum line")
    }
}
