// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.capabilities.commands

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import java.time.ZoneOffset
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.prauga.assistant.intent.IntentEngine
import org.prauga.assistant.intent.PlatformGate
import org.prauga.assistant.intent.Resolution
import org.prauga.assistant.intent.Utterance
import org.prauga.assistant.platform.android.DeviceHandlers
import org.prauga.assistant.understanding.Lexicon
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ReferencedDetailsTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val lexicon = Lexicon.english()
    private val now = ZonedDateTime.of(2026, 11, 24, 10, 15, 0, 0, ZoneOffset.UTC)
    private val engine =
        IntentEngine(
            DeviceHandlers.create(context, lexicon, calendar = { _, _ -> emptyList() }) +
                CapabilityCommands.create(context, lexicon, { now }, { emptyList() }),
            object : PlatformGate {
                override val sdkInt = 35

                override fun isGranted(permission: String) = true
            },
            Utterance.Fillers.of(lexicon),
        )

    private fun read(text: String): Pair<String, List<String>> {
        val match =
            when (val resolution = engine.resolve(text, consult = false)) {
                is Resolution.Matched -> resolution.candidate.match
                is Resolution.NeedsPermission -> resolution.candidate.match
                else -> error("$text: $resolution")
            }
        return match.intentId to match.entities.values.toList()
    }

    @Test
    fun aReferenceIsOneDetailThatItsValueCanReplace() {
        assertEquals(
            "command.map" to listOf("the place Sam sent yesterday"),
            read("navigate to the place Sam sent yesterday"),
        )
        assertEquals("command.map", read("navigate to 221B Baker Street").first)
        assertEquals(
            "command.call.contact" to listOf("the number Sam sent"),
            read("call the number Sam sent"),
        )
        assertEquals("command.call", read("call +1 555 010 1234").first)
    }
}
