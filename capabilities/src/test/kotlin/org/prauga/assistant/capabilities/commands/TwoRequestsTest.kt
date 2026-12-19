// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.capabilities.commands

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import java.time.ZoneOffset
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.prauga.assistant.intent.IntentEngine
import org.prauga.assistant.intent.Joiners
import org.prauga.assistant.intent.PlatformGate
import org.prauga.assistant.intent.Utterance
import org.prauga.assistant.intent.split
import org.prauga.assistant.platform.android.DeviceHandlers
import org.prauga.assistant.understanding.Lexicon
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TwoRequestsTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val lexicon = Lexicon.english()
    private val now = ZonedDateTime.of(2026, 11, 24, 10, 15, 0, 0, ZoneOffset.UTC)
    private val gate =
        object : PlatformGate {
            override val sdkInt = 35

            override fun isGranted(permission: String) = true
        }
    private val people =
        listOf(
            ContactPhone(1, "Mom", "+15550200", primary = true, mobile = true),
            ContactPhone(2, "Dad", "+15550300", primary = true, mobile = true),
        )
    private val contacts = ContactDirectory { word ->
        people.filter { it.name.startsWith(word, ignoreCase = true) }
    }
    private val engine =
        IntentEngine(
            DeviceHandlers.create(context, lexicon, calendar = { _, _ -> emptyList() }) +
                CapabilityCommands.create(context, lexicon, { now }, contacts),
            gate,
            Utterance.Fillers.of(lexicon),
            joiners = Joiners.of(lexicon),
        )

    private fun split(text: String) = engine.split(text)?.map { it.candidate.match.intentId }

    @Test
    fun commandsSaidTogetherRunOneAfterTheOther() {
        assertEquals(
            listOf("device.torch.on", "command.alarm"),
            split("turn on the flashlight and set an alarm for 7 am"),
        )
        assertEquals(
            listOf("command.timer", "device.torch.off"),
            split("set a timer for 10 minutes then turn off the torch"),
        )
        assertEquals(
            listOf("device.battery", "time.now"),
            split("what's my battery and what time is it"),
        )
    }

    @Test
    fun oneRequestWithAnAndInItStaysOne() {
        listOf(
                "text mom I'll be late and call dad",
                "set a timer for 5 minutes and 30 seconds",
                "call mom and dad",
                "turn on the flashlight",
            )
            .forEach { assertNull(it, split(it)) }
    }
}
