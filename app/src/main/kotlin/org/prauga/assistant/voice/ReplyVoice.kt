// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.voice

import org.prauga.assistant.speech.Prosody
import org.prauga.assistant.speech.SpeakReplies
import org.prauga.assistant.speech.Tone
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

    /** Says [text] in [tone]; with [after], once what is being said has finished. */
    fun reply(
        text: String,
        askedByVoice: Boolean,
        tone: Tone = Tone.ANSWER,
        after: Boolean = false,
    ) {
        if (text.isBlank() || !mode().speaks(askedByVoice)) return
        output.speak(Prosody.shape(text, tone), voice(), after = after)
    }

    /**
     * Says [text] warmly whatever the spoken-reply setting, for a call the user asked Veya to make,
     * then calls [then] once it has finished.
     */
    fun call(text: String, then: () -> Unit) {
        if (text.isBlank()) return then()
        output.speak(Prosody.shape(text, Tone.WARM), voice(), then)
    }

    fun stop() = output.stop()
}
