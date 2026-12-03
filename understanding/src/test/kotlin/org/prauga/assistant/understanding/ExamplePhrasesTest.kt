// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.understanding

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ExamplePhrasesTest {
    @Test
    fun namesTheSlotsInOrder() {
        assertEquals(listOf("count", "item"), ExamplePhrases.slotsIn("put {count} {item} on it"))
        assertEquals(emptyList<String>(), ExamplePhrases.slotsIn("new note"))
    }

    @Test
    fun rejectsExamplesThatAreNotUsable() {
        assertNull(ExamplePhrases.slotsIn("{item} and {item}"))
        assertNull(ExamplePhrases.slotsIn("{item}"))
        assertNull(ExamplePhrases.slotsIn("add {Item}"))
        assertNull(ExamplePhrases.slotsIn("add {item"))
    }
}
