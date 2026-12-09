// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.voice

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import org.prauga.assistant.entry.ScreenSettings
import org.prauga.assistant.lockscreen.LockScreenSettings
import org.prauga.assistant.speech.VoiceInput
import org.prauga.assistant.speech.VoiceOutput

@HiltViewModel
class VoiceSettingsViewModel
@Inject
constructor(
    voiceInput: VoiceInput,
    private val settings: VoiceSettings,
    private val output: VoiceOutput,
    private val lockScreen: LockScreenSettings,
    private val screen: ScreenSettings,
) : ViewModel() {
    private val recognitionAvailable = voiceInput.isAvailable

    init {
        output.load()
    }

    val state: StateFlow<VoiceSettingsUiState> =
        combine(
                settings.speakReplies,
                settings.voice,
                output.voices,
                lockScreen.enabled,
                screen.enabled,
            ) { replies, voice, voices, locked, screen ->
                VoiceSettingsUiState(recognitionAvailable, replies, voice, voices, locked, screen)
            }
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                VoiceSettingsUiState(recognitionAvailable),
            )

    fun onEvent(event: VoiceSettingsEvent) {
        when (event) {
            is VoiceSettingsEvent.SetLockScreen -> lockScreen.setEnabled(event.enabled)
            is VoiceSettingsEvent.SetScreen -> screen.setEnabled(event.enabled)
            is VoiceSettingsEvent.SetSpeakReplies -> settings.setSpeakReplies(event.mode)
            is VoiceSettingsEvent.ChooseVoice -> {
                settings.setVoice(event.name)
                output.speak(event.sample, event.name)
            }
        }
    }

    override fun onCleared() {
        output.stop()
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
