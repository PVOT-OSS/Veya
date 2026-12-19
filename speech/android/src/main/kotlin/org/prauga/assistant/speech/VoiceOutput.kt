// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.speech

import kotlinx.coroutines.flow.StateFlow

/** Speaks text aloud with voices that work without a network connection. Use on the main thread. */
interface VoiceOutput {
    /** The installed voices that need no network; empty until [load] has reached the engine. */
    val voices: StateFlow<List<OfflineVoice>>

    fun load()

    /**
     * Speaks [text] with the voice named [voiceName], or the engine's default when that is null or
     * gone. Says nothing when no voice that works offline is installed.
     */
    fun speak(text: String, voiceName: String?) = speak(listOf(Phrase(text)), voiceName)

    /**
     * Speaks [phrases] in order, each at its own pitch and pace, then calls [onDone] on the main
     * thread, also when nothing could be said. With [after], they wait for what is being said
     * instead of cutting it off.
     */
    fun speak(
        phrases: List<Phrase>,
        voiceName: String?,
        onDone: (() -> Unit)? = null,
        after: Boolean = false,
    )

    fun stop()
}
