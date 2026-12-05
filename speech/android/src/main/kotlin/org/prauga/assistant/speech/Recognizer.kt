// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.speech

import android.content.Intent
import android.speech.RecognitionListener
import android.speech.SpeechRecognizer

internal interface Recognizer {
    fun start(request: Intent, listener: RecognitionListener)

    fun stop()

    fun destroy()
}

internal class SystemRecognizer(private val recognizer: SpeechRecognizer) : Recognizer {
    override fun start(request: Intent, listener: RecognitionListener) {
        recognizer.setRecognitionListener(listener)
        recognizer.startListening(request)
    }

    override fun stop() = recognizer.stopListening()

    override fun destroy() = recognizer.destroy()
}
