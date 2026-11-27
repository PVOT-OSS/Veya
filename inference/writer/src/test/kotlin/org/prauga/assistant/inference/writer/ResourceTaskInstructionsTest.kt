// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.inference.writer

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.prauga.assistant.understanding.Writer
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ResourceTaskInstructionsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val instructions = ResourceTaskInstructions(context)

    @Test
    fun everyTaskHasItsOwnInstructionWithTheLimitAndLanguage() {
        val texts = Writer.Task.entries.map { instructions.of(it, "de", 40) }
        assertEquals(texts.size, texts.toSet().size)
        for (text in texts) {
            assertTrue(text, "40" in text)
            assertTrue(text, "German" in text)
        }
    }
}
