// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.voice

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.prauga.assistant.speech.OfflineVoice
import org.prauga.assistant.speech.SpeakReplies
import org.prauga.assistant.speech.VoiceOutput
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ReplyVoiceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val settings = VoiceSettings(context)
    private val output = FakeOutput()
    private val voice = ReplyVoice(settings, output)

    @Test
    fun byDefaultOnlyRepliesToSpokenRequestsAreSpoken() {
        assertEquals(SpeakReplies.AFTER_VOICE, settings.speakReplies.value)
        voice.reply("It's 9:41.", askedByVoice = false)
        voice.reply("Torch on.", askedByVoice = true)
        assertEquals(listOf("Torch on." to null), output.spoken)
    }

    @Test
    fun alwaysAndNeverFollowTheSetting() {
        settings.setSpeakReplies(SpeakReplies.ALWAYS)
        voice.reply("Battery at 80%.", askedByVoice = false)
        settings.setSpeakReplies(SpeakReplies.NEVER)
        voice.reply("Battery at 80%.", askedByVoice = true)
        assertEquals(listOf("Battery at 80%." to null), output.spoken)
    }

    @Test
    fun theChosenVoiceIsUsedAndSettingsSurviveARestart() {
        settings.setSpeakReplies(SpeakReplies.ALWAYS)
        settings.setVoice("en-gb-local")
        voice.reply("Hello.", askedByVoice = false)
        assertEquals(listOf("Hello." to "en-gb-local"), output.spoken)

        val reopened = VoiceSettings(context)
        assertEquals(SpeakReplies.ALWAYS, reopened.speakReplies.value)
        assertEquals("en-gb-local", reopened.voice.value)
        reopened.setVoice(null)
        assertEquals(null, VoiceSettings(context).voice.value)
    }

    @Test
    fun blankRepliesAreNotSpoken() {
        settings.setSpeakReplies(SpeakReplies.ALWAYS)
        voice.reply("  ", askedByVoice = true)
        assertEquals(emptyList<Pair<String, String?>>(), output.spoken)
    }

    private class FakeOutput : VoiceOutput {
        val spoken = mutableListOf<Pair<String, String?>>()

        override val voices: StateFlow<List<OfflineVoice>> = MutableStateFlow(emptyList())

        override fun load() = Unit

        override fun speak(text: String, voiceName: String?) {
            spoken += text to voiceName
        }

        override fun stop() = Unit
    }
}
