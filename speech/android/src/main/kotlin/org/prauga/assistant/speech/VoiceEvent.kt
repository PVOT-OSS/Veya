// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.speech

sealed interface VoiceEvent {
    data class Partial(val text: String) : VoiceEvent

    /** How loud the user is right now, from 0 (silence) to 1. */
    data class Level(val level: Float) : VoiceEvent

    data class Heard(val text: String) : VoiceEvent

    data class Failed(val failure: VoiceFailure) : VoiceEvent
}
