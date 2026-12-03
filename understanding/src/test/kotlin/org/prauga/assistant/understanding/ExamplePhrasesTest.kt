// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.understanding

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExamplePhrasesTest {
    @Test
    fun namesTheSlotsInOrder() {
        assertEquals(listOf("count", "item"), ExamplePhrases.slotsIn("put {count} {item} on it"))
        assertEquals(emptyList<String>(), ExamplePhrases.slotsIn("new note"))
    }

    @Test
    fun compilesLikeALexiconPhrase() {
        val phrase = ExamplePhrases.compile("Add {item} to my list.", 0.6f, ::normalize)
        val found = phrase?.pattern?.matchEntire("add oat milk to my list")
        assertEquals("oat milk", found?.groups?.get("item")?.value)
        assertEquals(listOf("item"), phrase?.slots)
        assertEquals(listOf(listOf("add"), listOf("to my list")), phrase?.required)
        assertNull(phrase?.pattern?.matchEntire("add milk to my lists"))
    }

    @Test
    fun theExampleIsReadLiterally() {
        val phrase = ExamplePhrases.compile("is 2+2 (really) {answer}?", 0.6f, ::normalize)
        assertTrue(phrase?.pattern?.matches("is 2+2 (really) four") == true)
        assertTrue(phrase?.pattern?.matches("is 22 really four") == false)
    }

    @Test
    fun rejectsExamplesThatAreNotUsable() {
        assertNull(ExamplePhrases.slotsIn("{item} and {item}"))
        assertNull(ExamplePhrases.slotsIn("{item}"))
        assertNull(ExamplePhrases.slotsIn("add {Item}"))
        assertNull(ExamplePhrases.slotsIn("add {item"))
        assertNull(ExamplePhrases.compile("{item}", 0.6f, ::normalize))
    }

    /** Lowercase and drop closing punctuation, like requests are normalized. */
    private fun normalize(text: String) = text.lowercase().trimEnd('.', '?')
}
