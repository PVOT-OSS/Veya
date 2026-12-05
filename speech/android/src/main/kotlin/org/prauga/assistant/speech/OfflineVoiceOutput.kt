// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.speech

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import timber.log.Timber

/** The phone's text-to-speech engine, limited to voices that are installed and need no network. */
class OfflineVoiceOutput(context: Context) : VoiceOutput {
    private val context = context.applicationContext
    private val listed = MutableStateFlow<List<OfflineVoice>>(emptyList())
    private var engine: TextToSpeech? = null
    private var ready = false
    private var pending: Pair<String, String?>? = null

    override val voices: StateFlow<List<OfflineVoice>> = listed.asStateFlow()

    override fun load() {
        engine()
    }

    override fun speak(text: String, voiceName: String?) {
        val tts = engine()
        if (ready) say(tts, text, voiceName) else pending = text to voiceName
    }

    override fun stop() {
        pending = null
        if (ready) engine?.stop()
    }

    private fun engine(): TextToSpeech =
        engine ?: TextToSpeech(context) { status -> onReady(status) }.also { engine = it }

    private fun onReady(status: Int) {
        val tts = engine ?: return
        val waiting = pending
        pending = null
        if (status != TextToSpeech.SUCCESS) {
            Timber.w("Text-to-speech engine failed to start: %d", status)
            return
        }
        ready = true
        listed.value =
            offline(tts)
                .map { OfflineVoice(it.name, it.locale) }
                .sortedWith(compareBy({ it.locale.displayName }, { it.name }))
        waiting?.let { (text, voiceName) -> say(tts, text, voiceName) }
    }

    private fun say(tts: TextToSpeech, text: String, voiceName: String?) {
        val voice = pick(offline(tts), voiceName, tts.defaultVoice, Locale.getDefault())
        if (voice == null) {
            Timber.i("No offline voice installed; not speaking")
            return
        }
        tts.setVoice(voice)
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, UTTERANCE_ID)
    }

    private fun offline(tts: TextToSpeech): List<Voice> {
        val all: Set<Voice> = tts.voices ?: emptySet()
        return all.filter(::worksOffline)
    }

    internal companion object {
        private const val UTTERANCE_ID = "veya-reply"

        fun worksOffline(voice: Voice): Boolean =
            !voice.isNetworkConnectionRequired &&
                TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in voice.features.orEmpty()

        /**
         * The voice to speak with: the chosen one, else the engine's default, else any offline
         * voice in the phone's language. Only voices in [offline] are ever returned.
         */
        fun pick(offline: List<Voice>, chosen: String?, default: Voice?, locale: Locale): Voice? =
            offline.firstOrNull { it.name == chosen }
                ?: offline.firstOrNull { it.name == default?.name }
                ?: offline.firstOrNull { it.locale.language == locale.language }
    }
}
