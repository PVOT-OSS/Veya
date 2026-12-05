// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.understanding.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ModelFilesTest {
    private val sums =
        """
        ${"a".repeat(64)}  veya-encoders-0.2.0-p21.tflite
        ${"b".repeat(64)}  veya-encoders-0.2.0-p21-float.tflite
        ${"c".repeat(64)}  tokenizer.json
        ${"d".repeat(64)}  actions.json
        ${"e".repeat(64)} *labels.json
        """
            .trimIndent()

    @Test
    fun findsTheEncodersOfARelease() {
        assertEquals(ModelFiles("veya-encoders-0.2.0-p21.tflite"), ModelFiles.of(sums))
        assertEquals("e".repeat(64), ModelFiles.checksums(sums)["labels.json"])
    }

    @Test
    fun aReleaseWithoutAnEncoderOrItsFilesIsNone() {
        assertNull(ModelFiles.of(sums.lines().drop(1).joinToString("\n")))
        assertNull(ModelFiles.of(sums.lines().dropLast(1).joinToString("\n")))
        val twoModels = sums.replace("-float.tflite", "-copy.tflite")
        assertNull(ModelFiles.of(twoModels))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsAMalformedLine() {
        ModelFiles.checksums("not a checksum line")
    }
}
