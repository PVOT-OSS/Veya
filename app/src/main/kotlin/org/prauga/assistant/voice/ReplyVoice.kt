// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.voice

import org.prauga.assistant.speech.SpeakReplies
import org.prauga.assistant.speech.VoiceOutput

/** Says Veya's replies aloud when the user's spoken-reply setting asks for it. */
class ReplyVoice(
    private val mode: () -> SpeakReplies,
    private val voice: () -> String?,
    private val output: VoiceOutput,
) {
    constructor(
        settings: VoiceSettings,
        output: VoiceOutput,
    ) : this({ settings.speakReplies.value }, { settings.voice.value }, output)

    fun reply(text: String, askedByVoice: Boolean) {
        if (text.isBlank() || !mode().speaks(askedByVoice)) return
        output.speak(text, voice())
    }

    fun stop() = output.stop()
}
