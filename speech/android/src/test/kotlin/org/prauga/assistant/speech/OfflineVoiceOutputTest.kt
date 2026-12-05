// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.speech

import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class OfflineVoiceOutputTest {
    private val local = voice("en-us-local", Locale.US)
    private val british = voice("en-gb-local", Locale.UK)
    private val german = voice("de-de-local", Locale.GERMANY)
    private val network = voice("en-us-network", Locale.US, network = true)
    private val missing =
        voice(
            "en-us-missing",
            Locale.US,
            features = setOf(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED),
        )

    @Test
    fun onlyInstalledVoicesThatNeedNoNetworkCount() {
        assertTrue(OfflineVoiceOutput.worksOffline(local))
        assertFalse(OfflineVoiceOutput.worksOffline(network))
        assertFalse(OfflineVoiceOutput.worksOffline(missing))
    }

    @Test
    fun theChosenVoiceWinsThenTheDefaultThenTheLanguage() {
        val offline = listOf(local, british, german)
        assertEquals(german, OfflineVoiceOutput.pick(offline, "de-de-local", local, Locale.US))
        assertEquals(british, OfflineVoiceOutput.pick(offline, null, british, Locale.US))
        assertEquals(british, OfflineVoiceOutput.pick(offline, "gone", british, Locale.US))
        assertEquals(local, OfflineVoiceOutput.pick(offline, null, null, Locale.US))
    }

    @Test
    fun aDefaultVoiceThatNeedsTheNetworkIsNeverUsed() {
        val offline = listOf(german, local)
        assertEquals(local, OfflineVoiceOutput.pick(offline, null, network, Locale.US))
        assertNull(OfflineVoiceOutput.pick(listOf(german), "en-us-network", network, Locale.US))
    }

    private fun voice(
        name: String,
        locale: Locale,
        network: Boolean = false,
        features: Set<String> = emptySet(),
    ) = Voice(name, locale, Voice.QUALITY_NORMAL, Voice.LATENCY_NORMAL, network, features)
}
