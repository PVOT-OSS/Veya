// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.speech

import kotlinx.coroutines.flow.Flow

/** Turns speech into text on the phone. An implementation never sends audio anywhere. */
interface VoiceInput {
    /** Whether this phone can recognise speech on the device; read again before each use. */
    val isAvailable: Boolean

    /**
     * Listens while collected: [VoiceEvent.Partial] as words are heard, then one [VoiceEvent.Heard]
     * or [VoiceEvent.Failed], after which the flow completes. Collect on the main thread.
     * Cancelling the collection stops listening and drops what was heard.
     */
    fun listen(): Flow<VoiceEvent>

    /** Stops listening early; what was heard so far still arrives as [VoiceEvent.Heard]. */
    fun finish()
}
