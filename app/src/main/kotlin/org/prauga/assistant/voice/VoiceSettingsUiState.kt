// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.voice

import org.prauga.assistant.speech.OfflineVoice
import org.prauga.assistant.speech.SpeakReplies

data class VoiceSettingsUiState(
    val recognitionAvailable: Boolean = false,
    val speakReplies: SpeakReplies = SpeakReplies.AFTER_VOICE,
    val voice: String? = null,
    val voices: List<OfflineVoice> = emptyList(),
    val lockScreen: Boolean = true,
    /** Whether the assist gesture lets Veya use the text of the app in front. */
    val screen: Boolean = true,
)
