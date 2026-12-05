// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.speech

enum class SpeakReplies {
    ALWAYS,
    AFTER_VOICE,
    NEVER;

    fun speaks(askedByVoice: Boolean): Boolean =
        when (this) {
            ALWAYS -> true
            AFTER_VOICE -> askedByVoice
            NEVER -> false
        }
}
