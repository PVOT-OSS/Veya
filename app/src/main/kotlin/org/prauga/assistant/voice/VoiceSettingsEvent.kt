// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.voice

import org.prauga.assistant.speech.SpeakReplies

sealed interface VoiceSettingsEvent {
    data class SetLockScreen(val enabled: Boolean) : VoiceSettingsEvent

    data class SetScreen(val enabled: Boolean) : VoiceSettingsEvent

    data class SetSpeakReplies(val mode: SpeakReplies) : VoiceSettingsEvent

    /** Picks the voice named [name] (null for the phone's default) and says [sample] with it. */
    data class ChooseVoice(val name: String?, val sample: String) : VoiceSettingsEvent
}
