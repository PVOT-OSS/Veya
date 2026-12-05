// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.voice

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.prauga.assistant.speech.SpeakReplies

class VoiceSettings(private val preferences: SharedPreferences) {
    constructor(context: Context) : this(context.getSharedPreferences(FILE, Context.MODE_PRIVATE))

    private val replies = MutableStateFlow(readReplies())
    private val chosenVoice = MutableStateFlow(preferences.getString(KEY_VOICE, null))

    val speakReplies: StateFlow<SpeakReplies> = replies.asStateFlow()

    /** The name of the voice the user picked; null for the speech engine's default. */
    val voice: StateFlow<String?> = chosenVoice.asStateFlow()

    fun setSpeakReplies(mode: SpeakReplies) {
        replies.value = mode
        preferences.edit { putString(KEY_REPLIES, mode.name) }
    }

    fun setVoice(name: String?) {
        chosenVoice.value = name
        preferences.edit { if (name == null) remove(KEY_VOICE) else putString(KEY_VOICE, name) }
    }

    private fun readReplies(): SpeakReplies {
        val stored = preferences.getString(KEY_REPLIES, null)
        return SpeakReplies.entries.firstOrNull { it.name == stored } ?: SpeakReplies.AFTER_VOICE
    }

    private companion object {
        const val FILE = "voice"
        const val KEY_REPLIES = "speak_replies"
        const val KEY_VOICE = "voice"
    }
}
