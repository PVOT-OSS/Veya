// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.platform.binder

import java.time.ZoneOffset
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Test
import org.prauga.assistant.understanding.Lexicon

/** The forms docs/actions.md of the SDK promises apps. */
class SlotValuesTest {
    private val now = ZonedDateTime.of(2026, 12, 30, 9, 0, 0, 0, ZoneOffset.UTC)
    private val values = SlotValues(Lexicon.english()) { now }

    @Test
    fun valuesReadAsTheSdkPromises() {
        assertEquals("2", values.read("number", "two"))
        assertEquals("2.5", values.read("number", "2.5"))
        assertEquals("1800", values.read("duration", "half an hour"))
        assertEquals("18:30", values.read("time", "6:30 pm"))
        assertEquals("2026-12-31T18:30", values.read("time", "tomorrow at 6:30 pm"))
        assertEquals("2026-12-31", values.read("date", "31 December"))
    }

    @Test
    fun wordsThatAreNotOneReadAsNothing() {
        assertEquals(null, values.read("number", "milk"))
        assertEquals(null, values.read("date", "someday"))
        assertEquals(null, values.read("text", "two"))
    }
}
