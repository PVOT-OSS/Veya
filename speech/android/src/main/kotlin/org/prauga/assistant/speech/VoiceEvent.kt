// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.speech

sealed interface VoiceEvent {
    data class Partial(val text: String) : VoiceEvent

    data class Heard(val text: String) : VoiceEvent

    data class Failed(val failure: VoiceFailure) : VoiceEvent
}
