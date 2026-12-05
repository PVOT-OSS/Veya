// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.speech

import org.junit.Assert.assertEquals
import org.junit.Test

class SpeakRepliesTest {
    @Test
    fun eachSettingSpeaksForTheRightTurns() {
        val spoken =
            SpeakReplies.entries.associateWith { mode ->
                listOf(mode.speaks(true), mode.speaks(false))
            }
        assertEquals(
            mapOf(
                SpeakReplies.ALWAYS to listOf(true, true),
                SpeakReplies.AFTER_VOICE to listOf(true, false),
                SpeakReplies.NEVER to listOf(false, false),
            ),
            spoken,
        )
    }
}
